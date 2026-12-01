package com.dan.weather.db;

import com.dan.weather.Scenario;
import com.dan.weather.live.Ort;

import java.io.File;
import java.util.List;

/**
 * Die Ablage der Wetter-Engine (seit Wetter W3, Wetter-Werkbuch 6, WF22–WF27 A): Orte, Szenarien, Aufzeichnungen (Stand
 * der Regie alle 5 min, rohe Antworten der Live-Quellen). Zwei Fassungen mit denselben Funktionen: {@link Datenbank} (Schema
 * WETTER in Oracle, aus jedem Schema über öffentliche Synonyme) und {@link Dateiablage} (JSON-Zeilen unter
 * {@code ~/.wetter/ablage}). Welche gilt, steht in {@code ~/.wetter/wetter.properties} ({@link Zugang}); ist die
 * Datenbank nicht erreichbar, gelten die Dateien.
 * <p>
 * Nur Java und {@code java.sql}; den Treiber (ojdbc) bringt die App mit.
 */
public interface Ablage extends AutoCloseable {

    /** Ein Szenario mit Kopf (WF26 A): Ort (oder null), Jahreszeit (FRUEHLING, SOMMER, HERBST, WINTER oder null), Quelle. */
    record Szenariobuch(Scenario szenario, String ort, String jahreszeit, String quelle) {
        public String name() { return szenario.name(); }

        @Override public String toString() { return szenario.name(); }
    }

    /** Kopf einer Aufzeichnung: Nummer, Ort, Art (LIVE, SZENARIO, FREI, PRUEFUNG), Text, Beginn und Ende (s seit 1970), Schritt (s), Zahl der Stände. */
    record Aufzeichnung(long id, String ort, String art, String text, double beginn, double ende, int schritt, int staende) {
        @Override public String toString() {
            var z = java.time.ZoneId.of("Europe/Berlin");
            var f = java.time.format.DateTimeFormatter.ofPattern("dd.MM. HH:mm");
            String b = f.format(java.time.Instant.ofEpochSecond((long) beginn).atZone(z));
            String e = Double.isNaN(ende) ? "…" : java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochSecond((long) ende).atZone(z));
            return (ort == null ? "" : ort + " ") + b + "–" + e + " (" + art.toLowerCase(java.util.Locale.ROOT) + ", " + staende + " Stände)";
        }
    }

    /** Kurzer Name für die Anzeige: „Datenbank WETTER@localhost:1521/PDBORCL“ oder „Dateien C:\…\.wetter\ablage“. */
    String name();

    /** Ist es die Datenbank? */
    boolean datenbank();

    List<Ort> orte() throws Exception;

    void ort(Ort o) throws Exception;

    List<Szenariobuch> szenarien() throws Exception;

    void szenario(Szenariobuch b) throws Exception;

    void szenarioLoeschen(String name) throws Exception;

    /** Beginnt eine Aufzeichnung; gibt ihre Nummer zurück. */
    long aufzeichnungBeginnen(String ort, String art, String text, double beginn, int schritt) throws Exception;

    void aufzeichnungBeenden(long id, double ende) throws Exception;

    void aufzeichnungLoeschen(long id) throws Exception;

    /** Ein Stand (überschreibt einen mit derselben Zeit). */
    void stand(long id, Stand s) throws Exception;

    /** Eine rohe Antwort einer Live-Quelle (JSON). */
    void roh(long id, double zeit, String quelle, String json) throws Exception;

    /** Die Aufzeichnungen, die jüngste zuerst. */
    List<Aufzeichnung> aufzeichnungen() throws Exception;

    /** Die Stände einer Aufzeichnung, nach der Zeit. */
    List<Stand> staende(long id) throws Exception;

    /** Zahl der rohen Antworten einer Aufzeichnung. */
    int rohe(long id) throws Exception;

    /** Wirft rohe Antworten weg, die älter als tage Tage sind (in Fächern: Tage); gibt die Zahl der Fächer zurück. */
    int aufraeumen(int tage) throws Exception;

    @Override void close();

    /**
     * Die Ablage nach {@code wetter.properties} im Ordner (sonst die Dateien unter {@code <ordner>/ablage}). Ist die
     * Datenbank gewollt, aber nicht erreichbar, gelten die Dateien; den Grund nennt {@link Zugang#letzterFehler}.
     */
    static Ablage oeffnen(File ordner) {
        Zugang z = Zugang.lies(ordner);
        if (z != null && z.datenbankGewollt()) {
            try {
                return new Datenbank(z);
            } catch (Exception e) {
                Zugang.letzterFehler = "Datenbank nicht erreichbar (" + Zugang.erste(e) + "); Ablage in Dateien";
            }
        }
        return new Dateiablage(new File(ordner, "ablage"));
    }
}
