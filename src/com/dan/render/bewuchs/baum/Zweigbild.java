package com.dan.render.bewuchs.baum;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * Bilder von Zweigen und Rinden für die feinen Gehölze (seit Amrum H1, {@link Feinnetz}), aus Rechnung statt aus Fotos:
 * jede Nadel und jedes Blatt ist einzeln gezeichnet, mit Tiefe und Schattierung. Ein Zweig füllt eine Kachel von
 * {@link #KANTE} m Kantenlänge, sein Ansatz liegt unten in der Mitte.
 * <p>
 * Kanäle (RGBA8, linear): R Ton (0,5 = Farbe der Art), G Holz (0 Laub … 1 Zweig), B junge oder helle Stelle, A Deckung.
 * Rinden: R Ton, G und B Neigung der Fläche quer und längs (0,5 = eben), A 1; sie sind nahtlos zu wiederholen und
 * {@link #RINDE_KANTE} m groß. Verkleinerte Stufen halten die Deckung an der Schwelle 0,5 (sonst löst sich Laub in der
 * Ferne auf). Alles [G] nach Beschreibungen der Arten.
 */
public final class Zweigbild {
    public static final int N = 512, STUFEN = 10;
    /** Kante der Kachel eines Zweigs und einer Rinde (m). */
    public static final float KANTE = 0.5f, RINDE_KANTE = 0.5f;
    public static final int KIEFER = 0, KIEFER2 = 1, FICHTE = 2, FICHTE2 = 3, ESCHE = 4, ERLE = 5, EBERESCHE = 6, WEIDE = 7, HOLUNDER = 8, ROSE = 9, KAHL = 10,
            RINDE_PLATTEN = 11, RINDE_SCHUPPEN = 12, RINDE_RISSE = 13,
            /** Ganze Äste von {@link #KANTE_AST} m aus den Zweigen der Schicht k ({@code AST + k}, k bis {@link #ROSE}): für die Ferne, mit Nadeln in wahrer Größe. */
            AST = 14, SCHICHTEN = 24;
    public static final float KANTE_AST = 1.25f;
    private static final int SS = 2, M = N * SS;

    /** Je Schicht und Stufe die Bildpunkte (RGBA, zeilenweise von oben). */
    public final byte[][][] stufen = new byte[SCHICHTEN][STUFEN][];
    /** Je Schicht der Anteil der Kachel, den der Zweig deckt. */
    public final float[] deckung = new float[SCHICHTEN];

    private static Zweigbild fertig;

    /** Die Bilder, einmal je Programm gerechnet. */
    public static synchronized Zweigbild hole() {
        if (fertig == null) fertig = new Zweigbild();
        return fertig;
    }

    private Zweigbild() {
        IntStream.range(0, AST).parallel().forEach(this::male);
        IntStream.range(AST, SCHICHTEN).parallel().forEach(this::male);
    }

    /** Alle Schichten und Stufen hintereinander: je Stufe alle Schichten (wie {@code core.gpu.Bild.schreibeStufen} sie liest). */
    public ByteBuffer daten() {
        long n = 0;
        for (int s = 0; s < STUFEN; s++) n += (long) SCHICHTEN * stufen[0][s].length;
        ByteBuffer b = ByteBuffer.allocateDirect((int) n).order(ByteOrder.nativeOrder());
        for (int s = 0; s < STUFEN; s++) for (int l = 0; l < SCHICHTEN; l++) b.put(stufen[l][s]);
        return b.flip();
    }

    private void male(int l) {
        boolean laub = l < RINDE_PLATTEN || l >= AST;
        float[][] k = l >= AST ? ast(l) : laub ? zweig(l) : rinde(l);
        // Verkleinern mit Deckung als Gewicht
        int n = N;
        float[][] f = halb(k, M);
        float ziel = laub ? deckungAb(f[3], 0.5f) : 1;
        deckung[l] = ziel;
        for (int s = 0; s < STUFEN; s++) {
            float mal = 1;
            if (laub && s > 0) {
                // Faktor auf die Deckung, bis wieder der gleiche Anteil über der Schwelle liegt
                float a = 0.2f, b = 8;
                for (int i = 0; i < 18; i++) { float m = 0.5f * (a + b); if (deckungAb(f[3], 0.5f / m) > ziel) b = m; else a = m; }
                mal = 0.5f * (a + b);
            }
            byte[] o = new byte[4 * n * n];
            for (int i = 0; i < n * n; i++) {
                // halb gedeckte Stellen dunkler: durch die Lücke sieht man das Dunkel dahinter, das die Schwelle sonst verschluckt
                float dunkel = laub ? 0.42f + 0.58f * Math.min(1, f[3][i]) : 1;
                for (int c = 0; c < 3; c++) o[4 * i + c] = (byte) Math.round(255 * Math.max(0, Math.min(1, f[c][i] * (c == 0 ? dunkel : 1))));
                o[4 * i + 3] = (byte) Math.round(255 * Math.max(0, Math.min(1, f[3][i] * mal)));
            }
            stufen[l][s] = o;
            if (n > 1) { f = halb(f, n); n /= 2; }
        }
    }

    private static float deckungAb(float[] a, float grenze) {
        int z = 0;
        for (float v : a) if (v >= grenze) z++;
        return z / (float) a.length;
    }

    /** Halbiert die Kantenlänge n; Farbe nach Deckung gewichtet (leere Stellen übernehmen die Farbe der Nachbarn). */
    private static float[][] halb(float[][] k, int n) {
        int h = Math.max(1, n / 2);
        float[][] o = new float[4][h * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < h; x++) {
                float w = 0, a = 0;
                float[] c = new float[3];
                for (int j = 0; j < 2; j++)
                    for (int i = 0; i < 2; i++) {
                        int q = Math.min(n - 1, 2 * y + j) * n + Math.min(n - 1, 2 * x + i);
                        float g = k[3][q] + 1e-3f;
                        a += k[3][q];
                        w += g;
                        for (int e = 0; e < 3; e++) c[e] += g * k[e][q];
                    }
                for (int e = 0; e < 3; e++) o[e][y * h + x] = c[e] / w;
                o[3][y * h + x] = a / 4;
            }
        return o;
    }

    // ------------------------------------------------------------ Malen: Lagen in m, x quer (0 Mitte), y vom Ansatz weg, z zum Betrachter

    private static final class Blatt {
        final float[][] k = new float[4][M * M];
        final float[] tiefe = new float[M * M];
        final Random r;

        Blatt(long seed) {
            r = new Random(seed);
            java.util.Arrays.fill(tiefe, -1e9f);
            java.util.Arrays.fill(k[0], 0.4f);
        }

        float z() { return r.nextFloat(); }
        float g() { return (float) Math.max(-2.5, Math.min(2.5, r.nextGaussian())); }

        void punkt(int px, int py, float z, float ton, float holz, float hell) {
            if (px < 2 || py < 2 || px >= M - 2 || py >= M - 2) return;
            int q = py * M + px;
            if (z <= tiefe[q]) return;
            tiefe[q] = z;
            k[0][q] = Math.max(0.02f, Math.min(1, ton));
            k[1][q] = holz;
            k[2][q] = Math.max(0, Math.min(1, hell));
            k[3][q] = 1;
        }

        /** Ein schmaler Kegel von a nach b (Halbmesser w0, w1 in m): Zweig oder Nadel. */
        void strich(float[] a, float[] b, float w0, float w1, float ton0, float ton1, float holz, float hell) {
            float m = M / KANTE, x0 = M / 2f + a[0] * m, y0 = M - a[1] * m, x1 = M / 2f + b[0] * m, y1 = M - b[1] * m;
            w0 = Math.max(0.55f, w0 * m);
            w1 = Math.max(0.45f, w1 * m);
            float dx = x1 - x0, dy = y1 - y0, l2 = dx * dx + dy * dy + 1e-6f, W = Math.max(w0, w1) + 1;
            int xa = (int) Math.floor(Math.min(x0, x1) - W), xb = (int) Math.ceil(Math.max(x0, x1) + W);
            int ya = (int) Math.floor(Math.min(y0, y1) - W), yb = (int) Math.ceil(Math.max(y0, y1) + W);
            float il = 1 / (float) Math.sqrt(l2);
            for (int y = Math.max(0, ya); y <= Math.min(M - 1, yb); y++)
                for (int x = Math.max(0, xa); x <= Math.min(M - 1, xb); x++) {
                    float t = Math.max(0, Math.min(1, ((x - x0) * dx + (y - y0) * dy) / l2));
                    float ex = x - x0 - t * dx, ey = y - y0 - t * dy, d = (float) Math.sqrt(ex * ex + ey * ey), w = w0 + (w1 - w0) * t;
                    if (d > w) continue;
                    float s = (ex * dy - ey * dx) * il / w;      // −1 … 1 quer
                    float rund = holz > 0.5f ? 1.1f - 0.45f * s * s - 0.2f * s : 1.08f - 0.22f * Math.abs(s);
                    punkt(x, y, a[2] + (b[2] - a[2]) * t + (1 - d / w) * w / m * 0.5f, (ton0 + (ton1 - ton0) * t) * rund, holz, hell);
                }
        }

        /**
         * Ein Blatt: Ansatz p, Richtung (dx, dy) in der Ebene, Länge und Breite (m), Form (0 oval, 1 rund und vorn gestutzt, 2 schmal),
         * Zähne am Rand, Neigung quer (Falte) und längs, Ton, helle Stelle.
         */
        void blatt(float[] p, float dx, float dy, float lang, float breit, int form, int zaehne, float kippe, float ton, float hell) {
            float l = (float) Math.sqrt(dx * dx + dy * dy) + 1e-6f;
            dx /= l;
            dy /= l;
            float m = M / KANTE, x0 = M / 2f + p[0] * m, y0 = M - p[1] * m, L = lang * m, B = breit * m * 0.5f, R = L + B + 2;
            int xa = (int) Math.max(0, x0 - R), xb = (int) Math.min(M - 1, x0 + R), ya = (int) Math.max(0, y0 - R), yb = (int) Math.min(M - 1, y0 + R);
            for (int y = ya; y <= yb; y++)
                for (int x = xa; x <= xb; x++) {
                    float ex = x - x0, ey = -(y - y0), t = (ex * dx + ey * dy) / L, s = (ex * dy - ey * dx) / B;
                    if (t < 0 || t > 1) continue;
                    double u = switch (form) {
                        case 1 -> Math.pow(Math.sin(Math.PI * Math.pow(t, 0.85)), 0.55) * (t > 0.93 ? 1 - (t - 0.93) * 3 : 1);
                        case 2 -> Math.pow(Math.sin(Math.PI * Math.pow(t, 0.75)), 0.9);
                        default -> Math.pow(Math.sin(Math.PI * Math.pow(t, 0.72)), 0.75);
                    };
                    if (zaehne > 0) { double zz = t * zaehne; u *= 1 - 0.13 * (1 - (zz - Math.floor(zz))); }
                    float as = Math.abs(s);
                    if (as > u) continue;
                    float rippe = as < 0.05f + 1.2f / B ? 0.16f : 0;
                    double nerv = (t * 7 + as * 1.3) % 1.0;
                    float n = nerv < 0.13 && as > 0.08f ? 0.06f : 0;
                    float hf = s > 0 ? 1 + kippe : 1 - kippe;
                    punkt(x, y, p[2] + 0.004f * (1 - as) + 0.0002f * t, ton * hf * (0.94f + 0.12f * t) + rippe * 0.5f + n, 0, hell + rippe);
                }
        }
    }

    private static float[] weiter(float[] p, float[] d, float l) { return new float[] {p[0] + d[0] * l, p[1] + d[1] * l, p[2] + d[2] * l}; }

    private static float[] norm(float... d) {
        float l = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]) + 1e-9f;
        return new float[] {d[0] / l, d[1] / l, d[2] / l};
    }

    /** Richtung im Winkel w (rad) zur Achse a, um sie gedreht um phi. */
    private static float[] ab(float[] a, double w, double phi) {
        float[] u = Math.abs(a[2]) < 0.9f ? norm(a[1], -a[0], 0) : new float[] {1, 0, 0};
        float[] v = {a[1] * u[2] - a[2] * u[1], a[2] * u[0] - a[0] * u[2], a[0] * u[1] - a[1] * u[0]};
        float c = (float) Math.cos(w), s = (float) Math.sin(w), cp = (float) Math.cos(phi), sp = (float) Math.sin(phi);
        return norm(a[0] * c + s * (u[0] * cp + v[0] * sp), a[1] * c + s * (u[1] * cp + v[1] * sp), a[2] * c + s * (u[2] * cp + v[2] * sp));
    }

    private static float[][] zweig(int l) {
        Blatt b = new Blatt(4711 + 97L * l);
        switch (l) {
            case KIEFER, KIEFER2 -> kiefer(b);
            case FICHTE, FICHTE2 -> fichte(b);
            case KAHL -> kahl(b, new float[] {0, 0, 0}, new float[] {0.05f, 1, 0}, 0.46f, 0.0036f, 0);
            default -> laub(b, l);
        }
        return b.k;
    }

    /** Kiefer: Triebe am Ende des Zweigs, je Trieb ein Pinsel aus Nadelpaaren von 4 bis 6 cm; dahinter kahles Holz. */
    private static void kiefer(Blatt b) {
        float[] p = {0, 0, 0}, d = norm((b.z() - 0.5f) * 0.2f, 1, 0);
        int glieder = 9;
        float lang = 0.33f;
        java.util.List<float[][]> triebe = new java.util.ArrayList<>();
        for (int i = 0; i < glieder; i++) {
            float[] q = weiter(p, d, lang / glieder);
            float w = 0.0032f * (1 - 0.6f * i / glieder);
            b.strich(p, q, w, w * 0.95f, 0.42f, 0.42f, 1, 0);
            if (i >= 1 && i < glieder - 1) {
                int zahl = i == 3 || i == 6 ? 3 : 1;
                for (int k = 0; k < zahl; k++) {
                    float[] e = ab(d, Math.toRadians(38 + 22 * b.z()), (i % 2) * Math.PI + (b.z() - 0.5) * 2.2 + k * 2.1);
                    triebe.add(new float[][] {q, e, {0.09f + 0.09f * b.z() * (1.15f - i / (float) glieder)}});
                }
            }
            p = q;
            d = norm(d[0] + 0.08f * b.g(), d[1] + 0.02f, d[2] + 0.05f * b.g());
        }
        triebe.add(new float[][] {p, d, {0.10f}});
        for (float[][] t : triebe) {
            float[] a = t[0], e = t[1];
            float L = t[2][0], von = Math.max(0, L - 0.115f);
            int n = 6;
            for (int i = 0; i < n; i++) {
                float[] q = weiter(a, e, L / n);
                b.strich(a, q, 0.0021f, 0.0019f, 0.46f, 0.46f, 1, 0.2f);
                float s0 = L * i / n;
                int paare = Math.round(860 * L / n * (s0 < von ? 0.1f : 1));
                for (int k = 0; k < paare; k++) {
                    float u = b.z(), s = (s0 + L / n * u) / L;
                    float[] f = weiter(a, e, L / n * u);
                    double phi = b.z() * 2 * Math.PI, w = Math.toRadians(58 - 30 * s + 9 * b.g());
                    float nl = (0.040f + 0.018f * b.z()) * (s > 0.92f ? 0.8f : 1);
                    for (int j = 0; j < 2; j++) nadel(b, f, ab(e, w + (j == 0 ? 0.06 : -0.06), phi + (j == 0 ? 0.1 : -0.1)), nl, 0.00075f, s);
                }
                a = q;
                e = norm(e[0] + 0.03f * b.g(), e[1] + 0.09f, e[2]);     // die Triebe richten sich auf
            }
            b.strich(a, weiter(a, e, 0.012f), 0.0024f, 0.0012f, 0.62f, 0.6f, 1, 0.5f);   // Knospe
        }
    }

    /** Eine Nadel, leicht gebogen; vorn heller als hinten, die Spitze heller als der Fuß; jung (s → 1) heller. */
    private static void nadel(Blatt b, float[] f, float[] d, float lang, float w, float s) {
        float[] m = weiter(f, d, lang * 0.55f), e = norm(d[0] + 0.05f * b.g(), d[1] + 0.05f * b.g() + 0.04f, d[2]), z = weiter(m, e, lang * 0.45f);
        float ton = 0.44f + 2.6f * f[2] + 0.10f * d[2] + 0.055f * b.g() + 0.05f * s, hell = Math.max(0, 0.15f + 0.45f * (s - 0.6f) + 0.12f * b.g());
        b.strich(f, m, w, w, ton * 0.72f, ton, 0, hell * 0.6f);
        b.strich(m, z, w, w * 0.55f, ton, ton * 1.12f, 0, hell);
    }

    /** Fichte: flacher Fächer mit Seitentrieben beidseits, kurze steife Nadeln rundum. */
    private static void fichte(Blatt b) {
        float[] p = {0, 0, 0}, d = norm((b.z() - 0.5f) * 0.1f, 1, 0);
        int n = 22;
        float L = 0.46f;
        for (int i = 0; i < n; i++) {
            float[] q = weiter(p, d, L / n);
            float u = i / (float) n;
            b.strich(p, q, 0.0026f * (1 - 0.55f * u), 0.0026f * (1 - 0.55f * u), 0.40f, 0.40f, 1, 0);
            nadeln(b, p, d, L / n, 0.55f + 0.45f * u, u);
            if (i >= 1 && i < n - 1)
                for (int k = -1; k <= 1; k += 2) {
                    if (b.z() < 0.12f) continue;
                    double w = Math.toRadians(52 + 8 * b.g());
                    float[] e = norm((float) (k * Math.sin(w)) + d[0] * 0.6f, (float) Math.cos(w), 0.12f * b.g());
                    float len = 0.215f * (float) Math.pow(1 - u, 0.75) * (float) Math.min(1, 0.45 + 4 * u) * (0.75f + 0.4f * b.z());
                    seite(b, q, e, len, 0.0017f, len > 0.09f ? 1 : 0, k);
                }
            p = q;
            d = norm(d[0] + 0.02f * b.g(), 1, 0);
        }
    }

    private static void seite(Blatt b, float[] p, float[] d, float len, float w, int tiefer, int k) {
        int n = Math.max(2, Math.round(len / 0.02f));
        for (int i = 0; i < n; i++) {
            float[] q = weiter(p, d, len / n);
            float u = i / (float) n;
            b.strich(p, q, w, w * 0.9f, 0.42f, 0.42f, 1, 0.1f);
            nadeln(b, p, d, len / n, 1, 0.35f + 0.65f * u);
            if (tiefer > 0 && i > 0 && i < n - 1)
                for (int s = -1; s <= 1; s += 2) {
                    if (b.z() < 0.35f) continue;
                    double a = Math.toRadians(45 + 8 * b.g()) * s;
                    float c = (float) Math.cos(a), sn = (float) Math.sin(a);
                    seite(b, q, norm(d[0] * c - d[1] * sn, d[0] * sn + d[1] * c, d[2] + 0.1f * b.g()), 0.42f * len * (1 - u) * (0.7f + 0.5f * b.z()), w * 0.8f, 0, s);
                }
            p = q;
            d = norm(d[0] * 0.985f, d[1] + 0.035f, d[2] - 0.01f);
        }
    }

    private static void nadeln(Blatt b, float[] p, float[] d, float len, float dicht, float jung) {
        int n = Math.round(1150 * len * dicht);
        for (int k = 0; k < n; k++) {
            float[] f = weiter(p, d, len * b.z());
            nadel(b, f, ab(d, Math.toRadians(50 + 9 * b.g()), b.z() * 2 * Math.PI), 0.013f + 0.006f * b.z(), 0.00072f, jung * 0.9f);
        }
    }

    /** Laubzweige: gefiederte Blätter (Esche, Eberesche, Holunder, Rose) oder einfache (Erle, Weide), mit Seitentrieben bei kleinem Laub. */
    private static void laub(Blatt b, int l) {
        float L = switch (l) { case ESCHE -> 0.30f; case EBERESCHE -> 0.34f; case HOLUNDER -> 0.33f; default -> 0.40f; };
        trieb(b, l, new float[] {0, 0, 0}, norm((b.z() - 0.5f) * 0.2f, 1, 0), L, 0);
    }

    private static void trieb(Blatt b, int l, float[] p, float[] d, float L, int ord) {
        float je = switch (l) { case ESCHE -> 0.050f; case EBERESCHE -> 0.043f; case HOLUNDER -> 0.047f; case ROSE -> 0.030f; case WEIDE -> 0.025f; default -> 0.030f; };
        int n = Math.max(2, Math.round(L / je));
        boolean klein = l == ERLE || l == WEIDE || l == ROSE;
        float az = b.z() * 6;
        for (int i = 0; i < n; i++) {
            float[] q = weiter(p, d, L / n);
            float u = i / (float) n, w = (ord == 0 ? 0.0028f : 0.0016f) * (1 - 0.6f * u);
            b.strich(p, q, w, w * 0.92f, 0.42f, 0.42f, 1, 0);
            for (int k = 0; k < 2; k++) {
                az += 2.39996f;
                float[] e = ab(d, Math.toRadians(48 + 12 * b.g() - 18 * u), az);
                e[0] = Math.signum(e[0] == 0 ? 1 : e[0]) * Math.max(0.35f, Math.abs(e[0]));       // Blätter breiten sich zur Seite
                blattstand(b, l, q, norm(e));
            }
            if (klein && ord == 0 && i > 0 && i < n - 2 && i % 2 == 1) {
                double a = Math.toRadians(44 + 10 * b.g()) * ((i / 2) % 2 == 0 ? 1 : -1);
                float c = (float) Math.cos(a), sn = (float) Math.sin(a);
                trieb(b, l, q, norm(d[0] * c - d[1] * sn, d[0] * sn + d[1] * c, 0.25f * b.g()), 0.52f * L * (1 - 0.7f * u) * (0.75f + 0.5f * b.z()), 1);
            }
            p = q;
            d = norm(d[0] + 0.07f * b.g(), d[1] + 0.05f, d[2] + 0.05f * b.g());
        }
        blattstand(b, l, p, d);
    }

    private static void blattstand(Blatt b, int l, float[] q, float[] e) {
        float hell = 0.25f + 0.2f * b.g(), ton = 0.47f + 1.5f * q[2] + 0.16f * e[2] + 0.07f * b.g();
        if (l == ERLE || l == WEIDE) {
            float len = l == ERLE ? 0.062f + 0.02f * b.z() : 0.060f + 0.028f * b.z();
            float[] s = weiter(q, e, 0.014f);
            b.strich(q, s, 0.0009f, 0.0007f, 0.5f, 0.5f, 0.6f, 0.4f);
            b.blatt(s, e[0] + 0.12f * b.g(), e[1] + 0.12f * b.g(), len * (0.55f + 0.45f * (1 - Math.abs(e[2]))), len * (l == ERLE ? 0.86f : 0.50f), l == ERLE ? 1 : 0, l == ERLE ? 14 : 0,
                    0.13f * b.g(), ton, hell);
            return;
        }
        // gefiedert: Spindel mit Paaren und einem Endblättchen
        int paare = switch (l) { case ESCHE -> 5; case EBERESCHE -> 6; case HOLUNDER -> 2; default -> 3; };
        float bl = switch (l) { case ESCHE -> 0.060f; case EBERESCHE -> 0.040f; case HOLUNDER -> 0.075f; default -> 0.024f; };
        float br = switch (l) { case ESCHE -> 0.34f; case EBERESCHE -> 0.34f; case HOLUNDER -> 0.46f; default -> 0.62f; };
        float sp = switch (l) { case ESCHE -> 0.17f; case EBERESCHE -> 0.13f; case HOLUNDER -> 0.12f; default -> 0.06f; } * (0.85f + 0.3f * b.z());
        float dx = e[0], dy = e[1], ne = (float) Math.sqrt(dx * dx + dy * dy) + 1e-6f, kurz = 0.55f + 0.45f * ne;
        dx /= ne;
        dy /= ne;
        float[] p = q.clone();
        for (int i = 1; i <= paare + 1; i++) {
            float st = sp * kurz / (paare + 1);
            float[] m = {p[0] + dx * st, p[1] + dy * st, p[2] + e[2] * st * 0.5f};
            b.strich(p, m, 0.0009f, 0.0008f, 0.52f, 0.52f, 0.45f, 0.5f);
            float gr = bl * (0.8f + 0.25f * (float) Math.sin(Math.PI * i / (paare + 1.0))) * kurz, t = ton * (1 + 0.08f * b.g());
            if (i <= paare)
                for (int s = -1; s <= 1; s += 2) {
                    double a = Math.toRadians(l == ROSE ? 58 : 62) * s + 0.1 * b.g();
                    float c = (float) Math.cos(a), sn = (float) Math.sin(a);
                    b.blatt(m, dx * c - dy * sn, dx * sn + dy * c, gr, gr * br, l == ROSE ? 0 : 2, l == ESCHE ? 0 : l == ROSE ? 8 : 12, 0.12f * b.g(), t, hell);
                }
            else b.blatt(m, dx, dy, gr * 1.1f, gr * br * 1.1f, 0, 0, 0.1f * b.g(), t, hell);
            p = m;
            dy -= 0.05f;       // die Spindel hängt etwas
        }
    }

    /** Kahler Zweig mit feinen Trieben: dürre Äste der Nadelbäume, im Winter die Zweige der Laubgehölze. */
    private static void kahl(Blatt b, float[] p, float[] d, float len, float w, int ord) {
        int n = Math.max(3, Math.round(len / 0.022f));
        for (int i = 0; i < n; i++) {
            float[] q = weiter(p, d, len / n);
            float u = i / (float) n, ww = w * (1 - 0.7f * u);
            float flechte = b.z() < 0.22f ? 0.2f : 0;
            b.strich(p, q, ww * (1 + flechte * 2), ww * 0.95f, 0.40f + flechte, 0.42f + flechte, 1, flechte > 0 ? 0.8f : 0);
            if (ord < 3 && i > 0 && b.z() < (ord == 0 ? 0.97f : ord == 1 ? 0.85f : 0.55f)) {
                double a = Math.toRadians(42 + 16 * b.z()) * (i % 2 == 0 ? 1 : -1);
                float c = (float) Math.cos(a), sn = (float) Math.sin(a);
                kahl(b, q, norm(d[0] * c - d[1] * sn, d[0] * sn + d[1] * c, 0.2f * b.g()), len * (0.5f - 0.25f * u) * (0.6f + 0.6f * b.z()), ww * 0.62f, ord + 1);
            }
            p = q;
            d = norm(d[0] + 0.09f * b.g(), d[1] + 0.05f * b.g() + 0.03f, d[2] * 0.9f);
        }
    }

    // ------------------------------------------------------------ Äste aus Zweigen

    /** Ein Ast: eine Achse mit Seitenzweigen, daran die gemalten Zweige, verkleinert auf ihre wahre Größe. */
    private float[][] ast(int l) {
        int art = l - AST;
        Blatt b = new Blatt(977 + 131L * l);
        boolean kiefer = art <= KIEFER2, fichte = art == FICHTE || art == FICHTE2;
        float f = KANTE / KANTE_AST;                     // Maße des Asts in der Kachel des Malers
        float[] p = {0, 0, 0}, d = norm((b.z() - 0.5f) * 0.15f, 1, 0);
        int n = fichte ? 12 : 9;
        float L = 0.62f * KANTE_AST * f;
        for (int i = 0; i < n; i++) {
            float[] q = weiter(p, d, L / n);
            float u = i / (float) n, w = 0.007f * f * (1 - 0.7f * u);
            b.strich(p, q, w, w * 0.92f, 0.40f, 0.40f, 1, 0);
            if (i > 0)
                for (int s = -1; s <= 1; s += 2) {
                    double a = Math.toRadians((fichte ? 56 : 46) + 9 * b.g()) * s;
                    float c = (float) Math.cos(a), sn = (float) Math.sin(a), len = 0.25f * KANTE_AST * f * (float) Math.pow(1 - 0.8f * u, 0.7) * Math.min(1, 0.6f + 2 * u) * (0.65f + 0.5f * b.z());
                    float[] e = norm(d[0] * c - d[1] * sn, d[0] * sn + d[1] * c, 0.15f * b.g()), r = q.clone();
                    int m = Math.max(1, Math.round(len / (0.15f * f)));
                    for (int j = 0; j < m; j++) {
                        float[] t = weiter(r, e, len / m);
                        b.strich(r, t, 0.003f * f, 0.0025f * f, 0.40f, 0.40f, 1, 0);
                        if (kiefer && j < m - 1 && b.z() < 0.5f) { r = t; continue; }       // Kiefer: innen lichter
                        stempel(b, art, t, e, 26 * b.g(), f, 0.02f * b.g() + 0.01f * j);
                        r = t;
                        e = norm(e[0], e[1] + 0.12f, e[2]);
                    }
                }
            p = q;
            d = norm(d[0] + 0.05f * b.g(), 1, 0);
        }
        for (int j = 0; j < 3; j++) stempel(b, art, weiter(p, d, -0.10f * f * j), d, 30 * (j - 1) + 8 * b.g(), f, 0.02f - 0.01f * j);
        return b.k;
    }

    /** Setzt den gemalten Zweig der Schicht art an die Stelle p, Achse d in der Ebene, um grad gedreht. */
    private void stempel(Blatt b, int art, float[] p, float[] d, double grad, float f, float tiefer) {
        if ((art == KIEFER || art == FICHTE) && b.z() < 0.5f) art++;
        byte[] q = stufen[art][0];
        double a = Math.toRadians(grad), l = Math.hypot(d[0], d[1]) + 1e-6;
        float c = (float) Math.cos(a), sn = (float) Math.sin(a), dx = (float) ((d[0] * c - d[1] * sn) / l), dy = (float) ((d[0] * sn + d[1] * c) / l);
        boolean um = b.z() < 0.5f;
        float m = M / KANTE, gr = M * f * (0.9f + 0.2f * b.z()), x0 = M / 2f + p[0] * m - dx * 0.12f * gr, y0 = M - p[1] * m + dy * 0.12f * gr, ton = 0.84f + 0.17f * b.g() + 5f * tiefer;
        int xa = (int) Math.max(0, x0 - 1.15f * gr), xb = (int) Math.min(M - 1, x0 + 1.15f * gr), ya = (int) Math.max(0, y0 - 1.15f * gr), yb = (int) Math.min(M - 1, y0 + 1.15f * gr);
        for (int y = ya; y <= yb; y++)
            for (int x = xa; x <= xb; x++) {
                float ex = (x - x0) / gr, ey = -(y - y0) / gr, t = ex * dx + ey * dy, s = ex * dy - ey * dx;
                if (um) s = -s;
                int u = (int) ((s + 0.5f) * N), v = (int) ((1 - t) * N);
                if (u < 0 || v < 0 || u >= N || v >= N) continue;
                int o = 4 * (v * N + u);
                if ((q[o + 3] & 255) < 110) continue;
                float to = (q[o] & 255) / 255f;
                b.punkt(x, y, p[2] + tiefer + 0.05f * (to - 0.45f), to * ton, (q[o + 1] & 255) / 255f, (q[o + 2] & 255) / 255f);
            }
    }

    // ------------------------------------------------------------ Rinden (nahtlos)

    private static float hash(int x, int y, int s) {
        int h = x * 374761393 + y * 668265263 + s * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xFFFFFF) / (float) 0x1000000;
    }

    /** Wertrauschen, nahtlos über px mal py Zellen. */
    private static float rausch(float x, float y, int px, int py, int s) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y);
        float u = x - i, v = y - j;
        u = u * u * (3 - 2 * u);
        v = v * v * (3 - 2 * v);
        int i0 = Math.floorMod(i, px), i1 = Math.floorMod(i + 1, px), j0 = Math.floorMod(j, py), j1 = Math.floorMod(j + 1, py);
        float a = hash(i0, j0, s), b = hash(i1, j0, s), c = hash(i0, j1, s), d = hash(i1, j1, s);
        return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
    }

    private static float wolke(float x, float y, int px, int py, int s, int okt) {
        float w = 0, a = 0.5f;
        for (int o = 0; o < okt; o++) { w += a * rausch(x * (1 << o), y * (1 << o), px << o, py << o, s + o); a *= 0.5f; }
        return w / (1 - 2 * a + a);
    }

    /** Abstand zur Grenze der nächsten Zelle (0 an der Fuge) und Zufall der Zelle. */
    private static float[] zellen(float x, float y, int px, int py, int s) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y);
        float d1 = 9, d2 = 9, id = 0;
        for (int b = -2; b <= 2; b++)
            for (int a = -2; a <= 2; a++) {
                int ci = Math.floorMod(i + a, px), cj = Math.floorMod(j + b, py);
                float cx = i + a + 0.15f + 0.7f * hash(ci, cj, s), cy = j + b + 0.15f + 0.7f * hash(ci, cj, s + 1), d = (float) Math.hypot(x - cx, y - cy);
                if (d < d1) { d2 = d1; d1 = d; id = hash(ci, cj, s + 2); } else if (d < d2) d2 = d;
            }
        return new float[] {d2 - d1, id};
    }

    private static float[][] rinde(int l) {
        float[] h = new float[M * M], t = new float[M * M];
        for (int y = 0; y < M; y++)
            for (int x = 0; x < M; x++) {
                float u = x / (float) M, v = y / (float) M, hoch, ton;
                float vx = 0.35f * (wolke(u * 6, v * 6, 6, 6, 11, 3) - 0.5f), vy = 0.35f * (wolke(u * 6, v * 6, 6, 6, 31, 3) - 0.5f);
                if (l == RINDE_PLATTEN) {
                    // Platten der Kiefer: hochkant, 4 bis 7 cm breit, tiefe dunkle Fugen, blättrige Lagen
                    float[] z = zellen(u * 9 + vx * 2.2f, v * 4 + vy * 1.4f, 9, 4, 5), f = zellen(u * 22 + vx * 3, v * 13 + vy * 3, 22, 13, 9);
                    float fuge = Math.min(1, z[0] / 0.24f), lage = wolke(u * 10 + z[1] * 7, v * 26, 10, 26, 21, 3);
                    hoch = (float) Math.pow(fuge, 0.6) * (0.62f + 0.2f * z[1]) + 0.16f * lage + 0.10f * Math.min(1, f[0] / 0.2f);
                    ton = 0.20f + 0.30f * (float) Math.pow(fuge, 0.8) + 0.16f * (z[1] - 0.5f) + 0.22f * (lage - 0.5f) + 0.08f * (f[1] - 0.5f);
                } else if (l == RINDE_SCHUPPEN) {
                    // Schuppen der Fichte: rundlich, 2 bis 3 cm, am Rand abgehoben
                    float[] z = zellen(u * 18 + vx * 2.5f, v * 15 + vy * 2.5f, 18, 15, 5);
                    float r = Math.min(1, z[0] / 0.3f), n = wolke(u * 24, v * 24, 24, 24, 3, 3);
                    hoch = 0.5f * r + 0.35f * z[1] + 0.2f * n;
                    ton = 0.26f + 0.22f * r + 0.20f * (z[1] - 0.5f) + 0.20f * (n - 0.5f);
                } else {
                    // Risse der Esche: längs laufende Rippen, die sich verflechten
                    float n = wolke(u * 5, v * 3, 5, 3, 17, 4), w = (u + 0.05f * (n - 0.5f) * 2 + 0.03f * (float) Math.sin(2 * Math.PI * (v * 2 + n))) * 11;
                    float a = Math.abs(w - (float) Math.floor(w) - 0.5f) * 2, k = wolke(u * 30, v * 9, 30, 9, 41, 3);
                    hoch = (float) Math.pow(a, 0.7) * 0.7f + 0.3f * k;
                    ton = 0.24f + 0.26f * (float) Math.pow(a, 0.8) + 0.24f * (k - 0.5f);
                }
                h[y * M + x] = hoch;
                t[y * M + x] = ton;
            }
        float[][] k = new float[4][M * M];
        for (int y = 0; y < M; y++)
            for (int x = 0; x < M; x++) {
                int q = y * M + x, xl = y * M + (x + M - 2) % M, xr = y * M + (x + 2) % M, yo = (y + M - 2) % M * M + x, yu = (y + 2) % M * M + x;
                k[0][q] = Math.max(0.03f, Math.min(1, t[q] * 1.1f));
                k[1][q] = 0.5f - 2.2f * (h[xr] - h[xl]);
                k[2][q] = 0.5f + 2.2f * (h[yu] - h[yo]);
                k[3][q] = 1;
            }
        return k;
    }
}
