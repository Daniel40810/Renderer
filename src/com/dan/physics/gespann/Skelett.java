package com.dan.physics.gespann;

/**
 * Eine Haltung des Pferdekörpers (HalligHooge Werkbuch 179, K1): je Knochen eine Drehung Q (3 × 3) und der neue Ort seines
 * Kopfs h₁. Ein Punkt p des Netzes in Ruhe, der am Knochen b hängt, liegt in der Haltung bei
 * <pre>  S_b(p) = Q_b (p − h₀_b) + h₁_b</pre>
 * (h₀: Kopf in Ruhe). Die Haltung eines Knochens entsteht entweder vorwärts aus seinem Elternknochen und einer Drehung um
 * seinen Kopf ({@link #lokal}, Achsen im Raum der Ruhe) oder absolut aus einer Richtung und einem Ort ({@link #setze}),
 * wie es die Beinlösung tut. Alles im Raum des Körpers (x vorn, y links, z oben).
 */
public final class Skelett {
    public final Pferdekoerper k;
    /** Je Knochen 9 Werte (Zeilen) der Drehung und 3 des Kopfs. */
    public final double[] q, h;
    /** Lokale Drehungen je Knochen (Zeilen), um den Kopf in Ruhe, vor dem Vorwärtsrechnen. */
    final double[] lokal;
    private final boolean[] fest;

    public Skelett(Pferdekoerper k) {
        this.k = k;
        q = new double[9 * k.knochen];
        h = new double[3 * k.knochen];
        lokal = new double[9 * k.knochen];
        fest = new boolean[k.knochen];
        ruhe();
    }

    /** Alle Knochen in Ruhe. */
    public void ruhe() {
        for (int b = 0; b < k.knochen; b++) {
            einheit(q, 9 * b);
            einheit(lokal, 9 * b);
            h[3 * b] = k.kopf[b][0];
            h[3 * b + 1] = k.kopf[b][1];
            h[3 * b + 2] = k.kopf[b][2];
            fest[b] = false;
        }
    }

    /** Lokale Drehung des Knochens b um die Achse a (Raum der Ruhe, Einheitsvektor) um den Winkel w (rad); vervielfacht. */
    public void lokal(int b, double ax, double ay, double az, double w) {
        double[] r = new double[9];
        drehung(ax, ay, az, w, r, 0);
        double[] t = new double[9];
        mal(lokal, 9 * b, r, 0, t, 0);
        System.arraycopy(t, 0, lokal, 9 * b, 9);
    }

    /** Vorwärts: alle Knochen, die nicht absolut gesetzt sind, aus Eltern und lokaler Drehung (Eltern stehen vor Kindern). */
    public void vorwaerts() {
        double[] p = new double[3];
        for (int b = 0; b < k.knochen; b++) {
            if (fest[b]) continue;
            int e = k.eltern[b];
            if (e < 0) {
                System.arraycopy(lokal, 9 * b, q, 9 * b, 9);
                // h bleibt (Wurzel; verschoben über setzeOrt)
            } else {
                mal(q, 9 * e, lokal, 9 * b, q, 9 * b);
                haut(e, k.kopf[b][0], k.kopf[b][1], k.kopf[b][2], p);
                h[3 * b] = p[0];
                h[3 * b + 1] = p[1];
                h[3 * b + 2] = p[2];
            }
        }
    }

    /** Verschiebt eine Wurzel (Kopf an x, y, z). */
    public void setzeOrt(int b, double x, double y, double z) {
        h[3 * b] = x;
        h[3 * b + 1] = y;
        h[3 * b + 2] = z;
    }

