package com.dan.physics.gespann;

/**
 * Ein Zweispänner vor dem Hooger Pferdebus (HalligHooge Werkbuch 179, K2; F286 A, F287 B): zwei Pferde an der Deichsel, der
 * Wagen mit Drehschemel und starrer Hinterachse, der Kutscher auf dem Bock.
 * <ul>
 * <li><b>Weg:</b> Die Spitze der Deichsel (zwischen den Kumten) fährt den {@link Fahrweg} entlang. Die Vorderachse folgt
 * ihr als Schleppe im Abstand der Deichsel, die Hinterachse der Vorderachse im Abstand des Radstands: Jede Achse bewegt
 * sich nur in ihrer eigenen Richtung (Schleppkurve, Traktrix); im Kreis vom Halbmesser R laufen die Achsen auf
 * R₁ = √(R² − L_D²) und R₂ = √(R₁² − L_R²).</li>
 * <li><b>Zug:</b> F = m g (c_r cos α + sin α) + ½ ρ c_w A v². Die Pferde halten die Geschwindigkeit, solange F v unter
 * ihrer Leistung bleibt (je Pferd 1,1 kW auf kurze Zeit [G]), sonst werden sie langsamer; bergab bremst der Kutscher.
 * Beim Ziehen senken die Pferde den Kopf [G].</li>
 * <li><b>Pferde</b> gehen nach {@link Pferd}, je 0,62 m neben der Deichsel [G], die Deichsel zwischen den Kumten.</li>
 * <li><b>Räder</b> rollen ohne zu gleiten: Drehwinkel aus dem Weg ihres Aufstandspunkts in ihrer Richtung.</li>
 * <li><b>Kasten:</b> Nicken und Wanken aus dem Boden unter den vier Aufstandspunkten der Achsen.</li>
 * <li><b>Leinen und Zugstränge</b> verbinden Gebiss und Hände des Kutschers, Kumt und Ortscheit: je Pferd vier Knochen
 * über die 45 des Körpers, deren Abbildung ein gerades Stück aus der Ruhe auf die Strecke zwischen den beiden Enden legt.</li>
 * </ul>
 * Welt wie {@link Pferd}: x Ost, y Nord, z oben; Kurs von Nord im Uhrzeigersinn. Raum des Kastens: x vorn, y links, z oben,
 * Ursprung am Boden in der Mitte zwischen den Achsen.
 */
public final class Gespann {
    public static final String VERSION = "0.1";
    /** Knochen je Pferd im Gespann: Körper und Leine links, Leine rechts, Strang links, Strang rechts. */
    public static final int EXTRA = 4;
    /** Knochen des Wagens: Kasten, Vorderachse, Deichsel, Räder (vorn links, vorn rechts, dann hinten je Achse links, rechts). */
    public static final int KASTEN = 0, VORDERACHSE = 1, DEICHSEL = 2, RAD0 = 3;

    /** Maße und Massen eines Wagens [G, nach den Fotos Kutsche2 und Kutsche6]. */
    public record Bauart(String name, double kastenLaenge, double breite, double radstand, int hinterachsen, double tandem,
                         double spur, double rad, double deichsel, double unterkante, double bruestung, double fensterOben,
                         double dach, double masse, double cwA) {
        /** Der lange Pferdebus (Bild 6: acht Felder Fenster). */
        public static Bauart lang() { return new Bauart("Pferdebus lang", 7.2, 2.0, 4.8, 2, 0.9, 1.70, 0.32, 3.3, 0.72, 1.62, 2.40, 2.66, 1700, 4.0); }
        /** Der kurze (Bild 3, 5). */
        public static Bauart kurz() { return new Bauart("Pferdebus kurz", 5.4, 1.9, 3.6, 1, 0, 1.65, 0.32, 3.3, 0.72, 1.62, 2.38, 2.62, 1250, 3.6); }

        public int raeder() { return 2 + 2 * hinterachsen; }

        public int knochen() { return RAD0 + raeder(); }

        /** x der Vorderachse (Drehzapfen) im Raum des Kastens. */
        public double xVorn() { return 0.5 * radstand; }

        /** x der Hinterachse(n). */
        public double xHinten(int i) { return -0.5 * radstand + (hinterachsen == 2 ? (i == 0 ? 0.5 : -0.5) * tandem : 0); }

        /** Vorderkante des Kastens. */
        public double xFront() { return xVorn() + 0.55; }

        /** Sitz des Kutschers auf dem Bock (Mitte des Beckens) im Raum des Kastens [G]. */
        public double[] sitz() { return new double[] {xFront() - 0.55, -0.35, unterkante + 0.55}; }

        /** Hände des Kutschers. */
        public double[] haende() { double[] s = sitz(); return new double[] {s[0] + 0.42, s[1], s[2] + 0.30}; }

        /** Der Platz neben dem Kutscher, Augenhöhe (für den Kutschblick, F290 B). */
        public double[] beifahrerAuge() { double[] s = sitz(); return new double[] {s[0] + 0.05, -s[1], s[2] + 0.78}; }

        /** Ortscheite: Anschlag der Zugstränge an der Deichsel, je Pferd innen und außen (x vor dem Drehzapfen, y). */
        public double ortscheitX() { return 0.75; }
    }

