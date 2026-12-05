package com.dan.lauf;

import com.dan.core.gitter.Gitter;
import com.dan.core.szene.Seegangsnetz;
import com.dan.core.szene.Seegangsoptik;
import com.dan.physics.waves.Windsee;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Die Windsee im Bild (Seegang Werkbuch 118, S10a, SF198 A, SF199 A): Szenen ohne Seegang im Archiv (live, „Ruhiger Tag“,
 * „Sturmflut“, Sediment) bekommen ihren Seegang aus Wind, Fetch und Tiefe ({@link Windsee}) – in den Netzen, die sonst
 * {@code waves.*} des Archivs tragen. Das Bild (Stufe 2 von render.water: lange Wellen mit Höhe, Schaumköpfe, Brecher an
 * den Kanten) liest sie wie den Seegang eines Archivs.
 * <ul>
 * <li><b>Netze:</b> je Gitter des Wassers in UTM ab {@link #ZELLE_VON} m Zellgröße eines, gröber gezogen auf mindestens
 * {@link #ZELLE_MIN} m [G] (G2 bleibt 200 m, G3 wird 40 m; G4 am Auge bleibt außen vor). Nass ist eine Zelle, wenn die
 * Hälfte ihrer Teile mindestens {@link #H_NASS} m Wasser hat [G]; ihre Tiefe ist das Mittel der nassen Teile.</li>
 * <li><b>Fetch über die Gitter:</b> das gröbste rechnet mit offener See am Rand, jedes feinere nimmt seinen Rand aus dem
 * nächstgröberen.</li>
 * <li><b>Wind:</b> der Wind des Bilds am Auge (Daten oder Regie, {@code Bild.windU/windV}) für das ganze Feld [G].</li>
 * <li><b>Zeit:</b> je Stand des Wassers ein Stand der Windsee; gerechnet wird im Hintergrund (ein Faden für alle Felder),
 * wenn ein neues Paar der Stände kommt oder der Wind um mehr als {@link #DREHUNG_GRAD}° dreht oder um mehr als
 * {@link #STAERKE_ANTEIL} seiner Stärke ändert [G]. Bis dahin gilt der vorige Stand. {@link #synchron} rechnet im Faden
 * des Bilds (für Filme: dieselbe Folge gibt dieselben Bilder).</li>
 * <li><b>Werte:</b> Hs, Tp, Richtung (woher wie {@code waves.dir}: die des Winds), mss, diss = Bedeckung ·
 * {@link Seegangsoptik#D_KAL} (so zeigt das Bild die Bedeckung W als Schaumköpfe).</li>
 * </ul>
 * Aus mit {@code -Dlauf.windsee=aus} ({@link #AN}); dann ist das Bild bitgleich wie vor S10a.
 */
public final class Windseefeld {
    public static final String VERSION = "0.1";
    /** Schalter: {@code -Dlauf.windsee=aus}. */
    public static volatile boolean AN = !"aus".equalsIgnoreCase(System.getProperty("lauf.windsee", "an"));
    /** Gitter des Wassers ab dieser Zellgröße (m) bekommen ein Netz [G]. */
    public static final double ZELLE_VON = 15;
    /** Kleinste Zelle eines Netzes (m) [G]. */
    public static final double ZELLE_MIN = 40;
    /** Mindesttiefe einer nassen Teilzelle (m) [G]. */
    public static final double H_NASS = 0.02;
    /** Durchgänge, die trockene Zellen am Ufer aus nassen Nachbarn füllen [G]. */
    public static final int FUELLEN = 2;
    public static final double DREHUNG_GRAD = 5, STAERKE_ANTEIL = 0.1;

    private static final ExecutorService FADEN = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Windsee");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    /** Ein Netz und woraus es entsteht. */
    private static final class Teil {
        final int quelle;        // Index im Gitter des Bilds
        final Gitter wasser, netzGitter;
        final int faktor;
        final Seegangsnetz netz;

        Teil(int quelle, Gitter wasser, int faktor) {
            this.quelle = quelle;
            this.wasser = wasser;
            this.faktor = faktor;
            int nx = (wasser.nx + faktor - 1) / faktor, ny = (wasser.ny + faktor - 1) / faktor;
            netzGitter = Gitter.utm("Windsee " + wasser.name, wasser.zone, wasser.x0, wasser.y0, wasser.dx * faktor, nx, ny);
            netz = new Seegangsnetz(netzGitter);
            netz.kraeuselImVektor = true;
        }
    }

    private final List<Teil> teile = new ArrayList<>();
    /** Die Netze, grob zuerst. */
    public final List<Seegangsnetz> netze;
    /** Im Faden des Bilds rechnen (Filme). */
    public volatile boolean synchron;

    // die zuletzt gelesenen Stände des Wassers (Zeit, Tiefen je Netz, schon zusammengezogen), die jüngsten zuletzt
    private static final int STAENDE = 4;
    private final java.util.ArrayDeque<Object[]> staende = new java.util.ArrayDeque<>();
    // was zuletzt gerechnet wurde oder gerade gerechnet wird
    private double rechA = Double.NaN, rechB = Double.NaN, rechU = Double.NaN, rechV = Double.NaN;
    private Future<?> laeuft;
    /** Dauer der letzten Rechnung (s), Zahl der Rechnungen. */
    public volatile double dauer;
    public volatile long rechnungen;
    /** Die Felder des letzten Stands je Netz (für Prüfungen und Auskunft); null vor der ersten Rechnung. */
    public volatile Windsee.Feld[] letzte;

    private Windseefeld() {
        netze = new ArrayList<>();
    }

    /**
     * Die Windsee für die Gitter des Wassers eines Bilds (dieselbe Reihenfolge wie im Bild); null, wenn sie aus ist oder
     * kein Gitter passt.
     */
    public static Windseefeld fuer(List<Gitter> wasser) {
        if (!AN) return null;
        Windseefeld w = new Windseefeld();
        List<Integer> ks = new ArrayList<>();
        for (int k = 0; k < wasser.size(); k++) if (wasser.get(k).lage == Gitter.Lage.UTM && wasser.get(k).dx >= ZELLE_VON) ks.add(k);
        ks.sort((a, b) -> Double.compare(wasser.get(b).dx, wasser.get(a).dx));
        for (int k : ks) {
            Gitter g = wasser.get(k);
            int f = Math.max(1, (int) Math.ceil(ZELLE_MIN / g.dx - 1e-9));
            Teil t = new Teil(k, g, f);
            w.teile.add(t);
            w.netze.add(t.netz);
        }
        if (w.teile.size() > com.dan.render.water.Wasserbild.SEENETZE) {
            while (w.teile.size() > com.dan.render.water.Wasserbild.SEENETZE) {
                w.teile.remove(0);
                w.netze.remove(0);
            }
        }
        return w.teile.isEmpty() ? null : w;
    }

    /**
     * Ein Stand des Wassers (Tiefen aller Gitter des Bilds, in deren Reihenfolge): zieht die Tiefen der Gitter mit Netz
     * zusammen und merkt sie sich (die {@link #STAENDE} zuletzt gelesenen).
     */
    public void stand(double ts, float[][] h) {
        float[][] t = new float[teile.size()][];
        for (int i = 0; i < teile.size(); i++) t[i] = zusammen(teile.get(i), h[teile.get(i).quelle]);
        synchronized (this) {
            staende.removeIf(x -> (double) x[0] == ts);
            staende.addLast(new Object[] {ts, t});
            while (staende.size() > STAENDE) staende.removeFirst();
        }
    }

    /**
     * Je Bild nach dem Wind: rechnet neu, wenn das Paar der Stände (a, b) neu ist oder der Wind (u, v am Auge, m/s) sich
     * spürbar geändert hat.
     */
    public void zu(double a, double b, double u, double v) {
        float[][] ha, hb;
        synchronized (this) {
            if (Double.isNaN(a) || Double.isNaN(u) || Double.isNaN(v)) return;
            boolean paar = a != rechA || b != rechB;
            boolean wind = Double.isNaN(rechU) || windAnders(u, v, rechU, rechV);
            if (!paar && !wind) return;
            if (laeuft != null && !laeuft.isDone() && !synchron) return;   // die nächste Prüfung nach dem Ende holt es nach
            ha = tiefen(a);
            hb = tiefen(b);
            if (ha == null || hb == null) return;
            // vorwärts um einen Stand bei gleichem Wind: der ältere liegt schon im Netz, nur der neue wird gerechnet
            boolean nurB = !wind && a == rechB && b != a;
            rechA = a;
            rechB = b;
            rechU = u;
            rechV = v;
            final float[][] fa = ha, fb = hb;
            final double ta = a, tb = b, uu = u, vv = v;
            Runnable job = nurB ? () -> rechne(tb, fb, tb, fb, uu, vv) : () -> rechne(ta, fa, tb, fb, uu, vv);
            if (synchron) {
                job.run();
                return;
            }
            laeuft = FADEN.submit(job);
        }
    }

    /** Wartet, bis eine laufende Rechnung fertig ist (Prüfungen). */
    public void warte() {
        Future<?> f;
        synchronized (this) {
            f = laeuft;
        }
        if (f == null) return;
        try {
            f.get();
        } catch (Exception e) {
            throw new IllegalStateException("Windsee: " + e.getMessage(), e);
        }
    }

    private static boolean windAnders(double u, double v, double u0, double v0) {
        double s = Math.hypot(u, v), s0 = Math.hypot(u0, v0);
        if (Math.abs(s - s0) > STAERKE_ANTEIL * Math.max(s0, 1)) return true;
        if (s < Windsee.U_MIN && s0 < Windsee.U_MIN) return false;
        double d = Math.toDegrees(Math.atan2(u * v0 - v * u0, u * u0 + v * v0));
        return Math.abs(d) > DREHUNG_GRAD;
    }

    private float[][] tiefen(double t) {
        for (Object[] x : staende) if ((double) x[0] == t) return (float[][]) x[1];
        return null;
    }

    private void rechne(double ta, float[][] ha, double tb, float[][] hb, double u, double v) {
        long n0 = System.nanoTime();
        Windsee.Feld[] fa = felder(ha, u, v);
        Windsee.Feld[] fb = tb == ta ? fa : felder(hb, u, v);
        for (int i = 0; i < teile.size(); i++) {
            Seegangsnetz n = teile.get(i).netz;
            schreibe(n, ta, fa[i], u, v);
            if (tb != ta) schreibe(n, tb, fb[i], u, v);
        }
        letzte = fb;
        dauer = (System.nanoTime() - n0) / 1e9;
        rechnungen++;
    }

    /** Die Felder aller Netze zu den Tiefen h (je Netz, zusammengezogen wie in {@link #stand}), grob zuerst. */
    public Windsee.Feld[] felder(float[][] h, double u, double v) {
        Windsee.Feld[] aus = new Windsee.Feld[teile.size()];
        Windsee.Strahlen grob = null;
        Gitter grobG = null;
        double s = Math.hypot(u, v);
        for (int i = 0; i < teile.size(); i++) {
            Teil t = teile.get(i);
            Gitter ng = t.netzGitter;
            float[] tief = h[i];
            Windsee.Feld f = new Windsee.Feld(ng.nx, ng.ny, ng.dx, ng.dy);
            double ox = grobG == null ? 0 : ng.x0 - grobG.x0, oy = grobG == null ? 0 : ng.y0 - grobG.y0;
            grob = Windsee.rechne(ng.nx, ng.ny, ng.dx, ng.dy, tief, s, u, v, grob, ox, oy, FUELLEN, f);
            grobG = ng;
            aus[i] = f;
        }
        return aus;
    }

    /** Die Tiefen je Netz zu den Tiefen der Gitter des Bilds (für Prüfungen; wie {@link #stand}). */
    public float[][] zusammen(float[][] h) {
        float[][] t = new float[teile.size()][];
        for (int i = 0; i < teile.size(); i++) t[i] = zusammen(teile.get(i), h[teile.get(i).quelle]);
        return t;
    }

    /** Die Gitter der Netze, grob zuerst. */
    public List<Gitter> gitter() {
        List<Gitter> l = new ArrayList<>();
        for (Teil t : teile) l.add(t.netzGitter);
        return l;
    }

    /** Tiefen eines Netzes aus den Tiefen seines Gitters: nass, wenn die Hälfte der Teile nass ist; Mittel der nassen. */
    private static float[] zusammen(Teil t, float[] h) {
        Gitter w = t.wasser, n = t.netzGitter;
        int f = t.faktor;
        float[] aus = new float[n.zellen()];
        if (f == 1) {
            for (int c = 0; c < aus.length; c++) aus[c] = h[c] >= H_NASS ? h[c] : 0f;
            return aus;
        }
        for (int j = 0; j < n.ny; j++)
            for (int i = 0; i < n.nx; i++) {
                int z = 0, nass = 0;
                double s = 0;
                for (int b = 0; b < f; b++) {
                    int jj = j * f + b;
                    if (jj >= w.ny) break;
                    for (int a = 0; a < f; a++) {
                        int ii = i * f + a;
                        if (ii >= w.nx) break;
                        z++;
                        float x = h[ii + w.nx * jj];
                        if (x >= H_NASS) {
                            nass++;
                            s += x;
                        }
                    }
                }
                aus[i + n.nx * j] = z > 0 && 2 * nass >= z ? (float) (s / nass) : 0f;
            }
        return aus;
    }

    private static void schreibe(Seegangsnetz n, double t, Windsee.Feld f, double u, double v) {
        int c = f.nx * f.ny;
        float[] dir = new float[c], diss = new float[c];
        // woher, von Gitternord im Uhrzeigersinn (wie waves.dir): der Wind weht nach (u, v), kommt also von (−u, −v)
        float woher = (float) ((Math.toDegrees(Math.atan2(-u, -v)) + 360) % 360);
        for (int k = 0; k < c; k++) {
            dir[k] = woher;                                                 // die Länge trägt den Faktor der Kräusel (Seegangsnetz)
            diss[k] = (float) (f.bedeckung[k] * Seegangsoptik.D_KAL);
        }
        n.stand(t, f.hs, f.tp, dir, f.mss, diss, f.kraeusel);
    }
}
