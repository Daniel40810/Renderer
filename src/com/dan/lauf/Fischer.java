package com.dan.lauf;

import com.dan.physics.auftrieb.Koerper;

/**
 * Seit T1 (Werkbuch HalligHooge 189, F307 B, F309 A): der Schiffer eines Fischkutters, der draußen fischt. Er schleppt bei
 * Tag ({@link #beginn} bis {@link #ende}, UTC) mit {@link #fahrt} m/s auf einem geschlossenen Weg (Rundkurs in der Rinne) und
 * liegt sonst vor Anker (wie die Szene ihn festmacht). Bei Wind über {@link #WIND_MAX} m/s fischt er nicht [G].
 * <p>
 * Wo er auf dem Weg ist, sagt die Uhr: {@code s = fahrt · (Zeit des Tags − beginn)}, umlaufend. In der Zeit der Szene steuert
 * er dem Weg nach (ein Punkt {@link #VORAUS} m voraus, wie der Lotse), im Zeitraffer steht er, wo die Uhr ihn hat. Wechselt
 * der Zustand (Ausfahrt, Einholen), setzt ihn die Flotte neu: an den Ort auf dem Weg oder an den Anker [G] – die Fahrt
 * dazwischen gibt es nicht.
 */
final class Fischer {
    /** Wind, über dem er nicht fischt (m/s) [G]; Abstand des Punkts voraus (m, mindestens) [G]. */
    static final double WIND_MAX = 14, VORAUS = 80;

    final double[][] weg;
    final double[] s;
    final double laenge;
    /** Beginn und Ende des Fischens (s des Tags, UTC) und die Fahrt beim Schleppen (m/s). */
    final double beginn, ende, fahrt;
    /** Zustand: fischt er gerade (sonst vor Anker)? Wie zuletzt gesetzt. */
    volatile boolean fischt;
    /** Hebel bei der Fahrt [G], nachgeführt. */
    double hebel = 0.1;
    private double tVor = Double.NaN;

    Fischer(double[][] weg, double beginn, double ende, double fahrt) {
        this.weg = weg;
        this.beginn = beginn;
        this.ende = ende;
        this.fahrt = fahrt;
        s = new double[weg.length + 1];
        for (int i = 1; i <= weg.length; i++) {
            double[] a = weg[i - 1], b = weg[i % weg.length];
            s[i] = s[i - 1] + Math.hypot(b[0] - a[0], b[1] - a[1]);
        }
        laenge = s[weg.length];
    }

    /** Soll er zur Zeit ms (seit 1970, UTC; NaN: ohne Uhr) bei Wind w (m/s) fischen? */
    boolean sollFischen(double ms, double wind) {
        if (Double.isNaN(ms)) return false;
        double tag = tag(ms);
        return tag >= beginn && tag < ende && wind < WIND_MAX;
    }

    static double tag(double ms) { return ((ms / 1000) % 86400 + 86400) % 86400; }

    /** Ort auf dem Weg zur Zeit ms nach der Uhr (m ab dem ersten Punkt). */
    double sPlan(double ms) { return ((tag(ms) - beginn) * fahrt % laenge + laenge) % laenge; }

    /** Ort und Kurs (Ost, Nord, Grad von Nord) bei sw (m, umlaufend). */
    double[] punkt(double sw) {
        double u = (sw % laenge + laenge) % laenge;
        int i = 1;
        while (i < weg.length && s[i] < u) i++;
        double[] a = weg[i - 1], b = weg[i % weg.length];
        double l = s[i] - s[i - 1], f = l > 0 ? (u - s[i - 1]) / l : 0;
        double kurs = (Math.toDegrees(Math.atan2(b[0] - a[0], b[1] - a[1])) + 360) % 360;
        return new double[] {a[0] + f * (b[0] - a[0]), a[1] + f * (b[1] - a[1]), kurs};
    }

    /** Der Ort auf dem Weg nächst (x, y) (m ab dem ersten Punkt). */
    double sIst(double x, double y) {
        double best = Double.POSITIVE_INFINITY, sb = 0;
        for (int i = 1; i <= weg.length; i++) {
            double[] a = weg[i - 1], b = weg[i % weg.length];
            double sx = b[0] - a[0], sy = b[1] - a[1], l2 = sx * sx + sy * sy;
            double u = l2 > 0 ? Math.max(0, Math.min(1, ((x - a[0]) * sx + (y - a[1]) * sy) / l2)) : 0;
            double qx = a[0] + u * sx - x, qy = a[1] + u * sy - y, d = qx * qx + qy * qy;
            if (d < best) { best = d; sb = s[i - 1] + u * Math.sqrt(l2); }
        }
        return sb;
    }

    /** Ruder und Hebel für einen Schritt der Szene zur Zeit ts (s): dem Weg nach, mit der Fahrt des Schleppens. */
    void steuere(Koerper k, double ts) {
        double[] o = k.lage(), v = k.geschwindigkeit();
        double f = Math.hypot(v[0], v[1]);
        double L = k.form.kasten()[1];
        double[] z = punkt(sIst(o[0], o[1]) + Math.max(VORAUS, 6 * L));
        k.steuern(z[0], z[1]);
        k.ruder = Math.max(-1, Math.min(1, k.ruder + 6 * k.drehgeschwindigkeit()[2]));   // Gierdämpfung wie der Lotse [G]
        double dt = Double.isNaN(tVor) ? 0 : Math.max(0, Math.min(1, ts - tVor));
        tVor = ts;
        hebel = Math.max(0, Math.min(1, hebel + 0.05 * (fahrt - f) * dt));                 // langsam nachgeführt [G]
        k.hebel = Math.max(-0.3, Math.min(1, hebel + 0.6 * (fahrt - f)));
    }

    /** Neu beginnen (nach dem Setzen): der Hebel aus der Fahrt. */
    void neu(double hebelFahrt) { hebel = hebelFahrt; tVor = Double.NaN; }
}
