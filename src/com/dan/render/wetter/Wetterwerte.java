package com.dan.render.wetter;

/**
 * Das Wetter eines Bilds, wie die Bildmodule es brauchen (seit Wetter W2, Wetter-Werkbuch 5). Die Anwendung (lauf) setzt
 * die Felder je Bild aus der Wetterregie ({@code com.dan.weather}); render.wetter kennt die Regie nicht. Ein Objekt teilen
 * sich {@link Wetterbild}, {@link Niederschlagbild} und {@link Blitzbild}. Einheiten wie die Regie, Höhen in m NHN.
 * <p>
 * {@link #packen} legt die Werte als {@code Wetterwerte} ab (Aufbau in {@code core/gpu/wetter.glsl}); den Zug der Wolken
 * ({@link #zugOst}, {@link #zugNord}) führt {@link Wetterbild} von Bild zu Bild weiter.
 */
public final class Wetterwerte {
    /** Floats je Ablage ({@code Wetterwerte} in wetter.glsl, zwölf vec4). */
    public static final int FLOATS = 48;
    /** Kachel der tiefen und der hohen Wolkenkarte (m) [G]: Haufen von 1 bis 2 km, Schauerzellen um 6 km. */
    public static final double KACHEL = 24_000, KACHEL_HOCH = 60_000;

    public volatile boolean an;
    /** Zeit des Bilds (s, Szenenzeit seit 1970); ohne {@link #uhr} laufen Tropfen, Flocken und Blitze auf ihr. */
    public volatile double zeit;
    /**
     * Seit Wetter W4: die Uhr des Bilds (s), wenn die Szene im Zeitraffer läuft – sie geht mit der Szene, aber um den
     * Zeitraffer langsamer (etwa wirkliche Sekunden); Tropfen, Flocken und Blitze laufen dann auf ihr, damit Regen nicht
     * 300-mal zu schnell fällt. NaN: wie vorher die Zeit des Bilds.
     */
    public volatile double uhr = Double.NaN;
    /** Seit W4: Zeitraffer der Szene; der Zug der Wolken läuft auf der Uhr, um höchstens das 20-Fache schneller [G]. */
    public volatile double raffer = 1;

    /** Seit W4: die Zeit für Tropfen, Flocken und Blitze: die Uhr, wenn gesetzt, sonst die Zeit des Bilds. */
    public double bildzeit() { double u = uhr; return Double.isNaN(u) ? zeit : u; }

    /** Seit W4: wie viel schneller als die Bildzeit die Wolken ziehen (1 ohne Uhr). */
    public double zugFaktor() { return Double.isNaN(uhr) ? 1 : Math.max(1, Math.min(20, raffer)); }
    /** Bedeckung der tiefen und mittleren Wolken (0 … 1) und der hohen (0 … 1). */
    public volatile double bedeckung, hoch;
    /** Wolkenart wie Weather.CloudKind: 0 Cumulus, 1 Stratocumulus, 2 Stratus, 3 Nimbostratus, 4 Cumulonimbus. */
    public volatile int art = 2;
    /** Basis und Obergrenze der tiefen Wolken (m NHN). */
    public volatile double basis = 800, obergrenze = 1600;
    /** Regen (mm/h), Schneefall (cm/h), Hagel (0 … 1, unter 0,35 Graupel). */
    public volatile double regen, schnee, hagel;
    /** Wind in 10 m (m/s) nach Ost und nach Nord (wohin er weht), Böe als Faktor (≥ 1). */
    public volatile double windOst, windNord, boe = 1;
    /**
     * Sicht der Luft (km, wie Weather.visibilityKm: ab 1 km der Dunst, darunter Schneetreiben und Regen) und Nebel (0 … 1,
     * wie Weather.fog: im Nebel gilt die Sicht 1 − 0,97 · Nebel km, wie W1); Temperatur (°C).
     */
    public volatile double sichtKm = 30, nebel, temperatur = 10;
    /** Seit S10c: Taupunkt (°C) für das Trocknen des Bodens (core.szene.Naesse); NaN: unbekannt. */
    public volatile double taupunkt = Double.NaN;
    /** Höhe des Nebels über dem Boden (m) [G]. */
    public volatile double nebelHoehe = 120;
    /**
     * Sicht, mit der der Himmel (render.air) rechnet (km), von der Anwendung gesetzt. Seit W2b bleibt sie fest: Jede neue
     * Sicht kostet dort die Streuordnungen neu (Befund Lauf W2: 104 s im Prozessor); was das Wetter darunter an Dunst und
     * Nebel bringt, legt {@code wetter.comp} über das Bild.
     */
    public volatile double sichtHimmelKm = 30;
    /** Nässe des Bodens (0 … 1) und Schneedecke (m). */
    public volatile double naesse, schneedecke;
    /** Gewitter (0 … 4, wie Weather.Snapshot.thunder). */
    public volatile int gewitter;
    /** Saat der Blitze und der Tropfen. */
    public volatile long saat = 1885;
    /** Stufe: 0 niedrig, 1 mittel, 2 hoch (Schritte der Wolken, Zahl der Tropfen). */
    public volatile int stufe = 2;
    /** Zug der tiefen Wolken (m, Ost, Nord) und der hohen; führt {@link Wetterbild#zug}. */
    public volatile double zugOst, zugNord, zugHochOst, zugHochNord;
    /** Seit W2b: Sinus der Höhe der Sonne (von der Anwendung), für die Schwächung der Sonne in Dunst und Nebel. */
    public volatile double sinSonne = 0.5;
    /** Boden unter dem Auge (m NHN) für Aufprall, Spritzer und Hagel; NaN: 0. */
    public volatile double boden = Double.NaN;

