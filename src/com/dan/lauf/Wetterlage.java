package com.dan.lauf;

import com.dan.render.wetter.Wetterwerte;
import com.dan.weather.Scenario;
import com.dan.weather.Weather;
import com.dan.weather.live.LiveQuelle;
import com.dan.weather.live.Ort;

import java.io.File;

/**
 * Die Brücke von der Wetterregie zum Bild (seit Wetter W2, Wetter-Werkbuch 5): führt eine {@link Weather} – Szenario, freie
 * Regie oder Live-Wetter aus {@link LiveQuelle} – und setzt daraus je Bild die {@link Wetterwerte} für render.wetter. Die
 * Schicht lauf darf seit W2 den Kern von {@code com.dan.weather} kennen (reines JDK); render kennt ihn nicht.
 * <ul>
 * <li><b>Zeit:</b> Szenario und freie Regie laufen auf der Szenenzeit (ein Szenario beginnt, wenn es gewählt wird);
 * Live-Wetter auf der Uhr des Rechners, egal welche Zeit die Szene zeigt.</li>
 * <li><b>Wolken:</b> Basis aus dem Taupunktabstand (125 m je K, Espy) [G], nach Art begrenzt; Dicke nach Art [G]; hat
 * die Regie Schichten (Bezugshöhe), gelten ihre.</li>
 * <li><b>Schneedecke:</b> wächst mit dem Schneefall (1 cm je cm/h und Stunde), schmilzt über 0,5 °C mit 0,17 cm je K und
 * Stunde und im Regen mit 0,02 cm je mm [G]; Nässe aus der Regie.</li>
 * </ul>
 */
public final class Wetterlage implements AutoCloseable {
    public enum Art {
        AUS("aus"), SZENARIO("Szenario"), FREI("freie Regie"), LIVE("Live"),
        /** Ein fester Stand (Standbild, Prüfung): kein Lauf der Regie. */
        FEST("fest"),
        /** Seit W3: eine Aufzeichnung aus der Ablage (com.dan.weather.db), auf der Szenenzeit abgespielt. */
        WIEDERGABE("Aufzeichnung");
        public final String label;
        Art(String l) { label = l; }
    }

    public final Weather regie = new Weather();
    public final Wetterwerte werte = new Wetterwerte();
    /** Ordner für die Ablage des Live-Wetters (wie WeatherDemo). */
    public volatile File ordner = LiveQuelle.standardOrdner();
    /** Stufe der Wolken und des Niederschlags: 0 niedrig, 1 mittel, 2 hoch. */
    public volatile int stufe = 2;

    private volatile Art art = Art.AUS;
    private volatile Scenario szenario;
    private volatile Weather.Phase phase = Weather.Phase.KLAR;
    private volatile Ort ort = Ort.HOOGE;
    private LiveQuelle quelle;
    private volatile Weather.Snapshot stand;
    private volatile boolean neu = true;
    /** Seit W6a: wann die Regie (Regiebuch, freie Regie, Wiedergabe) zuletzt begann – Szenenzeit, s seit 1970. */
    private double beginnT = Double.NaN;
    private double letzteT = Double.NaN;
    private long letzteNs;
    private double schneeM;

    public Art art() { return art; }

    public Scenario szenario() { return szenario; }

    public Ort ort() { return ort; }

    public LiveQuelle quelle() { return quelle; }

    /** Der letzte Stand der Regie (null vor dem ersten Bild oder aus). */
    public Weather.Snapshot stand() { return stand; }

    // ------------------------------------------------------------------ seit W3: Ablage, Aufzeichnung, Wiedergabe

    private com.dan.weather.db.Ablage ablage;
    private com.dan.weather.db.Aufzeichner aufzeichner;
    private volatile boolean aufzeichnen;
    private volatile com.dan.weather.db.Wiedergabe wiedergabe;
    private volatile com.dan.weather.db.Ablage.Aufzeichnung abgespielt;

    /** Die Ablage der Wetter-Engine (Datenbank WETTER oder Dateien unter ~/.wetter), beim ersten Aufruf geöffnet. */
    public synchronized com.dan.weather.db.Ablage ablage() {
        if (ablage == null) ablage = com.dan.weather.db.Ablage.oeffnen(ordner);
        return ablage;
    }

