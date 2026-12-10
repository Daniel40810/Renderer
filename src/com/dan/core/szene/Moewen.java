package com.dan.core.szene;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Silbermöwen im Aufwind über einer Kante (seit Sylt 2, U9d): je Anker aus {@code bau/moewen.txt} (Ost, Nord, Höhe der
 * Kante; die Aufbereitung legt sie längs des Kliffs ab) ein paar Möwen, die im Hangaufwind segeln – ohne Flügelschlag,
 * in langen Schleifen längs der Kante, in den Kurven nach der Fliehkraft geneigt (tan φ = v²/(g r)). Die Bahn ist eine
 * Funktion der Zeit; es gibt keinen Zustand, Standbilder sind wiederholbar.
 * <p>
 * Das Netz ist die Möwe aus {@code com.dan.flock.GullMesh} (Kopie in {@link #netz}, Flügel in Segelstellung), im Format von
 * {@code physics.auftrieb.Schiffbau} (je Scheitel 12 float, Materialien zu 8) für {@code render.schwimmer.Schwimmerbild}:
 * je Möwe ein Körper, {@link #lagen} je Bild 16 double (Spalten, Körper → Welt, x Ost, y Nord, z oben).
 * <p>
 * Wetter und Tag [G]: Nachts (Sonne unter −6°) und ab 24 m/s Wind fliegt keine; ab 17 m/s fliegen sie 10 m tiefer und
 * schneller.
 */
public final class Moewen {
    public static final String VERSION = "0.1";
    public static final String DATEI = "moewen.txt";
    /** Möwen je Anker [G]. */
    public static final int JE_ANKER = 5;

    record Moewe(double e, double n, double h, double a, double b, double v, double phase, double hub, double richtung) { }

    private final List<Moewe> moewen = new ArrayList<>();
    public volatile boolean an = true;

    public Moewen(List<double[]> anker) {
        java.util.Random r = new java.util.Random(1856);
        for (double[] k : anker)
            for (int i = 0; i < JE_ANKER; i++) {
                double a = 100 + 90 * r.nextDouble(), b = 55 + 20 * r.nextDouble();
                moewen.add(new Moewe(k[0] - 15 - 25 * r.nextDouble(), k[1] + (r.nextDouble() - 0.5) * 150, k[2] + 6 + 16 * r.nextDouble(),
                        a, b, 9 + 3.5 * r.nextDouble(), 2 * Math.PI * r.nextDouble(), 3 + 4 * r.nextDouble(), r.nextBoolean() ? 1 : -1));
            }
    }

    public int zahl() { return moewen.size(); }

    /** Aus {@code bau/moewen.txt} (je Zeile Ost Nord Höhe); null, wenn es keine gibt. */
    public static Moewen lies(File gebiet) throws IOException {
        File f = new File(new File(gebiet, "bau"), DATEI);
        if (!f.isFile()) return null;
        List<double[]> l = new ArrayList<>();
        for (String z : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            String s = z.trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            String[] t = s.split("\\s+");
            l.add(new double[] {Double.parseDouble(t[0]), Double.parseDouble(t[1]), Double.parseDouble(t[2])});
        }
        return l.isEmpty() ? null : new Moewen(l);
    }

    /** Schreibt die Anker (für die Aufbereitung). */
    public static void schreibe(File bauOrdner, List<double[]> anker) throws IOException {
        List<String> l = new ArrayList<>();
        l.add("# Möwen im Aufwind: Anker an der Kante, Ost Nord Höhe (m UTM, m NHN)");
        for (double[] a : anker) l.add(String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", a[0], a[1], a[2]));
        Files.write(new File(bauOrdner, DATEI).toPath(), l, StandardCharsets.UTF_8);
    }

    /** Ort einer Möwe zur Zeit t (s): Ost, Nord, Höhe. */
    static double[] ort(Moewe m, double t, double tiefer, double schneller) {
        double rm = 0.5 * (m.a() + m.b()), om = m.richtung() * m.v() * schneller / rm;
        double th = m.phase() + om * t;
        return new double[] {m.e() + m.b() * Math.cos(th), m.n() + m.a() * Math.sin(th), m.h() - tiefer + m.hub() * Math.sin(2 * th + m.phase())};
    }

    /**
     * Die Lagen zur Zeit t (s, beliebiger Nullpunkt), bei der Sonne sonneGrad über dem Horizont und dem Wind U (m/s): je
     * Möwe 16 double; eine Möwe, die nicht fliegt, hat NaN.
     */
    public double[] lagen(double t, double sonneGrad, double wind) {
        double[] l = new double[16 * moewen.size()];
        boolean fliegen = an && sonneGrad > -6 && wind < 24;
        double tiefer = wind >= 17 ? 10 : 0, schneller = wind >= 17 ? 1.3 : 1;
        for (int i = 0; i < moewen.size(); i++) {
            int o = 16 * i;
            if (!fliegen) { java.util.Arrays.fill(l, o, o + 16, Double.NaN); continue; }
            Moewe m = moewen.get(i);
            double dt = 0.05;
            double[] p0 = ort(m, t - dt, tiefer, schneller), p = ort(m, t, tiefer, schneller), p1 = ort(m, t + dt, tiefer, schneller);
            double vx = (p1[0] - p0[0]) / (2 * dt), vy = (p1[1] - p0[1]) / (2 * dt), vz = (p1[2] - p0[2]) / (2 * dt);
            double ax = (p1[0] - 2 * p[0] + p0[0]) / (dt * dt), ay = (p1[1] - 2 * p[1] + p0[1]) / (dt * dt);
            double vh = Math.max(1e-6, Math.hypot(vx, vy));
            // vorn: in Flugrichtung, leicht nach der Steigung geneigt
            double[] f = {vx / vh, vy / vh, 0};
            double steig = Math.atan2(vz, vh) * 0.7;
            f = new double[] {f[0] * Math.cos(steig), f[1] * Math.cos(steig), Math.sin(steig)};
            // Querbeschleunigung (links positiv) und Neigung
            double[] links0 = {-vy / vh, vx / vh, 0};
            double aq = ax * links0[0] + ay * links0[1];
            double phi = Math.max(-0.7, Math.min(0.7, Math.atan(aq / 9.81)));
            // links und oben um die Längsachse um phi gedreht (Kurve nach links: linke Schwinge tiefer)
            double[] oben0 = cross(f, links0);
            double c = Math.cos(phi), s = Math.sin(phi);
            double[] links = {links0[0] * c - oben0[0] * s, links0[1] * c - oben0[1] * s, links0[2] * c - oben0[2] * s};
            double[] oben = cross(f, links);
            for (int k = 0; k < 3; k++) { l[o + k] = f[k]; l[o + 4 + k] = links[k]; l[o + 8 + k] = oben[k]; }
            l[o + 3] = 0; l[o + 7] = 0; l[o + 11] = 0;
            l[o + 12] = p[0]; l[o + 13] = p[1]; l[o + 14] = p[2]; l[o + 15] = 1;
        }
        return l;
    }

    static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    // ------------------------------------------------------------------ Netz (Kopie aus com.dan.flock.GullMesh)

    static final double[] WHITE = {0.78, 0.78, 0.76}, MANTLE = {0.33, 0.36, 0.4}, BLACK = {0.025, 0.025, 0.03}, BEAK = {0.75, 0.55, 0.05},
            EYE = {0.02, 0.02, 0.02};
    static final double[][] FARBEN = {WHITE, MANTLE, BLACK, BEAK, EYE};
    static final double SHOULDER_X = 0.06, SHOULDER_Y = 0.03, WRIST_X = 0.44;
    /** Segelstellung [G, wie GullMesh.wing für SOAR]: Anhebung innen, zusätzlich außen (rad). */
    static final double DIH = 0.2, OUT = -0.25;

    /** Scheitel einer Möwe in den Koordinaten von GullMesh (x rechts, y oben, z hinten): Ort, Normale, Farbe (Nummer). */
    private static final class Bau {
        final List<double[]> v = new ArrayList<>();

        void put(double[] p, double[] nn, int farbe, int teil) { v.add(new double[] {p[0], p[1], p[2], nn[0], nn[1], nn[2], farbe, teil}); }

        void tri(double[] a, double[] b, double[] c, int farbe, int teil) {
            double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2], wx = c[0] - a[0], wy = c[1] - a[1], wz = c[2] - a[2];
            double x = uy * wz - uz * wy, y = uz * wx - ux * wz, z = ux * wy - uy * wx, l = Math.max(1e-12, Math.sqrt(x * x + y * y + z * z));
            double[] nn = {x / l, y / l, z / l};
            put(a, nn, farbe, teil); put(b, nn, farbe, teil); put(c, nn, farbe, teil);
        }

        void ellipsoid(double cx, double cy, double cz, double rx, double ry, double rz, int farbe, int seg) {
            int rings = seg / 2;
            for (int j = 0; j < rings; j++)
                for (int i = 0; i < seg; i++) {
                    double t0 = Math.PI * j / rings, t1 = Math.PI * (j + 1) / rings, a0 = 2 * Math.PI * i / seg, a1 = 2 * Math.PI * (i + 1) / seg;
                    double[][] q = {sp(t0, a0), sp(t1, a0), sp(t1, a1), sp(t0, a1)};
                    for (int[] tr : new int[][] {{0, 1, 2}, {0, 2, 3}})
                        for (int k : tr) {
                            double[] d = q[k];
                            double[] nn = norm(new double[] {d[0] / rx, d[1] / ry, d[2] / rz});
                            put(new double[] {cx + d[0] * rx, cy + d[1] * ry, cz + d[2] * rz}, nn, farbe, 0);
                        }
                }
        }

        void plate(double[][] poly, int[] farbeOben, int unten, int teil) {
            for (int i = 1; i + 1 < poly.length; i++) {
                double[] a = poly[0], b = poly[i], c = poly[i + 1];
                int ct = farbeOben[Math.min(i - 1, farbeOben.length - 1)];
                tri(up(a, 0.002), up(c, 0.002), up(b, 0.002), ct, teil);
                tri(up(a, -0.002), up(b, -0.002), up(c, -0.002), unten, teil);
            }
        }
    }

    static double[] sp(double t, double a) { return new double[] {Math.sin(t) * Math.sin(a), Math.cos(t), Math.sin(t) * Math.cos(a)}; }
    static double[] norm(double[] a) { double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]); return new double[] {a[0] / l, a[1] / l, a[2] / l}; }
    static double[] up(double[] p, double d) { return new double[] {p[0], p[1] + d, p[2]}; }
    static double[][] rev(double[][] p) { double[][] r = new double[p.length][]; for (int i = 0; i < p.length; i++) r[i] = p[p.length - 1 - i]; return r; }

    /** Dreht p um die Achse z (längs) durch (x0, y0) um a (rad). */
    static double[] dreh(double[] p, double x0, double y0, double a) {
        double x = p[0] - x0, y = p[1] - y0, c = Math.cos(a), s = Math.sin(a);
        return new double[] {x0 + x * c - y * s, y0 + x * s + y * c, p[2]};
    }

    /** Eine Möwe (ohne Beine, Flügel in Segelstellung) in den Koordinaten von GullMesh. */
    static List<double[]> moewe() {
        int W = 0, M = 1, B = 2, S = 3, E = 4;
        Bau m = new Bau();
        m.ellipsoid(0, 0, 0.02, 0.075, 0.075, 0.24, W, 14);
        m.ellipsoid(0, 0.05, -0.24, 0.05, 0.05, 0.06, W, 10);
        double[] b0 = {0, 0.05, -0.29}, bl = {-0.012, 0.045, -0.29}, br = {0.012, 0.045, -0.29}, tip = {0, 0.035, -0.36}, bd = {0, 0.032, -0.29};
        m.tri(b0, bl, tip, S, 0); m.tri(b0, tip, br, S, 0); m.tri(bl, bd, tip, S, 0); m.tri(bd, br, tip, S, 0);
        m.ellipsoid(0.04, 0.065, -0.26, 0.008, 0.008, 0.008, E, 6);
        m.ellipsoid(-0.04, 0.065, -0.26, 0.008, 0.008, 0.008, E, 6);
        m.plate(new double[][] {{-0.06, 0.01, 0.2}, {0.06, 0.01, 0.2}, {0.07, 0.0, 0.34}, {-0.07, 0.0, 0.34}}, new int[] {W}, W, 0);
        m.plate(new double[][] {{-0.07, 0.07, -0.08}, {0.07, 0.07, -0.08}, {0.06, 0.07, 0.16}, {-0.06, 0.07, 0.16}}, new int[] {M}, W, 0);
        for (int s = -1; s <= 1; s += 2) {
            double sx = s, x0 = SHOULDER_X, xw = WRIST_X, xt = 0.70;
            double[][] inner = {{sx * x0, SHOULDER_Y, -0.09}, {sx * xw, SHOULDER_Y, -0.07}, {sx * xw, SHOULDER_Y, 0.13}, {sx * x0, SHOULDER_Y, 0.15}};
            double[][] outer = {{sx * xw, SHOULDER_Y, -0.07}, {sx * 0.6, SHOULDER_Y, -0.02}, {sx * xt, SHOULDER_Y, 0.06}, {sx * 0.6, SHOULDER_Y, 0.11}, {sx * xw, SHOULDER_Y, 0.13}};
            if (s < 0) { inner = rev(inner); outer = rev(outer); }
            m.plate(inner, new int[] {M}, W, 1);
            m.plate(outer, s < 0 ? new int[] {B, M, M} : new int[] {M, M, B}, W, 2);
            m.tri(new double[] {sx * 0.6, SHOULDER_Y - 0.003, -0.02}, new double[] {sx * xt, SHOULDER_Y - 0.003, 0.06}, new double[] {sx * 0.6, SHOULDER_Y - 0.003, 0.11}, B, 2);
            m.tri(new double[] {sx * 0.6, SHOULDER_Y - 0.003, -0.02}, new double[] {sx * 0.6, SHOULDER_Y - 0.003, 0.11}, new double[] {sx * xt, SHOULDER_Y - 0.003, 0.06}, B, 2);
        }
        // Segelstellung: Innenflügel um die Schulter, Außenflügel dazu um das Handgelenk
        for (double[] q : m.v) {
            int teil = (int) q[7];
            if (teil == 0) continue;
            double sg = Math.signum(q[0]);
            double[] p = {q[0], q[1], q[2]}, n = {q[3], q[4], q[5]};
            if (teil == 2) {
                double[] w = dreh(p, sg * WRIST_X, SHOULDER_Y, sg * OUT);
                n = dreh(n, 0, 0, sg * OUT);
                p = w;
            }
            p = dreh(p, sg * SHOULDER_X, SHOULDER_Y, sg * DIH);
            n = dreh(n, 0, 0, sg * DIH);
            q[0] = p[0]; q[1] = p[1]; q[2] = p[2]; q[3] = n[0]; q[4] = n[1]; q[5] = n[2];
        }
        return m.v;
    }

    /**
     * Das Netz für Schwimmerbild: alle Möwen hintereinander, je Scheitel 12 float (Lage im Körper: x vorn, y links, z oben;
     * Material; Normale; Nummer des Körpers; u v w; 0).
     */
    public float[] netz() {
        List<double[]> v = moewe();
        float[] r = new float[12 * v.size() * moewen.size()];
        int o = 0;
        for (int k = 0; k < moewen.size(); k++)
            for (double[] q : v) {
                // GullMesh: x rechts, y oben, z hinten → Körper: vorn = −z, links = −x, oben = y
                r[o] = (float) -q[2]; r[o + 1] = (float) -q[0]; r[o + 2] = (float) q[1]; r[o + 3] = (float) q[6];
                r[o + 4] = (float) -q[5]; r[o + 5] = (float) -q[3]; r[o + 6] = (float) q[4]; r[o + 7] = k;
                o += 12;
            }
        return r;
    }

    /** Die Materialien (je 8 float: Albedo R G B, Art matt, Glanz, 0, 0, Teil 0). */
    public static float[] material() {
        float[] r = new float[8 * FARBEN.length];
        for (int i = 0; i < FARBEN.length; i++) {
            r[8 * i] = (float) FARBEN[i][0]; r[8 * i + 1] = (float) FARBEN[i][1]; r[8 * i + 2] = (float) FARBEN[i][2];
            r[8 * i + 4] = i == 3 ? 0.3f : 0.05f;
        }
        return r;
    }
}
