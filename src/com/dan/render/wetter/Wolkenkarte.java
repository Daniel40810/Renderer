package com.dan.render.wetter;

/**
 * Die Wolkenkarte (seit Wetter W2): ein kachelbares Rauschen in vier Kanälen, einmal im Prozessor gerechnet und als Bild
 * „Wetter/Wolken“ abgelegt ({@code core/gpu/wetter.glsl} liest es). Jeder Kanal ist auf 0 … 1 gleich verteilt (über den
 * Rang), damit eine Schwelle 1 − b genau den Anteil b deckt:
 * <ul>
 * <li>r Schicht: fBm aus Gradientenrauschen (Grundperiode 4 je Kachel, sechs Oktaven);</li>
 * <li>g Haufen: Zellen (1 − Abstand zum nächsten Punkt, Periode 12) mit fBm-Rand;</li>
 * <li>b Feines: fBm ab Periode 32 (vier Oktaven), für Fransen, Schauerränder und Schneeflecken;</li>
 * <li>a große Zellen (Periode 4), für Türme und Schauer.</li>
 * </ul>
 * Alles ist in der Kachel periodisch; dieselbe Saat gibt dieselbe Karte.
 */
public final class Wolkenkarte {
    public static final int N = 512;

    private Wolkenkarte() { }

    /** Die Karte als RGBA, zeilenweise (N · N · 4 floats). */
    public static float[] rechnen(long saat) {
        int n = N * N;
        float[] r = new float[n], g = new float[n], b = new float[n], a = new float[n];
        for (int y = 0; y < N; y++)
            for (int x = 0; x < N; x++) {
                double u = (x + 0.5) / N, v = (y + 0.5) / N;
                int i = y * N + x;
                r[i] = (float) fbm(u, v, 4, 6, saat);
                double zelle = 1 - worley(u, v, 12, saat + 7) / 0.75;
                g[i] = (float) (0.68 * zelle + 0.32 * fbm(u, v, 16, 4, saat + 11));
                b[i] = (float) fbm(u, v, 32, 4, saat + 23);
                double gross = 1 - worley(u, v, 4, saat + 31) / 0.75;
                a[i] = (float) (0.7 * gross + 0.3 * fbm(u, v, 8, 3, saat + 41));
            }
        gleich(r);
        gleich(g);
        gleich(b);
        gleich(a);
        float[] out = new float[4 * n];
        for (int i = 0; i < n; i++) {
            out[4 * i] = r[i];
            out[4 * i + 1] = g[i];
            out[4 * i + 2] = b[i];
            out[4 * i + 3] = a[i];
        }
        return out;
    }

    /** Gleich verteilt über den Rang (0 … 1). */
    static void gleich(float[] f) {
        int n = f.length;
        long[] k = new long[n];
        for (int i = 0; i < n; i++) k[i] = ((long) Float.floatToIntBits(f[i] + 4f) << 20) | i;   // f + 4 > 0: Bits steigen mit dem Wert
        java.util.Arrays.sort(k);
        for (int j = 0; j < n; j++) f[(int) (k[j] & 0xFFFFF)] = (float) (j / (double) (n - 1));
    }

    /** fBm aus Gradientenrauschen, periodisch mit Periode p (Gitterpunkte je Kachel), o Oktaven. */
    static double fbm(double u, double v, int p, int o, long saat) {
        double s = 0, w = 0.5, ws = 0;
        for (int k = 0; k < o; k++) {
            s += w * gradient(u * p, v * p, p, saat + 101L * k);
            ws += w;
            w *= 0.5;
            p *= 2;
        }
        return s / ws;
    }

    /** Gradientenrauschen (−1 … 1 ungefähr) auf einem Gitter der Periode p. */
    static double gradient(double x, double y, int p, long saat) {
        int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
        double fx = x - x0, fy = y - y0;
        double ux = fx * fx * fx * (fx * (fx * 6 - 15) + 10), uy = fy * fy * fy * (fy * (fy * 6 - 15) + 10);
        double n00 = punkt(x0, y0, p, saat, fx, fy), n10 = punkt(x0 + 1, y0, p, saat, fx - 1, fy);
        double n01 = punkt(x0, y0 + 1, p, saat, fx, fy - 1), n11 = punkt(x0 + 1, y0 + 1, p, saat, fx - 1, fy - 1);
        double a = n00 + ux * (n10 - n00), b = n01 + ux * (n11 - n01);
        return (a + uy * (b - a)) * 1.4;
    }

    private static double punkt(int ix, int iy, int p, long saat, double dx, double dy) {
        long h = hash(Math.floorMod(ix, p), Math.floorMod(iy, p), saat);
        double ang = (h & 0xFFFF) / 65536.0 * 2 * Math.PI;
        return Math.cos(ang) * dx + Math.sin(ang) * dy;
    }

    /** Abstand zum nächsten Zellpunkt (in Zellen), periodisch mit p Zellen je Kachel. */
    static double worley(double u, double v, int p, long saat) {
        double x = u * p, y = v * p;
        int cx = (int) Math.floor(x), cy = (int) Math.floor(y);
        double best = 9;
        for (int j = -1; j <= 1; j++)
            for (int i = -1; i <= 1; i++) {
                int gx = cx + i, gy = cy + j;
                long h = hash(Math.floorMod(gx, p), Math.floorMod(gy, p), saat);
                double px = gx + ((h & 0xFFFF) / 65536.0), py = gy + (((h >>> 16) & 0xFFFF) / 65536.0);
                best = Math.min(best, Math.hypot(px - x, py - y));
            }
        return Math.min(best, 1.0);
    }

    static long hash(int x, int y, long saat) {
        long h = saat * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL + y * 0x165667B19E3779F9L;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return h;
    }

    /** Anteil der Karte über der Schwelle 1 − b für den Kanal c (Prüfung der Gleichverteilung). */
    public static double anteil(float[] karte, int c, double b) {
        int n = 0, m = karte.length / 4;
        for (int i = 0; i < m; i++) if (karte[4 * i + c] > 1 - b) n++;
        return n / (double) m;
    }
}
