package com.dan.weather.live;

import com.dan.weather.Weather;
import com.dan.weather.Weather.Phase;
import com.dan.weather.Weather.Var;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;

/**
 * Echtes Wetter an einem Ort als Eingang der Regie (Wetter W1): das Modell von Open-Meteo, die jüngste Messung und
 * die Stundenwerte von Bright Sky, zu einem Stand zusammengefasst. Unveränderlich; {@link LiveQuelle} tauscht den
 * Stand nach jedem Abruf aus.
 * <ul>
 * <li><b>Messung oder Modell (WF14 A):</b> um die Zeit der Messung gilt die Messung, in der Stunde danach gleitet es
 * auf die Kurve des Modells ({@link #gewicht}). Sicht und Nebel kommen immer aus Bright Sky (jetzt aus der Messung,
 * danach aus den Stundenwerten); ohne sie aus Wettercode und Niederschlag.</li>
 * <li><b>Schauerzellen (WF13 A):</b> der schauerartige Teil des Niederschlags im Modell (Anteil der Schauer an der
 * Stundensumme, bei Schauercodes mindestens 0,8) kommt in Zellen von 4–8 min Breite, je halbe Stunde eine; das Mittel
 * bleibt. Hagel kommt immer in Zellen.</li>
 * <li><b>Sicht und Nebel:</b> unter 1 km steht die Sicht auf 1 km und der Nebel so, dass
 * {@link Weather.Snapshot#effectiveVisibilityKm()} die gemessene Sicht ergibt (Nebel nach WMO unter 1 km).</li>
 * </ul>
 */
public final class Livewetter implements Weather.Feed {
    /** So weit vor und nach ihrer Zeit wirkt eine Messung (s); ohne Modell hält sie {@link #NUR_MESSUNG}. */
    public static final double MESSUNG_VOR = 3600, MESSUNG_NACH = 3600, NUR_MESSUNG = 3 * 3600;
    /** Open-Meteo rechnet 0,7 cm Neuschnee je mm Wasser. */
    public static final double CM_JE_MM = 0.7;
    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    public final Ort ort;
    public final OpenMeteo.Modell modell;
    public final BrightSky.Messung jetzt;
    public final BrightSky.Stunden stunden;
    /** Wann die Antworten geholt wurden (ms seit 1970, 0 = nie). */
    public final long standModell, standMessung;
    private final long seed;
    private double ncKey = Double.NaN, ncVal = Double.NaN;

    public Livewetter(Ort ort, OpenMeteo.Modell modell, BrightSky.Messung jetzt, BrightSky.Stunden stunden, long standModell, long standMessung) {
        this.ort = ort;
        this.modell = modell;
        this.jetzt = jetzt;
        this.stunden = stunden;
        this.standModell = standModell;
        this.standMessung = standMessung;
        this.seed = ort.slug().hashCode() * 0x9E3779B97F4A7C15L;
    }

    /** Ohne Daten. */
    public static Livewetter leer(Ort ort) { return new Livewetter(ort, null, null, null, 0, 0); }

    public boolean hatDaten() { return modell != null || jetzt != null; }

    // ------------------------------------------------------------------ Feed

    @Override
    public boolean covers(double t) {
        if (modell != null && modell.covers(t)) return true;
        return jetzt != null && t >= jetzt.zeit() - MESSUNG_VOR && t <= jetzt.zeit() + NUR_MESSUNG;
    }

    @Override
    public String name() { return "Live · " + ort.name(); }

    @Override
    public String text(double t) {
        StringBuilder b = new StringBuilder();
        if (modell != null) b.append("Open-Meteo ").append(uhr(standModell / 1000.0));
        if (jetzt != null) b.append(b.length() > 0 ? " · " : "").append("Bright Sky ").append(jetzt.station()).append(' ').append(uhr(jetzt.zeit()));
        return b.length() == 0 ? "keine Daten" : b.toString();
    }

