package com.dan.render.bewuchs.baum;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.stream.IntStream;

/**
 * Gebackene Ansichten eines Gehölzes für die Ferne (seit Amrum H1): das nahe Netz ({@link Feinnetz}, Stufe 0) aus
 * {@link #AZIMUTE} Richtungen und unter {@link #HOEHEN} Winkeln gezeichnet, ohne Licht. Je Ansicht zwei Bilder: Farbe (als Wurzel)
 * mit Deckung, und Normale mit Himmelsanteil. In der Ferne steht dafür ein Rechteck aus zwei Dreiecken, das sich zum
 * Auge dreht; Licht und Schatten kommen beim Zeichnen dazu. So bleibt auch ein Wald in 300 m ein Wald aus Zweigen.
 */
public final class Fernbild {
    public static final int B = 128, H = 192, STUFEN = 7, AZIMUTE = 8;
    /** Blickwinkel über der Waagerechten (rad). */
    public static final double[] HOEHEN = {0, Math.toRadians(30), Math.toRadians(65)};
    public static final int ANSICHTEN = AZIMUTE * HOEHEN.length;
    private static final int SS = 2;

    /** Halbe Breite aller Ansichten und halbe Höhe je Winkel (m), um die halbe Höhe des Gehölzes. */
    public final float breite, hoehe;
    /** Halbe Höhe des Gehölzes samt der Zweige über dem Wipfel (m). */
    public final float halb;
    public final float[] hoch = new float[HOEHEN.length];
    /** Je Ansicht und Stufe Farbe und Normale (RGBA8). */
    public final byte[][][] farbe = new byte[ANSICHTEN][STUFEN][], normale = new byte[ANSICHTEN][STUFEN][];

    /** Zeichnet die Klasse k mit dem Laub des Tags. */
    public Fernbild(Feinnetz.Klasse k, int tag) { this(k, tag, Feinnetz.baue(k, 0, tag)); }

    /** Wie oben mit dem schon gebauten nahen Netz. */
    public Fernbild(Feinnetz.Klasse k, int tag, int[] netz) {
        hoehe = k.gerippe.height;
        float hb = 0.5f * k.gerippe.height, b = 0;
        int n = netz.length / Feinnetz.WORTE;
        float oben = 0;
        for (int i = 0; i < n; i++) {
            int o = i * Feinnetz.WORTE;
            b = Math.max(b, (float) Math.hypot(f(netz[o]) + f(netz[o + 4]), f(netz[o + 2]) + f(netz[o + 6])));
            oben = Math.max(oben, f(netz[o + 1]) + f(netz[o + 5]));
        }
        breite = b * 1.01f;
        halb = Math.max(hb, oben - hb);
        for (int e = 0; e < hoch.length; e++) hoch[e] = (float) (Math.cos(HOEHEN[e]) * halb + Math.sin(HOEHEN[e]) * breite) * 1.01f;
        IntStream.range(0, ANSICHTEN).parallel().forEach(a -> male(netz, a, hb));
    }

    private static float f(int w) { return Float.intBitsToFloat(w); }

    /** Achsen der Ansicht: rechts, oben, zum Auge (x Ost, y oben, z Süd). */
    static float[] achsen(double az, double el) {
        double ce = Math.cos(el), se = Math.sin(el), ca = Math.cos(az), sa = Math.sin(az);
        double dx = ce * sa, dy = se, dz = ce * ca, rx = ca, rz = -sa;
        return new float[] {(float) rx, 0, (float) rz, (float) (dy * rz), (float) (dz * rx - dx * rz), (float) (-dy * rx), (float) dx, (float) dy, (float) dz};
    }

