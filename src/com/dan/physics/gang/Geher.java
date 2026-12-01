package com.dan.physics.gang;

/**
 * Ein Mensch, der geht (HalligHooge Werkbuch 192, FG1): Ort, Geschwindigkeit, Auge. Wohin er will, sagen zwei Zahlen (vor,
 * seit) und die Blickrichtung; wie schnell er ist, folgt aus Hang, Belag, Wasser und Richtung ({@link Tempo}); wohin er
 * darf, sagt die {@link Umwelt}. Kein Bild, keine Bühne.
 * <ul>
 * <li><b>Bewegung</b> in echten Sekunden. Die Geschwindigkeit nähert sich dem Ziel mit {@link #BESCHLEUNIGUNG} [G] (aus dem
 * Stand in 0,4 s auf Schritttempo). Ein Bild wird in Teilschritte von höchstens {@link #TEIL} m zerlegt, damit dünne
 * Wände nicht übersprungen werden.</li>
 * <li><b>Hindernis:</b> Ist der Schritt versperrt, sucht der Geher die kleinste Drehung nach links oder rechts (bis 85°),
 * mit der es geht, und geht dort mit dem Kosinus der Drehung: Er gleitet an der Wand entlang.</li>
 * <li><b>Wasser</b> (F320 A): Über {@link Tempo#TIEFE_MAX} Tiefe oder über dem Produkt aus Tiefe und Strom, bei dem der
 * Stand verloren geht ({@link Stand}), geht kein Schritt dorthin, wo es tiefer wird, und keiner, wo bei gleicher Tiefe das
 * Produkt wächst. Ein Schritt ins Flachere geht immer.</li>
 * <li><b>Kante</b> (seit FG2): Wo der Boden um mehr als {@link #KANTE} m springt (die Kante eines Anlegers über dem Watt), geht
 * kein Schritt.</li>
 * <li><b>Rad</b> (seit FG2, F327 A): mit {@link Gangart#RAD} fährt die Person auf Wegen ({@link Tempo#rad}), das Auge liegt
 * {@link #augeRad} m hoch, der Kopf ruht; abseits wird geschoben. Rollt das Rad schneller als ein zügiger Schritt, fährt es
 * mit {@link #BESCHLEUNIGUNG_RAD} an, bremst mit {@link #BREMSEN_RAD} und dreht höchstens {@link #DREHEN_RAD} Grad je Sekunde.</li>
 * <li><b>Auge:</b> {@link #auge} m über dem Boden am Ort, mit einem Verzug von {@link #GLATT_S} s geglättet [G] und nie
 * schneller als {@link #HEBEN_MAX} m/s gehoben oder gesenkt, dazu der {@link Kopf}. Über eine Fläche gemittelt wird der
 * Boden nicht: Am Rand eines schmalen Stegs zöge der Graben daneben das Auge herab. Im Wasser bleibt es über dem Boden.</li>
 * <li><b>Wind</b> (seit FG3, Werkbuch 196, F335 A, F336 A): Der Wind der {@link Umwelt} bremst von vorn und schiebt von
 * hinten ({@link Tempo#imWind}, mit dem Rad {@link Tempo#radFahrt}). Ab {@link Tempo#STURM} m/s geht die Person gebückt:
 * halbes Tempo, das Auge {@link #BUECKEN} m tiefer [G], der Blick schwankt ({@link Kopf}); das Rad wird dann geschoben.
 * Umgeworfen wird niemand.</li>
 * <li><b>Einsinken</b> (seit FG3, F331 A): In weichem Watt liegt das Auge um {@link Belag#sinkt} tiefer.</li>
 * </ul>
 * Nicht für mehrere Fäden.
 */
