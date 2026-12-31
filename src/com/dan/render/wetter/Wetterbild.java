package com.dan.render.wetter;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Abtaster;
import com.dan.core.gpu.Bild;
import com.dan.core.gpu.Bildteil;
import com.dan.core.gpu.Bildziel;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Puffer;
import com.dan.core.raum.Blick;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkBufferCopy;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.vulkan.VK13.*;

/**
 * Das Wetter im Bild (seit Wetter W2, Wetter-Werkbuch 5, WF18 A): Wolken, Nebel, ferne Vorhänge und das Licht der Blitze.
 * <ul>
 * <li><b>Vorbereiten:</b> legt die Werte des Bilds unter {@value #WERTE} ab (Aufbau {@code core/gpu/wetter.glsl}) und die
 * Wolkenkarte unter {@value #WOLKEN}; Gelände (und wer will) liest daraus Schatten der Wolken, Nässe und Schnee. Ohne Wetter
 * nimmt es beides aus dem Bildziel. Führt den Zug der Wolken mit dem Wind weiter (in 1 km 1,6-, oben 3-fach) [G].</li>
 * <li><b>Zeichnen</b> (nach Himmel und Kimmung): {@code wolken.comp} in halber Auflösung (Stufe niedrig: Viertel), dann
 * {@code wetter.comp} über das ganze Bild.</li>
 * <li><b>Mittel über die Bilder</b> (seit WS4e, Werkbuch Wellenstudio 24, WSF65 B): Die Wolken mischen sich je Bild mit dem
 * Mittel bis zum vorigen Bild (zwei Bilder im Wechsel), nach der Richtung im vorigen Bild; der Anfang der Schritte rückt je
 * Bild weiter. So mittelt sich das Feine, das die Schritte nicht auflösen (Sprenkel im Tele, Befund WS4e). Neu beginnt das
 * Mittel bei anderer Größe, anderem Bildziel, einem Sprung des Auges (über 30 m), anderen Wolken, einem Sprung im Zug und
 * während eines Blitzes.</li>
 * </ul>
 * Himmel, Bewuchs und Sicht stellt die Anwendung (lauf.Wetterlage): Dieses Modul kennt die anderen nicht.
 */
public final class Wetterbild implements Bildteil {
    public static final String VERSION = "0.1";
    public static final String WERTE = "Wetter/Werte", WOLKEN = "Wetter/Wolken";
    /** Schritte durch die Wolken je Stufe (niedrig, mittel, hoch). */
    static final int[] SCHRITTE = {14, 22, 32};

    public final Wetterwerte werte;
    public volatile boolean an = true;
    /** Zuletzt gezeichnet: Breite, Höhe der Wolken; der Blitz (oder null). */
    public volatile int wolkenBreite, wolkenHoehe;
    public volatile Blitze.Blitz blitz;
    /**
     * Seit WS4b (Werkbuch Wellenstudio 23, Versuch im Messwerkzeug): höchstens so viele Meter je Schritt durch die tiefen Wolken
     * (bis 64 Schritte; 0 aus, wie bisher und in der App). Gegen Sprenkel im Tele nahe der Kimm.
     */
    public volatile int wegJeSchritt;
    /** Seit WS4e: Mittel über die Bilder (aus: wie bis WS4b, je Bild für sich; für Vergleiche). */
    public volatile boolean mitteln = true;
    /**
     * Seit WS4e: über höchstens so viele Bilder gleich gewichtet, danach gleitend mit dem Gewicht 1 / n (Vorgabe 10, in der
     * Anwendung rund ein Sechstel einer Sekunde); das Messwerkzeug nimmt mehr.
     */
    public volatile int mittelBilder = 10;
    /** Seit WS4e: Zahl der Bilder im Mittel der Wolken beim letzten Bild (1: ohne Mittel). */
    public volatile int gemittelt;

    private final Geraet g;
    private final Konto konto;
    private final Puffer werteP;
    private final ByteBuffer werteB = ByteBuffer.allocateDirect(4 * Wetterwerte.FLOATS).order(ByteOrder.nativeOrder());
    private final Bild karte;
    /** Seit Amrum E1: dieselbe Karte im Prozessor, für {@link #sonneAn}. */
    private final float[] karteWerte;
    private final Abtaster punkt, linear, wiederholt;
    private final Kernel kWolken, kWetter;
    private Bild wolkenB, wolkenAlt;
    private double letzteZeit = Double.NaN;
    /** Seit WS4e: Himmelswerte des vorigen Bilds (atm … vorn, 128 Byte) und der Stand, mit dem das Mittel weitergeht. */
    private final Puffer vorherP;
    private long bildNr;
    private Bildziel letztesZiel;
    private double[] letzteLage;
    private boolean warAn;

