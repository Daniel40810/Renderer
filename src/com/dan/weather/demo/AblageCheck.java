package com.dan.weather.demo;

import com.dan.weather.Scenario;
import com.dan.weather.Weather;
import com.dan.weather.db.Ablage;
import com.dan.weather.db.Aufzeichner;
import com.dan.weather.db.Dateiablage;
import com.dan.weather.db.Datenbank;
import com.dan.weather.db.Einrichten;
import com.dan.weather.db.Skript;
import com.dan.weather.db.Stand;
import com.dan.weather.db.Wiedergabe;
import com.dan.weather.db.Zugang;
import com.dan.weather.live.LiveQuelle;
import com.dan.weather.live.Ort;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Prüfung der Ablage (Wetter-Werkbuch 6, W3; WF22–WF27 A).
 * <ol>
 * <li><b>Ohne Datenbank:</b> die Skripte zerfallen richtig und passen zueinander (Spalten, Parameter, Synonyme, Freigabe),
 * Regiebücher als Text hin und zurück, die Dateiablage mit Orten, Szenarien, einer Aufzeichnung über einen Sturmtag
 * (Stand alle 5 min, rohe Antworten), Wiedergabe als Quelle der Regie, Aufräumen nach Tagen, der Zugang aus dem Skript des
 * Admins, die Wahl der Ablage (Datei, wenn die Datenbank nicht geht).</li>
 * <li><b>Mit Datenbank</b> ({@code --db}): Einrichten als WETTER, dieselbe Aufzeichnung in der Datenbank und zurück, gleich
 * den Dateien; mit {@code --als <db.properties>} WETTER aus einem anderen Schema (wie MDSYS).</li>
 * </ol>
 * <pre>AblageCheck [--db] [--als …\db.properties] [--attest datei.md]</pre>
 */
public final class AblageCheck {
    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private final List<String> lines = new ArrayList<>();
    private int bad;

    public static void main(String[] a) throws Exception {
        boolean db = false;
        String attest = null, als = null;
        for (int i = 0; i < a.length; i++) {
            if (a[i].equals("--db")) db = true;
            else if (a[i].equals("--attest") && i + 1 < a.length) attest = a[++i];
            else if (a[i].equals("--als") && i + 1 < a.length) als = a[++i];
        }
        AblageCheck c = new AblageCheck();
        try {
            c.ohneDatenbank();
            if (db) c.mitDatenbank(als == null ? null : new File(als));
        } catch (Throwable e) {
            c.check(false, "Ausnahme: " + e);
            e.printStackTrace();
        }
        c.lines.add(c.bad == 0 ? "Alles in Ordnung." : c.bad + " Fehler.");
        for (String l : c.lines) System.out.println(l);
        if (attest != null) {
            File f = new File(attest);
            if (f.getAbsoluteFile().getParentFile() != null) f.getAbsoluteFile().getParentFile().mkdirs();
            StringBuilder b = new StringBuilder("# Wetter W3 – AblageCheck\n\nStand " + Instant.now().atZone(ZONE).toLocalDateTime().withNano(0)
                    + (db ? ", mit Datenbank" : ", ohne Datenbank") + ".\n\n```\n");
            for (String l : c.lines) b.append(l).append('\n');
            b.append("```\n");
            Files.writeString(f.toPath(), b.toString(), StandardCharsets.UTF_8);
        }
        System.exit(c.bad == 0 ? 0 : 1);
    }

    private void check(boolean ok, String what) {
        lines.add((ok ? "  ok    " : "  FEHLER") + " " + what);
        if (!ok) bad++;
    }

    private void info(String what) { lines.add("  info   " + what); }

    private static String f(String fmt, Object... a) { return String.format(Locale.GERMAN, fmt, a); }

    // ================================================================== ohne Datenbank