public final class Geher {
    public static final String VERSION = "0.3";
    /** Beschleunigung (m/s²) [G]: 1,40 m/s in 0,4 s. */
    public static final double BESCHLEUNIGUNG = Tempo.EBEN / 0.4;
    /** Längster Teilschritt (m). */
    public static final double TEIL = 0.15;
    /** Glättung des Bodens unter dem Auge: Verzug (s) [G]. */
    public static final double GLATT_S = 0.25;
    /** Schneller hebt und senkt sich das Auge nicht (m/s) [G]: Über eine Kante von 0,5 m braucht es gut eine halbe Sekunde. */
    public static final double HEBEN_MAX = 0.8;
    /** Seit FG2: Über eine Kante, an der der Boden um mehr springt (m), geht kein Schritt [G]: die Kante eines Anlegers. */
    public static final double KANTE = 1.2;
    /** Seit FG2: Beschleunigung mit dem Rad (m/s²) [G] und die Zeit, in der das Auge zwischen Gehen und Rad wechselt (s) [G]. */
    public static final double BESCHLEUNIGUNG_RAD = 1.5, AUGE_WECHSEL = 0.3;
    /** Seit FG2: das Rad bremst mit (m/s²) [G] und dreht, wenn es rollt, höchstens um (Grad/s) [G]: bei 5 m/s ein Bogen von 2,4 m. */
    public static final double BREMSEN_RAD = 3.0, DREHEN_RAD = 120;
    /** Seit FG3: im Sturm liegt das Auge so viel tiefer (m) [G]; in dieser Zeit bückt und richtet sich die Person (s) [G]. */
    public static final double BUECKEN = 0.25, BUECKEN_S = 0.8;
    /** Größte Drehung beim Gleiten (Grad) und ihr Schritt bei der Suche. */
    private static final double GLEIT_MAX = 85, GLEIT_SCHRITT = 5;

    public final Umwelt umwelt;
    public final Kopf kopf = new Kopf();
    /** Die Person: Auge über dem Boden (m), Größe (m), Masse (kg), Halbmesser (m) [G]. */
    public double auge = 1.70, groesse = 1.80, masse = 75, halbmesser = 0.30;
    /** Seit FG2 (F327 A): die Gangart; das Auge auf dem Rad (m über dem Boden) [G]. */
    public volatile Gangart gangart = Gangart.FUSS;
    public double augeRad = 1.90;
    /** Seit FG2: Tempo des Rads auf ebenem Weg (m/s) [G]. */
    public volatile double radTempo = Tempo.RAD;
    /** Seit FG2: Fuhr das Rad im letzten Schritt (sonst geschoben oder zu Fuß)? */
    public boolean radelt;
    private double augeJetzt = Double.NaN;

    /** Ort der Füße (m, Ost und Nord). */
    public double ost, nord;
    /** Geschwindigkeit, wie gewollt (m/s nach Ost und Nord). */
    private double vx, vy;
    private double bodenGlatt = Double.NaN;
    private int seite = 1;

    /** Seit dem letzten Schritt: Tempo über Grund (m/s), Steigung in Gehrichtung, Kurs (Grad von Nord; NaN im Stand). */
    public double tempo, steigung, kurs = Double.NaN;
    /** Seit dem letzten Schritt: Belag, Tiefe (m), Strom (m/s), Produkt aus beiden (m²/s). */
    public Belag belag = Belag.WEG;
    public double tiefe, strom, produkt;
    /** Seit dem letzten Schritt: warum es nicht weiterging (null: frei): „Hindernis“, „Kante“, „Wasser zu tief“, „Strömung zu stark“. */
    public String sperre;
    /** Hat der letzte Schritt gleiten müssen? */
    public boolean gleitet;
    /** Das Auge (m, Ost, Nord, Höhe) und der geglättete Boden darunter. */
    public double augeOst, augeNord, augeHoehe;
    /** Gegangener Weg (m). */
    public double weg;
    /** Seit FG3, nach dem letzten Schritt: Wind am Ort (m/s, mit der Böe), sein Teil längs des Wegs (m/s, Rückenwind positiv; 0 im Stand). */
    public double wind, windLaengs;
    /** Seit FG3: Geht die Person gebückt (Sturm)? Wie weit (0 … 1)? So tief ist sie eingesunken (m). */
    public boolean gebueckt;
    public double sturm, sinkt;
    /** Seit FG3: das Tempo, das die Person im letzten Schritt wollte (m/s); für den Freilauf des Rads. */
    public double soll;

    public Geher(Umwelt umwelt) { this.umwelt = umwelt; }

    /** Die Grenze des Stands für diese Person (m²/s). */
    public double grenze() { return Stand.grenze(groesse, masse); }

    /** Stellt den Geher an einen Ort; er steht. */
    public void setze(double ost, double nord) {
        this.ost = ost;
        this.nord = nord;
        vx = vy = tempo = 0;
        kurs = Double.NaN;
        bodenGlatt = bodenMittel();
        augeJetzt = gangart == Gangart.RAD ? augeRad : auge;
        kopf.staerke = 0;
        sturm = gebueckt ? 1 : 0;
        sperre = null;
        gleitet = false;
        lage();
        augen(0, 1);
    }

