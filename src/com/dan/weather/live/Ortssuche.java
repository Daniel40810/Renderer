package com.dan.weather.live;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Suche nach Orten über ihren Namen (Wetter W1, WF15 A) mit der Ortssuche von Open-Meteo
 * ({@code geocoding-api.open-meteo.com}, ohne Schlüssel, Daten von GeoNames).
 */
public final class Ortssuche {
    public static final String BASIS = "https://geocoding-api.open-meteo.com/v1/search";

    private Ortssuche() { }

    /** Die URL der Suche nach name (höchstens zehn Treffer, Namen auf Deutsch). */
    public static String url(String name) {
        return BASIS + "?name=" + URLEncoder.encode(name.strip(), StandardCharsets.UTF_8) + "&count=10&language=de&format=json";
    }

    /** Sucht Orte nach ihrem Namen. */
    public static List<Ort> suche(String name) throws IOException {
        if (name == null || name.strip().length() < 2) return List.of();
        return lies(Netz.hole(url(name), 20));
    }

    /** Liest die Antwort der Ortssuche (ohne Treffer: leere Liste). */
    public static List<Ort> lies(String json) {
        List<Ort> l = new ArrayList<>();
        for (Object o : Json.list(Json.parse(json), "results")) {
            Map<String, Object> m = Json.obj(o);
            String n = Json.str(m, "name");
            double b = Json.num(m, "latitude"), g = Json.num(m, "longitude");
            if (n == null || Double.isNaN(b) || Double.isNaN(g)) continue;
            StringBuilder h = new StringBuilder();
            for (String k : new String[]{"admin2", "admin1", "country"}) {
                String v = Json.str(m, k);
                if (v != null && !v.isBlank() && h.indexOf(v) < 0) h.append(h.length() > 0 ? ", " : "").append(v);
            }
            double e = Json.num(m, "elevation");
            if (!Double.isNaN(e)) h.append(h.length() > 0 ? ", " : "").append(Math.round(e)).append(" m");
            l.add(new Ort(n, b, g, h.toString()));
        }
        return l;
    }
}
