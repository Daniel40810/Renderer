package com.dan.weather.db;

import com.dan.weather.Weather;

/**
 * Ein aufgezeichneter Stand der Regie (seit Wetter W3, WF24 A): alle fünf Minuten einer, in der Datenbank eine Zeile von
 * {@code WE_STAND}, in den Dateien eine JSON-Zeile. Die Größen sind die der Regie ({@link Weather.Var}); dazu Böe, Tendenz,
 * Nässe und der Text des Schritts.
 */
public record Stand(double zeit, Weather.Phase lage, double wind, double richtung, double boeigkeit, double boe, double bedeckung,
                    double hoch, int wolke, double regen, double sicht, double nebel, double druck, double tendenz, double temperatur,
                    double feuchte, double duenung, int gewitter, double schnee, double hagel, double naesse, String text) {

    /** Der Stand aus einem Schnappschuss der Regie. */
    public static Stand aus(Weather.Snapshot s) {
        return new Stand(s.time(), s.phase(), s.wind(), s.fromDeg(), s.gustiness(), s.gustNow(), s.oktas(), s.high(),
                s.cloud() == null ? 2 : s.cloud().ordinal(), s.rain(), s.visibilityKm(), s.fog(), s.pressure(), s.tendency(), s.temperature(),
                s.humidity(), s.swellHeight(), s.thunder(), s.snow(), s.hail(), s.wetness(), s.stepText() == null ? "" : s.stepText());
    }

    /** Der Wert einer Größe der Regie (für {@link Wiedergabe}). */
    public double wert(Weather.Var v) {
        return switch (v) {
            case WIND -> wind;
            case DIRECTION -> richtung;
            case GUST -> boeigkeit;
            case COVER -> bedeckung;
            case HIGH -> hoch;
            case CLOUD -> wolke;
            case RAIN -> regen;
            case VISIBILITY -> sicht;
            case FOG -> nebel;
            case PRESSURE -> druck;
            case TEMPERATURE -> temperatur;
            case HUMIDITY -> feuchte;
            case SWELL -> duenung;
            case THUNDER -> gewitter;
            case SNOW -> schnee;
            case HAIL -> hagel;
        };
    }

    /** Als JSON-Zeile (Dateiablage). */
    public String json() {
        StringBuilder b = new StringBuilder(400);
        b.append("{\"zeit\":").append(z(zeit)).append(",\"lage\":\"").append(lage.name()).append('"');
        String[] n = NAMEN;
        double[] w = {wind, richtung, boeigkeit, boe, bedeckung, hoch, wolke, regen, sicht, nebel, druck, tendenz, temperatur, feuchte, duenung,
                gewitter, schnee, hagel, naesse};
        for (int i = 0; i < n.length; i++) b.append(",\"").append(n[i]).append("\":").append(z(w[i]));
        b.append(",\"text\":\"").append(Dateiablage.esc(text)).append("\"}");
        return b.toString();
    }

    /** Die Namen der Zahlen in JSON und in den Spalten von WE_STAND (in dieser Folge). */
    static final String[] NAMEN = {"wind", "richtung", "boeigkeit", "boe", "bedeckung", "hoch", "wolke", "regen", "sicht", "nebel", "druck", "tendenz",
            "temperatur", "feuchte", "duenung", "gewitter", "schnee", "hagel", "naesse"};

    /** Aus den Zahlen in der Folge von {@link #NAMEN}. */
    static Stand aus(double zeit, Weather.Phase lage, double[] w, String text) {
        return new Stand(zeit, lage, w[0], w[1], w[2], w[3], w[4], w[5], (int) Math.round(w[6]), w[7], w[8], w[9], w[10], w[11], w[12], w[13], w[14],
                (int) Math.round(w[15]), w[16], w[17], w[18], text == null ? "" : text);
    }

    /** Die Zahlen in der Folge von {@link #NAMEN}. */
    double[] zahlen() {
        return new double[] {wind, richtung, boeigkeit, boe, bedeckung, hoch, wolke, regen, sicht, nebel, druck, tendenz, temperatur, feuchte, duenung,
                gewitter, schnee, hagel, naesse};
    }

    static String z(double x) {
        if (Double.isNaN(x) || Double.isInfinite(x)) return "null";
        if (x == Math.rint(x) && Math.abs(x) < 1e15) return Long.toString((long) x);
        return Double.toString(x);
    }
}