    public Wetterbild(Geraet g, Konto konto, Wetterwerte werte) {
        this.g = g;
        this.konto = konto;
        this.werte = werte;
        werteP = Puffer.speicher(g, konto, "Wetter, Werte", 4L * Wetterwerte.FLOATS);
        werteP.schreibe(new float[Wetterwerte.FLOATS]);
        vorherP = Puffer.speicher(g, konto, "Wetter, Himmel vorher", 128);
        vorherP.schreibe(new float[32]);
        karte = new Bild(g, konto, "Wetter, Wolkenkarte", Wolkenkarte.N, Wolkenkarte.N, Bild.RGBA16F);
        karteWerte = Wolkenkarte.rechnen(werte.saat);
        karte.schreibe(karteWerte);
        punkt = new Abtaster(g, false, false);
        linear = new Abtaster(g, true, false);
        wiederholt = new Abtaster(g, true, true);
        Kernel.Bindung B = Kernel.Bindung.BILD, P = Kernel.Bindung.PUFFER, X = Kernel.Bindung.TEXTUR;
        String pf = "/com/dan/render/wetter/";
        kWolken = Kernel.lade(g, pf + "wolken.comp", 32, null, B, P, X, X, X, P, X, X, P);   // seit WS4e: Mittel (7), Himmel vorher (8)
        kWetter = Kernel.lade(g, pf + "wetter.comp", 0, null, B, X, X, P, X, P, X);
    }

    @Override public String name() { return "Wetter"; }

    /**
     * Seit Amrum E1: Anteil der Sonne an einem Ort gegen das Mittel unter den Wolken, wie {@code wetterSonne} in wetter.glsl (1 ohne
     * Wetter, im Schatten einer Wolke kleiner, in der Lücke 1 / T̄). l: Richtung zur Sonne (Ost, oben, Süd). Für die Belichtung
     * nach dem Licht.
     */
    public double sonneAn(double ost, double nord, double hoehe, double[] l) {
        Wetterwerte w = werte;
        double cov = Math.max(0, Math.min(1, w.bedeckung)), oben = Math.max(w.basis + 50, w.obergrenze), mitte = 0.5 * (w.basis + oben);
        if (!an || !w.an || cov <= 0.002 || l[1] <= 0.02 || hoehe >= mitte) return 1;
        double k = (mitte - hoehe) / l[1], s = Wetterwerte.KACHEL;
        double u = (ost + l[0] * k - w.zugOst) / s * Wolkenkarte.N - 0.5, v = (nord - l[2] * k - w.zugNord) / s * Wolkenkarte.N - 0.5;
        double hauf = w.haufen(), ueber = (1 - hauf) * karte(u, v, 0) + hauf * karte(u, v, 1) - (1 - cov), tm = Math.max(w.sonne(), 0.02);
        if (ueber <= 0) return 1 / tm;
        double kuppel = Math.pow(Math.max(0, Math.min(1, ueber / Math.max(0.12, 0.55 * cov))), 0.6) * (w.art == 4 ? 1 : 0.55);
        double wellig = 0.82 + 0.18 * karte(u, v, 2), schicht = Math.max(weich(0, 0.06, ueber), weich(0.85, 0.97, cov)) * wellig;
        double tau = w.beta() * ((1 - hauf) * schicht + hauf * kuppel) * (oben - w.basis) * 0.6 / Math.max(l[1], 0.15);
        return Math.max(0, Math.min(1 / tm, Math.exp(-Math.min(tau, 30)) / tm));
    }

    private static double weich(double a, double b, double x) { double t = Math.max(0, Math.min(1, (x - a) / (b - a))); return t * t * (3 - 2 * t); }

    /** Kanal k der Karte an der Stelle (u, v) in Bildpunkten, linear und wiederholt. */
    private double karte(double u, double v, int k) {
        int n = Wolkenkarte.N, i = (int) Math.floor(u), j = (int) Math.floor(v), i0 = Math.floorMod(i, n), i1 = Math.floorMod(i + 1, n), j0 = Math.floorMod(j, n), j1 = Math.floorMod(j + 1, n);
        double a = u - i, b = v - j;
        return (karteWerte[4 * (j0 * n + i0) + k] * (1 - a) + karteWerte[4 * (j0 * n + i1) + k] * a) * (1 - b)
                + (karteWerte[4 * (j1 * n + i0) + k] * (1 - a) + karteWerte[4 * (j1 * n + i1) + k] * a) * b;
    }

