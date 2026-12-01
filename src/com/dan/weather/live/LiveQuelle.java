package com.dan.weather.live;

import com.dan.weather.Weather;
import com.dan.weather.Weather.Phase;
import com.dan.weather.Weather.Var;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Die Live-Quelle der Regie (Wetter W1): holt im Hintergrund Open-Meteo alle 15 min und Bright Sky alle 10 min
 * (WF16 A), legt jede Antwort als Datei ab und gibt den jüngsten Stand als {@link Weather.Feed} weiter. Beim Anlegen
 * liest sie die abgelegten Antworten des Orts, so gibt es auch ohne Netz sofort Wetter. Ohne Netz bleibt die letzte
 * Antwort; deckt sie die Zeit nicht mehr ab, geht die Regie frei weiter, und der Text sagt „offline“.
 * <pre>
 * LiveQuelle q = new LiveQuelle(Ort.HOOGE, LiveQuelle.standardOrdner());
 * q.start();
 * weather.startLive(q, uhr);
 * …
 * q.close();
 * </pre>
 * Ablage: {@code <ordner>/live/<ort>_openmeteo.json}, {@code _brightsky_jetzt.json}, {@code _brightsky_stunden.json}.
 */
public final class LiveQuelle implements Weather.Feed, AutoCloseable {
    /** Zustand des Abrufs. */
    public enum Zustand { START("wartet auf den ersten Abruf"), ONLINE("online"), OFFLINE("offline");
        public final String label;
        Zustand(String l) { label = l; }
    }

    /** Abstände der Abrufe in Sekunden (WF16 A). */
    public volatile int taktModell = 900, taktMessung = 600;

    private final File ordner;
    private volatile Ort ort;
    private volatile Livewetter daten;
    private volatile Zustand zustand = Zustand.START;
    private volatile String meldung = "";
    private volatile long offlineSeit;
    private final List<Consumer<LiveQuelle>> hoerer = new CopyOnWriteArrayList<>();
    private ScheduledExecutorService plan;

    /** Quelle für den Ort; liest die abgelegten Antworten des Orts aus ordner/live. */
    public LiveQuelle(Ort ort, File ordner) {
        this.ordner = ordner;
        this.ort = ort;
        this.daten = ausAblage(ort);
    }

    /** Ordner des Live-Wetters: {@code -Dwetter.ordner=…} oder {@code <home>/.wetter}. */
    public static File standardOrdner() {
        String p = System.getProperty("wetter.ordner");
        return p != null && !p.isBlank() ? new File(p) : new File(System.getProperty("user.home"), ".wetter");
    }

    public File ordner() { return ordner; }

    public Ort ort() { return ort; }

    public Livewetter daten() { return daten; }

    public Zustand zustand() { return zustand; }

    /** Letzte Meldung (Fehler eines Abrufs oder leer). */
    public String meldung() { return meldung; }

    /** Wird nach jedem Abruf gerufen (im Faden des Abrufs). */
    public void hoerer(Consumer<LiveQuelle> h) { hoerer.add(h); }

    /** Seit Wetter W3: bekommt jede rohe Antwort (Ort, was, JSON, Zeit in ms), etwa für die Aufzeichnung (com.dan.weather.db). */
    public interface Roh { void abruf(Ort ort, String was, String json, long ms); }

    private volatile Roh roh;

    /** Seit Wetter W3: der Hörer der rohen Antworten (einer; null: keiner). */
    public void rohHoerer(Roh r) { roh = r; }

