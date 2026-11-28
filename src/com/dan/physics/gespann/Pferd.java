package com.dan.physics.gespann;

import com.dan.physics.gespann.Gang.Art;
import com.dan.physics.gespann.Pferdekoerper.Bein;

/**
 * Ein gehendes Pferd (HalligHooge Werkbuch 179, K1): der Körper wird von außen geführt (Ort, Kurs je Bild; im Gespann
 * vom Wagen, K2), die Beine folgen nach der {@link Gang}art. Ein Huf in der Stütze steht fest am Boden der Welt, ein Huf im
 * Schwung fliegt vom Abheben zum vorausberechneten Aufsetzen; die Glieder dazwischen löst die Beinlösung.
 * <ul>
 * <li><b>Vorderbein:</b> das Schulterblatt schwingt um den Widerrist (±8° [G]); Oberarm und das Paar aus Unterarm und
 * Röhre (mit der Beugung des Vorderfußwurzelgelenks im Schwung) als Zweigelenk nach dem Kosinussatz, der Ellbogen hinten
 * wie in Ruhe.</li>
 * <li><b>Hinterbein:</b> Reziprokapparat: Knie und Sprunggelenk beugen sich gemeinsam, die Röhre bleibt parallel zum
 * Oberschenkel (Parallelogramm aus Sehnen und Knochen) [B: Sisson und Grossman; G als Parallelogramm]. Gesucht ist der eine
 * Winkel θ, um den Oberschenkel und Röhre aus der Ruhe drehen, so dass der Unterschenkel seine Länge behält.</li>
 * <li><b>Fessel:</b> in der Stütze wie in Ruhe (Huf flach), im Schwung nach hinten geklappt [G].</li>
 * <li><b>Rumpf, Hals, Schweif, Ohren:</b> Heben im doppelten Takt, Nicken des Halses, Pendeln des Schweifs, Ohrenspiel [G];
 * Neigung des Rumpfs nach dem Boden unter Vorder- und Hinterhufen.</li>
 * </ul>
 * Die Glieder bleiben in der Ebene ihres Beins; in Kurven kippt das Bein um die Längsachse durch sein oberes Gelenk, bis der
 * Huf auch seitlich trifft. Welt wie
 * {@code physics.auftrieb}: x Ost, y Nord, z oben (m), Kurs von Nord im Uhrzeigersinn (rad).
 */
public final class Pferd {
    public static final String VERSION = "0.1";

    /** Boden der Welt. */
    @FunctionalInterface
    public interface Boden { double hoehe(double x, double y); }

    /** Hört das Aufsetzen eines Hufs (für den Klang): Bein, Ort in der Welt. */
    @FunctionalInterface
    public interface Huftritt { void tritt(int bein, double x, double y, double z); }

    // Schwung und Haltung [G]
    static final double SCHULTER = Math.toRadians(18), KARPUS_SCHRITT = Math.toRadians(62), KARPUS_TRAB = Math.toRadians(80),
            FESSEL_VORN = Math.toRadians(50), FESSEL_HINTEN = Math.toRadians(42), HEBEN = 0.016, NICKEN = Math.toRadians(3),
            SCHWEIF = Math.toRadians(5), ABROLLEN = Math.toRadians(40), V_REF = 1.6, STEHEN = 0.05;

    public final Pferdekoerper k;
    public final Skelett s;
    public Huftritt huftritt;
    /** Kopf senken (rad, positiv nach unten), etwa beim Ziehen am Berg. */
    public double kopfSenken;
    /** Startwert für das Ohrenspiel. */
    public final long startwert;

    // Zustand in der Welt
    public double x, y, kurs, zBoden, v, gier, zeit;
    public double phase;
    public Art art = Art.SCHRITT;
    public double beta = 0.6, lambda, takt;
    private boolean erstes = true;
    private final boolean[] stuetze = new boolean[4];
    private final double[][] steht = new double[4][3], ab = new double[4][3], ziel = new double[4][3];
    private final double[] theta = new double[4];
    private final double[] versatz = Art.SCHRITT.versatz.clone();
    /** Größter Schlupf eines Hufs in der Stütze (m) seit {@link #messungNeu}, und größte Abweichung in der Höhe. */
    public double schlupf, hoeheFehler, unterBoden;
    // Ruhe in der Ebene je Bein und Glied (x, z, seitlich, Länge in der Ebene)
    private final double[][] rx = new double[4][4], rz = new double[4][4], ry = new double[4][4], rl = new double[4][4], rw = new double[4][4];
    private final double[] ellbogen = new double[4];
    /** Mitte der Stütze vor der Hufspitze in Ruhe: unter das obere Gelenk gerückt (Röhre senkrecht in der Mitte) [G]. */
    final double[] mitte = new double[4];
    static final double MITTE = 0.7;

