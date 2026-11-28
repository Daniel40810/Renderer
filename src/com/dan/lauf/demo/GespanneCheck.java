package com.dan.lauf.demo;

import com.dan.core.pruef.Attest;
import com.dan.core.raum.Blick;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Kamera;
import com.dan.lauf.Kutschen;
import com.dan.lauf.Kutschenangabe;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.physics.gespann.Fahrweg;
import com.dan.physics.gespann.Gespann;
import com.dan.physics.gespann.Pferd;

import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static com.dan.core.pruef.Attest.f;

/**
 * Prüfung K3 (Werkbuch HalligHooge 181): die Pferdebusse auf Hooge.
 * <ol>
 * <li><b>Strecken</b> (ohne Grafikkarte): die Datei der Strecken ({@code --kutschen}), Anteil auf fahrbaren Wegen, Halte,
 * Anschlüsse am Kutschenplatz, die versetzten Wege (Hin und Zurück nebeneinander, Bögen).</li>
 * <li><b>Ein Tag nach der Physik</b> (ohne Grafikkarte, mit einer gedachten Welt: zwei Fähren am 30.10.2026): Verteilung der
 * Fahrten, Anschluss an die Fähren, Ankunft gegen den Plan, Schlupf, Abstand der Gespanne; Zeitraffer und Sprung.</li>
 * <li><b>Wasser</b> (gedachte Welt): eine nasse Stelle auf der Runde – das Gespann hält davor und fährt weiter, wenn sie
 * trocken ist; Wasser bei der Abfahrt – die Runde entfällt. Saison, Sturm.</li>
 * <li><b>Auf Hooge</b> (Bühne mit Gebiet): die Fahrten aus den echten Fähren am ruhigen Tag, die Strecke trocken; Landunter
 * im Sturm (wie viel der Runde nass ist, keine Gespanne); Bilder und die Vorschau der drei Ansichten.</li>
 * </ol>
 * <pre>  GespanneCheck --szenen ..\HalligHooge\src\szenen\Hooge.szenen [--teil n] [--vorschau Ordner]</pre>
 */
public final class GespanneCheck {
    static final Attest A = new Attest("com.dan.lauf.Kutschen (K3: Pferdebusse auf Hooge)", Kutschen.VERSION);
    static final double MS_ADLER_AN = Instant.parse("2026-10-30T12:20:00Z").toEpochMilli(), MS_ADLER_AB = Instant.parse("2026-10-30T17:30:00Z").toEpochMilli();
    static final double MS_HILL_AN = Instant.parse("2026-10-30T12:45:00Z").toEpochMilli(), MS_HILL_AB = Instant.parse("2026-10-30T16:15:00Z").toEpochMilli();