    // Zug [G]
    public static final double C_R = 0.02, RHO = 1.25, P_PFERD = 1100, A_MAX = 0.35, NEBEN = 0.62;
    /** Die Deichsel hängt an Aufhaltern so weit unter der Unterkante der Kumte (m) [G]. */
    public static final double AUFHALTER = 0.20;

    public final Bauart bauart;
    public final Pferdekoerper k;
    public final Pferd[] pferde = new Pferd[2];
    public final Gespannbau.Anschluesse an;
    public Fahrweg weg;
    public double s, v, vSoll = 1.6;
    /** Spitze der Deichsel, Drehzapfen, Mitte der Hinterachse(n) in der Welt (x, y). */
    public final double[] spitze = new double[2], vorn = new double[2], hinten = new double[2];
    public double kursDeichsel, kursKasten, nicken, wanken, zKasten, deichselNeigung;
    /** Zug (N), Leistung beider Pferde (W), Neigung des Wegs (rad). */
    public double zug, leistung, steigung;
    public final double[] radWinkel;
    private final double[] radAlt;
    private boolean erstes = true;
    private Pferd.Boden boden;

    public Gespann(Pferdekoerper k, Bauart bauart, Fahrweg weg, double s0, long startwert) {
        this.k = k;
        this.bauart = bauart;
        this.weg = weg;
        this.s = s0;
        this.an = Gespannbau.anschluesse(k);
        pferde[0] = new Pferd(k, startwert);
        pferde[1] = new Pferd(k, startwert + 1);
        radWinkel = new double[bauart.raeder()];
        radAlt = new double[2 * bauart.raeder()];
    }

    /** Ein Bild weiter. */
    public void schritt(double dt, Pferd.Boden boden) {
        this.boden = boden;
        if (erstes) aufstellen();
        // ---- Zug und Geschwindigkeit
        double[] p = weg.bei(s);
        double hv = boden.hoehe(p[0] + Math.sin(p[2]), p[1] + Math.cos(p[2])), hh = boden.hoehe(p[0] - Math.sin(p[2]), p[1] - Math.cos(p[2]));
        steigung = Math.atan2(hv - hh, 2);
        double vz = vVorHalt(vSoll);                                         // seit K3: vor dem Halt bremsen
        double f = widerstand(vz);
        if (f * vz > 2 * P_PFERD) {
            for (int i = 0; i < 8; i++) vz = 2 * P_PFERD / Math.max(1, widerstand(vz));
            vz = Math.min(vz, vVorHalt(vSoll));
        }
        if (Math.sin(steigung) < -C_R) vz = Math.min(vz, 0.85 * vVorHalt(vSoll));              // bergab: der Kutscher bremst [G]
        double dv = vz - v;
        v += Math.signum(dv) * Math.min(Math.abs(dv), A_MAX * dt);
        if (!Double.isNaN(halt) && s + v * dt > halt) v = Math.max(0, (halt - s) / Math.max(1e-9, dt));   // seit K3: nicht über den Halt
        ziehen(dt, v * dt);
    }

    /**
     * Seit K3 (Werkbuch 181): fährt die Deichselspitze bis an die Stelle s; davor bremst der Kutscher mit
     * {@link #BREMSEN} m/s² [G]. NaN: kein Halt.
     */
    public double halt = Double.NaN;
    /** Seit K3: Verzögerung vor einem Halt (m/s²), unter {@link #A_MAX} [G]. */
    public static final double BREMSEN = 0.25;

    /** Seit K3: die Fahrt bis zum Halt für den nächsten Schritt (vSoll höchstens so, dass der Halt mit BREMSEN reicht). */
    public double vVorHalt(double vFahrt) {
        if (Double.isNaN(halt)) return vFahrt;
        return Math.min(vFahrt, Math.sqrt(2 * BREMSEN * Math.max(0, halt - s)));
    }

