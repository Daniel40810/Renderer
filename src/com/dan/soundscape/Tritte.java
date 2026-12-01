package com.dan.soundscape;

/**
 * Seit HalligHooge FG3 (Werkbuch 196, F338 A): der Tritt eines Menschen ({@link Soundscape.Kind#TRITT}) nach dem Boden, auf
 * dem er geht. Alles erzeugt und nach Gehör gebaut [G], keine Aufnahmen. Ein Tritt sind zwei Anschläge: die Ferse und, rund
 * 90 ms später und leiser, die Sohle.
 * <ul>
 * <li><b>Boden</b> (tone): {@link #HART} (Asphalt, Beton) – dumpfer Stoß um 140 Hz mit einem Klick; {@link #KLINKER} –
 * heller; {@link #SCHOTTER} – Knirschen aus vielen kleinen Stößen; {@link #GRAS} – ein leises Streifen; {@link #HOLZ}
 * (Brücke, Steg) – hohl, das Brett klingt nach (110 und 320 Hz); {@link #SAND} – weiches Knirschen; {@link #WATT} (nasser
 * Sand) – ein nasser Schlag; {@link #SCHLICK} – es schmatzt, wenn der Fuß sich löst (ein Band, das von 350 auf 1100 Hz
 * steigt); {@link #WASSER} (Waten) – ein Platschen, mit der Stärke länger; {@link #STEIN} (Buhne, Deckwerk) – hart mit
 * einem Scharren.</li>
 * <li><b>Pegel</b> in 1 m (lauteste 100 ms) [G]: hart 62 dB, Klinker 64, Schotter 66, Gras 50, Holz 66, Sand 52, Watt 58,
 * Schlick 62, Wasser 66, Stein 60; Stärke 0..1 (zügiger Schritt, tieferes Wasser) mit 10 · lg(Stärke).</li>
 * </ul>
 */
final class Tritte {
    /** Böden (tone). */
    static final int HART = 0, KLINKER = 1, SCHOTTER = 2, GRAS = 3, HOLZ = 4, SAND = 5, WATT = 6, SCHLICK = 7, WASSER = 8, STEIN = 9;
    static final String[] NAME = {"harter Weg", "Klinker", "Schotter", "Gras", "Holz", "Sand", "Watt", "Schlick", "Wasser", "Stein"};
    private static final double[] PEGEL = {62, 64, 66, 50, 66, 52, 58, 62, 66, 60};

    private Tritte() { }

    static double level(int boden) { return PEGEL[Math.max(0, Math.min(PEGEL.length - 1, boden))]; }

