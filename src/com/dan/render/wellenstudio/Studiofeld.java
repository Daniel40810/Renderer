package com.dan.render.wellenstudio;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Mittel;
import com.dan.core.gpu.Puffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.lwjgl.system.MemoryUtil.memAlloc;
import static org.lwjgl.system.MemoryUtil.memFree;

/**
 * Die Felder des Bilds aus dem Löser (Wellenstudio WS1, WS3; {@code ws_feld.comp}): je Zelle vier vec4 im Puffer
 * {@link #feld} für Gelände und Wasser, dazu das Gedächtnis von Schaum und Nässe (zwei Fächer im Wechsel).
 */
public final class Studiofeld implements AutoCloseable {
    public final Puffer feld, gedaechtnis;
    private final Puffer zustand;
    private final int nx, ny, n;
    private final double dx, dy;
    private final boolean periodisch;
    private final Kernel k;
    private final long satz;
    private int fach;
    private boolean anfang = true;
    /** Zeiten (s): frischer Schaum, alter Schaum, nasser Sand; Stärke der Quelle. */
    public double tauFrisch = 2.0, tauAlt = 9, tauNass = 240, quelle = 1.0;
    /** Walze der gesättigten Brandung (nach H/d, ganze Front weiß): 1 an, 0 aus (seit WS5h; der Ort setzt sie). */
    public double weissFaktor = 1;
    /** Lage auf der Front, ab der die Walze einer brechenden Welle beginnt und wo sie voll ist (seit WS4d; der Ort setzt sie). */
    public double walzeAb = 0.45, walzeVoll = 0.7;
    /**
     * Seit WH1b: Schaumkronen aus dem Wind – Anteil der Fläche (0 aus; lauf.Studiofenster nach Monahan und O'Muircheartaigh),
     * Hs (m), Ruhewasser (m NHN), Laufrichtung des Seegangs im Gitter (Grad gegen +ξ), Phasengeschwindigkeit (m/s).
     */
    public double kappe = 0, hsKappe = 1, wasserstand = 0, kappenRichtung = 0, kappenTempo = 5;
    /** Seit WH1c: Breite der Erzeugungszone am seeseitigen Rand (m); dort bricht nichts (0: wie bisher). */
    public double zoneRand = 0;
    /** Seit WH1d: Lebensdauer einer Schaumkrone (s; lauf.Studiofenster: rund eine Periode) [G]. */
    public double tauKappe = 5;
    /**
     * Seit WH4c (WSF38 A): Zeit des alten Schaums aus Schaumkronen (s) – nach 5 s bleibt ein Zwölftel. Der Schaum der Brandung
     * vergeht weiter mit {@link #tauAlt} [G].
     */
    public double tauAltKappe = 2.0;

    /**
     * Seit WH4c: mittlere Deckung der Flecken, smoothstep(t − 0,06, t + 0,02, {@code kappeWert}) aus ws_feld.comp, für die Mitte
     * t = 0,4, 0,425, … 1,0, ausgezählt über 3 Millionen Orte und Zeiten (Nachbildung in Python, die die Tafel von WH1d auf 1 %
     * trifft). Daraus die Mitte der Flanke für einen gewünschten Anteil. WH1d–WH4b: Anteil über t bei zwei Lagen des Rauschens.
     */
    static final double[] KAPPE_UEBER = {0.80318, 0.74860, 0.68796, 0.62251, 0.55381, 0.48359, 0.41371, 0.34616, 0.28276, 0.22496,
            0.17379, 0.12993, 0.09371, 0.06498, 0.04306, 0.02708, 0.01605, 0.00890, 0.00456, 0.00213, 0.00090, 0.00034, 0.00012,
            0.00004, 0.00001};

    /**
     * Anteil der Flecken für den Anteil W der Schaumkronen an der Fläche [G]. Seit WH1g 0,3 W, 0,3 … 15 %: frischer Schaum
     * deckt rund 3- bis 4-mal die Fläche der Flecken (er bleibt hinter dem wandernden Fleck liegen; WH1f mit 0,55 W: Japsand
     * 7,5 % frisch bei W = 4,6 %, Westspitze 30 % bei 14,3 %). WH1f 0,55 W; WH1e 1,5 W; WH1d 5 W (nur auf hohen Kämmen).
     */
    public static double fleckAnteil(double w) { return Math.max(0.003, Math.min(0.15, 0.3 * w)); }

    /**
     * Seit WH1d: die Schwelle für den Anteil p der Fläche; seit WH4c die Mitte der Flanke (−0,06 … +0,02), bis WH4b ihr Fuß
     * (0 … +0,06); 2 (nie) ohne Schaumkronen.
     */
    public static double schwelle(double p) {
        if (p <= 0) return 2;
        double[] u = KAPPE_UEBER;
        double t = 1.0;
        if (p >= u[0]) t = 0.4;
        else for (int i = 0; i + 1 < u.length; i++)
            if (p <= u[i] && p >= u[i + 1]) {
                t = 0.4 + 0.025 * (i + (u[i] - p) / Math.max(1e-9, u[i] - u[i + 1]));
                break;
            }
        return t;
    }
    private double zeitK;

    /** Aus dem Zustand eines Lösers (Felder wie physics.boussinesq: z an 0, w an 4, P an 5, Q an 6, η_t an 9, Alter des Brechens an 10, Stärke an 11). */
    public Studiofeld(Geraet g, Konto konto, Puffer zustand, int nx, int ny, double dx, double dy, boolean periodisch) {
        this.zustand = zustand;
        this.nx = nx;
        this.ny = ny;
        this.n = nx * ny;
        this.dx = dx;
        this.dy = dy;
        this.periodisch = periodisch;
        feld = Puffer.speicher(g, konto, "Studio, Feld", 64L * n);
        gedaechtnis = Puffer.speicher(g, konto, "Studio, Gedächtnis", 64L * n);                     // seit WH4c zwei vec4 je Zelle und Fach
        k = Kernel.lade(g, "/com/dan/render/wellenstudio/ws_feld.comp", 112, null, Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER);
        satz = k.satz(zustand, feld, gedaechtnis);
    }