    void ohneDatenbank() throws Exception {
        lines.add("Teil 1: ohne Datenbank");
        // ------------------------------------------------ Skripte
        int[] soll = {16, 2, 2, 9};
        boolean zahl = true;
        StringBuilder zz = new StringBuilder();
        for (int i = 0; i < Einrichten.SKRIPTE.length; i++) {
            List<Skript.Anweisung> l = Skript.zerlegen(Einrichten.skript(Einrichten.SKRIPTE[i]));
            zz.append(Einrichten.SKRIPTE[i]).append(' ').append(l.size()).append("  ");
            zahl &= l.size() == soll[i];
        }
        List<Skript.Anweisung> api = Skript.zerlegen(Einrichten.skript("02_api.sql")), dba = Skript.zerlegen(Einrichten.skript("00_dba.sql"));
        zahl &= api.get(0).plsql() && api.get(1).plsql() && dba.size() == 11 && dba.get(1).plsql();
        check(zahl, "Skripte zerfallen in Anweisungen: " + zz + "00_dba.sql " + dba.size() + " (Paket und Rumpf als PL/SQL)");
        String t01 = Einrichten.skript("01_tabellen.sql"), t02 = Einrichten.skript("02_api.sql"), t00 = Einrichten.skript("00_dba.sql"),
                t04 = Einrichten.skript("04_freigabe.sql");
        boolean spalten = true, param = true;
        int letzte = -1;
        String kopf = t02.substring(t02.indexOf("PROCEDURE STAND_SCHREIBEN"));
        for (String n : List.of("wind", "richtung", "boeigkeit", "boe", "bedeckung", "hoch", "wolke", "regen", "sicht", "nebel", "druck", "tendenz",
                "temperatur", "feuchte", "duenung", "gewitter", "schnee", "hagel", "naesse")) {
            spalten &= t01.contains("\n  " + n.toUpperCase(Locale.ROOT) + " NUMBER");
            int p = kopf.indexOf("P_" + n.toUpperCase(Locale.ROOT) + " NUMBER");
            param &= p > letzte;
            letzte = p;
        }
        check(spalten && param, "Stand: 19 Größen als Spalten von WE_STAND und in derselben Folge als Parameter von WETTER_API.STAND_SCHREIBEN");
        boolean syn = true, frei = true;
        for (String o : Einrichten.OEFFENTLICH) {
            syn &= t00.contains("PUBLIC SYNONYM " + o + " FOR WETTER." + o + ";");
            frei &= t04.contains(" ON " + o + " TO PUBLIC;");
        }
        check(syn && frei, f("wie MDSYS: %d öffentliche Synonyme (00_dba.sql) und %d Freigaben für PUBLIC (04_freigabe.sql), dieselben Namen",
                Einrichten.OEFFENTLICH.length, Einrichten.OEFFENTLICH.length));
        check(!t04.contains("INSERT") && !t04.contains("UPDATE") && !t04.contains("DELETE") && t04.contains("EXECUTE ON WETTER_API"),
                "Freigabe nur lesen; schreiben nur über WETTER_API");
        check(t01.contains("INTERVAL (NUMTODSINTERVAL(1, 'DAY'))") && t02.contains("DROP PARTITION") && t00.contains("QUOTA 2G"),
                "Wachstumsgrenze: rohe Antworten in Tagesfächern, AUFRAEUMEN wirft Fächer weg, Quota 2 GB");
        check(!t01.contains("IDENTITY") && t01.split("CREATE SEQUENCE").length - 1 == 4 && t01.split("CREATE OR REPLACE TRIGGER").length - 1 == 4,
                "Autoinkrement über Sequence und Trigger (kein IDENTITY): 4 und 4");

        // ------------------------------------------------ Regiebücher als Text
        int gleich = 0;
        for (Scenario s : Scenario.all()) {
            Ablage.Szenariobuch b = new Ablage.Szenariobuch(s, "Hallig Hooge", "WINTER", "APP");
            Ablage.Szenariobuch z = Dateiablage.szenarioAus(Dateiablage.szenarioText(b));
            Scenario r = z.szenario();
            boolean g = r.name().equals(s.name()) && r.steps().size() == s.steps().size() && Math.abs(r.hours() - s.hours()) < 1e-9
                    && Math.abs(r.startHour() - s.startHour()) < 1e-6 && Math.abs(r.lapse() - s.lapse()) < 1e-9 && "Hallig Hooge".equals(z.ort())
                    && "WINTER".equals(z.jahreszeit()) && "APP".equals(z.quelle());
            for (int i = 0; g && i < s.steps().size(); i++) {
                Scenario.Step x = s.steps().get(i), y = r.steps().get(i);
                g = x.phase() == y.phase() && x.text().equals(y.text());
                for (Weather.Var v : Weather.Var.values()) {
                    double p = x.value(v), q = y.value(v);
                    g &= Double.isNaN(p) ? Double.isNaN(q) : Math.abs(p - q) < 1e-6;
                }
            }
            if (g) gleich++;
        }
        check(gleich == Scenario.all().size(), f("Regiebücher mit Kopf (Ort, Jahreszeit, Quelle) als Text hin und zurück: %d von %d gleich", gleich, Scenario.all().size()));

        // ------------------------------------------------ Dateiablage
        File tmp = Files.createTempDirectory("wetter_ablage").toFile();
        try (Dateiablage d = new Dateiablage(new File(tmp, "ablage"))) {
            pruefeAblage(d, "Dateien");
            // Aufräumen nach Tagen
            double alt = System.currentTimeMillis() / 1000.0 - 20 * 86400, neu = System.currentTimeMillis() / 1000.0 - 3600;
            long id = d.aufzeichnungBeginnen(null, "PRUEFUNG", "Aufräumen", alt, 300);
            d.roh(id, alt, "alt", "{}");
            d.roh(id, neu, "neu", "{}");
            int vor = d.rohe(id), weg = d.aufraeumen(14), nach = d.rohe(id);
            check(vor == 2 && weg == 1 && nach == 1, f("Aufräumen (14 Tage): %d rohe Antworten, %d Tag weg, %d bleibt (die junge)", vor, weg, nach));
            d.aufzeichnungLoeschen(id);
            check(d.aufzeichnungen().stream().noneMatch(x -> x.id() == id) && d.rohe(id) == 0, "Aufzeichnung löschen: Kopf, Stände und rohe Antworten weg");
        }
        // ------------------------------------------------ Zugang
        File zo = Files.createTempDirectory("wetter_zugang").toFile();
        File skript = new File(zo, "WETTER.sql");
        Files.writeString(skript.toPath(), "BEGIN\n    -- Oracle21C\n\t\tmanage_user('WETTER', 'probe');\nEND;", StandardCharsets.UTF_8);
        File wp = Zugang.ausSkript(skript, zo);
        Zugang z = Zugang.lies(zo);
        check(z != null && z.user.equals("WETTER") && z.datenbankGewollt() && z.kurz().equals("WETTER@localhost:1521/PDBORCL") && z.rohTage == 14
                        && Files.readString(wp.toPath()).contains("password=probe"),
                "Zugang aus dem Skript des Admins (manage_user): " + (z == null ? "–" : z.kurz()) + ", Ablage Datenbank, 14 Tage");
        Files.writeString(skript.toPath(), "manage_user('WETTER', 'anders');", StandardCharsets.UTF_8);
        Zugang.ausSkript(skript, zo);
        check(Files.readString(wp.toPath()).contains("password=probe"), "steht das Passwort schon in wetter.properties, bleibt die Datei");
        // ------------------------------------------------ Wahl der Ablage
        File leer = Files.createTempDirectory("wetter_leer").toFile();
        try (Ablage a = Ablage.oeffnen(leer)) { check(!a.datenbank(), "ohne wetter.properties: Dateien (" + a.name() + ")"); }
        Files.writeString(new File(leer, Zugang.DATEI).toPath(), "url=jdbc:oracle:thin:@//127.0.0.1:1/NICHTS\nuser=WETTER\npassword=x\nablage=datenbank\n");
        long t0 = System.nanoTime();
        Zugang.letzterFehler = null;
        try (Ablage a = Ablage.oeffnen(leer)) {
            double s = (System.nanoTime() - t0) / 1e9;
            check(!a.datenbank() && Zugang.letzterFehler != null && s < 10,
                    f("Datenbank nicht erreichbar: Dateien nach %.1f s, Grund: %s", s, Zugang.letzterFehler));
        }
        System.setProperty("wetter.ablage", "dateien");
        try (Ablage a = Ablage.oeffnen(zo)) { check(!a.datenbank(), "-Dwetter.ablage=dateien schaltet die Datenbank ab"); }
        System.clearProperty("wetter.ablage");
    }

