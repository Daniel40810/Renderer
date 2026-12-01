package com.dan.weather.db;

import com.dan.weather.Scenario;
import com.dan.weather.Weather;
import com.dan.weather.live.Ort;

import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * Die Ablage in Oracle (seit Wetter W3, WF22–WF24 A): Schema WETTER, aus jedem Schema ohne Vorsatz über die öffentlichen
 * Synonyme (wie MDSYS): lesen mit SELECT auf {@code WE_*}, schreiben nur über {@code WETTER_API}. Zeiten als TIMESTAMP in UTC.
 * Eine Verbindung, kurze Zeitgrenzen; reißt sie ab, wird einmal neu verbunden.
 */
public final class Datenbank implements Ablage {
    private final Zugang zugang;
    private Connection c;
    private final String wer;

    public Datenbank(Zugang z) throws SQLException {
        zugang = z;
        c = z.oeffnen();
        String u;
        try (var st = c.createStatement(); ResultSet r = st.executeQuery("select user from dual")) {
            r.next();
            u = r.getString(1);
        }
        wer = u;
        // das Schema muss stehen (öffentliches Synonym oder eigenes Objekt)
        try (CallableStatement cs = c.prepareCall("{? = call WETTER_API.VERSION}")) {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.execute();
        } catch (SQLException e) {
            c.close();
            throw new SQLException("Schema WETTER nicht nutzbar als " + u + ": " + Zugang.erste(e), e);
        }
    }

    @Override public String name() { return "Datenbank " + zugang.kurz() + (wer.equalsIgnoreCase("WETTER") ? "" : " (über die Synonyme)"); }

    @Override public boolean datenbank() { return true; }

    /** Der angemeldete Benutzer (WETTER oder ein anderes Schema). */
    public String wer() { return wer; }

    private synchronized Connection con() throws SQLException {
        if (c == null || !c.isValid(2)) {
            try { if (c != null) c.close(); } catch (SQLException ignore) { }
            c = zugang.oeffnen();
        }
        return c;
    }

    static LocalDateTime zeit(double s) { return LocalDateTime.ofInstant(Instant.ofEpochMilli(Math.round(s * 1000)), ZoneOffset.UTC); }

    static double sekunden(LocalDateTime t) { return t == null ? Double.NaN : t.toInstant(ZoneOffset.UTC).toEpochMilli() / 1000.0; }