    /** Seit W4: die Ablage, wenn sie schon offen ist (null sonst); öffnet nichts (für die Oberfläche). */
    public com.dan.weather.db.Ablage ablageOffen() { return ablage; }

    /** Seit W3: Live-Wetter aufzeichnen (Stand alle 5 min und die rohen Antworten), solange Live läuft. */
    public synchronized void aufzeichnen(boolean an) {
        aufzeichnen = an;
        if (!an) stopAufzeichnung();
        else if (art == Art.LIVE && quelle != null) startAufzeichnung();
    }

    public boolean aufzeichnen() { return aufzeichnen; }

    /** Der laufende Aufzeichner (oder null). */
    public com.dan.weather.db.Aufzeichner aufzeichner() { return aufzeichner; }

    private void startAufzeichnung() {
        if (aufzeichner != null) return;
        try {
            aufzeichner = new com.dan.weather.db.Aufzeichner(ablage(), ort.name(), "LIVE", "Live " + ort.name() + " (Wetterbühne)",
                    System.currentTimeMillis() / 1000.0, 300).an(quelle);
        } catch (Exception e) {
            com.dan.weather.db.Zugang.letzterFehler = "Aufzeichnung: " + e.getMessage();
        }
    }

    private void stopAufzeichnung() {
        if (aufzeichner != null) aufzeichner.close();
        aufzeichner = null;
    }

    /** Seit W3: spielt eine Aufzeichnung ab (ab ihrem Anfang zur Szenenzeit des nächsten Bilds). */
    public synchronized void wiedergabe(com.dan.weather.db.Ablage.Aufzeichnung a) throws Exception {
        java.util.List<com.dan.weather.db.Stand> st = ablage().staende(a.id());
        if (st.isEmpty()) throw new IllegalStateException("Aufzeichnung " + a.id() + " hat keine Stände");
        stopLive();
        wiedergabe = new com.dan.weather.db.Wiedergabe(st, a.ort() == null ? "#" + a.id() : a.ort(), a.schritt());
        abgespielt = a;
        art = Art.WIEDERGABE;
        neu = true;
    }

    /** Die laufende Wiedergabe (oder null). */
    public com.dan.weather.db.Wiedergabe wiedergabe() { return wiedergabe; }

    public synchronized void aus() {
        art = Art.AUS;
        werte.an = false;
        stopLive();
    }

    /** Ein Szenario ab der nächsten Szenenzeit. */
    public synchronized void szenario(Scenario s) {
        stopLive();
        szenario = s;
        art = Art.SZENARIO;
        neu = true;
    }

    /** Die freie Regie ab der Lage p. */
    public synchronized void frei(Weather.Phase p) {
        stopLive();
        phase = p;
        art = Art.FREI;
        neu = true;
    }

    /** Live-Wetter am Ort o (lädt im Hintergrund; bis zum ersten Abruf trägt die freie Regie). */
    public synchronized void live(Ort o) {
        ort = o;
        if (quelle == null) {
            quelle = new LiveQuelle(o, ordner);
            quelle.start();
        } else quelle.ort(o);
        art = Art.LIVE;
        neu = true;
        if (aufzeichnen) startAufzeichnung();
    }

    private void stopLive() {
        stopAufzeichnung();
        if (quelle != null) {
            quelle.close();
            quelle = null;
        }
    }

    private volatile Weather.Snapshot fest;

    /** Ein fester Stand der Regie mit der Schneedecke m (für Standbilder und Prüfungen). */
    public synchronized void fest(Weather.Snapshot s, double m) {
        stopLive();
        fest = s;
        schneeM = Math.max(0, m);
        art = Art.FEST;
    }

    /** Die Schneedecke (m) von Hand, etwa für ein Standbild. */
    public synchronized void schneedecke(double m) { schneeM = Math.max(0, m); }

    /**
     * Seit Wetter W5a: lässt die Regie vom Beginn tVon bis tBis (s seit 1970) in Schritten von zwei Minuten laufen, die
     * Schneedecke von null an – für ein Bild mitten in einer Szene (Vorschau, Film ab einer späteren Zeit): die Decke wächst
     * nur Schritt für Schritt. Nur für Regiebuch, freie Regie und Wiedergabe; live und fest bleibt es, wie es ist.
     */
    /**
     * Seit Wetter W6a: wann die Regie zuletzt begann (s seit 1970; NaN, solange sie nach dem Setzen noch nicht lief). Ein
     * Regiebuch, das man mitten in der Szene wählt, beginnt dort – der Vorlauf nach einem Sprung beginnt auch dort.
     */
    public synchronized double beginn() { return neu ? Double.NaN : beginnT; }

