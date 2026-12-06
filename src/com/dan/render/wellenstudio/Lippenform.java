package com.dan.render.wellenstudio;

import com.dan.core.szene.Brecherform;

/**
 * Seit WSF26 (Werkbuch Wellenstudio 15/16, WSF41 A): die Form der Lippe aus dem Kern. {@link Brecherform#plunging} (Sturzbrecher)
 * und {@link Brecherform#spilling} (Schwallbrecher, nur eine kleine Krause) im Fortschritt p, in Einheiten der Wellenhöhe H,
 * als Tafel für die Karte: je Brechertyp ({@link #TYPEN}), Stufe H/d ({@link #HD}) und Stufe p ({@link #P}) ein Eintrag.
 * <p>
 * Ein Eintrag ({@link #EINTRAG} vec4):
 * <ol>
 * <li>Kopf: (x der Spitze, z der Spitze, x des Ansatzes der Wand, Länge der Haut 0/1).</li>
 * <li>{@link #S} Punkte der Haut (x, z, Schaum, dünn): vom Kamm über die Lippe zur Spitze, an der Unterseite zurück und das Dach
 * des Hohlraums hinab bis zum Ansatz der Wand (dort, wo die Front wieder einwertig ist); nach der Bogenlänge gleich verteilt.</li>
 * <li>{@link #C} Werte der Absenkung (4 je vec4): die Front unter der Lippe als einwertige Wand der Röhre bei u = {@link #U_MAX}
 * · k / (C − 1), vom Ansatz der Wand bis zum Fuß, davor bis knapp hinter die Spitze der Trog; {@link #OHNE} = nicht absenken.</li>
 * </ol>
 * x zeigt vom Kamm nach vorn (Laufrichtung), z ist die Höhe über dem Trog; beides in H. Die Karte setzt die Haut zwischen die
 * Kammpunkte zweier Zeilen ({@code ws_lippe.vert}) und senkt das Wasser vor dem Kamm ab ({@code ws_form.glsl}).
 * <p>
 * Zeit (Physik, Plan WSF26): Aufsteilen bis {@link #T_AUF}, dann fällt der Strahl nahezu frei: p = (Alter − T_AUF) / t_f mit
 * t_f = √(2 H / g) ({@link #tFall}) [G].
 */
public final class Lippenform {
    /** Punkte der Haut, Werte der Absenkung, Stufen H/d, Stufen p, Typen (0 Sturz, 1 Schwall). */
    public static final int S = 40, C = 32, P = 16, TYPEN = 2;
    /**
     * Stufen H/d (Höhe der Welle zur Ruhewassertiefe). Bezogen auf den Trog und in H gemessen hängen beide Formen nicht von H/d
     * ab ({@link Brecherform#crestShare} verschiebt nur die Lage zum Ruhewasser); darum eine Stufe (Prüfung in der
     * Arbeitsumgebung, 06.12.2026: 0,4 bis 1,0 gleich auf 0,01 H).
     */
    public static final double[] HD = {0.8};
    public static final int K = HD.length;
    /** vec4 je Eintrag: Kopf, Haut, Absenkung. */
    public static final int EINTRAG = 1 + S + C / 4;
    /** Reichweite der Absenkung (in H vor dem Kamm); Wert für „nicht absenken“. */
    public static final double U_MAX = 2.0;
    public static final float OHNE = 99f;
    /** Aufsteilen vor dem Strahl (s); Vergehen der Haut nach dem Aufschlag (s) [G]. */
    public static final double T_AUF = 0.2, T_REISS = 0.3;
    /** Länge vor und hinter dem Kamm für die Formen, in H (setzt den Fuß der Front: 0,35 H + 0,12 · 5 H = 0,95 H) [G]. */
    public static final double LAENGE = 5.0;

    private Lippenform() { }

    /** Fallzeit des Strahls über die Höhe H (m): √(2 H / g). */
    public static double tFall(double H) { return Math.sqrt(2 * Math.max(H, 0.05) / 9.81); }

    /** Index eines Eintrags. */
    public static int eintrag(int typ, int k, int ip) { return (typ * K + k) * P + ip; }

    /** Fortschritt der Stufe ip. */
    public static double p(int ip) { return (double) ip / (P - 1); }

    /** Ein Eintrag als Daten für die Prüfung (in H). */
    public static final class Form {
        public double xSpitze, zSpitze, xWand;
        public boolean lippe;
        public final double[] x = new double[S], z = new double[S], schaum = new double[S], duenn = new double[S];
        public final float[] absenkung = new float[C];
        /** Größte Höhe des Hohlraums (in H): Unterseite der Lippe über der abgesenkten Wand, an derselben Stelle x. */
        public double roehre;
    }