    static Calls.Made make(Soundscape.Kind k, double strength, double tone, long seed, double sr) {
        if (k != Soundscape.Kind.TRITT) throw new IllegalArgumentException("kein Tritt: " + k);
        int b = (int) Math.round(Math.max(0, Math.min(PEGEL.length - 1, tone)));
        Dsp.Rng r = new Dsp.Rng(seed);
        double s = Math.max(0, Math.min(1, strength)), lv = 10 * Math.log10(Math.max(0.05, s));
        double dauer = b == WASSER ? 0.30 + 0.25 * s : b == SCHLICK ? 0.42 : 0.30;
        int n = (int) (dauer * sr);
        // Stoß: Frequenz (Hz), Abklingen (s), Anteil; Rauschen: Band (Hz), Güte, Abklingen (s), Anteil; die Sohle 90 ms später
        double f0, tb, as, fk, qk, tk, ak;
        switch (b) {
            case KLINKER -> { f0 = 170; tb = 0.012; as = 1.0; fk = 2600; qk = 1.4; tk = 0.007; ak = 0.9; }
            case SCHOTTER -> { f0 = 120; tb = 0.012; as = 0.4; fk = 3200; qk = 0.7; tk = 0.050; ak = 1.2; }
            case GRAS -> { f0 = 90; tb = 0.015; as = 0.5; fk = 3000; qk = 0.5; tk = 0.045; ak = 0.6; }
            case HOLZ -> { f0 = 110; tb = 0.045; as = 1.2; fk = 1500; qk = 1.0; tk = 0.008; ak = 0.5; }
            case SAND -> { f0 = 80; tb = 0.012; as = 0.3; fk = 2200; qk = 0.5; tk = 0.060; ak = 1.0; }
            case WATT -> { f0 = 100; tb = 0.015; as = 0.7; fk = 1500; qk = 0.6; tk = 0.030; ak = 1.0; }
            case SCHLICK -> { f0 = 80; tb = 0.020; as = 0.6; fk = 900; qk = 0.7; tk = 0.040; ak = 0.6; }
            case WASSER -> { f0 = 190; tb = 0.030; as = 0.5; fk = 2400; qk = 0.4; tk = 0.07 + 0.08 * s; ak = 1.2; }
            case STEIN -> { f0 = 160; tb = 0.010; as = 0.9; fk = 2100; qk = 1.2; tk = 0.012; ak = 0.9; }
            default -> { f0 = 140; tb = 0.015; as = 1.0; fk = 1800; qk = 1.2; tk = 0.006; ak = 0.7; }
        }
        f0 *= 0.92 + 0.16 * r.uniform();
        float[] rauschen = Coast.unit(Coast.filtered(r::white, new Dsp.Biquad().bandpass(fk * (0.9 + 0.2 * r.uniform()), qk, sr), n));
        // Schlick: das Schmatzen beim Lösen, ein Band, das steigt
        float[] schmatz = null;
        if (b == SCHLICK) {
            schmatz = new float[n];
            Dsp.Biquad bq = new Dsp.Biquad();
            for (int i = 0; i < n; i++) {
                double t = i / sr, u = Math.max(0, Math.min(1, (t - 0.16) / 0.16));
                if ((i & 31) == 0) bq.bandpass(350 + 750 * u * u, 4.0, sr);
                schmatz[i] = bq.process((float) r.white());
            }
            schmatz = Coast.unit(schmatz);
        }
        double sohle = 0.08 + 0.03 * r.uniform(), korn = 0;
        float[] o = new float[n];
        double ph = 0, ph2 = r.uniform() * Dsp.TAU;
        for (int i = 0; i < n; i++) {
            double t = i / sr, t2 = t - sohle;
            double an = 1 - Math.exp(-t / 0.0008);
            ph += Dsp.TAU * f0 * (1 + 0.25 * Math.exp(-t / 0.008)) / sr;
            double v = Math.sin(ph) * an * Math.exp(-t / tb) * as;
            // körnige Böden: das Rauschen in kleinen Stößen
            if ((b == SCHOTTER || b == SAND) && (i % Math.max(1, (int) (sr * (b == SCHOTTER ? 0.004 : 0.002)))) == 0) korn = 0.3 + 0.7 * r.uniform();
            double g = b == SCHOTTER || b == SAND ? korn : 1;
            v += rauschen[i] * an * Math.exp(-t / tk) * ak * g;
            if (t2 > 0) {
                double an2 = 1 - Math.exp(-t2 / 0.0008);
                v += Math.sin(ph * 0.8) * an2 * Math.exp(-t2 / tb) * as * 0.35;
                v += rauschen[(i + n / 3) % n] * an2 * Math.exp(-t2 / tk) * ak * 0.5 * g;
            }
            if (b == HOLZ) v += Math.sin(ph2 + Dsp.TAU * 320 * t) * 0.4 * an * Math.exp(-t / 0.06);
            if (b == STEIN && t2 > 0) v += rauschen[(i + n / 2) % n] * 0.25 * Math.exp(-t2 / 0.05);
            if (b == WASSER) v += rauschen[(i + n / 2) % n] * 0.5 * (1 - Math.exp(-t / 0.02)) * Math.exp(-t / (0.10 + 0.10 * s));
            if (schmatz != null) {
                double u = (t - 0.16) / 0.16;
                if (u > 0 && u < 1) v += schmatz[i] * Math.sin(Math.PI * u) * 1.1;
            }
            o[i] = (float) v;
        }
        Calls.normalize(o, sr);
        return new Calls.Made("Tritt auf " + NAME[b], level(b) + lv, o);
    }
}