    /**
     * Seit K3 (Werkbuch 181): nach dem Plan statt nach dem Zug – die Deichselspitze geht in diesem Bild bis sZiel, als
     * ginge sie mit vPlan (die Beine im Takt dieser Fahrt); steht sie, vergeht dtUhr. Ein Sprung über {@link #SPRUNG} m oder
     * zurück stellt das Gespann neu auf.
     */
    public void folge(double sZiel, double vPlan, double dtUhr, Pferd.Boden boden) {
        this.boden = boden;
        double ds = sZiel - s;
        if (erstes || ds > SPRUNG || ds < -0.01) { setze(sZiel); aufstellen(); ds = 0; }
        double[] p = weg.bei(s);
        double hv = boden.hoehe(p[0] + Math.sin(p[2]), p[1] + Math.cos(p[2])), hh = boden.hoehe(p[0] - Math.sin(p[2]), p[1] - Math.cos(p[2]));
        steigung = Math.atan2(hv - hh, 2);
        if (ds > 1e-6) { v = vPlan; ziehen(ds / vPlan, ds); }
        else { v = 0; ziehen(Math.max(1e-3, dtUhr), 0); }
    }

    /** Seit K3: größter Weg je Bild nach dem Plan, sonst neu aufstellen (m) [G]. */
    public static final double SPRUNG = 30;

    /** Seit K3: das Gespann an die Stelle s, beim nächsten Schritt neu aufgestellt (Wagen, Pferde). */
    public void setze(double s) {
        this.s = s;
        v = 0;
        erstes = true;
        for (Pferd p : pferde) p.neuSetzen();
    }

    /** Ein Schritt um ds längs des Wegs in dt s (Schleppe, Kasten, Räder, Pferde). */
    private void ziehen(double dt, double ds) {
        if (erstes) aufstellen();
        zug = Math.max(0, widerstand(v));
        leistung = zug * v;
        s += ds;
        double[] p;
        // ---- Deichsel, Vorderachse, Hinterachse (Schleppe)
        p = weg.bei(s);
        spitze[0] = p[0];
        spitze[1] = p[1];
        schleppe(spitze, vorn, bauart.deichsel());
        schleppe(vorn, hinten, bauart.radstand());
        kursDeichsel = Math.atan2(spitze[0] - vorn[0], spitze[1] - vorn[1]);
        kursKasten = Math.atan2(vorn[0] - hinten[0], vorn[1] - hinten[1]);
        kasten();
        raeder();
        // ---- Pferde
        double xk = an.kumtX();
        double fx = Math.sin(kursDeichsel), fy = Math.cos(kursDeichsel);
        for (int i = 0; i < 2; i++) {
            double seite = i == 0 ? 1 : -1;                                   // 0 links, 1 rechts
            double hx = spitze[0] - fx * xk - fy * seite * NEBEN, hy = spitze[1] - fy * xk + fx * seite * NEBEN;
            pferde[i].kopfSenken = Math.toRadians(4 + 10 * Math.min(1, zug / 2 / 1500));     // [G]
            pferde[i].schritt(dt, hx, hy, kursDeichsel, boden);
        }
        // Deichsel: vom Drehzapfen bis zur Höhe, in der sie an den Aufhaltern unter den Kumten hängt
        double zk = 0.5 * (pferde[0].zBoden + pferde[1].zBoden) + an.kumtZ() - AUFHALTER;
        double[] zapf = kastenNachWelt(bauart.xVorn(), 0, bauart.unterkante() - 0.25);
        deichselNeigung = Math.asin(Math.max(-0.5, Math.min(0.5, (zk - zapf[2]) / bauart.deichsel())));
    }

    private void aufstellen() {
        double[] p = weg.bei(s), q = weg.bei(s - bauart.deichsel()), r = weg.bei(s - bauart.deichsel() - bauart.radstand());
        spitze[0] = p[0]; spitze[1] = p[1];
        vorn[0] = q[0]; vorn[1] = q[1];
        hinten[0] = r[0]; hinten[1] = r[1];
        kursDeichsel = Math.atan2(spitze[0] - vorn[0], spitze[1] - vorn[1]);
        kursKasten = Math.atan2(vorn[0] - hinten[0], vorn[1] - hinten[1]);
        kasten();
        for (int i = 0; i < bauart.raeder(); i++) { double[] a = radAufstand(i); radAlt[2 * i] = a[0]; radAlt[2 * i + 1] = a[1]; }
        erstes = false;
    }