    /** Startet die Abrufe im Hintergrund (der erste sofort). */
    public synchronized void start() {
        if (plan != null) return;
        plan = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Wetter live");
            t.setDaemon(true);
            return t;
        });
        plan.scheduleWithFixedDelay(this::holeModell, 0, taktModell, TimeUnit.SECONDS);
        plan.scheduleWithFixedDelay(this::holeMessung, 2, taktMessung, TimeUnit.SECONDS);
    }

    /** Wechselt den Ort: zuerst die Ablage des neuen Orts, dann sofort ein Abruf. */
    public void ort(Ort neu) {
        if (neu.equals(ort)) return;
        ort = neu;
        daten = ausAblage(neu);
        zustand = Zustand.START;
        melden();
        jetztHolen();
    }

    /** Beide Abrufe sofort (im Hintergrund, wenn gestartet; sonst hier). */
    public void jetztHolen() {
        ScheduledExecutorService p;
        synchronized (this) { p = plan; }
        if (p != null) { p.execute(this::holeModell); p.execute(this::holeMessung); }
        else { holeModell(); holeMessung(); }
    }

    @Override
    public synchronized void close() {
        if (plan != null) plan.shutdownNow();
        plan = null;
    }

    // ------------------------------------------------------------------ Abruf

    /** Holt Open-Meteo (bei HTTP 400 mit der kurzen Abfrage) und legt die Antwort ab. Fehler machen offline. */
    public void holeModell() {
        Ort o = ort;
        String note = null;
        try {
            String json;
            try { json = Netz.hole(OpenMeteo.url(o.breite(), o.laenge()), 30); }
            catch (IOException e) {
                if (!e.getMessage().startsWith("HTTP 400")) throw e;
                json = Netz.hole(OpenMeteo.url(o.breite(), o.laenge(), OpenMeteo.M15_KURZ, OpenMeteo.H1_KURZ), 30);
                note = "Open-Meteo: kurze Abfrage (" + e.getMessage() + ")";
            }
            OpenMeteo.Modell m = OpenMeteo.lies(json);
            ablegen(o, "openmeteo", json);
            if (!o.equals(ort)) return;
            Livewetter d = daten;
            daten = new Livewetter(o, m, d.jetzt, d.stunden, System.currentTimeMillis(), d.standMessung);
            online(note);
        } catch (Exception e) {
            offline("Open-Meteo: " + e.getMessage());
        }
        melden();
    }

    /** Holt Bright Sky (Messung und Stundenwerte von 3 h zurück bis 49 h voraus) und legt die Antworten ab. */
    public void holeMessung() {
        Ort o = ort;
        String note = null;
        try {
            double now = System.currentTimeMillis() / 1000.0;
            String j = Netz.hole(BrightSky.urlJetzt(o.breite(), o.laenge()), 30);
            BrightSky.Messung m = BrightSky.liesJetzt(j);
            ablegen(o, "brightsky_jetzt", j);
            BrightSky.Stunden s = null;
            try {
                String h = Netz.hole(BrightSky.urlStunden(o.breite(), o.laenge(), Math.floor(now / 3600) * 3600 - 3 * 3600, now + 49 * 3600), 30);
                s = BrightSky.liesStunden(h);
                ablegen(o, "brightsky_stunden", h);
            } catch (Exception e) {
                note = "Bright Sky, Stundenwerte: " + e.getMessage();
            }
            if (!o.equals(ort)) return;
            Livewetter d = daten;
            daten = new Livewetter(o, d.modell, m, s != null ? s : d.stunden, d.standModell, System.currentTimeMillis());
            online(note);
        } catch (Exception e) {
            offline("Bright Sky: " + e.getMessage());
        }
        melden();
    }

    private void online(String note) {
        zustand = Zustand.ONLINE;
        offlineSeit = 0;
        meldung = note == null ? "" : note;
    }

    private void offline(String m) {
        if (zustand != Zustand.OFFLINE) offlineSeit = System.currentTimeMillis();
        zustand = Zustand.OFFLINE;
        meldung = m;
    }

    private void melden() { for (Consumer<LiveQuelle> h : hoerer) try { h.accept(this); } catch (RuntimeException ignore) { } }

    // ------------------------------------------------------------------ Ablage

    /** Die Datei der Ablage für den Ort und die Antwort (openmeteo, brightsky_jetzt, brightsky_stunden). */
    public File ablageDatei(Ort o, String was) { return new File(new File(ordner, "live"), o.slug() + "_" + was + ".json"); }

    private void ablegen(Ort o, String was, String json) throws IOException {
        File f = ablageDatei(o, was);
        f.getParentFile().mkdirs();
        File tmp = new File(f.getPath() + ".neu");
        Files.writeString(tmp.toPath(), json, StandardCharsets.UTF_8);
        try { Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException e) { Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING); }
        Roh r = roh;                                                        // seit Wetter W3
        if (r != null) try { r.abruf(o, was, json, System.currentTimeMillis()); } catch (RuntimeException ignore) { }
    }

    /** Der Stand aus den abgelegten Antworten des Orts (fehlende oder kaputte Dateien bleiben leer). */
    Livewetter ausAblage(Ort o) {
        OpenMeteo.Modell m = null;
        BrightSky.Messung j = null;
        BrightSky.Stunden s = null;
        long sm = 0, sj = 0;
        try { File f = ablageDatei(o, "openmeteo"); if (f.isFile()) { m = OpenMeteo.lies(Files.readString(f.toPath(), StandardCharsets.UTF_8)); sm = f.lastModified(); } }
        catch (Exception e) { meldung = "Ablage Open-Meteo: " + e.getMessage(); }
        try { File f = ablageDatei(o, "brightsky_jetzt"); if (f.isFile()) { j = BrightSky.liesJetzt(Files.readString(f.toPath(), StandardCharsets.UTF_8)); sj = f.lastModified(); } }
        catch (Exception e) { meldung = "Ablage Bright Sky: " + e.getMessage(); }
        try { File f = ablageDatei(o, "brightsky_stunden"); if (f.isFile()) s = BrightSky.liesStunden(Files.readString(f.toPath(), StandardCharsets.UTF_8)); }
        catch (Exception e) { meldung = "Ablage Bright Sky: " + e.getMessage(); }
        return new Livewetter(o, m, j, s, sm, sj);
    }

    // ------------------------------------------------------------------ Feed (der jüngste Stand)

    @Override
    public double value(Var v, double t) { return daten.value(v, t); }

    @Override
    public Phase phase(double t) { return daten.phase(t); }

    @Override
    public boolean covers(double t) { return daten.covers(t); }

    @Override
    public String name() { return daten.name(); }

    @Override
    public double nextChange(double t) { return daten.nextChange(t); }

    @Override
    public double tendency(double t) { return daten.tendency(t); }

    @Override
    public String text(double t) {
        String s = daten.text(t);
        return switch (zustand) {
            case ONLINE -> s;
            case START -> s + " · " + Zustand.START.label;
            case OFFLINE -> s + " · offline seit " + Livewetter.uhr(offlineSeit / 1000.0);
        };
    }
}
