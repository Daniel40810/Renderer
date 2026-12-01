package com.dan.lauf.demo;

import com.dan.core.raum.Blick;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Gehblick;
import com.dan.lauf.Kutschen;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.physics.gang.Tempo;

import java.io.File;
import java.time.Instant;
import java.util.Locale;

/**
 * Prüfung von Watt, Wind, Ton und Hindernissen mit der Bühne und der Karte, ohne Fenster (HalligHooge Werkbuch 196,
 * Abschnitt 4; F331–F338; Grenzen vor der Messung):
 * <ul>
 * <li><b>Tide</b> (Prüfstein 7), Szenario {@code ruhig} um Niedrigwasser: An drei Orten im Watt nennt der Gehblick, bis
 * wann der Ort trocken bleibt. Die Prüfung stellt die Uhr der Bühne in Schritten von 5 min um diese Zeit und liest das
 * Wasser der Bühne am Ort: Es erreicht 5 cm höchstens 10 min davor oder danach.</li>
 * <li><b>Wind</b> (Prüfsteine 4, 6): mit einem festen Wind von vorn das Tempo wie gerechnet (± 3 %); abgeschaltet wie ohne
 * Wind; der Wind der Szene am Kopf ist der Wind der Bühne mal {@code Buehne.GANG_WIND_KOPF} mal Böe.</li>
 * <li><b>Ton</b> (Prüfstein 9): Beim Gehen im Watt meldet die Bühne je Schritt einen „Tritt Watt“ (Takt ± 10 %);
 * abgeschaltet keinen.</li>
 * <li><b>Pferdebus</b> (Prüfstein 3): Ein sichtbarer Pferdebus ist ein Hindernis; auf seiner Achse abgesetzt, steht die
 * Person daneben; zum Mitfahren bleibt er da.</li>
 * <li><b>Weg ins Watt</b> (Prüfstein 10) mit dem Wasser der Bühne um Niedrigwasser, von der Westspitze zum Japsand.</li>
 * <li><b>Strom im Landunter</b> (Prüfstein 8), Szenario {@code sturm}: an der Fenne (469600 6046900) am 25.10. um 23:00 UTC
 * 0,38 m/s ± 0,05.</li>
 * </ul>
 * <pre>WattCheck [--szenen …\Hooge.szenen]</pre>
 */
public final class WattCheck {
    static final int B = 480, H = 270;
    static final double DT = 1.0 / 30;
    static int steine, verstoesse;

