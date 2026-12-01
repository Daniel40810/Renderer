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
import com.dan.core.gpu.Zeichner;
import com.dan.core.raum.Blick;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.lwjgl.vulkan.VK13.*;

/**
 * Niederschlag nah am Auge (seit Wetter W2, WF20 A): Regen als Tropfen (nah und mittel), Schnee als Flocken, Hagel mit
 * Aufprall, Spritzer auf dem Boden ({@code niederschlag.vert}). Kein Speicher je Teilchen: Die Karte rechnet jedes aus Nummer,
 * Saat und Zeit. Die Zahl folgt der Stärke (Regen und Schnee mit der Wurzel, Hagel linear) und der Stufe [G]; die Kisten
 * liegen fest in der Welt um das Auge (nah 14 m, mittel 60 m Kante) [G]. Folge: nach der Gischt, vor der Linse; testet die
 * Tiefe, schreibt keine.
 */
public final class Niederschlagbild implements Bildteil {
    public static final String VERSION = "0.1";
    static final int KOPF = 64 + 10 * 16;                                   // + 1 seit Wetter W4b (licht)
    /** Kanten (m) und Höhen (m) der Kisten nah und mittel [G]. */
    public static final double NAH = 14, MITTEL = 60, NAH_H = 12, MITTEL_H = 40;
    static final double[] STUFE = {0.35, 0.65, 1.0};

    public final Wetterwerte werte;
    public volatile boolean an = true;
    /** Erdkrümmung mit Refraktion wie das Gelände; 0: ohne. */
    public volatile double kruemmung = 6_371_000 / (1 - 0.13);
    /** Belichtungszeit der Streifen (s): ein halbes Bild bei 30 Bildern je s. */
    public volatile double verschluss = 1.0 / 60;
    /** Deckkraft (Faktor) [G]. */
    public volatile double deckkraft = 1;
    /** Zuletzt gezeichnet: Teilchen je Art (Regen nah, mittel, Schnee nah, mittel, Hagel, Spritzer). */
    public final int[] gezeichnet = new int[6];

    private final Zeichner z;
    private final Puffer kopf;
    private final ByteBuffer kopfB = ByteBuffer.allocateDirect(KOPF).order(ByteOrder.nativeOrder());
    private final Abtaster punkt;

    public Niederschlagbild(Geraet g, Konto konto, Wetterwerte werte) {
        this.werte = werte;
        kopf = Puffer.speicher(g, konto, "Niederschlag, Kopf", KOPF);
        punkt = new Abtaster(g, false, false);
        Kernel.Bindung P = Kernel.Bindung.PUFFER, X = Kernel.Bindung.TEXTUR;
        Zeichner.Art art = new Zeichner.Art();
        art.farben = new int[] {Bild.RGBA16F};
        art.mischen = true;
        art.tiefeSchreiben = false;
        String pf = "/com/dan/render/wetter/";
        z = Zeichner.lade(g, pf + "niederschlag.vert", pf + "niederschlag.frag", 0, null, art, P, P, X, X);
    }

    @Override public String name() { return "Niederschlag"; }

    /** Teilchen je Art für die Werte w (Regen nah, mittel, Schnee nah, mittel, Hagel, Spritzer); augeUeberBoden in m. */
    public static int[] zahlen(Wetterwerte w, double augeUeberBoden) {
        int[] n = new int[6];
        if (!w.an) return n;
        double f = STUFE[Math.max(0, Math.min(2, w.stufe))], r = Math.max(0, w.regen), s = Math.max(0, w.schnee), h = Math.max(0, w.hagel);
        if (r > 0.02) {
            n[0] = (int) (Math.min(30000, 3000 + 5000 * Math.sqrt(r)) * f);
            n[1] = (int) (Math.min(25000, 2000 + 4000 * Math.sqrt(r)) * f);
        }
        if (s > 0.02) {
            n[2] = (int) (Math.min(20000, 2500 + 4000 * Math.sqrt(s)) * f);
            n[3] = (int) (Math.min(20000, 2000 + 3500 * Math.sqrt(s)) * f);
        }
        if (h > 0.02) n[4] = (int) ((400 + 3000 * h) * f);
        if (r > 0.1 && augeUeberBoden < 40) n[5] = (int) (Math.min(4000, 300 + 600 * Math.sqrt(r)) * f);
        return n;
    }