    public Pferd(Pferdekoerper k, long startwert) {
        this.k = k;
        this.s = new Skelett(k);
        this.startwert = startwert;
        for (int i = 0; i < 4; i++) {
            Bein b = k.beine[i];
            int[] g = {b.glied1, b.glied2, b.roehre, b.fessel};
            for (int j = 0; j < 4; j++) {
                double dx = k.spitze[g[j]][0] - k.kopf[g[j]][0], dy = k.spitze[g[j]][1] - k.kopf[g[j]][1], dz = k.spitze[g[j]][2] - k.kopf[g[j]][2];
                rx[i][j] = dx;
                rz[i][j] = dz;
                ry[i][j] = dy;
                rl[i][j] = Math.hypot(dx, dz);
                rw[i][j] = Math.atan2(dz, dx);
            }
            // Seite des Ellbogens (vorn) in Ruhe: Vorzeichen von (F − S) × (E − S) in der Ebene
            double sx = k.kopf[b.glied1][0], sz = k.kopf[b.glied1][2], ex = k.kopf[b.glied2][0], ez = k.kopf[b.glied2][2],
                    fx = k.kopf[b.fessel][0], fz = k.kopf[b.fessel][2];
            ellbogen[i] = Math.signum((fx - sx) * (ez - sz) - (fz - sz) * (ex - sx));
            mitte[i] = (b.vorn ? 0.4 : 1.0) * (sx - fx);
        }
    }

    /** Seit K3 (Werkbuch 181): beim nächsten Schritt neu aufstellen (Sprung, neuer Tag). */
    public void neuSetzen() { erstes = true; v = 0; gier = 0; }

    public void messungNeu() { schlupf = hoeheFehler = unterBoden = 0; }

    /** Stützt das Bein i gerade? */
    public boolean stuetzt(int i) { return stuetze[i]; }

