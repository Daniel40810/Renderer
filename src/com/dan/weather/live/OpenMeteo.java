package com.dan.weather.live;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Open-Meteo, DWD ICON (Wetter W1, WF9 A: Hauptquelle). Eine Abfrage holt für einen Ort die 15-min-Werte von ICON-D2
 * (2 Tage voraus, danach von Open-Meteo aus ICON-EU eingepasst) und Stundenwerte für Bewölkung, Schauer und
 * Luftdruck. Zeiten als s seit 1970 (UTC), Wind in m/s.
 * <p>
 * <b>Einheiten nach dem Lesen:</b> Niederschlag, Regen, Schauer in mm/h; Schneefall in cm/h (Open-Meteo: Summe der
 * vorangehenden 15 min bzw. Stunde, hier als Rate in der Mitte dieses Abschnitts); Bewölkung in %; Druck in hPa;
 * Temperatur in °C; Feuchte in %; Wettercode nach WMO (0–99).
 */
public final class OpenMeteo {
    public static final String BASIS = "https://api.open-meteo.com/v1/dwd-icon";
    /** Größen der 15-min-Werte und der Stundenwerte in der Abfrage. */
    public static final String M15 = "precipitation,rain,snowfall,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,temperature_2m,relative_humidity_2m",
            H1 = "precipitation,showers,cloud_cover,cloud_cover_low,cloud_cover_mid,cloud_cover_high,pressure_msl,weather_code";
    /** Summen über den vorangehenden Abschnitt (werden zu Raten in der Mitte). */
    static final List<String> SUMMEN = List.of("precipitation", "rain", "showers", "snowfall");

    private OpenMeteo() { }

    /** Kürzere Abfrage, falls die volle abgelehnt wird (HTTP 400, etwa nach einer Umstellung beim DWD). */
    public static final String M15_KURZ = "precipitation,rain,snowfall,wind_speed_10m,wind_direction_10m,temperature_2m",
            H1_KURZ = "precipitation,cloud_cover,pressure_msl,weather_code,wind_gusts_10m,relative_humidity_2m";

    /** Die URL für den Ort: 2 h zurück, 50 h voraus in 15 min; 3 h zurück, 52 h voraus in Stunden. */
    public static String url(double breite, double laenge) { return url(breite, laenge, M15, H1); }

    /** Wie oben mit eigenen Größen. */
    public static String url(double breite, double laenge, String m15, String h1) {
        return String.format(Locale.ROOT, "%s?latitude=%.4f&longitude=%.4f&minutely_15=%s&hourly=%s&past_minutely_15=8&forecast_minutely_15=200"
                + "&past_hours=3&forecast_hours=52&wind_speed_unit=ms&timeformat=unixtime&timezone=GMT", BASIS, breite, laenge, m15, h1);
    }

    /**
     * Die gelesene Antwort: Lage und Höhe des Gitterpunkts, die Reihen der 15-min-Werte und der Stundenwerte (Namen
     * wie in der Abfrage).
     */
    public record Modell(double breite, double laenge, double hoehe, Map<String, Reihe> m15, Map<String, Reihe> h1) {
        /** Reihe der 15-min-Werte (oder leer). */
        public Reihe m(String name) { Reihe r = m15.get(name); return r == null ? Reihe.leer() : r; }

        /** Reihe der Stundenwerte (oder leer). */
        public Reihe h(String name) { Reihe r = h1.get(name); return r == null ? Reihe.leer() : r; }

        /** Deckt das Modell die Zeit t ab? */
        public boolean covers(double t) { return m("wind_speed_10m").covers(t) || h("pressure_msl").covers(t); }

        /** Erste und letzte Zeit der 15-min-Werte. */
        public double t0() { return m("wind_speed_10m").t0(); }

        public double t1() { return Math.max(m("wind_speed_10m").t1(), h("pressure_msl").t1()); }
    }

    /** Liest die Antwort. */
    public static Modell lies(String json) {
        Object root = Json.parse(json);
        if (Boolean.TRUE.equals(Json.obj(root).get("error"))) throw new IllegalArgumentException("Open-Meteo: " + Json.str(root, "reason"));
        return new Modell(Json.num(root, "latitude"), Json.num(root, "longitude"), Json.num(root, "elevation"),
                reihen(Json.obj(root, "minutely_15"), 900), reihen(Json.obj(root, "hourly"), 3600));
    }

    private static Map<String, Reihe> reihen(Map<String, Object> block, double dt) {
        Map<String, Reihe> m = new LinkedHashMap<>();
        double[] t = Json.nums(Json.list(block, "time"));
        for (Map.Entry<String, Object> e : block.entrySet()) {
            if (e.getKey().equals("time") || !(e.getValue() instanceof List<?>)) continue;
            double[] v = Json.nums(Json.list(block, e.getKey()));
            if (v.length != t.length) continue;
            Reihe r = new Reihe(t, v, dt);
            // Summe des vorangehenden Abschnitts → Rate je Stunde in seiner Mitte
            if (SUMMEN.contains(e.getKey())) r = r.shift(-dt / 2, 3600 / dt);
            m.put(e.getKey(), r);
        }
        return m;
    }
}