    public static void main(String[] args) throws Exception {
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen";
        for (int i = 0; i < args.length; i++) if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
        Szenen sz = Szenen.lies(new File(datei));
        Szenario ruhig = null, sturm = null;
        for (Szenario x : sz.szenarien()) {
            if (x.schluessel.equals("ruhig")) ruhig = x;
            if (x.schluessel.equals("sturm")) sturm = x;
        }
        Ansicht fw = sz.ansicht("fuss_watt"), js = sz.ansicht("japsand");
        long n0 = System.nanoTime();
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(ruhig);
            long start = b.uhr().start.toEpochMilli();
            System.out.printf(Locale.GERMAN, "WattCheck – %s%n", ruhig.name);
            Blick bl = new Blick();
            fw.setze(bl, b.gelaende, null, null);
            bl.groesse(B, H);
            // Niedrigwasser am Ort: die Zeit zwischen 07:30 und 12:30 UTC, zu der die meisten der drei Orte trocken und das Wasser am tiefsten Ort am niedrigsten steht
            double[][] orte = {{468220, 6047691}, {467600, 6047450}, {467000, 6047260}};
            double t0 = (Instant.parse("2026-10-30T08:00:00Z").toEpochMilli() - start) / 1000.0, tNw = Double.NaN, tief = Double.MAX_VALUE;
            for (int min = 0; min <= 240; min += 15) {
                double tt = t0 + 60 * min;
                b.standbild(bl, tt);
                double[] w = b.wasserUndSeegang(468150, 6047691);                 // der Priel am Deich
                double e = w == null || Double.isNaN(w[0]) ? -9 : w[0];
                if (e < tief) { tief = e; tNw = tt; }
            }
            System.out.printf(Locale.GERMAN, "  info   Niedrigwasser im Priel am Deich: %s UTC, Spiegel %s%n", uhr(start, tNw), tief < -8 ? "trocken" : String.format(Locale.GERMAN, "%.2f m NHN", tief));

            // ---------------------------------------------------------------- Tide (Prüfstein 7)
            System.out.println();
            System.out.println("Tide: hier trocken bis … (F337 A)");
            for (double[] o : orte) {
                b.standbild(bl, tNw);
                b.zuFuss(o[0], o[1], 270, -3, 60);
                Gehblick g = b.gehblick();
                Blick lauf = g == null ? null : g.weiter(DT, tNw, bl);
                if (g == null || lauf == null || !g.steht) {
                    pruefe(false, String.format(Locale.GERMAN, "FG3: Ort im Watt %.0f %.0f", o[0], o[1]), "kein Platz: " + (g == null ? b.gangMeldung() : g.meldung), "trocken um Niedrigwasser");
                    continue;
                }
                long w0 = System.nanoTime();
                while (Double.isNaN(g.trockenBis) && System.nanoTime() - w0 < 30e9) {
                    lauf = g.weiter(DT, tNw, lauf);
                    Thread.sleep(10);
                }
                double bis = g.trockenBis, boden = g.welt.boden(g.ost, g.nord);
                String zeile = g.text();
                if (Double.isNaN(bis)) {
                    pruefe(false, String.format(Locale.GERMAN, "FG3: trocken bis am Ort %.0f %.0f (Boden %.2f m NHN, %s)", g.ost, g.nord, boden, g.untergrund), "keine Angabe; „" + zeile + "“, Fehler " + g.tide.fehler, "eine Zeit");
                    continue;
                }
                if (Double.isInfinite(bis)) {
                    System.out.printf(Locale.GERMAN, "  info   Ort %.0f %.0f (Boden %.2f m NHN): bleibt trocken bis zum Ende der Daten; „%s“%n", g.ost, g.nord, boden, zeile);
                    continue;
                }
                // das Wasser der Bühne am Ort um diese Zeit, in Schritten von 5 min
                double erste = Double.NaN;
                StringBuilder gang = new StringBuilder();
                for (int min = -25; min <= 25 && Double.isNaN(erste); min += 5) {
                    double tt = bis + 60 * min;
                    b.standbild(bl, tt);
                    double[] w = b.wasserUndSeegang(g.ost, g.nord);
                    double d = w == null || Double.isNaN(w[0]) ? 0 : w[0] - boden;
                    gang.append(String.format(Locale.GERMAN, " %+d: %.2f", min, d));
                    if (d >= 0.05) erste = tt;
                }
                pruefe(!Double.isNaN(erste) && Math.abs(erste - bis) <= 600 + 150 && zeile.contains("hier trocken bis " + uhrOrt(start, bis)),
                        String.format(Locale.GERMAN, "FG3: Ort %.0f %.0f (Boden %.2f m NHN): trocken bis %s UTC; das Wasser der Bühne erreicht 5 cm um", g.ost, g.nord, boden, uhr(start, bis)),
                        (Double.isNaN(erste) ? "nicht in ± 25 min" : uhr(start, erste) + String.format(Locale.GERMAN, " (%+.0f min)", (erste - bis) / 60)) + "; Tiefe (m) nach min:" + gang + "; „" + zeile + "“",
                        "± 10 min (auf das Raster von 5 min); die Zeile nennt die Zeit");
                System.out.printf(Locale.GERMAN, "  info   Reihe gelesen in %.0f ms%n", g.tide.ms);
            }

            // ---------------------------------------------------------------- Wind und Ton (Prüfsteine 4, 6, 9)
            System.out.println();
            System.out.println("Wind und Ton (F335 A, F336 A, F338 A)");
            b.standbild(bl, tNw);
            b.zuFuss(orte[2][0], orte[2][1], 90, -3, 60);
            Gehblick g = b.gehblick();
            Blick lauf = g.weiter(DT, tNw, bl);
            g.geher.kopf.an = false;
            g.vorgabe = new double[] {1, 0, 0};
            double[] wsz = b.gangWind();
            var z = b.zustand();
            System.out.printf(Locale.GERMAN, "  info   Wind der Szene am Kopf: %s; Wind der Bühne %.1f m/s, Faktor Kopfhöhe %.2f%n", wsz == null ? "keiner" : String.format(Locale.GERMAN, "%.1f m/s", Math.hypot(wsz[0], wsz[1])), z.wind, Buehne.GANG_WIND_KOPF);
            pruefe(wsz == null || Math.hypot(wsz[0], wsz[1]) >= Buehne.GANG_WIND_KOPF * z.wind * 0.99 - 0.05, "FG3: der Wind am Kopf ist der Wind der Bühne mal Kopfhöhe mal Böe (≥ 1)",
                    wsz == null ? "kein Wind" : String.format(Locale.GERMAN, "%.2f gegen %.2f × %.2f", Math.hypot(wsz[0], wsz[1]), z.wind, Buehne.GANG_WIND_KOPF), "≥ Wind × Faktor");
            long tr0 = b.tonEreignisse.zahl("Tritt Watt") + b.tonEreignisse.zahl("Tritt Sand");
            b.gangWindVorgabe(new double[] {0, 0});
            double[] ohne = gehe(g, lauf, tNw, 300, 0);
            long tr1 = b.tonEreignisse.zahl("Tritt Watt") + b.tonEreignisse.zahl("Tritt Sand");
            double takt = Tempo.takt(ohne[0]) * 300 * DT;
            pruefe(Math.abs((tr1 - tr0) - takt) <= 0.1 * takt + 1, "FG3: Tritte in 10 s im Watt (Bühne meldet „Tritt Watt“)", (tr1 - tr0) + " bei " + String.format(Locale.GERMAN, "%.2f m/s auf %s", ohne[0], g.untergrund), String.format(Locale.GERMAN, "%.0f ± 10 %%", takt));
            b.gangWindVorgabe(new double[] {-10, 0});
            gehe(g, lauf, tNw, 90, -10);
            double[] gegen = gehe(g, lauf, tNw, 300, -10);
            String zeile = g.text();
            pruefe(Math.abs(gegen[0] - gegen[1]) <= 0.03 * gegen[1] && gegen[0] < ohne[0] && zeile.contains("Wind am Kopf 10 m/s von vorn"), "FG3: gegen 10 m/s Wind (m/s; ohne Wind; die Zeile)",
                    String.format(Locale.GERMAN, "%.3f; %.3f; „%s“", gegen[0], ohne[0], zeile), String.format(Locale.GERMAN, "%.3f ± 3 %%; langsamer als ohne; … Wind am Kopf 10 m/s von vorn", gegen[1]));
            b.gangWind(false);
            gehe(g, lauf, tNw, 90, 0);
            double[] aus = gehe(g, lauf, tNw, 150, 0);
            pruefe(Math.abs(aus[0] - aus[1]) <= 0.02 * aus[1] && !g.text().contains("Wind"), "FG3: Wind abgeschaltet (gang.wind = aus): wie ohne Wind (m/s)", String.format(Locale.GERMAN, "%.3f; „%s“", aus[0], g.text()), String.format(Locale.GERMAN, "%.3f ± 2 %%, kein Wind in der Zeile", aus[1]));
            b.gangWind(true);
            b.gangWindVorgabe(new double[] {-22, 0});
            gehe(g, lauf, tNw, 150, -22);
            pruefe(g.gebueckt && g.text().startsWith("gebückt"), "FG3 (F336 A): bei 22 m/s gebückt", g.gebueckt + "; „" + g.text() + "“", "gebückt …");
            b.gangWindVorgabe(new double[] {0, 0});
            b.gangTon(false);
            long tr2 = b.tonEreignisse.zahl("Tritt Watt") + b.tonEreignisse.zahl("Tritt Sand");
            gehe(g, lauf, tNw, 150, 0);
            long tr3 = b.tonEreignisse.zahl("Tritt Watt") + b.tonEreignisse.zahl("Tritt Sand");
            pruefe(tr3 == tr2, "FG3: Ton abgeschaltet (gang.ton = aus): keine Tritte", String.valueOf(tr3 - tr2), "0");
            b.gangTon(true);
            b.gangWindVorgabe(null);
            g.vorgabe = null;

            // ---------------------------------------------------------------- Weg ins Watt (Prüfstein 10)
            System.out.println();
            System.out.println("Weg ins Watt um Niedrigwasser");
            b.standbild(bl, tNw);
            b.zuFuss(fw.ost, fw.nord, 252, -3, 60);
            g = b.gehblick();
            lauf = g.weiter(DT, tNw, bl);
            b.gehezu(js.ost, js.nord);
            long w0 = System.nanoTime();
            lauf = g.weiter(DT, tNw, lauf);
            while (g.sucht && System.nanoTime() - w0 < 120e9) {
                Blick x = g.weiter(DT, tNw, lauf);
                if (x != null) lauf = x;
                Thread.sleep(5);
            }
            String m = g.meldung;
            var r = g.route;
            double luft = Math.hypot(js.ost - fw.ost, js.nord - fw.nord);
            pruefe(g.fuehrt && r != null && r.fehlt() < 1 && r.laenge() <= 1.3 * luft, String.format(Locale.GERMAN, "FG3: gehezu von der Westspitze zum Japsand (%.0f m Luftlinie), mit dem Wasser der Bühne", luft),
                    r == null ? String.valueOf(m) : String.format(Locale.GERMAN, "%.0f m, × %.2f, endet %.0f m davor; %s", r.laenge(), r.laenge() / luft, r.fehlt(), m), "gefunden, ≤ 1,3 × Luftlinie");
            pruefe(r != null && g.suchMs <= 3000, "FG3: Rechenzeit der Suche (ms)", String.format(Locale.GERMAN, "%.0f", g.suchMs), "≤ 3 000");
            b.zuFussEnde();

            // ---------------------------------------------------------------- Pferdebus (Prüfstein 3)
            System.out.println();
            System.out.println("Pferdebus als Hindernis (F334 A)");
            Kutschen k = b.kutschen();
            double t12 = (Instant.parse("2026-10-30T12:00:00Z").toEpochMilli() - start) / 1000.0, tS = Double.NaN;
            int nr = -1;
            for (int min = 0; k != null && min <= 180 && Double.isNaN(tS); min += 2) {
                double tt = t12 + 60 * min;
                b.kutschenStand(tt);
                for (int i = 0; i < k.gespanne.length && nr < 0; i++)
                    if (k.sichtbar(i) && k.steht(i)) {
                        nr = i;
                        tS = tt;
                    }
            }
            if (nr < 0) pruefe(false, "FG3: ein Pferdebus steht an einem Halt (12:00 bis 15:00 UTC)", "keiner", "einer");
            else {
                b.standbild(bl, tS);
                b.kutschenStand(tS);
                double[][] hd = b.gangHindernisse();
                var gs = k.gespanne[nr];
                double mx = 0.5 * (gs.vorn[0] + gs.hinten[0]), my = 0.5 * (gs.vorn[1] + gs.hinten[1]);
                pruefe(hd != null && hd.length >= 1, "FG3: sichtbare Pferdebusse sind Hindernisse", hd == null ? "keine" : hd.length + " um " + uhr(start, tS) + " UTC", "≥ 1");
                b.zuFuss(mx, my, 0, -3, 60);                                       // mitten im Wagen abgesetzt
                g = b.gehblick();
                g.welt.hindernisse = hd;                                         // (die Bildschleife setzt sie je Bild; hier vor dem ersten Bild von Hand)
                lauf = g.weiter(DT, tS, bl);
                double ab = lauf == null ? Double.NaN : abstand(hd, g.ost, g.nord);
                pruefe(lauf != null && g.steht && ab >= Buehne.GANG_BUS + 0.30 - 1e-6 && ab <= Buehne.GANG_BUS + 3, "FG3: im Wagen abgesetzt steht die Person daneben (m von der Achse)", String.format(Locale.GERMAN, "%.2f", ab),
                        String.format(Locale.GERMAN, "%.2f … %.2f", Buehne.GANG_BUS + 0.30, Buehne.GANG_BUS + 3));
                // quer auf den Wagen zu
                double qx = -(gs.vorn[1] - gs.hinten[1]), qy = gs.vorn[0] - gs.hinten[0], ql = Math.hypot(qx, qy);
                qx /= ql;
                qy /= ql;
                b.zuFuss(mx + 5 * qx, my + 5 * qy, (Math.toDegrees(Math.atan2(-qx, -qy)) + 360) % 360, -3, 60);
                g = b.gehblick();
                g.welt.hindernisse = hd;
                lauf = g.weiter(DT, tS, bl);
                g.vorgabe = new double[] {1, 0, 0};
                double nah = Double.MAX_VALUE;
                for (int i = 0; i < 300 && lauf != null; i++) {
                    g.welt.hindernisse = hd;
                    Blick x = g.weiter(DT, tS, lauf);
                    if (x != null) lauf = x;
                    nah = Math.min(nah, abstand(hd, g.ost, g.nord));
                }
                g.vorgabe = null;
                var mf = b.gangReichweite();
                pruefe(nah >= Buehne.GANG_BUS + 0.30 - 1e-6 && nah < Buehne.GANG_BUS + 1.5, "FG3: quer auf den Wagen zu bleibt die Person davor (kleinster Abstand zur Achse, m)", String.format(Locale.GERMAN, "%.3f; %s", nah, g.sperre),
                        String.format(Locale.GERMAN, "≥ %.2f", Buehne.GANG_BUS + 0.30));
                pruefe(mf != null && "kutsche".equals(mf.art()), "FG3: zum Mitfahren bleibt der Pferdebus da (F am Bock)", String.valueOf(mf), "Pferdebus");
                b.zuFussEnde();
            }

            // ---------------------------------------------------------------- Strom im Landunter (Prüfstein 8)
            if (sturm != null) {
                System.out.println();
                System.out.println("Strom im Landunter (" + sturm.name + ")");
                b.oeffne(sturm);
                long st = b.uhr().start.toEpochMilli();
                double t23 = (Instant.parse("2026-10-25T23:00:00Z").toEpochMilli() - st) / 1000.0;
                b.standbild(bl, t23);
                double[] uv = b.stromAm(t23, 469600, 6046900);
                for (int i = 0; i < 100 && uv == null; i++) {                    // der Strom am Ort wird in einem eigenen Faden gelesen
                    Thread.sleep(50);
                    uv = b.stromAm(t23, 469600, 6046900);
                }
                double v = uv == null ? Double.NaN : Math.hypot(uv[0], uv[1]);
                pruefe(Math.abs(v - 0.38) <= 0.05, "FG3: Strom an der Fenne (469600 6046900) am 25.10. um 23:00 UTC (m/s)", String.format(Locale.GERMAN, "%.2f", v), "0,38 ± 0,05");
                double[] rd = b.stromAm(t23, 470850, 6046542.5);
                for (int i = 0; i < 40 && rd == null; i++) {
                    Thread.sleep(50);
                    rd = b.stromAm(t23, 470850, 6046542.5);
                }
                double vr = rd == null ? 0 : Math.hypot(rd[0], rd[1]);
                pruefe(!(vr > 0.02), "FG3: auf dem Ringdeich der Hanswarft bleibt der Strom 0 (dort ist es trocken)", String.format(Locale.GERMAN, "%.2f", vr), "0");
            }
        }
        System.out.printf(Locale.GERMAN, "%n%d Prüfsteine, %s. Laufzeit %.0f s.%n", steine, verstoesse == 0 ? "alles in Ordnung" : verstoesse + " Verstöße", (System.nanoTime() - n0) / 1e9);
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    /** Geht n Bilder und gibt {Tempo im Mittel, Soll aus der Steigung je Bild mit dem Wind von vorn (negativ)} zurück. */
    static double[] gehe(Gehblick g, Blick lauf, double t, int n, double wind) {
        double w0 = g.weg, soll = 0;
        Blick b = lauf;
        for (int i = 0; i < n; i++) {
            Blick x = g.weiter(DT, t, b);
            if (x != null) b = x;
            soll += Tempo.imWind(g.geher.steigung, false, g.geher.belag.faktor, wind, g.geher.masse) / n;
        }
        return new double[] {(g.weg - w0) / (n * DT), soll};
    }