    /** Widerstand bei v (N). */
    public double widerstand(double v) {
        return bauart.masse() * Gang.G * (C_R * Math.cos(steigung) + Math.sin(steigung)) + 0.5 * RHO * bauart.cwA() * v * v;
    }

    /** Schleppe: f folgt l im Abstand d, nur in Richtung auf l zu. */
    static void schleppe(double[] l, double[] f, double d) {
        double dx = l[0] - f[0], dy = l[1] - f[1], a = Math.hypot(dx, dy);
        if (a < 1e-9) return;
        f[0] = l[0] - dx / a * d;
        f[1] = l[1] - dy / a * d;
    }

    private void kasten() {
        double fx = Math.sin(kursKasten), fy = Math.cos(kursKasten), lx = -fy, ly = fx, sp = 0.5 * bauart.spur();
        double zvl = boden.hoehe(vorn[0] + lx * sp, vorn[1] + ly * sp), zvr = boden.hoehe(vorn[0] - lx * sp, vorn[1] - ly * sp);
        double zhl = boden.hoehe(hinten[0] + lx * sp, hinten[1] + ly * sp), zhr = boden.hoehe(hinten[0] - lx * sp, hinten[1] - ly * sp);
        nicken = Math.atan2(0.5 * (zvl + zvr) - 0.5 * (zhl + zhr), bauart.radstand());
        wanken = Math.atan2(0.5 * (zvl + zhl) - 0.5 * (zvr + zhr), bauart.spur());
        zKasten = 0.25 * (zvl + zvr + zhl + zhr);
    }

    /** Abbildung Kasten → Welt (16 Werte, Spalten): Kurs, Nicken (Bug hoch positiv), Wanken (links hoch positiv). */
    public void lageKasten(double[] aus, int o) {
        double ck = Math.cos(kursKasten), sk = Math.sin(kursKasten), cn = Math.cos(nicken), sn = Math.sin(nicken), cw = Math.cos(wanken), sw = Math.sin(wanken);
        // Achsen des Kastens in der Welt: vorn f, links l, oben u (erst Nicken um y, dann Wanken um x)
        double[] f0 = {sk, ck, 0}, l0 = {-ck, sk, 0}, u0 = {0, 0, 1};
        double[] f = {f0[0] * cn + u0[0] * sn, f0[1] * cn + u0[1] * sn, f0[2] * cn + u0[2] * sn};
        double[] u1 = {u0[0] * cn - f0[0] * sn, u0[1] * cn - f0[1] * sn, u0[2] * cn - f0[2] * sn};
        double[] l = {l0[0] * cw + u1[0] * sw, l0[1] * cw + u1[1] * sw, l0[2] * cw + u1[2] * sw};
        double[] u = {u1[0] * cw - l0[0] * sw, u1[1] * cw - l0[1] * sw, u1[2] * cw - l0[2] * sw};
        double mx = 0.5 * (vorn[0] + hinten[0]), my = 0.5 * (vorn[1] + hinten[1]);
        aus[o] = f[0]; aus[o + 1] = f[1]; aus[o + 2] = f[2]; aus[o + 3] = 0;
        aus[o + 4] = l[0]; aus[o + 5] = l[1]; aus[o + 6] = l[2]; aus[o + 7] = 0;
        aus[o + 8] = u[0]; aus[o + 9] = u[1]; aus[o + 10] = u[2]; aus[o + 11] = 0;
        aus[o + 12] = mx; aus[o + 13] = my; aus[o + 14] = zKasten; aus[o + 15] = 1;
    }

    /** Ein Punkt im Raum des Kastens in der Welt. */
    public double[] kastenNachWelt(double x, double y, double z) {
        double[] m = new double[16];
        lageKasten(m, 0);
        return new double[] {m[0] * x + m[4] * y + m[8] * z + m[12], m[1] * x + m[5] * y + m[9] * z + m[13], m[2] * x + m[6] * y + m[10] * z + m[14]};
    }

