package com.dan.physics.boussinesq;

import java.util.Random;

/**
 * Der einlaufende Seegang am Rand des Lösers (Wellenstudio WS2, Werkbuch Wellenstudio 1): ein Spektrum nach JONSWAP mit
 * Richtungsverteilung cos^(2s), zerlegt in Einzelwellen mit Zufallsphasen. Die Wellenzahl jeder Einzelwelle folgt der
 * Dispersion des Modells (Madsen und Sørensen 1992, B = 1/15) bei der Tiefe der Erzeugungszone, damit die Wellen ohne
 * Umformung in den Löser laufen. Bei periodischem Rand in y liegen die Wellenzahlen k_y auf dem Gitter 2π m / L_y.
 * <p>
 * Lineare Theorie: η = Σ a cos(k·x − ω t + φ), Fluss P = Σ (ω/k) cos θ · a cos(…), Q = Σ (ω/k) sin θ · a cos(…).
 */
public final class Wellenfeld {
    public static final double G = 9.81, B = 1.0 / 15.0;

    /** Je Einzelwelle: Amplitude (m), ω (rad/s), kx, ky (rad/m), Phase. */
    public final double[] a, omega, kx, ky, phi;
    public final int n;
    public final double hs, tp, richtung, tiefe;

    private Wellenfeld(int n, double hs, double tp, double richtung, double tiefe) {
        this.n = n;
        this.hs = hs;
        this.tp = tp;
        this.richtung = richtung;
        this.tiefe = tiefe;
        a = new double[n];
        omega = new double[n];
        kx = new double[n];
        ky = new double[n];
        phi = new double[n];
    }

    /** Wellenzahl k zu ω in der Dispersion des Modells: ω² = g k² d (1 + B (kd)²) / (1 + (B + 1/3)(kd)²). */
    public static double wellenzahl(double omega, double d) {
        double k = omega / Math.sqrt(G * d);                              // flach als Anfang
        for (int i = 0; i < 50; i++) {
            double kd = k * d, z = 1 + B * kd * kd, nn = 1 + (B + 1.0 / 3) * kd * kd;
            double f = G * k * k * d * z / nn - omega * omega;
            double dz = 2 * B * kd * d, dn = 2 * (B + 1.0 / 3) * kd * d;
            double df = G * d * (2 * k * z / nn + k * k * (dz * nn - z * dn) / (nn * nn));
            double k2 = k - f / df;
            if (!(k2 > 0)) k2 = 0.5 * k;
            if (Math.abs(k2 - k) < 1e-12 * k) return k2;
            k = k2;
        }
        return k;
    }

    /**
     * Wellenzahl k zu ω im Modell mit begrenzter Tiefe in der Dispersion (seit WS3p, {@code Loeser.dispTiefe}): Die Glieder
     * der Dispersion rechnen mit d_e = min(d, de), der hydrostatische Teil mit d, also ω² = g k² (d + B d_e³ k²) / (1 + (B +
     * 1/3) k² d_e²). Für de ≥ d die Dispersion von Madsen und Sørensen; de ≤ 0 ohne Grenze.
     */
    public static double wellenzahl(double omega, double d, double de) {
        if (de <= 0 || de >= d) return wellenzahl(omega, d);
        double lo = 0, hi = omega / Math.sqrt(G * d);
        while (wGleichung(hi, omega, d, de) < 0) hi *= 2;
        for (int i = 0; i < 100; i++) {
            double m = 0.5 * (lo + hi);
            if (wGleichung(m, omega, d, de) < 0) lo = m; else hi = m;
        }
        return 0.5 * (lo + hi);
    }

    private static double wGleichung(double k, double omega, double d, double de) {
        return G * k * k * (d + B * de * de * de * k * k) / (1 + (B + 1.0 / 3) * k * k * de * de) - omega * omega;
    }

    /** Phasengeschwindigkeit des Modells bei der Tiefe d für die Wellenzahl k. */
    public static double phase(double k, double d) {
        double kd = k * d;
        return Math.sqrt(G * d * (1 + B * kd * kd) / (1 + (B + 1.0 / 3) * kd * kd));
    }

    /**
     * Ein Spektrum nach JONSWAP (γ = 3,3).
     *
     * @param hs       signifikante Wellenhöhe (m)
     * @param tp       Peakperiode (s)
     * @param richtung Richtung, in die die Wellen laufen, als Winkel zur x-Achse (Grad; 0 = in +x)
     * @param s        Spreizung cos^(2s) (≈ 5 Windsee, 25 Dünung); 0 = eine Richtung
     * @param tiefe    Tiefe der Erzeugungszone (m)
     * @param ly       Breite des Gebiets in y bei periodischem Rand (m), sonst 0
     * @param nf       Frequenzen, nd Richtungen
     */
    public static Wellenfeld jonswap(double hs, double tp, double richtung, double s, double tiefe, double ly, int nf, int nd, long samen) {
        return jonswap(hs, tp, richtung, s, tiefe, ly, nf, nd, samen, 0);
    }

