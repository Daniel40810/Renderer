package com.dan.soundscape;

/**
 * Seit HalligHooge K4 (Werkbuch 183, F302 A): der Hufschlag eines Kaltbluts mit Eisen ({@link Soundscape.Kind#HUF}) und das
 * Rollen der Räder eines Wagens ({@link Roll}). Alles erzeugt und nach Gehör gebaut [G], keine Aufnahmen.
 * <ul>
 * <li><b>Belag</b> (tone): {@link #ASPHALT} (auch Beton) – dumpfer Schlag um 180 Hz mit einem kurzen Klick um 1,6 kHz;
 * {@link #PFLASTER} (Klinker, Betonstein) – heller, das Eisen klingt auf dem Stein (3,4 und 5,2 kHz), ein zweiter, leiser
 * Anschlag 15 bis 30 ms später (der Stein kippt, das Eisen rutscht nach); {@link #WEICH} (Schotter, Erde, Gras) – fast nur ein
 * Stoß um 110 Hz und ein leises Knirschen.</li>
 * <li><b>Pegel</b> in 1 m (lauteste 100 ms) [G]: Asphalt 84 dB, Pflaster 88 dB, weich 70 dB; Stärke 0..1 (Masse und Fahrt)
 * mit 6 · lg(Stärke).</li>
 * </ul>
 */
final class Hufe {
    /** Beläge (tone). */
    static final int ASPHALT = 0, PFLASTER = 1, WEICH = 2;

    private Hufe() { }

    static double level(int belag) { return belag == PFLASTER ? 88 : belag == WEICH ? 70 : 84; }

    static Calls.Made make(Soundscape.Kind k, double strength, double tone, long seed, double sr) {
        if (k != Soundscape.Kind.HUF) throw new IllegalArgumentException("kein Hufschlag: " + k);
        int b = (int) Math.round(Math.max(0, Math.min(2, tone)));
        Dsp.Rng r = new Dsp.Rng(seed);
        double s = Math.max(0, Math.min(1, strength)), lv = 6 * Math.log10(Math.max(0.05, s));
        int n = (int) (0.2 * sr);
        double f0 = (b == PFLASTER ? 220 : b == WEICH ? 110 : 180) * (0.92 + 0.16 * r.uniform());
        double fk = b == PFLASTER ? 2800 : b == WEICH ? 600 : 1600, qk = b == PFLASTER ? 2.0 : b == WEICH ? 0.7 : 1.2;
        double tk = b == PFLASTER ? 0.012 : b == WEICH ? 0.006 : 0.008, tb = b == WEICH ? 0.018 : 0.025;
        float[] klick = Coast.unit(Coast.filtered(r::white, new Dsp.Biquad().bandpass(fk * (0.9 + 0.2 * r.uniform()), qk, sr), n));
        float[] knirschen = b == WEICH ? Coast.unit(Coast.filtered(r::white, new Dsp.Biquad().bandpass(1400, 0.6, sr), n)) : null;
        double nach = 0.015 + 0.015 * r.uniform();                    // zweiter Anschlag auf dem Pflaster
        float[] o = new float[n];
        double ph = 0, ph1 = r.uniform() * Dsp.TAU, ph2 = r.uniform() * Dsp.TAU;
        for (int i = 0; i < n; i++) {
            double t = i / sr;
            double an = 1 - Math.exp(-t / 0.0007);
            ph += Dsp.TAU * f0 * (1 + 0.3 * Math.exp(-t / 0.01)) / sr;
            double v = Math.sin(ph) * an * Math.exp(-t / tb) * 1.4;
            v += klick[i] * an * Math.exp(-t / tk) * (b == WEICH ? 0.4 : 1.0);
            if (b == PFLASTER) {
                v += (Math.sin(ph1 + Dsp.TAU * 3400 * t) * 0.35 + Math.sin(ph2 + Dsp.TAU * 5200 * t) * 0.22) * an * Math.exp(-t / 0.03);
                double t2 = t - nach;
                if (t2 > 0) v += klick[(i + n / 2) % n] * (1 - Math.exp(-t2 / 0.0007)) * Math.exp(-t2 / 0.008) * 0.35;
            } else if (b == ASPHALT) {
                v += Math.sin(ph1 + Dsp.TAU * 2400 * t) * 0.12 * an * Math.exp(-t / 0.015);
            } else {
                v += knirschen[i] * an * Math.exp(-t / 0.03) * 0.08 * (0.5 + 0.5 * r.uniform());
            }
            o[i] = (float) v;
        }
        Calls.normalize(o, sr);
        return new Calls.Made(b == PFLASTER ? "Huf auf Pflaster" : b == WEICH ? "Huf auf weichem Weg" : "Huf auf Asphalt", level(b) + lv, o);
    }
}
