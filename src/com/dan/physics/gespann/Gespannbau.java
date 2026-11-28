package com.dan.physics.gespann;

import java.util.Arrays;
import java.util.Random;

/**
 * Netze des Gespanns als Zahlen für das Bild (HalligHooge Werkbuch 179, K1; F284, F285 A): das Pferd aus
 * {@link Pferdekoerper} mit Mähne, Schopf und Schweif als Haarkarten (seit A31; vorher Bänder), die im Wind wehen, und dem Geschirr eines Zugpferds
 * (Kumt mit Bügeln, Zaum mit Scheuklappen, Rückengurt mit Kammdeckel, Umgang) nach den Fotos in
 * {@code HalligHooge\docs\img\Kutsche1–6} [G]. Der Wagen folgt in K2.
 * <p>
 * <b>Ablage</b> je Scheitel {@link #FLOATS} Werte: Lage in Ruhe (Raum des Körpers) und Material; Normale und Haar (0 fest,
 * sonst der Anteil vom Ansatz zur Spitze, für das Wehen); vier Knochen (als Zahl) und vier Gewichte (Summe 1); seit A31 die
 * Haarkarte: quer (−1 … 1 über die Karte), Startwert der Karte (0 … 1), Tiefe im Haar (0 außen … 1 innen), 1 = Haarkarte. Je drei
 * Scheitel ein Dreieck; Bänder sind beidseitig. Materialien je {@link #MAT} Werte: Albedo (linear) R, G, B, Art; Glanz und drei
 * Werte je Art (Fell: Höhe bis zum Huf, Höhe bis zum Ende des Behangs, x des Mauls).
 * <p>
 * Das Package kennt kein Bild; die Farben von Fell und Haar je Pferd setzt die Anwendung ({@link Fell}).
 */
public final class Gespannbau {
    public static final String VERSION = "0.2";
    public static final int FLOATS = 20, MAT = 8;
    public static final int FELL = 0, HAAR = 1, LEDER = 2, METALL = 3, LACK = 4, GLAS = 5, GUMMI = 6, HOLZ = 7, STOFF = 8, BODEN = 9;

    /** Farben eines Pferds (linear): Fell, Haar (Mähne, Schweif), Anteil weißer Haare (Schimmel), Behang weiß 0 … 1. */
    public record Fell(String name, double r, double g, double b, double hr, double hg, double hb, double schimmel, double behang) {
        /** Fuchs mit heller Mähne (Bild 2, 6) [G]. */
        public static Fell fuchs() { return new Fell("Fuchs", 0.30, 0.12, 0.045, 0.24, 0.175, 0.10, 0.0, 0.75); }   // Mähne seit A31 dunkler (Flachs statt fast weiß)
        /** Rotschimmel (Bild 6) [G]. */
        public static Fell rotschimmel() { return new Fell("Rotschimmel", 0.30, 0.17, 0.11, 0.075, 0.045, 0.028, 0.45, 0.85); }   // seit A31: Mähne und Schweif dunkelbraun (Kutsche6)
        /** Brauner (Bild 3) [G]. */
        public static Fell brauner() { return new Fell("Brauner", 0.17, 0.075, 0.035, 0.02, 0.016, 0.014, 0.0, 0.45); }
        /** Hellfuchs (Bild 4, 5) [G]. */
        public static Fell hellfuchs() { return new Fell("Hellfuchs", 0.42, 0.20, 0.08, 0.30, 0.23, 0.14, 0.0, 0.9); }   // seit A31 dunkler
    }

    /** Länge der Leinen und Zugstränge in Ruhe (m); das Gespann streckt sie auf die wirkliche Strecke. */
    public static final double LEINE_LAENGE = 3.0, STRANG_LAENGE = 2.5;
    public static final int FENSTER = 10;

    /**
     * Wo am Pferd etwas angreift, in Ruhe im Raum des Körpers: Gebissringe links und rechts (am Kopf), Ösen der Zugstränge
     * links und rechts am Kumt (am Hals), dazu x und Höhe der Unterkante des Kumts (dort hängt die Deichsel).
     */
    public record Anschluesse(double[][] gebiss, double[][] kumt, double kumtXWert, double kumtZWert) {
        public double kumtX() { return kumtXWert; }
        public double kumtZ() { return kumtZWert; }
    }

    /** Die Anschlüsse des Pferdekörpers k. */
    public static Anschluesse anschluesse(Pferdekoerper k) {
        Gespannbau g = new Gespannbau(k, 0);
        double[][] kr = g.kumtRahmen();
        double[] c = kr[0], ax = kr[1], u = kr[2], v = kr[3], ell = kr[4];
        double rt = 0.05;
        double[][] kumt = new double[2][];
        for (int i = 0; i < 2; i++) {
            double sgn = i == 0 ? 1 : -1, cy = ell[2] + sgn * (ell[0] + rt * 1.6), cv = ell[3];
            kumt[i] = new double[] {c[0] + u[0] * cy + v[0] * cv, c[1] + u[1] * cy + v[1] * cv, c[2] + u[2] * cy + v[2] * cv};
        }
        double zu = c[2] + v[2] * (ell[3] - ell[1] - rt);
        double[][] gb = g.gebissRinge();
        return new Anschluesse(gb, kumt, c[0], zu);
    }

    /** Ein Netz: Scheitel, Materialien, Zahl der Knochen. */
    public static final class Netz {
        public final String name;
        public final float[] scheitel, material;
        public final int knochen;

        Netz(String name, float[] scheitel, float[] material, int knochen) {
            this.name = name;
            this.scheitel = scheitel;
            this.material = material;
            this.knochen = knochen;
        }

        public int scheitelZahl() { return scheitel.length / FLOATS; }
    }

    /**
     * Ein Netz in einer Haltung (je Knochen 12 Werte, Spalten einer 3 × 4-Matrix) und Lage (16 Werte, Spalten, Körper →
     * Welt; null: im Raum des Körpers), so wie das Bild es rechnet (Σ w M p): aus[3 i …]. Für Prüfungen und Vorschauen.
     */
    public static void haut(float[] scheitel, double[] m, double[] lage, double[] aus) {
        int n = scheitel.length / FLOATS;
        for (int i = 0; i < n; i++) {
            int o = FLOATS * i;
            double x = scheitel[o], y = scheitel[o + 1], z = scheitel[o + 2], rx = 0, ry = 0, rz = 0;
            for (int j = 0; j < 4; j++) {
                double w = scheitel[o + 12 + j];
                if (w == 0) continue;
                int a = 12 * (int) scheitel[o + 8 + j];
                rx += w * (m[a] * x + m[a + 3] * y + m[a + 6] * z + m[a + 9]);
                ry += w * (m[a + 1] * x + m[a + 4] * y + m[a + 7] * z + m[a + 10]);
                rz += w * (m[a + 2] * x + m[a + 5] * y + m[a + 8] * z + m[a + 11]);
            }
            if (lage != null) {
                double wx = lage[0] * rx + lage[4] * ry + lage[8] * rz + lage[12], wy = lage[1] * rx + lage[5] * ry + lage[9] * rz + lage[13], wz = lage[2] * rx + lage[6] * ry + lage[10] * rz + lage[14];
                rx = wx; ry = wy; rz = wz;
            }
            aus[3 * i] = rx;
            aus[3 * i + 1] = ry;
            aus[3 * i + 2] = rz;
        }
    }

    // ------------------------------------------------------------------ Baukasten

    private float[] s = new float[FLOATS * 3 * 4096];
    private int n;
    private final float[] mat;
    private int matZahl;
    private final Pferdekoerper k;
    private final Random zufall;

    private Gespannbau(Pferdekoerper k, long startwert) {
        this.k = k;
        this.zufall = new Random(startwert);
        mat = new float[MAT * 16];
    }

    private int material(double r, double g, double b, int art, double glanz, double p1, double p2, double p3) {
        int o = MAT * matZahl;
        mat[o] = (float) r; mat[o + 1] = (float) g; mat[o + 2] = (float) b; mat[o + 3] = art;
        mat[o + 4] = (float) glanz; mat[o + 5] = (float) p1; mat[o + 6] = (float) p2; mat[o + 7] = (float) p3;
        return matZahl++;
    }

    private void scheitel(double[] p, int m, double[] nrm, double haar, int[] b, float[] w) { scheitel(p, m, nrm, haar, b, w, null); }