    public static void main(String[] args) {
        File szenen = null, vorschau = null;
        java.util.Set<String> nur = new java.util.HashSet<>();
        for (int i = 0; i < args.length; i++)
            switch (args[i]) {
                case "--szenen" -> szenen = new File(args[++i]);
                case "--teil" -> nur.add(args[++i]);
                case "--vorschau" -> vorschau = new File(args[++i]);
                default -> { }
            }
        System.out.println("GespanneCheck – K3 (Werkbuch HalligHooge 181)");
        long t0 = System.nanoTime();
        try {
            if (szenen == null) throw new IllegalArgumentException("--szenen fehlt");
            Szenen sz = Szenen.lies(szenen);
            Kutschenangabe ka = sz.kutschen();
            if (ka == null) throw new IllegalStateException("kutschen.datei fehlt in " + szenen);
            if (nur.isEmpty() || nur.contains("1")) strecken(ka);
            if (nur.isEmpty() || nur.contains("2")) tag(ka);
            if (nur.isEmpty() || nur.contains("3")) wasser(ka);
            if (nur.isEmpty() || nur.contains("4")) aufHooge(sz, vorschau);
        } catch (Throwable e) {
            A.fehler(e);
        }
        A.info("Dauer der Prüfung", f("%.1f s", (System.nanoTime() - t0) * 1e-9));
        Path pa = A.schreibe(Path.of("docs", "status", "K3_Kutschen.md"), "K3 – Pferdebusse auf Hooge (lauf.Kutschen " + Kutschen.VERSION + ")");
        if (pa != null) System.out.println("\nAttest: " + pa);
        System.out.println();
        System.out.println(A.pruefsteine() + " Prüfsteine. " + A.urteil());
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ eine gedachte Welt

    /** Eine Welt ohne Gelände: Boden 2 m, Fähren nach einer Liste, nasse Kreise zu Zeiten. */
    public static final class Welt implements Kutschen.Umwelt {
        final List<double[]> faehren = new ArrayList<>();       // {an, ab}
        final List<double[]> nass = new ArrayList<>();          // {Ost, Nord, Halbmesser, von ms, bis ms}
        boolean wetter = true;
        public double ms;

        @Override public boolean nass(double o, double n) {
            for (double[] w : nass) if (ms >= w[3] && ms < w[4] && Math.hypot(o - w[0], n - w[1]) < w[2]) return true;
            return false;
        }

        @Override public double boden(double o, double n) { return 2.0; }

        @Override public List<double[]> umlaeufe(double von, double bis) {
            List<double[]> l = new ArrayList<>();
            for (int i = 0; i < faehren.size(); i++) if (faehren.get(i)[0] >= von && faehren.get(i)[0] < bis) l.add(new double[] {faehren.get(i)[0], faehren.get(i)[1], i});
            return l;
        }

        @Override public boolean faehreDa(int i) { return wetter && ms >= faehren.get(i)[0] && ms < faehren.get(i)[1]; }

        @Override public boolean wetterGut(int i) { return wetter; }
    }

    public static Welt zweiFaehren() {
        Welt w = new Welt();
        w.faehren.add(new double[] {MS_ADLER_AN, MS_ADLER_AB});
        w.faehren.add(new double[] {MS_HILL_AN, MS_HILL_AB});
        return w;
    }

    // ------------------------------------------------------------------ 1

    static void strecken(Kutschenangabe ka) throws Exception {
        A.teil("1 Strecken (" + ka.datei.getName() + ")");
        Kutschen k = new Kutschen(ka);
        for (Kutschen.Strecke s : new Kutschen.Strecke[] {k.anfahrt, k.runde, k.heimfahrt})
            A.info("Strecke " + s.name(), f("%.0f m, %.1f %% auf fahrbaren Wegen, %d Halte, %d Wendeschleifen", s.laenge(), 100 * s.wege(), s.halte().size(), s.schleifen()));
        double wmin = Math.min(k.anfahrt.wege(), Math.min(k.runde.wege(), k.heimfahrt.wege()));
        A.pruefe(wmin >= 0.95, "Strecken auf den fahrbaren Wegen (F294 A, F299 A)", f("kleinster Anteil %.1f %%", 100 * wmin), "≥ 95 %");
        List<String> hn = new ArrayList<>();
        for (Kutschen.Halt h : k.runde.halte()) hn.add(h.name() + " " + Math.round(h.dauer() / 60) + " min");
        A.pruefe(k.runde.halte().size() == 2 && k.runde.halte().get(0).name().startsWith("Hans") && k.runde.halte().get(1).name().startsWith("Kirch"),
                "Halte der Runde: Hanswarft, dann Kirchwarft (F294 A)", String.join(", ", hn), "Hanswarft 45 min, Kirchwarft 15 min");
        double[] ae = ende(k.anfahrt.achse()), r0 = {k.runde.achse()[0], k.runde.achse()[1]}, re = ende(k.runde.achse()), h0 = {k.heimfahrt.achse()[0], k.heimfahrt.achse()[1]};
        double d = Math.max(Math.max(dist(ae, r0), dist(re, r0)), dist(h0, r0));
        A.pruefe(d < 0.05, "Anschluss am Kutschenplatz: Anfahrt und Runde enden, Runde und Heimfahrt beginnen dort", f("größter Abstand %.3f m", d), "< 0,05 m");
        // versetzter Weg: Hin und Zurück im Stich der Hanswarft
        Fahrweg w = new Fahrweg(k.runde.achse(), false, Kutschen.RUND, Kutschen.RECHTS);
        Kutschen.Halt hh = k.runde.halte().get(0);
        double sHin = Kutschen.erste(w, new double[] {hh.ost(), hh.nord()}, 0, w.laenge);
        double[] p = w.bei(sHin - 60);
        double[] q = w.naechstes(p[0], p[1], sHin + 20, Math.min(w.laenge, sHin + 400));
        A.pruefe(q[1] > 2.0 && q[1] < 2.8, "Hin und Zurück nebeneinander (Versatz 1,2 m nach rechts)", f("60 m vor dem Halt an der Hanswarft: Abstand der Spuren %.2f m", q[1]), "2,0 … 2,8 m");
        double rMin = Double.POSITIVE_INFINITY, sMin = 0;
        for (double s = 5; s < w.laenge - 5; s += 1) {
            double r = radius(w.bei(s - 2), w.bei(s), w.bei(s + 2));
            if (r < rMin) { rMin = r; sMin = s; }
        }
        double[] pm = w.bei(sMin);
        A.pruefe(rMin >= 3.5, "Engster Bogen der versetzten Runde", f("Halbmesser %.1f m bei %.0f / %.0f (s = %.0f m)", rMin, pm[0], pm[1], sMin), "≥ 3,5 m (Wendeschleife 6 m − 1,2 m) [G]");
    }

    static double[] ende(double[] a) { return new double[] {a[a.length - 2], a[a.length - 1]}; }

    static double dist(double[] a, double[] b) { return Math.hypot(a[0] - b[0], a[1] - b[1]); }

    static double radius(double[] a, double[] b, double[] c) {
        double ab = dist(a, b), bc = dist(b, c), ca = dist(c, a);
        double fl = Math.abs((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])) / 2;
        return fl < 1e-9 ? Double.POSITIVE_INFINITY : ab * bc * ca / (4 * fl);
    }

    // ------------------------------------------------------------------ 2

    /** Punkte auf der Mittellinie eines Gespanns (zwischen den Pferden, Deichsel, Achsen, Mitte, Heck) für den Abstand. */
    static double[][] linie(Gespann g) {
        double fx = Math.sin(g.kursKasten), fy = Math.cos(g.kursKasten);
        double hx = g.hinten[0] - fx * 1.6, hy = g.hinten[1] - fy * 1.6;
        return new double[][] {{0.5 * (g.pferde[0].x + g.pferde[1].x), 0.5 * (g.pferde[0].y + g.pferde[1].y)}, g.spitze.clone(), g.vorn.clone(), g.hinten.clone(), {hx, hy},
                {0.5 * (g.vorn[0] + g.hinten[0]), 0.5 * (g.vorn[1] + g.hinten[1])}};
    }

    static double abstand(Gespann a, Gespann b) {
        double m = Double.POSITIVE_INFINITY;
        for (double[] p : linie(a)) for (double[] q : linie(b)) m = Math.min(m, dist(p, q));
        return m;
    }