    /** Führt den Zug der Wolken um dt Sekunden weiter (Wind in 10 m mal 1,6 unten, 3 oben) [G]. */
    public void zug(double dt) {
        if (!(dt > 0)) return;
        werte.zugOst += werte.windOst * 1.6 * dt;
        werte.zugNord += werte.windNord * 1.6 * dt;
        werte.zugHochOst += werte.windOst * 3.0 * dt;
        werte.zugHochNord += werte.windNord * 3.0 * dt;
    }

    /** Blitz zur Zeit des Bilds relativ zum Auge (x Ost, y oben, z Süd): Fußpunkt, Lichtstärke, Art, Höhe des Lichts. */
    static double[] blitzWerte(Wetterwerte w, Blick b) {
        Blitze.Blitz bz = Blitze.bei(w.bildzeit(), w.gewitter, w.saat);
        if (bz == null) return null;
        double boden = Double.isNaN(w.boden) ? 0 : w.boden;
        double hLicht = bz.art() == 0 ? 0.5 * (w.basis + boden) : 0.5 * (w.basis + w.obergrenze);
        return new double[] {bz.ost(), boden - b.hoehe, -bz.nord(), bz.staerke(w.bildzeit()), bz.art(), hLicht - b.hoehe};
    }

    @Override public void vorbereiten(Ablauf a, Bildziel z) {
        Wetterwerte w = werte;
        if (!an || !w.an) {
            z.puffer.remove(WERTE);
            z.geteilt.remove(WOLKEN);
            blitz = null;
            warAn = false;                                                  // seit WS4e: das Mittel beginnt danach neu
            return;
        }
        double t = w.bildzeit();                                            // seit W4: auf der Uhr des Bilds, mal dem Faktor des Zugs
        if (!Double.isNaN(letzteZeit)) zug(Math.min(120, (t - letzteZeit) * w.zugFaktor()));
        letzteZeit = t;
        Blick b = z.blick;
        blitz = Blitze.bei(t, w.gewitter, w.saat);
        float[] f = w.packen(b.ost, b.nord, b.hoehe, blitzWerte(w, b));
        werteB.clear();
        for (float x : f) werteB.putFloat(x);
        werteB.flip();
        a.durchgang("Wetter, Werte", new Ablauf.Zugriff[] {new Ablauf.Zugriff(werteP, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)},
                c -> vkCmdUpdateBuffer(c, werteP.handle, 0, werteB));
        z.puffer.put(WERTE, werteP);
        z.geteilt.put(WOLKEN, karte);
    }

