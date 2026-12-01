package com.dan.lauf.demo;

import com.dan.core.raum.Blick;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Bordkamera;
import com.dan.lauf.Buehne;
import com.dan.lauf.Flotte;
import com.dan.lauf.Gehblick;
import com.dan.lauf.Kutschblick;
import com.dan.lauf.Kutschen;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;

import java.io.File;
import java.time.Instant;
import java.util.Locale;

/**
 * Prüfung des Mitfahrens mit der Bühne und der Karte, ohne Fenster (HalligHooge Werkbuch 194, Abschnitt 4; F328 A, F329 A;
 * Grenzen vor der Messung), im Szenario {@code ruhig} am 30.10.2026:
 * <ul>
 * <li><b>Bock:</b> Steht ein Pferdebus an einem Halt, ist er näher als die Reichweite zum Mitfahren da, weiter weg nicht;
 * {@code einsteigen} setzt den Kutschblick; {@code aussteigen} stellt die Person neben den Wagen (auf 4 m, begehbar).
 * Fährt er, ist er nicht zum Mitfahren da, und absteigen geht nicht.</li>
 * <li><b>Fähre</b> (die Hochwasser des Tags gibt die Prüfung der Flotte von Hand; ohne Fenster fehlt der Bühne die Reihe des
 * Pegels): Liegt sie am Anleger von Hooge, ist sie für die Person auf dem Anleger näher als die Reichweite zum
 * Mitfahren da, am Landende des Anlegers nicht; {@code einsteigen} setzt die Bordkamera; von Bord geht es an den Ort des
 * Einstiegs (auf 1,5 m). Fährt sie ab, geht es nicht von Bord, mit {@code zurueck} doch, an den Ort des Einstiegs.</li>
 * <li><b>Führen mit der Karte:</b> {@code gehezu} vom Anleger zur Hanswarft findet einen Weg (auch mit dem Wasser der
 * Bühne in der Suche).</li>
 * </ul>
 * <pre>MitfahrtCheck [--szenen …\Hooge.szenen]</pre>
 */
public final class MitfahrtCheck {
    static final int B = 480, H = 270;
    static final double DT = 1.0 / 30;
    static int steine, verstoesse;