    /**
     * Gewicht der Messung zur Zeit t (0..1): 1 von der Messung bis zum Abruf (Bright Sky liefert die Messung oft 20–30
     * min alt; höchstens 1 h nach der Messung), in der Stunde danach auf 0.
     */
    public double gewicht(double t) {
        if (jetzt == null || Double.isNaN(jetzt.zeit())) return 0;
        double tm = jetzt.zeit(), ta = Math.min(Math.max(tm, standMessung / 1000.0), tm + MESSUNG_NACH);
        double w = smooth(tm - MESSUNG_VOR, tm - 900, t) * (1 - smooth(ta, ta + MESSUNG_NACH, t));
        // ohne Modell an dieser Stelle hält die Messung
        if ((modell == null || !modell.covers(t)) && t >= tm - MESSUNG_VOR && t <= tm + NUR_MESSUNG) return 1;
        return w;
    }

    @Override
    public double value(Var v, double t) {
        double w = gewicht(t);
        return switch (v) {
            case WIND -> mix(mWind(t), jetzt == null ? Double.NaN : jetzt.wind(), w);
            case DIRECTION -> mixAngle(modell == null ? Double.NaN : modell.m("wind_direction_10m").angleAt(t), jetzt == null ? Double.NaN : jetzt.richtung(), w);
            case GUST -> {
                double wind = value(Var.WIND, t), gust = mix(mGust(t), jetzt == null ? Double.NaN : jetzt.boe(), w);
                if (Double.isNaN(wind) || Double.isNaN(gust)) yield Double.NaN;
                yield clamp((gust / Math.max(1, wind) - 1) / 2.5, 0.05, 0.6);
            }
            case COVER -> {
                double c = mix(mH("cloud_cover", t), jetzt == null ? Double.NaN : jetzt.bedeckung(), w);
                yield Double.isNaN(c) ? Double.NaN : clamp(c / 12.5, 0, 8);
            }
            case HIGH -> { double h = mH("cloud_cover_high", t); yield Double.isNaN(h) ? Double.NaN : clamp(h / 100, 0, 1); }
            case CLOUD -> wolke(t, w);
            case RAIN -> regen(t, w);
            case SNOW -> schnee(t, w);
            case HAIL -> hagel(t, w);
            case VISIBILITY -> { double s = sicht(t, w); yield Double.isNaN(s) ? Double.NaN : Math.max(1, s); }
            case FOG -> { double s = sicht(t, w); yield Double.isNaN(s) ? Double.NaN : s >= 1 ? 0 : clamp((1 - s) / 0.97, 0, 1); }
            case PRESSURE -> mix(mH("pressure_msl", t), jetzt == null ? Double.NaN : jetzt.druck(), w);
            case TEMPERATURE -> mix(mM("temperature_2m", t), jetzt == null ? Double.NaN : jetzt.temperatur(), w);
            case HUMIDITY -> {
                double h = mM("relative_humidity_2m", t);
                if (Double.isNaN(h)) h = mH("relative_humidity_2m", t);
                yield mix(h, jetzt == null ? Double.NaN : jetzt.feuchte(), w);
            }
            case THUNDER -> {
                double m = codeGewitter(code(t)), j = "thunderstorm".equals(zustandJetzt()) ? 2 : jetzt != null && jetzt.zustand() != null ? 0 : Double.NaN;
                yield w >= 0.5 && !Double.isNaN(j) ? j : Double.isNaN(m) ? j : m;
            }
            default -> Double.NaN;   // Dünung: die Lage
        };
    }