    /** karte: null (kein Haar) oder {quer, Startwert, Tiefe} einer Haarkarte (seit A31). */
    private void scheitel(double[] p, int m, double[] nrm, double haar, int[] b, float[] w, double[] karte) {
        if (n + FLOATS > s.length) s = Arrays.copyOf(s, 2 * s.length);
        double l = Math.sqrt(nrm[0] * nrm[0] + nrm[1] * nrm[1] + nrm[2] * nrm[2]);
        if (l < 1e-12) l = 1;
        s[n] = (float) p[0]; s[n + 1] = (float) p[1]; s[n + 2] = (float) p[2]; s[n + 3] = m;
        s[n + 4] = (float) (nrm[0] / l); s[n + 5] = (float) (nrm[1] / l); s[n + 6] = (float) (nrm[2] / l); s[n + 7] = (float) haar;
        for (int j = 0; j < 4; j++) { s[n + 8 + j] = b[j]; s[n + 12 + j] = w[j]; }
        if (karte != null) { s[n + 16] = (float) karte[0]; s[n + 17] = (float) karte[1]; s[n + 18] = (float) karte[2]; s[n + 19] = 1; }
        else { s[n + 16] = 0; s[n + 17] = 0; s[n + 18] = 0; s[n + 19] = 0; }
        n += FLOATS;
    }

    private Netz netz(String name, int knochen) {
        return new Netz(name, Arrays.copyOf(s, n), Arrays.copyOf(mat, MAT * matZahl), knochen);
    }

    // ------------------------------------------------------------------ Boden für Proben

    /** Ein ebenes Stück Weide (Seite a m, in n × n Feldern) mit einem Knochen, für Proben ohne Gelände. */
    public static Netz boden(double a, int n) {
        Gespannbau g = new Gespannbau(null, 0);
        int m = g.material(0.055, 0.085, 0.025, BODEN, 0.0, 0, 0, 0);
        int[] b = {0, 0, 0, 0};
        float[] w = {1, 0, 0, 0};
        double[] nz = {0, 0, 1};
        for (int i = 0; i < n; i++)
            for (int j = 0; j < n; j++) {
                double x0 = -a / 2 + a * i / n, x1 = x0 + a / n, y0 = -a / 2 + a * j / n, y1 = y0 + a / n;
                double[] p00 = {x0, y0, 0}, p10 = {x1, y0, 0}, p11 = {x1, y1, 0}, p01 = {x0, y1, 0};
                g.scheitel(p00, m, nz, 0, b, w); g.scheitel(p10, m, nz, 0, b, w); g.scheitel(p11, m, nz, 0, b, w);
                g.scheitel(p00, m, nz, 0, b, w); g.scheitel(p11, m, nz, 0, b, w); g.scheitel(p01, m, nz, 0, b, w);
            }
        return g.netz("Boden", 1);
    }

    // ------------------------------------------------------------------ der Wagen

    /**
     * Der Hooger Pferdebus (K2, F286 A) mit dem Kutscher auf dem Bock (F287 B: sonst leer), nach den Fotos Kutsche2 und
     * Kutsche6 [G]: gelber Kasten mit Brüstung, Fensterband und flach gewölbtem Dach, das über den offenen Bock reicht;
     * Bänke mit roten Polstern; Fahrgestell, Vorderachse auf dem Drehschemel, Deichsel mit Ortscheiten, Räder mit Luftreifen,
     * Spiegel an Auslegern, weiße Schilder an der Seite. Knochen wie {@link Gespann}: Kasten, Vorderachse, Deichsel, Räder.
     */
    public static Netz wagen(Gespann.Bauart b) {
        Gespannbau g = new Gespannbau(null, 7);
        return g.baueWagen(b);
    }

    private Netz baueWagen(Gespann.Bauart b) {
        int gelb = material(0.62, 0.40, 0.02, LACK, 0.35, 0, 0, 0);
        int dach = material(0.66, 0.46, 0.04, LACK, 0.25, 0, 0, 0);
        int fenster = material(0.62, 0.40, 0.02, FENSTER, 0.5, 0.82, b.bruestung(), b.fensterOben());
        int stahl = material(0.025, 0.025, 0.028, METALL, 0.3, 0, 0, 0);
        int felge = material(0.45, 0.45, 0.46, METALL, 0.6, 0, 0, 0);
        int gummi = material(0.018, 0.018, 0.02, GUMMI, 0.1, 0, 0, 0);
        int holz = material(0.20, 0.12, 0.06, HOLZ, 0.15, 0, 0, 0);
        int polster = material(0.30, 0.04, 0.03, STOFF, 0.05, 0, 0, 0);
        int schild = material(0.72, 0.72, 0.68, LACK, 0.3, 0, 0, 0);
        int jacke = material(0.025, 0.04, 0.10, STOFF, 0.05, 0, 0, 0);
        int hose = material(0.035, 0.035, 0.045, STOFF, 0.05, 0, 0, 0);
        int haut = material(0.42, 0.26, 0.18, STOFF, 0.1, 0, 0, 0);
        int muetze = material(0.30, 0.30, 0.29, STOFF, 0.05, 0, 0, 0);
        int K = Gespann.KASTEN;
        double L = b.kastenLaenge(), B = b.breite(), xf = b.xFront(), xh = xf - L, zu = b.unterkante(), zb = b.bruestung(), zo = b.fensterOben(), zd = b.dach();
        double w = 0.05;
        // Fahrgestell: Längsträger und Boden
        for (int s = -1; s <= 1; s += 2) quader(xh + 0.3, b.xVorn() + 0.25, s * 0.62 - 0.05, s * 0.62 + 0.05, b.rad() + 0.05, zu - 0.06, stahl, K);
        quader(xh, xf, -B / 2, B / 2, zu - 0.06, zu, holz, K);
        // Brüstung: Seiten, Heck; vorn ein niedriges Spritzbrett vor dem Bock
        quader(xh, xf, B / 2 - w, B / 2, zu, zb, gelb, K);
        quader(xh, xf, -B / 2, -B / 2 + w, zu, zb, gelb, K);
        quader(xh, xh + w, -B / 2, B / 2, zu, zo, gelb, K);
        quader(xf - w, xf, -B / 2, B / 2, zu, zu + 0.45, gelb, K);
        // Fensterband: von der Brüstung bis unter das Dach, hinter dem Bock; vorn Pfosten
        double xb = xf - 1.0;                                                   // hinter dem Bock beginnt der Fahrgastraum
        quader(xh + w, xb, B / 2 - 0.02, B / 2, zb, zo, fenster, K);
        quader(xh + w, xb, -B / 2, -B / 2 + 0.02, zb, zo, fenster, K);
        for (int s = -1; s <= 1; s += 2) {
            quader(xb - 0.06, xb, s * B / 2 - 0.04, s * B / 2 + 0.01, zb, zo, gelb, K);
            quader(xf - 0.06, xf, s * B / 2 - 0.04, s * B / 2 + 0.01, zb, zo, gelb, K);
            quader(xh, xh + 0.06, s * B / 2 - 0.04, s * B / 2 + 0.01, zb, zo, gelb, K);
            // Rahmen oben und unten am Band
            quader(xh, xf, s * B / 2 - 0.035, s * B / 2 + 0.012, zo - 0.04, zo, gelb, K);
            quader(xh, xf, s * B / 2 - 0.035, s * B / 2 + 0.015, zb - 0.02, zb + 0.03, gelb, K);
        }
        // Trennwand zwischen Bock und Fahrgastraum (halbhoch, mit Lehne)
        quader(xb - 0.05, xb, -B / 2, B / 2, zu, zu + 0.95, gelb, K);
        // Dach: flach gewölbt, von hinten bis über den Bock
        int seg = 16;
        double[][][] P = new double[2][seg + 1][];
        double[][][] N = new double[2][seg + 1][];
        for (int j = 0; j <= seg; j++) {
            double t = -1 + 2.0 * j / seg, y = t * (B / 2 + 0.06), z = zo + (zd - zo) * (1 - t * t);
            double ny = 2 * t * (zd - zo) / (B / 2), nz = 1;
            for (int i = 0; i < 2; i++) {
                P[i][j] = new double[] {i == 0 ? xh - 0.05 : xf + 0.12, y, z};
                N[i][j] = new double[] {0, ny, nz};
            }
        }
        flaeche(P, N, dach, starr(K));
        // Dachkante (gelb) vorn und hinten
        for (int i = 0; i < 2; i++) {
            double x = i == 0 ? xh - 0.05 : xf + 0.12;
            double[][] kante = new double[seg + 1][];
            for (int j = 0; j <= seg; j++) {
                double t = -1 + 2.0 * j / seg;
                kante[j] = new double[] {x, t * (B / 2 + 0.06), zo + (zd - zo) * (1 - t * t) - 0.04};
            }
            band(kante, new double[] {0, 0, 1}, 0.09, gelb, starr(K), false);
        }
        // Schilder an den Seiten (Bild 6) [G]
        for (int s = -1; s <= 1; s += 2) {
            double y = s * (B / 2 + 0.006);
            quader(xb - 1.55, xb - 0.65, y - 0.003, y + 0.003, zu + 0.32, zu + 0.84, schild, K);
            quader(xh + 0.5, xh + 1.2, y - 0.003, y + 0.003, zu + 0.32, zu + 0.84, schild, K);
        }
        // Bänke längs der Seiten mit Polstern
        for (int s = -1; s <= 1; s += 2) {
            double y0 = s * (B / 2 - w), y1 = s * (B / 2 - w - 0.42);
            quader(xh + w, xb - 0.05, Math.min(y0, y1), Math.max(y0, y1), zu, zu + 0.40, holz, K);
            quader(xh + w, xb - 0.05, Math.min(y0, y1), Math.max(y0, y1), zu + 0.40, zu + 0.46, polster, K);
            double yl0 = s * (B / 2 - w), yl1 = s * (B / 2 - w - 0.06);
            quader(xh + w, xb - 0.05, Math.min(yl0, yl1), Math.max(yl0, yl1), zu + 0.46, zb - 0.05, polster, K);
        }
        // Bock: Sitz und Lehne, Fußbrett
        double[] sz = b.sitz();
        quader(sz[0] - 0.22, sz[0] + 0.22, -B / 2 + w, B / 2 - w, zu + 0.38, zu + 0.48, holz, K);
        quader(sz[0] - 0.22, sz[0] + 0.22, -B / 2 + w, B / 2 - w, zu + 0.48, zu + 0.55, polster, K);
        quader(sz[0] - 0.26, sz[0] - 0.20, -B / 2 + w, B / 2 - w, zu + 0.55, zu + 0.95, polster, K);
        // Spiegel an Auslegern (Bild 2, 6) [G]
        for (int s = -1; s <= 1; s += 2) {
            double[] a = {xf + 0.05, s * (B / 2), zo - 0.1}, e = {xf + 0.2, s * (B / 2 + 0.28), zo - 0.25};
            rohr(new double[][] {a, e}, 0.012, stahl, starr(K));
            ellipsoid(new double[] {e[0], e[1], e[2] - 0.08}, new double[] {0.02, 0.09, 0.13}, stahl, K);
        }
        // Räder
        for (int i = 0; i < b.raeder(); i++) {
            double x = i < 2 ? b.xVorn() : b.xHinten((i - 2) / 2), y = (i % 2 == 0 ? 1 : -1) * b.spur() / 2;
            rad(x, y, b.rad(), 0.17, gummi, felge, Gespann.RAD0 + i, i % 2 == 0 ? 1 : -1);
        }
        // Vorderachse mit Drehschemel
        quader(b.xVorn() - 0.05, b.xVorn() + 0.05, -b.spur() / 2 + 0.1, b.spur() / 2 - 0.1, b.rad() - 0.04, b.rad() + 0.04, stahl, Gespann.VORDERACHSE);
        quader(b.xVorn() - 0.35, b.xVorn() + 0.35, -0.45, 0.45, b.rad() + 0.04, zu - 0.1, stahl, Gespann.VORDERACHSE);
        // Hinterachse(n)
        for (int a = 0; a < b.hinterachsen(); a++) {
            double x = b.xHinten(a);
            quader(x - 0.05, x + 0.05, -b.spur() / 2 + 0.1, b.spur() / 2 - 0.1, b.rad() - 0.04, b.rad() + 0.04, stahl, K);
        }
        // Deichsel mit Ortscheiten (Waage) [G]
        double zz = zu - 0.25, xv = b.xVorn();
        rohr(new double[][] {{xv, 0, zz}, {xv + b.deichsel() * 0.5, 0, zz}, {xv + b.deichsel() + 0.25, 0, zz}}, 0.045, holz, starr(Gespann.DEICHSEL));
        double xo = xv + b.ortscheitX();
        rohr(new double[][] {{xo, -1.0, zz + 0.1}, {xo, 1.0, zz + 0.1}}, 0.03, holz, starr(Gespann.DEICHSEL));
        // Kutscher (F287 B: nur er)
        kutscher(sz, jacke, hose, haut, muetze, K);
        return netz(b.name(), b.knochen());
    }