    /**
     * Der nächste Ort, an dem ein Mensch stehen kann: begehbar, nicht tiefer als {@link Tempo#TIEFE_MAX} und unter der Grenze
     * des Stands; gesucht in Ringen von 0,5 m bis {@code umkreis} m. Null, wenn es keinen gibt.
     */
    public double[] platz(double ost, double nord, double umkreis) { return platz(umwelt, halbmesser, grenze(), ost, nord, umkreis); }

    /** Seit FG2: wie {@link #platz(double, double, double)} für eine beliebige Welt (für die Suche in einem anderen Faden). */
    public static double[] platz(Umwelt u, double halbmesser, double grenze, double ost, double nord, double umkreis) {
        if (stehbar(u, halbmesser, grenze, ost, nord)) return new double[] {ost, nord};
        for (double r = 0.5; r <= umkreis + 1e-9; r += 0.5) {
            int n = Math.max(8, (int) Math.ceil(2 * Math.PI * r / 0.5));
            for (int i = 0; i < n; i++) {
                double a = 2 * Math.PI * i / n, o = ost + r * Math.sin(a), no = nord + r * Math.cos(a);
                if (stehbar(u, halbmesser, grenze, o, no)) return new double[] {o, no};
            }
        }
        return null;
    }

    /** Kann man hier stehen: begehbar, nicht tiefer als {@link Tempo#TIEFE_MAX}, unter der Grenze des Stands? */
    public static boolean stehbar(Umwelt u, double halbmesser, double grenze, double o, double n) {
        if (!u.begehbar(o, n, halbmesser)) return false;
        double[] w = u.wasser(o, n);
        double d = w == null ? 0 : Math.max(0, w[0]);
        return d <= Tempo.TIEFE_MAX && (w == null || Stand.produkt(d, w[1], w[2]) <= grenze);
    }