    @Override public void zeichnen(Ablauf a, Bildziel ziel) {
        Wetterwerte w = werte;
        java.util.Arrays.fill(gezeichnet, 0);
        if (!an || !w.an) return;
        Blick b = ziel.blick;
        double boden = Double.isNaN(w.boden) ? 0 : w.boden, ueber = Math.max(0.5, b.hoehe - boden);
        int[] n = zahlen(w, ueber);
        int summe = 0;
        for (int i = 0; i < 6; i++) {
            gezeichnet[i] = n[i];
            summe += n[i];
        }
        if (summe == 0) return;
        double R = kruemmung;
        double lambda = 4.1 * Math.pow(Math.max(0.05, w.regen), -0.21);
        double beta = 3.912 / (1000 * w.sichtGesamt());
        double wind = Math.hypot(w.windOst, w.windNord);
        kopfB.clear();
        for (float f : b.ansichtProjektion()) kopfB.putFloat(f);
        put(R > 0 ? 1 / (2 * R) : 0, verschluss, w.bildzeit() % 600, beta);
        put(boden - b.hoehe, Math.toRadians(b.bildwinkel) / b.hoehe_px, ueber, deckkraft);
        put(w.windOst, -w.windNord, Math.max(1, w.boe), 0.25 * wind * (Math.max(1, w.boe) - 0.8));
        put(w.regen, w.schnee, w.hagel, lambda);
        int c0 = n[0], c1 = c0 + n[1], c2 = c1 + n[2], c3 = c2 + n[3], c4 = c3 + n[4], c5 = c4 + n[5];
        kopfB.putInt(c0).putInt(c1).putInt(c2).putInt(c3);
        kopfB.putInt(c4).putInt(c5).putInt(0).putInt(0);
        put(NAH, MITTEL, NAH_H, MITTEL_H);
        put(Wetterwerte.mod(b.ost, NAH), Wetterwerte.mod(-b.nord, NAH), Wetterwerte.mod(b.ost, MITTEL), Wetterwerte.mod(-b.nord, MITTEL));
        put(Wetterwerte.mod(b.ost, 1.5 * NAH), Wetterwerte.mod(-b.nord, 1.5 * NAH), Wetterwerte.mod(b.ost, NAH), Wetterwerte.mod(-b.nord, NAH));
        put(sonnenanteil(w), 0, 0, 0);                                      // seit Wetter W4b
        kopfB.flip();
        a.durchgang("Niederschlag, Kopf", new Ablauf.Zugriff[] {new Ablauf.Zugriff(kopf, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)},
                c -> vkCmdUpdateBuffer(c, kopf.handle, 0, kopfB));
        Puffer hw = ziel.puffer("Himmel/Werte");
        Bild durch = ziel.geteilt("Himmel/Durchlaessigkeit"), ansicht = ziel.geteilt("Himmel/Ansicht");
        long satz = z.satz(kopf, hw, punkt.an(durch), punkt.an(ansicht));
        int instanzen = c5;
        a.zeichne("Niederschlag", new Bild[] {ziel.hdr}, null, ziel.tiefe, null,
                Ablauf.und(Ablauf.liest(Ablauf.ZEICHNEN, kopf, hw), Ablauf.textur(Ablauf.ZEICHNEN, durch, ansicht)),
                c -> z.zeichne(c, satz, null, 6, instanzen, 0));
    }

    /**
     * Seit Wetter W4b (Befund Lauf WetterW4: Gegenlicht im Gewitter weiß und gestreift): Tropfen, Flocken und Körner fallen
     * aus der Wolke, nicht aus ihren Lücken; sie bekommen die Sonne durch die Wolke (e^−τ), nicht das Mittel der Fläche T̄,
     * das Himmel/Werte schon trägt. Der Faktor zur Sonne der Himmelswerte ist darum e^−τ / T̄ (höchstens 1) [G]; ohne
     * tiefe Wolken 1.
     */
    static double sonnenanteil(Wetterwerte w) {
        double b = Math.max(0, Math.min(1, w.bedeckung));
        if (!w.an || b < 0.02) return 1;
        double tw = Math.exp(-Math.min(60, w.tau()));
        double mittel = (1 - b) + b * tw;
        return Math.max(0, Math.min(1, tw / Math.max(1e-3, mittel)));
    }

    private void put(double a, double b, double c, double d) { kopfB.putFloat((float) a).putFloat((float) b).putFloat((float) c).putFloat((float) d); }

    @Override public void close() {
        z.close();
        punkt.close();
        kopf.close();
    }
}
