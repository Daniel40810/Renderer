package com.dan.physics.gang;

import java.util.Arrays;

/**
 * Sucht den schnellsten Weg über das begehbare Gelände (HalligHooge Werkbuch 194, FG2, F324 A): A* auf einem Gitter von
 * {@link #ZELLE} m über der {@link Umwelt}, zur Laufzeit, ohne ein Wegenetz. Kein Bild, keine Bühne.
 * <ul>
 * <li><b>Kosten</b> einer Kante: ihre Gehzeit, Länge durch Tempo. Das Tempo ist das des {@link Geher}s: Tobler am Hang
 * zwischen den beiden Zellen, mal Belag und Wasser ({@link Tempo#tempo}); mit dem Rad auf Wegen {@link Tempo#rad}. So
 * bleibt der Weg von selbst auf Asphalt und Klinker, wo sich das lohnt, und kürzt über die Fenne ab, wo nicht.</li>
 * <li><b>Gesperrt</b> ist eine Zelle, in deren Mitte ein Mensch nicht stehen kann ({@link Geher#stehbar}: Haus, Graben,
 * Wasser über {@link Tempo#TIEFE_MAX} m); gesperrt ist eine Kante, an der der Boden um mehr als {@link Geher#KANTE} m
 * springt. Steht neben einer der beiden Zellen etwas Gesperrtes oder liegt ein Hindernis im Kreis von {@link #ENG_KREIS} m
 * um ihre Mitte, werden auf der Kante Punkte im Abstand von höchstens 0,5 m geprüft: So springt kein Weg über eine dünne
 * Wand oder einen schmalen Graben.</li>
 * <li><b>Schätzung</b> bis zum Ziel: Luftlinie durch das größte Tempo der Gangart ({@link Tempo#hoechstens}); sie
 * überschätzt nie, der Weg ist der schnellste auf dem Gitter.</li>
 * <li><b>Feld:</b> das Rechteck um Start und Ziel, nach allen Seiten um {@link #RAND} m größer; ist es größer als
 * {@link #ZELLEN_MAX} Zellen, schrumpft der Rand, bis auf {@link #RAND_MIN} m. Ohne Weg im Feld sucht sie einmal mit
 * {@link #RAND_WEIT} m. Gibt es auch dann keinen (das Ziel liegt hinter Gräben oder Wasser), führt der Weg an den
 * erreichbaren Ort, der dem Ziel am nächsten liegt ({@link Weg#fehlt}), wenn der wenigstens {@link #NAEHER} m näher liegt als
 * der Start.</li>
 * <li><b>Insel:</b> Vor der Suche wird vom Ziel aus geflutet (höchstens {@link #INSEL_MAX} Zellen). Erreicht die Flut weder
 * den Start noch den Rand des Felds, liegt das Ziel auf einer Insel; dann endet die Suche, sobald sie über
 * {@link #STILL_MAX} Zellen dem Ziel nicht näher gekommen ist, und führt an den nächsten erreichten Ort.</li>
 * <li><b>Begradigen:</b> Die Treppen des Gitters werden zu geraden Stücken, wo die Gerade begehbar ist (alle
 * {@link #TASTEN} m geprüft) und nicht länger dauert als das Stück, das sie ersetzt.</li>
 * </ul>
 * Die Suche fragt die Umwelt in ihrem Faden; sie ist mit {@link #abbruch} von außen zu beenden. Eine Wegsuche je Faden.
 */
public final class Wegsuche {
    public static final String VERSION = "0.1";
    /** Weite des Gitters (m). */
    public static final double ZELLE = 1.0;
    /** Rand um Start und Ziel (m) [G] und sein kleinster Wert, wenn das Feld sonst zu groß wäre. */
    public static final double RAND = 400, RAND_MIN = 60;
    /** Findet die Suche im ersten Feld keinen Weg, sucht sie einmal mit diesem Rand (m) [G]: Mancher Weg holt weit aus. */
    public static final double RAND_WEIT = 1200;
    /** Ein Weg, der das Ziel nicht erreicht, muss ihm wenigstens so viel näher kommen (m) [G]. */
    public static final double NAEHER = 10;
    /**
     * Vor der Suche wird vom Ziel aus geflutet, höchstens so viele Zellen: Endet die Flut vorher, ohne den Start und ohne den
     * Rand des Felds zu treffen, liegt das Ziel auf einer Insel hinter Gräben oder Wasser (Lauf FG2: ohne dies rechnete die
     * Suche nach einem solchen Ziel 14 s, weil sie erst das ganze Feld absuchen musste).
     */
    public static final int INSEL_MAX = 150_000;
    /** Liegt das Ziel auf einer Insel, endet die Suche, wenn sie über so viele Zellen dem Ziel nicht näher gekommen ist [G]. */
    public static final int STILL_MAX = 600_000;
    /** Größtes Feld (Zellen): 13 Byte je Zelle. */
    public static final int ZELLEN_MAX = 16_000_000;
    /** Liegt in diesem Kreis um die Mitte einer Zelle ein Hindernis (m), werden ihre Kanten genau geprüft. */
    public static final double ENG_KREIS = 0.75;
    /** Abstand der Punkte beim Begradigen (m). */
    public static final double TASTEN = 0.25;
    /** Umkreis (m), in dem für Start und Ziel ein Ort zum Stehen gesucht wird. */
    public static final double UMKREIS = 25;