    static void tag(Kutschenangabe ka) throws Exception {
        A.teil("2 Ein Tag nach der Physik (30.10.2026, Adler-Express an 12:20 UTC, Hilligenlei an 12:45 UTC, gedacht)");
        Kutschen k = new Kutschen(ka);
        Welt w = zweiFaehren();
        double t0 = Instant.parse("2026-10-30T10:30:00Z").toEpochMilli(), t1 = Instant.parse("2026-10-30T17:30:00Z").toEpochMilli();
        w.ms = t0;
        k.bild(t0, 0, 1, 0, w);
        List<double[]> fa = k.fahrten();
        StringBuilder sb = new StringBuilder();
        for (double[] x : fa) sb.append(f("Fähre %.0f an %s: %.0f Gespanne; ", x[2], uhr(x[0]), x[3]));
        A.pruefe(fa.size() == 2 && fa.get(0)[3] == 2 && fa.get(1)[3] == 1, "Fahrten verteilt (F293 A): die Runden überschneiden sich, die Gespanne teilen sich auf",
                sb.toString(), "zwei Fahrten, 2 + 1 Gespanne");
        for (String n : k.notizen()) A.info("Notiz", n);
        A.info("Dauer der Runde nach dem Plan", f("%.0f min (Fahrt %.0f min, Halte %.0f min)", k.rundeDauer / 60, k.runde.laenge() / Kutschen.V_PLAN / 60, (k.rundeDauer - k.runde.laenge() / Kutschen.V_PLAN) / 60));
        // Plan: Abfahrt nach der Ankunft, zurück vor der Abfahrt der Fähre
        double[] faehreAn = {MS_ADLER_AN, MS_HILL_AN}, faehreAb = {MS_ADLER_AB, MS_HILL_AB};
        boolean anschluss = true;
        StringBuilder an = new StringBuilder();
        for (int g = 0; g < k.gespanne.length; g++) {
            List<double[]> h = k.halte(g);
            for (int i = 0; i < h.size(); i++) {
                double[] x = h.get(i);
                if (x[3] == 1 && x[4] >= 0) {                                    // Beginn einer Runde
                    int fe = (int) fa.get((int) x[4])[2];
                    double abNach = (x[1] - faehreAn[fe]) / 60e3;
                    double[] e = null;
                    for (int j = i + 1; j < h.size(); j++) if (h.get(j)[3] == 1) { e = h.get(j); break; }
                    double vor = e == null ? Double.NaN : (faehreAb[fe] - e[2]) / 60e3;
                    an.append(f("Gespann %d: ab %s (%.0f min nach der Fähre), zurück %s (%.0f min vor ihr); ", g + 1, uhr(x[1]), abNach, e == null ? "–" : uhr(e[2]), vor));
                    anschluss &= abNach >= 10 - 1e-6 && vor >= 15 - 1e-6;
                }
            }
        }
        A.pruefe(anschluss, "Anschluss an die Fähre nach dem Plan (F293 A)", an.toString(), "ab ≥ 10 min nach der Ankunft, zurück ≥ 15 min vor der Abfahrt");
        // der Tag Schritt für Schritt (Zeitraffer 1, Bilder von 1/10 s)
        k.messungNeu();
        double dt = 0.1, abstandMin = Double.POSITIVE_INFINITY, zeitMin = 0;
        String engst = "";
        int[] sichtbarS = new int[k.gespanne.length];
        List<String> ankunft = new ArrayList<>();
        boolean[] stand = new boolean[k.gespanne.length];
        double fehlerMax = 0;
        long n0 = System.nanoTime();
        int bilder = 0;
        long[] jeBelag = new long[3];
        double sollTritte = 0;
        double[] sAlt = new double[k.gespanne.length];
        java.util.Arrays.fill(sAlt, Double.NaN);
        int rollBilder = 0, fahrBilder = 0;
        for (double ms = t0; ms <= t1; ms += 1000 * dt) {
            w.ms = ms;
            double ts = (ms - t0) / 1000;
            k.bild(ms, ts, 1, dt, w);
            bilder++;
            for (double[] x : k.tritte()) jeBelag[(int) x[3]]++;                 // seit K4: die Tritte für den Ton
            boolean faehrt = false;
            for (int g = 0; g < k.gespanne.length; g++) {
                Gespann gg = k.gespanne[g];
                if (k.sichtbar(g) && !Double.isNaN(sAlt[g]) && gg.s > sAlt[g] && gg.s - sAlt[g] < 5) {
                    double lam = gg.pferde[0].lambda;
                    if (lam > 0.3) sollTritte += 2 * 4 * (gg.s - sAlt[g]) / lam;
                }
                faehrt |= k.sichtbar(g) && gg.v > 0.5;
                sAlt[g] = k.sichtbar(g) ? gg.s : Double.NaN;
            }
            if (faehrt) { fahrBilder++; if (k.rollen().length > 0) rollBilder++; }
            for (int g = 0; g < k.gespanne.length; g++) {
                if (k.sichtbar(g)) sichtbarS[g]++;
                if (k.steht(g) && !stand[g] && k.sichtbar(g)) {
                    // angekommen: gegen den Plan
                    List<double[]> h = k.halte(g);
                    double s = k.gespanne[g].s;
                    for (double[] x : h)
                        if (Math.abs(x[0] - s) < 1 && x[2] <= ms + 1800e3 && x[2] >= ms - 1800e3) {
                            double fe = (ms - x[2]) / 60e3;
                            fehlerMax = Math.max(fehlerMax, Math.abs(fe));
                            if (ankunft.size() < 40) ankunft.add(f("G%d %s %+.1f min", g + 1, uhr(ms), fe));
                            break;
                        }
                }
                stand[g] = k.steht(g);
            }
            for (int a = 0; a < k.gespanne.length; a++)
                for (int b = a + 1; b < k.gespanne.length; b++)
                    if (k.sichtbar(a) && k.sichtbar(b)) {
                        double d = abstand(k.gespanne[a], k.gespanne[b]);
                        if (d < abstandMin) {
                            abstandMin = d;
                            zeitMin = ms;
                            engst = f("G%d (s %.1f, %s) und G%d (s %.1f, %s)", a + 1, k.gespanne[a].s, k.steht(a) ? "steht" : "fährt", b + 1, k.gespanne[b].s, k.steht(b) ? "steht" : "fährt");
                        }
                    }
        }
        double laufzeit = (System.nanoTime() - n0) / 1e9;
        long tritte = jeBelag[0] + jeBelag[1] + jeBelag[2];
        A.pruefe(Math.abs(tritte / Math.max(1, sollTritte) - 1) < 0.15, "Hufschlag (F302 A): ein Tritt je Huf und Schritt",
                f("%d Tritte gegen %.0f aus Weg und Schrittlänge (2 Pferde × 4 Hufe je Schritt)", tritte, sollTritte), "± 15 %");
        A.pruefe(jeBelag[0] > 0 && jeBelag[1] > 0, "Belag aus OSM unter den Hufen (F302 A)",
                f("Asphalt %d, Pflaster %d, weich %d Tritte", jeBelag[0], jeBelag[1], jeBelag[2]), "Asphalt und Pflaster");
        A.pruefe(fahrBilder > 0 && rollBilder == fahrBilder, "Räder rollen, solange ein Gespann fährt", f("%d von %d Bildern in Fahrt mit rollenden Rädern", rollBilder, fahrBilder), "alle");
        // seit K4 (F305 A): die Plätze, an denen die Gespanne stehen, sind eben
        double nMax = 0;
        String nWo = "";
        for (int g = 0; g < k.gespanne.length; g++)
            for (double[] x : k.halte(g))
                if (x[3] == 1 || x[3] == 2) {
                    double ne = k.neigung(g, x[0]);
                    if (ne > nMax) { nMax = ne; nWo = f("Gespann %d bei s = %.0f m", g + 1, x[0]); }
                }
        A.pruefe(nMax <= Kutschen.EBEN + 0.05, "Halteplätze eben (F305 A): größte Längsneigung unter dem Wagen eines stehenden Gespanns (Vorder- gegen Hinterachse)", f("%.2f° (%s)", nMax, nWo), "≤ 3° [G]");
        A.info("Rechenzeit", f("%d Bilder in %.1f s (%.0f µs je Bild für drei Gespanne)", bilder, laufzeit, 1e6 * laufzeit / bilder));
        A.info("Ankünfte gegen den Plan", String.join("; ", ankunft));
        A.pruefe(fehlerMax <= 4, "Ankunft nach der Physik gegen den Plan", f("größte Abweichung %.1f min", fehlerMax), "≤ 4 min [G] (Anfahren, Bremsen, Steigungen)");
        if (k.schlupfBei != null) A.info("Größter Schlupf", f("Gespann %.0f um %s bei s = %.0f m, Fahrt %.2f m/s", k.schlupfBei[1] + 1, uhr(k.schlupfBei[0]), k.schlupfBei[2], k.schlupfBei[3]));
        A.pruefe(k.schlupfMax <= 0.07, "Schlupf der Hufe in der Stütze über den Tag (wie K2)", f("größter %.3f m", k.schlupfMax), "≤ 0,07 m (4 % der Schrittlänge) [G]");
        A.pruefe(abstandMin >= 1.9, "Kein Gespann im anderen (Mittellinien: Pferde, Deichsel, Achsen, Heck)", f("kleinster Abstand %.2f m um %s: %s", abstandMin, uhr(zeitMin), engst), "≥ 1,9 m (Gegenverkehr: Spuren 2,4 m, Wagen 2,0 m breit) [G]");
        StringBuilder vs = new StringBuilder();
        for (int g = 0; g < k.gespanne.length; g++) vs.append(f("Gespann %d %.1f h; ", g + 1, sichtbarS[g] * dt / 3600));
        A.info("Im Bild", vs.toString());
        A.pruefe(!k.sichtbar(0) && !k.sichtbar(1) && !k.sichtbar(2), "Abends alle wieder in der Remise (F295 A)", "um " + uhr(t1) + ": " + (k.sichtbar(0) || k.sichtbar(1) || k.sichtbar(2) ? "noch im Bild" : "keines im Bild"), "keines im Bild");
        for (String p : k.protokoll) A.info("Protokoll", p);
        // Zeitraffer: 12-fach nach dem Plan, dann 1-fach – kein Sprung
        Kutschen z = new Kutschen(ka);
        Welt w2 = zweiFaehren();
        double ms = Instant.parse("2026-10-30T12:00:00Z").toEpochMilli(), ts = 0;
        for (int i = 0; i < 60 * 30; i++) {                                 // 60 s Uhr bei 12-fach: 12 min
            w2.ms = ms;
            z.bild(ms, ts, 12, 1 / 30.0, w2);
            ms += 12 * 1000 / 30.0;
            ts += 12 / 30.0;
        }
        boolean plan = !z.schrittweise;
        double[] vor = new double[3];
        for (int g = 0; g < 3; g++) vor[g] = z.gespanne[g].spitze[0] + 1e-9 * z.gespanne[g].spitze[1];
        double[][] p0 = new double[3][];
        for (int g = 0; g < 3; g++) p0[g] = z.gespanne[g].spitze.clone();
        double sprung = 0;
        for (int i = 0; i < 30; i++) {
            w2.ms = ms;
            z.bild(ms, ts, 1, 1 / 30.0, w2);
            for (int g = 0; g < 3; g++) { sprung = Math.max(sprung, dist(p0[g], z.gespanne[g].spitze)); p0[g] = z.gespanne[g].spitze.clone(); }
            ms += 1000 / 30.0;
            ts += 1 / 30.0;
        }
        A.pruefe(plan && z.schrittweise && sprung < 0.2, "Zeitraffer 12-fach nach dem Plan, dann 1-fach nach der Physik ohne Sprung (F297 A)",
                f("größter Weg der Deichselspitze je Bild nach dem Wechsel %.3f m", sprung), "< 0,2 m");
    }

