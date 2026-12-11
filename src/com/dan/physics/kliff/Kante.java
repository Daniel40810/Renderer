package com.dan.physics.kliff;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Die Kante des Kliffs je Meter Nord (seit Sylt 2 U8a; wie Sylt v1.0 {@code sylt.scene.Kante}): Nord, Ost und Höhe des
 * Fußes, Ost und Höhe der Kante, Höhe der Wand, aus {@code kante.csv} der Aufbereitung (UTM 32, m NHN). Die Zeilen laufen
 * von Nord nach Süd.
 * <p>
 * <b>Raum des Kliffs.</b> Die Physik rechnet wie v1.0 in einem örtlichen Raum: x = Ost − {@link #e0}, y = Höhe (m NHN),
 * z = {@link #n0} − Nord (nach Süden); {@code fracture} braucht y nach oben. e0 und n0 sind ganze Meter.
 */
public final class Kante {
    /** Je Zeile: Nord, Ost des Fußes, Höhe des Fußes, Ost der Kante, Höhe der Kante, Höhe der Wand (m). */
    public final double[] nord, fussE, hFuss, kanteE, hKante, wand;
    public final int n;
    /** Ursprung des örtlichen Raums (UTM, ganze Meter). */
    public final double e0, n0;

    public Kante(List<double[]> rows) {
        rows = new ArrayList<>(rows);
        rows.sort((a, b) -> Double.compare(b[0], a[0]));   // von Nord nach Süd
        n = rows.size();
        if (n == 0) throw new IllegalArgumentException("Kante: keine Zeilen");
        nord = new double[n]; fussE = new double[n]; hFuss = new double[n]; kanteE = new double[n]; hKante = new double[n]; wand = new double[n];
        double emin = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            double[] r = rows.get(i);
            nord[i] = r[0]; fussE[i] = r[1]; hFuss[i] = r[2]; kanteE[i] = r[3]; hKante[i] = r[4]; wand[i] = r[5];
            emin = Math.min(emin, Math.min(fussE[i], kanteE[i]));
        }
        e0 = Math.floor(emin) - 200;
        n0 = Math.ceil(nord[0]) + 100;
    }

    /** Liest {@code kante.csv} (nord;ost_fuss;h_fuss;ost_kante;h_kante;ost_kante20;h_kante20;wand). */
    public static Kante lies(File csv) throws IOException {
        List<double[]> rows = new ArrayList<>();
        for (String l : Files.readAllLines(csv.toPath())) {
            if (l.startsWith("#") || l.startsWith("nord") || l.isBlank()) continue;
            String[] p = l.split(";", -1);
            if (p.length < 8 || p[1].isEmpty() || p[3].isEmpty()) continue;
            double hk = Double.parseDouble(p[4]), hf = Double.parseDouble(p[2]);
            rows.add(new double[]{Double.parseDouble(p[0]), Double.parseDouble(p[1]), hf, Double.parseDouble(p[3]), hk,
                    p[7].isBlank() ? hk - hf : Double.parseDouble(p[7].trim())});
        }
        return new Kante(rows);
    }

    /** Index der nächsten Zeile zu z (örtlich), −1, wenn keine näher als 3 m liegt (die Kante hat Lücken). */
    public int row(double z) { return rowNear(z, 3); }

    /** Die nächste Zeile bis {@code maxM} Meter neben z, sonst −1. */
    public int rowNear(double z, double maxM) {
        double nn = n0 - z;
        int lo = 0, hi = n - 1;   // nord fällt
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (nord[mid] > nn) lo = mid + 1; else hi = mid;
        }
        int best = lo;
        if (lo > 0 && Math.abs(nord[lo - 1] - nn) < Math.abs(nord[lo] - nn)) best = lo - 1;
        return Math.abs(nord[best] - nn) <= maxM ? best : -1;
    }

    /** Örtlich: x des Fußes, x der Kante, z der Zeile i. */
    public double fussX(int i) { return fussE[i] - e0; }
    public double kanteX(int i) { return kanteE[i] - e0; }
    public double z(int i) { return n0 - nord[i]; }
    /** Örtlich aus UTM und zurück. */
    public double x(double ost) { return ost - e0; }
    public double zAus(double nordUtm) { return n0 - nordUtm; }
    public double ost(double x) { return x + e0; }
    public double nordAus(double z) { return n0 - z; }

    /** „Kante 3074 m (N 6 087 775 bis 6 091 722) · Wand bis 35,4 m“ */
    public String beschreibung() {
        double m = 0;
        for (double w : wand) m = Math.max(m, w);
        return String.format(Locale.GERMAN, "Kante %d m (N %,.0f bis %,.0f) · Wand bis %.1f m", n, nord[n - 1], nord[0], m);
    }
}