    /** Die Form für Typ (0 Sturz, 1 Schwall), H/d und p. */
    public static Form form(int typ, double hd, double p) {
        double H = 1, h = 1 / hd, at = Brecherform.crestShare(H, h) * H - H;
        Brecherform.Curve c = typ == 0 ? Brecherform.plunging(H, h, LAENGE, LAENGE, p) : Brecherform.spilling(H, h, LAENGE, LAENGE, p);
        int n = Brecherform.K;
        int ic = 0;
        while (ic < n - 1 && c.x[ic] < -1e-6) ic++;                                     // der Kamm: erster Punkt mit x ≥ 0
        Form f = new Form();
        int ende;
        if (typ == 0) {
            int it = -1, ir = -1;
            for (int k = ic; k < n - 1; k++) if (c.x[k + 1] < c.x[k] - 1e-6) { it = k; break; }                 // Spitze: x kehrt um
            if (it >= 0) for (int k = it; k < n - 1; k++) if (c.x[k + 1] > c.x[k] + 1e-6) { ir = k; break; }    // Ansatz der Wand
            f.lippe = it >= 0 && ir > it && c.x[it] > 0.08;
            if (!f.lippe) {
                it = ic;
                ir = Math.min(n - 1, ic + 2);
            }
            f.xSpitze = c.x[it];
            f.zSpitze = c.z[it] - at;
            f.xWand = c.x[ir];
            ende = ir;
            // Absenkung: Wand vom Ansatz bis zum Fuß (x wächst dort), davor bis 0,2 H hinter die Spitze der Trog
            int fuss = ir;
            while (fuss < n - 1 && c.z[fuss] > at + 0.01) fuss++;
            for (int q = 0; q < C; q++) {
                double u = U_MAX * q / (C - 1);
                float v = OHNE;
                if (f.lippe && u >= c.x[ir] && u <= Math.max(c.x[fuss], f.xSpitze + 0.2)) {
                    if (u >= c.x[fuss]) v = 0f;
                    else for (int k = ir; k < fuss; k++)
                        if (u >= c.x[k] && u <= c.x[k + 1]) {
                            double t = (u - c.x[k]) / Math.max(1e-9, c.x[k + 1] - c.x[k]);
                            v = (float) (c.z[k] + t * (c.z[k + 1] - c.z[k]) - at);
                            break;
                        }
                }
                f.absenkung[q] = v;
            }
        } else {
            // Krause: vom Kamm bis dorthin, wo die Wölbung in die Front übergeht (0,45 des Fußes; Brecherform.spilling)
            double wf = LAENGE * 0.3 + 0.3;
            ende = ic;
            while (ende < n - 1 && c.x[ende] < 0.45 * wf) ende++;
            f.lippe = p > 0.02;
            f.xSpitze = c.x[ende];
            f.zSpitze = c.z[ende] - at;
            f.xWand = c.x[ende];
            java.util.Arrays.fill(f.absenkung, OHNE);
        }
        // Haut nach der Bogenlänge auf S Punkte
        int m = Math.max(2, ende - ic + 1);
        double[] s = new double[m];
        for (int k = 1; k < m; k++) s[k] = s[k - 1] + Math.hypot(c.x[ic + k] - c.x[ic + k - 1], c.z[ic + k] - c.z[ic + k - 1]);
        double tot = Math.max(1e-9, s[m - 1]);
        int j = 0;
        for (int q = 0; q < S; q++) {
            double ziel = tot * q / (S - 1);
            while (j < m - 2 && s[j + 1] < ziel) j++;
            double seg = s[j + 1] - s[j], t = seg > 1e-12 ? Math.max(0, Math.min(1, (ziel - s[j]) / seg)) : 0;
            int a = ic + j, b = Math.min(n - 1, ic + j + 1);
            f.x[q] = c.x[a] + t * (c.x[b] - c.x[a]);
            f.z[q] = c.z[a] + t * (c.z[b] - c.z[a]) - at;
            f.schaum[q] = c.foam[a] + t * (c.foam[b] - c.foam[a]);
            f.duenn[q] = c.thin[a] + t * (c.thin[b] - c.thin[a]);
        }
        // Röhre: Unterseite der Lippe (zweiter Zweig, x fällt) über der Absenkung an derselben Stelle
        if (typ == 0 && f.lippe) {
            int it = 0;
            for (int q = 1; q < S; q++) if (f.x[q] > f.x[it]) it = q;
            for (int q = it; q < S; q++) {
                double u = f.x[q], wand = absenkung(f, u);
                if (wand < OHNE - 1) f.roehre = Math.max(f.roehre, f.z[q] - wand);
            }
        }
        return f;
    }

