package com.dan.weather.db;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Der Zugang zur Datenbank der Wetter-Engine (seit Wetter W3, WF23 A): {@code wetter.properties} im Ordner der Wetter-Engine
 * ({@code ~/.wetter}, außerhalb jedes Repos), Schlüssel wie {@code db.properties} der Projekte: url, user, password, dazu
 * {@code ablage} (datenbank oder dateien) und {@code roh.tage} (wie lange rohe Antworten bleiben, Vorgabe 14). Der user
 * kann WETTER selbst sein oder jedes andere Schema: Über die öffentlichen Synonyme sieht es WETTER wie MDSYS.
 * <p>
 * {@link #ausSkript} übernimmt Benutzer und Passwort einmal aus dem Skript des Admins ({@code manage_user('WETTER', '…')},
 * etwa {@code HalligHooge\db\WETTER.sql}); das Passwort steht danach nur in dieser Datei und in jenem Skript.
 */
public final class Zugang {
    public static final String DATEI = "wetter.properties", STANDARD_URL = "jdbc:oracle:thin:@//localhost:1521/PDBORCL";
    /** Zeitgrenzen in Sekunden: ohne Datenbank soll keine App lange warten. */
    public static int verbindenS = 3, antwortS = 60;
    /** Der letzte Grund, warum die Datenbank nicht ging (für die Anzeige), oder null. */
    public static volatile String letzterFehler;

    public final String url, user, ablage;
    public final int rohTage;
    public final File datei;
    private final char[] passwort;

    Zugang(String url, String user, char[] passwort, String ablage, int rohTage, File datei) {
        this.url = url;
        this.user = user;
        this.passwort = passwort;
        this.ablage = ablage;
        this.rohTage = rohTage;
        this.datei = datei;
    }

    /** Soll die Datenbank gelten (ablage=datenbank, Vorgabe, wenn ein user steht; -Dwetter.ablage=dateien schaltet ab)? */
    public boolean datenbankGewollt() {
        String p = System.getProperty("wetter.ablage");
        if (p != null) return p.equalsIgnoreCase("datenbank");
        return !"dateien".equalsIgnoreCase(ablage) && user != null && !user.isEmpty();
    }

    /** „WETTER@localhost:1521/PDBORCL“, ohne Passwort. */
    public String kurz() { return user + "@" + url.replaceFirst("^jdbc:oracle:thin:@/{0,2}", ""); }

    /** Die Datei im Ordner lesen; null, wenn es sie nicht gibt. */
    public static Zugang lies(File ordner) {
        File f = new File(ordner, DATEI);
        if (!f.isFile()) return null;
        try {
            return lies(f, null);
        } catch (IOException e) {
            letzterFehler = f + ": " + e.getMessage();
            return null;
        }
    }

    /** Eine Datei im Format von db.properties lesen (userVorgabe, wenn user fehlt). */
    public static Zugang lies(File f, String userVorgabe) throws IOException {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(f.toPath())) { p.load(new InputStreamReader(in, StandardCharsets.UTF_8)); }
        int tage = 14;
        try { tage = Integer.parseInt(p.getProperty("roh.tage", "14").trim()); } catch (NumberFormatException ignore) { }
        return new Zugang(p.getProperty("url", STANDARD_URL).trim(), p.getProperty("user", userVorgabe == null ? "" : userVorgabe).trim(),
                p.getProperty("password", "").trim().toCharArray(), p.getProperty("ablage", "datenbank").trim(), Math.max(1, tage), f);
    }

    /** Öffnet eine Verbindung mit kurzen Zeitgrenzen; autoCommit an. */
    public Connection oeffnen() throws SQLException {
        Properties p = new Properties();
        p.setProperty("user", user);
        p.setProperty("password", new String(passwort));
        p.setProperty("oracle.net.CONNECT_TIMEOUT", Integer.toString(verbindenS * 1000));
        p.setProperty("oracle.jdbc.ReadTimeout", Integer.toString(antwortS * 1000));
        DriverManager.setLoginTimeout(verbindenS + 1);
        Connection c = DriverManager.getConnection(url, p);
        c.setAutoCommit(true);
        return c;
    }

    private static final Pattern MANAGE_USER = Pattern.compile("manage_user\\s*\\(\\s*'([^']+)'\\s*,\\s*'([^']*)'\\s*\\)", Pattern.CASE_INSENSITIVE);

    /**
     * Legt {@code <ordner>/wetter.properties} aus dem Skript des Admins an (Benutzer und Passwort aus manage_user), wenn es sie
     * noch nicht gibt oder ihr das Passwort fehlt. Gibt die Datei zurück; wirft, wenn das Skript kein manage_user enthält.
     */
    public static File ausSkript(File skript, File ordner) throws IOException {
        String text = Files.readString(skript.toPath(), StandardCharsets.UTF_8);
        Matcher m = MANAGE_USER.matcher(text);
        if (!m.find()) throw new IOException(skript + ": kein manage_user('…', '…')");
        File f = new File(ordner, DATEI);
        if (f.isFile()) {
            Zugang z = lies(f, null);
            if (z.passwort.length > 0 && z.user.equalsIgnoreCase(m.group(1))) return f;
        }
        ordner.mkdirs();
        List<String> l = new ArrayList<>();
        l.add("# Zugang der Wetter-Engine (com.dan.weather.db, Wetter-Werkbuch 6). Liegt außerhalb jedes Repos und kommt nie ins Git.");
        l.add("# Angelegt aus " + skript.getName() + " (manage_user). user darf auch ein anderes Schema sein: WETTER ist über");
        l.add("# öffentliche Synonyme aus jedem Schema sichtbar (wie MDSYS).");
        l.add("url=" + STANDARD_URL);
        l.add("user=" + m.group(1));
        l.add("password=" + m.group(2).replace("\\", "\\\\"));
        l.add("# datenbank oder dateien");
        l.add("ablage=datenbank");
        l.add("# rohe Antworten der Live-Quellen bleiben so viele Tage");
        l.add("roh.tage=14");
        Files.write(f.toPath(), l, StandardCharsets.UTF_8);
        return f;
    }

    /** Die erste Zeile einer Meldung. */
    public static String erste(Throwable e) {
        String m = String.valueOf(e.getMessage());
        return m.split("\\R")[0].strip();
    }
}