    /**
     * Ein Bild weiter: Der Körper steht jetzt an (x, y) mit Kurs (rad); die Beine folgen. dt in s.
     */
    public void schritt(double dt, double nx, double ny, double nkurs, Boden boden) {
        double h = k.hueftHoehe;
        if (erstes) {
            x = nx;
            y = ny;
            kurs = nkurs;
            zeit = 0;
            for (int i = 0; i < 4; i++) {
                stuetze[i] = true;
                neutral(i, 0, boden, steht[i]);
            }
            erstes = false;
        }
        double fx = Math.sin(kurs), fy = Math.cos(kurs);
        double vNeu = dt > 0 ? ((nx - x) * fx + (ny - y) * fy) / dt : 0;
        double dk = Math.IEEEremainder(nkurs - kurs, 2 * Math.PI);
        double gNeu = dt > 0 ? dk / dt : 0;
        double a = dt > 0 ? Math.min(1, dt / 0.25) : 1;           // geglättet über 0,25 s [G]
        v += (vNeu - v) * a;
        gier += (gNeu - gier) * a;
        x = nx;
        y = ny;
        kurs = nkurs;
        zeit += dt;
        double va = Math.abs(v);
        art = Gang.art(va, h);
        double[] soll = art.versatz;
        for (int i = 0; i < 4; i++) {                              // Fußfolge gleitet in einem halben Zyklus zur neuen Art
            double d = Math.IEEEremainder(soll[i] - versatz[i], 1);
            versatz[i] += Math.signum(d) * Math.min(Math.abs(d), 2 * dt * Math.max(takt, 0.5));
        }
        lambda = Gang.schrittlaenge(va, h);
        beta = Gang.stuetzanteil(art, va, h);
        boolean schwingt = false;
        for (int i = 0; i < 4; i++) schwingt |= !stuetze[i];
        takt = va > STEHEN ? va / lambda : (schwingt ? 0.6 : 0);  // anhalten: laufende Schwünge zu Ende [G]
        phase = (phase + takt * dt) % 1.0;
        double geh = Math.min(1, va / V_REF);
        // ---- Hufe in der Welt
        boolean halt = va <= STEHEN;
        for (int i = 0; i < 4; i++) {
            double p = frac(phase - versatz[i]);
            boolean st = takt == 0 || p < beta || halt && stuetze[i];   // seit K4: beim Halten hebt kein stehender Huf mehr ab
            if (st && !stuetze[i]) {                               // Aufsetzen
                steht[i][0] = ziel[i][0];
                steht[i][1] = ziel[i][1];
                steht[i][2] = boden.hoehe(ziel[i][0], ziel[i][1]);
                if (huftritt != null) huftritt.tritt(i, steht[i][0], steht[i][1], steht[i][2]);
            } else if (!st && stuetze[i]) {                        // Abheben
                System.arraycopy(steht[i], 0, ab[i], 0, 3);
            }
            stuetze[i] = st;
            if (st) {
                System.arraycopy(steht[i], 0, ziel[i], 0, 3);
            } else {
                double sw = (p - beta) / (1 - beta);
                double tau = takt > 0 ? (1 - sw) * (1 - beta) / takt : 0;
                double[] td = new double[3];
                neutral(i, tau, boden, td);
                double kv = kurs + gier * tau;
                double vor = 0.5 * beta * lambda * Math.signum(v);
                td[0] += Math.sin(kv) * vor;
                td[1] += Math.cos(kv) * vor;
                double m = minRuck(sw);
                ziel[i][0] = ab[i][0] + (td[0] - ab[i][0]) * m;
                ziel[i][1] = ab[i][1] + (td[1] - ab[i][1]) * m;
                double hub = (k.beine[i].vorn ? art.hubVorn : art.hubHinten) * Math.min(1, lambda / (1.2 * h)) * Math.sin(Math.PI * sw);
                ziel[i][2] = boden.hoehe(ziel[i][0], ziel[i][1]) + hub;
            }
        }
        // ---- Rumpf: Höhe und Neigung nach dem Boden unter den Hufen
        double[] n = new double[3];
        double zv = 0, zh = 0, xv = 0, xh = 0;
        for (int i = 0; i < 4; i++) {
            neutral(i, 0, boden, n);
            if (k.beine[i].vorn) { zv += n[2] / 2; xv += (k.spitze[k.beine[i].fessel][0] + mitte[i]) / 2; }
            else { zh += n[2] / 2; xh += (k.spitze[k.beine[i].fessel][0] + mitte[i]) / 2; }
        }
        zBoden = 0.5 * (zv + zh);
        double neigung = Math.atan2(zv - zh, xv - xh);
        // ---- Haltung: zuerst nach dem Gang, dann senkt sich der Rumpf vorn und hinten, so weit ein stützendes Bein nicht
        // hinabreicht (der Rumpf schwingt über den Beinen wie über Stelzen) [G]
        double xm = xv - xh;
        double[] fehl = haltung(geh, neigung, 0, 0, xm, boden, false);
        double dv = fehl[0] > 0.002 ? fehl[0] + 0.002 : 0, dh = fehl[1] > 0.002 ? fehl[1] + 0.002 : 0;
        if (dv > 0 || dh > 0) fehl = haltung(geh, neigung, dv, dh, xm, boden, false);
        haltung(geh, neigung, dv + Math.max(0, fehl[0]), dh + Math.max(0, fehl[1]), xm, boden, true);
        senkung = 0.5 * (dv + dh);
    }

    /** Senkung des Rumpfs im letzten Bild (m), zur Auskunft. */
    public double senkung;