    /** Wie oben, die Wellenzahlen in der Dispersion mit begrenzter Tiefe {@code dispTiefe} (m; 0 ohne; seit WS3p). */
    public static Wellenfeld jonswap(double hs, double tp, double richtung, double s, double tiefe, double ly, int nf, int nd, long samen,
                                     double dispTiefe) {
        Random r = new Random(samen);
        double fp = 1 / tp, f0 = 0.65 * fp, f1 = 2.6 * fp, df = (f1 - f0) / nf;
        // Brechgrenze: in der Erzeugungszone höchstens 0,55 der Tiefe [G] – sonst bricht schon der Rand
        double hsEff = Math.min(hs, 0.55 * tiefe);
        double[] sf = new double[nf];
        double m0 = 0;
        for (int i = 0; i < nf; i++) {
            double f = f0 + (i + 0.5) * df, sig = f <= fp ? 0.07 : 0.09;
            double rr = Math.exp(-(f - fp) * (f - fp) / (2 * sig * sig * fp * fp));
            sf[i] = Math.pow(f, -5) * Math.exp(-1.25 * Math.pow(fp / f, 4)) * Math.pow(3.3, rr);
            m0 += sf[i] * df;
        }
        double skal = (hsEff / 4) * (hsEff / 4) / m0;
        int nr = s <= 0 ? 1 : nd;
        double[] dw = new double[nr], th = new double[nr];
        double summe = 0;
        double breite = s <= 0 ? 0 : Math.min(Math.PI / 2, 2.5 / Math.sqrt(s + 1));   // ±2,5 σ der Verteilung [G]
        for (int j = 0; j < nr; j++) {
            th[j] = nr == 1 ? 0 : -breite + (j + 0.5) * 2 * breite / nr;
            dw[j] = nr == 1 ? 1 : Math.pow(Math.cos(th[j] / 2), 2 * s);
            summe += dw[j];
        }
        Wellenfeld w = new Wellenfeld(nf * nr, hs, tp, richtung, tiefe);
        double r0 = Math.toRadians(richtung);
        int k = 0;
        for (int i = 0; i < nf; i++) {
            double f = f0 + (i + 0.5) * df + (r.nextDouble() - 0.5) * 0.6 * df;   // leicht verstreut gegen Wiederkehr
            double om = 2 * Math.PI * f, kk = wellenzahl(om, tiefe, dispTiefe);
            for (int j = 0; j < nr; j++) {
                double var = sf[i] * skal * df * dw[j] / summe;
                double t = r0 + th[j];
                double kxx = kk * Math.cos(t), kyy = kk * Math.sin(t);
                if (ly > 0) {                                              // periodisch: k_y auf dem Gitter
                    double dk = 2 * Math.PI / ly;
                    kyy = Math.round(kyy / dk) * dk;
                    if (Math.abs(kyy) >= kk) kyy = Math.signum(kyy) * Math.floor(kk / dk - 1e-9) * dk;
                    kxx = Math.sqrt(Math.max(0, kk * kk - kyy * kyy));
                }
                w.a[k] = Math.sqrt(2 * var);
                w.omega[k] = om;
                w.kx[k] = kxx;
                w.ky[k] = kyy;
                w.phi[k] = 2 * Math.PI * r.nextDouble();
                k++;
            }
        }
        return w;
    }

    /** Eine einzelne Welle (für Prüfungen). */
    public static Wellenfeld einzeln(double hoehe, double periode, double richtung, double tiefe) {
        Wellenfeld w = new Wellenfeld(1, hoehe, periode, richtung, tiefe);
        double om = 2 * Math.PI / periode, kk = wellenzahl(om, tiefe), t = Math.toRadians(richtung);
        w.a[0] = hoehe / 2;
        w.omega[0] = om;
        w.kx[0] = kk * Math.cos(t);
        w.ky[0] = kk * Math.sin(t);
        return w;
    }

    /**
     * Ziel der Erzeugungszone am Ort (x, y) zur Zeit t: η, U, V (U, V: die Größen des Lösers, P und Q mit dem Anteil der
     * Dispersion, U = P − (B + 1/3) d² P_xx). Die Amplituden steigen über {@code anlauf} s weich an.
     */
    public void ziel(double x, double y, double t, double d, double anlauf, double[] aus) {
        double e = 0, u = 0, v = 0, ramp = anlauf > 0 ? Math.tanh(t / anlauf) : 1;
        double c1 = (B + 1.0 / 3) * d * d;
        for (int i = 0; i < n; i++) {
            double kk = Math.hypot(kx[i], ky[i]);
            double c = Math.cos(kx[i] * x + ky[i] * y - omega[i] * t + phi[i]) * a[i] * ramp;
            double q = omega[i] / kk * c;
            e += c;
            u += q * kx[i] / kk * (1 + c1 * kx[i] * kx[i]);
            v += q * ky[i] / kk * (1 + c1 * ky[i] * ky[i]);
        }
        aus[0] = e;
        aus[1] = u;
        aus[2] = v;
    }

    /** Für die Karte: je Einzelwelle (a, ω, kx, ky) und (φ, 0, 0, 0) als float. */
    public float[] alsFloats() {
        float[] f = new float[8 * n];
        for (int i = 0; i < n; i++) {
            f[8 * i] = (float) a[i];
            f[8 * i + 1] = (float) omega[i];
            f[8 * i + 2] = (float) kx[i];
            f[8 * i + 3] = (float) ky[i];
            f[8 * i + 4] = (float) phi[i];
        }
        return f;
    }
}