    /** Haufen (0 Schicht … 1 Haufen) der Wolkenart [G]. */
    public double haufen() {
        return switch (art) {
            case 0, 4 -> 1.0;
            case 1 -> 0.55;
            case 3 -> 0.1;
            default -> 0.0;
        };
    }

    /** Auslöschung in der Wolke (1/m) nach Art [G]: Wassergehalt 0,2 … 0,6 g/m³ bei Tropfen um 10 µm, β = 3 LWC / (2 ρ r). */
    public double beta() {
        return switch (art) {
            case 0 -> 0.06;
            case 1 -> 0.05;
            case 3 -> 0.035;
            case 4 -> 0.08;
            default -> 0.04;
        };
    }

    /** Optische Dicke der Decke, wo sie steht (Mittel über die Füllung der Säule 0,6) [G]. */
    public double tau() { return beta() * Math.max(0, obergrenze - basis) * 0.6; }

    /** Durchlässigkeit der Decke für das gestreute Licht (Zweistrom, g 0,85): 1 / (1 + 0,75 (1 − g) τ) [G]. */
    public double diffus() { return 1 / (1 + 0.1125 * tau()); }

    /** Optische Dicke der hohen Wolken (Cirrus 0,3 … 1,5) [G]. */
    public double tauHoch() { return 0.4 + 0.8 * hoch; }

    /**
     * Mittlere Durchlässigkeit der direkten Sonne T̄: der freie Anteil der tiefen Wolken, dazu, was durch sie dringt, mal
     * die hohe Schicht. So stark ist die Sonne im Mittel; Gelände liest den Schatten am Ort als Teil davon (wetter.glsl).
     */
    public double sonne() {
        if (!an) return 1;
        double b = Math.max(0, Math.min(1, bedeckung));
        // seit W2b dazu Dunst und Nebel unter der Sicht des Himmels, senkrecht β H, schräg nach der Höhe der Sonne
        double nebelTau = nebelBeta() * nebelSkala() / Math.max(0.05, sinSonne);
        return ((1 - b) + b * Math.exp(-Math.min(30, tau()))) * Math.exp(-tauHoch() * hoch) * Math.exp(-Math.min(30, nebelTau));
    }

    /** Gewicht des bedeckten Himmels in der Ansicht (Himmel, Umgebungslicht und Spiegelung) [G]: b². */
    public double bedeckt() { return an ? Math.pow(Math.max(0, Math.min(1, bedeckung)), 2) : 0; }

    /** Sicht am Auge (km): die kleinere aus der Luft und dem Nebel. */
    public double sichtGesamt() {
        double s = Math.max(0.03, sichtKm);
        if (nebel > 0.005) s = Math.min(s, Math.max(0.03, 1 - 0.97 * nebel));
        return s;
    }

    /**
     * Auslöschung von Dunst und Nebel über das hinaus, was die Luft des Himmels trägt (1/m, am Boden): die Sicht am Auge
     * gegen die Sicht des Himmels.
     */
    public double nebelBeta() {
        double s = sichtGesamt();
        if (!an || s >= sichtHimmelKm) return 0;
        return Math.max(0, 3.912 / (1000 * s) - 3.912 / (1000 * Math.max(0.03, sichtHimmelKm)));
    }