    private void male(int[] w, int ansicht, float hb) {
        int e = ansicht / AZIMUTE, bw = B * SS, bh = H * SS;
        float[] A = achsen(2 * Math.PI * (ansicht % AZIMUTE) / AZIMUTE, HOEHEN[e]);
        float[][] k = new float[8][bw * bh];       // Farbe r g b, Deckung, Normale x y z, Himmel
        float[] tiefe = new float[bw * bh];
        java.util.Arrays.fill(tiefe, -1e9f);
        Zweigbild zb = Zweigbild.hole();
        float mx = 0.5f * bw / breite, my = 0.5f * bh / hoch[e];
        int W = Feinnetz.WORTE, n = w.length / W;
        float[][] p = new float[3][10];
        for (int t = 0; t + 2 < n; t += 3) {
            int schicht = w[t * W + 11];
            for (int j = 0; j < 3; j++) {
                int o = (t + j) * W;
                float x = f(w[o]) + f(w[o + 4]), y = f(w[o + 1]) + f(w[o + 5]) - hb, z = f(w[o + 2]) + f(w[o + 6]);
                float[] q = p[j];
                q[0] = 0.5f * bw + mx * (A[0] * x + A[1] * y + A[2] * z);
                q[1] = 0.5f * bh - my * (A[3] * x + A[4] * y + A[5] * z);
                q[2] = A[6] * x + A[7] * y + A[8] * z;
                q[3] = Float.float16ToFloat((short) (w[o + 10] & 0xFFFF));
                q[4] = Float.float16ToFloat((short) (w[o + 10] >>> 16));
                q[5] = (byte) w[o + 8] / 127f; q[6] = (byte) (w[o + 8] >> 8) / 127f; q[7] = (byte) (w[o + 8] >> 16) / 127f;
                q[8] = (w[o + 9] >>> 24) / 255f;
            }
            int c = w[t * W + 9];
            float cr = q2((c & 255) / 255f), cg = q2((c >> 8 & 255) / 255f), cb = q2((c >> 16 & 255) / 255f);
            boolean laub = w[t * W + 8] >>> 24 > 60;
            float x0 = p[0][0], y0 = p[0][1], x1 = p[1][0], y1 = p[1][1], x2 = p[2][0], y2 = p[2][1];
            float det = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0);
            if (Math.abs(det) < 1e-4f) continue;
            // Stufe des Zweigbilds nach der Fläche: Texel je Bildpunkt
            float du = (p[1][3] - p[0][3]) * (p[2][4] - p[0][4]) - (p[2][3] - p[0][3]) * (p[1][4] - p[0][4]);
            int s = Math.max(0, Math.min(6, (int) Math.round(0.5 * Math.log(Math.max(1e-9, Math.abs(du / det)) * Zweigbild.N * Zweigbild.N) / Math.log(2)))), tn = Zweigbild.N >> s;
            byte[] tex = zb.stufen[schicht][s];
            int xa = (int) Math.max(0, Math.floor(Math.min(x0, Math.min(x1, x2)))), xb = (int) Math.min(bw - 1, Math.ceil(Math.max(x0, Math.max(x1, x2))));
            int ya = (int) Math.max(0, Math.floor(Math.min(y0, Math.min(y1, y2)))), yb = (int) Math.min(bh - 1, Math.ceil(Math.max(y0, Math.max(y1, y2))));
            float id = 1 / det;
            for (int y = ya; y <= yb; y++)
                for (int x = xa; x <= xb; x++) {
                    float fx = x + 0.5f, fy = y + 0.5f;
                    float b1 = ((fx - x0) * (y2 - y0) - (x2 - x0) * (fy - y0)) * id, b2 = ((x1 - x0) * (fy - y0) - (fx - x0) * (y1 - y0)) * id, b0 = 1 - b1 - b2;
                    if (b0 < 0 || b1 < 0 || b2 < 0) continue;
                    float z = b0 * p[0][2] + b1 * p[1][2] + b2 * p[2][2];
                    int i = y * bw + x;
                    if (z <= tiefe[i]) continue;
                    float u = b0 * p[0][3] + b1 * p[1][3] + b2 * p[2][3], v = b0 * p[0][4] + b1 * p[1][4] + b2 * p[2][4];
                    int o = 4 * (Math.floorMod((int) Math.floor(v * tn), tn) * tn + Math.floorMod((int) Math.floor(u * tn), tn));
                    // kahle Zweige sind feiner als ein Bildpunkt: ihr Anteil als Korn, sonst hängen Klumpen wie Laub im Winterbaum
                    if ((tex[o + 3] & 255) < (schicht == Zweigbild.KAHL ? 110 + ((x * 73856093 ^ y * 19349663 ^ t * 83492791) >>> 8) % 140 : 128)) continue;
                    tiefe[i] = z;
                    float ton = (tex[o] & 255) / 127.5f, g = (tex[o + 1] & 255) / 255f, h = (tex[o + 2] & 255) / 255f;
                    if (laub) {
                        k[0][i] = ton * (cr * (1 + 0.90f * h) * (1 - g) + 0.120f * g);
                        k[1][i] = ton * (cg * (1 + 0.55f * h) * (1 - g) + 0.095f * g);
                        k[2][i] = ton * (cb * (1 + 0.20f * h) * (1 - g) + 0.072f * g);
                    } else { k[0][i] = ton * cr; k[1][i] = ton * cg; k[2][i] = ton * cb; }
                    k[3][i] = 1;
                    for (int j = 0; j < 4; j++) k[4 + j][i] = b0 * p[0][5 + j] + b1 * p[1][5 + j] + b2 * p[2][5 + j];
                }
        }
        // Verkleinern
        int bb = bw, hh = bh;
        for (int s = 0; s < STUFEN; s++) {
            float[][] h = halb(k, bb, hh);
            bb = Math.max(1, bb / 2);
            hh = Math.max(1, hh / 2);
            k = h;
            float mal = 1;
            if (s > 0) {
                // die mittlere Deckung bleibt; ferne Bäume werden sonst dünn
                float a = 0.3f, b = 6;
                for (int i = 0; i < 16; i++) { float m = 0.5f * (a + b); if (ab(k[3], 0.5f / m) > ziel(ansicht)) b = m; else a = m; }
                mal = 0.5f * (a + b);
            } else ziel[ansicht] = ab(k[3], 0.5f);
            byte[] f = new byte[4 * bb * hh], nn = new byte[4 * bb * hh];
            for (int i = 0; i < bb * hh; i++) {
                for (int j = 0; j < 3; j++) f[4 * i + j] = (byte) Math.round(255 * Math.min(1, Math.sqrt(Math.max(0, k[j][i]))));
                f[4 * i + 3] = (byte) Math.round(255 * Math.min(1, k[3][i] * mal));
                float l = (float) Math.sqrt(k[4][i] * k[4][i] + k[5][i] * k[5][i] + k[6][i] * k[6][i]) + 1e-6f;
                for (int j = 0; j < 3; j++) nn[4 * i + j] = (byte) Math.round(127.5f + 127.5f * k[4 + j][i] / l);
                nn[4 * i + 3] = (byte) Math.round(255 * Math.max(0, Math.min(1, k[7][i])));
            }
            farbe[ansicht][s] = f;
            normale[ansicht][s] = nn;
        }
    }

    private final float[] ziel = new float[ANSICHTEN];
    private float ziel(int a) { return ziel[a]; }

    private static float q2(float v) { return v * v; }

    private static float ab(float[] a, float grenze) {
        int z = 0;
        for (float v : a) if (v >= grenze) z++;
        return z / (float) a.length;
    }

    /** Halbiert ein Bild aus acht Kanälen; alle außer der Deckung (3) nach ihr gewichtet. Leere Stellen nehmen die Werte der Nachbarn. */
    private static float[][] halb(float[][] k, int b, int h) {
        int nb = Math.max(1, b / 2), nh = Math.max(1, h / 2);
        float[][] o = new float[8][nb * nh];
        for (int y = 0; y < nh; y++)
            for (int x = 0; x < nb; x++) {
                float g = 0, a = 0;
                int z = y * nb + x;
                for (int j = 0; j < 2; j++)
                    for (int i = 0; i < 2; i++) {
                        int q = Math.min(h - 1, 2 * y + j) * b + Math.min(b - 1, 2 * x + i);
                        float w = k[3][q];
                        a += w;
                        w += 1e-3f * (k[4][q] != 0 || k[5][q] != 0 ? 1 : 0);
                        g += w;
                        for (int c = 0; c < 8; c++) if (c != 3) o[c][z] += w * k[c][q];
                    }
                if (g > 0) for (int c = 0; c < 8; c++) if (c != 3) o[c][z] /= g;
                o[3][z] = a / 4;
            }
        // Farbe in leere Nachbarn ziehen, sonst entstehen beim Filtern dunkle Säume
        for (int y = 0; y < nh; y++)
            for (int x = 0; x < nb; x++) {
                int z = y * nb + x;
                if (o[4][z] != 0 || o[5][z] != 0) continue;
                int m = 0;
                float[] s = new float[8];
                for (int j = -1; j <= 1; j++)
                    for (int i = -1; i <= 1; i++) {
                        int xx = x + i, yy = y + j;
                        if (xx < 0 || yy < 0 || xx >= nb || yy >= nh) continue;
                        int q = yy * nb + xx;
                        if (o[3][q] <= 0) continue;
                        m++;
                        for (int c = 0; c < 8; c++) if (c != 3) s[c] += o[c][q];
                    }
                if (m > 0) for (int c = 0; c < 8; c++) if (c != 3) o[c][z] = s[c] / m;
            }
        return o;
    }

    /** Die Bilder mehrerer Klassen hintereinander, je Stufe alle Schichten (null bleibt leer); {@code welche} 0 Farbe, 1 Normale. */
    public static ByteBuffer daten(Fernbild[] f, int welche) {
        long n = 0;
        for (int s = 0; s < STUFEN; s++) n += 4L * Math.max(1, B >> s) * Math.max(1, H >> s) * ANSICHTEN * f.length;
        ByteBuffer b = ByteBuffer.allocateDirect((int) n).order(ByteOrder.nativeOrder());
        for (int s = 0; s < STUFEN; s++)
            for (Fernbild x : f)
                for (int a = 0; a < ANSICHTEN; a++) b.put((welche == 0 ? x.farbe : x.normale)[a][s]);
        return b.flip();
    }
}