    /** Orte, Szenarien, eine Aufzeichnung über 6 h des Sturmtags, Wiedergabe – für jede Ablage gleich. */
    void pruefeAblage(Ablage d, String was) throws Exception {
        // Orte: Hooge verschieben und zurück (kein Probeort, der in der Datenbank liegen bliebe)
        Ort h = Ort.HOOGE;
        d.ort(h);
        d.ort(new Ort(h.name(), h.breite() + 0.5, h.laenge(), "Prüfung, verschoben"));
        List<Ort> orte = d.orte();
        long n = orte.stream().filter(o -> o.name().equals(h.name())).count();
        Ort p = orte.stream().filter(o -> o.name().equals(h.name())).findFirst().orElse(null);
        d.ort(h);
        Ort q = d.orte().stream().filter(o -> o.name().equals(h.name())).findFirst().orElse(null);
        check(n == 1 && p != null && Math.abs(p.breite() - h.breite() - 0.5) < 1e-6 && q != null && Math.abs(q.breite() - h.breite()) < 1e-6
                && h.hinweis().equals(q.hinweis()), was + ": Ort ändern und zurück (" + h.name() + " einmal, neue Lage, alte Lage)");
        // Szenarien
        Scenario s0 = Scenario.hailShower();
        Scenario s1 = new Scenario("Probe " + s0.name(), s0.startHour(), s0.lapse(), s0.steps());
        d.szenario(new Ablage.Szenariobuch(s1, "Hallig Hooge", "SOMMER", "APP"));
        Ablage.Szenariobuch b = d.szenarien().stream().filter(x -> x.name().equals(s1.name())).findFirst().orElse(null);
        check(b != null && b.szenario().steps().size() == s1.steps().size() && "SOMMER".equals(b.jahreszeit()) && "Hallig Hooge".equals(b.ort()),
                was + ": Szenario mit Kopf ablegen und lesen (" + s1.name() + ", " + s1.steps().size() + " Schritte)");
        d.szenarioLoeschen(s1.name());
        check(d.szenarien().stream().noneMatch(x -> x.name().equals(s1.name())), was + ": Szenario löschen");
        // Aufzeichnung: 6 h Sturmtag, Regie in 60-s-Schritten, Stand alle 5 min
        Scenario sd = Scenario.stormDay();
        double t0 = 1796068800;                                             // 30.11.2026 20:00 UTC
        Weather w = new Weather();
        w.start(sd, t0);
        Aufzeichner az = new Aufzeichner(d, "Hallig Hooge", "PRUEFUNG", "Sturmtag 6 h (" + was + ")", t0, 300);
        List<Weather.Snapshot> soll = new ArrayList<>();
        for (double t = t0; t <= t0 + 6 * 3600 + 1e-6; t += 60) {
            Weather.Snapshot s = w.update(t, 60);
            az.stand(s);
            if (Math.abs((t - t0) % 300) < 1e-6) soll.add(s);
        }
        az.roh(t0 + 60, "openmeteo", "{\"latitude\": 54.57, \"minutely_15\": {\"time\": [1, 2]}}");
        az.roh(t0 + 120, "brightsky_jetzt", "{\"weather\": {\"wind_speed_10\": 29.2}}");
        az.warten();
        az.close();
        List<Stand> st = d.staende(az.id);
        double maxW = 0, maxP = 0;
        int lagen = 0;
        for (int i = 0; i < Math.min(st.size(), soll.size()); i++) {
            maxW = Math.max(maxW, Math.abs(st.get(i).wind() - soll.get(i).wind()));
            maxP = Math.max(maxP, Math.abs(st.get(i).druck() - soll.get(i).pressure()));
            if (st.get(i).lage() == soll.get(i).phase()) lagen++;
        }
        check(st.size() == 73 && soll.size() == 73 && maxW < 0.006 && maxP < 0.06 && lagen == 73 && az.fehler() == 0,
                f("%s: Aufzeichnung %d: %d Stände (soll 73: 6 h alle 5 min), Wind ± %.4f m/s, Druck ± %.3f hPa, Lage %d von 73, %d Fehler", was, az.id,
                        st.size(), maxW, maxP, lagen, az.fehler()));
        Ablage.Aufzeichnung kopf = d.aufzeichnungen().stream().filter(x -> x.id() == az.id).findFirst().orElse(null);
        check(kopf != null && kopf.staende() == 73 && Math.abs(kopf.ende() - (t0 + 6 * 3600)) < 1 && d.rohe(az.id) == 2 && "Hallig Hooge".equals(kopf.ort()),
                was + ": Kopf der Aufzeichnung: " + kopf + ", " + d.rohe(az.id) + " rohe Antworten");
        // Wiedergabe als Quelle
        Wiedergabe wg = new Wiedergabe(st, "Probe", 300);
        double t1 = 1800000000;
        wg.ab(t1, Double.NaN);
        double maxV = 0;
        for (int i = 0; i < st.size(); i++) maxV = Math.max(maxV, Math.abs(wg.value(Weather.Var.WIND, t1 + i * 300) - st.get(i).wind()));
        double mitte = wg.value(Weather.Var.TEMPERATURE, t1 + 150), am = 0.5 * (st.get(0).temperatur() + st.get(1).temperatur());
        check(maxV < 1e-9 && Math.abs(mitte - am) < 1e-9 && wg.covers(t1) && wg.covers(t1 + 6 * 3600) && !wg.covers(t1 + 7 * 3600),
                f("%s: Wiedergabe trifft die Stände (± %.1e), dazwischen linear, deckt 6 h", was, maxV));
        Weather r = new Weather();
        r.startLive(wg.ab(t1, Double.NaN), t1);
        double maxR = 0;
        int lageR = 0, k = 0;
        for (double t = t1; t <= t1 + 6 * 3600; t += 60) {
            Weather.Snapshot s = r.update(t, 60);
            if (t >= t1 + 1800 && Math.abs((t - t1) % 1800) < 1e-6) {
                maxR = Math.max(maxR, Math.abs(s.wind() - wg.value(Weather.Var.WIND, t)));
                if (s.phase() == wg.phase(t)) lageR++;
                k++;
            }
        }
        check(maxR < 2.0 && lageR >= k - 1, f("%s: Regie spielt die Aufzeichnung ab (halbstündlich ab 30 min): Wind ± %.2f m/s (Glättung 300 s), Lage %d von %d",
                was, maxR, lageR, k));
        d.aufzeichnungLoeschen(az.id);
    }