    /** Ein sitzender Kutscher, die Hände vorn bei den Leinen [G]. */
    private void kutscher(double[] sz, int jacke, int hose, int haut, int muetze, int k0) {
        double x = sz[0], y = sz[1], z = sz[2];
        for (int s = -1; s <= 1; s += 2) {
            double yy = y + s * 0.10;
            rohr(new double[][] {{x - 0.05, yy, z}, {x + 0.40, yy, z + 0.02}}, 0.075, hose, starr(k0));               // Oberschenkel
            rohr(new double[][] {{x + 0.40, yy, z + 0.02}, {x + 0.48, yy, z - 0.42}}, 0.06, hose, starr(k0));           // Unterschenkel
            quader(x + 0.42, x + 0.62, yy - 0.05, yy + 0.05, z - 0.50, z - 0.42, hose, k0);                             // Schuh
            rohr(new double[][] {{x + 0.02, y + s * 0.21, z + 0.50}, {x + 0.18, y + s * 0.20, z + 0.28}, {x + 0.42, y + s * 0.08, z + 0.30}}, 0.05, jacke, starr(k0));
            ellipsoid(new double[] {x + 0.45, y + s * 0.07, z + 0.30}, new double[] {0.05, 0.04, 0.035}, haut, k0);
        }
        ellipsoid(new double[] {x + 0.02, y, z + 0.30}, new double[] {0.15, 0.21, 0.33}, jacke, k0);                // Rumpf
        ellipsoid(new double[] {x + 0.03, y, z + 0.73}, new double[] {0.10, 0.085, 0.115}, haut, k0);              // Kopf
        ellipsoid(new double[] {x + 0.03, y, z + 0.81}, new double[] {0.11, 0.10, 0.05}, muetze, k0);              // Mütze
        quader(x + 0.08, x + 0.19, y - 0.09, y + 0.09, z + 0.79, z + 0.80, muetze, k0);                             // Schirm
    }

    /** Ein Rad: Reifen (Lauffläche und Flanken) und Felge; Achse längs y, Mitte (x, y, r). */
    private void rad(double x, double y, double r, double b, int gummi, int felge, int knochen, int aussen) {
        int seg = 24;
        double ri = 0.62 * r;
        double[][][] P = new double[seg + 1][4][], N = new double[seg + 1][4][];
        for (int i = 0; i <= seg; i++) {
            double w = 2 * Math.PI * i / seg, c = Math.cos(w), s = Math.sin(w);
            double[] rad = {c, 0, s};
            P[i][0] = new double[] {x + ri * c, y - b / 2, r + ri * s};
            P[i][1] = new double[] {x + r * c, y - b / 2, r + r * s};
            P[i][2] = new double[] {x + r * c, y + b / 2, r + r * s};
            P[i][3] = new double[] {x + ri * c, y + b / 2, r + ri * s};
            N[i][0] = new double[] {0, -1, 0};
            N[i][1] = rad;
            N[i][2] = rad;
            N[i][3] = new double[] {0, 1, 0};
        }
        flaeche(P, N, gummi, starr(knochen));
        // Felge: Scheibe außen
        double yf = y + aussen * (b / 2 - 0.02);
        for (int i = 0; i < seg; i++) {
            double w0 = 2 * Math.PI * i / seg, w1 = 2 * Math.PI * (i + 1) / seg;
            double[] m = {x, yf + aussen * 0.015, r};
            double[] p0 = {x + ri * Math.cos(w0), yf, r + ri * Math.sin(w0)}, p1 = {x + ri * Math.cos(w1), yf, r + ri * Math.sin(w1)};
            dreieck(m, p0, p1, new double[] {0, aussen, 0}, felge, starr(knochen), true);
        }
    }

