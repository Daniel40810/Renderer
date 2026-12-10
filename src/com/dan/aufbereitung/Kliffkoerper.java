package com.dan.aufbereitung;

import com.dan.aufbereitung.kliff.Cliff;
import com.dan.aufbereitung.kliff.CliffMap;
import com.dan.aufbereitung.kliff.Sod;
import com.dan.aufbereitung.kliff.StrataMap;
import com.dan.core.szene.Bauten;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Das Rote Kliff als Körper (seit Sylt U7a, Sylt Werkbuch 2, F60–F63 A): die Wand im Band zwischen Fuß und Kante als Netz
 * zu {@link #ZELLE} m aus dem Gelände, Farbe und Feinform aus {@link Cliff#rotesKliff()} (Kopie von {@code com.dan.cliff},
 * Gestein Lockergestein: Schichten, Runsen, Sickerstreifen, Sturzkegel) mit Wandkarte und Schichtkarte wie in Sylt v1.0
 * ({@code sylt.gl.Kliff}). Ablage im Format von {@link Bauten} ({@code bau/kliff.bin}) mit der Art {@link Bauten#KLIFF}:
 * u, v, w eines Scheitels sind die Albedo (linear). {@code render.bau} zeichnet die Wand mit den Häusern (Licht,
 * Schatten, Wetter).
 * <p>
 * <b>Naht zum Gelände:</b> Das Gelände zeichnet die Wand weiter als geglättete Böschung. Das Netz steht in der Wand und
 * im Sturzkegel um {@code w · max(0,05; 0,4 + Relief)} vor dem Gelände (w: Wand oder Geröll aus der Wandkarte) und sinkt
 * außerhalb um 0,3 m darunter; die Grenze zwischen Luftbild und Kliff liegt so am Rand von Wand und Sturzkegel, ohne Spalt.
 * <p>
 * Eingänge: {@code kliff.kante} (kante.csv: je Meter Nord Fuß, Kante, Wand; UTM 32, m NHN), das Gelände zu 1 m.
 */
public final class Kliffkoerper {
    public static final String DATEI = "kliff.bin";
    /** Netz (m) [G]; Wandkarte (m) wie v1.0. */
    public static final double ZELLE = 1.0, KARTE = 2.0;
    /** Band um Fuß und Kante (m) wie v1.0 ({@code Kliff.RAND}, {@code RAND_FUSS}). */
    public static final double RAND = 12, RAND_FUSS = 25;
    /** Vorstand des Netzes vor dem Gelände (m) [G]: Grundmaß, Mindestmaß, Senkung außerhalb. */
    public static final double VOR = 0.4, VOR_MIN = 0.05, UNTER = 0.3;

    public final Cliff cliff = Cliff.rotesKliff();

    public Kliffkoerper() {
        // wie v1.0 (sylt.gl.Kliff): das DGM1 zu 1 m glättet die Wand – zwischen Fuß und Kante steiler als 41° nur ein Zehntel
        // (Median 18°), darum Fels ab 30°, Wand ab 38° [G]
        cliff.rockSlopeDeg = 30;
        cliff.wallSlopeDeg = 38;
    }
    public String bericht = "";
    public int dreiecke, zeilen, narben, narbenDreiecke, findlinge, findlingDreiecke, bauDreiecke;
    /** Seit U9a: die Bauwerke von v1.0 am Kliff (Türme, Treppe, Wege, Strandlokal, Rettungstürme) mit ablegen. */
    public boolean bauwerkeAn = true;
    public String bauwerkeBericht = "";
    private Bauten bauten;

    record Zeile(double nord, double fuss, double hFuss, double kante, double hKante, double wand) { }

    static List<Zeile> lies(File csv) throws IOException {
        List<Zeile> l = new ArrayList<>();
        for (String s : Files.readAllLines(csv.toPath())) {
            if (s.startsWith("#") || s.startsWith("nord")) continue;
            String[] p = s.split(";", -1);
            if (p.length < 8 || p[1].isEmpty() || p[3].isEmpty()) continue;
            l.add(new Zeile(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]),
                    Double.parseDouble(p[4]), Double.parseDouble(p[7])));
        }
        l.sort((a, b) -> Double.compare(a.nord, b.nord));
        return l;
    }

    /**
     * Baut das Netz. hoehe: Gelände (m NHN) an (Ost, Nord); e0, n0: Ursprung des Raums der Bauten (Nordwestecke der 1-m-Stufe).
     */
    public void bauen(File csv, Hoehe hoehe, double e0, double n0) throws IOException {
        List<Zeile> zs = lies(csv);
        // seit U9d: Anker der Möwen an der Kante, alle 700 m, wo die Wand mindestens 10 m hoch ist [G]
        moewenAnker.clear();
        for (double nn = zs.get(0).nord + 300; nn < zs.get(zs.size() - 1).nord - 200; nn += 700) {
            Zeile r = zeile(zs, nn);
            if (r != null && r.wand >= 10) moewenAnker.add(new double[] {r.kante, r.nord, r.hKante});
        }
        zeilen = zs.size();
        if (zs.isEmpty()) throw new IOException("Kliff: keine Zeilen in " + csv);
        // Raum: x = Ost − e0, z = n0 − Nord (wie Gelände und Bauten)
        Cliff.Heights h = (x, z) -> hoehe.at(x + e0, n0 - z);
        double nMin = zs.get(0).nord, nMax = zs.get(zs.size() - 1).nord;
        double oMin = Double.MAX_VALUE, oMax = -Double.MAX_VALUE;
        for (Zeile z : zs) { oMin = Math.min(oMin, Math.min(z.fuss, z.kante)); oMax = Math.max(oMax, Math.max(z.fuss, z.kante)); }
        // Wandkarte wie v1.0 (Geröll schon unter 4 m Wand, im Umkreis von 18 m), quadratisch über dem Band
        double kx0 = Math.floor(oMin - RAND_FUSS - 40 - e0), kz0 = Math.floor(n0 - nMax - 40);
        int kn = (int) Math.ceil(Math.max(oMax - oMin + RAND_FUSS + RAND + 80, nMax - nMin + 80) / KARTE);
        CliffMap karte = CliffMap.build(cliff, h, kx0, kz0, KARTE, kn, 4, 18);
        for (int j = 0; j < kn; j++) {
            Zeile r = zeile(zs, n0 - karte.cz(j));
            for (int i = 0; i < kn; i++) {
                int q = (j * kn + i) * 4;
                double o = karte.cx(i) + e0;
                boolean wandHier = false, fussHier = false;
                if (r != null) {
                    double lo = Math.min(r.fuss, r.kante), hi = Math.max(r.fuss, r.kante);
                    wandHier = o >= lo - RAND && o <= hi + RAND;
                    fussHier = o >= lo - RAND_FUSS && o <= hi + RAND;
                }
                if (!wandHier) { karte.rgba[q] = 0; karte.rgba[q + 3] = 0; }
                if (!fussHier) karte.rgba[q + 1] = 0;
            }
        }
        // Schichtkarte (1 m) wie v1.0: Kaolinsand im Süden bis +7 m, nach Norden unter dem Strand; Flugsand oben
        double sx0 = Math.floor(oMin - 60 - e0), sx1 = Math.ceil(oMax + 40 - e0), sz0 = Math.floor(n0 - nMax - 40), sz1 = Math.ceil(n0 - nMin + 40);
        StrataMap strata = StrataMap.build(h, sx0, sz0, 1, (int) (sx1 - sx0), (int) (sz1 - sz0), 25,
                (x, z) -> kaolinOben(n0 - z), (x, z) -> flugsand(zs, n0 - z), 1.5);
        cliff.strata = strata;
        // Netz: Gitterpunkte auf den Mitten der 1-m-Pixel, je Zeile von Fuß − RAND_FUSS bis Kante + RAND
        List<float[]> sch = new ArrayList<>();
        double aSum[] = new double[3];
        long aZahl = 0;
        for (int k = 0; k + 1 < zs.size(); k++) {
            Zeile a = zs.get(k), b = zs.get(k + 1);
            if (b.nord - a.nord > 1.5) continue;                      // Lücke in der Kante
            double lo = Math.max(Math.min(a.fuss, a.kante), Math.min(b.fuss, b.kante)) - RAND_FUSS;
            double hi = Math.min(Math.max(a.fuss, a.kante), Math.max(b.fuss, b.kante)) + RAND;
            double o0 = Math.floor(lo - 0.5) + 0.5;
            float[][] za = null, zb = null;
            for (double o = o0; o + ZELLE <= hi + 1e-9; o += ZELLE) {
                float[] p00 = punkt(o, a.nord, h, karte, e0, n0), p10 = punkt(o + ZELLE, a.nord, h, karte, e0, n0);
                float[] p01 = punkt(o, b.nord, h, karte, e0, n0), p11 = punkt(o + ZELLE, b.nord, h, karte, e0, n0);
                if (Math.max(Math.max(p00[12], p10[12]), Math.max(p01[12], p11[12])) < 0.02) continue;
                // zwei Dreiecke, Umlauf gleich (die Rückseite dreht haus.frag zum Auge)
                sch.add(p00); sch.add(p10); sch.add(p11);
                sch.add(p00); sch.add(p11); sch.add(p01);
                for (float[] p : new float[][] {p00, p10, p01, p11}) if (p[12] > 0.5) { aSum[0] += p[8]; aSum[1] += p[9]; aSum[2] += p[10]; aZahl++; }
            }
        }
        // seit U7b: die Grasnarbe als Überhang an der Kante, wie v1.0 (sylt.gl.Kliff.sodsBauen), Material wie die Wand
        int vorNarbe = sch.size();
        for (Sod sod : narben(zs, h, e0, n0)) {
            float[][] m = sod.mesh();
            float[] v = m[0], ix = m[1];
            for (float fi : ix) {
                int q = (int) fi * 6;
                double x = v[q], y = v[q + 1], z = v[q + 2], nx = v[q + 3], ny = v[q + 4], nz = v[q + 5];
                Cliff.Sample sm = cliff.material(x, y, z, nx, ny, nz, karte.valuesAt(x, z), 0, 0, 0.1, 1);
                float[] p = new float[13];
                p[0] = (float) x; p[1] = (float) y; p[2] = (float) z; p[3] = Bauten.KLIFF;
                p[4] = (float) nx; p[5] = (float) ny; p[6] = (float) nz;
                p[8] = (float) sm.albedo[0]; p[9] = (float) sm.albedo[1]; p[10] = (float) sm.albedo[2];
                p[12] = 1;
                sch.add(p);
            }
            narben++;
        }
        narbenDreiecke = (sch.size() - vorNarbe) / 3;
        // seit U7b: Findlinge am Fuß wie v1.0 (Blockfield: 0,06 je m² bei voller Dichte, Dichte 0,35 · (1 − vor/15) bis 15 m vor
        // dem Fuß, wo die Wand mindestens 8 m hoch ist; Mittel 0,55 m, Streuung 0,5, zu 35 % im Sand) [G]
        int vorFind = sch.size();
        findlinge(zs, h, e0, n0, sch);
        findlingDreiecke = (sch.size() - vorFind) / 3;
        // seit U9a: Kampener Leuchtturm, Quermarkenfeuer, Treppe, Bohlenweg, Kiesweg, Strandlokal, Rettungstürme wie v1.0
        int vorBau = sch.size();
        if (bauwerkeAn) bauwerke(csv, hoehe, e0, n0, sch);
        bauDreiecke = (sch.size() - vorBau) / 3;
        float[] s = new float[sch.size() * Bauten.FLOATS];
        for (int i = 0; i < sch.size(); i++) System.arraycopy(sch.get(i), 0, s, i * Bauten.FLOATS, Bauten.FLOATS);
        Bauten.Gebaeude g = new Bauten.Gebaeude();
        g.erster = 0;
        g.scheitel = sch.size();
        g.kennung = "Kliff";
        g.name = "Rotes Kliff";
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int i = 0; i < sch.size(); i++) { lo = Math.min(lo, s[i * Bauten.FLOATS + 1]); hi = Math.max(hi, s[i * Bauten.FLOATS + 1]); }
        g.boden = lo; g.traufe = g.first = hi;
        for (int c = 0; c < 3; c++) g.wandAlbedo[c] = g.dachAlbedo[c] = aZahl > 0 ? (float) (aSum[c] / aZahl) : 0.4f;
        // seit U9c: die Strandkörbe als zweite Gruppe (Kennung „Strandkörbe“, render.bau schaltet sie)
        if (korbErster >= 0 && korbErster < sch.size()) {
            Bauten.Gebaeude k = new Bauten.Gebaeude();
            k.erster = korbErster;
            k.scheitel = sch.size() - korbErster;
            k.kennung = "Strandkörbe";
            k.name = koerbe + " Strandkörbe";
            k.boden = g.boden; k.traufe = k.first = g.first;
            for (int c = 0; c < 3; c++) k.wandAlbedo[c] = k.dachAlbedo[c] = ALB[com.dan.aufbereitung.bauwerke.Netz.KORB][c];
            g.scheitel = korbErster;
            bauten = new Bauten(e0, n0, List.of(g, k), s);
        } else
        bauten = new Bauten(e0, n0, List.of(g), s);
        dreiecke = sch.size() / 3;
        bericht = String.format(Locale.GERMAN, "Kliff: %d Zeilen der Kante (N %.0f–%.0f), Netz zu %.1f m: %d Dreiecke (%.1f MB), davon Grasnarbe %d Stücke, %d Dreiecke, Findlinge %d, %d Dreiecke, Bauwerke %d Dreiecke (%s), Strandkörbe %d; Albedo der Wand im Mittel %.3f %.3f %.3f; %s",
                zeilen, nMin, nMax, ZELLE, dreiecke, s.length * 4 / 1e6, narben, narbenDreiecke, findlinge, findlingDreiecke, bauDreiecke, bauwerkeBericht, koerbe, g.wandAlbedo[0], g.wandAlbedo[1], g.wandAlbedo[2], cliff.describe());
    }

    /** Ein Scheitel (12 float wie {@link Bauten}) und dahinter das Gewicht der Wand (Index 12). */
    private float[] punkt(double ost, double nord, Cliff.Heights h, CliffMap karte, double e0, double n0) {
        double x = ost - e0, z = n0 - nord, y = h.height(x, z);
        double gx = (h.height(x + 1, z) - h.height(x - 1, z)) / 2, gz = (h.height(x, z + 1) - h.height(x, z - 1)) / 2;
        double nx = -gx, ny = 1, nz = -gz, l = Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= l; ny /= l; nz /= l;
        double[] m = karte.valuesAt(x, z);
        double w = Math.min(1, Math.max(m[0], m[1]));
        Cliff.Sample sm = cliff.material(x, y, z, nx, ny, nz, m, 0, 0, ZELLE / 2);
        double r = cliff.relief(x, y, z, ZELLE / 2);
        double d = w > 0.02 ? w * Math.max(VOR_MIN, VOR + r) - (1 - w) * UNTER : -UNTER;
        float[] p = new float[13];
        p[0] = (float) (x + nx * d); p[1] = (float) (y + ny * d); p[2] = (float) (z + nz * d); p[3] = Bauten.KLIFF;
        double[] sn = sm.normal;
        double sl = Math.sqrt(sn[0] * sn[0] + sn[1] * sn[1] + sn[2] * sn[2]);
        if (sl > 0.5) { p[4] = (float) (sn[0] / sl); p[5] = (float) (sn[1] / sl); p[6] = (float) (sn[2] / sl); }
        else { p[4] = (float) nx; p[5] = (float) ny; p[6] = (float) nz; }
        p[7] = 0;
        p[8] = (float) sm.albedo[0]; p[9] = (float) sm.albedo[1]; p[10] = (float) sm.albedo[2];
        p[12] = (float) w;
        return p;
    }

    /**
     * Grasnarbe wie v1.0 ({@code sylt.gl.Kliff.sodsBauen}): entlang der Kante, wo die Wand mindestens 6 m hoch ist, je 2 m ein
     * Punkt, nur wo der Grund 4 m vor der Kante mindestens 2,5 m tiefer liegt; Ausladung 0,55 m, Lücken 0,3 [G].
     */
    static List<Sod> narben(List<Zeile> zs, Cliff.Heights h, double e0, double n0) {
        List<Sod> l = new ArrayList<>();
        List<Double> seg = new ArrayList<>();
        int seed = 11, n = zs.size();
        for (int i = 0; i < n; i += 2) {
            Zeile r = zs.get(i);
            boolean an = r.wand >= 6 && (i < 2 || Math.abs(r.nord - zs.get(i - 2).nord) < 4);
            double x = r.kante - e0, z = n0 - r.nord, ox = 0, oz = 0;
            if (an) {
                int a = Math.max(0, i - 3), b = Math.min(n - 1, i + 3);
                double tx = (zs.get(b).kante - zs.get(a).kante), tz = (zs.get(a).nord - zs.get(b).nord), tl = Math.hypot(tx, tz);
                ox = tl > 0 ? tz / tl : -1; oz = tl > 0 ? -tx / tl : 0;
                if (ox > 0) { ox = -ox; oz = -oz; }                           // aus der Wand heraus: zur See (Westen)
                if (h.height(x, z) - h.height(x + ox * 4, z + oz * 4) < 2.5) an = false;
            }
            if (an) { seg.add(x); seg.add(h.height(x, z)); seg.add(z); seg.add(ox); seg.add(oz); }
            if ((!an || i + 2 >= n) && seg.size() >= 20) {
                double[] e = new double[seg.size()];
                for (int q = 0; q < e.length; q++) e[q] = seg.get(q);
                Sod s = new Sod(e, seed++);
                s.reach = 0.55;
                s.gaps = 0.3;
                l.add(s);
            }
            if (!an) seg.clear();
        }
        return l;
    }

    /** Findlinge als gerundete Blöcke (Superellipsoid, 12 × 6 Flächen), Granit grau, unten nass [G]. */
    void findlinge(List<Zeile> zs, Cliff.Heights h, double e0, double n0, List<float[]> sch) {
        final double TILE = 32, PRO = 0.06, MED = 0.55, STREU = 0.5, SINK = 0.35;
        double oMin = Double.MAX_VALUE, oMax = -Double.MAX_VALUE;
        for (Zeile z : zs) { oMin = Math.min(oMin, z.fuss); oMax = Math.max(oMax, z.fuss); }
        double x0 = oMin - 20 - e0, x1 = oMax + 5 - e0, z0 = n0 - zs.get(zs.size() - 1).nord, z1 = n0 - zs.get(0).nord;
        for (int j = (int) Math.floor(z0 / TILE); j <= (int) Math.floor(z1 / TILE); j++)
            for (int i = (int) Math.floor(x0 / TILE); i <= (int) Math.floor(x1 / TILE); i++) {
                java.util.Random rnd = new java.util.Random(((long) i * 73856093L) ^ ((long) j * 19349663L) ^ (2026 * 83492791L));
                double expect = PRO * TILE * TILE;
                int tries = (int) expect + (rnd.nextDouble() < expect - (int) expect ? 1 : 0);
                for (int k = 0; k < tries; k++) {
                    double x = (i + rnd.nextDouble()) * TILE, z = (j + rnd.nextDouble()) * TILE;
                    double keep = rnd.nextDouble(), gs = rnd.nextGaussian();
                    Zeile r = zeile(zs, n0 - z);
                    double dens = 0;
                    if (r != null && r.wand >= 8) {
                        double vor = r.fuss - (x + e0);                       // m vor dem Fuß, zur See
                        dens = vor < -2 || vor > 15 ? 0 : 0.35 * (1 - vor / 15);
                    }
                    if (keep >= dens) continue;
                    double d = MED * Math.exp(gs * STREU);
                    double ax = d / 2 * (0.8 + 0.4 * rnd.nextDouble()), az = d / 2 * (0.7 + 0.4 * rnd.nextDouble()), ay = d / 2 * (0.45 + 0.3 * rnd.nextDouble());
                    double y = h.height(x, z) + ay * (1 - 2 * SINK);
                    double yaw = rnd.nextDouble() * Math.PI * 2, e = 0.5 + 0.3 * rnd.nextDouble();
                    block(sch, x, y, z, yaw, ax, ay, az, e, i * 131 + j * 17 + k);
                    findlinge++;
                }
            }
    }

    private static void block(List<float[]> sch, double cx, double cy, double cz, double yaw, double ax, double ay, double az, double e, int seed) {
        final int NU = 12, NV = 6;
        double[][][] p = new double[NV + 1][NU + 1][];
        double c = Math.cos(yaw), s = Math.sin(yaw);
        for (int a = 0; a <= NV; a++) {
            double v = -Math.PI / 2 + Math.PI * a / NV, cv = Math.cos(v), sv = Math.sin(v);
            for (int b = 0; b <= NU; b++) {
                double u = 2 * Math.PI * b / NU, cu = Math.cos(u), su = Math.sin(u);
                double lx = ax * Math.signum(cv) * Math.pow(Math.abs(cv), e) * Math.signum(cu) * Math.pow(Math.abs(cu), e);
                double ly = ay * Math.signum(sv) * Math.pow(Math.abs(sv), e);
                double lz = az * Math.signum(cv) * Math.pow(Math.abs(cv), e) * Math.signum(su) * Math.pow(Math.abs(su), e);
                double nx = lx / (ax * ax), ny = ly / (ay * ay), nz = lz / (az * az), nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (nl < 1e-9) { nx = 0; ny = Math.signum(ly); nz = 0; nl = 1; }
                p[a][b] = new double[] {cx + c * lx - s * lz, cy + ly, cz + s * lx + c * lz, (c * nx - s * nz) / nl, ny / nl, (s * nx + c * nz) / nl};
            }
        }
        double hell = 0.75 + 0.5 * frac(Math.sin(seed * 12.9898) * 43758.5453);
        for (int a = 0; a < NV; a++)
            for (int b = 0; b < NU; b++) {
                double[] q00 = p[a][b], q10 = p[a][b + 1], q01 = p[a + 1][b], q11 = p[a + 1][b + 1];
                for (double[] q : new double[][] {q00, q10, q11, q00, q11, q01}) sch.add(stein(q, cy, ay, hell));
            }
    }

    private static float[] stein(double[] q, double cy, double ay, double hell) {
        // Granit, Porphyr, Flint: grau mit Flecken, unten (im nassen Sand, unter der halben Höhe) dunkler [G]
        double f = 0.8 + 0.4 * frac(Math.sin(q[0] * 3.1 + q[2] * 7.7 + q[1] * 1.3) * 43758.5453);
        double nass = q[1] < cy - 0.2 * ay ? 0.6 : 1.0;
        float[] p = new float[13];
        p[0] = (float) q[0]; p[1] = (float) q[1]; p[2] = (float) q[2]; p[3] = Bauten.KLIFF;
        p[4] = (float) q[3]; p[5] = (float) q[4]; p[6] = (float) q[5];
        p[8] = (float) (0.24 * hell * f * nass); p[9] = (float) (0.22 * hell * f * nass); p[10] = (float) (0.20 * hell * f * nass);
        p[12] = 1;
        return p;
    }

    private static double frac(double v) { return v - Math.floor(v); }

    /** Albedo der Baustoffe wie {@code bauten.frag} von v1.0 (linear) [G]. */
    static final float[][] ALB = {
            {0.31f, 0.060f, 0.035f}, {0.72f, 0.72f, 0.69f}, {0.19f, 0.13f, 0.075f}, {0.060f, 0.065f, 0.072f}, {0.30f, 0.065f, 0.035f},
            {0.13f, 0.40f, 0.22f}, {0.02f, 0.025f, 0.03f}, {0.02f, 0.025f, 0.03f}, {0.025f, 0.025f, 0.025f}, {0.22f, 0.19f, 0.14f},
            {0.19f, 0.17f, 0.155f}, {0.51f, 0.30f, 0.13f}, {0.43f, 0.35f, 0.24f}, {0.75f, 0.74f, 0.70f}, {0.58f, 0.46f, 0.26f},
            {0.020f, 0.018f, 0.016f}, {0.60f, 0.57f, 0.50f}, {0.80f, 0.80f, 0.78f}, {0.015f, 0.015f, 0.015f}, {0.02f, 0.025f, 0.03f},
            {0.02f, 0.08f, 0.05f}, {0.70f, 0.70f, 0.68f}, {0.60f, 0.02f, 0.02f}, {0.80f, 0.60f, 0.02f}, {0.42f, 0.16f, 0.05f},
            {0.62f, 0.56f, 0.45f}, {0.52f, 0.43f, 0.28f}};

    /** Die Bauwerke von v1.0 ({@code sylt.scene.Bauwerke}, Kopie in {@code aufbereitung.bauwerke}) als Scheitel der Art KLIFF. */
    void bauwerke(File csv, Hoehe hoehe, double e0, double n0, List<float[]> sch) {
        com.dan.aufbereitung.bauwerke.Kante k = com.dan.aufbereitung.bauwerke.Kante.load(csv.getParentFile().getParentFile());
        double SE = com.dan.aufbereitung.bauwerke.Site.E0, SN = com.dan.aufbereitung.bauwerke.Site.N0;
        com.dan.aufbereitung.bauwerke.Bauwerke bw = new com.dan.aufbereitung.bauwerke.Bauwerke((x, z) -> hoehe.at(x + SE, SN - z), k);
        com.dan.aufbereitung.bauwerke.Netz n = bw.netz;
        double dx = SE - e0, dz = n0 - SN;
        ecken(n, dx, dz, sch);
        bauwerkeBericht = String.join("; ", bw.teile);
        // seit U9c: Strandkörbe wie v1.0, gebacken (Öffnung fest), als eigene Gruppe am Ende (die Bühne schaltet sie)
        if (koerbeAn) {
            korbErster = sch.size();
            com.dan.aufbereitung.bauwerke.Strandkoerbe sk = new com.dan.aufbereitung.bauwerke.Strandkoerbe((x, z) -> hoehe.at(x + SE, SN - z));
            ecken(sk.netz, dx, dz, sch);
            koerbe = sk.zahl;
        }
        // seit U9b: die Feuer in der Mitte der Laternen (Kennung und Sektoren wie v1.0, com.dan.beacon Kampen und Rotes Kliff)
        double[] fk = bw.fokusKampen, fq = bw.fokusQuermarke;
        feuerZeilen.clear();
        feuerZeilen.add(String.format(Locale.ROOT, "Kampener Leuchtturm | %.2f %.2f %.2f | Iso WR 7s | W 120-105 20, R 105-120 16 Rotes Kliff | an",
                SE + fk[0], SN - fk[2], fk[1]));
        feuerZeilen.add(String.format(Locale.ROOT, "Quermarkenfeuer Rotes Kliff (1913-1975) | %.2f %.2f %.2f | F WRG | G 30-87 17, W 87-93 21 Quermarke, R 93-150 16 | aus",
                SE + fq[0], SN - fq[2], fq[1]));
    }

    /** Seit U9d: Anker der Möwen (Ost, Nord, Höhe der Kante) für {@code bau/moewen.txt}. */
    public final List<double[]> moewenAnker = new java.util.ArrayList<>();

    /** Seit U9c: Strandkörbe backen; erster Scheitel der Körbe (−1: keine) und ihre Zahl. */
    public boolean koerbeAn = true;
    public int korbErster = -1, koerbe;
    /** Seit U9c: Stoff der Strandkörbe je Korb [G]: weiß, blau, rot, grün, gelb. */
    static final float[][] STOFF = {{0.75f, 0.74f, 0.70f}, {0.06f, 0.16f, 0.45f}, {0.55f, 0.06f, 0.05f}, {0.07f, 0.32f, 0.16f}, {0.70f, 0.52f, 0.06f}};

    /** Die Ecken eines Netzes von v1.0 als Scheitel der Art KLIFF (Albedo der Baustoffe, Stoff der Körbe je Korb). */
    static void ecken(com.dan.aufbereitung.bauwerke.Netz n, double dx, double dz, List<float[]> sch) {
        for (int i = 0; i < n.ecken(); i++) {
            int m = n.merkmal(i), mat = Math.min(ALB.length - 1, com.dan.aufbereitung.bauwerke.Netz.baustoff(m));
            double[] nr = n.normal(i);
            float[] p = new float[13];
            p[0] = (float) (n.x(i) + dx); p[1] = n.y(i); p[2] = (float) (n.z(i) + dz); p[3] = Bauten.KLIFF;
            p[4] = (float) nr[0]; p[5] = (float) nr[1]; p[6] = (float) nr[2];
            float v = mat == 0 || mat == 11 ? (float) (0.85 + 0.3 * frac(Math.sin(n.x(i) * 1.7 + n.y(i) * 9.1 + n.z(i) * 3.3) * 43758.5)) : 1f;
            float[] a = mat == com.dan.aufbereitung.bauwerke.Netz.SEGEL ? STOFF[com.dan.aufbereitung.bauwerke.Netz.kennzahl(m) % STOFF.length] : ALB[mat];
            p[8] = a[0] * v; p[9] = a[1] * v; p[10] = a[2] * v;
            p[12] = 1;
            sch.add(p);
        }
    }

    /** Seit U9b: die Zeilen für {@code bau/feuer.txt} (core.szene.Leuchtfeuer). */
    public final List<String> feuerZeilen = new java.util.ArrayList<>();

    /**
     * Seit U9a: Die Türme stehen im LOD2 als Häuser (Backstein, Dach). Deren Scheitel fallen auf einen Punkt (unsichtbar),
     * damit nur die Türme dieses Schritts zu sehen sind. Gibt die Zahl der so gelöschten Häuser zurück.
     */
    public static int ohneTuerme(File bauOrdner) throws IOException {
        File f = new File(bauOrdner, Bauten.DATEI);
        if (!f.isFile()) return 0;
        Bauten b = Bauten.lies(bauOrdner);
        double[][] utm = {{com.dan.aufbereitung.bauwerke.Site.LEUCHTTURM.e(), com.dan.aufbereitung.bauwerke.Site.LEUCHTTURM.n()},
                {com.dan.aufbereitung.bauwerke.Site.QUERMARKE.e(), com.dan.aufbereitung.bauwerke.Site.QUERMARKE.n()}};
        int z = 0;
        for (Bauten.Gebaeude g : b.gebaeude) {
            boolean weg = false;
            for (double[] u : utm) {
                double x = u[0] - b.e0, zz = b.n0 - u[1];
                if (x >= g.huelle[0] - 0.5 && x <= g.huelle[2] + 0.5 && zz >= g.huelle[1] - 0.5 && zz <= g.huelle[3] + 0.5
                        && g.huelle[2] - g.huelle[0] < 15 && g.huelle[3] - g.huelle[1] < 15) weg = true;
            }
            if (!weg || g.scheitel == 0) continue;
            int q = g.erster * Bauten.FLOATS;
            for (int i = g.erster; i < g.erster + g.scheitel; i++)
                for (int c = 0; c < 3; c++) b.scheitel[i * Bauten.FLOATS + c] = b.scheitel[q + c];
            z++;
        }
        if (z > 0) b.schreibe(bauOrdner);
        return z;
    }

    static Zeile zeile(List<Zeile> zs, double nord) {
        int lo = 0, hi = zs.size() - 1;
        if (nord < zs.get(0).nord - 0.5 || nord > zs.get(hi).nord + 0.5) return null;
        while (hi - lo > 1) { int m = (lo + hi) >>> 1; if (zs.get(m).nord <= nord) lo = m; else hi = m; }
        Zeile a = zs.get(lo), b = zs.get(hi);
        Zeile r = Math.abs(a.nord - nord) <= Math.abs(b.nord - nord) ? a : b;
        return Math.abs(r.nord - nord) <= 1.5 ? r : null;
    }

    /** Oberfläche des Kaolinsands (m NHN) [G], wie v1.0: im Süden bei Wenningstedt +7 m, nach Norden bis N 6 089 700 unter den Strand. */
    static double kaolinOben(double nord) {
        double t = Math.max(0, Math.min(1, (nord - 6_088_700) / 1_000.0));
        return 7 - 10 * t;
    }

    /** Flugsand oben (m) [G], wie v1.0: 1 m über der hohen Wand, bis 4 m, wo die Kante unter 10 m liegt. */
    static double flugsand(List<Zeile> zs, double nord) {
        Zeile r = zeile(zs, nord);
        double hk = r == null ? 15 : r.hKante;
        return 1 + 3 * Cliff.smooth(22, 10, hk);
    }

    public Bauten bauten() { return bauten; }

    public void schreibe(File bauOrdner) throws IOException {
        bauOrdner.mkdirs();
        try (OutputStream out = new java.io.BufferedOutputStream(Files.newOutputStream(new File(bauOrdner, DATEI).toPath()))) {
            bauten.schreibe(out);
        }
        // seit U9a: die Türme aus dem LOD2 ausblenden (die Türme dieses Schritts stehen dort)
        if (bauwerkeAn) bericht += String.format(Locale.GERMAN, "; Türme aus dem LOD2 ausgeblendet: %d", ohneTuerme(bauOrdner));
        // seit U9d: die Möwen
        if (!moewenAnker.isEmpty()) {
            com.dan.core.szene.Moewen.schreibe(bauOrdner, moewenAnker);
            bericht += "; " + moewenAnker.size() + " Anker der Möwen nach bau/" + com.dan.core.szene.Moewen.DATEI;
        }
        // seit U9b: die Leuchtfeuer
        if (!feuerZeilen.isEmpty()) {
            com.dan.core.szene.Leuchtfeuer.schreibe(bauOrdner, feuerZeilen);
            bericht += "; " + feuerZeilen.size() + " Leuchtfeuer nach bau/" + com.dan.core.szene.Leuchtfeuer.DATEI;
        }
    }

    public interface Hoehe { double at(double ost, double nord); }
}