    public synchronized void vorlauf(double tVon, double tBis) {
        if (art != Art.SZENARIO && art != Art.FREI && art != Art.WIEDERGABE) return;
        neu = true;
        schneeM = 0;
        letzteT = Double.NaN;
        for (double t = tVon; t < tBis; t += 120) stand(t, 0);
    }

    /**
     * Der Stand zur Szenenzeit t (s seit 1970) für das nächste Bild; setzt {@link #werte}. Gibt null zurück, wenn das Wetter
     * aus ist.
     */
    public synchronized Weather.Snapshot stand(double tSzene) { return stand(tSzene, Double.NaN); }

    /**
     * Seit Wetter W5a: wie {@link #stand(double)}, die Böen nach realDt Sekunden der Uhr des Bilds (NaN: der Uhr des
     * Rechners). Mit der Uhr des Bilds hängt ein Film nur von seiner Folge ab, nicht vom Rechner.
     */
    public synchronized Weather.Snapshot stand(double tSzene, double realDt) {
        if (art == Art.AUS) {
            werte.an = false;
            stand = null;
            return null;
        }
        if (art == Art.FEST) {
            stand = fest;
            uebertragen(fest, schneeM, werte);
            werte.zeit = tSzene;
            werte.stufe = stufe;
            return fest;
        }
        long ns = System.nanoTime();
        double real = !Double.isNaN(realDt) ? Math.max(0, Math.min(1, realDt)) : letzteNs == 0 ? 0 : Math.min(1, (ns - letzteNs) * 1e-9);
        letzteNs = ns;
        double t = art == Art.LIVE ? System.currentTimeMillis() / 1000.0 : tSzene;
        if (neu) {
            switch (art) {
                case SZENARIO -> regie.start(szenario, t);
                case FREI -> regie.startFree(t, phase);
                case LIVE -> regie.startLive(quelle, t);
                case WIEDERGABE -> regie.startLive(wiedergabe.ab(t, Double.NaN), t);
                default -> { }
            }
            neu = false;
            letzteT = Double.NaN;
            beginnT = t;                                                    // seit W6a
        }
        Weather.Snapshot s = regie.update(t, real);
        com.dan.weather.db.Aufzeichner az = aufzeichner;
        if (az != null) az.stand(s);
        double dt = Double.isNaN(letzteT) ? 0 : t - letzteT;
        letzteT = t;
        if (dt > 0 && dt < 6 * 3600) schneeM = schnee(schneeM, s, dt);
        stand = s;
        uebertragen(s, schneeM, werte);
        werte.zeit = tSzene;
        werte.stufe = stufe;
        return s;
    }

    /** Die Schneedecke nach dt Sekunden (m). */
    static double schnee(double m, Weather.Snapshot s, double dt) {
        double h = dt / 3600;
        m += Math.max(0, s.snow()) * 0.01 * h;
        if (s.temperature() > 0.5) m -= 0.0017 * (s.temperature() - 0.5) * h;
        m -= 0.0002 * Math.max(0, s.rain()) * h;
        return Math.max(0, m);
    }

    /** Dicke der Wolkenarten (m) wie Weather.KIND_THICKNESS, der Turm des Cumulonimbus fürs Bild höher [G]. */
    static final double[] DICKE = {1200, 600, 400, 2500, 6000};

