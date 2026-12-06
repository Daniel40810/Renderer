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

    private final Geraet g;
    private final Konto konto;
    private final Puffer werteP;
    private final ByteBuffer werteB = ByteBuffer.allocateDirect(4 * Wetterwerte.FLOATS).order(ByteOrder.nativeOrder());
    private final Bild karte;
    private final Abtaster punkt, linear, wiederholt;
    private final Kernel kWolken, kWetter;
    private Bild wolkenB;
    private double letzteZeit = Double.NaN;

    public Wetterbild(Geraet g, Konto konto, Wetterwerte werte) {
        this.g = g;
        this.konto = konto;
        this.werte = werte;
        werteP = Puffer.speicher(g, konto, "Wetter, Werte", 4L * Wetterwerte.FLOATS);
        werteP.schreibe(new float[Wetterwerte.FLOATS]);
        karte = new Bild(g, konto, "Wetter, Wolkenkarte", Wolkenkarte.N, Wolkenkarte.N, Bild.RGBA16F);
        karte.schreibe(Wolkenkarte.rechnen(werte.saat));
        punkt = new Abtaster(g, false, false);
        linear = new Abtaster(g, true, false);
        wiederholt = new Abtaster(g, true, true);
        Kernel.Bindung B = Kernel.Bindung.BILD, P = Kernel.Bindung.PUFFER, X = Kernel.Bindung.TEXTUR;
        String pf = "/com/dan/render/wetter/";
        kWolken = Kernel.lade(g, pf + "wolken.comp", 16, null, B, P, X, X, X, P, X);
        kWetter = Kernel.lade(g, pf + "wetter.comp", 0, null, B, X, X, P, X, P, X);
    }

    @Override public String name() { return "Wetter"; }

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
        if (wolkenB == null || wolkenB.breite != wb || wolkenB.hoehe != hb) {
            if (wolkenB != null) wolkenB.close();
            wolkenB = new Bild(g, konto, "Wetter, Wolken", wb, hb, Bild.RGBA16F);
        }
        wolkenBreite = wb;
        wolkenHoehe = hb;
        Puffer hw = z.puffer("Himmel/Werte");
        Bild durch = z.geteilt("Himmel/Durchlaessigkeit"), mix = z.geteilt("Himmel/Ansicht");
        Bild klar = z.geteilt.getOrDefault("Himmel/AnsichtKlar", mix);
        ByteBuffer push = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
        push.putInt(0, wb).putInt(4, hb).putInt(8, SCHRITTE[st]).putInt(12, Math.max(0, wegJeSchritt));
        long s1 = kWolken.satz(wolkenB, hw, punkt.an(durch), punkt.an(klar), punkt.an(mix), werteP, wiederholt.an(karte));
        a.rechne("Wetter, Wolken", kWolken, s1, push, Kernel.gruppen(wb, 8), Kernel.gruppen(hb, 8), 1,
                Ablauf.und(Ablauf.schreibt(wolkenB), Ablauf.liest(Ablauf.RECHNEN, hw, werteP), Ablauf.textur(Ablauf.RECHNEN, verschieden(durch, klar, mix, karte))));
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

    /** Die Wolken des letzten Bilds (halbe Auflösung; für Prüfungen). */
    public Bild wolken() { return wolkenB; }

    @Override public void close() {
        kWolken.close();
        kWetter.close();
        punkt.close();
        linear.close();
        wiederholt.close();
        if (wolkenB != null) wolkenB.close();
        karte.close();
        werteP.close();
    }
}
