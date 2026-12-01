package com.dan.weather.db;

import com.dan.weather.Scenario;
import com.dan.weather.live.LiveQuelle;
import com.dan.weather.live.Ort;
import com.dan.weather.live.Orte;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Richtet das Schema WETTER ein (seit Wetter W3, Wetter-Werkbuch 6, WF22 A) und prüft es: führt als WETTER die Skripte
 * {@code /com/dan/weather/db/sql/01_tabellen.sql} … {@code 04_freigabe.sql} der Reihe nach aus, trägt die Startdaten ein
 * (Ausbaustufe, die Orte der Vorgabe und aus {@code orte.txt}, die Szenarien der Regie) und prüft danach Tabellen, Sequenzen,
 * Trigger, Paket, Sichten, die Freigabe für PUBLIC und die öffentlichen Synonyme (die legt der Admin an:
 * {@code 00_dba.sql}, als {@code HalligHooge\db\WETTER_RECHTE.sql}; seit 01.12.2026 legt sie WETTER selbst an, wenn es
 * {@code CREATE PUBLIC SYNONYM} hat, so in PDBORCL). Er löscht nie etwas; was schon da ist, meldet Oracle
 * mit einer bekannten Nummer, das ist kein Fehler.
 * <p>
 * Mit {@code --pruefen-als <db.properties>} meldet er sich zusätzlich als anderes Schema an und prüft, ob es WETTER wie
 * MDSYS nutzen kann: lesen ohne Vorsatz, schreiben über WETTER_API, aber nicht unmittelbar in die Tabellen.
 * <pre>
 * java -cp Renderer.jar;ojdbc11.jar com.dan.weather.db.Einrichten [--zugang-aus …\WETTER.sql] [--pruefen-als …\db.properties] [--ordner …]
 * </pre>
 */
public final class Einrichten {
    public static final String[] SKRIPTE = {"01_tabellen.sql", "02_api.sql", "03_sichten.sql", "04_freigabe.sql"};
    public static final int VERSION = 1;
    /** Oracle-Nummern beim Wiederholen, die nichts bedeuten. */
    public static final Set<Integer> HARMLOS = Set.of(1, 955, 1430, 2260, 2261, 2264, 2275, 1408);
    public static final String[] TABELLEN = {"WE_SCHEMA", "WE_ORT", "WE_SZENARIO", "WE_AUFZEICHNUNG", "WE_STAND", "WE_ROH"};
    public static final String[] SEQUENZEN = {"WE_ORT_SEQ", "WE_SZENARIO_SEQ", "WE_AUFZEICHNUNG_SEQ", "WE_ROH_SEQ"};
    public static final String[] TRIGGER = {"WE_ORT_TRG", "WE_SZENARIO_TRG", "WE_AUFZEICHNUNG_TRG", "WE_ROH_TRG"};
    public static final String[] SICHTEN = {"WE_ORT_V", "WE_AUFZEICHNUNG_V"};
    /** Was alle Schemas sehen (öffentliche Synonyme und Freigabe). */
    public static final String[] OEFFENTLICH = {"WE_SCHEMA", "WE_ORT", "WE_SZENARIO", "WE_AUFZEICHNUNG", "WE_STAND", "WE_ROH", "WE_ORT_V", "WE_AUFZEICHNUNG_V", "WETTER_API"};

    /** Ergebnis: in Ordnung, Zeilen (OK/FEHLT/FEHLER/INFO), ausgeführt, schon da, Fehler. */
    public record Ergebnis(boolean ok, List<String> zeilen, int ausgefuehrt, int vorhanden, int fehler) { }

    private Einrichten() { }

    public static void main(String[] args) throws Exception {
        File ordner = LiveQuelle.standardOrdner(), als = null;
        for (int i = 0; i + 1 < args.length; i++) {
            switch (args[i]) {
                case "--ordner" -> ordner = new File(args[++i]);
                case "--zugang-aus" -> {
                    File f = Zugang.ausSkript(new File(args[++i]), ordner);
                    System.out.println("Zugang: " + f);
                }
                case "--pruefen-als" -> als = new File(args[++i]);
                default -> { }
            }
        }
        Zugang z = Zugang.lies(ordner);
        if (z == null) {
            System.out.println("FEHLT  " + new File(ordner, Zugang.DATEI) + " (anlegen mit --zugang-aus …\\WETTER.sql)");
            System.exit(1);
        }
        Ergebnis e = einrichten(z, ordner);
        for (String s : e.zeilen) System.out.println(s);
        boolean ok = e.ok;
        if (als != null) {
            Ergebnis p = pruefenAls(Zugang.lies(als, null));
            for (String s : p.zeilen) System.out.println(s);
            ok &= p.ok;
        }
        System.out.println(ok ? "Schema WETTER: alles in Ordnung." : "Schema WETTER: " + (e.fehler) + " Befunde.");
        System.exit(ok ? 0 : 1);
    }