    @Override
    public Phase phase(double t) {
        double code = code(t);
        int c = Double.isNaN(code) ? -1 : (int) code;
        String z = gewicht(t) >= 0.5 ? zustandJetzt() : null;
        double wind = value(Var.WIND, t), snow = value(Var.SNOW, t), hail = value(Var.HAIL, t), fog = value(Var.FOG, t);
        if (Double.isNaN(wind)) wind = 0;
        if (c >= 95 || "thunderstorm".equals(z)) return Phase.GEWITTER;
        if (snow >= 0.05 || c >= 71 && c <= 77 || c == 85 || c == 86 || "snow".equals(z)) return wind >= 13.9 ? Phase.SCHNEESTURM : Phase.SCHNEEFALL;
        if (hail >= 0.2 || "hail".equals(z)) return Phase.HAGELSCHAUER;
        if (wind >= 28.5) return Phase.ORKAN;
        if (wind >= 17.2) return Phase.STURM;
        if (fog >= 0.3 || c == 45 || c == 48 || "fog".equals(z)) return Phase.NEBEL;
        // Regen ohne Schauerzellen (sonst flackert die Lage zwischen den Zellen)
        double rm = mFluessig(t), rain = Double.isNaN(rm) ? 0 : rm;
        if (gewicht(t) >= 0.5 && jetzt != null && !Double.isNaN(jetzt.niederschlag())) rain = jetzt.niederschlag();
        if (c >= 51 && c <= 67 && rain >= 0.1 || "rain".equals(z) || "sleet".equals(z)) return Phase.FRONT;
        if (c >= 80 && c <= 82 && rain >= 0.1) return Phase.ABKLINGEND;
        // trocken: nach der Bewölkung der Stundenwerte (glatt) statt nach dem springenden Code [G]
        double cov = mH("cloud_cover", t);
        if (!Double.isNaN(cov)) {
            double d = mH("cloud_cover", t + 3600) - mH("cloud_cover", t - 3600);
            if (cov < 25) return Phase.KLAR;
            if (d <= -15 || cov < 60) return Phase.AUFKLAREND;
            return Phase.AUFZIEHEND;
        }
        if (c == 3) return Phase.AUFZIEHEND;
        if (c == 2) return Phase.AUFKLAREND;
        return Phase.KLAR;
    }

    @Override
    public double tendency(double t) {
        // aus dem Modell allein: die Messung hat einen eigenen Stand, der Übergang wäre sonst eine Tendenz
        double p0 = mH("pressure_msl", t), p3 = mH("pressure_msl", t - 10800);
        return Double.isNaN(p0) || Double.isNaN(p3) ? Double.NaN : p0 - p3;
    }

    @Override
    public synchronized double nextChange(double t) {
        double key = Math.floor(t / 60);
        if (key == ncKey) return ncVal;
        Phase p = phase(t);
        double r = Double.NaN;
        for (double s = t + 900; s <= t + 48 * 3600 && covers(s); s += 900)
            if (phase(s) != p) { r = s; break; }
        ncKey = key;
        ncVal = r;
        return r;
    }

    // ------------------------------------------------------------------ Größen aus Modell und Messung

    private double mWind(double t) { return mM("wind_speed_10m", t); }

    private double mGust(double t) {
        double g = mM("wind_gusts_10m", t);
        return Double.isNaN(g) ? mH("wind_gusts_10m", t) : g;
    }

    /** Wettercode des Modells (15 min, sonst Stunde), NaN ohne Modell. */
    public double code(double t) {
        if (modell == null) return Double.NaN;
        double c = modell.m("weather_code").nearest(t);
        return Double.isNaN(c) ? modell.h("weather_code").nearest(t) : c;
    }

    private String zustandJetzt() { return jetzt == null ? null : jetzt.zustand(); }

    /** Schnee im Modell (cm/h). */
    private double mSchnee(double t) {
        double s = mM("snowfall", t);
        return Double.isNaN(s) ? Double.NaN : Math.max(0, s);
    }

    /** Flüssiger Niederschlag im Modell (mm/h): gesamt minus Schnee als Wasser. */
    private double mFluessig(double t) {
        double p = mM("precipitation", t);
        if (Double.isNaN(p)) p = mH("precipitation", t);
        double s = mSchnee(t);
        if (Double.isNaN(p)) return mM("rain", t);
        return Math.max(0, p - (Double.isNaN(s) ? 0 : s / CM_JE_MM));
    }

