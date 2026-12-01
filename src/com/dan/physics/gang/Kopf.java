package com.dan.physics.gang;

/**
 * Die Bewegung des Kopfs beim Gehen (HalligHooge Werkbuch 192, 5.4; F319 B): ein Hub im Takt der Schritte und ein Pendeln
 * zur Seite im halben Takt. Hub ± {@link #HUB} und Pendeln ± {@link #PENDELN} sind gestaltet [G], der Takt kommt aus
 * {@link Tempo#takt}. Kein Nicken, kein Rollen: Die Blickrichtung bleibt. Die Stärke folgt dem Tempo über
 * {@link #BLENDE} s; abgeschaltet ist alles 0.
 * <p>
 * Seit FG3 (Werkbuch 196, F336 A): Im Sturm schwankt der Blick. Mit der Stärke {@link #sturm} (0 … 1) kommt ein
 * unregelmäßiges Schwanken zur Seite (± {@link #SCHWANKEN} m) und ein Rollen (± {@link #ROLLEN} Grad) dazu, aus zwei
 * Schwingungen, die nicht zueinander passen [G]. Abgeschaltet ist auch das 0.
 */
public final class Kopf {
    /** Hub (m) und Pendeln zur Seite (m), je als Amplitude [G]. */
    public static final double HUB = 0.015, PENDELN = 0.010;
    /** Zeit (s), in der die Bewegung mit dem Tempo kommt und geht [G]; Tempo (m/s), ab dem sie voll ist [G]. */
    public static final double BLENDE = 0.3, VOLL = 1.0;
    /** Seit FG3: Schwanken zur Seite (m) und Rollen (Grad) im Sturm, je als Amplitude [G]. */
    public static final double SCHWANKEN = 0.04, ROLLEN = 1.5;

    /** An oder aus (F319 B: abschaltbar). */
    public volatile boolean an = true;
    /** Seit dem letzten Schritt: Hub (m, nach oben positiv), Pendeln (m, nach rechts positiv), Takt (Schritte je s), Stärke 0 … 1. */
    public double hub, seit, takt, staerke;
    /** Phase in Schritten (ein Schritt je 1). */
    public double phase;
    /** Seit FG3: Stärke des Sturms 0 … 1 (setzt der {@link Geher}); das Rollen des Blicks (Grad, nach rechts positiv). */
    public double sturm, rollen;
    private double sturmUhr;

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
        // seit FG3: im Sturm schwankt der Blick, auch im Stand
        sturmUhr += dt;
        if (sturmUhr > 1e5) sturmUhr -= 1e5;
        double st = an ? Math.max(0, Math.min(1, sturm)) : 0;
        double w = (Math.sin(2 * Math.PI * 0.31 * sturmUhr) + 0.6 * Math.sin(2 * Math.PI * 0.83 * sturmUhr + 1)) / 1.6;
        seit += SCHWANKEN * st * w;
        rollen = ROLLEN * st * (Math.sin(2 * Math.PI * 0.47 * sturmUhr + 2) + 0.5 * Math.sin(2 * Math.PI * 1.13 * sturmUhr)) / 1.5;
    }
}
