package com.dan.weather.live;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Bright Sky (Wetter W1, WF9 A: Messung und Sicht): Messungen der DWD-Stationen und die Vorhersage MOSMIX als JSON,
 * ohne Schlüssel ({@code api.brightsky.dev}). Abgefragt in den Einheiten des DWD (km/h, hPa, mm, m); nach dem Lesen
 * Wind in m/s, Niederschlag in mm/h, Sicht in km, Bewölkung in %.
 * <p>
 * {@code /current_weather} liefert die jüngste Messung der nächsten Station (für Hooge die Station „Hallig Hooge“);
 * fehlende Größen nimmt Bright Sky von Nachbarstationen ({@code fallback_source_ids}). {@code /weather} liefert
 * Stundenwerte: Messungen für die Vergangenheit, MOSMIX für die Zukunft.
 */
public final class BrightSky {
    public static final String BASIS = "https://api.brightsky.dev";
    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT);

    private BrightSky() { }

    /** Die jüngste Messung am Ort. */
    public static String urlJetzt(double breite, double laenge) {
        return String.format(Locale.ROOT, "%s/current_weather?lat=%.4f&lon=%.4f", BASIS, breite, laenge);
    }

    /** Stundenwerte von t0 bis t1 (s seit 1970). */
    public static String urlStunden(double breite, double laenge, double t0, double t1) {
        return String.format(Locale.ROOT, "%s/weather?lat=%.4f&lon=%.4f&date=%s%%2B00:00&last_date=%s%%2B00:00", BASIS, breite, laenge, iso(t0), iso(t1));
    }

    /** Zustand von Bright Sky auf Deutsch. */
    public static String zustandText(String z) {
        if (z == null) return "–";
        return switch (z) {
            case "dry" -> "trocken";
            case "fog" -> "Nebel";
            case "rain" -> "Regen";
            case "sleet" -> "Schneeregen";
            case "snow" -> "Schnee";
            case "hail" -> "Hagel";
            case "thunderstorm" -> "Gewitter";
            default -> z;
        };
    }

    static String iso(double t) { return ISO.format(Instant.ofEpochSecond((long) t).atOffset(ZoneOffset.UTC)); }

    static double zeit(String s) { return s == null ? Double.NaN : OffsetDateTime.parse(s).toEpochSecond(); }

    /**
     * Eine Messung: Zeit (s seit 1970), Station und ihr Abstand (km), Wind (m/s, Richtung woher in °), stärkste Böe
     * (m/s), Bewölkung (%), Temperatur (°C), Feuchte (%), Druck (hPa), Niederschlag (mm/h), Sicht (km), Zustand
     * ({@code dry, fog, rain, sleet, snow, hail, thunderstorm} oder null). Fehlende Werte NaN.
     */
    public record Messung(double zeit, String station, double abstandKm, String nachbarn, double wind, double richtung, double boe,
                          double bedeckung, double temperatur, double feuchte, double druck, double niederschlag, double sicht, String zustand) {
    }

    /** Liest {@code /current_weather}. */
    public static Messung liesJetzt(String json) {
        Object root = Json.parse(json);
        Map<String, Object> w = Json.obj(root, "weather");
        if (w.isEmpty()) throw new IllegalArgumentException("Bright Sky: keine Messung in der Antwort");
        Map<Double, Map<String, Object>> src = new LinkedHashMap<>();
        for (Object o : Json.list(root, "sources")) src.put(Json.num(o, "id"), Json.obj(o));
        Map<String, Object> own = src.getOrDefault(Json.num(w, "source_id"), Map.of());
        String station = Json.str(own, "station_name");
        double dist = Json.num(own, "distance") / 1000;
        // Nachbarstationen, die einzelne Größen liefern
        StringBuilder nb = new StringBuilder();
        for (Object id : Json.obj(w, "fallback_source_ids").values()) {
            String n = Json.str(src.getOrDefault(Json.num(id), Map.of()), "station_name");
            if (n != null && !n.equals(station) && nb.indexOf(n) < 0) nb.append(nb.length() > 0 ? ", " : "").append(n);
        }
        double p = Json.num(w, "precipitation_10") * 6;
        if (Double.isNaN(p)) p = Json.num(w, "precipitation_30") * 2;
        if (Double.isNaN(p)) p = Json.num(w, "precipitation_60");
        double wind = Json.num(w, "wind_speed_10"), dir = Json.num(w, "wind_direction_10"), gust = Json.num(w, "wind_gust_speed_10");
        if (Double.isNaN(wind)) wind = Json.num(w, "wind_speed_30");
        if (Double.isNaN(dir)) dir = Json.num(w, "wind_direction_30");
        if (Double.isNaN(gust)) gust = Json.num(w, "wind_gust_speed_30");
        return new Messung(zeit(Json.str(w, "timestamp")), station == null ? "?" : station, dist, nb.toString(), wind / 3.6, dir, gust / 3.6,
                Json.num(w, "cloud_cover"), Json.num(w, "temperature"), Json.num(w, "relative_humidity"), Json.num(w, "pressure_msl"), p,
                Json.num(w, "visibility") / 1000, Json.str(w, "condition"));
    }

    /**
     * Stundenwerte: Zeiten und Reihen ({@code wind}, {@code richtung}, {@code boe}, {@code bedeckung}, {@code sicht},
     * {@code niederschlag}, {@code temperatur}, {@code feuchte}, {@code druck}), dazu der Zustand je Stunde.
     */
    public record Stunden(Map<String, Reihe> reihen, double[] zeiten, String[] zustand) {
        public Reihe r(String name) { Reihe x = reihen.get(name); return x == null ? Reihe.leer() : x; }

        /** Zustand der Stunde, die t enthält (Werte gelten für die vorangehende Stunde), oder null. */
        public String zustandAt(double t) {
            for (int k = 0; k < zeiten.length; k++) if (t <= zeiten[k] && t > zeiten[k] - 3600) return zustand[k];
            return null;
        }

        public boolean isEmpty() { return zeiten.length == 0; }
    }

    /** Liest {@code /weather}. */
    public static Stunden liesStunden(String json) {
        List<Object> l = Json.list(Json.parse(json), "weather");
        int n = l.size();
        double[] t = new double[n];
        String[] z = new String[n];
        String[] keys = {"wind_speed", "wind_direction", "wind_gust_speed", "cloud_cover", "visibility", "precipitation", "temperature", "relative_humidity", "pressure_msl"};
        String[] names = {"wind", "richtung", "boe", "bedeckung", "sicht", "niederschlag", "temperatur", "feuchte", "druck"};
        double[] scale = {1 / 3.6, 1, 1 / 3.6, 1, 0.001, 1, 1, 1, 1};
        double[][] v = new double[keys.length][n];
        List<Integer> order = new ArrayList<>();
        for (int k = 0; k < n; k++) order.add(k);
        for (int k = 0; k < n; k++) {
            Object o = l.get(k);
            t[k] = zeit(Json.str(o, "timestamp"));
            z[k] = Json.str(o, "condition");
            for (int q = 0; q < keys.length; q++) v[q][k] = Json.num(o, keys[q]) * scale[q];
        }
        order.sort((a, b) -> Double.compare(t[a], t[b]));
        // ohne Zeit und doppelte Zeiten (die erste gilt) fallen weg
        order.removeIf(k -> Double.isNaN(t[k]));
        List<Integer> uniq = new ArrayList<>();
        for (int k : order) if (uniq.isEmpty() || t[uniq.get(uniq.size() - 1)] < t[k]) uniq.add(k);
        n = uniq.size();
        double[] ts = new double[n];
        String[] zs = new String[n];
        double[][] vs = new double[keys.length][n];
        for (int k = 0; k < n; k++) {
            int o = uniq.get(k);
            ts[k] = t[o];
            zs[k] = z[o];
            for (int q = 0; q < keys.length; q++) vs[q][k] = v[q][o];
        }
        Map<String, Reihe> m = new LinkedHashMap<>();
        for (int q = 0; q < keys.length; q++) {
            Reihe r = new Reihe(ts, vs[q], 3600);
            // Niederschlag: Summe der vorangehenden Stunde → Rate in ihrer Mitte
            if (names[q].equals("niederschlag")) r = r.shift(-1800, 1);
            m.put(names[q], r);
        }
        return new Stunden(m, ts, zs);
    }
}
