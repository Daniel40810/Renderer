package com.dan.weather.live;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ein kleiner JSON-Leser ohne Bibliothek (Wetter W1). Objekte werden zu {@code Map<String, Object>} (Reihenfolge wie
 * im Text), Felder zu {@code List<Object>}, Zahlen zu {@link Double}, dazu {@link String}, {@link Boolean} und null.
 * Fehler melden die Stelle im Text.
 */
public final class Json {
    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    /** Liest einen JSON-Text. */
    public static Object parse(String text) {
        Json j = new Json(text);
        j.ws();
        Object v = j.value();
        j.ws();
        if (j.i < j.s.length()) throw j.err("Text nach dem Ende");
        return v;
    }

    // ------------------------------------------------------------------ Zugriff

    /** Das Objekt unter key in o (oder ein leeres, wenn es fehlt). */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object o, String key) {
        if (o instanceof Map<?, ?> m && m.get(key) instanceof Map<?, ?> r) return (Map<String, Object>) r;
        return Collections.emptyMap();
    }

    /** o als Objekt (oder ein leeres). */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Collections.emptyMap();
    }

    /** Das Feld unter key in o (oder ein leeres). */
    @SuppressWarnings("unchecked")
    public static List<Object> list(Object o, String key) {
        if (o instanceof Map<?, ?> m && m.get(key) instanceof List<?> l) return (List<Object>) l;
        return Collections.emptyList();
    }

    /** Zahl unter key in o oder NaN (fehlt, null, kein Zahlwert). */
    public static double num(Object o, String key) {
        return o instanceof Map<?, ?> m ? num(m.get(key)) : Double.NaN;
    }

    /** o als Zahl oder NaN. */
    public static double num(Object o) {
        return o instanceof Number n ? n.doubleValue() : Double.NaN;
    }

    /** Text unter key in o oder null. */
    public static String str(Object o, String key) {
        return o instanceof Map<?, ?> m && m.get(key) instanceof String t ? t : null;
    }

    /** Ein Feld von Zahlen (null wird NaN). */
    public static double[] nums(List<Object> l) {
        double[] r = new double[l.size()];
        for (int k = 0; k < r.length; k++) r[k] = num(l.get(k));
        return r;
    }

    // ------------------------------------------------------------------ Leser

    private IllegalArgumentException err(String what) {
        int a = Math.max(0, i - 20), b = Math.min(s.length(), i + 20);
        return new IllegalArgumentException("JSON, Stelle " + i + ": " + what + " bei „" + s.substring(a, b).replace('\n', ' ') + "“");
    }

    private void ws() {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') i++;
            else break;
        }
    }

    private Object value() {
        if (i >= s.length()) throw err("Ende des Texts");
        char c = s.charAt(i);
        return switch (c) {
            case '{' -> object();
            case '[' -> array();
            case '"' -> string();
            case 't' -> word("true", Boolean.TRUE);
            case 'f' -> word("false", Boolean.FALSE);
            case 'n' -> word("null", null);
            default -> {
                if (c == '-' || c >= '0' && c <= '9') yield number();
                throw err("unerwartetes Zeichen");
            }
        };
    }

    private Object word(String w, Object v) {
        if (!s.startsWith(w, i)) throw err("erwartet " + w);
        i += w.length();
        return v;
    }

    private Map<String, Object> object() {
        Map<String, Object> m = new LinkedHashMap<>();
        i++;
        ws();
        if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
        while (true) {
            ws();
            if (i >= s.length() || s.charAt(i) != '"') throw err("Schlüssel erwartet");
            String k = string();
            ws();
            if (i >= s.length() || s.charAt(i) != ':') throw err("Doppelpunkt erwartet");
            i++;
            ws();
            m.put(k, value());
            ws();
            if (i >= s.length()) throw err("Ende im Objekt");
            char c = s.charAt(i++);
            if (c == '}') return m;
            if (c != ',') { i--; throw err("Komma oder } erwartet"); }
        }
    }

    private List<Object> array() {
        List<Object> l = new ArrayList<>();
        i++;
        ws();
        if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
        while (true) {
            ws();
            l.add(value());
            ws();
            if (i >= s.length()) throw err("Ende im Feld");
            char c = s.charAt(i++);
            if (c == ']') return l;
            if (c != ',') { i--; throw err("Komma oder ] erwartet"); }
        }
    }

    private String string() {
        StringBuilder b = new StringBuilder();
        i++;
        while (true) {
            if (i >= s.length()) throw err("Ende im Text");
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            if (i >= s.length()) throw err("Ende nach \\");
            char e = s.charAt(i++);
            switch (e) {
                case '"', '\\', '/' -> b.append(e);
                case 'b' -> b.append('\b');
                case 'f' -> b.append('\f');
                case 'n' -> b.append('\n');
                case 'r' -> b.append('\r');
                case 't' -> b.append('\t');
                case 'u' -> {
                    if (i + 4 > s.length()) throw err("kurzes \\u");
                    try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); }
                    catch (NumberFormatException x) { throw err("falsches \\u"); }
                    i += 4;
                }
                default -> { i--; throw err("unbekanntes Zeichen nach \\"); }
            }
        }
    }

    private Double number() {
        int a = i;
        if (s.charAt(i) == '-') i++;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9' || c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') i++;
            else break;
        }
        try { return Double.parseDouble(s.substring(a, i)); }
        catch (NumberFormatException x) { i = a; throw err("keine Zahl"); }
    }
}