    /** Höhe, über die Dunst und Nebel abnehmen (m): im Nebel die Höhe des Nebels, sonst die Mie-Höhe der Luft (1 200 m). */
    public double nebelSkala() { return sichtGesamt() < 1 ? Math.max(5, nebelHoehe) : 1200; }

    /** Anteil der Schauerzellen in der Ferne (0 … 1) [G]: Haufen und Türme mit Niederschlag oder Gewitter. */
    public double schauer() {
        if (!an || !(art == 0 || art == 4) || bedeckung < 0.25) return 0;
        double n = regen + schnee + 5 * hagel;
        return Math.min(1, (n > 0.05 ? 0.35 + 0.08 * n : 0.1) + 0.15 * gewitter);
    }

    /**
     * Legt die Werte für ein Bild ab (FLOATS floats, Aufbau wie {@code Wetterwerte} in wetter.glsl), relativ zum Auge an
     * (ost, nord) in hoehe (m NHN). blitz: Fußpunkt relativ zum Auge, Lichtstärke (cd), Art, Höhe des Lichts; null: keiner.
     */
    public float[] packen(double ost, double nord, double hoehe, double[] blitz) {
        float[] w = new float[FLOATS];
        if (!an) return w;
        double b = Math.max(0, Math.min(1, bedeckung));
        set(w, 0, 1, bildzeit() % 600, hoehe, Double.isNaN(boden) ? 0 : boden);
        set(w, 4, b, basis, Math.max(basis + 50, obergrenze), haufen());
        set(w, 8, beta(), art == 4 ? 1 : 0, sonne(), KACHEL);
        set(w, 12, mod(ost - zugOst, KACHEL), mod(nord - zugNord, KACHEL), mod(ost - zugHochOst, KACHEL_HOCH), mod(nord - zugHochNord, KACHEL_HOCH));
        set(w, 16, Math.max(0, Math.min(1, hoch)), 8500, tauHoch(), KACHEL_HOCH);
        set(w, 20, regen, schnee, hagel, schauer());
        set(w, 24, 1000 * Math.min(sichtKm, sichtHimmelKm), nebelBeta(), nebelSkala(), temperatur);
        set(w, 28, naesse, schneedecke, Math.atan2(windNord, windOst), stufe);
        set(w, 32, windOst, windNord, Math.max(1, boe), gewitter);
        if (blitz != null) {
            set(w, 36, blitz[0], blitz[1], blitz[2], blitz[3]);
            set(w, 40, blitz[4], blitz[5], 0, 0);
        }
        return w;
    }

    static double mod(double a, double m) { double r = a % m; return r < 0 ? r + m : r; }

    private static void set(float[] w, int i, double a, double b, double c, double d) {
        w[i] = (float) a;
        w[i + 1] = (float) b;
        w[i + 2] = (float) c;
        w[i + 3] = (float) d;
    }

    /** Kopie aller Werte (für ein Standbild und Prüfungen). */
    public void von(Wetterwerte o) {
        an = o.an; zeit = o.zeit; uhr = o.uhr; raffer = o.raffer; bedeckung = o.bedeckung; hoch = o.hoch; art = o.art; basis = o.basis; obergrenze = o.obergrenze;
        regen = o.regen; schnee = o.schnee; hagel = o.hagel; windOst = o.windOst; windNord = o.windNord; boe = o.boe;
        sichtKm = o.sichtKm; sichtHimmelKm = o.sichtHimmelKm; sinSonne = o.sinSonne; nebel = o.nebel; temperatur = o.temperatur; taupunkt = o.taupunkt; nebelHoehe = o.nebelHoehe; naesse = o.naesse;
        schneedecke = o.schneedecke; gewitter = o.gewitter; saat = o.saat; stufe = o.stufe; zugOst = o.zugOst; zugNord = o.zugNord;
        zugHochOst = o.zugHochOst; zugHochNord = o.zugHochNord; boden = o.boden;
    }

    @Override public String toString() {
        return String.format(java.util.Locale.GERMAN, "Wetter %s: Bedeckung %.2f (Art %d, %.0f–%.0f m), hoch %.2f, Regen %.1f mm/h, Schnee %.1f cm/h, Hagel %.2f, "
                + "Wind %.1f m/s, Sicht %.2f km, Nebel %.2f, Nässe %.2f, Schneedecke %.1f cm, Gewitter %d", an ? "an" : "aus", bedeckung, art, basis, obergrenze, hoch,
                regen, schnee, hagel, Math.hypot(windOst, windNord), sichtKm, nebel, naesse, 100 * schneedecke, gewitter);
    }
}