    /**
     * Ein Bild weiter.
     *
     * @param dt     echte Sekunden
     * @param vor    −1 … 1: zurück … vor, gegen den Blick
     * @param seit   −1 … 1: nach links … nach rechts
     * @param blick  Blickrichtung (Grad von Nord über Ost)
     * @param zuegig zügig statt gemütlich
     */
    public void schritt(double dt, double vor, double seit, double blick, boolean zuegig) {
        if (Double.isNaN(bodenGlatt)) setze(ost, nord);
        double a = Math.toRadians(blick), fx = Math.sin(a), fy = Math.cos(a);
        double wx = vor * fx + seit * fy, wy = vor * fy - seit * fx, wn = Math.hypot(wx, wy);
        double zx = 0, zy = 0;
        steigung = 0;
        // seit FG3: der Wind am Ort; ab Tempo.STURM gebückt, unter Tempo.STURM_ENDE wieder aufrecht
        double[] wi = umwelt.wind(ost, nord);
        double wiO = wi == null || Double.isNaN(wi[0]) ? 0 : wi[0], wiN = wi == null || Double.isNaN(wi[1]) ? 0 : wi[1];
        wind = Math.hypot(wiO, wiN);
        windLaengs = 0;
        if (wind >= Tempo.STURM) gebueckt = true;
        else if (wind < Tempo.STURM_ENDE) gebueckt = false;
        sturm += ((gebueckt ? 1 : 0) - sturm) * (1 - Math.exp(-dt / BUECKEN_S));
        if (Math.abs((gebueckt ? 1 : 0) - sturm) < 1e-3) sturm = gebueckt ? 1 : 0;
        if (wn > 1e-9) {
            double dx = wx / wn, dy = wy / wn;
            // seit FG2: eine Kante (der Rand eines Anlegers) ist kein Hang; über sie hinweg zählt der Boden am Ort
            double h0 = umwelt.boden(ost, nord), hv = umwelt.boden(ost + dx, nord + dy), hh = umwelt.boden(ost - dx, nord - dy);
            if (Math.abs(hv - h0) > KANTE) hv = h0;
            if (Math.abs(hh - h0) > KANTE) hh = h0;
            steigung = (hv - hh) / 2;
            double cos = dx * fx + dy * fy;
            windLaengs = wiO * dx + wiN * dy;
            // im Sturm wird das Rad geschoben
            Gangart ga = gebueckt ? Gangart.FUSS : gangart;
            radelt = Tempo.faehrt(ga, steigung, belag, tiefe, cos, radTempo, windLaengs, masse);
            double v = Tempo.tempo(ga, steigung, belag, tiefe, zuegig && gangart == Gangart.FUSS, cos, radTempo, windLaengs, masse)
                    * (1 - (1 - Tempo.STURM_TEMPO) * sturm) * Math.min(1, wn);
            zx = dx * v;
            zy = dy * v;
        }
        double v0 = Math.hypot(vx, vy), vz = Math.hypot(zx, zy);
        soll = vz;
        if (wn <= 1e-9) radelt = gangart == Gangart.RAD && v0 > Tempo.ZUEGIG;    // ohne Wunsch rollt das Rad aus
        if (gangart == Gangart.RAD && (v0 > Tempo.ZUEGIG || vz > Tempo.ZUEGIG)) {
            // das Rad rollt: Der Betrag nähert sich dem Ziel (anfahren, bremsen), die Richtung dreht höchstens DREHEN_RAD Grad/s
            double v1 = vz > v0 ? Math.min(vz, v0 + BESCHLEUNIGUNG_RAD * dt) : Math.max(vz, v0 - BREMSEN_RAD * dt);
            double rx = v0 > 1e-6 ? vx / v0 : vz > 1e-9 ? zx / vz : fx, ry = v0 > 1e-6 ? vy / v0 : vz > 1e-9 ? zy / vz : fy;
            if (vz > 1e-9 && v0 > 1e-6) {
                double w = Math.atan2(rx * zy - ry * zx, rx * zx + ry * zy), wm = Math.toRadians(DREHEN_RAD) * dt;
                w = Math.max(-wm, Math.min(wm, w));
                double c = Math.cos(w), si = Math.sin(w), nx = rx * c - ry * si, ny = rx * si + ry * c;
                rx = nx;
                ry = ny;
            }
            vx = rx * v1;
            vy = ry * v1;
        } else {
            double ex = zx - vx, ey = zy - vy, en = Math.hypot(ex, ey), am = BESCHLEUNIGUNG * (zuegig ? Tempo.ZUEGIG / Tempo.EBEN : 1) * dt;
            if (en <= am) {
                vx = zx;
                vy = zy;
            } else {
                vx += ex / en * am;
                vy += ey / en * am;
            }
        }
        double o0 = ost, n0 = nord, strecke = Math.hypot(vx, vy) * dt;
        sperre = null;
        gleitet = false;
        if (strecke > 1e-7) {
            int n = Math.max(1, (int) Math.ceil(strecke / TEIL));
            for (int i = 0; i < n; i++) if (!teil(vx * dt / n, vy * dt / n)) break;
        }
        double gx = ost - o0, gy = nord - n0, g = Math.hypot(gx, gy);
        weg += g;
        tempo = dt > 0 ? g / dt : 0;
        kurs = g > 1e-6 ? (Math.toDegrees(Math.atan2(gx, gy)) + 360) % 360 : Double.NaN;
        if (sperre != null && g < 1e-7) vx = vy = 0;                          // steht an: beim nächsten Bild neu anlaufen
        lage();
        double ziel = bodenMittel();
        double hebe = (ziel - bodenGlatt) * (1 - Math.exp(-dt / GLATT_S)), hm = HEBEN_MAX * dt;
        bodenGlatt += Math.max(-hm, Math.min(hm, hebe));
        kopf.sturm = sturm;
        kopf.schritt(dt, gangart == Gangart.RAD && radelt ? 0 : tempo);              // auf dem Rad ruht der Kopf (seit FG3: wenn es fährt)
        double az = gangart == Gangart.RAD ? augeRad : auge;
        augeJetzt = Double.isNaN(augeJetzt) || Math.abs(az - augeJetzt) < 1e-4 ? az : augeJetzt + (az - augeJetzt) * (1 - Math.exp(-dt / AUGE_WECHSEL));
        augen(g > 1e-6 ? gy / g : 0, g > 1e-6 ? -gx / g : 0);
    }