    /**
     * Stellt das Skelett: Rumpf geneigt nach dem Boden und um senkVorn / senkHinten tiefer, Hals, Schweif, Ohren, dann die
     * Beine. Gibt zurück, um wie viel die stützenden Beine vorn und hinten höchstens zu kurz sind (m).
     */
    private double[] haltung(double geh, double neigung, double senkVorn, double senkHinten, double xm, Boden boden, boolean messen) {
        s.ruhe();
        int main = k.index("main");
        double cz = 0.62 * k.widerrist, bob = -HEBEN * geh * Math.cos(4 * Math.PI * phase) - 0.5 * (senkVorn + senkHinten);
        double a0 = -neigung + (senkVorn - senkHinten) / Math.max(0.5, xm), c = Math.cos(a0), sn = Math.sin(a0);
        double mx = k.kopf[main][0], mz = k.kopf[main][2] - cz;
        s.setzeOrt(main, mx * c + mz * sn, k.kopf[main][1], -mx * sn + mz * c + cz + bob);
        s.lokal(main, 0, 1, 0, a0);
        s.lokal(main, 1, 0, 0, Math.toRadians(1.2) * geh * Math.sin(2 * Math.PI * phase));     // Wiegen [G]
        s.lokal(k.index("neck"), 0, 1, 0, kopfSenken + NICKEN * geh * Math.sin(4 * Math.PI * phase + 0.6));
        int schweif = k.suche("tail");
        if (schweif >= 0) s.lokal(schweif, 1, 0, 0, SCHWEIF * (0.3 + geh) * Math.sin(2 * Math.PI * phase + 1.1));
        ohren();
        // Schulterblätter nach der Lage des Hufs zur Mitte
        double[][] zk = new double[4][3];
        for (int i = 0; i < 4; i++) {
            nachKoerper(ziel[i], zk[i]);
            Bein b = k.beine[i];
            zk[i][2] += b.sohle;
            if (b.vorn) {
                double rel = (zk[i][0] - k.spitze[b.fessel][0] - mitte[i]) / Math.max(0.2, 0.5 * lambda);
                s.lokal(b.wurzel, 0, 1, 0, -SCHULTER * Math.max(-1.3, Math.min(1.3, rel)));
            }
        }
        s.vorwaerts();
        // ---- Beine
        double[] fehl = {0, 0};
        double[] t = new double[3], w = new double[3];
        for (int i = 0; i < 4; i++) {
            Bein b = k.beine[i];
            double sw = stuetze[i] ? 0 : (frac(phase - versatz[i]) - beta) / (1 - beta);
            double bogen = stuetze[i] ? 0 : Math.sin(Math.PI * sw);
            double fessel = (b.vorn ? FESSEL_VORN : FESSEL_HINTEN) * bogen * geh;
            if (stuetze[i] && takt > 0) {                          // Abrollen über die Zehe im letzten Drittel der Stütze [G]
                double st = frac(phase - versatz[i]) / beta;
                fessel = ABROLLEN * geh * Math.max(0, (st - 0.66) / 0.34);
            }
            if (b.vorn) vorn(i, zk[i], fessel, (art == Art.TRAB ? KARPUS_TRAB : KARPUS_SCHRITT) * Math.pow(bogen, 1.3) * Math.max(geh, 0.4));
            else hinten(i, zk[i], fessel);
            s.spitze(b.fessel, t);
            nachWelt(t, w);
            if (stuetze[i]) {
                double d = (w[2] - b.sohle) - steht[i][2];
                if (b.vorn) fehl[0] = Math.max(fehl[0], d); else fehl[1] = Math.max(fehl[1], d);
            }
            if (!messen) continue;
            if (stuetze[i] && takt > 0) {
                schlupf = Math.max(schlupf, Math.hypot(w[0] - steht[i][0], w[1] - steht[i][1]));
                hoeheFehler = Math.max(hoeheFehler, Math.abs(w[2] - b.sohle - steht[i][2]));
            }
            if (!stuetze[i]) unterBoden = Math.max(unterBoden, boden.hoehe(w[0], w[1]) - (w[2] - b.sohle));
        }
        return fehl;
    }

    /** Abbildung Körper → Welt (16 Werte, Spalten; x vorn, y links, z oben); wie die Lagen in render.schwimmer. */
    public void lage(double[] aus, int o) {
        double fx = Math.sin(kurs), fy = Math.cos(kurs);
        aus[o] = fx; aus[o + 1] = fy; aus[o + 2] = 0; aus[o + 3] = 0;
        aus[o + 4] = -fy; aus[o + 5] = fx; aus[o + 6] = 0; aus[o + 7] = 0;
        aus[o + 8] = 0; aus[o + 9] = 0; aus[o + 10] = 1; aus[o + 11] = 0;
        aus[o + 12] = x; aus[o + 13] = y; aus[o + 14] = zBoden; aus[o + 15] = 1;
    }

    public void nachKoerper(double[] w, double[] aus) {
        double fx = Math.sin(kurs), fy = Math.cos(kurs), dx = w[0] - x, dy = w[1] - y;
        aus[0] = dx * fx + dy * fy;
        aus[1] = -dx * fy + dy * fx;
        aus[2] = w[2] - zBoden;
    }

    public void nachWelt(double[] p, double[] aus) {
        double fx = Math.sin(kurs), fy = Math.cos(kurs);
        aus[0] = x + p[0] * fx - p[1] * fy;
        aus[1] = y + p[0] * fy + p[1] * fx;
        aus[2] = zBoden + p[2];
    }