    /**
     * Ein gefundener Weg: die Linie (Ost, Nord), ihre Länge (m), die Gehzeit (s), der Anteil der Länge auf Wegen und
     * Graswegen, die Zahl der geöffneten Zellen, die Rechenzeit (ms) und was bis zum gewünschten Ziel fehlt (m Luftlinie;
     * 0: erreicht. Über 0 endet der Weg am nächsten erreichbaren Ort: dahinter liegen Gräben oder Wasser).
     */
    public record Weg(double[] ost, double[] nord, double laenge, double dauer, double aufWegen, int zellen, double ms, double fehlt) {
        /** Länge der Linie bis zum Punkt i (m). */
        public double[] strecke() {
            double[] s = new double[ost.length];
            for (int i = 1; i < s.length; i++) s[i] = s[i - 1] + Math.hypot(ost[i] - ost[i - 1], nord[i] - nord[i - 1]);
            return s;
        }
    }

    private final Umwelt u;
    private final double halbmesser, grenze;
    private final Gangart art;
    /** Tempo des Rads auf ebenem Weg (m/s). */
    public double radTempo = Tempo.RAD;
    /** Von außen gesetzt: Die Suche hört beim nächsten Blick auf und liefert null. */
    public volatile boolean abbruch;
    /** Nach einer Suche ohne Weg: warum („kein Platz am Ziel“, „kein Weg“, „abgebrochen“ …); sonst null. */
    public String grund;