    /** Kleinster Abstand des Orts zu den Achsen der Hindernisse (m). */
    static double abstand(double[][] h, double o, double n) {
        double m = Double.MAX_VALUE;
        if (h == null) return m;
        for (double[] z : h)
            for (int i = 0; i + 3 < z.length - 1; i += 2) {
                double dx = z[i + 2] - z[i], dy = z[i + 3] - z[i + 1], l2 = dx * dx + dy * dy;
                double t = l2 > 0 ? Math.max(0, Math.min(1, ((o - z[i]) * dx + (n - z[i + 1]) * dy) / l2)) : 0;
                m = Math.min(m, Math.hypot(z[i] + t * dx - o, z[i + 1] + t * dy - n));
            }
        return m;
    }

    static String uhr(long start, double t) { return Instant.ofEpochMilli(start + Math.round(1000 * t)).toString().substring(11, 16); }

    /** Die Uhrzeit in der Zone der Bühne (Europe/Berlin), wie die Zeile des Gehblicks sie nennt. */
    static String uhrOrt(long start, double t) {
        return java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(java.time.ZoneId.of("Europe/Berlin")).format(Instant.ofEpochMilli(start + Math.round(1000 * t)));
    }

    static void pruefe(boolean ok, String was, String ist, String soll) {
        steine++;
        if (!ok) verstoesse++;
        System.out.println((ok ? "  ok     " : "  FEHLT  ") + was + ": " + ist + "  [" + soll + "]");
    }
}