    /** Wo der Huf i nach tau Sekunden in der Mitte seiner Stütze stünde (Welt, auf dem Boden). */
    void neutral(int i, double tau, Boden boden, double[] aus) {
        double kv = kurs + gier * tau, km = kurs + 0.5 * gier * tau;
        double bx = x + v * tau * Math.sin(km), by = y + v * tau * Math.cos(km);
        Bein b = k.beine[i];
        double px = k.spitze[b.fessel][0] + mitte[i], py = k.spitze[b.fessel][1];
        double fx = Math.sin(kv), fy = Math.cos(kv);
        aus[0] = bx + px * fx - py * fy;
        aus[1] = by + px * fy + py * fx;
        aus[2] = boden.hoehe(aus[0], aus[1]);
    }

    // ------------------------------------------------------------------ Beinlösung

    /** Vorderbein i: Ziel der Hufspitze t (Körper), Fessel geklappt um af, Vorderfußwurzel gebeugt um g (rad). */
    void vorn(int i, double[] t, double af, double g) {
        Bein b = k.beine[i];
        double sx = s.h[3 * b.glied1], sy = s.h[3 * b.glied1 + 1], sz = s.h[3 * b.glied1 + 2];
        double kipp = kippen(i, t, sy, sz);
        double tz = sz - (sz - t[2]) / Math.cos(kipp);
        double wf = rw[i][3] - af;
        double fx = t[0] - rl[i][3] * Math.cos(wf), fz = tz - rl[i][3] * Math.sin(wf);
        double d0 = rw[i][2] - rw[i][1];                                     // Röhre gegen Unterarm in Ruhe
        double cx = rl[i][1] + rl[i][2] * Math.cos(d0 - g), cy = rl[i][2] * Math.sin(d0 - g);
        double lc = Math.hypot(cx, cy), eps = Math.atan2(cy, cx), l1 = rl[i][0];
        double dx = fx - sx, dz = fz - sz, d = Math.hypot(dx, dz);
        d = Math.max(Math.abs(l1 - lc) * 1.0001 + 1e-9, Math.min((l1 + lc) * 0.9999, d));
        double aw = Math.acos(Math.max(-1, Math.min(1, (l1 * l1 + d * d - lc * lc) / (2 * l1 * d))));
        double w1 = Math.atan2(dz, dx) + ellbogen[i] * aw;
        double ex = sx + l1 * Math.cos(w1), ez = sz + l1 * Math.sin(w1);
        double wc = Math.atan2(fz - ez, fx - ex), w2 = wc - eps, wr = w2 + d0 - g;
        double kx = ex + rl[i][1] * Math.cos(w2), kz = ez + rl[i][1] * Math.sin(w2);
        double gx = kx + rl[i][2] * Math.cos(wr), gz = kz + rl[i][2] * Math.sin(wr);
        double ey = sy + ry[i][0], ky = ey + ry[i][1], gy = ky + ry[i][2];
        kette(b, i, kipp, new double[][] {{sx, sy, sz}, {ex, ey, ez}, {kx, ky, kz}, {gx, gy, gz},
                {gx + rl[i][3] * Math.cos(wf), gy + ry[i][3], gz + rl[i][3] * Math.sin(wf)}});
    }

    /** Kippen des Beins um die Längsachse durch das obere Gelenk, damit der Huf seitlich trifft (Kurven) [G]. */
    private double kippen(int i, double[] t, double sy, double sz) {
        double y0 = sy + ry[i][0] + ry[i][1] + ry[i][2] + ry[i][3];
        return Math.atan2(t[1] - y0, Math.max(0.3, sz - t[2]));
    }

    /** Setzt die vier Glieder eines Beins aus den fünf Punkten (oberes Gelenk … Hufspitze), gekippt um kipp um die x-Achse durch den ersten. */
    private void kette(Bein b, int i, double kipp, double[][] p) {
        double c = Math.cos(kipp), sn = Math.sin(kipp), sy = p[0][1], sz = p[0][2];
        for (double[] q : p) {
            double y = q[1] - sy, z = q[2] - sz;
            q[1] = sy + y * c - z * sn;
            q[2] = sz + y * sn + z * c;
        }
        int[] g = {b.glied1, b.glied2, b.roehre, b.fessel};
        for (int j = 0; j < 4; j++)
            s.setze(g[j], p[j][0], p[j][1], p[j][2], new double[] {p[j + 1][0] - p[j][0], p[j + 1][1] - p[j][1], p[j + 1][2] - p[j][2]}, null);
    }

