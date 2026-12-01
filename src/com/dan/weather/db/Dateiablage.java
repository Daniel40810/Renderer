package com.dan.weather.db;

import com.dan.weather.Scenario;
import com.dan.weather.Weather;
import com.dan.weather.live.Json;
import com.dan.weather.live.Ort;
import com.dan.weather.live.Orte;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Die Ablage ohne Datenbank (seit Wetter W3, WF27 A): dieselben Funktionen wie {@link Datenbank} in Dateien.
 * <pre>
 * ablage/orte.txt                          Orte (Format wie live/Orte)
 * ablage/szenarien/&lt;name&gt;.txt             Kopf als Kommentar (# Ort:, # Jahreszeit:, # Quelle:), dann das Regiebuch (Scenario.toText)
 * ablage/aufzeichnungen/&lt;nr&gt;/kopf.properties   Ort, Art, Text, Beginn, Ende, Schritt
 * ablage/aufzeichnungen/&lt;nr&gt;/staende.jsonl     je Stand eine JSON-Zeile
 * ablage/roh/&lt;JJJJ-MM-TT&gt;/&lt;nr&gt;_&lt;ms&gt;_&lt;quelle&gt;.json   rohe Antworten in Tagesordnern (UTC); {@link #aufraeumen} löscht ganze Tage
 * </pre>
 */
public final class Dateiablage implements Ablage {
    private final File ordner;

    public Dateiablage(File ordner) {
        this.ordner = ordner;
        ordner.mkdirs();
    }

    public File ordner() { return ordner; }

    @Override public String name() { return "Dateien " + ordner.getPath(); }

    @Override public boolean datenbank() { return false; }

    // ------------------------------------------------------------------ Orte

    @Override public synchronized List<Ort> orte() throws IOException { return Orte.laden(ordner); }

    @Override public synchronized void ort(Ort o) throws IOException {
        List<Ort> l = new ArrayList<>(orte());
        l.removeIf(x -> x.name().equalsIgnoreCase(o.name()));
        l.add(o);
        Orte.schreib(new File(ordner, Orte.DATEI), l);
    }

    // ------------------------------------------------------------------ Szenarien

    private File szenarioDatei(String name) {
        String s = name.toLowerCase(Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss").replaceAll("[^a-z0-9]+", "_");
        return new File(new File(ordner, "szenarien"), s.replaceAll("^_+|_+$", "") + ".txt");
    }

    @Override public synchronized List<Szenariobuch> szenarien() throws IOException {
        File d = new File(ordner, "szenarien");
        File[] fs = d.listFiles((x, n) -> n.endsWith(".txt"));
        List<Szenariobuch> l = new ArrayList<>();
        if (fs == null) return l;
        java.util.Arrays.sort(fs);
        for (File f : fs) l.add(szenarioAus(Files.readString(f.toPath(), StandardCharsets.UTF_8)));
        l.sort(Comparator.comparing(Szenariobuch::name));
        return l;
    }

    /** Ein Szenariobuch aus Text (Kopf als Kommentar, dann das Regiebuch). */
    public static Szenariobuch szenarioAus(String text) {
        String ort = null, jz = null, qu = "IMPORT";
        for (String z : text.split("\\R")) {
            String t = z.strip();
            if (!t.startsWith("#")) continue;
            t = t.substring(1).strip();
            if (t.startsWith("Ort:")) ort = leer(t.substring(4));
            else if (t.startsWith("Jahreszeit:")) jz = leer(t.substring(11));
            else if (t.startsWith("Quelle:")) qu = leer(t.substring(7));
        }
        return new Szenariobuch(Scenario.parse(text), ort, jz, qu == null ? "IMPORT" : qu);
    }

    /** Ein Szenariobuch als Text (Kopf als Kommentar, dann das Regiebuch); so auch für Export und Import. */
    public static String szenarioText(Szenariobuch b) {
        StringBuilder s = new StringBuilder();
        s.append("# Regiebuch der Wetter-Engine (com.dan.weather, Format wie Scenario.parse)\n");
        s.append("# Ort: ").append(b.ort() == null ? "" : b.ort()).append('\n');
        s.append("# Jahreszeit: ").append(b.jahreszeit() == null ? "" : b.jahreszeit()).append('\n');
        s.append("# Quelle: ").append(b.quelle() == null ? "IMPORT" : b.quelle()).append('\n');
        s.append(b.szenario().toText());
        return s.toString();
    }

    private static String leer(String s) {
        s = s.strip();
        return s.isEmpty() ? null : s;
    }

    @Override public synchronized void szenario(Szenariobuch b) throws IOException {
        File f = szenarioDatei(b.name());
        f.getParentFile().mkdirs();
        Files.writeString(f.toPath(), szenarioText(b), StandardCharsets.UTF_8);
    }

    @Override public synchronized void szenarioLoeschen(String name) throws IOException { Files.deleteIfExists(szenarioDatei(name).toPath()); }

    // ------------------------------------------------------------------ Aufzeichnungen

    private File aufzOrdner(long id) { return new File(new File(ordner, "aufzeichnungen"), Long.toString(id)); }

    @Override public synchronized long aufzeichnungBeginnen(String ort, String art, String text, double beginn, int schritt) throws IOException {
        File d = new File(ordner, "aufzeichnungen");
        d.mkdirs();
        long id = 1;
        File[] fs = d.listFiles(File::isDirectory);
        if (fs != null) for (File f : fs) try { id = Math.max(id, Long.parseLong(f.getName()) + 1); } catch (NumberFormatException ignore) { }
        File a = aufzOrdner(id);
        a.mkdirs();
        Properties p = new Properties();
        if (ort != null) p.setProperty("ort", ort);
        p.setProperty("art", art);
        p.setProperty("text", text == null ? "" : text);
        p.setProperty("beginn", Stand.z(beginn));
        p.setProperty("schritt", Integer.toString(schritt));
        kopf(a, p);
        return id;
    }

    private static void kopf(File a, Properties p) throws IOException {
        try (var w = Files.newBufferedWriter(new File(a, "kopf.properties").toPath(), StandardCharsets.UTF_8)) { p.store(w, "Aufzeichnung der Wetter-Engine"); }
    }

    private static Properties kopf(File a) throws IOException {
        Properties p = new Properties();
        File f = new File(a, "kopf.properties");
        if (f.isFile()) try (var r = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) { p.load(r); }
        return p;
    }

    @Override public synchronized void aufzeichnungBeenden(long id, double ende) throws IOException {
        File a = aufzOrdner(id);
        Properties p = kopf(a);
        p.setProperty("ende", Stand.z(ende));
        kopf(a, p);
    }

    @Override public synchronized void aufzeichnungLoeschen(long id) throws IOException {
        File a = aufzOrdner(id);
        loesche(a);
        File[] tage = new File(ordner, "roh").listFiles(File::isDirectory);
        if (tage != null) for (File t : tage) {
            File[] fs = t.listFiles((x, n) -> n.startsWith(id + "_"));
            if (fs != null) for (File f : fs) Files.deleteIfExists(f.toPath());
        }
    }

    private static void loesche(File f) throws IOException {
        if (!f.exists()) return;
        File[] k = f.listFiles();
        if (k != null) for (File x : k) loesche(x);
        Files.deleteIfExists(f.toPath());
    }

    @Override public synchronized void stand(long id, Stand s) throws IOException {
        File a = aufzOrdner(id);
        a.mkdirs();
        Files.writeString(new File(a, "staende.jsonl").toPath(), s.json() + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    @Override public synchronized void roh(long id, double zeit, String quelle, String json) throws IOException {
        Instant t = Instant.ofEpochMilli(Math.round(zeit * 1000));
        File d = new File(new File(ordner, "roh"), LocalDate.ofInstant(t, ZoneOffset.UTC).toString());
        d.mkdirs();
        String q = quelle.replaceAll("[^A-Za-z0-9_]+", "_");
        Files.writeString(new File(d, id + "_" + t.toEpochMilli() + "_" + q + ".json").toPath(), json, StandardCharsets.UTF_8);
    }

    @Override public synchronized List<Aufzeichnung> aufzeichnungen() throws IOException {
        File[] fs = new File(ordner, "aufzeichnungen").listFiles(File::isDirectory);
        List<Aufzeichnung> l = new ArrayList<>();
        if (fs == null) return l;
        for (File a : fs) {
            long id;
            try { id = Long.parseLong(a.getName()); } catch (NumberFormatException e) { continue; }
            Properties p = kopf(a);
            List<Stand> st = staende(id);
            double ende = zahl(p.getProperty("ende"));
            l.add(new Aufzeichnung(id, p.getProperty("ort"), p.getProperty("art", "LIVE"), p.getProperty("text", ""), zahl(p.getProperty("beginn")), ende,
                    (int) zahlOder(p.getProperty("schritt"), 300), st.size()));
        }
        l.sort(Comparator.comparingDouble(Aufzeichnung::beginn).reversed());
        return l;
    }

    private static double zahl(String s) {
        if (s == null || s.isBlank() || s.equals("null")) return Double.NaN;
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return Double.NaN; }
    }

    private static double zahlOder(String s, double o) {
        double x = zahl(s);
        return Double.isNaN(x) ? o : x;
    }

    @Override public synchronized List<Stand> staende(long id) throws IOException {
        File f = new File(aufzOrdner(id), "staende.jsonl");
        List<Stand> l = new ArrayList<>();
        if (!f.isFile()) return l;
        for (String z : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
            if (z.isBlank()) continue;
            Map<String, Object> o = Json.obj(Json.parse(z));
            double[] w = new double[Stand.NAMEN.length];
            for (int i = 0; i < w.length; i++) w[i] = Json.num(o, Stand.NAMEN[i]);
            Weather.Phase ph;
            try { ph = Weather.Phase.valueOf(Json.str(o, "lage")); } catch (RuntimeException e) { ph = Weather.Phase.KLAR; }
            l.add(Stand.aus(Json.num(o, "zeit"), ph, w, Json.str(o, "text")));
        }
        // dieselbe Zeit zweimal: die letzte gilt (wie MERGE in der Datenbank)
        l.sort(Comparator.comparingDouble(Stand::zeit));
        List<Stand> r = new ArrayList<>();
        for (Stand s : l) {
            if (!r.isEmpty() && r.get(r.size() - 1).zeit() == s.zeit()) r.set(r.size() - 1, s);
            else r.add(s);
        }
        return r;
    }

    @Override public synchronized int rohe(long id) {
        int n = 0;
        File[] tage = new File(ordner, "roh").listFiles(File::isDirectory);
        if (tage != null) for (File t : tage) {
            File[] fs = t.listFiles((x, nm) -> nm.startsWith(id + "_"));
            if (fs != null) n += fs.length;
        }
        return n;
    }

    @Override public synchronized int aufraeumen(int tage) throws IOException {
        LocalDate grenze = LocalDate.now(ZoneOffset.UTC).minusDays(Math.max(1, tage));
        File[] ds = new File(ordner, "roh").listFiles(File::isDirectory);
        int n = 0;
        if (ds != null) for (File d : ds) {
            LocalDate t;
            try { t = LocalDate.parse(d.getName()); } catch (RuntimeException e) { continue; }
            if (t.isBefore(grenze)) {
                loesche(d);
                n++;
            }
        }
        return n;
    }

    @Override public void close() { }

    /** JSON-Text maskieren. */
    static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> { if (c < 0x20) b.append(String.format("\\u%04x", (int) c)); else b.append(c); }
            }
        }
        return b.toString();
    }
}
