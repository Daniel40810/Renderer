package com.dan.physics.gang;

/**
 * Die Bewegung des Kopfs beim Gehen (HalligHooge Werkbuch 192, 5.4; F319 B): ein Hub im Takt der Schritte und ein Pendeln
 * zur Seite im halben Takt. Hub ± {@link #HUB} und Pendeln ± {@link #PENDELN} sind gestaltet [G], der Takt kommt aus
 * {@link Tempo#takt}. Kein Nicken, kein Rollen: Die Blickrichtung bleibt. Die Stärke folgt dem Tempo über
 * {@link #BLENDE} s; abgeschaltet ist alles 0.
 */
public final class Kopf {
    /** Hub (m) und Pendeln zur Seite (m), je als Amplitude [G]. */
    public static final double HUB = 0.015, PENDELN = 0.010;
    /** Zeit (s), in der die Bewegung mit dem Tempo kommt und geht [G]; Tempo (m/s), ab dem sie voll ist [G]. */
    public static final double BLENDE = 0.3, VOLL = 1.0;

    /** An oder aus (F319 B: abschaltbar). */
    public volatile boolean an = true;
    /** Seit dem letzten Schritt: Hub (m, nach oben positiv), Pendeln (m, nach rechts positiv), Takt (Schritte je s), Stärke 0 … 1. */
    public double hub, seit, takt, staerke;
    /** Phase in Schritten (ein Schritt je 1). */
    public double phase;

    /** Ein Bild weiter: dt Sekunden beim Tempo v (m/s). */
    public void schritt(double dt, double v) {
        takt = v > 0.05 ? Tempo.takt(v) : 0;
        phase += takt * dt;
        if (phase > 1e6) phase -= 1e6;
        double ziel = an ? Math.max(0, Math.min(1, v / VOLL)) : 0;
        staerke += (ziel - staerke) * (1 - Math.exp(-dt / BLENDE));
        if (!an) staerke = 0;
        // tief beim Aufsetzen (Phase ganz), hoch in der Mitte des Schritts; zur Seite über dem Standbein, zwei Schritte je Periode
        hub = -HUB * staerke * Math.cos(2 * Math.PI * phase);
        seit = PENDELN * staerke * Math.sin(Math.PI * phase);
    }
}