    /** Ein Quader, starr am Knochen. */
    private void quader(double x0, double x1, double y0, double y1, double z0, double z1, int m, int knochen) {
        double[][] e = {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
        int[][] f = {{0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4}, {2, 3, 7, 6}, {1, 2, 6, 5}, {3, 0, 4, 7}};
        double[][] n = {{0, 0, -1}, {0, 0, 1}, {0, -1, 0}, {0, 1, 0}, {1, 0, 0}, {-1, 0, 0}};
        int[] kb = {knochen, 0, 0, 0};
        float[] kw = {1, 0, 0, 0};
        for (int i = 0; i < 6; i++) {
            int[] q = f[i];
            scheitel(e[q[0]], m, n[i], 0, kb, kw); scheitel(e[q[1]], m, n[i], 0, kb, kw); scheitel(e[q[2]], m, n[i], 0, kb, kw);
            scheitel(e[q[0]], m, n[i], 0, kb, kw); scheitel(e[q[2]], m, n[i], 0, kb, kw); scheitel(e[q[3]], m, n[i], 0, kb, kw);
        }
    }

    /** Ein Ellipsoid, starr am Knochen. */
    private void ellipsoid(double[] c, double[] r, int m, int knochen) {
        int la = 12, lo = 8;
        double[][][] P = new double[lo + 1][la + 1][], N = new double[lo + 1][la + 1][];
        for (int i = 0; i <= lo; i++) {
            double t = Math.PI * i / lo - Math.PI / 2;
            for (int j = 0; j <= la; j++) {
                double ph = 2 * Math.PI * j / la;
                double nx = Math.cos(t) * Math.cos(ph), ny = Math.cos(t) * Math.sin(ph), nz = Math.sin(t);
                P[i][j] = new double[] {c[0] + r[0] * nx, c[1] + r[1] * ny, c[2] + r[2] * nz};
                N[i][j] = new double[] {nx / r[0], ny / r[1], nz / r[2]};
            }
        }
        flaeche(P, N, m, starr(knochen));
    }

    // ------------------------------------------------------------------ das Pferd

    /** Das Pferd mit Haar und Geschirr. */
    public static Netz pferd(Pferdekoerper k, long startwert) { return pferd(k, startwert, false); }

    /**
     * Wie oben; mitLeinen: dazu je zwei Leinen und Zugstränge an vier Knochen über die des Körpers (Gespann.EXTRA), die
     * das Gespann auf ihre Strecke legt.
     */
    public static Netz pferd(Pferdekoerper k, long startwert, boolean mitLeinen) {
        Gespannbau g = new Gespannbau(k, startwert);
        Netz n = g.bauePferd();
        if (!mitLeinen) return n;
        Anschluesse an = anschluesse(k);
        int leder = g.material(0.03, 0.022, 0.016, LEDER, 0.3, 0, 0, 0);
        for (int i = 0; i < 2; i++) {
            double[] a = an.gebiss()[i];
            g.band(new double[][] {a, {a[0] - LEINE_LAENGE / 2, a[1], a[2]}, {a[0] - LEINE_LAENGE, a[1], a[2]}}, new double[] {0, 1, 0}, 0.022, leder, starr(k.knochen + i), false);
        }
        for (int i = 0; i < 2; i++) {
            double[] a = an.kumt()[i];
            g.band(new double[][] {a, {a[0] - STRANG_LAENGE / 2, a[1], a[2]}, {a[0] - STRANG_LAENGE, a[1], a[2]}}, new double[] {0, 0, 1}, 0.04, leder, starr(k.knochen + 2 + i), false);
        }
        return g.netz("Pferd im Gespann", k.knochen + 4);
    }

    private double zHuf, zBehang, xMaul;

    private Netz bauePferd() {
        // Grenzen für das Fell im Bild [G]
        zHuf = 0.075;
        zBehang = 0.30;
        double xmax = -9;
        for (int i = 0; i < k.ecken; i++) xmax = Math.max(xmax, k.lage[3 * i]);
        xMaul = xmax - 0.16;
        int fell = material(0, 0, 0, FELL, 0.05, zHuf, zBehang, xMaul);
        int haar = material(0, 0, 0, HAAR, 0.25, 0, 0, 0);
        int leder = material(0.022, 0.019, 0.017, LEDER, 0.35, 0, 0, 0);
        int polster = material(0.05, 0.03, 0.02, LEDER, 0.15, 0, 0, 0);
        int messing = material(0.55, 0.40, 0.16, METALL, 0.8, 0, 0, 0);
        // Körper
        double[] p = new double[3], q = new double[3], r = new double[3], nn = new double[3];
        int[] b = new int[4];
        float[] w = new float[4];
        for (int t = 0; t < k.dreiecke; t++) {
            for (int j = 0; j < 3; j++) {
                int i = k.dreieck[3 * t + j];
                p[0] = k.lage[3 * i]; p[1] = k.lage[3 * i + 1]; p[2] = k.lage[3 * i + 2];
                nn[0] = k.normale[3 * i]; nn[1] = k.normale[3 * i + 1]; nn[2] = k.normale[3 * i + 2];
                for (int m = 0; m < 4; m++) { b[m] = k.knochenEcke[4 * i + m]; w[m] = k.gewichtEcke[4 * i + m]; }
                scheitel(p, fell, nn, 0, b, w);
            }
        }
        maehne(haar);
        schweif(haar);
        kumt(polster, messing);
        zaum(leder, messing);
        rueckengurt(leder);
        umgang(leder);
        return netz("Pferd", k.knochen);
    }

    /**
     * Mähne am Kamm des Halses als Haarkarten (seit A31) [G]: je Station des Kamms zwei Karten links außen (gegeneinander
     * versetzt), eine kürzere links innen dicht am Hals und an jeder zweiten Station eine auf der rechten Seite (die dichte
     * Mähne des Kaltbluts fällt zum Teil auf beide Seiten, Kutsche2). Dazu der Schopf. Länge nach der Lage am Hals, am
     * längsten in der Mitte.
     */
    private void maehne(int m) {
        int a = k.index("neck"), z = k.index("head");
        // Kamm: Polylinie über die Köpfe von neck … head, je Station der höchste Punkt des Körpers nahe der Mittelebene
        int st = 40;
        double[][] kamm = new double[st][];
        double[] von = k.kopf[a], bis = k.kopf[z];
        for (int i = 0; i < st; i++) {
            double t = (i + 0.5) / st;
            double x = von[0] + (bis[0] - von[0]) * t;
            double best = -9;
            for (int e = 0; e < k.ecken; e++)
                if (Math.abs(k.lage[3 * e] - x) < 0.03 && Math.abs(k.lage[3 * e + 1]) < 0.08 && k.lage[3 * e + 2] > best) best = k.lage[3 * e + 2];
            kamm[i] = best > -9 ? new double[] {x, 0, best - 0.005} : null;
        }
        for (int i = 0; i < st; i++) {
            if (kamm[i] == null) continue;
            double t = (i + 0.5) / st;
            double basis = 0.20 + 0.16 * Math.sin(Math.PI * Math.min(1, t * 1.15));                    // [G]
            double[] c = kamm[i];
            for (int j = 0; j < 2; j++)
                karteAmHals(c, 1, basis * (0.85 + 0.35 * zufall.nextDouble()), 0.075, 0.022 + 0.010 * j, (j - 0.5) * 0.012, 0.15 * j, m);
            karteAmHals(c, 1, basis * (0.55 + 0.25 * zufall.nextDouble()), 0.06, 0.008, 0, 0.9, m);
            if (i % 2 == 0) karteAmHals(c, -1, basis * (0.40 + 0.30 * zufall.nextDouble()), 0.065, 0.014, 0, 0.45, m);
        }
        // Schopf: Karten von der Stirn nach vorn und unten
        double[] gen = k.kopf[z];
        for (int i = 0; i < 12; i++) {
            double y = -0.04 + 0.08 * i / 11.0;
            double[] a0 = {gen[0] + 0.02, y, gen[2] + 0.02};
            double lang = 0.8 + 0.4 * zufall.nextDouble();
            double[][] pts = new double[6][];
            for (int j = 0; j < 6; j++) {
                double u = j / 5.0;
                pts[j] = new double[] {a0[0] + 0.07 * u * lang, y * (1 + 0.6 * u), a0[2] + 0.02 - (0.17 * u * u + 0.03 * u) * lang};
            }
            karte(pts, new double[] {0, 1, 0}, 0.045, m, gewichte(a0), zufall.nextDouble(), i % 2 == 0 ? 0.0 : 0.5);
        }
    }

    /** Querschnitt des Körpers in der Ebene x = konstant: Mitte z und die Halbachsen in y und z, über z0. */
    private double[] querschnitt(double x, double z0, double dx) {
        double ymax = 0, zmin = 9, zmax = -9;
        for (int e = 0; e < k.ecken; e++) {
            double ex = k.lage[3 * e], ez = k.lage[3 * e + 2];
            if (Math.abs(ex - x) < dx && ez > z0) {
                ymax = Math.max(ymax, Math.abs(k.lage[3 * e + 1]));
                zmin = Math.min(zmin, ez);
                zmax = Math.max(zmax, ez);
            }
        }
        return new double[] {0.5 * (zmin + zmax), ymax, 0.5 * (zmax - zmin)};
    }

    /**
     * Eine Haarkarte vom Kamm über eine Seite des Halses (seite 1 links, −1 rechts) nach unten, abstand m über der Kontur
     * des Halses, um dx längs des Halses versetzt; zur Spitze hin etwas vom Hals ab (Fülle).
     */
    private void karteAmHals(double[] c, int seite, double laenge, double breite, double abstand, double dx, double tiefe, int m) {
        boolean[] hals = new boolean[k.knochen];
        for (String nm : new String[] {"neck", "neck.001", "neck.002", "neck.003", "head"}) hals[k.index(nm)] = true;
        double cx = c[0] + dx;
        // Mitte des Halsquerschnitts aus den Ecken des Halses
        double zmin = 9, zmax = -9;
        for (int e = 0; e < k.ecken; e++)
            if (hals[k.knochenEcke[4 * e]] && Math.abs(k.lage[3 * e] - cx) < 0.03) { zmin = Math.min(zmin, k.lage[3 * e + 2]); zmax = Math.max(zmax, k.lage[3 * e + 2]); }
        if (zmax < zmin) return;
        double zc = 0.5 * (zmin + zmax);
        int bins = 72;
        double[] r = kontur(new double[] {cx, 0, zc}, new double[] {1, 0, 0}, new double[] {0, 1, 0}, new double[] {0, 0, 1}, 0.03, bins, -9, hals);
        int teile = 7;
        int fein = 200;
        double[][] bahn = new double[fein + 1][];
        double[] bogen = new double[fein + 1];
        for (int i = 0; i <= fein; i++) {
            double w = Math.PI / 2 - Math.PI * i / fein;                     // von oben über die Seite bis unten
            double f = w / (2 * Math.PI) * bins, rr0 = r[((int) Math.floor(f) % bins + bins) % bins], rr1 = r[((int) Math.floor(f) + 1) % bins + (Math.floor(f) + 1 < 0 ? bins : 0)];
            double rr = rr0 + (rr1 - rr0) * (f - Math.floor(f)) + abstand;
            bahn[i] = new double[] {cx, seite * rr * Math.cos(w), zc + rr * Math.sin(w)};
            if (i > 0) bogen[i] = bogen[i - 1] + Pferdekoerper.abstand(bahn[i - 1], bahn[i]);
        }
        double[][] pts = new double[teile + 1][];
        int i = 0;
        for (int j = 0; j <= teile; j++) {
            double soll = laenge * j / teile;
            while (i < fein && bogen[i + 1] < soll) i++;
            double[] p = bahn[Math.min(i, fein)].clone();
            double u = j / (double) teile;
            p[0] -= 0.015 * u;                                              // leicht nach hinten [G]
            p[1] += seite * (0.012 + 0.02 * (1 - tiefe)) * u;               // und vom Hals ab, außen mehr [G]
            pts[j] = p;
        }
        pts[0][2] = Math.max(pts[0][2], c[2]);
        karte(pts, new double[] {1, 0, 0}, breite, m, gewichte(c), zufall.nextDouble(), tiefe);
    }

    /**
     * Schweif als Haarkarten (seit A31) [G]: drei Ringe um die Kette der Schweifknochen (innen 10, Mitte 16, außen 22
     * Karten), jede mit eigenem Ansatz längs der Rübe; nach unten fächern sie auf und hängen bis über das Sprunggelenk
     * hinab. Quer liegen die Karten tangential zum Ring, so hat der Schweif von hinten und von der Seite Fülle.
     */
    private void schweif(int m) {
        int[] kette = {k.index("tail"), k.index("tail.001"), k.index("tail.002"), k.index("tail.003")};
        double[][] achse = new double[5][];
        achse[0] = k.kopf[kette[0]];
        for (int i = 0; i < 4; i++) achse[i + 1] = k.spitze[kette[i]];
        double[] ende = achse[4];
        int[] zahl = {10, 16, 22};
        double[] weite = {0.45, 0.75, 1.0}, tiefe = {1.0, 0.5, 0.0};
        int teile = 9;
        for (int ring = 0; ring < 3; ring++)
            for (int i = 0; i < zahl[ring]; i++) {
                double wi = 2 * Math.PI * (i + 0.37 * ring) / zahl[ring];
                double ansatz = 0.03 + 0.25 * zufall.nextDouble();
                double zEnde = Math.max(0.40, ende[2] - 0.22) - 0.10 * zufall.nextDouble();
                double[][] bahn = new double[achse.length + 1][];
                System.arraycopy(achse, 0, bahn, 0, achse.length);
                bahn[achse.length] = new double[] {ende[0] - 0.05, ende[1], zEnde};
                double[][] pts = new double[teile + 1][];
                for (int j = 0; j <= teile; j++) {
                    double u = j / (double) teile;
                    double[] a = punktAuf(bahn, ansatz + (1 - ansatz) * u);
                    double rr = (0.035 + 0.12 * Math.pow(u, 1.2)) * weite[ring];  // Fächer nach unten [G]
                    pts[j] = new double[] {a[0] + 0.6 * rr * Math.cos(wi) - 0.02, a[1] + rr * Math.sin(wi), a[2] - 0.02 * u};
                }
                karteKette(pts, new double[] {-0.6 * Math.sin(wi), Math.cos(wi), 0}, 0.10 + 0.01 * ring, m, kette, achse, zufall.nextDouble(), tiefe[ring]);
            }
    }

    private static double[] punktAuf(double[][] l, double t) {
        double[] len = new double[l.length];
        for (int i = 1; i < l.length; i++) len[i] = len[i - 1] + Pferdekoerper.abstand(l[i - 1], l[i]);
        double s = t * len[l.length - 1];
        for (int i = 1; i < l.length; i++)
            if (s <= len[i] || i == l.length - 1) {
                double u = (s - len[i - 1]) / Math.max(1e-9, len[i] - len[i - 1]);
                return new double[] {l[i - 1][0] + (l[i][0] - l[i - 1][0]) * u, l[i - 1][1] + (l[i][1] - l[i - 1][1]) * u, l[i - 1][2] + (l[i][2] - l[i - 1][2]) * u};
            }
        return l[l.length - 1].clone();
    }

    /** Kumt: gepolsterter Ring um den Halsansatz, mit Bügeln aus Messing [G]. */
    /** Mitte, Achse, Querachsen und Ellipse des Halses am Kumt: {c, ax, u, v, ell}. Das Kumt sitzt am Ansatz des Halses vor dem Widerrist [G]. */
    private double[][] kumtRahmen() {
        int hals = k.index("neck"), n1 = k.index("neck.001");
        double[] a = k.kopf[hals], e = k.spitze[n1];
        double t = KUMT_LAGE;
        double[] c = {a[0] + t * (e[0] - a[0]), 0, a[2] + t * (e[2] - a[2])};
        double[] ax = norm(new double[] {e[0] - a[0], 0, e[2] - a[2]});
        // Ebene senkrecht zur Halsachse; u = links (y), v = in der Ebene nach oben
        double[] u = {0, 1, 0}, v = norm(kreuz(ax, u));
        if (v[2] < 0) v = new double[] {-v[0], -v[1], -v[2]};
        return new double[][] {c, ax, u, v, ellipse(c, ax, u, v, 0.035)};
    }

    /** Lage des Kumts auf der Halsachse (Anteil vom Ansatz) [G]. */
    static final double KUMT_LAGE = 0.16;

    private void kumt(int polster, int messing) {
        double[][] kr = kumtRahmen();
        double[] c = kr[0], ax = kr[1], u = kr[2], v = kr[3], ell = kr[4];
        int b = k.index("neck");
        int seg = 40, ring = 10;
        double rt = 0.05;
        double[][][] P = new double[seg + 1][ring + 1][];
        double[][][] N = new double[seg + 1][ring + 1][];
        for (int i = 0; i <= seg; i++) {
            double w = 2 * Math.PI * i / seg;
            double cy = ell[2] + (ell[0] + rt * 0.8) * Math.cos(w), cv = ell[3] + (ell[1] + rt * 0.8) * Math.sin(w);
            double[] mitte = {c[0] + u[0] * cy + v[0] * cv, c[1] + u[1] * cy + v[1] * cv, c[2] + u[2] * cy + v[2] * cv};
            double[] radial = norm(new double[] {u[0] * Math.cos(w) * ell[1] + v[0] * Math.sin(w) * ell[0], u[1] * Math.cos(w) * ell[1] + v[1] * Math.sin(w) * ell[0], u[2] * Math.cos(w) * ell[1] + v[2] * Math.sin(w) * ell[0]});
            double dicke = rt * (1.0 + 0.25 * Math.max(0, -Math.sin(w)));          // unten dicker (Brust) [G]
            for (int j = 0; j <= ring; j++) {
                double t = 2 * Math.PI * j / ring;
                double[] d = {radial[0] * Math.cos(t) + ax[0] * Math.sin(t) * 0.8, radial[1] * Math.cos(t) + ax[1] * Math.sin(t) * 0.8, radial[2] * Math.cos(t) + ax[2] * Math.sin(t) * 0.8};
                P[i][j] = new double[] {mitte[0] + dicke * d[0], mitte[1] + dicke * d[1], mitte[2] + dicke * d[2]};
                N[i][j] = d;
            }
        }
        flaeche(P, N, polster, starr(b));
        // Bügel: zwei Rohre über die Vorderseite des Kumts, oben mit Knauf [G]
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            double[][] pts = new double[13][];
            for (int i = 0; i <= 12; i++) {
                double w = -Math.PI / 2 + Math.PI * i / 12 * 1.05;
                double cy = ell[2] + sgn * (ell[0] + rt * 1.2) * Math.cos(w), cv = ell[3] + (ell[1] + rt * 1.2) * Math.sin(w);
                pts[i] = new double[] {c[0] + ax[0] * 0.045 + u[0] * cy + v[0] * cv, c[1] + u[1] * cy + v[1] * cv, c[2] + ax[2] * 0.045 + u[2] * cy + v[2] * cv};
            }
            rohr(pts, 0.012, messing, starr(b));
        }
    }

