package com.dan.lauf;

import com.dan.core.szene.Tonereignisse;
import com.dan.core.szene.Uferband;

import java.util.ArrayList;
import java.util.List;

/**
 * Der Ton am Ufer (seit S10d, Seegang Werkbuch 122, SF204 A): an einigen Stellen der Wasserlinie nah am Auge fragt er je
 * Bild das Uferband ({@link Uferband#land}, dasselbe Ereignismodell wie das Bild), ob eine Zunge die Stelle knapp über dem
 * Ruhewasser bedeckt. Läuft eine an, meldet er ein Ereignis für den Ton ({@link Tonereignisse}): auf flachem Ufer
 * Schwappen (mit Rücklauf; die Auflaufhöhe aus der Hülle der Zungen), an steiler Böschung (tan β ab {@link #STEIL}) ein
 * Klatschen und, wenn sie abgelaufen ist, ein Glucksen. Nur bei Zeitraffer bis {@link #RAFFER_MAX} (sonst wäre es ein
 * Prasseln); ohne Feld des Uferbands still.
 * <ul>
 * <li><b>Stellen</b> [G]: bis {@link #STELLEN} Zellen des Felds im Umkreis {@link #UMKREIS} m, deren Sperre höchstens
 * {@link #SAUM} m (an steilen Ufern 1,5 Zellen mal tan β) über η₀ liegt (die Zone des Auflaufs) und die Hs haben, die nächsten zuerst, mindestens {@link #ABSTAND}
 * m auseinander; neu gewählt mit einem neuen Feld oder wenn das Auge {@link #NEU_WEG} m weiter ist.</li>
 * <li><b>Folge</b>: höchstens ein Ereignis je {@link #PAUSE} s (Ereignisklang spielt je Takt die lautesten acht).</li>
 * </ul>
 */
public final class Uferton {
    public static final String VERSION = "0.1";
    public static final double UMKREIS = 60, SAUM = 0.5, ABSTAND = 8, NEU_WEG = 5, STEIL = 0.15, PAUSE = 0.12, RAFFER_MAX = 1.5;
    public static final double HOEHE_PROBE = 0.02, WASSER_MIN = 0.002;
    public static final int STELLEN = 8;

    private Uferband.Feld feld;
    private double augeO = Double.NaN, augeN = Double.NaN, letzte = -1e30, tVor = Double.NaN;
    private final List<double[]> stellen = new ArrayList<>();   // je Stelle: Ost, Nord (UTM), tan β, nass (0/1), seit (s)
    /** Zähler für Prüfungen. */
    public volatile int schwappen, klatschen, glucksen, gewaehlt;

    /** Die Stellen zum Feld und Auge (für Prüfungen). */
    public synchronized List<double[]> stellen() { return new ArrayList<>(stellen); }

    /**
     * Je Bild: Feld des Uferbands, Auge (UTM), Szenenzeit t (s, wie das Bild), Zeitraffer, Wind U₁₀ {Ost, Nord}; meldet in te.
     */
    public synchronized void bild(Uferband.Feld f, double ost, double nord, double t, double zeitraffer, double[] wind, Tonereignisse te) {
        if (f == null || te == null) { stellen.clear(); feld = null; return; }
        if (f != feld || !(Math.hypot(ost - augeO, nord - augeN) <= NEU_WEG)) waehle(f, ost, nord);
        double dt = t - tVor;
        tVor = t;
        if (Math.abs(zeitraffer) > RAFFER_MAX || !(dt > 0) || dt > 1) return;     // gerafft, angehalten, rückwärts, gesprungen
        Uferband.Kopf k = f.kopf(ost, nord, t, wind != null ? wind[0] : 0, wind != null ? wind[1] : 0);
        for (double[] s : stellen) {
            double qO = s[0] - ost, qN = s[1] - nord;
            double[] o = Uferband.feld(k, qO, qN);
            if (o == null) continue;
            double[] l = Uferband.land(k, qO, qN, o[0] + HOEHE_PROBE);
            boolean nass = l != null && l[0] > WASSER_MIN;
            if (nass && s[3] < 0.5) {
                s[3] = 1;
                s[4] = t;
                if (t - letzte < PAUSE) continue;
                letzte = t;
                double tb = s[2], r = Math.max(0.03, Math.min(1.5, (l != null ? l[6] : 0) * tb));
                if (tb >= STEIL) {
                    te.melde(Tonereignisse.KLATSCHEN, s[0], s[1], o[0], Math.min(1, o[3] / 0.6), t);
                    klatschen++;
                } else {
                    te.melde(Tonereignisse.SCHWAPPEN, s[0], s[1], o[0], Math.min(1, r / Tonereignisse.SCHWAPP_HOEHE), t);
                    schwappen++;
                }
            } else if (!nass && s[3] > 0.5) {
                s[3] = 0;
                if (s[2] >= STEIL && t - s[4] > 0.4 && t - letzte >= PAUSE) {
                    letzte = t;
                    te.melde(Tonereignisse.GLUCKSEN, s[0], s[1], o[0], Math.min(1, o[3] / 0.6), t);
                    glucksen++;
                }
            }
        }
    }

    private void waehle(Uferband.Feld f, double ost, double nord) {
        feld = f;
        augeO = ost;
        augeN = nord;
        stellen.clear();
        int n = f.n, w = Uferband.WERTE;
        int r = (int) Math.ceil(UMKREIS / f.dx);
        int ci = (int) Math.floor((ost - f.x0) / f.dx), cj = (int) Math.floor((nord - f.y0) / f.dx);
        List<double[]> kand = new ArrayList<>();
        for (int j = Math.max(0, cj - r); j <= Math.min(n - 1, cj + r); j++)
            for (int i = Math.max(0, ci - r); i <= Math.min(n - 1, ci + r); i++) {
                int o = w * (i + n * j);
                float eta0 = f.zellen[o], sperre = f.zellen[o + 1], tb = f.zellen[o + 2], hs = f.zellen[o + 3];
                // die Zone des Auflaufs: bis SAUM über η₀, an steilen Ufern die ersten anderthalb Zellen an Land
                if (!(tb > 0) || !(hs > 0.02) || !(sperre > eta0) || sperre - eta0 > Math.max(SAUM, 1.5 * f.dx * tb)) continue;
                double x = f.x0 + (i + 0.5) * f.dx, y = f.y0 + (j + 0.5) * f.dx, d = Math.hypot(x - ost, y - nord);
                if (d > UMKREIS) continue;
                kand.add(new double[] {x, y, tb, 0, -1e30, d});
            }
        kand.sort((a, b) -> Double.compare(a[5], b[5]));
        for (double[] c : kand) {
            boolean frei = true;
            for (double[] s : stellen) frei &= Math.hypot(s[0] - c[0], s[1] - c[1]) >= ABSTAND;
            if (!frei) continue;
            stellen.add(c);
            if (stellen.size() >= STELLEN) break;
        }
        gewaehlt++;
    }
}