    /** Aufstandspunkt des Rads i in der Welt (x, y) und seine Richtung (Kurs). */
    double[] radAufstand(int i) {
        double sp = 0.5 * bauart.spur(), seite = i % 2 == 0 ? 1 : -1;
        if (i < 2) {
            double fx = Math.sin(kursDeichsel), fy = Math.cos(kursDeichsel);
            return new double[] {vorn[0] - fy * seite * sp, vorn[1] + fx * seite * sp, kursDeichsel};
        }
        int achse = (i - 2) / 2;
        double fx = Math.sin(kursKasten), fy = Math.cos(kursKasten);
        double dx = bauart.xHinten(achse) + 0.5 * bauart.radstand();
        double cx = hinten[0] + fx * dx, cy = hinten[1] + fy * dx;
        return new double[] {cx - fy * seite * sp, cy + fx * seite * sp, kursKasten};
    }

    private void raeder() {
        for (int i = 0; i < bauart.raeder(); i++) {
            double[] a = radAufstand(i);
            double d = (a[0] - radAlt[2 * i]) * Math.sin(a[2]) + (a[1] - radAlt[2 * i + 1]) * Math.cos(a[2]);
            radWinkel[i] += d / bauart.rad();
            radAlt[2 * i] = a[0];
            radAlt[2 * i + 1] = a[1];
        }
    }

    /**
     * Die Abbildungen der Knochen des Wagens (je 12 Werte, Spalten einer 3 × 4-Matrix im Raum des Kastens): Kasten,
     * Vorderachse (dreht um den Drehzapfen), Deichsel (dazu gehoben auf die Höhe der Kumte), Räder (drehen um ihre Achse).
     */
    public void abbildungenWagen(double[] aus, int off) {
        double[] I = {1, 0, 0, 0, 1, 0, 0, 0, 1};
        double delta = -Math.IEEEremainder(kursDeichsel - kursKasten, 2 * Math.PI);       // links positiv um z
        double xv = bauart.xVorn(), za = bauart.rad();
        setze(aus, off, KASTEN, I, 0, 0, 0, 0, 0, 0);
        double[] Rz = dreh(0, 0, 1, delta);
        setze(aus, off, VORDERACHSE, Rz, xv, 0, za, xv, 0, za);
        // Deichsel: in Ruhe waagerecht vom Gelenk (xv, 0, zz) nach vorn; gehoben, bis die Spitze die Höhe der Kumte hat
        double zz = bauart.unterkante() - 0.25;
        double[] M = mal(Rz, dreh(0, 1, 0, -(deichselNeigung - nicken)));
        setze(aus, off, DEICHSEL, M, xv, 0, zz, xv, 0, zz);
        for (int i = 0; i < bauart.raeder(); i++) {
            double[] Rs = dreh(0, 1, 0, radWinkel[i]);
            double sp = 0.5 * bauart.spur(), y = i % 2 == 0 ? sp : -sp;
            if (i < 2) {
                // erst um die eigene Achse, dann mit der Vorderachse um den Drehzapfen: p ↦ Rz Rs (p − c0) + Rz (c0 − k) + k
                setze(aus, off, RAD0 + i, mal(Rz, Rs), xv, y, za, xv + Rz[1] * y, Rz[4] * y, za + Rz[7] * y);
            } else {
                double x = bauart.xHinten((i - 2) / 2);
                setze(aus, off, RAD0 + i, Rs, x, y, za, x, y, za);
            }
        }
    }

    /** Knochen b: p ↦ R (p − c0) + c1. */
    private static void setze(double[] aus, int off, int b, double[] R, double c0x, double c0y, double c0z, double c1x, double c1y, double c1z) {
        int a = off + 12 * b;
        for (int col = 0; col < 3; col++) { aus[a + 3 * col] = R[col]; aus[a + 3 * col + 1] = R[3 + col]; aus[a + 3 * col + 2] = R[6 + col]; }
        aus[a + 9] = c1x - (R[0] * c0x + R[1] * c0y + R[2] * c0z);
        aus[a + 10] = c1y - (R[3] * c0x + R[4] * c0y + R[5] * c0z);
        aus[a + 11] = c1z - (R[6] * c0x + R[7] * c0y + R[8] * c0z);
    }

