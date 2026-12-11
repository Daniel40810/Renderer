package com.dan.physics.kliff;

import com.dan.physics.kliff.bruch.Fracture;
import com.dan.physics.kliff.bruch.Material;
import com.dan.physics.kliff.bruch.Piece;
import com.dan.physics.kliff.bruch.Poly;
import com.dan.physics.kliff.bruch.Shape;
import com.dan.physics.kliff.bruch.Solid;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Der Abbruch des Kliffs (seit Sylt 2 U8a, Werkbuch 2 Abschnitt 9 U8; Kern aus Sylt v1.0 {@code sylt.scene.Kliffabbruch},
 * Phase 12, ohne Bild, Klang und Faden): die Brandung schlägt bei Sturmflut die Hohlkehle, {@code fracture} bricht das
 * Kliff darüber, die Stücke fallen auf den Strand und zerfallen zum Sturzkegel, die nächste Flut trägt ihn ab, die Kante
 * liegt danach weiter landwärts.
 * <ol>
 * <li><b>Hohlkehle je Zeile der Kante</b> (1 m): erreichen Pegel und Auflauf (R2 %, {@link Auflauf}) den Fuß, frisst die
 * Brandung die Kehle mit K·a^1,5 m/h (a = Höhe des Auflaufs über dem Fuß, K = {@link #K_KEHLE} [G]); im Kaolinsand
 * schneller ({@link #SAND}), hinter einem Sturzkegel langsamer. Die Kehle liegt je Zeile vom Fuß an {@link #KEHLE_HOCH} m
 * hoch, als halbe Ellipse.</li>
 * <li><b>Abbruch nach der Physik:</b> erreicht die Kehle irgendwo {@link #AUSLOESEN} der kritischen Tiefe des Überhangs
 * L_c = √(f_t·h / 3ρg), wird dort ein Stück Kliff ({@link #LAENGE} m längs, vom Fuß bis {@link #LAND} m hinter die Kante)
 * als Körper aus Geschiebelehm über Kaolinsand in Zellen zerlegt, mit der Kehle ausgespült und der Spannung überlassen.
 * Bricht er, fallen die Stücke; ohne Bruch wird dort erst 1 m tiefer wieder gerechnet.</li>
 * <li><b>Gelände:</b> wo Zellen fehlen, sinkt die Oberfläche auf den verbliebenen Körper ({@link #weg}); was zerfällt
 * und was am Ende liegt, wird Kegel (Böschung 34°, Auflockerung des Stoffs) auf dem Strand ({@link #aenderung}). Die
 * nächste Flut trägt Kegel ab, die sie erreicht, nie unter den Bestand.</li>
 * <li><b>Sandbilanz:</b> Kliff vorher = steht + Blöcke + zerfallen + ausgespült (aus {@code fracture}); Kegel =
 * (Blöcke + zerfallen) · Auflockerung; dazu Abtrag und die Kehle ohne Abbruch.</li>
 * </ol>
 * Anders als v1.0 (F74): Ein Stück wird in einem Zug gerechnet ({@link #rechneStueck}), im Nachlauf über ein Archiv, und
 * kann dabei aufgezeichnet werden ({@link Aufnahme}); die App spielt ab.
 */
public final class Kliffabbruch {
    public static final String VERSION = "0.1";

    /** Kehle: m/h je m^1,5 Auflauf über dem Fuß [G: Xaver mit 1,2 m Auflauf rund 0,5 m/h], Faktor im Kaolinsand. */
    public static final double K_KEHLE = 0.38, SAND = 1.6;
    /** Höhe der Kehle über dem Fuß (m). */
    public static final double KEHLE_HOCH = 2.6;
    /** Ein Abbruch wird gerechnet ab diesem Anteil der kritischen Tiefe des Überhangs. */
    public static final double AUSLOESEN = 0.6;
    /** Stück Kliff, das gerechnet wird: Länge längs (m), Tiefe hinter der Kante (m), Zellen auf „Mittel“. */
    public static final double LAENGE = 30, LAND = 8;
    public static final int ZELLEN = 1200;
    /** Dicke des gerechneten Körpers am Hang (m) [G, wie v1.0]. */
    public static final double TIEFE = 10;
    /** So weit über dem Auflauf ist die Wand bei Sturm noch durchnässt (m) [G]; Sättigung [G]. */
    public static final double GISCHT = 2, NASS = 0.85;
    /** Abtrag der Kegel in der Flut: m/h je m Auflauf über ihnen [G]. */
    public static final double ABTRAG = 0.5;
    /** Böschung der Kegel (Schüttwinkel 34°). */
    public static final double BOESCHUNG = Math.tan(Math.toRadians(34));
    /**
     * Seit U8c: kleinster Halbmesser eines Kegels (m) [G]. Ein Kubikmeter lag vorher als spitzer Kegel von 1,1 m Halbmesser
     * und 0,8 m Höhe; viele davon standen am Fuß wie Zähne (Bild U8h). Mit 3 m und weichem Rand (Kosinus) eine Schürze.
     */
    public static final double KEGEL_R_MIN = 3.0;
    /** Seit U8c: Streckung des Kegels längs der Kante [G]; der Schutt fließt am Fuß entlang auseinander. */
    public static final double KEGEL_LAENGS = 2.5;
    /** Physik: Schritt (s), Ruhe nach einem Bruch (s), längste Rechnung ohne Bruch (s), längste überhaupt (s). */
    public static final double DT = 1.0 / 120, RUHE = 8, OHNE_BRUCH = 20, LAENGSTENS = 90;
    /** Wand, die gerechnet wird (m) [G, wie v1.0]. */
    public static final double WAND_MIN = 6;

    /** Der Lehm des Kliffs im großen Körper [G, wie v1.0]: c' 30 kPa, φ 32°, Zug 10 kPa. */
    public static Material lehm() {
        Material m = Material.geschiebelehm().mohrCoulomb(LEHM_C, 32, LEHM_ZUG);
        m.suction = Math.min(m.suction, LEHM_C / 4);
        return m;
    }
    public static final double LEHM_C = 3.0e4, LEHM_ZUG = 1.0e4;
    /** Auslastung, auf die {@code Solid.stabilize} den Bestand hebt. */
    public static final double BESTAND = 0.5;

    /** Das gemessene Gelände im örtlichen Raum (m NHN; NaN: keins). */
    @FunctionalInterface public interface Hoehe { double roh(double x, double z); }

    public final Hoehe gelaende;
    public final Kante kante;
    /** Was sich an der Oberfläche geändert hat (Abbruch, Kegel, Abtrag) und was davon das Kliff ist (≤ 0, ohne Kegel). */
    public final Aenderung aenderung, weg;
    /** Tiefe der Kehle je Zeile (m). */
    public final double[] kehle;
    private final double[] geprueft;
    /** Kante je Zeile (Ost, m) heute und am Anfang. */
    public final double[] kanteJetzt, kanteAnfang;
    /** Sedimente (m³): Kehle ohne Abbruch (fest), Abtrag (locker), Kegel (locker). */
    public double vKehle, vAbtrag, vKegel;
    /** Wo Kliff fehlt, sank das Gelände um so viel (m³). */
    public double vAbgesenkt;
    /** Bilanz aller Stücke (m³ fest): Kliff vorher, steht, Blöcke, zerfallen, ausgespült. */
    public double vKliff0, vSteht, vBloecke, vZerfallen, vAusgespuelt;
    public int abbrueche, gerechnet;
    public String meldung = "";
    public Fracture.Quality qualitaet = Fracture.Quality.MEDIUM;
    /** Aufzeichnung der Stücke (null: keine). */
    public Aufnahme aufnahme;

    private final Set<Integer> kegelZellen = new LinkedHashSet<>();
    private double pegelJetzt;

    /** Ein gebrochenes oder gehaltenes Stück für die Chronik. */
    public record Ergebnis(int nummer, double t, double nord, double nordVon, double nordBis, boolean gebrochen, double volumen,
                           double bloecke, double zerfallen, double ausgespuelt, double kegel, double kehle, double lc, double pegel,
                           double auflauf, double rueckgang, double dauer, int stuecke, int[] rechteck) {
        public double laenge() { return Math.abs(nordVon - nordBis); }
    }
    public final List<Ergebnis> ergebnisse = new ArrayList<>();

    public Kliffabbruch(Hoehe gelaende, Kante k) {
        this.gelaende = gelaende;
        kante = k;
        kehle = new double[k.n];
        geprueft = new double[k.n];
        kanteJetzt = k.kanteE.clone();
        kanteAnfang = k.kanteE.clone();
        double xa = Double.MAX_VALUE, xb = -Double.MAX_VALUE, za = Double.MAX_VALUE, zb = -Double.MAX_VALUE;
        for (int i = 0; i < k.n; i++) {
            xa = Math.min(xa, Math.min(k.fussX(i), k.kanteX(i)));
            xb = Math.max(xb, Math.max(k.fussX(i), k.kanteX(i)));
            za = Math.min(za, k.z(i));
            zb = Math.max(zb, k.z(i));
        }
        double ax = Math.floor(xa - 90), az = Math.floor(za - 40);
        aenderung = new Aenderung(ax, az, 1, (int) Math.ceil(xb + LAND + 30 - ax), (int) Math.ceil(zb + 40 - az));
        weg = new Aenderung(ax, az, 1, aenderung.nx, aenderung.nz);
    }

    /** Gelände heute: gemessen plus Änderung. */
    public double hoehe(double x, double z) { return gelaende.roh(x, z) + aenderung.delta(x, z); }

    /** Das Gelände ohne Sturzkegel: gemessen, abzüglich dessen, was abgebrochen ist. */
    public double bestand(double x, double z) { return gelaende.roh(x, z) + weg.delta(x, z); }

    /** Lose Sedimente über dem Bestand (m). */
    public double kegelHoehe(double x, double z) { return Math.max(0, aenderung.delta(x, z) - weg.delta(x, z)); }

    /** Oberfläche des Kaolinsands (m NHN) am Nordwert [G, wie v1.0]: im Süden +7 m, nach Norden darunter. */
    public static double kaolinOben(double nord) {
        double t = Math.max(0, Math.min(1, (nord - 6_088_700) / 1_000.0));
        return 7 - 10 * t;
    }

    double kaolinObenZ(double z) { return kaolinOben(kante.nordAus(z)); }

    /** Flugsand oben auf dem Kliff (m) [G, wie v1.0]. */
    double flugsand(double z) {
        int r = kante.row(z);
        double hk = r < 0 ? 15 : kante.hKante[r];
        return 1 + 3 * glatt(22, 10, hk);
    }

    static double glatt(double a, double b, double x) {
        double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /** Kritische Tiefe der Kehle (m) an der Zeile r: L_c = √(f_t·h / 3ρg), h = Kliff über der Kehle. */
    public double lc(int r) {
        Material m = lehm();
        double h = Math.max(2, Math.min(TIEFE + 4, kante.hKante[r] - kante.hFuss[r] - KEHLE_HOCH));
        return Math.sqrt(m.tensile * h / (3 * m.density * 9.81));
    }

    /** Wie hoch der Auflauf über den Fuß der Zeile r reicht (m; ≤ 0: die See erreicht ihn nicht). */
    public double reichweite(int r, double pegel, double r2) {
        double x = kante.fussX(r) - 1.5, z = kante.z(r);
        double fuss = Math.max(kante.hFuss[r], hoehe(x, z));   // ein Sturzkegel hebt den Fuß
        return pegel + r2 - fuss;
    }

    /**
     * Ein Schritt in Modellzeit t (s) über dh Stunden mit dem Pegel und dem Auflauf je Zeile: die Kehle wächst, wo der
     * Auflauf den Fuß erreicht; die Kegel werden abgetragen; wird eine Kehle kritisch, wird dort ein Stück gerechnet
     * (höchstens eins je Schritt). Gibt das Ergebnis des Stücks zurück oder null.
     */
    public Ergebnis schritt(double t, double dh, double pegel, double[] r2) {
        pegelJetzt = pegel;
        if (dh <= 0) return null;
        dh = Math.min(dh, 2);
        int best = -1;
        double bestQ = 0;
        for (int r = 0; r < kante.n; r++) {
            if (kante.wand[r] < WAND_MIN) continue;
            double a = reichweite(r, pegel, r2[r]);
            if (a > 0) {
                double sand = kaolinOben(kante.nord[r]) > kante.hFuss[r] + 1 ? SAND : 1;
                double schutz = 1 / (1 + 2 * kegelHoehe(kante.fussX(r) - 1.5, kante.z(r)));
                double d = K_KEHLE * Math.pow(a, 1.5) * sand * schutz * dh;
                double alt = kehle[r];
                kehle[r] = Math.min(6, kehle[r] + d);
                vKehle += (kehle[r] - alt) * KEHLE_HOCH * Math.PI / 4;   // halbe Ellipse je m Länge
            }
            double q = kehle[r] / lc(r);
            if (q > bestQ && kehle[r] >= geprueft[r] + 1) { bestQ = q; best = r; }
        }
        abtrag(dh, pegel, r2);
        if (best >= 0 && bestQ >= AUSLOESEN) return rechneStueck(t, best, r2[best]);
        return null;
    }

    /** Abtrag der Kegel, die der Auflauf erreicht (nie unter den Bestand). */
    void abtrag(double dh, double pegel, double[] r2) {
        if (kegelZellen.isEmpty()) return;
        List<Integer> leer = new ArrayList<>();
        for (int k : kegelZellen) {
            int i = k % aenderung.nx, j = k / aenderung.nx;
            double plus = aenderung.at(i, j) - weg.at(i, j);
            if (plus <= 0) { leer.add(k); continue; }
            double x = aenderung.cx(i), z = aenderung.cz(j);
            int r = kante.rowNear(z, 60);
            double wasser = pegel + (r < 0 ? 0 : r2[r]);
            double h = gelaende.roh(x, z) + aenderung.at(i, j);
            double a = wasser - h;
            if (a <= 0) continue;
            double w = Math.min(plus, ABTRAG * a * dh);
            vAbtrag += -aenderung.add(i, j, -w);
            if (plus - w <= 1e-4) leer.add(k);
        }
        kegelZellen.removeAll(leer);
    }

    /** Einen Kegel aus losem Sediment (m³) um (x, z) aufschütten (Böschung 34°); gibt das aufgeschüttete Volumen zurück. */
    double kegel(double x, double z, double locker) {
        if (locker <= 0) return 0;
        double r = Math.cbrt(3 * locker / (Math.PI * BOESCHUNG));
        r = Math.max(r, KEGEL_R_MIN);
        double rz = KEGEL_LAENGS * r;                                   // seit U8c: längs der Kante gestreckt, eine Schürze
        int ri = (int) Math.ceil(rz) + 1;
        int ci = aenderung.i(x), cj = aenderung.j(z);
        double sum = 0;
        double[] w = new double[(2 * ri + 1) * (2 * ri + 1)];
        for (int dj = -ri; dj <= ri; dj++)
            for (int di = -ri; di <= ri; di++) {
                int i = ci + di, j = cj + dj;
                if (i < 0 || j < 0 || i >= aenderung.nx || j >= aenderung.nz) continue;
                double dd = r * Math.hypot((aenderung.cx(i) - x) / r, (aenderung.cz(j) - z) / rz);
                double v = dd >= r ? 0 : 0.5 * (1 + Math.cos(Math.PI * dd / r));   // seit U8c: weich statt spitz
                w[(dj + ri) * (2 * ri + 1) + di + ri] = v;
                sum += v;
            }
        if (sum <= 0) return 0;
        double gesamt = 0;
        for (int dj = -ri; dj <= ri; dj++)
            for (int di = -ri; di <= ri; di++) {
                double v = w[(dj + ri) * (2 * ri + 1) + di + ri];
                if (v <= 0) continue;
                int i = ci + di, j = cj + dj;
                gesamt += aenderung.add(i, j, locker * v / sum / (aenderung.cell * aenderung.cell));
                kegelZellen.add(j * aenderung.nx + i);
            }
        return gesamt;
    }

    // ------------------------------------------------------------------ ein Stück

    /** Ein Stück Kliff, das gerechnet wird. */
    final class Schnitt {
        final int r0, r1, mitte;
        final double x0, z0, x1, z1, yBase;
        final Fracture welt;
        final Solid solid;
        final double volumen0;
        final double[] fuss, kant, kehleImKoerper, wandX;
        final boolean[] verarbeitet;
        final double kegel0;
        double ruhig, alter, nassBis = -99;
        boolean gebrochen;
        int version = -1;

        Schnitt(int mitte, int r0, int r1, double wasser) {
            this.mitte = mitte;
            this.r0 = r0;
            this.r1 = r1;
            int n = r1 - r0 + 1;
            fuss = new double[n];
            kant = new double[n];
            double xa = Double.MAX_VALUE, xb = -Double.MAX_VALUE, hb = Double.MAX_VALUE;
            for (int r = r0; r <= r1; r++) {
                fuss[r - r0] = Math.min(kante.fussX(r), kante.kanteX(r));
                double ks = 0;
                int nk = 0;
                for (int q = Math.max(r0, r - 6); q <= Math.min(r1, r + 6); q++) { ks += Math.max(kante.fussX(q), kante.kanteX(q)); nk++; }
                kant[r - r0] = ks / nk;
                xa = Math.min(xa, fuss[r - r0]);
                xb = Math.max(xb, kant[r - r0]);
                hb = Math.min(hb, kante.hFuss[r]);
            }
            x0 = Math.floor(xa - 1);
            x1 = Math.ceil(xb + LAND);
            double za = kante.z(r0), zb = kante.z(r1);
            z0 = Math.min(za, zb);
            z1 = Math.max(za, zb);
            yBase = hb - 0.4;
            welt = Fracture.geschiebelehm();
            welt.material = lehm();
            welt.seed = 2013 + mitte;
            welt.quality = qualitaet;
            welt.asyncSolve = false;
            welt.maxPieces = 400;
            welt.ground = (x, z) -> innen(x, z) ? yBase : hoehe(x, z);
            welt.water = (x, z, t) -> pegelJetzt;
            double kaolinFaktor = 0.8;
            Shape form = Shape.field(x0, z0, x1, z1, this::oben, this::unten, this::innen);
            Solid s = welt.prepare(form, welt.cellsFor(ZELLEN),
                    (x, y, z) -> 0.15 + 0.85 * glatt(fussAn(z) + 25, fussAn(z) + 3, x),
                    (x, y, z) -> y < kaolinObenZ(z) ? kaolinFaktor : y > gelaende.roh(x, z) - flugsand(z) ? 0.35 : 1);
            welt.add(s);
            s.anchor(f -> f.ny < -0.2, 3);
            s.support(c -> c[0] > kantAn(c[2]) + LAND - 3 || c[2] < z0 + 2.5 || c[2] > z1 - 2.5);
            solid = s;
            s.stabilize(BESTAND);
            double v = 0;
            for (int i = 0; i < s.cells(); i++) v += s.volume(i);
            volumen0 = v;
            verarbeitet = new boolean[s.cells()];
            kehleImKoerper = new double[n];
            wandX = new double[n];
            for (int r = r0; r <= r1; r++) {
                double z = kante.z(r), y = kante.hFuss[r] + KEHLE_HOCH / 2, x = fuss[r - r0] - 2;
                while (x < kant[r - r0] && oben(x, z) < y) x += 0.25;
                wandX[r - r0] = x;
            }
            kegel0 = vKegel;
            welt.onDisintegrate = (vol, x, y, z, rad, id) -> {
                if (id < 0) return;   // die Kehle im Körper zählt schon als ausgespült
                vKegel += kegel(x, z, vol * welt.material.bulking);
                if (aufnahme != null) aufnahme.zerfall(welt.time(), id, x, y, z, vol);
            };
            welt.onBreak = (id, vol, m) -> {
                if (vol > 1 && !gebrochen) gebrochen = true;
            };
            kehleAuf();
            naesse(wasser);
        }

        /** Nässe (wie v1.0): bei Sturmflut sind Fuß und Wand bis über den Auflauf durchnässt; nur steigend. */
        void naesse(double wasser) {
            if (wasser < nassBis + 0.2) return;
            nassBis = wasser;
            double bis = wasser + GISCHT;
            solid.soak((x, y, z) -> y < bis && x - wandX[zeile(z)] < 10 ? NASS : Double.NaN);
        }

        double unten(double x, double z) { return Math.max(yBase, oben(x, z) - TIEFE); }

        /** Oberseite: der Bestand über 3 m gemittelt (am rauen DGM1 gäbe es schiefe Splitter). */
        double oben(double x, double z) {
            double s = 0;
            for (int dj = -1; dj <= 1; dj++) for (int di = -1; di <= 1; di++) s += bestand(x + 1.5 * di, z + 1.5 * dj);
            return s / 9;
        }

        boolean innen(double x, double z) {
            if (z < z0 || z > z1 || x > x1) return false;
            return x >= fussAn(z) - 0.5 && x <= kantAn(z) + LAND;
        }

        int zeile(double z) {
            int r = kante.row(z);
            if (r < r0 || r > r1) r = z < (z0 + z1) / 2 ? (kante.z(r0) < kante.z(r1) ? r0 : r1) : (kante.z(r0) < kante.z(r1) ? r1 : r0);
            return Math.max(0, Math.min(fuss.length - 1, r - r0));
        }

        double fussAn(double z) { return fuss[zeile(z)]; }

        double kantAn(double z) { return kant[zeile(z)]; }

        /** Die Kehle der Zeilen in den Körper übertragen (ausspülen). */
        void kehleAuf() {
            for (int r = r0; r <= r1; r++) kehleImKoerper[r - r0] = kehle[r];
            Solid s = solid;
            s.erode(i -> {
                double[] c = s.center(i);
                int r = kante.row(c[2]);
                if (r < r0 || r > r1) return false;
                double tiefe = kehle[r], q = (c[1] - (kante.hFuss[r] + KEHLE_HOCH / 2)) / (KEHLE_HOCH / 2);
                if (Math.abs(q) >= 1 || tiefe <= 0) return false;
                return c[0] - wandX[r - r0] < tiefe * Math.sqrt(1 - q * q);
            });
        }

        /** Gelände nachführen: wo Zellen fehlen, sinkt die Oberfläche auf den verbliebenen Körper (oder den Grund). */
        void gelaende() {
            Solid s = solid;
            int v = s.version();
            if (v == version) return;
            version = v;
            List<Integer> neu = new ArrayList<>();
            for (int i = 0; i < s.cells(); i++) if (!s.attached(i) && !verarbeitet[i]) { verarbeitet[i] = true; neu.add(i); }
            if (neu.isEmpty()) return;
            Set<Long> saeulen = new java.util.HashSet<>();
            for (int i : neu) {
                double[] b = bbox(s.cell(i));
                for (int j = aenderung.j(b[2]); j <= aenderung.j(b[3]); j++)
                    for (int ii = aenderung.i(b[0]); ii <= aenderung.i(b[1]); ii++) {
                        double x = aenderung.cx(ii), z = aenderung.cz(j);
                        if (!innen(x, z)) continue;
                        if (!Double.isNaN(oberkante(s.cell(i), x, z))) saeulen.add(((long) j << 32) | (ii & 0xffffffffL));
                    }
            }
            List<Integer> stehen = new ArrayList<>();
            for (int i = 0; i < s.cells(); i++) if (s.attached(i)) stehen.add(i);
            double[][] boxes = new double[s.cells()][];
            for (int i : stehen) boxes[i] = bbox(s.cell(i));
            for (long key : saeulen) {
                int j = (int) (key >> 32), ii = (int) key;
                double x = aenderung.cx(ii), z = aenderung.cz(j), top = Double.NaN;
                for (int i : stehen) {
                    double[] b = boxes[i];
                    if (x < b[0] || x > b[1] || z < b[2] || z > b[3]) continue;
                    double t = oberkante(s.cell(i), x, z);
                    if (!Double.isNaN(t) && (Double.isNaN(top) || t > top)) top = t;
                }
                double b0 = gelaende.roh(x, z) + weg.at(ii, j);
                double ziel = Double.isNaN(top) ? yBase : Math.min(top, b0);
                if (ziel < b0 - 0.01) {
                    vAbgesenkt -= aenderung.add(ii, j, ziel - b0);
                    weg.add(ii, j, ziel - b0);
                }
            }
        }
    }

    /**
     * Ein Stück um die Zeile r in einem Zug rechnen (bis {@link #RUHE} s Ruhe nach dem Bruch, ohne Bruch {@link #OHNE_BRUCH}
     * s, höchstens {@link #LAENGSTENS} s); t: Modellzeit des Beginns (s). Gibt das Ergebnis zurück (null: zu kurz).
     */
    public Ergebnis rechneStueck(double t, int r, double r2) {
        int half = (int) Math.round(LAENGE / 2);
        int r0 = r, r1 = r;
        while (r0 > 0 && r - r0 < half && Math.abs(kante.nord[r0 - 1] - kante.nord[r0]) < 3 && kante.wand[r0 - 1] >= 4) r0--;
        while (r1 < kante.n - 1 && r1 - r < half && Math.abs(kante.nord[r1 + 1] - kante.nord[r1]) < 3 && kante.wand[r1 + 1] >= 4) r1++;
        if (r1 - r0 < 10) { kehle[r] = Math.min(kehle[r], 0.5 * lc(r)); return null; }   // zu kurz: hier nicht rechnen
        Schnitt s = new Schnitt(r, r0, r1, pegelJetzt + r2);
        gerechnet++;
        vKliff0 += s.volumen0;
        if (aufnahme != null) aufnahme.beginne(gerechnet, t, s.solid, this::materialBei);
        while (true) {
            s.welt.step(DT);
            s.alter += DT;
            s.gelaende();
            if (aufnahme != null) aufnahme.schritt(s.welt);
            boolean ruhe = s.welt.awakeCount() == 0 && !s.solid.cracking();
            s.ruhig = ruhe ? s.ruhig + DT : 0;
            if ((s.gebrochen && s.ruhig > RUHE) || (!s.gebrochen && s.alter > OHNE_BRUCH) || s.alter > LAENGSTENS) break;
        }
        return beende(s, t, r2);
    }

    /** Werkstoff einer Zelle nach ihrer Höhe: 0 Lehm, 1 Kaolinsand, 2 Flugsand. */
    int materialBei(double x, double y, double z) {
        return y < kaolinObenZ(z) ? 1 : y > gelaende.roh(x, z) - flugsand(z) ? 2 : 0;
    }

    /** Ein Stück abschließen: liegende Stücke werden Kegel, die Bilanz, die neue Kante. */
    Ergebnis beende(Schnitt s, double t, double r2) {
        double bloecke = 0;
        int stuecke = 0;
        for (Piece p : s.welt.pieces()) {
            bloecke += p.volume();
            stuecke++;
            double[] q = p.position();
            vKegel += kegel(q[0], q[2], p.volume() * s.welt.material.bulking);
        }
        double steht = 0;
        for (int i = 0; i < s.solid.cells(); i++) if (s.solid.attached(i)) steht += s.solid.volume(i);
        vSteht += steht;
        vBloecke += bloecke;
        vZerfallen += s.welt.disintegratedVolume();
        vAusgespuelt += s.welt.erodedVolume();
        double kehleMax = 0;
        for (int r = s.r0; r <= s.r1; r++) kehleMax = Math.max(kehleMax, kehle[r]);
        double rueck = 0;
        if (s.gebrochen) {
            abbrueche++;
            for (int r = s.r0; r <= s.r1; r++) {
                double z = kante.z(r), xa = s.kant[r - s.r0] + LAND - 2, xb = s.fuss[r - s.r0] - 2;
                double vor = kantenSuche(gelaende::roh, xa, xb, z), nach = kantenSuche(this::hoehe, xa, xb, z);
                if (!Double.isNaN(vor) && !Double.isNaN(nach) && nach > vor + 0.5) {
                    kanteJetzt[r] = kanteAnfang[r] + (nach - vor);
                    rueck = Math.max(rueck, nach - vor);
                }
                kehle[r] = 0;
                geprueft[r] = 0;
            }
        } else for (int r = s.r0; r <= s.r1; r++) geprueft[r] = kehle[r];
        double vol = s.volumen0 - steht - s.welt.erodedVolume();
        // das Rechteck des Stücks im Raster (Körper und Kegel davor): {i0, j0, i1, j1}
        int[] rechteck = {Math.max(0, aenderung.i(s.x0 - 40)), Math.max(0, aenderung.j(s.z0 - 10)),
                Math.min(aenderung.nx - 1, aenderung.i(s.x1)), Math.min(aenderung.nz - 1, aenderung.j(s.z1 + 10))};
        Ergebnis e = new Ergebnis(gerechnet, t, kante.nord[s.mitte], kante.nord[s.r0], kante.nord[s.r1], s.gebrochen, s.gebrochen ? vol : 0,
                bloecke, s.welt.disintegratedVolume(), s.welt.erodedVolume(), vKegel - s.kegel0, kehleMax, lc(s.mitte), pegelJetzt, r2, rueck,
                s.alter, stuecke, rechteck);
        ergebnisse.add(e);
        if (aufnahme != null) aufnahme.ende(s.welt.time(), s.welt.pieces());
        meldung = String.format(Locale.GERMAN, "Stück %d bei N %,.0f: %s, Kante bis %.1f m zurück", gerechnet, kante.nord[s.mitte],
                s.gebrochen ? String.format(Locale.GERMAN, "%.0f m³ gebrochen, %d Stücke", vol, stuecke) : "hält", rueck);
        return e;
    }

    /** Kante auf der Zeile z: von xa seewärts bis xb die erste Stelle 1,5 m unter der höchsten Stelle dahinter (NaN: keine). */
    static double kantenSuche(Hoehe h, double xa, double xb, double z) {
        double top = h.roh(xa, z);
        for (double x = xa; x > xb; x -= 0.25) {
            double y = h.roh(x, z);
            if (y < top - 1.5) return x + 0.25;
            top = Math.max(top, y);
        }
        return Double.NaN;
    }

    public double tiefsteKehle() { double m = 0; for (double k : kehle) m = Math.max(m, k); return m; }

    /** {Kliff vorher, steht, Blöcke, zerfallen, ausgespült}. */
    public double[] bilanz() { return new double[]{vKliff0, vSteht, vBloecke, vZerfallen, vAusgespuelt}; }

    /** Größter relativer Fehler der Bilanz Kliff vorher = steht + Blöcke + zerfallen + ausgespült (0 ohne Stück). */
    public double bilanzFehler() {
        if (vKliff0 <= 0) return 0;
        return Math.abs(vKliff0 - vSteht - vBloecke - vZerfallen - vAusgespuelt) / vKliff0;
    }

    /** {x0, x1, z0, z1} einer Zelle. */
    static double[] bbox(Poly c) {
        double[] v = c.vertices();
        double xa = Double.MAX_VALUE, xb = -Double.MAX_VALUE, za = Double.MAX_VALUE, zb = -Double.MAX_VALUE;
        for (int k = 0; k + 2 < v.length; k += 3) {
            xa = Math.min(xa, v[k]); xb = Math.max(xb, v[k]);
            za = Math.min(za, v[k + 2]); zb = Math.max(zb, v[k + 2]);
        }
        return new double[]{xa, xb, za, zb};
    }

    /** Oberkante der konvexen Zelle über (x, z) (NaN: die Senkrechte trifft sie nicht). */
    static double oberkante(Poly c, double x, double z) {
        double lo = -Double.MAX_VALUE, hi = Double.MAX_VALUE;
        for (Poly.Face f : c.faces) {
            double rest = f.d - f.nx * x - f.nz * z;
            if (Math.abs(f.ny) < 1e-9) { if (rest < 0) return Double.NaN; continue; }
            double y = rest / f.ny;
            if (f.ny > 0) hi = Math.min(hi, y); else lo = Math.max(lo, y);
        }
        return lo <= hi && hi < Double.MAX_VALUE ? hi : Double.NaN;
    }

    /** „Kliff: Kehle bis 1,8 m · 2 Abbrüche · Kegel 140 m³ …“ */
    public String beschreibung() {
        double[] b = bilanz();
        return String.format(Locale.GERMAN, "Kliff: Kehle bis %.1f m · %d Stücke gerechnet, %d Abbrüche · Kegel %.0f m³, Abtrag %.0f m³ · Bilanz %.0f = %.0f steht + %.0f Blöcke + %.0f zerfallen + %.0f ausgespült",
                tiefsteKehle(), gerechnet, abbrueche, vKegel, vAbtrag, b[0], b[1], b[2], b[3], b[4]);
    }
}