    public static void main(String[] args) throws Exception {
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen";
        for (int i = 0; i < args.length; i++) if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
        Szenen sz = Szenen.lies(new File(datei));
        Szenario ruhig = null;
        for (Szenario x : sz.szenarien()) if (x.schluessel.equals("ruhig")) ruhig = x;
        Ansicht fa = sz.ansicht("fuss_anleger"), ff = sz.ansicht("fuss_faehre"), hw = sz.ansicht("fuss_hanswarft");
        long n0 = System.nanoTime();
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(ruhig);
            long start = b.uhr().start.toEpochMilli();
            System.out.printf(Locale.GERMAN, "MitfahrtCheck – %s%n", ruhig.name);
            Blick bl = new Blick();
            fa.setze(bl, b.gelaende, null, null);
            bl.groesse(B, H);
            double t12 = (Instant.parse("2026-10-30T12:00:00Z").toEpochMilli() - start) / 1000.0;
            b.standbild(bl, t12);

            // ---------------------------------------------------------------- Führen mit der Karte
            System.out.println();
            System.out.println("Geführt gehen mit der Karte");
            b.zuFuss(fa.ost, fa.nord, 200, -3, 60);
            Gehblick g = b.gehblick();
            Blick lauf = g.weiter(DT, t12, bl);
            b.gehezu(hw.ost, hw.nord);
            long w0 = System.nanoTime();
            lauf = g.weiter(DT, t12, lauf);
            while (g.sucht && System.nanoTime() - w0 < 60e9) {
                lauf = g.weiter(DT, t12, lauf);
                Thread.sleep(5);
            }
            String m = g.meldung;
            pruefe(g.fuehrt && m != null && m.startsWith("Weg zu Fuß"), "FG2: gehezu vom Anleger zur Hanswarft, mit dem Wasser der Bühne in der Suche", String.valueOf(m), "Weg zu Fuß: …");
            System.out.printf(Locale.GERMAN, "  info   Rechenzeit der Suche: %.0f ms%n", g.suchMs);
            for (int i = 0; i < 300; i++) lauf = g.weiter(DT, t12, lauf);
            pruefe(g.fuehrt && g.tempo > 1.0 && g.weg > 10, "FG2: 10 s geführt gegangen (m/s, m)", String.format(Locale.GERMAN, "%.2f, %.1f; %s", g.tempo, g.weg, g.text()), "> 1,0; > 10");
            b.zuFussEnde();

            // ---------------------------------------------------------------- Bock
            System.out.println();
            System.out.println("Auf den Bock (F328 A)");
            Kutschen k = b.kutschen();
            if (k == null) pruefe(false, "FG2: Pferdebusse im Szenario", "keine", "da");
            else {
                double tS = Double.NaN, tF = Double.NaN;
                int nr = -1;
                for (int min = 0; min <= 180 && Double.isNaN(tS); min += 2) {
                    double tt = t12 + 60 * min;
                    b.kutschenStand(tt);
                    for (int i = 0; i < k.gespanne.length && nr < 0; i++)
                        if (k.sichtbar(i) && k.steht(i)) {
                            nr = i;
                            tS = tt;
                        }
                }
                for (int min = 0; min <= 240 && nr >= 0 && Double.isNaN(tF); min += 1) {
                    double tt = tS + 60 * min;
                    b.kutschenStand(tt);
                    if (k.sichtbar(nr) && !k.steht(nr)) tF = tt;
                }
                if (nr < 0) pruefe(false, "FG2: ein Pferdebus steht an einem Halt (12:00 bis 15:00 UTC)", "keiner", "einer");
                else {
                    b.kutschenStand(tS);
                    double[] kb = k.gespanne[nr].kutschblick();
                    System.out.printf(Locale.GERMAN, "  info   Pferdebus %d steht um %s am Halt %s, Bock bei %.1f %.1f; er fährt um %s%n", nr + 1, uhr(start, tS), k.halt(nr), kb[0], kb[1],
                            Double.isNaN(tF) ? "–" : uhr(start, tF));
                    double rx = Math.cos(kb[3]), ry = -Math.sin(kb[3]);          // rechts vom Wagen
                    // weiter weg als die Reichweite
                    lauf = setze(b, kb[0] + 30 * rx, kb[1] + 30 * ry, tS, bl);
                    Gehblick fern = b.gehblick();
                    double dFern = fern == null ? Double.NaN : Math.hypot(fern.ost - kb[0], fern.nord - kb[1]);
                    pruefe(fern != null && dFern > 8 && b.gangReichweite() == null, "FG2: weiter als 8 m vom Bock ist nichts zum Mitfahren da (m)", String.format(Locale.GERMAN, "%.1f, %s", dFern, b.gangReichweite()), "> 8; nichts");
                    // in Reichweite
                    lauf = setze(b, kb[0] + 3.5 * rx, kb[1] + 3.5 * ry, tS, bl);
                    Gehblick nah = b.gehblick();
                    double dNah = nah == null ? Double.NaN : Math.hypot(nah.ost - kb[0], nah.nord - kb[1]);
                    Buehne.Mitfahrt mf = b.gangReichweite();
                    pruefe(nah != null && dNah <= 8 && mf != null && "kutsche".equals(mf.art()) && mf.nummer() == nr + 1, "FG2: näher als 8 m am Bock des stehenden Pferdebusses (m)",
                            String.format(Locale.GERMAN, "%.1f, %s", dNah, mf), "≤ 8; Pferdebus " + (nr + 1));
                    String f = b.einsteigen();
                    pruefe(f == null && b.mitfahrt() != null && b.bordKamera() instanceof Kutschblick, "FG2: einsteigen setzt den Kutschblick", f == null ? String.valueOf(b.mitfahrt()) : f, "Mitfahrt, Kutschblick");
                    Blick auf = b.bordKamera() == null ? null : b.bordKamera().weiter(DT, tS, bl);
                    pruefe(auf != null && Math.hypot(auf.ost - kb[0], auf.nord - kb[1]) < 0.5, "FG2: das Auge sitzt auf dem Bock (m neben dem Bock)", auf == null ? "kein Blick" : String.format(Locale.GERMAN, "%.2f", Math.hypot(auf.ost - kb[0], auf.nord - kb[1])),
                            "< 0,5");
                    if (!Double.isNaN(tF)) {
                        b.kutschenStand(tF);
                        f = b.aussteigen(false);
                        pruefe(f != null && b.mitfahrt() != null, "FG2: in der Fahrt geht absteigen nicht", String.valueOf(f), "ein Grund, die Mitfahrt bleibt");
                        f = b.aussteigen(true);
                        pruefe(f != null && b.mitfahrt() != null, "FG2: auch Esc steigt in der Fahrt nicht ab", String.valueOf(f), "ein Grund, die Mitfahrt bleibt");
                    } else System.out.println("  info   keine Fahrt in vier Stunden nach dem Halt: Absteigen in der Fahrt nicht geprüft");
                    b.kutschenStand(tS);
                    f = b.aussteigen(false);
                    Gehblick ab = b.gehblick();
                    if (ab != null) ab.weiter(DT, tS, bl);
                    double dAb = ab == null ? Double.NaN : Math.hypot(ab.ost - kb[0], ab.nord - kb[1]);
                    pruefe(f == null && ab != null && ab.steht && b.mitfahrt() == null && dAb <= 4 && dAb >= 1, "FG2: im Stand absteigen stellt die Person neben den Wagen (m vom Bock)",
                            f != null ? f : String.format(Locale.GERMAN, "%.1f, %s", dAb, ab == null ? "kein Gehblick" : ab.untergrund), "1 … 4");
                    if (!Double.isNaN(tF)) {
                        b.kutschenStand(tF);
                        double[] kf = k.gespanne[nr].kutschblick();
                        setze(b, kf[0] + 3.5 * Math.cos(kf[3]), kf[1] - 3.5 * Math.sin(kf[3]), tF, bl);
                        pruefe(b.gangReichweite() == null, "FG2: neben dem fahrenden Pferdebus ist nichts zum Mitfahren da", String.valueOf(b.gangReichweite()), "nichts");
                    }
                    b.zuFussEnde();
                }
            }

            // ---------------------------------------------------------------- Fähre
            System.out.println();
            System.out.println("Auf die Fähre (F329 A)");
            Flotte fl = b.flotte();
            int fn = -1;
            if (fl != null) for (int i = 0; i < fl.schwimmer.size(); i++) if ("faehre".equals(fl.schwimmer.get(i).angabe.art)) fn = i;
            if (fn < 0 || ff == null) pruefe(false, "FG2: Fähre im Szenario und Ansicht fuss_faehre", fn < 0 ? "keine Fähre" : "Ansicht fehlt", "beide da");
            else {
                Flotte.Schwimmer s = fl.schwimmer.get(fn);
                // ohne Fenster kennt die Bühne die Reihe des Pegels nicht, die Fähre nach der Tide läge immer (Lauf FG2): die
                // Hochwasser des Tags von Hand, wie sie die Zeitleiste der Anwendung zeigt (03:25 und 15:45 MEZ)
                fl.hochwasser(new double[] {Instant.parse("2026-10-30T02:25:00Z").toEpochMilli(), Instant.parse("2026-10-30T14:45:00Z").toEpochMilli()});
                double tL = Double.NaN, tA = Double.NaN;
                double t10 = t12 - 2 * 3600;
                StringBuilder gang = new StringBuilder();
                String alt = "", alt2 = "";
                for (int min = 0; min <= 480 && Double.isNaN(tA); min += 5) {
                    double tt = t10 + 60 * min;
                    String ph = phase(b, fl, s, bl, tt);
                    String kurz = ph == null ? "–" : ph.split(",")[0];
                    if (!kurz.equals(alt)) gang.append(gang.length() == 0 ? "" : ", ").append(uhr(start, tt)).append(' ').append(kurz);
                    alt = kurz;
                    if (ph != null && ph.startsWith("LIEGT") && Double.isNaN(tL) && !alt2.isEmpty() && !alt2.startsWith("LIEGT")) tL = tt;
                    alt2 = ph == null ? "–" : ph;
                    if (ph != null && ph.startsWith("FAEHRT_AB") && !Double.isNaN(tL)) tA = tt;
                }
                System.out.println("  info   " + s.angabe.titel + " am 30.10. (UTC): " + gang);
                if (Double.isNaN(tL)) pruefe(false, "FG2: die Fähre liegt am Anleger (10:00 bis 18:00 UTC)", "nie", "einmal");
                else {
                    phase(b, fl, s, bl, tL + 600);
                    double tB = tL + 600;
                    double[] z = s.angabe.festZahlen;
                    lauf = setze(b, ff.ost, ff.nord, tB, bl);
                    Gehblick auf = b.gehblick();
                    double dR = auf == null ? Double.NaN : Math.hypot(auf.ost - z[0], auf.nord - z[1]);
                    Buehne.Mitfahrt mf = b.gangReichweite();
                    pruefe(auf != null && "Anleger".equals(auf.deck) && dR <= 15 && mf != null && "schiff".equals(mf.art()) && mf.nummer() == fn,
                            "FG2: auf dem Anleger, näher als 15 m an der Rampe der liegenden Fähre (Deck, m)", String.format(Locale.GERMAN, "%s, %.1f, %s", auf == null ? "–" : auf.deck, dR, mf), "Anleger; ≤ 15; die Fähre");
                    double eo = auf == null ? ff.ost : auf.ost, en = auf == null ? ff.nord : auf.nord;
                    Blick ab = auf == null ? null : auf.weiter(DT, tB, lauf);
                    pruefe(ab != null && Math.abs(ab.hoehe - auf.geher.boden() - 1.70) <= 0.05 && auf.geher.boden() > 2, "FG2: Auge über dem Deck des Fähranlegers (m; Deck m NHN)",
                            ab == null ? "kein Blick" : String.format(Locale.GERMAN, "%.2f; %.2f", ab.hoehe - auf.geher.boden(), auf.geher.boden()), "1,70 ± 0,05; > 2");
                    // am Landende des Anlegers: zu weit
                    setze(b, 471302, 6047978, tB, bl);
                    Gehblick land = b.gehblick();
                    pruefe(land != null && b.gangReichweite() == null, "FG2: am Landende des Anlegers ist die Fähre nicht in Reichweite (m von der Rampe)",
                            land == null ? "kein Gehblick" : String.format(Locale.GERMAN, "%.1f, %s", Math.hypot(land.ost - z[0], land.nord - z[1]), b.gangReichweite()), "> 15; nichts");
                    setze(b, eo, en, tB, bl);
                    String f = b.einsteigen();
                    pruefe(f == null && b.mitfahrt() != null && b.bordKamera() instanceof Bordkamera, "FG2: einsteigen setzt die Bordkamera", f == null ? String.valueOf(b.mitfahrt()) : f, "Mitfahrt, Bordkamera");
                    f = b.aussteigen(false);
                    Gehblick zur = b.gehblick();
                    if (zur != null) zur.weiter(DT, tB, bl);
                    double dE = zur == null ? Double.NaN : Math.hypot(zur.ost - eo, zur.nord - en);
                    pruefe(f == null && zur != null && dE <= 1.5 && "Anleger".equals(zur.deck), "FG2: am Anleger von Bord: zurück am Ort des Einstiegs (m)", f != null ? f : String.format(Locale.GERMAN, "%.2f, %s", dE, zur == null ? "–" : zur.deck),
                            "≤ 1,5; Anleger");
                    if (!Double.isNaN(tA)) {
                        f = b.einsteigen();
                        String ph = phase(b, fl, s, bl, tA + 120);
                        String f1 = b.aussteigen(false);
                        boolean bleibt = b.mitfahrt() != null;
                        String f2 = b.aussteigen(true);
                        zur = b.gehblick();
                        if (zur != null) zur.weiter(DT, tA + 120, bl);
                        dE = zur == null ? Double.NaN : Math.hypot(zur.ost - eo, zur.nord - en);
                        pruefe(f == null && ph != null && ph.startsWith("FAEHRT_AB") && f1 != null && bleibt, "FG2: unterwegs geht es nicht von Bord (Phase)", ph + "; " + f1, "FAEHRT_AB; ein Grund, die Mitfahrt bleibt");
                        pruefe(f2 == null && zur != null && dE <= 1.5 && b.mitfahrt() == null, "FG2: Esc unterwegs setzt auf den Anleger zurück (m vom Einstieg)", f2 != null ? f2 : String.format(Locale.GERMAN, "%.2f", dE), "≤ 1,5");
                        setze(b, eo, en, tA + 120, bl);
                        pruefe(b.gangReichweite() == null, "FG2: ist die Fähre fort, ist auf dem Anleger nichts zum Mitfahren da", String.valueOf(b.gangReichweite()), "nichts");
                    } else System.out.println("  info   keine Abfahrt bis 18:00 UTC: von Bord unterwegs nicht geprüft");
                    b.zuFussEnde();
                }
            }
        }
        System.out.printf(Locale.GERMAN, "%n%d Prüfsteine, %s. Laufzeit %.0f s.%n", steine, verstoesse == 0 ? "alles in Ordnung" : verstoesse + " Verstöße", (System.nanoTime() - n0) / 1e9);
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    /** Setzt die Person zu Fuß ab und rechnet ein Bild des Gehblicks; gibt seinen Blick. */
    static Blick setze(Buehne b, double ost, double nord, double t, Blick bl) {
        b.zuFuss(ost, nord, 0, -3, 60);
        Gehblick g = b.gehblick();
        Blick x = g == null ? null : g.weiter(DT, t, bl);
        return x != null ? x : bl;
    }

    /** Die Phase des Schiffs zur Zeit t: Stände laden, die Flotte neu setzen, drei Bilder rechnen. */
    static String phase(Buehne b, Flotte f, Flotte.Schwimmer s, Blick bl, double t) throws InterruptedException {
        b.standbild(bl, t);
        f.neuSetzen();
        for (int i = 0; i < 3; i++) {
            b.flotteBild(t + i * DT, 1, DT);
            f.warte();
        }
        return s.phase();
    }

    static String uhr(long start, double t) { return Instant.ofEpochMilli(start + Math.round(1000 * t)).toString().substring(11, 16); }

    static void pruefe(boolean ok, String was, String ist, String soll) {
        steine++;
        if (!ok) verstoesse++;
        System.out.println((ok ? "  ok     " : "  FEHLT  ") + was + ": " + ist + "  [" + soll + "]");
    }
}