    /**
     * Die Abbildungen der Knochen des Pferds i (Körper, dann Leinen und Stränge; je 12 Werte im Raum seines Körpers):
     * aus muss 12 · (Knochen des Körpers + {@link #EXTRA}) Werte ab off fassen.
     */
    public void abbildungenPferd(int i, double[] aus, int off) {
        Pferd p = pferde[i];
        p.s.abbildungen(aus, off);
        int b0 = k.knochen;
        // Leinen: vom Gebiss zu den Händen des Kutschers
        double[] hand = welt(bauart.haende());
        double[] hk = new double[3];
        p.nachKoerper(hand, hk);
        for (int seite = 0; seite < 2; seite++) {
            double[] a0 = an.gebiss()[seite], a1 = new double[3];
            p.s.haut(k.index("head"), a0[0], a0[1], a0[2], a1);
            strecke(aus, off + 12 * (b0 + seite), a0, Gespannbau.LEINE_LAENGE, a1, new double[] {hk[0], hk[1] + (seite == 0 ? 0.06 : -0.06), hk[2]});
        }
        // Stränge: vom Kumt zum Ortscheit an der Deichsel
        for (int seite = 0; seite < 2; seite++) {
            double[] a0 = an.kumt()[seite], a1 = new double[3];
            p.s.haut(k.index("neck"), a0[0], a0[1], a0[2], a1);
            // Ortscheit: vor dem Drehzapfen, auf der Seite dieses Pferds, innen und außen 0,3 m [G]
            double yp = i == 0 ? NEBEN : -NEBEN, y = yp + (seite == 0 ? 0.3 : -0.3);
            double[] ow = ortscheitWelt(y);
            double[] ok = new double[3];
            p.nachKoerper(ow, ok);
            strecke(aus, off + 12 * (b0 + 2 + seite), a0, Gespannbau.STRANG_LAENGE, a1, ok);
        }
    }

    /** Ein Punkt des Ortscheits (y quer zur Deichsel, vom Drehzapfen aus) in der Welt. */
    double[] ortscheitWelt(double y) {
        double[] m = new double[12 * bauart.knochen()];
        abbildungenWagen(m, 0);
        double x = bauart.xVorn() + bauart.ortscheitX(), z = bauart.unterkante() - 0.15;
        int a = 12 * DEICHSEL;
        double px = m[a] * x + m[a + 3] * y + m[a + 6] * z + m[a + 9], py = m[a + 1] * x + m[a + 4] * y + m[a + 7] * z + m[a + 10], pz = m[a + 2] * x + m[a + 5] * y + m[a + 8] * z + m[a + 11];
        return kastenNachWelt(px, py, pz);
    }

    private double[] welt(double[] kasten) { return kastenNachWelt(kasten[0], kasten[1], kasten[2]); }

    /** Abbildung, die das gerade Stück a0 → a0 + (−l, 0, 0) aus der Ruhe auf a1 → b1 legt (gestreckt längs, quer starr). */
    static void strecke(double[] aus, int a, double[] a0, double l, double[] a1, double[] b1) {
        double dx = b1[0] - a1[0], dy = b1[1] - a1[1], dz = b1[2] - a1[2], L = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double[] R = new double[9];
        Skelett.kuerzeste(new double[] {-1, 0, 0}, new double[] {dx, dy, dz}, R);
        double sx = L / l;
        // M = R · S, S = Streckung längs x
        double[] M = {R[0] * sx, R[1], R[2], R[3] * sx, R[4], R[5], R[6] * sx, R[7], R[8]};
        for (int col = 0; col < 3; col++) { aus[a + 3 * col] = M[col]; aus[a + 3 * col + 1] = M[3 + col]; aus[a + 3 * col + 2] = M[6 + col]; }
        aus[a + 9] = a1[0] - (M[0] * a0[0] + M[1] * a0[1] + M[2] * a0[2]);
        aus[a + 10] = a1[1] - (M[3] * a0[0] + M[4] * a0[1] + M[5] * a0[2]);
        aus[a + 11] = a1[2] - (M[6] * a0[0] + M[7] * a0[1] + M[8] * a0[2]);
    }

    /** Auge im Kutschblick (F290 B: am Bock, ohne Wiegen): Ort in der Welt (x, y, z) und Kurs des Kastens. */
    public double[] kutschblick() {
        double[] a = bauart.beifahrerAuge();
        double fx = Math.sin(kursKasten), fy = Math.cos(kursKasten);
        double mx = 0.5 * (vorn[0] + hinten[0]), my = 0.5 * (vorn[1] + hinten[1]);
        return new double[] {mx + a[0] * fx - a[1] * fy, my + a[0] * fy + a[1] * fx, zKasten + a[2], kursKasten};
    }

    static double[] dreh(double ax, double ay, double az, double w) {
        double[] m = new double[9];
        Skelett.drehung(ax, ay, az, w, m, 0);
        return m;
    }

    static double[] mal(double[] a, double[] b) {
        double[] c = new double[9];
        Skelett.mal(a, 0, b, 0, c, 0);
        return c;
    }
}