    /**
     * Setzt den Knochen b absolut: der Kopf nach (hx, hy, hz), die Richtung Kopf → Spitze nach d (wird normiert); die Drehung
     * ist die kürzeste von der Ruhe dorthin, nach der Drehung q0 (9 Werte, Zeilen; null: keine) – so bleibt die Rolle.
     */
    public void setze(int b, double hx, double hy, double hz, double[] d, double[] q0) {
        double[] r0 = new double[3];
        for (int i = 0; i < 3; i++) r0[i] = k.spitze[b][i] - k.kopf[b][i];
        double[] a = new double[3];
        if (q0 != null) anwenden(q0, 0, r0, a); else System.arraycopy(r0, 0, a, 0, 3);
        double[] m = new double[9];
        kuerzeste(a, d, m);
        if (q0 != null) mal(m, 0, q0, 0, q, 9 * b); else System.arraycopy(m, 0, q, 9 * b, 9);
        h[3 * b] = hx;
        h[3 * b + 1] = hy;
        h[3 * b + 2] = hz;
        fest[b] = true;
    }

    /** Hebt alle absoluten Setzungen auf (vor dem nächsten Bild). */
    public void loese() { java.util.Arrays.fill(fest, false); }

    /** Lage des Ruhepunkts (x, y, z) am Knochen b in der Haltung. */
    public void haut(int b, double x, double y, double z, double[] aus) {
        double dx = x - k.kopf[b][0], dy = y - k.kopf[b][1], dz = z - k.kopf[b][2];
        int o = 9 * b;
        aus[0] = q[o] * dx + q[o + 1] * dy + q[o + 2] * dz + h[3 * b];
        aus[1] = q[o + 3] * dx + q[o + 4] * dy + q[o + 5] * dz + h[3 * b + 1];
        aus[2] = q[o + 6] * dx + q[o + 7] * dy + q[o + 8] * dz + h[3 * b + 2];
    }

    /** Spitze des Knochens b in der Haltung. */
    public void spitze(int b, double[] aus) { haut(b, k.spitze[b][0], k.spitze[b][1], k.spitze[b][2], aus); }

    /** Ecke i des Netzes in der Haltung (gewichtete Summe über ihre Knochen). */
    public void ecke(int i, double[] aus) {
        double x = k.lage[3 * i], y = k.lage[3 * i + 1], z = k.lage[3 * i + 2];
        double[] p = new double[3];
        aus[0] = aus[1] = aus[2] = 0;
        for (int j = 0; j < 4; j++) {
            float w = k.gewichtEcke[4 * i + j];
            if (w == 0) continue;
            haut(k.knochenEcke[4 * i + j], x, y, z, p);
            aus[0] += w * p[0];
            aus[1] += w * p[1];
            aus[2] += w * p[2];
        }
    }

    /**
     * Ein Netz von {@link Gespannbau} in der Haltung, so wie das Bild es rechnet (je Scheitel Σ w M_b p): aus[3 i …] die
     * Lage des Scheitels i im Raum des Körpers. Für Prüfungen und Vorschauen.
     */
    public void haut(float[] scheitel, double[] aus) {
        double[] m = new double[12 * k.knochen];
        abbildungen(m, 0);
        int n = scheitel.length / Gespannbau.FLOATS;
        for (int i = 0; i < n; i++) {
            int o = Gespannbau.FLOATS * i;
            double x = scheitel[o], y = scheitel[o + 1], z = scheitel[o + 2], rx = 0, ry = 0, rz = 0;
            for (int j = 0; j < 4; j++) {
                double w = scheitel[o + 12 + j];
                if (w == 0) continue;
                int a = 12 * (int) scheitel[o + 8 + j];
                rx += w * (m[a] * x + m[a + 3] * y + m[a + 6] * z + m[a + 9]);
                ry += w * (m[a + 1] * x + m[a + 4] * y + m[a + 7] * z + m[a + 10]);
                rz += w * (m[a + 2] * x + m[a + 5] * y + m[a + 8] * z + m[a + 11]);
            }
            aus[3 * i] = rx;
            aus[3 * i + 1] = ry;
            aus[3 * i + 2] = rz;
        }
    }