    static String uhr(double ms) { return Instant.ofEpochMilli((long) ms).toString().substring(11, 16); }

    // ------------------------------------------------------------------ 3

    static void wasser(Kutschenangabe ka) throws Exception {
        A.teil("3 Wasser, Saison, Sturm (gedachte Welt)");
        // eine nasse Stelle 1200 m nach dem Kutschenplatz auf der Runde, 12:35–12:55 UTC
        Kutschen k = new Kutschen(ka);
        Welt w = zweiFaehren();
        Fahrweg fw = new Fahrweg(k.runde.achse(), false, Kutschen.RUND, Kutschen.RECHTS);
        double[] ort = fw.bei(1200);
        double von = Instant.parse("2026-10-30T12:35:00Z").toEpochMilli(), bis = Instant.parse("2026-10-30T12:55:00Z").toEpochMilli();
        w.nass.add(new double[] {ort[0], ort[1], 15, von, bis});
        double t0 = Instant.parse("2026-10-30T11:30:00Z").toEpochMilli(), t1 = Instant.parse("2026-10-30T13:30:00Z").toEpochMilli();
        double dMin = Double.POSITIVE_INFINITY, dt = 0.1;
        boolean gehalten = false, weiter = false;
        for (double ms = t0; ms <= t1; ms += 1000 * dt) {
            w.ms = ms;
            k.bild(ms, (ms - t0) / 1000, 1, dt, w);
            for (int g = 0; g < 3; g++) {
                if (!k.sichtbar(g)) continue;
                if (k.wartetWasser(g)) gehalten = true;
                if (gehalten && ms > bis && !k.wartetWasser(g) && k.gespanne[g].v > 0.5) weiter = true;
                if (ms >= von && ms < bis)
                    for (double[] p : linie(k.gespanne[g])) dMin = Math.min(dMin, dist(p, ort) - 15);
            }
        }
        A.pruefe(gehalten && weiter && dMin > 0, "Wasser auf dem Weg: halten davor, weiter, wenn es frei ist (F296 A)",
                f("gehalten %s, weiter %s; kleinster Abstand zum Wasser %.1f m", gehalten ? "ja" : "nein", weiter ? "ja" : "nein", dMin), "ja, ja, > 0 m");
        for (String p : k.protokoll) A.info("Protokoll", p);
        // Wasser bei der Abfahrt: die Runde der ersten Fähre entfällt
        Kutschen k2 = new Kutschen(ka);
        Welt w2 = zweiFaehren();
        w2.nass.add(new double[] {ort[0], ort[1], 15, Instant.parse("2026-10-30T12:20:00Z").toEpochMilli(), Instant.parse("2026-10-30T12:45:00Z").toEpochMilli()});
        for (double ms = t0; ms <= t1; ms += 1000) {
            w2.ms = ms;
            k2.bild(ms, (ms - t0) / 1000, 1, 1, w2);
        }
        List<double[]> fa = k2.fahrten();
        A.pruefe(fa.get(0)[4] == 0 && fa.get(1)[4] == 1, "Wasser auf der Runde bei der Abfahrt: sie entfällt, die nächste fährt (F289 A)",
                f("Runde 1 (Adler-Express): %s, Runde 2 (Hilligenlei): %s", fa.get(0)[4] == 0 ? "entfällt" : "fährt", fa.get(1)[4] == 1 ? "fährt" : "entfällt"), "entfällt, fährt");
        // Saison und Sturm
        Kutschen k3 = new Kutschen(ka);
        Welt w3 = new Welt();
        double nov = Instant.parse("2026-11-15T12:00:00Z").toEpochMilli();
        w3.faehren.add(new double[] {nov - 1800e3, nov + 3 * 3600e3});
        int sicht = 0;
        for (double ms = nov - 3600e3; ms < nov + 3600e3; ms += 60e3) { w3.ms = ms; k3.bild(ms, 0, 100, 0.03, w3); for (int g = 0; g < 3; g++) if (k3.sichtbar(g)) sicht++; }
        A.pruefe(sicht == 0 && k3.fahrten().isEmpty(), "Außerhalb der Saison (15.11.) keine Fahrten, alle im Stall (F295 A)", f("%d Fahrten, %d Bilder mit Gespann", k3.fahrten().size(), sicht), "0, 0");
        Kutschen k4 = new Kutschen(ka);
        Welt w4 = zweiFaehren();
        w4.wetter = false;
        sicht = 0;
        for (double ms = t0; ms < t1 + 4 * 3600e3; ms += 30e3) { w4.ms = ms; k4.bild(ms, (ms - t0) / 1000, 1, 30, w4); for (int g = 0; g < 3; g++) if (k4.sichtbar(g)) sicht++; }
        A.pruefe(sicht == 0, "Sturm (die Fähren kommen nicht): die Gespanne bleiben im Stall", f("%d Bilder mit Gespann", sicht), "0");
        for (String p : k4.protokoll) A.info("Protokoll (Sturm)", p);
    }