    /** Überträgt einen Stand der Regie auf die Werte des Bilds (ohne Zeit und Stufe). */
    public static void uebertragen(Weather.Snapshot s, double schneeM, Wetterwerte w) {
        w.an = true;
        int art = s.cloud() == null ? 2 : s.cloud().ordinal();
        w.art = art;
        w.bedeckung = Math.max(0, Math.min(1, s.oktas() / 8));
        w.hoch = Math.max(0, Math.min(1, s.high()));
        double lcl = 125 * Math.max(0, s.temperature() - s.dewPoint());
        double basis = switch (art) {
            case 0 -> clamp(lcl, 500, 2000);
            case 1 -> clamp(lcl, 400, 1500);
            case 3 -> clamp(lcl, 300, 900);
            case 4 -> clamp(lcl, 500, 1500);
            default -> clamp(lcl, 150, 400);
        };
        double ober = basis + DICKE[Math.max(0, Math.min(4, art))];
        if (s.hasHeight() && !Double.isNaN(s.cloudBase()) && !Double.isNaN(s.cloudTop()) && s.cloudTop() > s.cloudBase() + 50) {
            basis = s.cloudBase();
            ober = s.cloudTop();
        }
        w.basis = basis;
        w.obergrenze = ober;
        w.regen = Math.max(0, s.rain());
        w.schnee = Math.max(0, s.snow());
        w.hagel = Math.max(0, s.hail());
        double rad = Math.toRadians(s.fromDeg());
        w.windOst = -s.wind() * Math.sin(rad);
        w.windNord = -s.wind() * Math.cos(rad);
        w.boe = s.wind() > 0.3 ? Math.max(1, s.gustNow() / s.wind()) : 1;
        // Die Regie führt die Sicht ab 1 km, darunter den Nebel; die wirksame Sicht nimmt beides zusammen
        w.nebel = Math.max(0, Math.min(1, s.fog()));
        w.sichtKm = Math.max(0.03, s.visibilityKm());
        w.temperatur = s.temperature();
        w.taupunkt = s.dewPoint();                                          // seit S10c: für das Trocknen des Bodens
        w.nebelHoehe = s.phase() == Weather.Phase.NEBEL ? 200 : 80 + 120 * (1 - w.nebel);
        w.naesse = Math.max(0, Math.min(1, s.wetness()));
        w.schneedecke = schneeM;
        w.gewitter = Math.max(0, Math.min(4, s.thunder()));
    }

    static double clamp(double x, double a, double b) { return Math.max(a, Math.min(b, x)); }

    // ------------------------------------------------------------------ seit W4: Statuszeile und Wetterkarte (WF32 A)

