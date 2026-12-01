package com.dan.weather.db;

import com.dan.weather.Weather;
import com.dan.weather.live.LiveQuelle;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Zeichnet auf (seit Wetter W3, WF24 A): den Stand der Regie alle {@link #schritt} Sekunden ihrer Zeit (Vorgabe 300) und,
 * an einer {@link LiveQuelle} hängend, jede rohe Antwort (Open-Meteo, Bright Sky). Geschrieben wird in einem eigenen
 * Faden, damit kein Bild auf die Datenbank wartet; Fehler werden gezählt, der letzte bleibt lesbar. Einmal am Tag (und beim
 * Beginn) räumt er die rohen Antworten auf, die älter als {@link #rohTage} Tage sind.
 */
public final class Aufzeichner implements AutoCloseable {
    public final Ablage ablage;
    public final long id;
    public final int schritt;
    public volatile int rohTage = 14;
    private final ExecutorService faden = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Wetter Aufzeichnung");
        t.setDaemon(true);
        return t;
    });
    private final AtomicInteger staende = new AtomicInteger(), rohe = new AtomicInteger(), fehler = new AtomicInteger();
    private volatile String letzterFehler;
    private double naechster = Double.NaN, letzter = Double.NaN;
    private long aufgeraeumt;
    private LiveQuelle quelle;
    private volatile boolean zu;

    /** Beginnt eine Aufzeichnung (Ort darf null sein; art LIVE, SZENARIO, FREI oder PRUEFUNG). */
    public Aufzeichner(Ablage ablage, String ort, String art, String text, double beginn, int schritt) throws Exception {
        this.ablage = ablage;
        this.schritt = schritt > 0 ? schritt : 300;
        id = ablage.aufzeichnungBeginnen(ort, art, text, beginn, this.schritt);
        aufraeumen();
    }

    /** Hängt sich an die rohen Antworten der Quelle. */
    public Aufzeichner an(LiveQuelle q) {
        quelle = q;
        q.rohHoerer((ort, was, json, ms) -> roh(ms / 1000.0, was, json));
        return this;
    }

    /**
     * Der Stand der Regie nach update: schreibt, wenn ihre Zeit über das nächste Vielfache des Schritts läuft (springt sie
     * zurück oder um mehr als einen Tag, beginnt die Zählung neu).
     */
    public synchronized void stand(Weather.Snapshot s) {
        if (zu || s == null) return;
        double t = s.time();
        if (!Double.isNaN(letzter) && (t < letzter || t - letzter > 86_400)) naechster = Double.NaN;
        letzter = t;
        if (Double.isNaN(naechster)) naechster = Math.floor(t / schritt) * schritt;
        if (t < naechster) return;
        Stand st = Stand.aus(s);
        // die Zeit auf den Schritt (so liegen Stände verschiedener Läufe auf denselben Zeiten)
        Stand gerundet = new Stand(naechster, st.lage(), st.wind(), st.richtung(), st.boeigkeit(), st.boe(), st.bedeckung(), st.hoch(), st.wolke(),
                st.regen(), st.sicht(), st.nebel(), st.druck(), st.tendenz(), st.temperatur(), st.feuchte(), st.duenung(), st.gewitter(), st.schnee(),
                st.hagel(), st.naesse(), st.text());
        naechster = (Math.floor(t / schritt) + 1) * schritt;
        faden.execute(() -> {
            try {
                ablage.stand(id, gerundet);
                staende.incrementAndGet();
            } catch (Exception e) {
                fehler(e);
            }
        });
        if (System.currentTimeMillis() - aufgeraeumt > 86_400_000L) aufraeumen();
    }

    /** Eine rohe Antwort (Zeit in s seit 1970). */
    public void roh(double zeit, String quelle, String json) {
        if (zu) return;
        faden.execute(() -> {
            try {
                ablage.roh(id, zeit, quelle, json);
                rohe.incrementAndGet();
            } catch (Exception e) {
                fehler(e);
            }
        });
    }

    private void aufraeumen() {
        aufgeraeumt = System.currentTimeMillis();
        faden.execute(() -> {
            try { ablage.aufraeumen(rohTage); } catch (Exception e) { fehler(e); }
        });
    }

    private void fehler(Exception e) {
        fehler.incrementAndGet();
        letzterFehler = Zugang.erste(e);
    }

    public int staende() { return staende.get(); }

    public int rohe() { return rohe.get(); }

    public int fehler() { return fehler.get(); }

    public String letzterFehler() { return letzterFehler; }

    /** Text für die Anzeige. */
    public String text() {
        return String.format(java.util.Locale.GERMAN, "Aufzeichnung %d: %d Stände, %d rohe Antworten%s", id, staende.get(), rohe.get(),
                fehler.get() == 0 ? "" : ", " + fehler.get() + " Fehler (" + letzterFehler + ")");
    }

    /** Wartet, bis alles geschrieben ist (für Prüfungen). */
    public void warten() {
        try { faden.submit(() -> { }).get(30, TimeUnit.SECONDS); } catch (Exception e) { fehler(e); }
    }

    /** Beendet die Aufzeichnung (Ende = letzte Zeit der Regie). */
    @Override public synchronized void close() {
        if (zu) return;
        zu = true;
        if (quelle != null) quelle.rohHoerer(null);
        double ende = letzter;
        faden.execute(() -> {
            try { if (!Double.isNaN(ende)) ablage.aufzeichnungBeenden(id, ende); } catch (Exception e) { fehler(e); }
        });
        faden.shutdown();
        try { faden.awaitTermination(15, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
