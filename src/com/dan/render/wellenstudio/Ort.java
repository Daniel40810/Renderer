package com.dan.render.wellenstudio;

/**
 * Der Ausschnitt des Studios (Wellenstudio WS1): Gitter des Lösers, Boden, Lage in UTM und Drehung. Seewärts liegt
 * ξ = 0 (dort die Erzeugungszone), der Strand im Osten des Gitters (+ξ, Azimut {@link #azimut}).
 */
public final class Ort {
    public final String name;
    public final int nx, ny;
    public final double dx, dy;
    public final boolean periodischY;
    /** Boden (m NHN), je Zelle j · nx + i. */
    public final float[] z;
    /** UTM 32 der Ecke (ξ = 0, ζ = 0) und Azimut von +ξ (Grad von Nord). */
    public final double ost0, nord0, azimut;
    /** Wasserstand, für den der Ausschnitt gedacht ist (m NHN), und die Lage der Uferlinie bei diesem Stand (ξ, m). */
    public final double wasserstand, ufer;
    /**
     * Wie lange alter Schaum hier hält, als Faktor (seit WS5g): 1 am flachen Strand; am steilen 0,5, der Rückstrom zieht
     * den Schaum ab und die stürzenden Wellen zerschlagen ihn (WS5f: Wellen 3 im Schwall alt 0,8–0,9, vorn ganz weiß) [G].
     */
    public double schaumHalt = 1;
    /**
     * Wo auf der Front die Walze einer brechenden Welle beginnt und wo sie voll ist (Lage 0 Tal, 1 Kamm; seit WS4d, WSF25 A):
     * flacher Strand 0,45–0,7 (WS5g), steiler 0,8–0,95. Am steilen Strand stürzt die Welle; im Augenblick des Brechens ist nur
     * die Lippe weiß, die Front darunter noch grün (Foto Wellen 4). Mit 0,45–0,7 deckte die Walze im Tele die ganze Front
     * (WS4c: Front ΔE 36) [G].
     */
    public double walzeAb = 0.45, walzeVoll = 0.7;
    /**
     * Gesättigte Brandung (seit WS5h): 1 am flachen Strand, wo jede Welle als Schwall über die Bänke läuft (ganze Front weiß);
     * 0 am steilen Strand, dort stürzt jede Welle einzeln, die Front darunter bleibt Wasser (WS5g: Wellen 4 blieb weiß, weil
     * das Kriterium H/d im Flachen vor dem steilen Strand immer greift) [G].
     */
    public double weissBrandung = 1;
    /**
     * Seit WSF26 (Werkbuch Wellenstudio 15/16, WSF43 A): Brechertyp nach Battjes ({@code core.szene.Brecherform.typ}): beim
     * Sturzbrecher eine volle Lippe mit Röhre, beim Schwallbrecher nur eine Krause. Am geraden Strand Schwall, am steilen Sturz
     * (Iribarren rund 0,8); in der Anwendung setzt lauf.Studiofenster ihn aus der Iribarren-Zahl am Ufer.
     */
    public int brecher = com.dan.core.szene.Brecherform.SCHWALL;

    public Ort(String name, int nx, int ny, double dx, double dy, boolean periodischY, float[] z, double ost0, double nord0, double azimut,
               double wasserstand, double ufer) {
        this.name = name;
        this.nx = nx;
        this.ny = ny;
        this.dx = dx;
        this.dy = dy;
        this.periodischY = periodischY;
        this.z = z;
        this.ost0 = ost0;
        this.nord0 = nord0;
        this.azimut = azimut;
        this.wasserstand = wasserstand;
        this.ufer = ufer;
    }

    /** Tiefe am seewärtigen Rand bei Wasserstand s (m). */
    public double tiefeRand(double s) {
        double m = 0;
        for (int j = 0; j < ny; j++) m += Math.max(0, s - z[j * nx]);
        return m / ny;
    }

    /** Boden (m NHN) bei (ξ, ζ), bilinear. */
    public double boden(double xi, double zeta) {
        double fi = xi / dx - 0.5, fj = zeta / dy - 0.5;
        int i = (int) Math.floor(fi), j = (int) Math.floor(fj);
        double tx = fi - i, ty = fj - j;
        return (1 - ty) * ((1 - tx) * zz(i, j) + tx * zz(i + 1, j)) + ty * ((1 - tx) * zz(i, j + 1) + tx * zz(i + 1, j + 1));
    }