    // ================================================================== mit Datenbank

    void mitDatenbank(File als) throws Exception {
        lines.add("Teil 2: mit Datenbank");
        File ordner = LiveQuelle.standardOrdner();
        Zugang z = Zugang.lies(ordner);
        if (z == null) {
            check(false, "Zugang " + new File(ordner, Zugang.DATEI) + " fehlt (Einrichten --zugang-aus …\\WETTER.sql)");
            return;
        }
        Einrichten.Ergebnis e = Einrichten.einrichten(z, ordner);
        for (String l : e.zeilen()) lines.add("         " + l);
        check(e.ok(), f("Einrichten als %s: %d ausgeführt, %d schon da, %d Befunde", z.kurz(), e.ausgefuehrt(), e.vorhanden(), e.fehler()));
        try (Datenbank d = new Datenbank(z)) {
            info("Ablage: " + d.name());
            pruefeAblage(d, "Datenbank");
            int weg = d.aufraeumen(z.rohTage);
            check(weg >= 0, f("Datenbank: AUFRAEUMEN (%d Tage) läuft, %d Fächer weg", z.rohTage, weg));
            check(d.szenarien().size() >= Scenario.all().size() && d.orte().size() >= 8,
                    f("Datenbank: %d Szenarien (davon die %d der Regie), %d Orte", d.szenarien().size(), Scenario.all().size(), d.orte().size()));
        }
        if (als != null) {
            Einrichten.Ergebnis p = Einrichten.pruefenAls(Zugang.lies(als, null));
            for (String l : p.zeilen()) lines.add("         " + l);
            check(p.ok(), "WETTER aus einem anderen Schema (" + als.getName() + "): lesen ohne Vorsatz, schreiben über WETTER_API, kein INSERT");
        }
    }
}
