package com.dan.render.bau;

import com.dan.core.raum.Blick;
import com.dan.core.szene.Bauten;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Seit Amrum K1: Welche Körper müssen in eine Karte des Schattens, damit das Bild dasselbe bleibt? Die Dreiecke aus
 * {@link Bauten} liegen in Stücken ({@link #STUECK} m, höchstens {@link #SCHEITEL} Scheitel, nie über ein Gebäude hinaus;
 * lange Gruppen wie Bohlenwege und Laternen zerfallen so in viele). Ein Stück fällt aus der Karte k,
 * <ol>
 * <li>wenn seine Hülle neben der Karte liegt (dann zeichnet es dort nichts),</li>
 * <li>wenn sein Schatten den Sichtkegel nicht trifft: die Hülle, von der Quelle weg verschoben bis {@link #TIEFSTER} m NHN oder ans Ende
 * der Karte, dazu {@link #RAND} Texel für die Proben am Rand. Alle Empfänger lesen den Schatten an Orten im Sichtkegel (Bildpunkte
 * von Gelände, Wasser, Häusern, Gehölzen, Schiffen; die fernen Gehölze verschieben den Ort nur längs der Quelle),</li>
 * <li>wenn sein ganzer Schatten in der nächstfeineren Karte liegt: Die Empfänger dort lesen nur jene ({@code bauschatten.glsl}).</li>
 * </ol>
 * Alle drei Prüfungen lassen im Zweifel stehen. Rechnet auf dem Prozessor, ohne Grafik.
 */
final class Schattenwahl {
    /** Größte Kante der Hülle eines Stücks waagerecht (m), größte Zahl der Scheitel [G]. */
    static final double STUECK = 48;
    static final int SCHEITEL = 1536;
    /** Tiefer liegt kein Empfänger (m NHN; der Grund der Priele im Gebiet, mit Erdkrümmung) [G]; Rand in Texeln der Karte: 2 der Proben, 0,25 des Versatzes, Rest Reserve. */
    static final double TIEFSTER = -60, RAND = 4;

    /** Je Stück der erste Scheitel und die Zahl, aufsteigend und lückenlos. */
    final int[] erster, zahl;
    /** Je Stück x0, y0, z0, x1, y1, z1 im Raum der Bauten. */
    final float[] huelle;
    /** Stücke, deren Scheitel ersetzt wurden: immer zeichnen. */
    private final boolean[] immer;
    /** Zuletzt je Karte: Scheitel und Aufrufe (für Prüfungen und Messungen). */
    final int[] scheitelJeKarte, aufrufeJeKarte;

    Schattenwahl(Bauten b, int karten) {
        int n = b.scheitelZahl(), F = Bauten.FLOATS;
        boolean[] grenze = new boolean[n + 1];
        for (Bauten.Gebaeude x : b.gebaeude) {
            grenze[x.erster] = true;
            grenze[Math.min(n, x.erster + x.scheitel)] = true;
        }
        List<int[]> st = new ArrayList<>();
        List<float[]> hu = new ArrayList<>();
        float[] h = null, d = new float[6];
        int von = 0;
        for (int i = 0; i + 2 < n; i += 3) {
            leer(d);
            for (int j = i; j < i + 3; j++) dazu(d, b.scheitel, j * F);
            boolean neu = h == null || grenze[i] || i - von + 3 > SCHEITEL;
            if (!neu) neu = Math.max(h[3], d[3]) - Math.min(h[0], d[0]) > STUECK || Math.max(h[5], d[5]) - Math.min(h[2], d[2]) > STUECK;
            if (neu) {
                if (h != null) { st.add(new int[] {von, i - von}); hu.add(h); }
                von = i;
                h = d.clone();
            } else for (int k = 0; k < 3; k++) { h[k] = Math.min(h[k], d[k]); h[3 + k] = Math.max(h[3 + k], d[3 + k]); }
        }
        if (h != null) { st.add(new int[] {von, n - von}); hu.add(h); }
        erster = new int[st.size()];
        zahl = new int[st.size()];
        huelle = new float[6 * st.size()];
        for (int i = 0; i < erster.length; i++) {
            erster[i] = st.get(i)[0];
            zahl[i] = st.get(i)[1];
            System.arraycopy(hu.get(i), 0, huelle, 6 * i, 6);
        }
        immer = new boolean[erster.length];
        scheitelJeKarte = new int[karten];
        aufrufeJeKarte = new int[karten];
    }

    private static void leer(float[] h) {
        for (int k = 0; k < 3; k++) { h[k] = Float.MAX_VALUE; h[3 + k] = -Float.MAX_VALUE; }
    }

    private static void dazu(float[] h, float[] s, int o) {
        for (int k = 0; k < 3; k++) { h[k] = Math.min(h[k], s[o + k]); h[3 + k] = Math.max(h[3 + k], s[o + k]); }
    }

    /** Die Scheitel [von, von + n) sind auf der Karte andere als in den Bauten: ihre Stücke gelten von nun an immer als nötig. */
    void ersetzt(int von, int n) {
        for (int i = 0; i < erster.length; i++) if (erster[i] < von + n && erster[i] + zahl[i] > von) immer[i] = true;
    }

    /**
     * Die nötigen Bereiche {erster, Zahl} der Karte k aus den erlaubten Bereichen {@code aus} (aufsteigend, an Gebäuden geschnitten),
     * benachbarte zusammengefasst. {@code l}: Richtung zur Quelle; {@code m}, {@code s}: Abbildungen und halbe Seiten der Karten; {@code D}: halbe Tiefen; {@code e}: 1/(2R').
     */
    List<int[]> waehle(List<int[]> aus, Blick b, double[] auge, double[] l, float[][] m, double[] s, double[] D, int k, int n, double e) {
        // Sichtkegel: rechts, links, oben, unten, vorn; Normalen nach innen, durch das Auge
        double[][] a = b.basis();
        double ty = Math.tan(Math.toRadians(b.bildwinkel) / 2), tx = ty * b.breite / b.hoehe_px;
        double[][] eb = {ebene(a[2], tx, a[0], 1), ebene(a[2], tx, a[0], -1), ebene(a[2], ty, a[1], 1), ebene(a[2], ty, a[1], -1), a[2]};
        double texel = 2 * s[k] / n, r = RAND * Math.sqrt(2) * texel + 0.5;
        double innen = k > 0 ? 1 - 6.0 / n - RAND * texel / s[k - 1] : 0;    // Rand der feineren Karte (2 Texel, Versatz) und die Proben der gröberen
        List<int[]> w = new ArrayList<>();
        int summe = 0;
        for (int[] q : aus) {
            int i = Arrays.binarySearch(erster, q[0]);
            if (i < 0) i = Math.max(0, -i - 2);
            for (; i < erster.length && erster[i] < q[0] + q[1]; i++) {
                if (!immer[i] && !noetig(6 * i, auge, l, m, D, k, e, eb, r, innen)) continue;
                int von = Math.max(erster[i], q[0]), bis = Math.min(erster[i] + zahl[i], q[0] + q[1]);
                int[] z = w.isEmpty() ? null : w.get(w.size() - 1);
                if (z != null && z[0] + z[1] == von) z[1] += bis - von;
                else w.add(new int[] {von, bis - von});
                summe += bis - von;
            }
        }
        scheitelJeKarte[k] = summe;
        aufrufeJeKarte[k] = w.size();
        return w;
    }

    private boolean noetig(int o, double[] auge, double[] l, float[][] m, double[] D, int k, double e, double[][] eb, double r, double innen) {
        // Hülle relativ zum Auge, mit der Senkung durch die Erdkrümmung
        double x0 = huelle[o] - auge[0], x1 = huelle[o + 3] - auge[0], z0 = huelle[o + 2] - auge[2], z1 = huelle[o + 5] - auge[2];
        double nx = x0 > 0 ? x0 : x1 < 0 ? -x1 : 0, nz = z0 > 0 ? z0 : z1 < 0 ? -z1 : 0, fx = Math.max(Math.abs(x0), Math.abs(x1)), fz = Math.max(Math.abs(z0), Math.abs(z1));
        double y0 = huelle[o + 1] - auge[1] - (fx * fx + fz * fz) * e, y1 = huelle[o + 4] - auge[1] - (nx * nx + nz * nz) * e;
        double cx = 0.5 * (x0 + x1), cy = 0.5 * (y0 + y1), cz = 0.5 * (z0 + z1), hx = 0.5 * (x1 - x0) + 0.01, hy = 0.5 * (y1 - y0) + 0.01, hz = 0.5 * (z1 - z0) + 0.01;
        // 1 neben der Karte
        float[] q = m[k];
        for (int i = 0; i < 2; i++)
            if (Math.abs(q[i] * cx + q[4 + i] * cy + q[8 + i] * cz + q[12 + i]) - (Math.abs(q[i]) * hx + Math.abs(q[4 + i]) * hy + Math.abs(q[8 + i]) * hz) > 1.001) return false;
        double tc = q[2] * cx + q[6] * cy + q[10] * cz + q[14], th = Math.abs(q[2]) * hx + Math.abs(q[6]) * hy + Math.abs(q[10]) * hz;
        if (tc - th > 1.001 || tc + th < -0.001) return false;
        // 2 Schatten neben dem Sichtkegel: Weg von der Quelle weg, bis unter den tiefsten Grund oder ans Ende der Karte
        double weg = (1 - (tc - th)) * 2 * D[k] + 1;
        if (l[1] > 1e-3) weg = Math.min(weg, Math.max(0, y1 + auge[1] - TIEFSTER) / l[1]);
        for (double[] p : eb) {
            double v = p[0] * cx + p[1] * cy + p[2] * cz + Math.abs(p[0]) * hx + Math.abs(p[1]) * hy + Math.abs(p[2]) * hz;
            double wl = -weg * (p[0] * l[0] + p[1] * l[1] + p[2] * l[2]);
            if (v + Math.max(0, wl) + r < 0) return false;
        }
        // 3 ganz in der feineren Karte, auch der ganze Weg
        if (k > 0) {
            float[] g = m[k - 1];
            for (int i = 0; i < 2; i++)
                if (Math.abs(g[i] * cx + g[4 + i] * cy + g[8 + i] * cz + g[12 + i]) + Math.abs(g[i]) * hx + Math.abs(g[4 + i]) * hy + Math.abs(g[8 + i]) * hz > innen) return true;
            double gc = g[2] * cx + g[6] * cy + g[10] * cz + g[14], gh = Math.abs(g[2]) * hx + Math.abs(g[6]) * hy + Math.abs(g[10]) * hz;
            return gc - gh < 0.02 || gc + gh + weg / (2 * D[k - 1]) > 0.98;
        }
        return true;
    }

    private static double[] ebene(double[] f, double t, double[] q, double v) {
        double[] p = {f[0] * t + v * q[0], f[1] * t + v * q[1], f[2] * t + v * q[2]};
        double n = Math.sqrt(p[0] * p[0] + p[1] * p[1] + p[2] * p[2]);
        return new double[] {p[0] / n, p[1] / n, p[2] / n};
    }
}