    /** Ein Teilschritt um (sx, sy); falsch, wenn es gar nicht weitergeht. */
    private boolean teil(double sx, double sy) {
        double l = Math.hypot(sx, sy);
        if (erlaubt(ost + sx, nord + sy)) {
            ost += sx;
            nord += sy;
            return true;
        }
        String grund = sperre;
        // gleiten: die kleinste Drehung, mit der es geht; zuerst auf der Seite des letzten Gleitens
        for (double w = GLEIT_SCHRITT; w <= GLEIT_MAX + 1e-9; w += GLEIT_SCHRITT)
            for (int k = 0; k < 2; k++) {
                int s = k == 0 ? seite : -seite;
                if (!gedreht(sx, sy, s * w)) continue;
                // zwischen der letzten gesperrten und der ersten freien Drehung auf rund 0,3° eingrenzen
                double lo = w - GLEIT_SCHRITT, hi = w;
                for (int i = 0; i < 4; i++) {
                    double m = 0.5 * (lo + hi);
                    if (gedreht(sx, sy, s * m)) hi = m;
                    else lo = m;
                }
                double c = Math.cos(Math.toRadians(hi)), si = Math.sin(Math.toRadians(s * hi));
                double co = Math.cos(Math.toRadians(s * hi));
                ost += (sx * co + sy * si) * c;
                nord += (-sx * si + sy * co) * c;
                seite = s;
                gleitet = true;
                sperre = grund;
                return l > 0;
            }
        sperre = grund;
        return false;
    }

    /** Geht der Teilschritt, um w Grad gedreht (im Uhrzeigersinn positiv) und mit dem Kosinus gekürzt? */
    private boolean gedreht(double sx, double sy, double w) {
        double r = Math.toRadians(w), c = Math.cos(r), s = Math.sin(r), k = Math.cos(r);
        return erlaubt(ost + (sx * c + sy * s) * k, nord + (-sx * s + sy * c) * k);
    }

    /** Darf der Geher von seinem Ort an diesen? Setzt {@link #sperre}, wenn nicht. */
    private boolean erlaubt(double o, double n) {
        if (!umwelt.begehbar(o, n, halbmesser)) {
            sperre = "Hindernis";
            return false;
        }
        if (Math.abs(umwelt.boden(o, n) - umwelt.boden(ost, nord)) > KANTE) {    // seit FG2: die Kante eines Anlegers
            sperre = "Kante";
            return false;
        }
        double[] w = umwelt.wasser(o, n);
        if (w == null || !(w[0] > 0)) return true;
        double d = w[0], p = Stand.produkt(d, w[1], w[2]);
        boolean tief = d > Tempo.TIEFE_MAX, stark = p > grenze();
        if (!tief && !stark) return true;
        if (d < tiefe - 1e-6) return true;                                   // ins Flachere geht es immer
        if (d > tiefe + 1e-6 || p > produkt + 1e-6) {
            sperre = stark && !tief ? "Strömung zu stark" : "Wasser zu tief";
            return false;
        }
        return true;
    }

    /** Belag und Wasser am Ort. */
    private void lage() {
        belag = umwelt.belag(ost, nord);
        double[] w = umwelt.wasser(ost, nord);
        tiefe = w == null ? 0 : Math.max(0, w[0]);
        strom = w == null ? 0 : Math.hypot(w[1], w[2]);
        produkt = tiefe * strom;
    }

    /** Der Boden unter den Füßen; seit FG3 im weichen Watt um das Einsinken tiefer. */
    private double bodenMittel() {
        sinkt = umwelt.belag(ost, nord).sinkt;
        return umwelt.boden(ost, nord) - sinkt;
    }

    /**
     * Seit FG3 (F334 A): schiebt die Person an einen Ort daneben (ein Pferdebus kommt ihr zu nahe); Tempo und Blick bleiben,
     * das Auge folgt.
     */
    public void versetze(double ost, double nord) {
        this.ost = ost;
        this.nord = nord;
        lage();
    }

    /** Das Auge: über dem geglätteten Boden, dazu der Kopf; (rx, ry) zeigt nach rechts der Gehrichtung. */
    private void augen(double rx, double ry) {
        augeOst = ost + rx * kopf.seit;
        augeNord = nord + ry * kopf.seit;
        augeHoehe = bodenGlatt + (Double.isNaN(augeJetzt) ? auge : augeJetzt) - BUECKEN * sturm + kopf.hub;
    }

    /** Der geglättete Boden unter dem Auge (m). */
    public double boden() { return bodenGlatt; }

    /** Seit FG2: das Auge über dem Boden jetzt (m): zu Fuß {@link #auge}, auf dem Rad {@link #augeRad}, dazwischen im Wechsel. */
    public double augeJetzt() { return Double.isNaN(augeJetzt) ? auge : augeJetzt; }
}