    /**
     * Die Abbildungen je Knochen für das Bild: je Knochen 12 Werte, die Spalten einer 3 × 4-Matrix (Ruhe → Haltung, Raum
     * des Körpers): M p = Q p + (h₁ − Q h₀).
     */
    public void abbildungen(double[] aus, int off) {
        for (int b = 0; b < k.knochen; b++) {
            int o = 9 * b, a = off + 12 * b;
            for (int c = 0; c < 3; c++) {
                aus[a + 3 * c] = q[o + c];
                aus[a + 3 * c + 1] = q[o + 3 + c];
                aus[a + 3 * c + 2] = q[o + 6 + c];
            }
            double hx = k.kopf[b][0], hy = k.kopf[b][1], hz = k.kopf[b][2];
            aus[a + 9] = h[3 * b] - (q[o] * hx + q[o + 1] * hy + q[o + 2] * hz);
            aus[a + 10] = h[3 * b + 1] - (q[o + 3] * hx + q[o + 4] * hy + q[o + 5] * hz);
            aus[a + 11] = h[3 * b + 2] - (q[o + 6] * hx + q[o + 7] * hy + q[o + 8] * hz);
        }
    }

    // ------------------------------------------------------------------ kleine Mathematik

    static void einheit(double[] m, int o) {
        java.util.Arrays.fill(m, o, o + 9, 0);
        m[o] = m[o + 4] = m[o + 8] = 1;
    }

    /** c = a · b (3 × 3, Zeilen); c darf a oder b sein. */
    static void mal(double[] a, int oa, double[] b, int ob, double[] c, int oc) {
        double[] t = new double[9];
        for (int i = 0; i < 3; i++)
            for (int j = 0; j < 3; j++)
                t[3 * i + j] = a[oa + 3 * i] * b[ob + j] + a[oa + 3 * i + 1] * b[ob + 3 + j] + a[oa + 3 * i + 2] * b[ob + 6 + j];
        System.arraycopy(t, 0, c, oc, 9);
    }

    static void anwenden(double[] m, int o, double[] v, double[] aus) {
        double x = v[0], y = v[1], z = v[2];
        aus[0] = m[o] * x + m[o + 1] * y + m[o + 2] * z;
        aus[1] = m[o + 3] * x + m[o + 4] * y + m[o + 5] * z;
        aus[2] = m[o + 6] * x + m[o + 7] * y + m[o + 8] * z;
    }

    /** Drehung um die Achse (Einheitsvektor) um w (Rodrigues), Zeilen. */
    static void drehung(double ax, double ay, double az, double w, double[] m, int o) {
        double c = Math.cos(w), s = Math.sin(w), t = 1 - c;
        m[o] = t * ax * ax + c;        m[o + 1] = t * ax * ay - s * az; m[o + 2] = t * ax * az + s * ay;
        m[o + 3] = t * ax * ay + s * az; m[o + 4] = t * ay * ay + c;      m[o + 5] = t * ay * az - s * ax;
        m[o + 6] = t * ax * az - s * ay; m[o + 7] = t * ay * az + s * ax; m[o + 8] = t * az * az + c;
    }

    /** Kürzeste Drehung von a nach b (beide beliebig lang). */
    static void kuerzeste(double[] a, double[] b, double[] m) {
        double la = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]), lb = Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]);
        double ax = a[0] / la, ay = a[1] / la, az = a[2] / la, bx = b[0] / lb, by = b[1] / lb, bz = b[2] / lb;
        double cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
        double s = Math.sqrt(cx * cx + cy * cy + cz * cz), c = ax * bx + ay * by + az * bz;
        if (s < 1e-12) {
            if (c > 0) { einheit(m, 0); return; }
            // entgegengesetzt: um eine beliebige Senkrechte
            double px = Math.abs(ax) < 0.9 ? 1 : 0, py = px == 1 ? 0 : 1;
            double nx = ay * 0 - az * py, ny = az * px - ax * 0, nz = ax * py - ay * px;
            double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
            drehung(nx / l, ny / l, nz / l, Math.PI, m, 0);
            return;
        }
        drehung(cx / s, cy / s, cz / s, Math.atan2(s, c), m, 0);
    }
}