    /** Ellipse des Querschnitts in der Ebene durch c mit Normale ax: Halbachsen (u, v) und Mitte (u, v) [m]. */
    private double[] ellipse(double[] c, double[] ax, double[] u, double[] v, double dicke) {
        double umax = -9, umin = 9, vmax = -9, vmin = 9;
        for (int e = 0; e < k.ecken; e++) {
            double dx = k.lage[3 * e] - c[0], dy = k.lage[3 * e + 1] - c[1], dz = k.lage[3 * e + 2] - c[2];
            double h = dx * ax[0] + dy * ax[1] + dz * ax[2];
            if (Math.abs(h) > dicke) continue;
            double pu = dx * u[0] + dy * u[1] + dz * u[2], pv = dx * v[0] + dy * v[1] + dz * v[2];
            if (Math.abs(pv) > 0.6 || Math.abs(pu) > 0.6) continue;
            umax = Math.max(umax, pu); umin = Math.min(umin, pu); vmax = Math.max(vmax, pv); vmin = Math.min(vmin, pv);
        }
        return new double[] {0.5 * (umax - umin), 0.5 * (vmax - vmin), 0.5 * (umax + umin), 0.5 * (vmax + vmin)};
    }

    /** Zaum: Nasenriemen, Genickstück, Backenstücke und Scheuklappen [G]. */
    private void zaum(int leder, int messing) {
        int kopf = k.index("head");
        double[] a = k.kopf[kopf], e = k.spitze[kopf];
        double[] ax = norm(new double[] {e[0] - a[0], 0, e[2] - a[2]});
        double[] u = {0, 1, 0}, v = norm(kreuz(ax, u));
        if (v[0] < 0 && v[2] < 0) v = new double[] {-v[0], -v[1], -v[2]};
        double[] ringN = null, ringG = null;
        double[] lenN = {0.78, 0.10};                                    // Anteil der Kopflänge: Nase, Genick
        double[][] mitten = new double[2][];
        double[][] ellipsen = new double[2][];
        for (int r = 0; r < 2; r++) {
            double t = lenN[r];
            double[] c = {a[0] + (e[0] - a[0]) * t, 0, a[2] + (e[2] - a[2]) * t};
            double[] ell = ellipse(c, ax, u, v, 0.02);
            mitten[r] = c;
            ellipsen[r] = ell;
            int seg = 32;
            double[][] pts = new double[seg + 1][];
            for (int i = 0; i <= seg; i++) {
                double w = 2 * Math.PI * i / seg;
                double cy = ell[2] + (ell[0] + 0.008) * Math.cos(w), cv = ell[3] + (ell[1] + 0.008) * Math.sin(w);
                pts[i] = new double[] {c[0] + u[0] * cy + v[0] * cv, c[1] + u[1] * cy + v[1] * cv, c[2] + u[2] * cy + v[2] * cv};
            }
            band(pts, ax, 0.03, leder, starr(kopf), false);
        }
        // Backenstücke: auf jeder Seite vom Genick zum Nasenriemen, dazu die Scheuklappe auf Höhe der Augen
        for (int sgn = -1; sgn <= 1; sgn += 2) {
            double[][] pts = new double[2][];
            for (int r = 0; r < 2; r++) {
                double[] ell = ellipsen[r], c = mitten[r];
                double cy = ell[2] + sgn * (ell[0] + 0.009), cv = ell[3] + 0.1 * ell[1];
                pts[r] = new double[] {c[0] + u[0] * cy + v[0] * cv, c[1] + u[1] * cy + v[1] * cv, c[2] + u[2] * cy + v[2] * cv};
            }
            double[][] l = new double[5][];
            for (int i = 0; i <= 4; i++) {
                double t = i / 4.0;
                l[i] = new double[] {pts[1][0] + (pts[0][0] - pts[1][0]) * t, pts[1][1] + (pts[0][1] - pts[1][1]) * t, pts[1][2] + (pts[0][2] - pts[1][2]) * t};
            }
            band(l, new double[] {0, sgn, 0}, 0.03, leder, starr(kopf), false);
            // Scheuklappe: rundliche Platte 0,10 × 0,08 m, etwas abgestellt [G]
            double[] m0 = l[1];
            double[] auf = {v[0], v[1], v[2]}, vor = ax;
            int seg = 16;
            double[][] rand = new double[seg][];
            for (int i = 0; i < seg; i++) {
                double w = 2 * Math.PI * i / seg;
                rand[i] = new double[] {m0[0] + vor[0] * 0.05 * Math.cos(w) + auf[0] * (0.035 + 0.04 * Math.sin(w)), m0[1] + sgn * (0.025 + 0.012 * (1 + Math.cos(w))),
                        m0[2] + vor[2] * 0.05 * Math.cos(w) + auf[2] * (0.035 + 0.04 * Math.sin(w))};
            }
            double[] mm = {0, 0, 0};
            for (double[] pp : rand) { mm[0] += pp[0] / seg; mm[1] += pp[1] / seg; mm[2] += pp[2] / seg; }
            for (int i = 0; i < seg; i++) {
                double[] p1 = rand[i], p2 = rand[(i + 1) % seg];
                dreieck(mm, p1, p2, new double[] {0, sgn, 0}, leder, starr(kopf), true);
            }
        }
        // Gebiss-Ringe aus Messing an den Maulwinkeln [G]
        for (double[] m0 : gebissRinge()) {
            double[][] pts = new double[13][];
            for (int i = 0; i <= 12; i++) {
                double w = 2 * Math.PI * i / 12;
                pts[i] = new double[] {m0[0] + 0.03 * Math.cos(w), m0[1], m0[2] + 0.03 * Math.sin(w)};
            }
            rohr(pts, 0.005, messing, starr(kopf));
        }
    }

