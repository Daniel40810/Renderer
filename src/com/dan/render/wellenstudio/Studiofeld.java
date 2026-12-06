package com.dan.render.wellenstudio;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Mittel;
import com.dan.core.gpu.Puffer;
import com.dan.core.szene.Brecherform;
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
     * Seit WS4f (Werkbuch Wellenstudio 25, WSF68 A): bei Sturzbrechern deckt die Walze nach dem Aufschlag die ganze Front
     * (ws_feld.comp, Dauer des Brechens mit der Welle mitgeführt, ab {@link #nachAb} s); 0 aus (wie bis WS4e). Seit WS4f2 zählt
     * die Dauer nur am Kamm, die Front nimmt die ihres Kamms; nach dem Aufschlag bleibt die Walze 2 … 4 s, auch wenn der Löser
     * nicht mehr bricht (Schwall).
     */
    public volatile double walzeNach = 1, nachAb = 0.5;
    /** Seit WS4f (WSF69 A): Trübe der Brandung, Anstieg (1/s; 0 aus, wie bis WS4e) und Zeit des Absinkens (s) [G]. */
    // seit WS4g (Werkbuch Wellenstudio 26, WSF71 A): Vorgabe aus – die Trübe half über Sand und schadete im tieferen Wasser
    // (Befund B108, im Mittel etwas schlechter); an mit 1/1,5 (studio.truebe=an)
    public volatile double truebeQuelle = 0, truebeTau = 60;
    /**
     * Seit WH1b: Schaumkronen aus dem Wind – Anteil der Fläche (0 aus; lauf.Studiofenster nach Monahan und O'Muircheartaigh),
     * Hs (m), Ruhewasser (m NHN), Laufrichtung des Seegangs im Gitter (Grad gegen +ξ), Phasengeschwindigkeit (m/s).
     */
    public double kappe = 0, hsKappe = 1, wasserstand = 0, kappenRichtung = 0, kappenTempo = 5;
    /**
     * Seit WSF53 A (Werkbuch Wellenstudio 18): Gewicht der Schaumkronen im flachen Wasser (ws_feld.comp, kammK, wo keine Lage auf
     * der Welle bestimmt ist): das Mittel über eine Sinuswelle, 0,60; 1 wie bis WSF26f (dort lag jede flache Zelle auf dem Kamm).
     */
    public double kammFlach = 0.60;
    /**
     * Seit WSF56 A (Werkbuch Wellenstudio 19): Faktor auf den Anteil der Flecken (0,3 W); lauf.Studiofenster führt ihn nach dem
     * Setzen nach, bis der frische Schaum aus Schaumkronen in der Mitte des Fensters W trifft. 1: die feste Eichung von WH1g.
     */
    public double kappenFaktor = 1;
    /** Seit WH1c: Breite der Erzeugungszone am seeseitigen Rand (m); dort bricht nichts (0: wie bisher). */
    public double zoneRand = 0;
    /** Seit WH1d: Lebensdauer einer Schaumkrone (s; lauf.Studiofenster: rund eine Periode) [G]. */
    public double tauKappe = 5;
    /**
     * Seit WH4c (WSF38 A): Zeit des alten Schaums aus Schaumkronen (s) – nach 5 s bleibt ein Zwölftel. Der Schaum der Brandung
     * vergeht weiter mit {@link #tauAlt} [G].
     */
    public double tauAltKappe = 2.0;

    // ------------------------------------------------------------------ seit WSF26: Kämme und Form der Lippe

    /** Kämme je Zeile (ws_kamm.comp, ws_form.glsl); Höhe Kamm − Tal, ab der ein Lauf junger Brecher zählt (m) [G]. */
    public static final int KAEMME = 4;
    public static final double H_MIN = 0.15;                                 // seit WSF48 A (bis WSF26 0,3)
    /** Seit WSF49 A: Streuung der Fallzeit und der Reichweite der Lippe längs des Kamms (Anteil) [G]. */
    public double streuZeit = 0.15, streuReichweite = 0.20;
    /**
     * Seit WSF26 (WSF43 A): Brechertyp des Orts nach Battjes ({@link Brecherform#typ}): {@link Brecherform#STURZ} volle Lippe,
     * sonst keine (seit WSF47 A auch keine Krause beim {@link Brecherform#SCHWALL}: sie lag unter der breiten Front des Lösers
     * und kostete bis 4,6 ms; Schwallbrecher zeigen ihr Weiß über Walze und Schaum). Der Ort setzt ihn.
     */
    public int brecher = Brecherform.SCHWALL;
    /** Seit WSF26 (L7): Übergang am Rand des Fensters (m; seeseitig, an den Seiten, landwärts; 0 kein), wie die Auflage. */
    public double bandSee = 0, bandSeite = 0, bandOst = 0;
    /** Kämme im Wechsel (das vorige Bild gibt das Alter), Tafel der Form (Lippenform). */
    private final Puffer[] kamm = new Puffer[2];
    public final Puffer tafel;
    private final Kernel kKamm;
    private final long[] satzKamm = new long[2];
    private int kammJetzt;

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
        k = Kernel.lade(g, "/com/dan/render/wellenstudio/ws_feld.comp", 128, null, Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER);
        satz = k.satz(zustand, feld, gedaechtnis);
        // seit WSF26
        for (int i = 0; i < 2; i++) {
            kamm[i] = Puffer.speicher(g, konto, "Studio, Kämme " + i, 48L * KAEMME * ny);
            kamm[i].nullen();
        }
        float[] t = Lippenform.tafel();
        tafel = Puffer.speicher(g, konto, "Studio, Form der Lippe", 4L * t.length);
        tafel.schreibe(t);
        kKamm = Kernel.lade(g, "/com/dan/render/wellenstudio/ws_kamm.comp", 80, null, Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER);
        satzKamm[0] = kKamm.satz(feld, kamm[1], kamm[0]);
        satzKamm[1] = kKamm.satz(feld, kamm[0], kamm[1]);
    }

    /** Seit WSF26: die Kämme des letzten Schritts (je Zeile {@link #KAEMME}, je drei vec4; ws_form.glsl). */
    public Puffer kamm() { return kamm[kammJetzt]; }

    /** Seit WSF26: die Kämme des letzten Schritts für Prüfungen, 12 floats je Kamm (ws_form.glsl), Zeile für Zeile. */
    public float[] kaemme() {
        int m = 12 * KAEMME * ny;
        ByteBuffer b = memAlloc(4 * m).order(ByteOrder.nativeOrder());
        try {
            kamm[kammJetzt].lies(b, 0);
            float[] r = new float[m];
            b.asFloatBuffer().get(r);
            return r;
        } finally {
            memFree(b);
        }
    }

    /** Seit WSF26: alle vier vec4 je Zelle (A, B, C, D wie ws_feld.comp) aus dem letzten Schritt, für Prüfungen. */
    public float[] felder() {
        ByteBuffer b = memAlloc((int) (64L * n)).order(ByteOrder.nativeOrder());
        try {
            feld.lies(b, 0);
            float[] r = new float[16 * n];
            b.asFloatBuffer().get(r);
            return r;
        } finally {
            memFree(b);
        }
    }

    public int nx() { return nx; }
    public int ny() { return ny; }

    /** Beim nächsten Schritt alles neu (kein Schaum, Nässe nach dem Wasser). */
    public void neu() { anfang = true; }

    /** Ein Schritt um dt (Modellzeit seit dem letzten). */
    public void schritt(Ablauf a, double dt) {
        ByteBuffer p = memAlloc(128).order(ByteOrder.nativeOrder());
        zeitK = (zeitK + dt) % 3600;
        try {
            double rk = Math.toRadians(kappenRichtung);
            p.putFloat(64, (float) kappe).putFloat(68, (float) hsKappe).putFloat(72, (float) wasserstand).putFloat(76, (float) zeitK);
            p.putFloat(80, (float) Math.cos(rk)).putFloat(84, (float) Math.sin(rk)).putFloat(88, (float) kappenTempo).putFloat(92, (float) zoneRand);
            p.putFloat(96, (float) (kappe > 1e-4 ? schwelle(fleckAnteil(kappe * kappenFaktor)) : 2)).putFloat(100, (float) tauKappe).putFloat(104, (float) tauAltKappe).putFloat(108, (float) kammFlach);   // seit WH1d, WH4c; seit WSF53
            p.putInt(0, nx).putInt(4, ny).putInt(8, n).putInt(12, fach);
            p.putFloat(16, (float) dt).putFloat(20, (float) dx).putFloat(24, (float) dy).putFloat(28, periodisch ? 1f : 0f);
            p.putFloat(32, (float) tauFrisch).putFloat(36, (float) tauAlt).putFloat(40, (float) tauNass).putFloat(44, (float) quelle);
            p.putFloat(48, anfang ? 1f : 0f).putFloat(52, (float) weissFaktor).putFloat(56, (float) walzeAb).putFloat(60, (float) walzeVoll);
            p.putFloat(112, brecher == Brecherform.STURZ ? (float) walzeNach : 0f).putFloat(116, (float) nachAb)   // seit WS4f
                    .putFloat(120, (float) truebeQuelle).putFloat(124, (float) truebeTau);
            a.rechne("Studio, Feld", k, satz, p, Kernel.gruppen(n, 64), 1, 1, new Mittel[] {zustand, gedaechtnis}, new Mittel[] {feld, gedaechtnis});
            // seit WSF26: Kämme mit Alter (aus dem vorigen Bild), Fortschritt und Stärke der Lippe
            int vor = kammJetzt;
            kammJetzt = 1 - kammJetzt;
            p.clear();
            int typ = brecher == Brecherform.STURZ ? 0 : 2;                   // seit WSF47 A ohne Krause (1)
            p.putInt(0, nx).putInt(4, ny).putInt(8, KAEMME).putInt(12, anfang ? 1 : 0);
            p.putFloat(16, (float) this.dx).putFloat(20, (float) this.dy).putFloat(24, (float) H_MIN).putFloat(28, (float) wasserstand);
            p.putFloat(32, (float) dt).putFloat(36, typ).putFloat(40, (float) bandSee).putFloat(44, (float) bandSeite);
            p.putFloat(48, (float) bandOst).putFloat(52, (float) (nx * this.dx)).putFloat(56, (float) (ny * this.dy)).putFloat(60, periodisch ? 1f : 0f);
            p.putFloat(64, (float) zeitK).putFloat(68, (float) streuZeit).putFloat(72, (float) streuReichweite).putFloat(76, 0f);   // seit WSF49
            p.limit(80);
            a.rechne("Studio, Kämme", kKamm, satzKamm[kammJetzt], p, Kernel.gruppen(ny, 64), 1, 1, new Mittel[] {feld, kamm[vor]}, new Mittel[] {kamm[kammJetzt]});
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
    private final long[] satzSwash = new long[2];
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
            // seit WSF26 mit Kämmen und Form der Lippe (die Röhre im Bild, ws_form.glsl); Push 48 Byte (dx)
            kSwash = Kernel.lade(g, "/com/dan/render/wellenstudio/ws_swash.comp", 48, null, Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER,
                    Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER);
            swash = Puffer.speicher(g, konto, "Studio, Bild für die Anwendung", 16L * (n + ny));
            swash.nullen();
            satzSwash[0] = kSwash.satz(feld, swash, kamm[0], tafel);
            satzSwash[1] = kSwash.satz(feld, swash, kamm[1], tafel);
        }
        ByteBuffer p = memAlloc(48).order(ByteOrder.nativeOrder());
        try {
            long sz = satzSwash[kammJetzt];
            p.putInt(0, nx).putInt(4, ny).putInt(8, n).putInt(12, 0);
            p.putFloat(16, (float) s).putFloat(20, (float) zeit).putFloat(24, (float) tauNass).putFloat(28, (float) nassSaum);
            p.putFloat(32, (float) dx).putFloat(36, 0f).putFloat(40, 0f).putFloat(44, 0f);
            a.rechne("Studio, Bild für die Anwendung", kSwash, sz, p, Kernel.gruppen(n, 64), 1, 1, new Mittel[] {feld, kamm[kammJetzt], tafel}, new Mittel[] {swash});
            p.putInt(12, 1);
            a.rechne("Studio, Spülsaum", kSwash, sz, p, Kernel.gruppen(ny, 64), 1, 1, new Mittel[] {feld}, new Mittel[] {swash});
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
        kKamm.close();
        kamm[0].close();
        kamm[1].close();
        tafel.close();
    }
}