    /** Absenkung bei u (in H), linear; {@link #OHNE} außerhalb. */
    public static double absenkung(Form f, double u) {
        double g = u / U_MAX * (C - 1);
        int q = (int) Math.floor(g);
        if (q < 0 || q >= C - 1) return OHNE;
        double a = f.absenkung[q], b = f.absenkung[q + 1];
        if (a >= OHNE - 1 || b >= OHNE - 1) return a >= OHNE - 1 && b >= OHNE - 1 ? OHNE : Math.min(a, b);
        return a + (g - q) * (b - a);
    }

    /** Die ganze Tafel für die Karte (EINTRAG vec4 je Eintrag, Einträge nach {@link #eintrag}). */
    public static float[] tafel() {
        float[] t = new float[4 * EINTRAG * TYPEN * K * P];
        for (int typ = 0; typ < TYPEN; typ++)
            for (int k = 0; k < K; k++)
                for (int ip = 0; ip < P; ip++) {
                    Form f = form(typ, HD[k], p(ip));
                    int o = 4 * EINTRAG * eintrag(typ, k, ip);
                    t[o] = (float) f.xSpitze;
                    t[o + 1] = (float) f.zSpitze;
                    t[o + 2] = (float) f.xWand;
                    t[o + 3] = f.lippe ? 1f : 0f;
                    for (int q = 0; q < S; q++) {
                        int b = o + 4 * (1 + q);
                        t[b] = (float) f.x[q];
                        t[b + 1] = (float) f.z[q];
                        t[b + 2] = (float) f.schaum[q];
                        t[b + 3] = (float) f.duenn[q];
                    }
                    for (int q = 0; q < C; q++) t[o + 4 * (1 + S) + q] = f.absenkung[q];
                }
        return t;
    }

    /**
     * Prüfstein L-1 (Werkbuch Wellenstudio 15): beim Sturzbrecher die Spitze bei p = 1 vor dem Kamm (in H), die Höhe der Röhre bei
     * p = 1 und die größte im Flug des Strahls (über alle Stufen p, in H), ob die Linie bei p = 1 überhängt, und die Krause des
     * Schwallbrechers bei p = 1 (wie weit vor dem Kamm, in H).
     */
    public static double[] pruefung() {
        Form f = form(0, HD[0], 1.0);
        double rMax = 0;
        for (int ip = 0; ip < P; ip++) rMax = Math.max(rMax, form(0, HD[0], p(ip)).roehre);
        Form s = form(1, HD[0], 1.0);
        return new double[] {f.xSpitze, f.roehre, rMax, f.lippe ? 1 : 0, s.xSpitze};
    }

    public static void main(String[] a) {
        double[] r = pruefung();
        System.out.printf(java.util.Locale.GERMANY, "Sturz p 1: Spitze %.2f H vor dem Kamm, Röhre %.2f H (im Flug höchstens %.2f H), Überhang %s; Schwall: Krause %.2f H%n",
                r[0], r[1], r[2], r[3] > 0 ? "ja" : "nein", r[4]);
        for (double hd : new double[] {0.4, 0.6, 1.0}) {
            Form f = form(0, hd, 1.0), g = form(0, 0.8, 1.0);
            double d = 0;
            for (int q = 0; q < S; q++) d = Math.max(d, Math.max(Math.abs(f.x[q] - g.x[q]), Math.abs(f.z[q] - g.z[q])));
            System.out.printf(java.util.Locale.GERMANY, "H/d %.1f gegen 0,8: größter Unterschied der Haut %.4f H%n", hd, d);
        }
        for (double p : new double[] {0, 0.25, 0.5, 0.75, 1}) {
            Form f = form(0, 0.8, p);
            System.out.printf(java.util.Locale.GERMANY, "Sturz H/d 0,8 p %.2f: Lippe %s, Spitze (%.2f, %.2f), Wand ab %.2f, Röhre %.2f%n", p, f.lippe, f.xSpitze, f.zSpitze, f.xWand, f.roehre);
        }
        Form s = form(1, 0.8, 1);
        System.out.printf(java.util.Locale.GERMANY, "Schwall H/d 0,8 p 1: Krause bis %.2f H, Höhe %.2f H%n", s.xSpitze, s.zSpitze);
    }
}