    /** Mitten der Gebissringe links und rechts (am Kopf, in Ruhe). */
    double[][] gebissRinge() {
        int kopf = k.index("head");
        double[] a = k.kopf[kopf], e = k.spitze[kopf];
        double[] ax = norm(new double[] {e[0] - a[0], 0, e[2] - a[2]});
        double[] u = {0, 1, 0}, v = norm(kreuz(ax, u));
        if (v[0] < 0 && v[2] < 0) v = new double[] {-v[0], -v[1], -v[2]};
        double t = 0.78;
        double[] c = {a[0] + (e[0] - a[0]) * t, 0, a[2] + (e[2] - a[2]) * t};
        double[] ell = ellipse(c, ax, u, v, 0.02);
        double[][] r = new double[2][];
        for (int i = 0; i < 2; i++) {
            double sgn = i == 0 ? 1 : -1;
            r[i] = new double[] {c[0] + ax[0] * 0.07 + v[0] * (ell[3] - 0.6 * ell[1]), sgn * (ell[0] + 0.004), c[2] + ax[2] * 0.07 + v[2] * (ell[3] - 0.6 * ell[1])};
        }
        return r;
    }

    /** Rückengurt hinter dem Widerrist mit Kammdeckel [G]. */
    private void rueckengurt(int leder) {
        double xs = k.kopf[k.index("chest.l")][0];
        double x = xs - 0.38;
        gurt(x, 0.09, leder, 0.012);
        // Kammdeckel: Kissen auf dem Rücken
        double[] q = querschnitt(x, 0.6, 0.03);
        double ztop = q[0] + q[2];
        double[][][] P = new double[6][6][];
        double[][][] N = new double[6][6][];
        for (int i = 0; i < 6; i++)
            for (int j = 0; j < 6; j++) {
                double a = -1 + 2 * i / 5.0, b2 = -1 + 2 * j / 5.0;
                double hoch = 0.05 * (1 - a * a) * (1 - 0.3 * b2 * b2);
                double y = 0.16 * b2, z = ztop + hoch + 0.01 - 0.25 * y * y;
                P[i][j] = new double[] {x + 0.08 * a, y, z};
                N[i][j] = new double[] {-a * 0.3, y * 2, 1};
            }
        flaeche(P, N, leder, null);
    }

    /** Umgang (Hinterzeug): waagerechter Riemen um die Hinterhand [G]. */
    private void umgang(int leder) {
        double zh = 0.62 * k.widerrist;
        double xh = k.kopf[k.index("shoulder.l")][0] + 0.05;
        int seg = 64;
        double[] c = {xh, 0, zh};
        double[] r = kontur(c, new double[] {0, 0, 1}, new double[] {1, 0, 0}, new double[] {0, 1, 0}, 0.03, seg, -1);
        // nur die hintere Hälfte: Winkel von 90° (links) über 180° (hinten) bis 270° (rechts)
        int von = seg / 4, bis = 3 * seg / 4;
        double[][] pts = new double[bis - von + 1][];
        for (int i = von; i <= bis; i++) {
            double w = 2 * Math.PI * i / seg, rr = r[i % seg] + 0.012;
            pts[i - von] = new double[] {xh + rr * Math.cos(w), rr * Math.sin(w), zh};
        }
        bandNah(pts, new double[] {0, 0, 1}, 0.07, leder);
    }