    /** Beim nächsten Schritt alles neu (kein Schaum, Nässe nach dem Wasser). */
    public void neu() { anfang = true; }

    /** Ein Schritt um dt (Modellzeit seit dem letzten). */
    public void schritt(Ablauf a, double dt) {
        ByteBuffer p = memAlloc(112).order(ByteOrder.nativeOrder());
        zeitK = (zeitK + dt) % 3600;
        try {
            double rk = Math.toRadians(kappenRichtung);
            p.putFloat(64, (float) kappe).putFloat(68, (float) hsKappe).putFloat(72, (float) wasserstand).putFloat(76, (float) zeitK);
            p.putFloat(80, (float) Math.cos(rk)).putFloat(84, (float) Math.sin(rk)).putFloat(88, (float) kappenTempo).putFloat(92, (float) zoneRand);
            p.putFloat(96, (float) (kappe > 1e-4 ? schwelle(fleckAnteil(kappe)) : 2)).putFloat(100, (float) tauKappe).putFloat(104, (float) tauAltKappe).putFloat(108, 0f);   // seit WH1d, WH4c
            p.putInt(0, nx).putInt(4, ny).putInt(8, n).putInt(12, fach);
            p.putFloat(16, (float) dt).putFloat(20, (float) dx).putFloat(24, (float) dy).putFloat(28, periodisch ? 1f : 0f);
            p.putFloat(32, (float) tauFrisch).putFloat(36, (float) tauAlt).putFloat(40, (float) tauNass).putFloat(44, (float) quelle);
            p.putFloat(48, anfang ? 1f : 0f).putFloat(52, (float) weissFaktor).putFloat(56, (float) walzeAb).putFloat(60, (float) walzeVoll);
            a.rechne("Studio, Feld", k, satz, p, Kernel.gruppen(n, 64), 1, 1, new Mittel[] {zustand, gedaechtnis}, new Mittel[] {feld, gedaechtnis});
        } finally {
            memFree(p);
        }
        fach = 1 - fach;
        anfang = false;
    }

    /**
     * Schaum und Brechen je Zelle für Prüfungen (seit WS5a): B = (frisch, alt, Nässe, Brechen) als 4 floats je Zelle, aus
     * dem Feld des letzten Schritts. Liest den ganzen Puffer (64 Byte je Zelle).
     */
    public float[] schaum() {
        ByteBuffer b = memAlloc((int) (64L * n)).order(ByteOrder.nativeOrder());
        try {
            feld.lies(b, 0);
            java.nio.FloatBuffer f = b.asFloatBuffer();
            float[] r = new float[4 * n];
            for (int c = 0; c < n; c++)
                for (int k = 0; k < 4; k++) r[4 * c + k] = f.get(16 * c + 4 + k);
            return r;
        } finally {
            memFree(b);
        }
    }

    // ------------------------------------------------------------------ seit WH1: Bild für eine Anwendung

    private Kernel kSwash;
    private long satzSwash;
    private Puffer swash;
    /** Nässe, ab der eine Zelle zum Spülsaum zählt (seit WH1; mit τ 240 s rund 5 min seit nass) [G]. */
    public double nassSaum = 0.3;

    /**
     * Seit WH1 (Werkbuch Wellenstudio 12): rechnet das Bild des Fensters im Aufbau des Auflaufs ({@code ws_swash.comp}; je
     * Zelle h = 0, Stand relativ zu s, Zeit zuletzt nass, 0; dann je Zeile der Spülsaum) aus dem Feld des letzten Schritts
     * und gibt seinen Puffer (nx · ny + ny vec4).
     *
     * @param s    Ruhewasser (m NHN), Bezug des Stands
     * @param zeit Zeit des Lösers (s), Bezug der Nässe
     */
    public Puffer swashBild(Geraet g, Konto konto, Ablauf a, double s, double zeit) {
        if (kSwash == null) {
            kSwash = Kernel.lade(g, "/com/dan/render/wellenstudio/ws_swash.comp", 32, null, Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER);
            swash = Puffer.speicher(g, konto, "Studio, Bild für die Anwendung", 16L * (n + ny));
            swash.nullen();
            satzSwash = kSwash.satz(feld, swash);
        }
        ByteBuffer p = memAlloc(32).order(ByteOrder.nativeOrder());
        try {
            p.putInt(0, nx).putInt(4, ny).putInt(8, n).putInt(12, 0);
            p.putFloat(16, (float) s).putFloat(20, (float) zeit).putFloat(24, (float) tauNass).putFloat(28, (float) nassSaum);
            a.rechne("Studio, Bild für die Anwendung", kSwash, satzSwash, p, Kernel.gruppen(n, 64), 1, 1, new Mittel[] {feld}, new Mittel[] {swash});
            p.putInt(12, 1);
            a.rechne("Studio, Spülsaum", kSwash, satzSwash, p, Kernel.gruppen(ny, 64), 1, 1, new Mittel[] {feld}, new Mittel[] {swash});
        } finally {
            memFree(p);
        }
        return swash;
    }

    @Override public void close() {
        k.close();
        feld.close();
        gedaechtnis.close();
        if (kSwash != null) kSwash.close();
        if (swash != null) swash.close();
    }
}