    /** Liest ein Skript aus dem Klassenpfad. */
    public static String skript(String name) throws IOException {
        try (InputStream in = Einrichten.class.getResourceAsStream("/com/dan/weather/db/sql/" + name)) {
            if (in == null) throw new IOException("Skript " + name + " fehlt im Klassenpfad");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Richtet ein und prüft (als WETTER); als anderes Schema nur prüfen. */
    public static Ergebnis einrichten(Zugang z, File ordner) {
        List<String> zeilen = new ArrayList<>();
        int run = 0, da = 0, err = 0;
        try (Connection c = z.oeffnen()) {
            String wer = eins(c, "select user from dual");
            zeilen.add("INFO   angemeldet als " + wer + " (" + z.kurz() + "), Oracle " + c.getMetaData().getDatabaseMajorVersion());
            if (!wer.equalsIgnoreCase("WETTER")) {
                zeilen.add("INFO   nicht WETTER: nur prüfen");
            } else {
                Set<String> rechte = namen(c, "select PRIVILEGE from SESSION_PRIVS");
                for (String r : new String[] {"CREATE TABLE", "CREATE SEQUENCE", "CREATE VIEW", "CREATE PROCEDURE", "CREATE TRIGGER"})
                    if (!rechte.contains(r)) {
                        zeilen.add("FEHLT  Recht " + r + " (als Admin: GRANT " + r + " TO WETTER; oder über die Rolle)");
                        err++;
                    }
                for (String s : SKRIPTE) {
                    for (Skript.Anweisung a : Skript.zerlegen(skript(s))) {
                        try (Statement st = c.createStatement()) {
                            st.execute(a.sql());
                            run++;
                        } catch (SQLException e) {
                            if (HARMLOS.contains(e.getErrorCode())) da++;
                            else {
                                err++;
                                zeilen.add("FEHLER " + s + ", Zeile " + a.zeile() + " (" + a.kurz() + "): " + Zugang.erste(e));
                            }
                        }
                    }
                }
                // Übersetzungsfehler der PL/SQL-Teile
                try (Statement st = c.createStatement(); ResultSet r = st.executeQuery("select NAME, TYPE, LINE, POSITION, TEXT from USER_ERRORS order by NAME, TYPE, SEQUENCE")) {
                    while (r.next()) {
                        err++;
                        zeilen.add("FEHLER " + r.getString(1) + " (" + r.getString(2) + ") Zeile " + r.getInt(3) + ":" + r.getInt(4) + ": " + r.getString(5).strip());
                    }
                }
                // seit Lauf W3: die Synonyme zuerst, und ein Fehler in den Startdaten hält die Prüfung nicht auf
                err += synonyme(c, rechte, zeilen);
                try {
                    startdaten(c, ordner, zeilen);
                } catch (Exception e) {
                    err++;
                    zeilen.add("FEHLER Startdaten: " + Zugang.erste(e));
                }
            }
            err += pruefen(c, wer.equalsIgnoreCase("WETTER"), zeilen);
        } catch (Exception e) {
            err++;
            zeilen.add("FEHLER Verbindung als " + z.kurz() + ": " + Zugang.erste(e)
                    + (e.getMessage() != null && e.getMessage().contains("ORA-01017") ? " – gibt es den Benutzer? (als Admin: WETTER.sql)" : ""));
        }
        zeilen.add(0, String.format(Locale.GERMAN, "INFO   Skripte: %d Anweisungen ausgeführt, %d schon da, %d Befunde", run, da, err));
        return new Ergebnis(err == 0, zeilen, run, da, err);
    }

    /** Ausbaustufe, Orte (Vorgabe und orte.txt), Szenarien der Regie. */
    static void startdaten(Connection c, File ordner, List<String> zeilen) throws Exception {
        try (Statement st = c.createStatement()) {
            st.execute("insert into WE_SCHEMA (VERSION, TEXT) select " + VERSION + ", 'Wetter-Werkbuch 6, W3: Orte, Szenarien, Aufzeichnung' from dual "
                    + "where not exists (select 1 from WE_SCHEMA where VERSION = " + VERSION + ")");
        }
        Set<Ort> orte = new LinkedHashSet<>(Orte.vorgabe());
        try { orte.addAll(Orte.laden(ordner)); } catch (IOException ignore) { }
        try (CallableStatement cs = c.prepareCall("{? = call WETTER_API.ORT_SETZEN(?, ?, ?, ?)}")) {
            for (Ort o : orte) {
                cs.registerOutParameter(1, Types.NUMERIC);
                cs.setString(2, o.name());
                cs.setDouble(3, o.breite());
                cs.setDouble(4, o.laenge());
                cs.setString(5, o.hinweis());
                cs.execute();
            }
        }
        int n = 0;
        {
            for (Scenario s : Scenario.all()) {
                String jz = s.name().contains("Schnee") || s.name().contains("Winter") ? "WINTER" : s.name().contains("Herbst") ? "HERBST" : null;
                try (CallableStatement cs = c.prepareCall("{? = call WETTER_API.SZENARIO_SETZEN(?, ?, ?, ?, ?, ?, ?, ?)}")) {
                    cs.registerOutParameter(1, Types.NUMERIC);
                    cs.setString(2, s.name());
                    java.sql.Clob t = c.createClob();
                    t.setString(1, s.toText());
                    cs.setClob(3, t);
                    cs.setString(4, null);
                    cs.setString(5, jz);
                    cs.setDouble(6, s.startHour());
                    cs.setDouble(7, s.lapse());
                    cs.setDouble(8, s.hours());
                    cs.setString(9, "REGIE");
                    cs.execute();
                    n++;
                    t.free();
                }
            }
        }
        zeilen.add("INFO   Startdaten: " + orte.size() + " Orte, " + n + " Szenarien der Regie");
    }

    /** Prüft die Objekte (als Besitzer) bzw. was ein anderes Schema sieht; gibt die Zahl der Befunde zurück. */
    static int pruefen(Connection c, boolean besitzer, List<String> zeilen) throws SQLException {
        int err = 0;
        if (besitzer) {
            Set<String> t = namen(c, "select TABLE_NAME from USER_TABLES where TABLE_NAME like 'WE\\_%' escape '\\'");
            err += soll(zeilen, "Tabellen", TABELLEN, t);
            err += soll(zeilen, "Sequenzen", SEQUENZEN, namen(c, "select SEQUENCE_NAME from USER_SEQUENCES"));
            err += soll(zeilen, "Trigger (an)", TRIGGER, namen(c, "select TRIGGER_NAME from USER_TRIGGERS where STATUS = 'ENABLED'"));
            err += soll(zeilen, "Sichten (gültig)", SICHTEN, namen(c, "select OBJECT_NAME from USER_OBJECTS where OBJECT_TYPE = 'VIEW' and STATUS = 'VALID'"));
            Set<String> paket = namen(c, "select OBJECT_TYPE from USER_OBJECTS where OBJECT_NAME = 'WETTER_API' and STATUS = 'VALID'");
            err += soll(zeilen, "Paket WETTER_API (gültig)", new String[] {"PACKAGE", "PACKAGE BODY"}, paket);
            err += soll(zeilen, "Freigabe für PUBLIC", OEFFENTLICH, namen(c, "select TABLE_NAME from USER_TAB_PRIVS where GRANTEE = 'PUBLIC'"));
            Set<String> fach = namen(c, "select PARTITION_NAME from USER_TAB_PARTITIONS where TABLE_NAME = 'WE_ROH'");
            err += soll(zeilen, "WE_ROH in Tagesfächern (Anker)", new String[] {"WE_ROH_ANKER"}, fach);
        }
        Set<String> syn = namen(c, "select SYNONYM_NAME from ALL_SYNONYMS where OWNER = 'PUBLIC' and TABLE_OWNER = 'WETTER'");
        int fehlt = 0;
        for (String o : OEFFENTLICH) if (!syn.contains(o)) fehlt++;
        if (fehlt > 0) {
            err++;
            zeilen.add("FEHLT  öffentliche Synonyme: " + fehlt + " von " + OEFFENTLICH.length
                    + " (WETTER braucht CREATE PUBLIC SYNONYM, oder als Admin: HalligHooge\\db\\WETTER_RECHTE.sql)");
        } else zeilen.add("OK     öffentliche Synonyme: alle " + OEFFENTLICH.length + " (wie MDSYS)");
        int orte = Integer.parseInt(eins(c, "select count(*) from WETTER.WE_ORT")), sz = Integer.parseInt(eins(c, "select count(*) from WETTER.WE_SZENARIO where QUELLE = 'REGIE'"));
        if (orte >= 8 && sz >= Scenario.all().size()) zeilen.add("OK     Startdaten: " + orte + " Orte, " + sz + " Szenarien der Regie");
        else {
            err++;
            zeilen.add("FEHLT  Startdaten: " + orte + " Orte (≥ 8), " + sz + " Szenarien der Regie (≥ " + Scenario.all().size() + ")");
        }
        return err;
    }

    /**
     * Als anderes Schema: liest ohne Vorsatz, ruft WETTER_API, schreibt eine Aufzeichnung der Art PRUEFUNG mit einem Stand
     * und einer rohen Antwort, liest sie zurück und löscht sie wieder; unmittelbares INSERT muss scheitern (ORA-01031).
     */
    public static Ergebnis pruefenAls(Zugang z) {
        List<String> zeilen = new ArrayList<>();
        int err = 0;
        try (Connection c = z.oeffnen()) {
            String wer = eins(c, "select user from dual");
            zeilen.add("INFO   als " + wer + " (" + z.kurz() + "): WETTER aus einem anderen Schema");
            int orte = Integer.parseInt(eins(c, "select count(*) from WE_ORT"));
            zeilen.add((orte >= 8 ? "OK     " : "FEHLT  ") + "lesen ohne Vorsatz: select count(*) from WE_ORT = " + orte);
            if (orte < 8) err++;
            String v = eins(c, "select WETTER_API.VERSION from dual");
            boolean vok = String.valueOf(VERSION).equals(v);
            zeilen.add((vok ? "OK     " : "FEHLT  ") + "WETTER_API.VERSION = " + v);
            if (!vok) err++;
            try (Datenbank db = new Datenbank(z)) {
                double t0 = Math.floor(System.currentTimeMillis() / 1000.0 / 300) * 300;
                long id = db.aufzeichnungBeginnen("Hallig Hooge", "PRUEFUNG", "Prüfung aus " + wer, t0, 300);
                Stand s = new Stand(t0, com.dan.weather.Weather.Phase.KLAR, 7.5, 250, 0.15, 9, 3.5, 0.2, 0, 0, 25, 0, 1015.2, -0.4, 9.5, 82, 1.1, 0, 0, 0, 0.1,
                        "Prüfstand");
                db.stand(id, s);
                db.roh(id, t0, "pruefung", "{\"wind\": 7.5, \"quelle\": \"Einrichten\"}");
                db.aufzeichnungBeenden(id, t0);
                List<Stand> zurueck = db.staende(id);
                int rohe = db.rohe(id);
                boolean gleich = zurueck.size() == 1 && Math.abs(zurueck.get(0).wind() - 7.5) < 1e-9 && Math.abs(zurueck.get(0).zeit() - t0) < 1e-3
                        && zurueck.get(0).lage() == com.dan.weather.Weather.Phase.KLAR && rohe == 1;
                zeilen.add((gleich ? "OK     " : "FEHLT  ") + "schreiben über WETTER_API: Aufzeichnung " + id + ", Stand und rohe Antwort zurückgelesen");
                if (!gleich) err++;
                db.aufzeichnungLoeschen(id);
                boolean weg = db.staende(id).isEmpty() && db.rohe(id) == 0;
                zeilen.add((weg ? "OK     " : "FEHLT  ") + "Prüfaufzeichnung wieder gelöscht (nur wer sie angelegt hat)");
                if (!weg) err++;
            }
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                st.execute("insert into WE_ORT (NAME, BREITE, LAENGE) values ('Unerlaubt', 0, 0)");
                err++;
                zeilen.add("FEHLT  unmittelbares INSERT in WE_ORT ging durch – die Freigabe ist zu weit (zurückgenommen)");
            } catch (SQLException e) {
                boolean recht = e.getErrorCode() == 1031;
                zeilen.add((recht ? "OK     " : "FEHLT  ") + "unmittelbares INSERT in WE_ORT abgewiesen (" + Zugang.erste(e) + ")");
                if (!recht) err++;
            } finally {
                c.rollback();
                c.setAutoCommit(true);
            }
        } catch (Exception e) {
            err++;
            zeilen.add("FEHLER als anderes Schema (" + z.kurz() + "): " + Zugang.erste(e));
        }
        return new Ergebnis(err == 0, zeilen, 0, 0, err);
    }

    static int soll(List<String> zeilen, String was, String[] soll, Set<String> ist) {
        List<String> fehlt = new ArrayList<>();
        for (String s : soll) if (!ist.contains(s)) fehlt.add(s);
        if (fehlt.isEmpty()) {
            zeilen.add("OK     " + was + ": " + soll.length);
            return 0;
        }
        zeilen.add("FEHLT  " + was + ": " + String.join(", ", fehlt));
        return 1;
    }

    /**
     * Seit 01.12.2026 (Daniel: {@code GRANT CREATE PUBLIC SYNONYM TO WETTER}): hat WETTER das Recht, legt Einrichten die
     * öffentlichen Synonyme selbst an, wie MDSYS seine. Nur die fehlenden, ohne OR REPLACE; ein Name, den schon ein
     * anderes Schema öffentlich belegt, bleibt unberührt und ist ein Befund. Ohne das Recht: der Weg über den Admin
     * ({@code 00_dba.sql}), das meldet die Prüfung.
     */
    static int synonyme(Connection c, Set<String> rechte, List<String> zeilen) throws SQLException {
        // seit Lauf W3c: die Rechte von WETTER zeigen (direkt und über Rollen) und es in jedem Fall versuchen; ORA-01031 heißt: Recht fehlt
        try {
            zeilen.add("INFO   Rechte von WETTER: direkt " + namen(c, "select PRIVILEGE from USER_SYS_PRIVS") + ", Rollen "
                    + namen(c, "select GRANTED_ROLE from USER_ROLE_PRIVS") + ", in der Sitzung " + (rechte.contains("CREATE PUBLIC SYNONYM")
                    ? "mit" : "ohne") + " CREATE PUBLIC SYNONYM");
        } catch (SQLException e) {
            zeilen.add("INFO   Rechte von WETTER: " + Zugang.erste(e));
        }
        java.util.Map<String, String> belegt = new java.util.HashMap<>();
        try (Statement st = c.createStatement(); ResultSet r = st.executeQuery(
                "select SYNONYM_NAME, TABLE_OWNER || '.' || TABLE_NAME from ALL_SYNONYMS where OWNER = 'PUBLIC' and SYNONYM_NAME like 'WE%'")) {
            while (r.next()) belegt.put(r.getString(1), r.getString(2));
        }
        int neu = 0, err = 0;
        for (String o : OEFFENTLICH) {
            String ziel = belegt.get(o);
            if (("WETTER." + o).equals(ziel)) continue;
            if (ziel != null) {
                err++;
                zeilen.add("FEHLER öffentliches Synonym " + o + " zeigt schon auf " + ziel + " (bleibt so; anderer Name nötig)");
                continue;
            }
            try (Statement st = c.createStatement()) {
                st.execute("CREATE PUBLIC SYNONYM " + o + " FOR WETTER." + o);
                neu++;
            } catch (SQLException e) {
                if (e.getErrorCode() == 1031) {
                    zeilen.add("FEHLT  Recht CREATE PUBLIC SYNONYM für WETTER (als Admin in PDBORCL: GRANT CREATE PUBLIC SYNONYM TO WETTER;)");
                    return err + 1;
                }
                if (e.getErrorCode() != 955) {
                    err++;
                    zeilen.add("FEHLER öffentliches Synonym " + o + ": " + Zugang.erste(e));
                }
            }
        }
        zeilen.add("INFO   öffentliche Synonyme: " + neu + " neu angelegt (als WETTER, Recht CREATE PUBLIC SYNONYM)");
        return err;
    }

    static String eins(Connection c, String sql) throws SQLException {
        try (PreparedStatement st = c.prepareStatement(sql); ResultSet r = st.executeQuery()) { return r.next() ? r.getString(1) : null; }
    }

    static Set<String> namen(Connection c, String sql) throws SQLException {
        Set<String> s = new LinkedHashSet<>();
        try (Statement st = c.createStatement(); ResultSet r = st.executeQuery(sql)) {
            while (r.next()) s.add(r.getString(1));
        }
        return s;
    }
}