    // ------------------------------------------------------------------ 4

    static void aufHooge(Szenen sz, File vorschau) throws Exception {
        A.teil("4 Auf Hooge (Bühne mit Gebiet, Szenarien ruhig und sturm)");
        int breite = 1280, hoehe = 720;
        Buehne b = Buehne.ohneFenster(sz.gebiet(), breite, hoehe);
        try {
            SchwimmerCheck.pegel(b, sz);
            Szenario ruhig = sz.szenario("ruhig");
            b.oeffne(ruhig);
            Kutschen k = b.kutschen();
            A.pruefe(k != null && b.gespannbild() != null, "Pferdebusse im Szenario „" + ruhig.name + "“", k == null ? "keine" : f("%d Gespanne, Strecken aus %s", k.gespanne.length, k.angabe.datei.getName()), "3");
            if (k == null) return;
            double start = b.uhr().start.toEpochMilli();
            double tMittag = (Instant.parse("2026-10-30T11:00:00Z").toEpochMilli() - start) / 1000;
            b.kutschenStand(tMittag);
            List<double[]> fa = k.fahrten();
            StringBuilder sb = new StringBuilder();
            for (double[] x : fa) sb.append(f("Fähre %d an %s ab %s: %.0f Gespanne; ", (int) x[2], uhr(x[0]), uhr(x[1]), x[3]));
            A.pruefe(!fa.isEmpty(), "Fahrten am 30.10.2026 aus dem Fahrplan der Fähren (Flotte)", sb.toString(), "≥ 1");
            for (String n : k.notizen()) A.info("Notiz", n);
            // seit K4 (F305 A): die Halteplätze im echten Gelände
            double nMax = 0;
            String nWo = "";
            for (int g = 0; g < k.gespanne.length; g++)
                for (double[] x : k.halte(g))
                    if (x[3] == 1 || x[3] == 2) {
                        double ne = k.neigung(g, x[0]);
                        if (ne > nMax) { nMax = ne; nWo = f("Gespann %d bei s = %.0f m", g + 1, x[0]); }
                    }
            A.pruefe(nMax <= Kutschen.EBEN + 0.05, "Halteplätze im Gelände eben (F305 A)", f("größte Längsneigung unter dem Wagen %.2f° (%s)", nMax, nWo), "≤ 3° [G]");
            // seit K5 (Werkbuch HalligHooge 184): über die Brücken, nicht durch den Graben
            brueckenPruefen(b, sz, k, start, breite, hoehe);
            // Zeiten für die Bilder aus dem Plan von Gespann 1
            List<double[]> h = k.halte(0);
            double warten = Double.NaN, hans = Double.NaN, fahrt = Double.NaN;
            for (int i = 0; i < h.size(); i++) {
                double[] x = h.get(i);
                if (x[3] == 1 && x[4] >= 0 && Double.isNaN(warten)) {
                    warten = x[1] - 240e3;                                   // 4 min vor der Abfahrt: alle warten
                    fahrt = x[1] + 7 * 60e3;                                 // 7 min unterwegs
                }
                if (x[3] == 2 && Double.isNaN(hans)) hans = x[2] + 4 * 60e3;   // 4 min nach der Ankunft an der Hanswarft
            }
            A.info("Zeiten der Bilder (UTC)", f("Kutschenplatz %s, unterwegs %s, Hanswarft %s", uhr(warten), uhr(fahrt), uhr(hans)));
            // trocken am ruhigen Tag: die Runde um 12 Uhr
            double t12 = (Instant.parse("2026-10-30T12:00:00Z").toEpochMilli() - start) / 1000;
            Blick bl0 = new Blick();
            Ansicht an0 = sz.ansicht("kutschen_anleger");
            an0.setze(bl0, b.gelaende, b.utm(), b.uhr().bei(t12));
            bl0.groesse(320, 180);
            b.standbild(bl0, t12);
            int[] nass = nassAnteil(b, k);
            A.pruefe(nass[0] == 0, "Ruhiger Tag, 12 Uhr UTC: die Runde ist trocken", f("%d von %d Proben nass", nass[0], nass[1]), "0");
            // Bilder
            bild(b, sz, "kutschen_anleger", (warten - start) / 1000, breite, hoehe, "K3_Kutschenplatz.png", k, 3);
            bild(b, sz, "kutschen_hanswarft", (hans - start) / 1000, breite, hoehe, "K3_Hanswarft.png", k, 1);
            bild(b, sz, "bock", (fahrt - start) / 1000, breite, hoehe, "K3_Kutschblick.png", k, 1);
            if (vorschau != null) {
                vorschau.mkdirs();
                bild(b, sz, "kutschen_anleger", (warten - start) / 1000, 480, 270, vorschau.toPath().resolve("ansicht_kutschen_anleger.png").toString(), k, 0);
                bild(b, sz, "kutschen_hanswarft", (hans - start) / 1000, 480, 270, vorschau.toPath().resolve("ansicht_kutschen_hanswarft.png").toString(), k, 0);
                bild(b, sz, "bock", (fahrt - start) / 1000, 480, 270, vorschau.toPath().resolve("ansicht_bock.png").toString(), k, 0);
                A.info("Vorschau", "drei Bilder in " + vorschau);
            }
            // der Kutschblick dreht mit der Maus frei und mit dem Kasten mit
            Kamera kb = b.bordKamera(sz.ansicht("bock"));
            double tf = (fahrt - start) / 1000;
            b.kutschenStand(tf);
            Blick j = new Blick();
            j.groesse(breite, hoehe);
            Blick e1 = kb.weiter(1 / 30.0, tf, j);
            Blick j2 = e1.kopie();
            j2.richtung = (j2.richtung + 25) % 360;                           // die Maus dreht 25° nach rechts
            b.kutschenBild(tf + 1 / 30.0, 1, 1 / 30.0);
            Blick e2 = kb.weiter(1 / 30.0, tf + 1 / 30.0, j2);
            double dr = Math.IEEEremainder(e2.richtung - e1.richtung, 360);
            A.pruefe(Math.abs(dr - 25) < 1.0 && e2.rollen == 0, "Kutschblick frei drehbar, ohne Wiegen (F290 B)", f("Maus +25°: Blick %+.2f°, Rollen %.1f°", dr, e2.rollen), "+25° ± 1° (Kasten dreht im Bild kaum), Rollen 0");
            b.bordKamera(null);
            // Sturm: Landunter
            Szenario sturm = sz.szenario("sturm");
            b.oeffne(sturm);
            k = b.kutschen();
            double ts = (Instant.parse("2026-10-25T23:30:00Z").toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000;
            Ansicht al = sz.ansicht("kutschen_anleger");
            Blick bl = new Blick();
            al.setze(bl, b.gelaende, b.utm(), b.uhr().bei(ts));
            bl.groesse(320, 180);
            b.standbild(bl, ts);
            nass = nassAnteil(b, k);
            int sicht = 0;
            for (int g = 0; g < k.gespanne.length; g++) if (k.sichtbar(g)) sicht++;
            A.pruefe(sicht == 0, "Sturmflut 25.10.2026, 23:30 UTC (Landunter): keine Gespanne unterwegs (F289 A)",
                    f("%d von %d Proben der Runde nass (%.0f %%); %d Gespanne im Bild", nass[0], nass[1], 100.0 * nass[0] / Math.max(1, nass[1]), sicht), "0 im Bild");
            double tTag = (Instant.parse("2026-10-25T12:00:00Z").toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000;
            b.kutschenStand(tTag);
            sicht = 0;
            for (int g = 0; g < k.gespanne.length; g++) if (k.sichtbar(g)) sicht++;
            A.info("Sturmflut 25.10.2026, 12:00 UTC", f("%d Gespanne im Bild; Fahrten %d", sicht, k.fahrten().size()));
            for (String p : k.protokoll) A.info("Protokoll (Sturm)", p);
        } finally {
            b.close();
        }
    }

    /**
     * Seit K5: Gespann 1 fährt über die Decks der Brücken ({@code gestalt/bruecken.txt}); die Höhe seines Wegs ist dort die
     * des Decks. Zwei Bilder an der ersten Brücke der Runde: vom Bock davor und von der Seite, der Wagen auf dem Deck.
     */
    static void brueckenPruefen(Buehne b, Szenen sz, Kutschen k, double start, int breite, int hoehe) throws Exception {
        com.dan.core.szene.Bruecken br = b.bruecken;
        A.pruefe(br != null && !br.decks.isEmpty(), "Decks der Brücken (gestalt/bruecken.txt, K5)", br == null ? "keine Datei" : br.decks.size() + " Decks", "da, ≥ 1");
        if (br == null || br.decks.isEmpty()) return;
        double lg = k.weglaenge(0);
        double abw = 0, abwS = Double.NaN, tief = 0;
        int ueber = 0;
        java.util.Map<String, Integer> namen = new java.util.LinkedHashMap<>();
        String vorher = null;
        double s0 = Double.NaN, s1 = Double.NaN;
        com.dan.core.szene.Bruecken.Deck erste = null;
        for (double s = 0; s <= lg; s += 0.5) {
            double[] q = k.wegHoehe(0, s);
            if (q == null) break;
            com.dan.core.szene.Bruecken.Deck d = br.bei(q[0], q[1]);
            String n = d == null ? null : d.name();
            if (n != null && !n.equals(vorher)) { ueber++; namen.merge(n, 1, Integer::sum); }
            if (d != null) {
                double z = br.deck(q[0], q[1]);
                double gel = b.gelaendeHoehe(q[0], q[1]);
                tief = Math.max(tief, z - gel);
                // über der Senke (Gelände mehr als 0,3 m unter dem Deck) zählt die Abweichung; an den Rampen glättet der Weg (±3 m)
                if (z - gel > 0.3 && Math.abs(q[2] - z) > abw) { abw = Math.abs(q[2] - z); abwS = s; }
                if (erste == null) { erste = d; s0 = s; }
                if (d == erste && (Double.isNaN(s1) || s - s1 < 1.0)) s1 = s;
            }
            vorher = n;
        }
        StringBuilder sb = new StringBuilder();
        namen.forEach((n, z) -> sb.append(n).append(" ×").append(z).append("; "));
        A.pruefe(ueber >= 1, "Gespann 1 fährt über Brücken (K5)", f("%d Überfahrten auf %.0f m: %s Graben bis %.2f m unter dem Deck", ueber, lg, sb, tief), "≥ 1");
        A.pruefe(abw <= 0.05, "Räder und Hufe auf dem Deck, nicht im Graben (K5)", f("größte Abweichung des Wegs vom Deck über der Senke %.3f m (bei s = %.0f m)", abw, abwS), "≤ 0,05 m [G]");
        if (erste == null) return;
        // Zeiten: die Deichselspitze 6 m vor dem Deck (Blick vom Bock) und 6 m hinter der Mitte (Wagen auf dem Deck)
        double sm = 0.5 * (s0 + s1);
        double tVor = zeitBei(b, k, start, s0 - 6), tAuf = zeitBei(b, k, start, sm + 6);
        A.info("Erste Brücke der Runde", f("%s, %.0f m lang, auf dem Weg s = %.0f … %.0f m; vom Bock %s, von der Seite %s UTC", erste.name(), erste.laenge(), s0, s1,
                Double.isNaN(tVor) ? "–" : uhr(start + 1000 * tVor), Double.isNaN(tAuf) ? "–" : uhr(start + 1000 * tAuf)));
        if (!Double.isNaN(tVor)) bild(b, sz, "bock", tVor, breite, hoehe, "K5_Bruecke_Bock.png", k, 1);
        if (!Double.isNaN(tAuf)) {
            b.kutschenStand(tAuf);
            double[] m = k.wegHoehe(0, sm), m2 = k.wegHoehe(0, sm + 2);
            double kurs = Math.atan2(m2[0] - m[0], m2[1] - m[1]);
            // 18 m links der Fahrt, 2 m über dem Deck, Blick auf die Mitte
            double ox = m[0] - 18 * Math.cos(kurs), oy = m[1] + 18 * Math.sin(kurs);
            Blick bl = new Blick(ox, oy, m[2] + 2.0, Math.toDegrees(Math.atan2(m[0] - ox, m[1] - oy)), -5, 45);
            bl.groesse(breite, hoehe);
            float[] px = b.standbild(bl, tAuf);
            javax.imageio.ImageIO.write(SeegangBilder.bild(px, breite, hoehe), "png", Path.of("docs", "status", "K5_Bruecke_Seite.png").toFile());
            double[] g = k.wegHoehe(0, k.gespanne[0].s);
            A.pruefe(k.sichtbar(0) && Math.abs(k.gespanne[0].s - (sm + 6)) < 3, "Bild K5_Bruecke_Seite.png (Gespann 1 auf der Brücke, " + uhr(start + 1000 * tAuf) + " UTC)",
                    f("Deichselspitze bei s = %.1f m, Weg dort %.2f m NHN, Deck %.2f m NHN", k.gespanne[0].s, g == null ? Double.NaN : g[2], br.deck(m[0], m[1])), "Gespann im Bild, Sichtprüfung");
        }
    }

    /** Die erste Zeit (s der Szene, im Abstand von 1 s), zu der die Deichselspitze von Gespann 1 bei s ist; NaN, wenn nie. */
    static double zeitBei(Buehne b, Kutschen k, double start, double s) {
        List<double[]> h = k.halte(0);
        double t0 = h.isEmpty() ? 0 : (h.get(0)[1] - start) / 1000 - 60;
        for (double t = t0; t < t0 + 6 * 3600; t += 1) {
            b.kutschenStand(t);
            if (k.sichtbar(0) && k.gespanne[0].s >= s) return t;
        }
        return Double.NaN;
    }

    /** Wie viel der Runde ist nass (Proben alle 10 m auf dem Weg von Gespann 1, sonst der Runde)? {nass, Proben}. */
    static int[] nassAnteil(Buehne b, Kutschen k) {
        Fahrweg w = new Fahrweg(k.runde.achse(), false, Kutschen.RUND, Kutschen.RECHTS);
        int n = 0, z = 0;
        for (double s = 0; s <= w.laenge; s += 10) {
            double[] p = w.bei(s);
            z++;
            if (!Double.isNaN(b.wasserUndSeegang(p[0], p[1])[0])) n++;
        }
        return new int[] {n, z};
    }

    /** Ein Standbild der Ansicht zur Zeit t (s der Szene); mindestens soll Gespanne sichtbar sein. */
    static void bild(Buehne b, Szenen sz, String ansicht, double t, int breite, int hoehe, String datei, Kutschen k, int mindestens) throws Exception {
        Ansicht a = sz.ansicht(ansicht);
        if (a == null) throw new IllegalStateException("Ansicht „" + ansicht + "“ fehlt in der Szenendatei");
        Blick bl = new Blick();
        a.setze(bl, b.gelaende, b.utm(), b.uhr().bei(t));
        bl.groesse(breite, hoehe);
        b.kutschenStand(t);
        if (a.kutsche != null) {
            Kamera kb = b.bordKamera(a);
            Blick n = kb != null ? kb.weiter(0, t, bl) : null;
            if (n != null) bl = n;
            b.bordKamera(null);
            bl.groesse(breite, hoehe);
        }
        float[] px = b.standbild(bl, t);
        Path p = datei.contains(File.separator) || datei.contains("/") ? Path.of(datei) : Path.of("docs", "status", datei);
        javax.imageio.ImageIO.write(SeegangBilder.bild(px, breite, hoehe), "png", p.toFile());
        int sicht = 0;
        for (int g = 0; g < k.gespanne.length; g++) if (k.sichtbar(g)) sicht++;
        int gez = b.gespannbild().gezeichnet;
        double wk = 0;
        for (int g = 0; g < k.gespanne.length; g++) if (k.sichtbar(g)) wk = Math.max(wk, Math.abs(Math.toDegrees(k.gespanne[g].wanken)));
        if (mindestens > 0)
            A.pruefe(wk <= 4, "Wagen stehen auf dem Weg, nicht schief (" + p.getFileName() + ")", f("größtes Wanken %.1f°", wk), "≤ 4° [G] (Wege auf Hooge sind quer eben)");
        if (mindestens > 0)
            A.pruefe(sicht >= mindestens && gez > 0, "Bild " + p.getFileName() + " (" + a.name + ", " + uhr(b.uhr().start.toEpochMilli() + 1000 * t) + " UTC)",
                    f("%d Gespanne nach dem Plan im Bild, %d Figuren gezeichnet", sicht, gez), "≥ " + mindestens + " Gespanne, Sichtprüfung");
    }
}