    // das Feld
    private double x0, y0;
    private int nx, ny;
    private float[] g, hoehe, mal;
    private byte[] von, stand;
    private static final byte FREI = 1, ZU = 2, FERTIG = 4, ENG = 8, WEIT = 16, INSEL = 32;
    private static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1}, DY = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final double W2 = Math.sqrt(2);
    // Tobler in Stufen der Steigung von 1/256, −2 … 2
    private static final float[] TOBLER = new float[1025];
    static {
        for (int i = 0; i < TOBLER.length; i++) TOBLER[i] = (float) Tempo.tobler((i - 512) / 256.0);
    }

    private double[] hz2 = new double[64], mz2 = new double[64];

    // der Haufen: Zellen nach f = g + Schätzung
    private int[] hz = new int[1 << 12];
    private float[] hf = new float[1 << 12];
    private int hn;

    /**
     * @param u          die Welt (in diesem Faden gefragt)
     * @param halbmesser der Halbmesser der Person (m)
     * @param grenze     die Grenze des Stands (m²/s, {@link Stand#grenze})
     * @param art        zu Fuß oder mit dem Rad
     */
    public Wegsuche(Umwelt u, double halbmesser, double grenze, Gangart art) {
        this.u = u;
        this.halbmesser = halbmesser;
        this.grenze = grenze;
        this.art = art;
    }

    /**
     * Der schnellste Weg von (o0, n0) nach (o1, n1); Start und Ziel werden auf den nächsten Ort gelegt, an dem man stehen
     * kann ({@link #UMKREIS}). Null ohne Weg, dann sagt {@link #grund}, warum.
     */
    public Weg suche(double o0, double n0, double o1, double n1) {
        long t0 = System.nanoTime();
        grund = null;
        double[] a = Geher.platz(u, halbmesser, grenze, o0, n0, UMKREIS), b = Geher.platz(u, halbmesser, grenze, o1, n1, UMKREIS);
        if (a == null) { grund = "kein Platz am Start"; return null; }
        if (b == null) { grund = "kein Platz am Ziel"; return null; }
        Weg w = suche(a, b, RAND, t0, false);
        if (w == null && "kein Weg".equals(grund)) {
            grund = null;
            w = suche(a, b, RAND_WEIT, t0, true);
        }
        return w;
    }

    private Weg suche(double[] a, double[] b, double rand, long t0, boolean naechster) {
        double bx = Math.abs(a[0] - b[0]), by = Math.abs(a[1] - b[1]);
        while ((bx + 2 * rand) * (by + 2 * rand) / (ZELLE * ZELLE) > ZELLEN_MAX && rand > RAND_MIN) rand = Math.max(RAND_MIN, rand * 0.7);
        if ((bx + 2 * rand) * (by + 2 * rand) / (ZELLE * ZELLE) > ZELLEN_MAX) { grund = "zu weit"; return null; }
        x0 = Math.floor(Math.min(a[0], b[0]) - rand);
        y0 = Math.floor(Math.min(a[1], b[1]) - rand);
        nx = (int) Math.ceil((Math.max(a[0], b[0]) + rand - x0) / ZELLE);
        ny = (int) Math.ceil((Math.max(a[1], b[1]) + rand - y0) / ZELLE);
        int n = nx * ny;
        g = new float[n];
        hoehe = new float[n];
        mal = new float[n];
        von = new byte[n];
        stand = new byte[n];
        Arrays.fill(g, Float.MAX_VALUE);
        hn = 0;
        int s = zelle(a[0], a[1]), z = zelle(b[0], b[1]);
        // die Zellen von Start und Ziel gelten als frei: dort steht man
        for (int c : new int[] {s, z}) if (!frei(c)) { stand[c] = FREI; hoehe[c] = (float) u.boden(mx(c), my(c)); mal[c] = (float) malAm(mx(c), my(c)); }
        double vmax = Tempo.hoechstens(art, radTempo);
        double zx = mx(z), zy = my(z);
        g[s] = 0;
        von[s] = -1;
        rein(s, (float) (Math.hypot(mx(s) - zx, my(s) - zy) / vmax));
        int offen = 0, nah = s, nahBei = 0;
        double nahWeit = Math.hypot(mx(s) - zx, my(s) - zy), startWeit = nahWeit;
        boolean da = false;
        // liegt das Ziel auf einer Insel hinter Gräben oder Wasser? Dann führt der Weg an den nächsten Ort, ohne das Feld abzusuchen
        boolean umschlossen = s != z && insel(z, s) == 0;
        if (umschlossen) naechster = true;
        while (hn > 0) {
            if ((offen & 1023) == 0 && (abbruch || Thread.currentThread().isInterrupted())) { grund = "abgebrochen"; frei(); return null; }
            int c = raus();
            if ((stand[c] & FERTIG) != 0) continue;
            stand[c] |= FERTIG;
            offen++;
            if (c == z) { da = true; break; }
            int ci = c % nx, cj = c / nx;
            double weit = Math.hypot(x0 + (ci + 0.5) * ZELLE - zx, y0 + (cj + 0.5) * ZELLE - zy);
            if (weit < nahWeit) { nahWeit = weit; nah = c; nahBei = offen; }
            if (umschlossen && offen - nahBei > STILL_MAX) break;
            boolean eng = eng(c);
            float hc = hoehe[c], mc = mal[c], gc = g[c];
            for (int k = 0; k < 8; k++) {
                int i = ci + DX[k], j = cj + DY[k];
                if (i < 0 || j < 0 || i >= nx || j >= ny) continue;
                int d = j * nx + i;
                if ((stand[d] & FERTIG) != 0 || !geht(c, ci, cj, k, eng)) continue;
                double l = (k & 1) == 0 ? ZELLE : W2 * ZELLE;
                double dh = hoehe[d] - hc;
                double t = l / tobler(dh / l) * 0.5 * (1.0 / mc + 1.0 / mal[d]);
                float neu = (float) (gc + t);
                if (neu < g[d]) {
                    g[d] = neu;
                    von[d] = (byte) k;
                    rein(d, (float) (neu + Math.hypot(mx(d) - zx, my(d) - zy) / vmax));
                }
            }
        }
        double fehlt = 0;
        if (!da) {
            // kein Weg bis ans Ziel: im weiten Feld bis an den erreichbaren Ort, der ihm am nächsten liegt
            if (!naechster || nahWeit > startWeit - NAEHER) { grund = "kein Weg"; frei(); return null; }
            z = nah;
            b = new double[] {mx(z), my(z)};
            fehlt = nahWeit;
        }
        // zurück vom Ziel zum Start
        int laenge = 1;
        for (int c = z; c != s; c -= DX[von[c]] + nx * DY[von[c]]) laenge++;
        double[] po = new double[laenge], pn = new double[laenge];
        int q = laenge - 1;
        for (int c = z; ; c -= DX[von[c]] + nx * DY[von[c]]) {
            po[q] = mx(c);
            pn[q] = my(c);
            q--;
            if (c == s) break;
        }
        // Start und Ziel genau, wenn die ersten und letzten Stücke dann noch gehen
        if (laenge >= 2 && gerade(a[0], a[1], po[1], pn[1])) { po[0] = a[0]; pn[0] = a[1]; }
        else if (gerade(a[0], a[1], po[0], pn[0])) { po = vorn(po, a[0]); pn = vorn(pn, a[1]); }
        int m = po.length;
        if (m >= 2 && gerade(po[m - 2], pn[m - 2], b[0], b[1])) { po[m - 1] = b[0]; pn[m - 1] = b[1]; }
        else if (gerade(po[m - 1], pn[m - 1], b[0], b[1])) { po = hinten(po, b[0]); pn = hinten(pn, b[1]); }
        double[][] gl = begradige(po, pn);
        frei();
        if (gl == null) { grund = "abgebrochen"; return null; }
        double lang = 0, dauer = 0, wege = 0;
        for (int i = 0; i + 1 < gl[0].length; i++) {
            double[] w = zeit(gl[0][i], gl[1][i], gl[0][i + 1], gl[1][i + 1]);
            if (w == null) {                                                 // eine Kante des Gitters, die das feine Tasten nicht nimmt
                double l = Math.hypot(gl[0][i + 1] - gl[0][i], gl[1][i + 1] - gl[1][i]);
                w = new double[] {l, l / Tempo.EBEN, 0};
            }
            lang += w[0];
            dauer += w[1];
            wege += w[2];
        }
        return new Weg(gl[0], gl[1], lang, dauer, lang > 0 ? wege / lang : 0, offen, (System.nanoTime() - t0) / 1e6, fehlt);
    }

    private void frei() { g = hoehe = mal = null; von = stand = null; }

    private static double[] vorn(double[] a, double v) {
        double[] b = new double[a.length + 1];
        b[0] = v;
        System.arraycopy(a, 0, b, 1, a.length);
        return b;
    }

    private static double[] hinten(double[] a, double v) {
        double[] b = Arrays.copyOf(a, a.length + 1);
        b[a.length] = v;
        return b;
    }

    private int zelle(double o, double n) {
        int i = Math.max(0, Math.min(nx - 1, (int) Math.floor((o - x0) / ZELLE))), j = Math.max(0, Math.min(ny - 1, (int) Math.floor((n - y0) / ZELLE)));
        return j * nx + i;
    }

    private double mx(int c) { return x0 + (c % nx + 0.5) * ZELLE; }

    private double my(int c) { return y0 + (c / nx + 0.5) * ZELLE; }

    private static double tobler(double s) {
        int i = (int) Math.round(s * 256) + 512;
        return TOBLER[Math.max(0, Math.min(TOBLER.length - 1, i))];
    }

    /** Ist die Zelle frei? Beim ersten Mal gefragt: stehbar, dazu Höhe und der Faktor des Tempos. */
    private boolean frei(int c) {
        byte s = stand[c];
        if ((s & (FREI | ZU)) != 0) return (s & FREI) != 0;
        double x = mx(c), y = my(c);
        if (!Geher.stehbar(u, halbmesser, grenze, x, y)) {
            stand[c] |= ZU;
            return false;
        }
        stand[c] |= FREI;
        hoehe[c] = (float) u.boden(x, y);
        mal[c] = (float) malAm(x, y);
        return true;
    }

    /** Geht es von der freien Zelle c (Spalte ci, Zeile cj) zum Nachbarn k? Frei, ohne Kante, nicht schräg um eine Ecke, die Kante geprüft, wo es eng ist. */
    private boolean geht(int c, int ci, int cj, int k, boolean eng) {
        int i = ci + DX[k], j = cj + DY[k];
        if (i < 0 || j < 0 || i >= nx || j >= ny) return false;
        int d = j * nx + i;
        if (!frei(d)) return false;
        if (Math.abs(hoehe[d] - hoehe[c]) > Geher.KANTE) return false;
        if ((k & 1) == 1 && (!frei(cj * nx + i) || !frei(j * nx + ci))) return false;   // nicht schräg um eine Ecke
        return !((eng || eng(d)) && !kante(c, d, (k & 1) == 0 ? 1 : 2));
    }

    /**
     * Flutet vom Ziel z aus, höchstens {@link #INSEL_MAX} Zellen: 1, wenn die Flut den Start s erreicht; 0, wenn sie endet, ohne
     * ihn und ohne den Rand des Felds zu treffen (das Ziel liegt auf einer Insel); −1, wenn sie vorher abbricht oder den Rand
     * trifft (offen).
     */
    private int insel(int z, int s) {
        int[] q = new int[1 << 12];
        int kopf = 0, ende = 0;
        q[ende++] = z;
        stand[z] |= INSEL;
        boolean rand = false;
        while (kopf < ende) {
            if (ende > INSEL_MAX) return -1;
            if ((kopf & 4095) == 0 && (abbruch || Thread.currentThread().isInterrupted())) return -1;
            int c = q[kopf++], ci = c % nx, cj = c / nx;
            if (c == s) return 1;
            if (ci == 0 || cj == 0 || ci == nx - 1 || cj == ny - 1) rand = true;
            boolean eng = eng(c);
            for (int k = 0; k < 8; k++) {
                int i = ci + DX[k], j = cj + DY[k];
                if (i < 0 || j < 0 || i >= nx || j >= ny) continue;
                int d = j * nx + i;
                if ((stand[d] & INSEL) != 0 || !geht(c, ci, cj, k, eng)) continue;
                stand[d] |= INSEL;
                if (ende == q.length) q = Arrays.copyOf(q, 2 * ende);
                q[ende++] = d;
            }
        }
        return rand ? -1 : 0;
    }

    /** Steht neben der Zelle etwas Gesperrtes (oder der Rand des Felds)? Dann werden ihre Kanten genau geprüft. */
    private boolean eng(int c) {
        byte s = stand[c];
        if ((s & (ENG | WEIT)) != 0) return (s & ENG) != 0;
        int ci = c % nx, cj = c / nx;
        boolean e = ci == 0 || cj == 0 || ci == nx - 1 || cj == ny - 1;
        for (int k = 0; k < 8 && !e; k++) if (!frei(c + DX[k] + nx * DY[k])) e = true;
        // eine dünne Wand genau zwischen den Mitten sperrt keine Zelle: darum auch der weitere Kreis um die Mitte
        if (!e && !u.begehbar(mx(c), my(c), ENG_KREIS)) e = true;
        stand[c] |= e ? ENG : WEIT;
        return e;
    }

    /** Tempo am Ort durch Tobler: Belag und Wasser, mit dem Rad auf Wegen sein Verhältnis zum Gehen. */
    private double malAm(double x, double y) {
        Belag b = u.belag(x, y);
        double[] w = u.wasser(x, y);
        double d = w == null ? 0 : Math.max(0, w[0]);
        return Tempo.tempo(art, 0, b, d, false, 1, radTempo) / Tempo.tobler(0);
    }

    /** Sind die Punkte auf der Kante zwischen zwei Zellen begehbar (teile − 1 … Punkte zwischen den Mitten)? */
    private boolean kante(int c, int d, int teile) {
        double ax = mx(c), ay = my(c), bx = mx(d), by = my(d);
        for (int i = 1; i <= teile; i++) {
            double t = (double) i / (teile + 1);
            if (!u.begehbar(ax + t * (bx - ax), ay + t * (by - ay), halbmesser)) return false;
        }
        return true;
    }

    /** Ist die Gerade begehbar: alle {@link #TASTEN} m stehbar, ohne Kante? */
    private boolean gerade(double ax, double ay, double bx, double by) { return zeit(ax, ay, bx, by) != null; }

    /** Länge (m), Gehzeit (s) und Länge auf Wegen (m) der Geraden; null, wenn sie nicht begehbar ist. */
    private double[] zeit(double ax, double ay, double bx, double by) {
        double l = Math.hypot(bx - ax, by - ay);
        if (l < 1e-9) return new double[] {0, 0, 0};
        int n = Math.max(1, (int) Math.ceil(l / TASTEN));
        double dl = l / n, t = 0, wege = 0;
        if (hz2.length < n + 1) { hz2 = new double[2 * n + 2]; mz2 = new double[2 * n + 2]; }
        double[] h = hz2, m = mz2;
        for (int i = 0; i <= n; i++) {
            double x = ax + (bx - ax) * i / n, y = ay + (by - ay) * i / n;
            if (i > 0 && i < n && !Geher.stehbar(u, halbmesser, grenze, x, y)) return null;
            h[i] = u.boden(x, y);
            if (i > 0 && Math.abs(h[i] - h[i - 1]) > Geher.KANTE) return null;
            Belag b = u.belag(x, y);
            double[] w = u.wasser(x, y);
            m[i] = Tempo.tempo(art, 0, b, w == null ? 0 : Math.max(0, w[0]), false, 1, radTempo) / Tempo.tobler(0);
            if (b == Belag.WEG || b == Belag.GRASWEG) wege += i == 0 || i == n ? dl / 2 : dl;
        }
        // die Steigung wie beim Geher über 1 m nach vorn und hinten (eine Stufe von 0,5 m ist kein Hang von 200 %)
        int k = Math.max(1, (int) Math.round(1 / dl));
        for (int i = 0; i < n; i++) {
            int i0 = Math.max(0, i - k + 1), i1 = Math.min(n, i + k);
            t += dl / tobler((h[i1] - h[i0]) / ((i1 - i0) * dl)) * 0.5 * (1 / m[i] + 1 / m[i + 1]);
        }
        return new double[] {l, t, wege};
    }

    /**
     * Begradigt die Treppe: von jedem Punkt aus das fernste Stück voraus, das als Gerade begehbar ist und nicht länger dauert
     * als die Treppe dazwischen. Null bei Abbruch.
     */
    private double[][] begradige(double[] po, double[] pn) {
        int n = po.length;
        if (n <= 2) return new double[][] {po, pn};
        // Gehzeit der Treppe bis zum Punkt i
        double[] tz = new double[n];
        for (int i = 1; i < n; i++) {
            double[] w = zeit(po[i - 1], pn[i - 1], po[i], pn[i]);
            tz[i] = tz[i - 1] + (w == null ? Math.hypot(po[i] - po[i - 1], pn[i] - pn[i - 1]) / Tempo.EBEN : w[1]);
        }
        double[] ao = new double[n], an = new double[n];
        int m = 0, i = 0;
        ao[0] = po[0];
        an[0] = pn[0];
        m = 1;
        while (i < n - 1) {
            if (abbruch || Thread.currentThread().isInterrupted()) return null;
            // erst in großen Sprüngen voraus, dann zwischen dem letzten guten und dem ersten schlechten halbieren
            int gut = i + 1, schritt = 2;
            int schlecht = -1;
            while (gut < n - 1) {
                int j = Math.min(n - 1, i + schritt);
                if (j <= gut) { schritt *= 2; continue; }
                double[] w = zeit(po[i], pn[i], po[j], pn[j]);
                if (w != null && w[1] <= (tz[j] - tz[i]) * 1.0005 + 1e-6) {
                    gut = j;
                    schritt *= 2;
                    if (schritt > 400) break;                                 // gerade Stücke höchstens rund 400 m am Stück
                } else {
                    schlecht = j;
                    break;
                }
            }
            if (schlecht > gut + 1) {
                int lo = gut, hi = schlecht;
                while (hi - lo > 1) {
                    int mi = (lo + hi) / 2;
                    double[] w = zeit(po[i], pn[i], po[mi], pn[mi]);
                    if (w != null && w[1] <= (tz[mi] - tz[i]) * 1.0005 + 1e-6) lo = mi;
                    else hi = mi;
                }
                gut = lo;
            }
            ao[m] = po[gut];
            an[m] = pn[gut];
            m++;
            i = gut;
        }
        return new double[][] {Arrays.copyOf(ao, m), Arrays.copyOf(an, m)};
    }

    // ------------------------------------------------------------------ Haufen

    private void rein(int zelle, float f) {
        if (hn == hz.length) {
            hz = Arrays.copyOf(hz, 2 * hn);
            hf = Arrays.copyOf(hf, 2 * hn);
        }
        int i = hn++;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (hf[p] <= f) break;
            hz[i] = hz[p];
            hf[i] = hf[p];
            i = p;
        }
        hz[i] = zelle;
        hf[i] = f;
    }

    private int raus() {
        int oben = hz[0];
        hn--;
        if (hn > 0) {
            int z = hz[hn];
            float f = hf[hn];
            int i = 0;
            while (true) {
                int l = 2 * i + 1, r = l + 1;
                if (l >= hn) break;
                int k = r < hn && hf[r] < hf[l] ? r : l;
                if (hf[k] >= f) break;
                hz[i] = hz[k];
                hf[i] = hf[k];
                i = k;
            }
            hz[i] = z;
            hf[i] = f;
        }
        return oben;
    }
}