    /** Anteil der Schauer im Modell (0..1). */
    double schauerAnteil(double t) {
        double p = mH("precipitation", t), sh = mH("showers", t);
        double a = p > 0.05 && !Double.isNaN(sh) ? clamp(sh / p, 0, 1) : 0;
        double c = code(t);
        if (c >= 80 && c <= 86 || c >= 95) a = Math.max(a, 0.8);
        return a;
    }

    private double regen(double t, double w) {
        double l = mFluessig(t), a = schauerAnteil(t);
        double m = Double.isNaN(l) ? Double.NaN : l * (1 - a) + l * a * zelle(t);
        double j = Double.NaN;
        if (jetzt != null && !Double.isNaN(jetzt.niederschlag())) {
            String z = jetzt.zustand();
            j = "snow".equals(z) ? 0 : "sleet".equals(z) ? jetzt.niederschlag() * 0.5 : jetzt.niederschlag();
        }
        return mix(m, j, w);
    }

    private double schnee(double t, double w) {
        double s = mSchnee(t), a = schauerAnteil(t);
        double m = Double.isNaN(s) ? Double.NaN : s * (1 - a) + s * a * zelle(t);
        double j = Double.NaN;
        if (jetzt != null && !Double.isNaN(jetzt.niederschlag())) {
            String z = jetzt.zustand();
            // 1 mm Wasser ≈ 1 cm Neuschnee (Faustregel 10 : 1)
            j = "snow".equals(z) ? jetzt.niederschlag() : "sleet".equals(z) ? jetzt.niederschlag() * 0.5 : 0;
        }
        return mix(m, j, w);
    }

    private double hagel(double t, double w) {
        double c = code(t), m = c == 99 ? 0.9 : c == 96 ? 0.5 : Double.isNaN(c) ? Double.NaN : 0;
        double j = jetzt == null || jetzt.zustand() == null ? Double.NaN : "hail".equals(jetzt.zustand()) ? 0.6 : 0;
        double h = mix(m, j, w);
        return Double.isNaN(h) ? Double.NaN : clamp(h * zelle(t), 0, 1);
    }

    /** Sicht in km: Messung jetzt, sonst Stundenwerte von Bright Sky, sonst aus Code und Niederschlag. */
    double sicht(double t, double w) {
        double later = stunden == null ? Double.NaN : stunden.r("sicht").at(t);
        if (Double.isNaN(later)) {
            double c = code(t);
            if (c == 45 || c == 48) later = 0.25;
            else {
                double r = regen(t, 0), s = schnee(t, 0);
                if (!Double.isNaN(r) || !Double.isNaN(s))
                    later = 40 / (1 + 0.5 * (Double.isNaN(r) ? 0 : r) + 25 * (Double.isNaN(s) ? 0 : s));   // [G]
            }
        }
        double now = jetzt == null ? Double.NaN : jetzt.sicht();
        if (Double.isNaN(now) || w <= 0) return later;
        if (Double.isNaN(later)) return now;
        // logarithmisch mischen (Sicht über Größenordnungen)
        return Math.exp(Math.log(Math.max(0.02, later)) * (1 - w) + Math.log(Math.max(0.02, now)) * w);
    }

    private double wolke(double t, double w) {
        double c = code(t);
        int k = -1;
        if (!Double.isNaN(c)) {
            int ci = (int) c;
            if (ci >= 95) k = 4;
            else if (ci == 82 || ci == 86) k = 4;
            else if (ci >= 80) k = 0;
            else if (ci >= 61 && ci <= 77) k = 3;
            else if (ci >= 51 && ci <= 57 || ci == 45 || ci == 48) k = 2;
            else if (ci == 3) k = mH("cloud_cover_low", t) >= 50 ? 1 : 3;
            else k = 0;
        }
        String z = zustandJetzt();
        int j = -1;
        if (z != null)
            j = switch (z) {
                case "thunderstorm", "hail" -> 4;
                case "rain", "snow", "sleet" -> k == 0 || k == 4 ? k : 3;
                case "fog" -> 2;
                default -> -1;
            };
        int r = w >= 0.5 && j >= 0 ? j : k >= 0 ? k : j;
        return r < 0 ? Double.NaN : r;
    }