    /** Ein Gurt um den Rumpf in der Ebene x, mit den Gewichten der nächsten Ecken. */
    private void gurt(double x, double breite, int m, double abstand) {
        int seg = 48;
        double[] q = querschnitt(x, 0.3, 0.03);
        double[] c = {x, 0, q[0]};
        double[] r = kontur(c, new double[] {1, 0, 0}, new double[] {0, 1, 0}, new double[] {0, 0, 1}, 0.035, seg, 0.3);
        double[][] pts = new double[seg + 1][];
        for (int i = 0; i <= seg; i++) {
            double w = 2 * Math.PI * i / seg, rr = r[i % seg] + abstand;
            pts[i] = new double[] {x, rr * Math.cos(w), q[0] + rr * Math.sin(w)};
        }
        bandNah(pts, new double[] {1, 0, 0}, breite, m);
    }

    /**
     * Kontur des Körpers in einer Scheibe: alle Ecken mit |(p − c) · ax| < dicke, in der Ebene (u, v) um c nach Winkel
     * eingeteilt (bins), je Fach der größte Abstand; leere Fächer zwischen den Nachbarn, dann geglättet. Gibt je Fach den
     * Radius zurück (Winkel w = 2π i / bins, Richtung u cos w + v sin w).
     */
    private double[] kontur(double[] c, double[] ax, double[] u, double[] v, double dicke, int bins, double zMin) {
        return kontur(c, ax, u, v, dicke, bins, zMin, null);
    }

    /** Wie oben, nur Ecken, deren stärkster Knochen in nur liegt (null: alle). */
    private double[] kontur(double[] c, double[] ax, double[] u, double[] v, double dicke, int bins, double zMin, boolean[] nur) {
        double[] r = new double[bins];
        Arrays.fill(r, -1);
        for (int e = 0; e < k.ecken; e++) {
            if (nur != null && !nur[k.knochenEcke[4 * e]]) continue;
            double dx = k.lage[3 * e] - c[0], dy = k.lage[3 * e + 1] - c[1], dz = k.lage[3 * e + 2] - c[2];
            if (k.lage[3 * e + 2] < zMin) continue;
            if (Math.abs(dx * ax[0] + dy * ax[1] + dz * ax[2]) > dicke) continue;
            double pu = dx * u[0] + dy * u[1] + dz * u[2], pv = dx * v[0] + dy * v[1] + dz * v[2];
            int b = (int) Math.floor((Math.atan2(pv, pu) / (2 * Math.PI) + 1) * bins + 0.5) % bins;
            r[b] = Math.max(r[b], Math.hypot(pu, pv));
        }
        // Lücken füllen
        for (int pass = 0; pass < bins; pass++) {
            boolean leer = false;
            for (int i = 0; i < bins; i++) if (r[i] < 0) {
                double a = r[(i + bins - 1) % bins], b = r[(i + 1) % bins];
                if (a >= 0 && b >= 0) r[i] = 0.5 * (a + b); else if (a >= 0) r[i] = a; else if (b >= 0) r[i] = b; else leer = true;
            }
            if (!leer) break;
        }
        for (int i = 0; i < bins; i++) if (r[i] < 0) r[i] = 0.1;
        // glätten (gleitendes Maximum, dann Mittel), damit der Riemen nicht in Mulden fällt
        double[] m = new double[bins];
        for (int i = 0; i < bins; i++) m[i] = Math.max(r[i], 0.5 * (r[(i + bins - 1) % bins] + r[(i + 1) % bins]));
        for (int i = 0; i < bins; i++) r[i] = (m[(i + bins - 1) % bins] + 2 * m[i] + m[(i + 1) % bins]) / 4;
        return r;
    }

    // ------------------------------------------------------------------ Formen

    /** Band durch die Punkte, Breite quer zu seiner Richtung in Richtung b; Gewichte für alle gleich; haar: 0 → 1 entlang. */
    private void band(double[][] pts, double[] quer, double breite, int m, Object gew, boolean haar) {
        int[] kb = new int[4];
        float[] kw = new float[4];
        gewichtAus(gew, kb, kw);
        for (int i = 0; i + 1 < pts.length; i++) {
            double[] a = pts[i], b = pts[i + 1];
            double[] t = norm(new double[] {b[0] - a[0], b[1] - a[1], b[2] - a[2]});
            double[] q = norm(kreuz(kreuz(t, quer), t));
            if (q[0] * quer[0] + q[1] * quer[1] + q[2] * quer[2] < 0) q = new double[] {-q[0], -q[1], -q[2]};
            double[] nrm = norm(kreuz(t, q));
            double h = 0.5 * breite;
            double ha = haar ? i / (double) (pts.length - 1) : 0, hb = haar ? (i + 1) / (double) (pts.length - 1) : 0;
            double[] a1 = {a[0] - q[0] * h, a[1] - q[1] * h, a[2] - q[2] * h}, a2 = {a[0] + q[0] * h, a[1] + q[1] * h, a[2] + q[2] * h};
            double[] b1 = {b[0] - q[0] * h, b[1] - q[1] * h, b[2] - q[2] * h}, b2 = {b[0] + q[0] * h, b[1] + q[1] * h, b[2] + q[2] * h};
            scheitel(a1, m, nrm, ha, kb, kw); scheitel(b1, m, nrm, hb, kb, kw); scheitel(b2, m, nrm, hb, kb, kw);
            scheitel(a1, m, nrm, ha, kb, kw); scheitel(b2, m, nrm, hb, kb, kw); scheitel(a2, m, nrm, ha, kb, kw);
        }
    }

    /** Band mit den Gewichten der nächsten Ecke je Punkt (folgt dem Körper, auch über Gelenke). */
    private void bandNah(double[][] pts, double[] quer, double breite, int m) {
        for (int i = 0; i + 1 < pts.length; i++) {
            double[] a = pts[i], b = pts[i + 1];
            double[] t = norm(new double[] {b[0] - a[0], b[1] - a[1], b[2] - a[2]});
            double[] q = norm(kreuz(kreuz(t, quer), t));
            if (q[0] * quer[0] + q[1] * quer[1] + q[2] * quer[2] < 0) q = new double[] {-q[0], -q[1], -q[2]};
            double[] nrm = norm(kreuz(t, q));
            double h = 0.5 * breite;
            int[] ba = new int[4], bb = new int[4];
            float[] wa = new float[4], wb = new float[4];
            gewichtAus(a, ba, wa);
            gewichtAus(b, bb, wb);
            double[] a1 = {a[0] - q[0] * h, a[1] - q[1] * h, a[2] - q[2] * h}, a2 = {a[0] + q[0] * h, a[1] + q[1] * h, a[2] + q[2] * h};
            double[] b1 = {b[0] - q[0] * h, b[1] - q[1] * h, b[2] - q[2] * h}, b2 = {b[0] + q[0] * h, b[1] + q[1] * h, b[2] + q[2] * h};
            scheitel(a1, m, nrm, 0, ba, wa); scheitel(b1, m, nrm, 0, bb, wb); scheitel(b2, m, nrm, 0, bb, wb);
            scheitel(a1, m, nrm, 0, ba, wa); scheitel(b2, m, nrm, 0, bb, wb); scheitel(a2, m, nrm, 0, ba, wa);
        }
    }

    /** Band, dessen Punkte je nach Lage entlang der Kette an deren Knochen hängen (Schweif). */
    private void bandKette(double[][] pts, double[] quer, double breite, int m, int[] kette, double[][] achse) {
        for (int i = 0; i + 1 < pts.length; i++) {
            double[] a = pts[i], b = pts[i + 1];
            double[] t = norm(new double[] {b[0] - a[0], b[1] - a[1], b[2] - a[2]});
            double[] q = norm(kreuz(kreuz(t, quer), t));
            double[] nrm = norm(kreuz(t, q));
            double h = 0.5 * breite;
            double ha = i / (double) (pts.length - 1), hb = (i + 1) / (double) (pts.length - 1);
            int[] ba = new int[4], bb = new int[4];
            float[] wa = new float[4], wb = new float[4];
            ketteGewicht(a, kette, achse, ba, wa);
            ketteGewicht(b, kette, achse, bb, wb);
            double[] a1 = {a[0] - q[0] * h, a[1] - q[1] * h, a[2] - q[2] * h}, a2 = {a[0] + q[0] * h, a[1] + q[1] * h, a[2] + q[2] * h};
            double[] b1 = {b[0] - q[0] * h, b[1] - q[1] * h, b[2] - q[2] * h}, b2 = {b[0] + q[0] * h, b[1] + q[1] * h, b[2] + q[2] * h};
            scheitel(a1, m, nrm, ha, ba, wa); scheitel(b1, m, nrm, hb, bb, wb); scheitel(b2, m, nrm, hb, bb, wb);
            scheitel(a1, m, nrm, ha, ba, wa); scheitel(b2, m, nrm, hb, bb, wb); scheitel(a2, m, nrm, ha, ba, wa);
        }
    }

