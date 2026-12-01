package com.dan.soundscape;

/**
 * Seit HalligHooge K4 (Werkbuch 183, F302 A): das Rollen der Räder eines Wagens als dauernde Quelle (wie {@link Hum}). Die
 * App setzt Ort, Fahrt (m/s) und Belag je Bild ({@link Hufe#ASPHALT}, {@link Hufe#PFLASTER}, {@link Hufe#WEICH}). Erzeugt
 * [G]: Gummireifen auf Asphalt rauschen um 900 Hz, auf Pflaster rumpeln sie im Takt der Fugen (Fahrt / 0,2 m), auf weichem
 * Weg knirscht es. Pegel in 1 m bei 1,6 m/s [G]: Asphalt 60 dB, Pflaster 68 dB, weich 62 dB, mit 20 · lg(Fahrt / 1,6).
 * <p>
 * Seit HalligHooge FG3 (Werkbuch 196, F338 A): {@link #gainDb} verschiebt den Pegel (ein Fahrrad ist leiser als ein Wagen),
 * {@link #freilauf} lässt den Freilauf ticken, {@link #TICKS} Ticks je m Fahrt [G], solange nicht getreten wird.
 */
public final class Roll {
    public final String name;
    public volatile double x, y, z, speed;
    public volatile int belag;
    /** Seit FG3: Verschiebung des Pegels (dB); tickt der Freilauf? */
    public volatile double gainDb;
    public volatile boolean freilauf;
    /** Seit FG3: Ticks des Freilaufs je m Fahrt [G]. */
    public static final double TICKS = 9;
    private double tickPh, tickHuelle;
    private final Dsp.Biquad tick = new Dsp.Biquad();
    private Dsp.Pink pink;
    private Dsp.Brown brown;
    private final Dsp.Biquad hiss = new Dsp.Biquad(), rumble = new Dsp.Biquad();
    private int belagFilter = -1;
    private double fugePh;
    private double srFilter;

    public Roll(String name, double x, double y, double z) {
        this.name = name;
        this.x = x;
        this.y = y;
        this.z = z;
        long s = name.hashCode() * 31L + 7;
        pink = new Dsp.Pink(s);
        brown = new Dsp.Brown(s + 1);
    }

    /** Pegel in 1 m (dB) für Belag und Fahrt [G]; −∞ im Stand. */
    public static double level(int belag, double speed) {
        if (speed < 0.05) return Double.NEGATIVE_INFINITY;
        double l0 = belag == Hufe.PFLASTER ? 68 : belag == Hufe.WEICH ? 62 : 60;
        return l0 + 20 * Math.log10(speed / 1.6);
    }

    /** Rechnet n Werte mit der Amplitude a und dem Stereo g dazu; gibt die Energie zurück. */
    double render(float[] l, float[] r, int n, double sr, float a, float[] g) {
        int b = belag;
        if (b != belagFilter || sr != srFilter) {
            tick.bandpass(4200, 3.0, sr);
            hiss.bandpass(b == Hufe.PFLASTER ? 600 : b == Hufe.WEICH ? 2500 : 900, 0.6, sr);
            rumble.lowpass(b == Hufe.PFLASTER ? 160 : 120, 0.7, sr);
            belagFilter = b;
            srFilter = sr;
        }
        double fuge = Math.max(0, speed) / 0.2, e = 0;
        float k = b == Hufe.PFLASTER ? 2.09f : 2.99f;                   // Effektivwert 1 (gemessen: SoundscapeCheck, Hufe und Räder)
        for (int i = 0; i < n; i++) {
            double am = 1;
            if (b == Hufe.PFLASTER) {
                fugePh += fuge / sr;
                fugePh -= Math.floor(fugePh);
                am = 0.55 + 0.9 * Math.pow(Math.max(0, Math.cos(Dsp.TAU * fugePh)), 8);
            }
            float s = (float) ((hiss.process(pink.next()) * (b == Hufe.PFLASTER ? 0.5 : 1.0) + rumble.process(brown.next()) * (b == Hufe.PFLASTER ? 1.2 : 0.6)) * am) * a * k;
            if (freilauf) {                                                 // seit FG3: der Freilauf, ein kurzer heller Tick
                tickPh += TICKS * Math.max(0, speed) / sr;
                if (tickPh >= 1) {
                    tickPh -= Math.floor(tickPh);
                    tickHuelle = 1;
                }
                tickHuelle *= Math.exp(-1 / (0.0025 * sr));
                s += tick.process(pink.next() * 8) * (float) tickHuelle * a * 2.5f;
            }
            l[i] += s * g[0];
            r[i] += s * g[1];
            e += s * s;
        }
        return e;
    }
}