    /**
     * Die Uferlinie bei einem Wasserstand (seit WS5a): das letzte ξ von der See her, an dem der Boden längs ζ noch unter dem
     * Wasser liegt (auf 0,1 m genau). Ohne Wasser dort: {@link #ufer}.
     */
    public double uferBei(double wasserstand, double zeta) {
        double lx = nx * dx, letzt = Double.NaN;
        for (double xi = 0.5 * dx; xi < lx; xi += 0.1) {
            if (boden(xi, zeta) < wasserstand) letzt = xi;
            else if (!Double.isNaN(letzt) && xi - letzt > 5) break;                // Priel hinter dem Strand nicht mitzählen
        }
        return Double.isNaN(letzt) ? ufer : letzt;
    }

    private double zz(int i, int j) {
        i = Math.max(0, Math.min(nx - 1, i));
        j = periodischY ? ((j % ny) + ny) % ny : Math.max(0, Math.min(ny - 1, j));
        return z[j * nx + i];
    }

    /**
     * Ein Ausschnitt aus dem Gelände des Gebiets (TrilaWatt 2021, DGM1 2024; {@code daten/gebiet/gelaende}): Gitter nx × ny
     * zu dx um den Punkt (ost, nord), +ξ zum Azimut (zum Ufer), der Punkt bei ξ = 0,7 L_x. In y nicht periodisch (dort ein
     * Schwamm).
     */
    public static Ort ausGelaende(String name, java.io.File gelaende, double ost, double nord, double azimut, int nx, int ny, double dx,
                                  double wasserstand) throws java.io.IOException {
        com.dan.core.gitter.Gelaende.Abfrage q = com.dan.core.gitter.Gelaende.ordner(gelaende).abfrage();
        return ausHoehe(name, (e, n) -> q.hoehe(e, n, dx), ost, nord, azimut, nx, ny, dx, wasserstand, 0.7);
    }

    /** Höhe des Bodens (m NHN) an einem Ort in UTM 32; NaN ohne Wert (seit WH1). */
    @FunctionalInterface
    public interface Hoehe {
        double hoehe(double ost, double nord);
    }

    /** Boden, wo die Höhe keinen Wert hat (m NHN): tiefes Wasser [G]. */
    public static final float OHNE_WERT = -6f;