    /**
     * Haarkarte (seit A31): ein Band wie {@link #band}, dazu je Scheitel quer (−1 links, +1 rechts über die Karte), der
     * Startwert der Karte und die Tiefe im Haar; das Bild zeichnet darauf einzelne Stränge mit Durchsicht.
     */
    private void karte(double[][] pts, double[] quer, double breite, int m, Object gew, double startwert, double tiefe) {
        int[] kb = new int[4];
        float[] kw = new float[4];
        gewichtAus(gew, kb, kw);
        karteMit(pts, quer, breite, m, startwert, tiefe, (p, b, w) -> { System.arraycopy(kb, 0, b, 0, 4); System.arraycopy(kw, 0, w, 0, 4); });
    }

    /** Haarkarte, deren Punkte je nach Lage entlang der Kette an deren Knochen hängen (Schweif). */
    private void karteKette(double[][] pts, double[] quer, double breite, int m, int[] kette, double[][] achse, double startwert, double tiefe) {
        karteMit(pts, quer, breite, m, startwert, tiefe, (p, b, w) -> ketteGewicht(p, kette, achse, b, w));
    }

    private interface Gewicht { void fuer(double[] p, int[] b, float[] w); }

    private void karteMit(double[][] pts, double[] quer, double breite, int m, double startwert, double tiefe, Gewicht gw) {
        double[] kl = {-1, startwert, tiefe}, kr = {1, startwert, tiefe};
        for (int i = 0; i + 1 < pts.length; i++) {
            double[] a = pts[i], b = pts[i + 1];
            double[] t = norm(new double[] {b[0] - a[0], b[1] - a[1], b[2] - a[2]});
            double[] q = norm(kreuz(kreuz(t, quer), t));
            if (q[0] * quer[0] + q[1] * quer[1] + q[2] * quer[2] < 0) q = new double[] {-q[0], -q[1], -q[2]};
            double[] nrm = norm(kreuz(t, q));
            double h = 0.5 * breite;
            double ha = i / (double) (pts.length - 1), hb = (i + 1) / (double) (pts.length - 1);
            int[] ba = new int[4], bb = new int[4];
            float[] wa = new float[4], wb = new float[4];
            gw.fuer(a, ba, wa);
            gw.fuer(b, bb, wb);
            double[] a1 = {a[0] - q[0] * h, a[1] - q[1] * h, a[2] - q[2] * h}, a2 = {a[0] + q[0] * h, a[1] + q[1] * h, a[2] + q[2] * h};
            double[] b1 = {b[0] - q[0] * h, b[1] - q[1] * h, b[2] - q[2] * h}, b2 = {b[0] + q[0] * h, b[1] + q[1] * h, b[2] + q[2] * h};
            scheitel(a1, m, nrm, ha, ba, wa, kl); scheitel(b1, m, nrm, hb, bb, wb, kl); scheitel(b2, m, nrm, hb, bb, wb, kr);
            scheitel(a1, m, nrm, ha, ba, wa, kl); scheitel(b2, m, nrm, hb, bb, wb, kr); scheitel(a2, m, nrm, ha, ba, wa, kr);
        }
    }

    private void ketteGewicht(double[] p, int[] kette, double[][] achse, int[] b, float[] w) {
        // nächstes Glied der Kette; zwischen zwei Gliedern gemischt
        double best = 1e9;
        int bi = 0;
        double bt = 0;
        for (int i = 0; i < kette.length; i++) {
            double[] a = achse[i], e = achse[i + 1];
            double[] ab = {e[0] - a[0], e[1] - a[1], e[2] - a[2]};
            double l2 = ab[0] * ab[0] + ab[1] * ab[1] + ab[2] * ab[2];
            double t = Math.max(0, Math.min(1, ((p[0] - a[0]) * ab[0] + (p[1] - a[1]) * ab[1] + (p[2] - a[2]) * ab[2]) / l2));
            double d = Math.pow(p[0] - a[0] - ab[0] * t, 2) + Math.pow(p[1] - a[1] - ab[1] * t, 2) + Math.pow(p[2] - a[2] - ab[2] * t, 2);
            if (d < best) { best = d; bi = i; bt = t; }
        }
        Arrays.fill(b, 0);
        Arrays.fill(w, 0);
        b[0] = kette[bi];
        if (bt > 0.5 && bi + 1 < kette.length) {
            double f = Math.min(0.5, bt - 0.5);
            b[1] = kette[bi + 1];
            w[0] = (float) (1 - f);
            w[1] = (float) f;
        } else w[0] = 1;
    }

    /** Ein Rohr (geschlossener Querschnitt, 6 Seiten) durch die Punkte. */
    private void rohr(double[][] pts, double r, int m, Object gew) {
        int[] kb = new int[4];
        float[] kw = new float[4];
        gewichtAus(gew, kb, kw);
        int seiten = 6;
        double[][][] P = new double[pts.length][seiten + 1][];
        double[][][] N = new double[pts.length][seiten + 1][];
        for (int i = 0; i < pts.length; i++) {
            double[] t = norm(i + 1 < pts.length ? sub(pts[i + 1], pts[i]) : sub(pts[i], pts[i - 1]));
            double[] a = norm(kreuz(t, Math.abs(t[2]) < 0.9 ? new double[] {0, 0, 1} : new double[] {1, 0, 0}));
            double[] b = kreuz(t, a);
            for (int j = 0; j <= seiten; j++) {
                double w = 2 * Math.PI * j / seiten;
                double[] d = {a[0] * Math.cos(w) + b[0] * Math.sin(w), a[1] * Math.cos(w) + b[1] * Math.sin(w), a[2] * Math.cos(w) + b[2] * Math.sin(w)};
                P[i][j] = new double[] {pts[i][0] + r * d[0], pts[i][1] + r * d[1], pts[i][2] + r * d[2]};
                N[i][j] = d;
            }
        }
        flaeche(P, N, m, gew);
    }

    /** Fläche aus einem Gitter von Punkten mit Normalen; gew: Knochen (starr) oder null (nächste Ecke je Punkt). */
    private void flaeche(double[][][] P, double[][][] N, int m, Object gew) {
        int[] kb = new int[4];
        float[] kw = new float[4];
        if (gew != null) gewichtAus(gew, kb, kw);
        for (int i = 0; i + 1 < P.length; i++)
            for (int j = 0; j + 1 < P[i].length; j++) {
                double[][] q = {P[i][j], P[i + 1][j], P[i + 1][j + 1], P[i][j + 1]};
                double[][] nq = {N[i][j], N[i + 1][j], N[i + 1][j + 1], N[i][j + 1]};
                int[][] ord = {{0, 1, 2}, {0, 2, 3}};
                for (int[] o : ord)
                    for (int c : o) {
                        if (gew == null) gewichtAus(q[c], kb, kw);
                        scheitel(q[c], m, nq[c], 0, kb, kw);
                    }
            }
    }

    private void dreieck(double[] a, double[] b, double[] c, double[] nrm, int m, Object gew, boolean beide) {
        int[] kb = new int[4];
        float[] kw = new float[4];
        gewichtAus(gew, kb, kw);
        scheitel(a, m, nrm, 0, kb, kw);
        scheitel(b, m, nrm, 0, kb, kw);
        scheitel(c, m, nrm, 0, kb, kw);
    }

    /** Gewichte: int[] {Knochen} starr, double[] Punkt (nächste Ecke des Körpers). */
    private void gewichtAus(Object g, int[] b, float[] w) {
        Arrays.fill(b, 0);
        Arrays.fill(w, 0);
        if (g instanceof int[] kn) { b[0] = kn[0]; w[0] = 1; return; }
        if (g instanceof float[][] fw) { for (int j = 0; j < 4; j++) { b[j] = (int) fw[0][j]; w[j] = fw[1][j]; } return; }
        double[] p = (double[]) g;
        int best = 0;
        double bd = 1e9;
        for (int e = 0; e < k.ecken; e++) {
            double d = Math.pow(k.lage[3 * e] - p[0], 2) + Math.pow(k.lage[3 * e + 1] - p[1], 2) + Math.pow(k.lage[3 * e + 2] - p[2], 2);
            if (d < bd) { bd = d; best = e; }
        }
        for (int j = 0; j < 4; j++) { b[j] = k.knochenEcke[4 * best + j]; w[j] = k.gewichtEcke[4 * best + j]; }
    }

    private float[][] gewichte(double[] p) {
        int[] b = new int[4];
        float[] w = new float[4];
        gewichtAus(p, b, w);
        return new float[][] {{b[0], b[1], b[2], b[3]}, w};
    }

    private static int[] starr(int b) { return new int[] {b}; }

    static double[] norm(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return l < 1e-12 ? new double[] {0, 0, 1} : new double[] {a[0] / l, a[1] / l, a[2] / l};
    }

    static double[] kreuz(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    static double[] sub(double[] a, double[] b) { return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]}; }
}
