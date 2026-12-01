package com.dan.lauf;

import java.time.Instant;
import java.util.function.Supplier;

/**
 * Seit HalligHooge FG3 (Werkbuch 196, F337 A): bis wann ein Ort im Watt trocken bleibt. Aus der Quelle des Szenarios die
 * Reihe des Wasserstands in der Zelle am Ort (wie die {@link Pegelreihe}, über {@code Bild.Quelle.standZelle}: je Stand
 * drei Werte), gelesen in einem eigenen Faden; die Bildschleife fragt nur das Ergebnis.
 * <ul>
 * <li><b>Trocken bis:</b> die erste Zeit nach jetzt, zu der die Zelle nass ist und ihr Wasserstand {@link #NASS} m über
 * dem Boden am Ort liegt; zwischen zwei nassen Ständen linear. Genauer als der Abstand der Stände (im Archiv 5 min) ist
 * das nicht.</li>
 * <li><b>Neu gelesen</b> wird, wenn der Ort um mehr als {@link #UMZUG} m gewandert ist [G] oder die Quelle gewechselt hat.</li>
 * </ul>
 * {@link #frage} und {@link #bis} aus der Bildschleife; ein Faden liest.
 */
public final class Tideort {
    /** Ab dieser Tiefe über dem Boden gilt der Ort als nass (m): wie die Bühne das Wasser am Ort zählt. */
    public static final double NASS = 0.05;
    /** Wandert der Ort weiter (m), wird neu gelesen [G]: Das feinste Gitter der Strömung hat 20 m. */
    public static final double UMZUG = 20;

    private final Supplier<Bild.Quelle> quelle;
    private final Supplier<Instant> start;
    private volatile Object[] reihe;            // {Quelle, Ost, Nord, t[], eta[], nass[]}
    private volatile boolean liest;
    /** Zahl der gelesenen Reihen und die Dauer der letzten (ms); der letzte Fehler (null: keiner). */
    public volatile int gelesen;
    public volatile double ms;
    public volatile String fehler;

    public Tideort(Supplier<Bild.Quelle> quelle, Supplier<Instant> start) {
        this.quelle = quelle;
        this.start = start;
    }

    /** Sorgt dafür, dass die Reihe für den Ort gelesen wird (wenn sie fehlt oder der Ort gewandert ist). */
    public void frage(double ost, double nord) {
        Bild.Quelle q = quelle.get();
        if (q == null || liest) return;
        Object[] r = reihe;
        if (r != null && r[0] == q && Math.hypot((double) r[1] - ost, (double) r[2] - nord) <= UMZUG) return;
        liest = true;
        Thread t = new Thread(() -> {
            long n0 = System.nanoTime();
            try {
                Pegelreihe p = Pegelreihe.aus(q, start.get(), null, "Ort", ost, nord, 0);
                reihe = new Object[] {q, ost, nord, p.zeiten(), p.pegel(), p.nassAlle()};
                fehler = null;
            } catch (RuntimeException e) {
                reihe = new Object[] {q, ost, nord, new double[0], new double[0], new boolean[0]};
                fehler = String.valueOf(e.getMessage());
            }
            ms = (System.nanoTime() - n0) / 1e6;
            gelesen++;
            liest = false;
        }, "Tideort");
        t.setDaemon(true);
        t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
        t.start();
    }

    /** Liegt eine Reihe für einen Ort näher als {@link #UMZUG} m vor? */
    public boolean bereit(double ost, double nord) {
        Object[] r = reihe;
        return r != null && r[0] == quelle.get() && Math.hypot((double) r[1] - ost, (double) r[2] - nord) <= UMZUG;
    }

    /**
     * Bis wann der Ort trocken bleibt (s seit dem Start der Quelle): wie {@link #trockenBis} aus der gelesenen Reihe; NaN,
     * solange keine für diesen Ort vorliegt.
     */
    public double bis(double ost, double nord, double ts, double boden) {
        Object[] r = reihe;
        if (r == null || r[0] != quelle.get() || Math.hypot((double) r[1] - ost, (double) r[2] - nord) > UMZUG) return Double.NaN;
        return trockenBis((double[]) r[3], (double[]) r[4], (boolean[]) r[5], ts, boden);
    }

    /**
     * Die erste Zeit nach ts, zu der das Wasser {@link #NASS} m über dem Boden steht. NaN: Der Ort ist jetzt nass oder die
     * Reihe deckt ts nicht; +∞: bis zum Ende der Reihe bleibt er trocken.
     *
     * @param t     Zeiten der Stände (s, steigend)
     * @param eta   Wasserstand der Zelle je Stand (m NHN)
     * @param nass  ob die Zelle je Stand nass ist
     * @param boden Boden am Ort (m NHN)
     */
    public static double trockenBis(double[] t, double[] eta, boolean[] nass, double ts, double boden) {
        int n = Math.min(t.length, Math.min(eta.length, nass.length));
        if (n == 0 || ts < t[0] || ts > t[n - 1]) return Double.NaN;
        double grenze = boden + NASS;
        int i0 = 0;
        while (i0 + 1 < n && t[i0 + 1] <= ts) i0++;
        // jetzt: zwischen den Ständen i0 und i0 + 1
        double jetzt = Double.NaN;
        if (nass[i0] && (i0 + 1 >= n || nass[i0 + 1])) {
            double w = i0 + 1 < n ? (ts - t[i0]) / (t[i0 + 1] - t[i0]) : 0;
            jetzt = i0 + 1 < n ? eta[i0] + w * (eta[i0 + 1] - eta[i0]) : eta[i0];
        }
        if (jetzt >= grenze) return Double.NaN;
        for (int i = i0 + 1; i < n; i++) {
            if (!nass[i] || !(eta[i] >= grenze)) continue;
            double zeit = t[i];
            if (nass[i - 1] && eta[i - 1] < grenze) zeit = t[i - 1] + (grenze - eta[i - 1]) / (eta[i] - eta[i - 1]) * (t[i] - t[i - 1]);
            return Math.max(ts, zeit);
        }
        return Double.POSITIVE_INFINITY;
    }
}