    /**
     * Seit WH1 (Werkbuch Wellenstudio 12): ein Ausschnitt aus einer beliebigen Höhe, etwa dem Gelände einer Anwendung. Gitter
     * nx × ny zu dx, +ξ zum Azimut (zum Ufer), der Punkt (ost, nord) bei ξ = {@code uferAnteil} · L_x und ζ = L_y / 2. In y
     * nicht periodisch (dort ein Schwamm).
     */
    public static Ort ausHoehe(String name, Hoehe h, double ost, double nord, double azimut, int nx, int ny, double dx, double wasserstand,
                               double uferAnteil) {
        double a = Math.toRadians(azimut), lx = nx * dx, ly = ny * dx, ufer = uferAnteil * lx;
        // Ecke (ξ = 0, ζ = 0): vom Punkt um −ufer längs ex und −L_y/2 längs ey
        double ost0 = ost - ufer * Math.sin(a) + 0.5 * ly * Math.cos(a), nord0 = nord - ufer * Math.cos(a) - 0.5 * ly * Math.sin(a);
        float[] z = new float[nx * ny];
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                double xi = (i + 0.5) * dx, zeta = (j + 0.5) * dx;
                double e = ost0 + xi * Math.sin(a) - zeta * Math.cos(a), n = nord0 + xi * Math.cos(a) + zeta * Math.sin(a);
                double v = h.hoehe(e, n);
                z[j * nx + i] = Double.isNaN(v) ? OHNE_WERT : (float) v;
            }
        return new Ort(name, nx, ny, dx, dx, false, z, ost0, nord0, azimut, wasserstand, ufer);
    }

    /** Ost und Nord (UTM) zum Ort (ξ, ζ) im Gitter (seit WH1). */
    public double[] welt(double xi, double zeta) {
        double a = Math.toRadians(azimut);
        return new double[] {ost0 + xi * Math.sin(a) - zeta * Math.cos(a), nord0 + xi * Math.cos(a) + zeta * Math.sin(a)};
    }

    /** Größte Wassertiefe im Gitter bei Wasserstand s (m; seit WH1, für den Zeitschritt des Lösers). */
    public double tiefeMax(double s) {
        double m = 0;
        for (float v : z) m = Math.max(m, s - v);
        return m;
    }

    /**
     * Ein gerader Sandstrand der Nordsee mit zwei Sandbänken (wie vor Amrum und auf den Außensänden): Dean-Profil
     * h = A x^(2/3) (A = 0,1 m^(1/3), feiner Sand) bis {@code tiefe}, Riffe bei 90 m und 220 m vor der Linie, zur See hin
     * etwas unregelmäßig längs der Küste (Rinnen), der trockene Strand 1 : 40, dahinter flach [G].
     *
     * @param nx, ny Zellen; dx Zellgröße (m); wasserstand der Ruhewasserspiegel, für den die Uferlinie bei ξ = ufer liegt
     */
    public static Ort gerade(int nx, int ny, double dx, double wasserstand, double tiefe, double ost0, double nord0, double azimut) {
        float[] z = new float[nx * ny];
        double lx = nx * dx, ly = ny * dx, ufer = 0.70 * lx;
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                double x = (i + 0.5) * dx, y = (j + 0.5) * dx, a = ufer - x;     // a: Abstand seewärts der Linie
                double zz;
                if (a > 0) {
                    // seit WS2b näher am Ufer: Riff 1 bei 55 m (Kamm rund 0,8 m tief), Riff 2 bei 150 m (rund 2,4 m), dazwischen
                    // Rinnen; Riff 1 längs der Küste mit Durchlässen (Rippströme) [G]
                    double h = Math.min(tiefe, 0.10 * Math.pow(a, 2.0 / 3.0) + 0.006 * a);
                    double r1 = 0.95 * (1 + 0.3 * Math.sin(2 * Math.PI * y / ly * 2 + 0.7)) * Math.exp(-Math.pow((a - 55 - 6 * Math.sin(2 * Math.PI * y / ly)) / 14, 2));
                    double r2 = 1.25 * Math.exp(-Math.pow((a - 150) / 28, 2));
                    h = Math.max(0.2, h - r1 - r2);
                    zz = wasserstand - h;
                } else {
                    double b = -a;
                    zz = wasserstand + b / 35.0 - 0.15 * Math.exp(-Math.pow((b - 22) / 6, 2)) + Math.max(0, b - 80) / 10.0;   // Strand, Priel, Dünenfuß
                }
                z[j * nx + i] = (float) zz;
            }
        return new Ort("Gerader Strand", nx, ny, dx, dx, true, z, ost0, nord0, azimut, wasserstand, ufer);
    }

    /**
     * Ein steiler Strand ohne Sandbänke (seit WS5c, B26): Die Welle bricht dicht am Ufer als Shorebreak, wie auf den Fotos
     * Wellen 3, 4 und 5 (Brecher 10–20 m vor der Kamera). Vorstrand 1 : 10 bis 2,5 m Tiefe (25 m), dann 1 : 40 bis
     * {@code tiefe}; die Uferlinie schwingt längs der Küste um ± 3 m (Strandhörner), der trockene Strand 1 : 15 bis zur Berme
     * (25 m), dahinter flach. Mit Hs 1,5 m bricht es in rund 2 m Tiefe, 20 m vor der Linie; Iribarren rund 0,8, also
     * stürzend [G].
     */
    public static Ort steil(int nx, int ny, double dx, double wasserstand, double tiefe, double ost0, double nord0, double azimut) {
        float[] z = new float[nx * ny];
        double lx = nx * dx, ly = ny * dx, ufer = 0.70 * lx;
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                double x = (i + 0.5) * dx, y = (j + 0.5) * dx;
                double a = ufer + 3 * Math.sin(2 * Math.PI * y / ly * 4 + 0.4) - x;     // seewärts der Linie
                double zz;
                if (a > 0) zz = wasserstand - Math.min(tiefe, a <= 25 ? 0.10 * a : 2.5 + (a - 25) / 40.0);
                else {
                    double b = -a;
                    zz = wasserstand + (b <= 25 ? b / 15.0 : 25 / 15.0 + (b - 25) / 60.0);
                }
                z[j * nx + i] = (float) zz;
            }
        Ort o = new Ort("Steiler Strand", nx, ny, dx, dx, true, z, ost0, nord0, azimut, wasserstand, ufer);
        o.schaumHalt = 0.5;
        o.weissBrandung = 0;
        o.walzeAb = 0.8;
        o.walzeVoll = 0.95;
        o.brecher = com.dan.core.szene.Brecherform.STURZ;                  // seit WSF26
        return o;
    }
}
