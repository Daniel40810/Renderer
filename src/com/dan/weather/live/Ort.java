package com.dan.weather.live;

import java.util.Locale;

/**
 * Ein Ort für das Live-Wetter (Wetter W1): Name, Breite und Länge in Grad (WGS84), ein Hinweis (etwa Land, Kreis).
 */
public record Ort(String name, double breite, double laenge, String hinweis) {
    public Ort {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Ort ohne Namen");
        if (!(breite >= -90 && breite <= 90) || !(laenge >= -180 && laenge <= 180))
            throw new IllegalArgumentException("Ort „" + name + "“ außerhalb der Erde: " + breite + ", " + laenge);
        name = name.strip();
        hinweis = hinweis == null ? "" : hinweis.strip();
    }

    /** Hallig Hooge, Hanswarft (Vorgabe, WF15 A). */
    public static final Ort HOOGE = new Ort("Hallig Hooge", 54.5710, 8.5480, "Hanswarft, Nordfriesland");

    /** Dateiname ohne Sonderzeichen (für den Zwischenspeicher). */
    public String slug() {
        String s = name.toLowerCase(Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss").replace("ī", "i");
        s = s.replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return (s.isEmpty() ? "ort" : s) + String.format(Locale.ROOT, "_%.2f_%.2f", breite, laenge).replace('.', 'p').replace('-', 'm');
    }

    /** Lage als Text, etwa „54,571° N, 8,548° O“. */
    public String lage() {
        return String.format(Locale.GERMAN, "%.3f° %s, %.3f° %s", Math.abs(breite), breite >= 0 ? "N" : "S", Math.abs(laenge), laenge >= 0 ? "O" : "W");
    }

    @Override
    public String toString() { return name; }
}