    /** Hinterbein i: Reziprokapparat, ein Winkel θ für Oberschenkel und Röhre. */
    void hinten(int i, double[] t, double af) {
        Bein b = k.beine[i];
        double sx = s.h[3 * b.glied1], sy = s.h[3 * b.glied1 + 1], sz = s.h[3 * b.glied1 + 2];
        double kipp = kippen(i, t, sy, sz);
        double tz = sz - (sz - t[2]) / Math.cos(kipp);
        double wf = rw[i][3] - af;
        double fx = t[0] - rl[i][3] * Math.cos(wf), fz = tz - rl[i][3] * Math.sin(wf);
        double best = Double.NaN, bestAbst = Double.MAX_VALUE, minG = Double.MAX_VALUE, minT = 0;
        double vorher = theta[i], gPrev = Double.NaN, tPrev = 0;
        for (int n = 0; n <= 240; n++) {
            double th = -1.2 + 0.01 * n;
            double gv = hintenG(i, th, sx, sz, fx, fz);
            if (Math.abs(gv) < minG) { minG = Math.abs(gv); minT = th; }
            if (gv == 0) { if (Math.abs(th - vorher) < bestAbst) { bestAbst = Math.abs(th - vorher); best = th; } }
            else if (n > 0 && gPrev != 0 && Math.signum(gv) != Math.signum(gPrev)) {
                double lo = tPrev, hi = th, glo = gPrev;
                for (int it = 0; it < 50; it++) {
                    double mid = 0.5 * (lo + hi), gm = hintenG(i, mid, sx, sz, fx, fz);
                    if (Math.signum(gm) == Math.signum(glo)) { lo = mid; glo = gm; } else hi = mid;
                }
                double r = 0.5 * (lo + hi);
                if (Math.abs(r - vorher) < bestAbst) { bestAbst = Math.abs(r - vorher); best = r; }
            }
            gPrev = gv;
            tPrev = th;
        }
        double th = Double.isNaN(best) ? minT : best;
        theta[i] = th;
        double w1 = rw[i][0] + th, wr = rw[i][2] + th;
        double kx = sx + rl[i][0] * Math.cos(w1), kz = sz + rl[i][0] * Math.sin(w1);
        double hx = fx - rl[i][2] * Math.cos(wr), hz = fz - rl[i][2] * Math.sin(wr);
        double w2 = Math.atan2(hz - kz, hx - kx);
        hx = kx + rl[i][1] * Math.cos(w2);
        hz = kz + rl[i][1] * Math.sin(w2);
        double gx = hx + rl[i][2] * Math.cos(wr), gz = hz + rl[i][2] * Math.sin(wr);
        double ky = sy + ry[i][0], hy = ky + ry[i][1], gy = hy + ry[i][2];
        kette(b, i, kipp, new double[][] {{sx, sy, sz}, {kx, ky, kz}, {hx, hy, hz}, {gx, gy, gz},
                {gx + rl[i][3] * Math.cos(wf), gy + ry[i][3], gz + rl[i][3] * Math.sin(wf)}});
    }

    private double hintenG(int i, double th, double sx, double sz, double fx, double fz) {
        double w1 = rw[i][0] + th, wr = rw[i][2] + th;
        double kx = sx + rl[i][0] * Math.cos(w1), kz = sz + rl[i][0] * Math.sin(w1);
        double hx = fx - rl[i][2] * Math.cos(wr), hz = fz - rl[i][2] * Math.sin(wr);
        return Math.hypot(hx - kx, hz - kz) - rl[i][1];
    }

    private void ohren() {
        for (String o : new String[] {"ear.l", "ear.r"}) {
            int b = k.suche(o);
            if (b < 0) continue;
            double t = zeit * 0.35 + (o.endsWith("l") ? 0 : 3.7) + (startwert % 97) * 0.13;
            double w = Math.toRadians(14) * (0.6 * Math.sin(t) + 0.4 * Math.sin(2.3 * t + 1.0));
            s.lokal(b, 0, 0, 1, o.endsWith("l") ? w : -w);
        }
    }

    static double frac(double a) { return a - Math.floor(a); }

    /** Bahn ohne Ruck (Hogan): 10 s³ − 15 s⁴ + 6 s⁵. */
    static double minRuck(double s) { return s * s * s * (10 - 15 * s + 6 * s * s); }
}
