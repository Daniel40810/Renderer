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
 * <li><b>Weit ins Watt</b> (seit FG3, Werkbuch 196): Liegen Start und Ziel über {@link #GROB_AB} m auseinander und einer
 * von beiden im Watt oder auf Sand, sucht sie zuerst auf einem Gitter von {@link #GROB} m und dann auf dem feinen Gitter
 * nur im Streifen von {@link #STREIFEN} m um diesen Weg. Was der Weg ist, entscheidet das feine Gitter; findet es im
 * Streifen keinen, sucht sie wie sonst im ganzen Feld. (Lauf FG2: 6 bis 12 s für einen Weg weit ins trockene Watt.)</li>
 * <li><b>Schmale Stege</b> (seit FG3): Endet der Weg näher als {@link #FEIN_AB} m vor dem Ziel oder gibt es vom Start gar
 * keinen, sucht sie dort auf einem Gitter von {@link #FEIN} m weiter: Ein Steg, schmaler als das Gitter von 1 m, hat sonst
 * keine freie Zelle.</li>
 * <li><b>Rad</b> (seit FG3): am Hang nach der Leistung ({@link Tempo#radFahrt}), wo beide Zellen einer Kante Weg sind.</li>
 * </ul>
 * Die Suche fragt die Umwelt in ihrem Faden; sie ist mit {@link #abbruch} von außen zu beenden. Eine Wegsuche je Faden.
 */
public final class Wegsuche {
    public static final String VERSION = "0.2";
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
    /** Seit FG3: das grobe Gitter (m), ab welcher Luftlinie (m) [G], und der Streifen um den groben Weg (m) [G]. */
    public static final double GROB = 2.0, GROB_AB = 600, STREIFEN = 30;
    /** Seit FG3: das feine Gitter für schmale Stege (m), bis zu welchem Rest (m) [G], und sein Rand (m) [G]. */
    public static final double FEIN = 0.25, FEIN_AB = 60, FEIN_RAND = 20;
    /** Seit FG3: die feine Suche endet, wenn sie über so viele Zellen dem Ziel nicht näher gekommen ist [G]. */
    public static final int STILL_FEIN = 30_000;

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
    /** Seit FG3: die Weite des Gitters dieser Suche (m); der Streifen, in dem gesucht wird (null: überall). */
    private double zl = ZELLE;
    private java.util.BitSet streifen;
    private double tasten = TASTEN;
    /** Seit FG3: wie oft das grobe Gitter half, wie oft das feine (für Prüfungen); Zeit (ms) und Zellen der letzten groben Suche. */
    public int grob, fein, zellenGrob;
    public double msGrob;
    /** Seit FG3: Zeit der letzten Suche für das Begradigen und für das feine Gitter (ms). */
    public double msGerade, msFein;
    private static final byte FREI = 1, ZU = 2, FERTIG = 4, ENG = 8, WEIT = 16, INSEL = 32, RADWEG = 64;
    private static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1}, DY = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final double W2 = Math.sqrt(2);
    // Tobler in Stufen der Steigung von 1/256, −2 … 2
    private static final float[] TOBLER = new float[1025];
    static {
        for (int i = 0; i < TOBLER.length; i++) TOBLER[i] = (float) Tempo.tobler((i - 512) / 256.0);
    }

    private double[] hz2 = new double[64], mz2 = new double[64];
    private boolean[] rz2 = new boolean[64];
    /** Seit FG3: das Tempo des Rads am Hang durch sein Tempo in der Ebene, in Stufen der Steigung von 1/256. */
    private float[] radHang;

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
        msGerade = msFein = msGrob = 0;
        double[] a = Geher.platz(u, halbmesser, grenze, o0, n0, UMKREIS), b = Geher.platz(u, halbmesser, grenze, o1, n1, UMKREIS);
        if (a == null) { grund = "kein Platz am Start"; return null; }
        if (b == null) { grund = "kein Platz am Ziel"; return null; }
        if (art == Gangart.RAD) {
            radHang = new float[TOBLER.length];
            double eben = Tempo.tempo(art, 0, Belag.WEG, 0, false, 1, radTempo);
            for (int i = 0; i < radHang.length; i++) radHang[i] = (float) (Tempo.tempo(art, (i - 512) / 256.0, Belag.WEG, 0, false, 1, radTempo) / eben);
        }
        Weg w = null;
        // seit FG3: weit ins Watt zuerst grob, dann fein im Streifen um den groben Weg
        if (Math.hypot(a[0] - b[0], a[1] - b[1]) > GROB_AB && (offen(a) || offen(b))) {
            long g0 = System.nanoTime();
            Weg gr = suche(a, b, RAND, t0, false, GROB, null, true);
            msGrob = (System.nanoTime() - g0) / 1e6;
            zellenGrob = gr == null ? 0 : gr.zellen();
            if (abbruch) { grund = "abgebrochen"; return null; }
            if (gr != null) {
                w = suche(a, b, STREIFEN + 5, t0, false, ZELLE, gr, false);
                if (abbruch) { grund = "abgebrochen"; return null; }
                if (w != null) grob++;
            }
            grund = null;
        }
        if (w == null) w = suche(a, b, RAND, t0, false, ZELLE, null, false);
        if (w == null && "kein Weg".equals(grund)) {
            grund = null;
            w = suche(a, b, RAND_WEIT, t0, true, ZELLE, null, false);
        }
        // seit FG3: schmale Stege. Vom Start gar kein Weg: fein ein Stück auf das Ziel zu, von dort weiter wie sonst
        if (w == null && "kein Weg".equals(grund)) {
            double d = Math.hypot(b[0] - a[0], b[1] - a[1]), t = d > 0 ? Math.min(1, FEIN_AB / 2 / d) : 1;
            double[] nah = t >= 1 ? b : new double[] {a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])};
            grund = null;
            Weg f = suche(a, nah, FEIN_RAND, t0, true, FEIN, null, false);
            if (f != null && nah == b && f.fehlt() < 0.5) {
                w = f;
                fein++;
            } else if (f != null && f.ost().length > 1) {
                int m = f.ost().length - 1;
                double[] c = {f.ost()[m], f.nord()[m]};
                grund = null;
                Weg r = suche(c, b, RAND, t0, false, ZELLE, null, false);
                if (r == null && "kein Weg".equals(grund)) {
                    grund = null;
                    r = suche(c, b, RAND_WEIT, t0, true, ZELLE, null, false);
                }
                if (r != null) {
                    w = an(f, r, t0);
                    fein++;
                }
            }
            if (w == null && !"abgebrochen".equals(grund)) grund = "kein Weg";
            if (w != null) grund = null;
        }
        // … und kurz vor dem Ziel: fein weiter
        if (w != null && w.fehlt() > 0.5 && w.fehlt() <= FEIN_AB) {
            int m = w.ost().length - 1;
            String g0 = grund;
            long f0 = System.nanoTime();
            Weg f = suche(new double[] {w.ost()[m], w.nord()[m]}, b, FEIN_RAND, t0, true, FEIN, null, false);
            msFein = (System.nanoTime() - f0) / 1e6;
            if (f != null && f.fehlt() < w.fehlt() - 0.5) { w = an(w, f, t0); fein++; }
            grund = abbruch ? "abgebrochen" : g0;
            if (abbruch) return null;
        }
        return w;
    }

    /** Liegt der Ort im Watt (nach seinem Boden) oder auf Sand (dort lohnt das grobe Gitter)? */
    private boolean offen(double[] p) {
        Belag b = u.belag(p[0], p[1]);
        return b == Belag.SANDWATT || b == Belag.MISCHWATT || b == Belag.SCHLICK || b == Belag.SAND;
    }

    /** Hängt den Weg b an den Weg a (b beginnt, wo a endet). */
    private static Weg an(Weg a, Weg b, long t0) {
        int na = a.ost().length, nb = b.ost().length;
        double[] o = Arrays.copyOf(a.ost(), na + nb - 1), n = Arrays.copyOf(a.nord(), na + nb - 1);
        System.arraycopy(b.ost(), 1, o, na, nb - 1);
        System.arraycopy(b.nord(), 1, n, na, nb - 1);
        double l = a.laenge() + b.laenge();
        return new Weg(o, n, l, a.dauer() + b.dauer(), l > 0 ? (a.aufWegen() * a.laenge() + b.aufWegen() * b.laenge()) / l : 0, a.zellen() + b.zellen(),
                (System.nanoTime() - t0) / 1e6, b.fehlt());
    }

    /**
     * Eine Suche auf einem Gitter der Weite zelle. Mit einem Weg {@code um} nur im Streifen von {@link #STREIFEN} m um ihn;
     * {@code roh}: die Linie über die Mitten der Zellen, ohne sie zu begradigen und ohne ihre Gehzeit.
     */
    private Weg suche(double[] a, double[] b, double rand, long t0, boolean naechster, double zelle, Weg um, boolean roh) {
        zl = zelle;
        streifen = null;
        double ax0 = Math.min(a[0], b[0]), ay0 = Math.min(a[1], b[1]), ax1 = Math.max(a[0], b[0]), ay1 = Math.max(a[1], b[1]);
        if (um != null)
            for (int i = 0; i < um.ost().length; i++) {
                ax0 = Math.min(ax0, um.ost()[i]);
                ax1 = Math.max(ax1, um.ost()[i]);
                ay0 = Math.min(ay0, um.nord()[i]);
                ay1 = Math.max(ay1, um.nord()[i]);
            }
        double bx = ax1 - ax0, by = ay1 - ay0;
        while ((bx + 2 * rand) * (by + 2 * rand) / (zl * zl) > ZELLEN_MAX && rand > RAND_MIN && um == null) rand = Math.max(RAND_MIN, rand * 0.7);
        if ((bx + 2 * rand) * (by + 2 * rand) / (zl * zl) > ZELLEN_MAX) { grund = "zu weit"; return null; }
        x0 = Math.floor(ax0 - rand);
        y0 = Math.floor(ay0 - rand);
        nx = (int) Math.ceil((ax1 + rand - x0) / zl);
        ny = (int) Math.ceil((ay1 + rand - y0) / zl);
        int n = nx * ny;
        if (um != null) {
            // der Streifen: Quadrate von 2 · STREIFEN um Punkte der Linie im Abstand von höchstens STREIFEN / 2
            streifen = new java.util.BitSet(n);
            double[] uo = um.ost(), un = um.nord();
            for (int i = 0; i < uo.length; i++) {
                int teile = i + 1 < uo.length ? Math.max(1, (int) Math.ceil(Math.hypot(uo[i + 1] - uo[i], un[i + 1] - un[i]) / (STREIFEN / 2))) : 1;
                for (int k = 0; k < teile; k++) {
                    double px = i + 1 < uo.length ? uo[i] + (uo[i + 1] - uo[i]) * k / teile : uo[i], py = i + 1 < uo.length ? un[i] + (un[i + 1] - un[i]) * k / teile : un[i];
                    int i0 = Math.max(0, (int) Math.floor((px - STREIFEN - x0) / zl)), i1 = Math.min(nx - 1, (int) Math.floor((px + STREIFEN - x0) / zl));
                    int j0 = Math.max(0, (int) Math.floor((py - STREIFEN - y0) / zl)), j1 = Math.min(ny - 1, (int) Math.floor((py + STREIFEN - y0) / zl));
                    for (int j = j0; j <= j1; j++) streifen.set(j * nx + i0, j * nx + i1 + 1);
                }
            }
        }
        g = new float[n];
        hoehe = new float[n];
        mal = new float[n];
        von = new byte[n];
        stand = new byte[n];
        Arrays.fill(g, Float.MAX_VALUE);
        hn = 0;
        int s = zelle(a[0], a[1]), z = zelle(b[0], b[1]);
        // die Zellen von Start und Ziel gelten als frei: dort steht man
        for (int c : new int[] {s, z}) if (!frei(c)) { stand[c] = FREI; hoehe[c] = (float) u.boden(mx(c), my(c)); mal[c] = (float) malAm(c, mx(c), my(c)); }
        double vmax = Tempo.hoechstens(art, radTempo);
        double zx = mx(z), zy = my(z);
        g[s] = 0;
        von[s] = -1;
        rein(s, (float) (Math.hypot(mx(s) - zx, my(s) - zy) / vmax));
        int offen = 0, nah = s, nahBei = 0;
        double nahWeit = Math.hypot(mx(s) - zx, my(s) - zy), startWeit = nahWeit;
        boolean da = false;
        // liegt das Ziel auf einer Insel hinter Gräben oder Wasser? Dann führt der Weg an den nächsten Ort, ohne das Feld abzusuchen
        // (im Streifen nicht: Dort gilt nur ein Weg bis ans Ziel, sonst sucht die Suche im ganzen Feld)
        // (im feinen Gitter ohne die Flut: Dort endet die Suche nach STILL_FEIN Zellen ohne Fortschritt)
        boolean feinGitter = zl < ZELLE;
        boolean umschlossen = um == null && !feinGitter && s != z && insel(z, s) == 0;
        if (umschlossen) naechster = true;
        while (hn > 0) {
            if ((offen & 1023) == 0 && (abbruch || Thread.currentThread().isInterrupted())) { grund = "abgebrochen"; frei(); return null; }
            int c = raus();
            if ((stand[c] & FERTIG) != 0) continue;
            stand[c] |= FERTIG;
            offen++;
            if (c == z) { da = true; break; }
            int ci = c % nx, cj = c / nx;
            double weit = Math.hypot(x0 + (ci + 0.5) * zl - zx, y0 + (cj + 0.5) * zl - zy);
            if (weit < nahWeit) { nahWeit = weit; nah = c; nahBei = offen; }
            if (umschlossen && offen - nahBei > STILL_MAX) break;
            if (feinGitter && offen - nahBei > STILL_FEIN) break;
            boolean eng = eng(c);
            float hc = hoehe[c], mc = mal[c], gc = g[c];
            for (int k = 0; k < 8; k++) {
                int i = ci + DX[k], j = cj + DY[k];
                if (i < 0 || j < 0 || i >= nx || j >= ny) continue;
                int d = j * nx + i;
                if ((stand[d] & FERTIG) != 0 || !geht(c, ci, cj, k, eng)) continue;
                double l = (k & 1) == 0 ? zl : W2 * zl;
                double dh = hoehe[d] - hc;
                double t = l / hang(dh / l, (stand[c] & stand[d] & RADWEG) != 0) * 0.5 * (1.0 / mc + 1.0 / mal[d]);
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
        if (roh) {                                                          // seit FG3: die Linie des groben Gitters, für den Streifen
            frei();
            return new Weg(po, pn, 0, 0, 0, offen, (System.nanoTime() - t0) / 1e6, fehlt);
        }
        // Start und Ziel genau, wenn die ersten und letzten Stücke dann noch gehen
        if (laenge >= 2 && gerade(a[0], a[1], po[1], pn[1])) { po[0] = a[0]; pn[0] = a[1]; }
        else if (gerade(a[0], a[1], po[0], pn[0])) { po = vorn(po, a[0]); pn = vorn(pn, a[1]); }
        int m = po.length;
        if (m >= 2 && gerade(po[m - 2], pn[m - 2], b[0], b[1])) { po[m - 1] = b[0]; pn[m - 1] = b[1]; }
        else if (gerade(po[m - 1], pn[m - 1], b[0], b[1])) { po = hinten(po, b[0]); pn = hinten(pn, b[1]); }
        tasten = Math.min(TASTEN, zl / 2);
        long b0 = System.nanoTime();
        double[][] gl = begradige(po, pn);
        // seit FG3: noch einmal über die geraden Stücke: über offenes Watt wird aus der Treppe die Luftlinie
        for (int p = 0; p < 3 && gl != null && gl[0].length > 2 && zl >= ZELLE; p++) {
            double[][] neu = begradige(gl[0], gl[1]);
            if (neu == null) { gl = null; break; }
            if (neu[0].length >= gl[0].length) break;
            gl = neu;
        }
        msGerade += (System.nanoTime() - b0) / 1e6;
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

    private void frei() { g = hoehe = mal = null; von = stand = null; streifen = null; }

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
        int i = Math.max(0, Math.min(nx - 1, (int) Math.floor((o - x0) / zl))), j = Math.max(0, Math.min(ny - 1, (int) Math.floor((n - y0) / zl)));
        return j * nx + i;
    }

    private double mx(int c) { return x0 + (c % nx + 0.5) * zl; }

    private double my(int c) { return y0 + (c / nx + 0.5) * zl; }

    /** Seit FG3: das Tempo am Hang (m/s) durch den Faktor des Orts: zu Fuß Tobler, mit dem Rad auf einem Weg nach der Leistung. */
    private double hang(double s, boolean radweg) {
        int i = Math.max(0, Math.min(TOBLER.length - 1, (int) Math.round(s * 256) + 512));
        return radweg && radHang != null ? Tempo.EBEN * radHang[i] : TOBLER[i];
    }

    /** Ist die Zelle frei? Beim ersten Mal gefragt: stehbar, dazu Höhe und der Faktor des Tempos. */
    private boolean frei(int c) {
        byte s = stand[c];
        if ((s & (FREI | ZU)) != 0) return (s & FREI) != 0;
        double x = mx(c), y = my(c);
        if ((streifen != null && !streifen.get(c)) || !Geher.stehbar(u, halbmesser, grenze, x, y)) {
            stand[c] |= ZU;
            return false;
        }
        stand[c] |= FREI;
        hoehe[c] = (float) u.boden(x, y);
        mal[c] = (float) malAm(c, x, y);
        return true;
    }

    /** Geht es von der freien Zelle c (Spalte ci, Zeile cj) zum Nachbarn k? Frei, ohne Kante, nicht schräg um eine Ecke, die Kante geprüft, wo es eng ist. */
    private boolean geht(int c, int ci, int cj, int k, boolean eng) {
        int i = ci + DX[k], j = cj + DY[k];
        if (i < 0 || j < 0 || i >= nx || j >= ny) return false;
        int d = j * nx + i;
        if (!frei(d)) return false;
        if (Math.abs(hoehe[d] - hoehe[c]) > Geher.KANTE * Math.min(1, zl / ZELLE)) return false;   // seit FG3: im feinen Gitter im selben Maß kleiner
        if ((k & 1) == 1 && (!frei(cj * nx + i) || !frei(j * nx + ci))) return false;   // nicht schräg um eine Ecke
        return !((eng || eng(d)) && !kante(c, d, Math.max(0, (int) Math.ceil(((k & 1) == 0 ? zl : W2 * zl) / 0.5 - 1e-9) - 1)));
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
        if (!e && !u.begehbar(mx(c), my(c), ENG_KREIS * Math.max(1, zl))) e = true;
        stand[c] |= e ? ENG : WEIT;
        return e;
    }

    /** Tempo am Ort durch Tobler: Belag und Wasser, mit dem Rad auf Wegen sein Verhältnis zum Gehen. */
    private double malAm(int c, double x, double y) {
        Belag b = u.belag(x, y);
        double[] w = u.wasser(x, y);
        double d = w == null ? 0 : Math.max(0, w[0]);
        if (Tempo.radelt(art, b, d, 1)) stand[c] |= RADWEG;
        return Tempo.tempo(art, 0, b, d, false, 1, radTempo) / Tempo.tobler(0);
    }

    /** Sind die Punkte auf der Kante zwischen zwei Zellen begehbar (teile − 1 … Punkte zwischen den Mitten)? */
    private boolean kante(int c, int d, int teile) {
        double ax = mx(c), ay = my(c), bx = mx(d), by = my(d), h = hoehe[c];
        for (int i = 1; i <= teile; i++) {
            double t = (double) i / (teile + 1), x = ax + t * (bx - ax), y = ay + t * (by - ay);
            if (!u.begehbar(x, y, halbmesser)) return false;
            // seit FG3: auch kein Sprung des Bodens dazwischen (ein Steg, schmaler als das Gitter, liegt zwischen den Mitten)
            double hp = u.boden(x, y);
            if (Math.abs(hp - h) > Geher.KANTE) return false;
            h = hp;
        }
        return Math.abs(hoehe[d] - h) <= Geher.KANTE;
    }

    /** Ist die Gerade begehbar: alle {@link #TASTEN} m stehbar, ohne Kante? */
    private boolean gerade(double ax, double ay, double bx, double by) { return zeit(ax, ay, bx, by) != null; }

    /** Länge (m), Gehzeit (s) und Länge auf Wegen (m) der Geraden; null, wenn sie nicht begehbar ist. */
    private double[] zeit(double ax, double ay, double bx, double by) {
        double l = Math.hypot(bx - ax, by - ay);
        if (l < 1e-9) return new double[] {0, 0, 0};
        int n = Math.max(1, (int) Math.ceil(l / tasten));
        double dl = l / n, t = 0, wege = 0;
        if (hz2.length < n + 1) { hz2 = new double[2 * n + 2]; mz2 = new double[2 * n + 2]; rz2 = new boolean[2 * n + 2]; }
        double[] h = hz2, m = mz2;
        boolean[] rw = rz2;
        for (int i = 0; i <= n; i++) {
            double x = ax + (bx - ax) * i / n, y = ay + (by - ay) * i / n;
            if (i > 0 && i < n && !Geher.stehbar(u, halbmesser, grenze, x, y)) return null;
            h[i] = u.boden(x, y);
            // die Kante über TASTEN gemessen (seit FG3: auch wenn feiner getastet wird)
            int kk = Math.max(1, (int) Math.round(TASTEN / dl));
            if (i > 0 && (Math.abs(h[i] - h[i - 1]) > Geher.KANTE || Math.abs(h[i] - h[Math.max(0, i - kk)]) > Geher.KANTE)) return null;
            Belag b = u.belag(x, y);
            double[] w = u.wasser(x, y);
            m[i] = Tempo.tempo(art, 0, b, w == null ? 0 : Math.max(0, w[0]), false, 1, radTempo) / Tempo.tobler(0);
            rw[i] = Tempo.radelt(art, b, w == null ? 0 : Math.max(0, w[0]), 1);
            if (b == Belag.WEG || b == Belag.GRASWEG) wege += i == 0 || i == n ? dl / 2 : dl;
        }
        // die Steigung wie beim Geher über 1 m nach vorn und hinten (eine Stufe von 0,5 m ist kein Hang von 200 %)
        int k = Math.max(1, (int) Math.round(1 / dl));
        for (int i = 0; i < n; i++) {
            int i0 = Math.max(0, i - k + 1), i1 = Math.min(n, i + k);
            t += dl / hang((h[i1] - h[i0]) / ((i1 - i0) * dl), rw[i] && rw[i + 1]) * 0.5 * (1 / m[i] + 1 / m[i + 1]);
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