    static final String[] RICHTUNG = {"N", "NNO", "NO", "ONO", "O", "OSO", "SO", "SSO", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW"};

    /** Himmelsrichtung (16 Striche) zu einem Winkel in Grad. */
    public static String richtung(double grad) { return RICHTUNG[(int) Math.floorMod(Math.round(grad / 22.5), 16)]; }

    static String f(String fmt, Object... a) { return String.format(java.util.Locale.GERMAN, fmt, a); }

    /** Niederschlag in Worten mit Rate (oder „trocken“). */
    static String niederschlag(Weather.Snapshot s) {
        Weather.PrecipType p = s.precipType();
        if (p == Weather.PrecipType.KEIN || s.precipitation() < 0.05) return "trocken";
        if (p == Weather.PrecipType.SCHNEE) return f("Schnee %.1f cm/h", s.snow());
        if (p == Weather.PrecipType.HAGEL || p == Weather.PrecipType.GRAUPEL) return f("%s, Regen %.1f mm/h", p.label, s.rain());
        return f("%s %.1f mm/h", p.label, s.rain());
    }

    /** Sicht in Worten (m unter 1 km). */
    String sicht() {
        double k = werte.sichtGesamt();
        return k < 1 ? f("%.0f m", 1000 * k) : f("%.0f km", k);
    }

    /** Was gerade gilt, kurz: Live mit Ort, Name des Regiebuchs, freie Regie, Aufzeichnung. */
    public String was() {
        return switch (art) {
            case AUS -> "aus";
            case SZENARIO -> szenario != null ? szenario.name() : "Szenario";
            case LIVE -> "Live " + ort.name();
            case FEST -> "fest";
            case WIEDERGABE -> abgespielt != null ? "Aufzeichnung " + abgespielt : "Aufzeichnung";
            default -> "freie Regie";
        };
    }

    /** Seit W4 (WF32 A): kurzer Text für die Statuszeile; leer, wenn das Wetter aus ist. */
    public String kurz() {
        Weather.Snapshot s = stand;
        if (art == Art.AUS || s == null) return "";
        return f("%s: %s, Bft %d (Böen %.0f m/s), %s, Sicht %s, %.0f °C", was(), s.phase().label, s.beaufort(), s.gustNow(), niederschlag(s), sicht(),
                s.temperature());
    }

    /** Seit W4 (WF32 A): die Zeilen der Wetterkarte, je {Bezeichnung, Wert}; leer, wenn das Wetter aus ist. */
    public java.util.List<String[]> karte() {
        java.util.List<String[]> l = new java.util.ArrayList<>();
        Weather.Snapshot s = stand;
        if (art == Art.AUS || s == null) return l;
        l.add(new String[] {"Wetter", was()});
        l.add(new String[] {"Lage", s.phase().label + (s.stepText() == null || s.stepText().isBlank() || art == Art.LIVE ? "" : " · " + s.stepText())});
        l.add(new String[] {"Wind", f("Bft %d · %.0f m/s aus %s (%.0f°)", s.beaufort(), s.wind(), richtung(s.fromDeg()), s.fromDeg())});
        l.add(new String[] {"Böen", f("%.0f m/s, bis %.0f m/s", s.gustNow(), s.gustMax())});
        l.add(new String[] {"Niederschlag", niederschlag(s)});
        l.add(new String[] {"Sicht", sicht() + (s.fog() > 0.3 ? f(", Nebel %.0f %%", 100 * s.fog()) : "")});
        l.add(new String[] {"Temperatur", f("%.1f °C, Taupunkt %.1f °C", s.temperature(), s.dewPoint())});
        String wo = s.cloud() == null ? "" : switch (s.cloud()) {
            case CUMULUS -> "Cumulus";
            case STRATOCUMULUS -> "Stratocumulus";
            case STRATUS -> "Stratus";
            case NIMBOSTRATUS -> "Nimbostratus";
            case CUMULONIMBUS -> "Cumulonimbus";
        };
        l.add(new String[] {"Wolken", f("%.0f/8 %s, Basis %.0f m", s.oktas(), wo, werte.basis)});
        l.add(new String[] {"Luftdruck", f("%.0f hPa, %s", s.pressure(), s.tendencyText())});
        if (s.thunder() > 0) l.add(new String[] {"Gewitter", f("Stufe %d von 4", s.thunder())});
        if (werte.schneedecke > 0.002) l.add(new String[] {"Schneedecke", f("%.0f cm", 100 * werte.schneedecke)});
        if (s.next() != null && !Double.isNaN(s.nextInH()) && art != Art.LIVE && art != Art.WIEDERGABE)
            l.add(new String[] {"Nächste Lage", f("%s in %.1f h", s.next().label, s.nextInH())});
        String q = switch (art) {
            case LIVE -> (quelle != null ? quelle.zustand().label : "") + (s.stepText() == null || s.stepText().isBlank() ? "" : " · " + s.stepText());
            case WIEDERGABE -> "Ablage: " + (ablage == null ? "–" : ablage.name());
            case SZENARIO -> f("Regiebuch, Schritt %d von %d", s.step() + 1, s.steps());
            default -> "Regie";
        };
        l.add(new String[] {"Quelle und Stand", q});
        return l;
    }

    /** Kurzer Text für Einblendung und Status. */
    public String text() {
        Weather.Snapshot s = stand;
        if (art == Art.AUS || s == null) return "Wetter aus";
        String quelleText = art == Art.LIVE && quelle != null ? " · " + quelle.zustand().label : "";
        String was = switch (art) {
            case SZENARIO -> szenario != null ? szenario.name() : "Szenario";
            case LIVE -> "Live " + ort.name();
            case FEST -> "fest";
            case WIEDERGABE -> abgespielt != null ? "Aufzeichnung " + abgespielt : "Aufzeichnung";
            default -> "freie Regie";
        };
        return String.format(java.util.Locale.GERMAN, "%s%s: %s, %s, Wind %.0f m/s aus %.0f°, Sicht %s, %.1f °C%s", was, quelleText, s.phase().label,
                s.precipType().label, s.wind(), s.fromDeg(), werte.sichtGesamt() < 1 ? String.format(java.util.Locale.GERMAN, "%.0f m", 1000 * werte.sichtGesamt())
                        : String.format(java.util.Locale.GERMAN, "%.0f km", werte.sichtGesamt()), s.temperature(),
                werte.schneedecke > 0.002 ? String.format(java.util.Locale.GERMAN, ", Schnee %.0f cm", 100 * werte.schneedecke) : "");
    }

    @Override public synchronized void close() {
        stopLive();
        if (ablage != null) ablage.close();
    }
}