    @Override public void zeichnen(Ablauf a, Bildziel z) {
        Wetterwerte w = werte;
        if (!an || !w.an) return;
        int st = Math.max(0, Math.min(2, w.stufe));
        int teil = st == 0 ? 4 : 2, wb = Math.max(8, (z.breite + teil - 1) / teil), hb = Math.max(8, (z.hoehe + teil - 1) / teil);
        boolean neuGross = wolkenB == null || wolkenB.breite != wb || wolkenB.hoehe != hb;
        if (neuGross) {
            if (wolkenB != null) wolkenB.close();
            if (wolkenAlt != null) wolkenAlt.close();
            wolkenB = new Bild(g, konto, "Wetter, Wolken", wb, hb, Bild.RGBA16F);
            wolkenAlt = new Bild(g, konto, "Wetter, Wolken vorher", wb, hb, Bild.RGBA16F);   // seit WS4e: im Wechsel
        } else {
            Bild t = wolkenB;                                               // seit WS4e: das vorige Bild wird das Mittel bis jetzt
            wolkenB = wolkenAlt;
            wolkenAlt = t;
        }
        wolkenBreite = wb;
        wolkenHoehe = hb;
        // seit WS4e: weiter mitteln oder neu beginnen
        Blick bl = z.blick;
        double[] lage = {bl.ost, bl.nord, bl.hoehe, w.bedeckung, w.art, w.basis, w.obergrenze, w.hoch, w.zugOst, w.zugNord, w.regen, w.gewitter};
        boolean weiter = mitteln && !neuGross && warAn && z == letztesZiel && letzteLage != null && blitz == null
                && Math.hypot(lage[0] - letzteLage[0], lage[1] - letzteLage[1]) < 30 && Math.abs(lage[2] - letzteLage[2]) < 30
                && Math.abs(lage[3] - letzteLage[3]) < 0.02 && lage[4] == letzteLage[4] && Math.abs(lage[5] - letzteLage[5]) < 10
                && Math.abs(lage[6] - letzteLage[6]) < 10 && Math.abs(lage[7] - letzteLage[7]) < 0.02
                && Math.hypot(lage[8] - letzteLage[8], lage[9] - letzteLage[9]) < 100 && Math.abs(lage[10] - letzteLage[10]) < 0.5
                && lage[11] == letzteLage[11];
        int n = weiter ? Math.min(gemittelt + 1, Math.max(1, mittelBilder)) : 1;
        double gewicht = weiter ? 1.0 / n : 1.0;
        gemittelt = n;
        letztesZiel = z;
        letzteLage = lage;
        warAn = true;
        bildNr++;
        Puffer hw = z.puffer("Himmel/Werte");
        Bild durch = z.geteilt("Himmel/Durchlaessigkeit"), mix = z.geteilt("Himmel/Ansicht");
        Bild klar = z.geteilt.getOrDefault("Himmel/AnsichtKlar", mix);
        ByteBuffer push = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder());
        push.putInt(0, wb).putInt(4, hb).putInt(8, SCHRITTE[st]).putInt(12, Math.max(0, wegJeSchritt));
        push.putFloat(16, (float) (bildNr % 1_000_000L)).putFloat(20, (float) gewicht).putFloat(24, 0f).putFloat(28, 0f);
        long s1 = kWolken.satz(wolkenB, hw, punkt.an(durch), punkt.an(klar), punkt.an(mix), werteP, wiederholt.an(karte), linear.an(wolkenAlt), vorherP);
        a.rechne("Wetter, Wolken", kWolken, s1, push, Kernel.gruppen(wb, 8), Kernel.gruppen(hb, 8), 1,
                Ablauf.und(Ablauf.schreibt(wolkenB), Ablauf.liest(Ablauf.RECHNEN, hw, werteP, vorherP),
                        Ablauf.textur(Ablauf.RECHNEN, verschieden(durch, klar, mix, karte, wolkenAlt))));
        // seit WS4e: die Achsen und die Vorbelichtung dieses Bilds für das nächste (Himmelswerte atm … vorn)
        a.durchgang("Wetter, Himmel vorher", new Ablauf.Zugriff[] {
                new Ablauf.Zugriff(hw, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_READ_BIT, 0),
                new Ablauf.Zugriff(vorherP, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)}, c -> {
                    try (MemoryStack s = MemoryStack.stackPush()) {
                        vkCmdCopyBuffer(c, hw.handle, vorherP.handle, VkBufferCopy.calloc(1, s).srcOffset(0).dstOffset(0).size(128));
                    }
                });
        long s2 = kWetter.satz(z.hdr, punkt.an(z.tiefe), linear.an(wolkenB), hw, punkt.an(mix), werteP, wiederholt.an(karte));
        a.rechne("Wetter", kWetter, s2, null, Kernel.gruppen(z.breite, 8), Kernel.gruppen(z.hoehe, 8), 1,
                Ablauf.und(Ablauf.schreibt(z.hdr), Ablauf.liest(Ablauf.RECHNEN, hw, werteP), Ablauf.textur(Ablauf.RECHNEN, verschieden(z.tiefe, wolkenB, mix, karte))));
    }

    static Bild[] verschieden(Bild... b) {
        List<Bild> l = new ArrayList<>();
        for (Bild x : b) if (!l.contains(x)) l.add(x);
        return l.toArray(new Bild[0]);
    }

    /** Die Wolkenkarte (für Prüfungen). */
    public Bild karte() { return karte; }

    /** Die Wolken des letzten Bilds (halbe Auflösung; seit WS4e das Mittel; für Prüfungen). */
    public Bild wolken() { return wolkenB; }

    @Override public void close() {
        kWolken.close();
        kWetter.close();
        punkt.close();
        linear.close();
        wiederholt.close();
        if (wolkenB != null) wolkenB.close();
        if (wolkenAlt != null) wolkenAlt.close();
        karte.close();
        werteP.close();
        vorherP.close();
    }
}