    private double mM(String name, double t) { return modell == null ? Double.NaN : modell.m(name).at(t); }

    private double mH(String name, double t) { return modell == null ? Double.NaN : modell.h(name).at(t); }

    /** Modell und Messung mischen; fehlt eines, gilt das andere. */
    static double mix(double model, double messung, double w) {
        if (Double.isNaN(messung) || w <= 0) return model;
        if (Double.isNaN(model) || w >= 1) return messung;
        return model + (messung - model) * w;
    }

    static double mixAngle(double model, double messung, double w) {
        if (Double.isNaN(messung) || w <= 0) return model;
        if (Double.isNaN(model) || w >= 1) return messung;
        double d = ((messung - model) % 360 + 540) % 360 - 180;
        double r = (model + d * w) % 360;
        return r < 0 ? r + 360 : r;
    }

    // ------------------------------------------------------------------ Schauerzellen

    /**
     * Schauerzellen: je halbe Stunde eine Zelle (Gauß, Breite σ 4–8 min, Lage gewürfelt aus Ort und Zeit); das Mittel
     * über die Zeit ist 1, die Spitze 1,5–3.
     */
    public double zelle(double t) {
        double slot = 1800;
        long k = (long) Math.floor(t / slot);
        double s = 0;
        for (long q = k - 1; q <= k + 1; q++) {
            double u = hash01(q, 1), sig = 240 + 240 * hash01(q, 2);
            double c = (q + 0.15 + 0.7 * u) * slot;
            s += slot / (sig * Math.sqrt(2 * Math.PI)) * Math.exp(-0.5 * ((t - c) / sig) * ((t - c) / sig));
        }
        return s;
    }

    private double hash01(long q, int ch) {
        long h = seed ^ q * 0xC2B2AE3D27D4EB4FL ^ ch * 0x165667B19E3779F9L;
        h ^= h >>> 31; h *= 0x7FB5D329728EA185L; h ^= h >>> 27; h *= 0x94D049BB133111EBL; h ^= h >>> 31;
        return ((h >>> 11) + 0.5) * 0x1.0p-53;
    }

    // ------------------------------------------------------------------ Hilfen

    static double codeGewitter(double c) { return Double.isNaN(c) ? Double.NaN : c == 99 ? 4 : c == 96 ? 3 : c == 95 ? 2 : 0; }

    /** Wettercode nach WMO in Worten (Open-Meteo). */
    public static String codeText(double c) {
        if (Double.isNaN(c)) return "–";
        int i = (int) c;
        return switch (i) {
            case 0 -> "klar";
            case 1 -> "überwiegend klar";
            case 2 -> "teils bewölkt";
            case 3 -> "bedeckt";
            case 45 -> "Nebel";
            case 48 -> "Nebel mit Reif";
            case 51, 53, 55 -> "Niesel";
            case 56, 57 -> "gefrierender Niesel";
            case 61, 63, 65 -> "Regen";
            case 66, 67 -> "gefrierender Regen";
            case 71, 73, 75 -> "Schneefall";
            case 77 -> "Schneegriesel";
            case 80, 81, 82 -> "Regenschauer";
            case 85, 86 -> "Schneeschauer";
            case 95 -> "Gewitter";
            case 96, 99 -> "Gewitter mit Hagel";
            default -> "Code " + i;
        };
    }

    static String uhr(double t) {
        if (Double.isNaN(t) || t <= 0) return "–";
        var z = Instant.ofEpochSecond((long) t).atZone(ZONE);
        return String.format(Locale.ROOT, "%02d:%02d", z.getHour(), z.getMinute());
    }

    static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }

    static double smooth(double a, double b, double t) {
        double u = clamp((t - a) / (b - a), 0, 1);
        return u * u * (3 - 2 * u);
    }
}