    /**
     * Text für eine Spalte VARCHAR2(n) mit Länge in Bytes (Vorgabe von Oracle): auf n Bytes UTF-8 gekürzt, ohne ein Zeichen
     * zu zerschneiden (seit Lauf W3b; „ “ ° · → sind 2–3 Bytes).
     */
    static String kurz(String s, int bytes) {
        if (s == null || s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= bytes) return s;
        int n = 0, i = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i), b = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            if (n + b > bytes) break;
            n += b;
            i += Character.charCount(cp);
        }
        return s.substring(0, i);
    }

    private static void zahl(CallableStatement cs, int i, double x) throws SQLException {
        if (Double.isNaN(x) || Double.isInfinite(x)) cs.setNull(i, Types.NUMERIC);
        else cs.setDouble(i, x);
    }

    // ------------------------------------------------------------------ Orte

    @Override public synchronized List<Ort> orte() throws SQLException {
        List<Ort> l = new ArrayList<>();
        try (PreparedStatement st = con().prepareStatement("select NAME, BREITE, LAENGE, HINWEIS from WE_ORT order by ORT_ID"); ResultSet r = st.executeQuery()) {
            while (r.next()) l.add(new Ort(r.getString(1), r.getDouble(2), r.getDouble(3), r.getString(4)));
        }
        return l;
    }

    @Override public synchronized void ort(Ort o) throws SQLException {
        try (CallableStatement cs = con().prepareCall("{? = call WETTER_API.ORT_SETZEN(?, ?, ?, ?)}")) {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.setString(2, o.name());
            cs.setDouble(3, o.breite());
            cs.setDouble(4, o.laenge());
            cs.setString(5, kurz(o.hinweis(), 200));
            cs.execute();
        }
    }

    // ------------------------------------------------------------------ Szenarien

    @Override public synchronized List<Szenariobuch> szenarien() throws SQLException {
        List<Szenariobuch> l = new ArrayList<>();
        try (PreparedStatement st = con().prepareStatement("select S.TEXT, O.NAME, S.JAHRESZEIT, S.QUELLE from WE_SZENARIO S left join WE_ORT O on O.ORT_ID = S.ORT_ID order by S.NAME");
             ResultSet r = st.executeQuery()) {
            while (r.next()) {
                String text = r.getString(1);
                try { l.add(new Szenariobuch(Scenario.parse(text), r.getString(2), r.getString(3), r.getString(4))); }
                catch (RuntimeException e) { Zugang.letzterFehler = "Szenario nicht lesbar: " + e.getMessage(); }
            }
        }
        return l;
    }

    @Override public synchronized void szenario(Szenariobuch b) throws SQLException {
        Scenario s = b.szenario();
        Connection k = con();
        try (CallableStatement cs = k.prepareCall("{? = call WETTER_API.SZENARIO_SETZEN(?, ?, ?, ?, ?, ?, ?, ?)}")) {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.setString(2, s.name());
            Clob t = k.createClob();
            t.setString(1, s.toText());
            cs.setClob(3, t);
            cs.setString(4, b.ort());
            cs.setString(5, b.jahreszeit());
            zahl(cs, 6, s.startHour());
            zahl(cs, 7, s.lapse());
            zahl(cs, 8, s.hours());
            cs.setString(9, b.quelle() == null ? "IMPORT" : b.quelle());
            cs.execute();
            t.free();
        }
    }

    @Override public synchronized void szenarioLoeschen(String name) throws SQLException {
        try (CallableStatement cs = con().prepareCall("{call WETTER_API.SZENARIO_LOESCHEN(?)}")) {
            cs.setString(1, name);
            cs.execute();
        }
    }

    // ------------------------------------------------------------------ Aufzeichnungen

    @Override public synchronized long aufzeichnungBeginnen(String ort, String art, String text, double beginn, int schritt) throws SQLException {
        try (CallableStatement cs = con().prepareCall("{? = call WETTER_API.AUFZEICHNUNG_BEGINNEN(?, ?, ?, ?, ?)}")) {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.setString(2, ort);
            cs.setString(3, art);
            cs.setString(4, kurz(text, 400));
            cs.setObject(5, zeit(beginn));
            cs.setInt(6, schritt);
            cs.execute();
            return cs.getLong(1);
        }
    }

    @Override public synchronized void aufzeichnungBeenden(long id, double ende) throws SQLException {
        try (CallableStatement cs = con().prepareCall("{call WETTER_API.AUFZEICHNUNG_BEENDEN(?, ?)}")) {
            cs.setLong(1, id);
            cs.setObject(2, zeit(ende));
            cs.execute();
        }
    }

    @Override public synchronized void aufzeichnungLoeschen(long id) throws SQLException {
        try (CallableStatement cs = con().prepareCall("{call WETTER_API.AUFZEICHNUNG_LOESCHEN(?)}")) {
            cs.setLong(1, id);
            cs.execute();
        }
    }

    @Override public synchronized void stand(long id, Stand s) throws SQLException {
        try (CallableStatement cs = con().prepareCall("{call WETTER_API.STAND_SCHREIBEN(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)}")) {
            cs.setLong(1, id);
            cs.setObject(2, zeit(s.zeit()));
            cs.setString(3, s.lage().name());
            double[] w = s.zahlen();
            for (int i = 0; i < w.length; i++) zahl(cs, 4 + i, w[i]);
            cs.setString(4 + w.length, kurz(s.text(), 200));
            cs.execute();
        }
    }

    @Override public synchronized void roh(long id, double zeit, String quelle, String json) throws SQLException {
        Connection k = con();
        try (CallableStatement cs = k.prepareCall("{call WETTER_API.ROH_SCHREIBEN(?, ?, ?, ?)}")) {
            cs.setLong(1, id);
            cs.setObject(2, zeit(zeit));
            cs.setString(3, quelle);
            Clob t = k.createClob();
            t.setString(1, json);
            cs.setClob(4, t);
            cs.execute();
            t.free();
        }
    }

    @Override public synchronized List<Aufzeichnung> aufzeichnungen() throws SQLException {
        List<Aufzeichnung> l = new ArrayList<>();
        try (PreparedStatement st = con().prepareStatement("select AUFZ_ID, ORT, ART, TEXT, BEGINN, ENDE, SCHRITT, STAENDE from WE_AUFZEICHNUNG_V order by BEGINN desc, AUFZ_ID desc");
             ResultSet r = st.executeQuery()) {
            while (r.next())
                l.add(new Aufzeichnung(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), sekunden(r.getObject(5, LocalDateTime.class)),
                        sekunden(r.getObject(6, LocalDateTime.class)), r.getInt(7), r.getInt(8)));
        }
        return l;
    }

    @Override public synchronized List<Stand> staende(long id) throws SQLException {
        StringBuilder sql = new StringBuilder("select ZEIT, LAGE");
        for (String n : Stand.NAMEN) sql.append(", ").append(spalte(n));
        sql.append(", TEXT from WE_STAND where AUFZ_ID = ? order by ZEIT");
        List<Stand> l = new ArrayList<>();
        try (PreparedStatement st = con().prepareStatement(sql.toString())) {
            st.setLong(1, id);
            try (ResultSet r = st.executeQuery()) {
                while (r.next()) {
                    double[] w = new double[Stand.NAMEN.length];
                    for (int i = 0; i < w.length; i++) {
                        double x = r.getDouble(3 + i);
                        w[i] = r.wasNull() ? Double.NaN : x;
                    }
                    Weather.Phase ph;
                    try { ph = Weather.Phase.valueOf(r.getString(2)); } catch (RuntimeException e) { ph = Weather.Phase.KLAR; }
                    l.add(Stand.aus(sekunden(r.getObject(1, LocalDateTime.class)), ph, w, r.getString(3 + w.length)));
                }
            }
        }
        return l;
    }

    /** Spalte in WE_STAND zum Namen in JSON (dieselben Wörter, groß). */
    static String spalte(String n) { return n.toUpperCase(java.util.Locale.ROOT); }

    @Override public synchronized int rohe(long id) throws SQLException {
        try (PreparedStatement st = con().prepareStatement("select count(*) from WE_ROH where AUFZ_ID = ?")) {
            st.setLong(1, id);
            try (ResultSet r = st.executeQuery()) {
                r.next();
                return r.getInt(1);
            }
        }
    }

    @Override public synchronized int aufraeumen(int tage) throws SQLException {
        try (CallableStatement cs = con().prepareCall("{? = call WETTER_API.AUFRAEUMEN(?)}")) {
            cs.registerOutParameter(1, Types.NUMERIC);
            cs.setInt(2, tage);
            cs.execute();
            return cs.getInt(1);
        }
    }

    /** Die Verbindung (für Prüfungen). */
    public synchronized Connection verbindung() throws SQLException { return con(); }

    @Override public synchronized void close() {
        try { if (c != null) c.close(); } catch (SQLException ignore) { }
        c = null;
    }
}
