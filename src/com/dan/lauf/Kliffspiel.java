package com.dan.lauf;

import com.dan.render.terrain.Gelaendebild;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Spielt die Kliffgeschichte eines Archivs ab (seit Sylt 2 U8c, Werkbuch 2 Abschnitt 9 U8, F74 A): was
 * {@code lauf.demo.KliffLauf} im Ordner {@code <Archiv>/kliff/} abgelegt hat.
 * <ul>
 * <li><b>Gelände:</b> das Raster der Änderung (Abbruch, Sturzkegel, Abtrag) zur Zeit des Bilds als
 * {@link Gelaendebild.Korrektur}; die Clipmap lädt neu, sobald sich etwas geändert hat (höchstens alle
 * {@link #TAKT_S} s Uhrzeit).</li>
 * <li><b>Wand:</b> die Scheitel der Gruppe „Kliff“ in render.bau sinken mit der Änderung (nur, wo sie negativ ist: dort
 * fehlt das Kliff) und weichen in der Kehle landwärts zurück (Halbellipse über {@link #KEHLE_HOCH} m am Fuß).</li>
 * <li><b>Stücke:</b> jedes gebrochene Stück mit seinem Netz und seinen Schlüsselbildern; ein Abbruch spielt in Echtzeit
 * ab, sobald die Uhr der Szene vorwärts über seine Zeit läuft (bei Zeitraffer bis {@link #RAFFER_MAX}), als Körper für
 * render.schwimmer.</li>
 * </ul>
 * Raum des Kliffs wie {@code physics.kliff.Kante}: x = Ost − e0, y = Höhe, z = n0 − Nord.
 */
public final class Kliffspiel {
    public static final String VERSION = "0.1";
    /** Uhrzeit zwischen zwei Neuladungen des Geländes (s). */
    public static final double TAKT_S = 1.5;
    /** Bis zu diesem Zeitraffer spielen die Abbrüche (darüber vergehen 16 s Fall in Bruchteilen einer Sekunde). */
    public static final double RAFFER_MAX = 60;
    /** Kehle über dem Fuß (m), wie physics.kliff. */
    public static final double KEHLE_HOCH = 2.6;
    /**
     * Seit U8c (Lauf U8i): Scheitel der Wand um die Änderung senken? Aus: Auf der steilen Wand greift das 1-m-Raster je Scheitel
     * andere Höhen ab, die Wand zerfiel in Zähne (Bild U8h); die Oberkante weicht ohnehin kaum zurück (F76). Die Wand nimmt nur die
     * Kehle; Schutt und Strand trägt das Gelände.
     */
    static final boolean WAND_SENKEN = Boolean.getBoolean("lauf.kliffspiel.senken");
    /** Seit U8c: so weit (m) landwärts des Fußes zeigt das Gelände Schutt noch [G]. */
    static final double SCHUTT_LANDWAERTS = 1.0;
    /** Albedo der Sturzkegel (linear): Geschiebelehm mit Kaolinsand gemischt, gelockert [G]. */
    static final float[] KEGEL_ALBEDO = {0.36f, 0.28f, 0.20f};
    /** Höchstens so viele Scheitel aller Stücke [G]. */
    public static final int SCHEITEL_MAX = 3_000_000;

    public final File ordner;
    public final double e0, n0;
    /** Raster: Ecke (örtlich), Zelle, Größe. */
    public final double rx0, rz0, rc;
    public final int rnx, rnz;
    /** Kante je Zeile: Nord, Ost des Fußes, Höhe des Fußes. */
    final double[] kNord, kFussE, kHFuss;
    /** Stände der Kehle: Zeiten und je Stand die Kehle je Zeile. */
    final double[] kehleT;
    final float[][] kehle;
    /** Änderung: Stände (t), je Stand die Zellen und Werte. */
    final double[] aendT;
    final int[][] aendZellen;
    final float[][] aendWerte;
    /** Das Raster zur Zeit {@link #tRaster} und wie weit die Stände angewandt sind. */
    private final float[] raster;
    private int angewandt;
    private double tRaster = Double.NEGATIVE_INFINITY;
    private int kehleStand = -1;
    /** Abbrüche: Beginn (s Modellzeit), Körper von–bis, Dauer (s). */
    public final List<Abbruch> abbrueche = new ArrayList<>();
    /** Alle Stücke als Netz für render.schwimmer (12 float je Scheitel) und ihre Zahl. */
    public final float[] netz;
    public final int koerper;
    public final String bericht;

    record Stueck(int koerper, float[] bilder, double ende) { }

    public record Abbruch(int nummer, double t, double dauer, List<Stueck> stuecke, double volumen) { }

    /** Seit U8d: ein Abbruch für die Chronik (aus {@code kliff.txt}): Zeit, Ort (Nord, Fuß in Ost), Menge, Pegel und Auflauf. */
    public record Eintrag(int nummer, java.time.Instant zeit, double nord, double ostFuss, double hoeheFuss, double volumen, int stuecke,
                          double pegel, double auflauf) { }

    /**
     * Seit U8d: die Abbrüche der Geschichte eines Archivs (nur die, die brechen), ohne Kehle, Raster und Stücke zu laden; leer, wenn
     * das Archiv keine Geschichte hat.
     */
    public static List<Eintrag> chronik(File archiv) {
        File o = new File(archiv, "kliff");
        List<Eintrag> r = new ArrayList<>();
        if (!new File(o, "kliff.txt").isFile() || !new File(o, "kante.csv").isFile()) return r;
        try {
            List<double[]> rows = new ArrayList<>();
            for (String l : Files.readAllLines(new File(o, "kante.csv").toPath())) {
                if (l.startsWith("#") || l.startsWith("nord") || l.isBlank()) continue;
                String[] p = l.split(";", -1);
                if (p.length < 8 || p[1].isEmpty() || p[3].isEmpty()) continue;
                rows.add(new double[] {Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])});
            }
            for (String l : Files.readAllLines(new File(o, "kliff.txt").toPath())) {
                String[] p = l.split("\t");
                if (p.length < 19 || !p[0].equals("stueck") || !p[7].equals("bricht")) continue;
                double nord = Double.parseDouble(p[4]);
                double[] best = null;
                for (double[] w : rows) if (best == null || Math.abs(w[0] - nord) < Math.abs(best[0] - nord)) best = w;
                r.add(new Eintrag(Integer.parseInt(p[1]), java.time.Instant.parse(p[3]), nord, best == null ? Double.NaN : best[1],
                        best == null ? Double.NaN : best[2], Double.parseDouble(p[8]), Integer.parseInt(p[18]), Double.parseDouble(p[15]),
                        Double.parseDouble(p[16])));
            }
        } catch (IOException | RuntimeException e) {
            System.out.println("Kliff: Chronik nicht lesbar (" + e + ")");
        }
        return r;
    }

    /** Liest die Geschichte; null, wenn der Ordner fehlt oder unvollständig ist (dann ohne Kliff wie bisher). */
    public static Kliffspiel lies(File archiv) {
        File o = new File(archiv, "kliff");
        if (!new File(o, "kliff.txt").isFile() || !new File(o, "kante.csv").isFile()) return null;
        try {
            return new Kliffspiel(o);
        } catch (IOException | RuntimeException e) {
            System.out.println("Kliff: Geschichte nicht lesbar (" + e + ")");
            return null;
        }
    }

    private Kliffspiel(File o) throws IOException {
        ordner = o;
        double e = Double.NaN, n = Double.NaN, x0 = 0, z0 = 0, c = 1;
        int nx = 0, nz = 0, zeilen = 0;
        for (String l : Files.readAllLines(new File(o, "kliff.txt").toPath())) {
            String[] p = l.split("\t");
            if (p[0].equals("kante")) { zeilen = Integer.parseInt(p[1]); e = Double.parseDouble(p[2]); n = Double.parseDouble(p[3]); }
            if (p[0].equals("raster")) { x0 = Double.parseDouble(p[1]); z0 = Double.parseDouble(p[2]); c = Double.parseDouble(p[3]); nx = Integer.parseInt(p[4]); nz = Integer.parseInt(p[5]); }
        }
        if (Double.isNaN(e) || nx <= 0) throw new IOException("kliff.txt ohne Kante oder Raster");
        e0 = e; n0 = n; rx0 = x0; rz0 = z0; rc = c; rnx = nx; rnz = nz;
        // Kante wie physics.kliff.Kante: von Nord nach Süd
        List<double[]> rows = new ArrayList<>();
        for (String l : Files.readAllLines(new File(o, "kante.csv").toPath())) {
            if (l.startsWith("#") || l.startsWith("nord") || l.isBlank()) continue;
            String[] p = l.split(";", -1);
            if (p.length < 8 || p[1].isEmpty() || p[3].isEmpty()) continue;
            rows.add(new double[] {Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])});
        }
        rows.sort((a, b) -> Double.compare(b[0], a[0]));
        if (rows.size() != zeilen) throw new IOException("kante.csv hat " + rows.size() + " Zeilen, die Geschichte " + zeilen);
        kNord = new double[zeilen]; kFussE = new double[zeilen]; kHFuss = new double[zeilen];
        for (int i = 0; i < zeilen; i++) { kNord[i] = rows.get(i)[0]; kFussE[i] = rows.get(i)[1]; kHFuss[i] = rows.get(i)[2]; }
        // Kehle
        List<Double> kt = new ArrayList<>();
        List<float[]> kv = new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(new File(o, "kehle.f32")), 1 << 20))) {
            while (true) {
                double t;
                try { t = in.readDouble(); } catch (EOFException x) { break; }
                float[] v = new float[zeilen];
                for (int i = 0; i < zeilen; i++) v[i] = in.readFloat();
                kt.add(t);
                kv.add(v);
            }
        }
        kehleT = kt.stream().mapToDouble(Double::doubleValue).toArray();
        kehle = kv.toArray(new float[0][]);
        // Änderung
        List<Double> at = new ArrayList<>();
        List<int[]> az = new ArrayList<>();
        List<float[]> aw = new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(new File(o, "aenderung.bin")), 1 << 20))) {
            while (true) {
                double t;
                try { t = in.readDouble(); } catch (EOFException x) { break; }
                int k = in.readInt();
                int[] zz = new int[k];
                float[] ww = new float[k];
                for (int i = 0; i < k; i++) { zz[i] = in.readInt(); ww[i] = in.readFloat(); }
                at.add(t); az.add(zz); aw.add(ww);
            }
        }
        aendT = at.stream().mapToDouble(Double::doubleValue).toArray();
        aendZellen = az.toArray(new int[0][]);
        aendWerte = aw.toArray(new float[0][]);
        raster = new float[nx * nz];
        // Stücke
        List<float[]> netzTeile = new ArrayList<>();
        int kz = 0;
        long scheitel = 0;
        int ohne = 0;
        File sf = new File(o, "stuecke.bin");
        if (sf.isFile()) try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(sf), 1 << 20))) {
            while (true) {
                int nummer;
                try { nummer = in.readInt(); } catch (EOFException x) { break; }
                double t = in.readDouble(), dauer = in.readDouble();
                int ns = in.readInt();
                List<Stueck> st = new ArrayList<>();
                double vsum = 0;
                for (int s = 0; s < ns; s++) {
                    in.readInt();                       // id im Bruch
                    vsum += in.readFloat();             // Volumen (seit U10 für den Klang)
                    float ende = in.readFloat();
                    in.readBoolean();                   // zerfallen
                    int tri = in.readInt();
                    float[] ecken = new float[tri * 9];
                    for (int i = 0; i < ecken.length; i++) ecken[i] = in.readFloat();
                    byte[] wst = new byte[tri];
                    in.readFully(wst);
                    int nb = in.readInt();
                    float[] bilder = new float[nb * 8];
                    for (int i = 0; i < bilder.length; i++) bilder[i] = in.readFloat();
                    if (scheitel + 3L * tri > SCHEITEL_MAX || nb == 0) { ohne++; continue; }
                    netzTeile.add(koerperNetz(ecken, wst, kz));
                    scheitel += 3L * tri;
                    st.add(new Stueck(kz++, bilder, ende));
                }
                abbrueche.add(new Abbruch(nummer, t, dauer, st, vsum));
            }
        }
        float[] alle = new float[(int) scheitel * 12];
        int p = 0;
        for (float[] f : netzTeile) { System.arraycopy(f, 0, alle, p, f.length); p += f.length; }
        netz = alle;
        koerper = kz;
        bericht = String.format(Locale.GERMAN, "Kliff: %d Zeilen, %d Stände der Kehle, %d der Änderung, %d Abbrüche mit %d Stücken (%,d Scheitel)%s",
                zeilen, kehleT.length, aendT.length, abbrueche.size(), koerper, scheitel, ohne > 0 ? ", " + ohne + " Stücke weggelassen" : "");
    }

    /** Netz eines Stücks im Raum des Körpers (x Ost, y Nord, z oben) aus dem Raum des Kliffs (x, y oben, z Süd). */
    static float[] koerperNetz(float[] e, byte[] w, int k) {
        int tri = w.length;
        float[] r = new float[tri * 3 * 12];
        for (int t = 0; t < tri; t++) {
            float[][] p = new float[3][];
            for (int c = 0; c < 3; c++) {
                int o = t * 9 + c * 3;
                p[c] = new float[] {e[o], -e[o + 2], e[o + 1]};
            }
            float ax = p[1][0] - p[0][0], ay = p[1][1] - p[0][1], az = p[1][2] - p[0][2];
            float bx = p[2][0] - p[0][0], by = p[2][1] - p[0][1], bz = p[2][2] - p[0][2];
            float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
            float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (l > 0) { nx /= l; ny /= l; nz /= l; } else nz = 1;
            for (int c = 0; c < 3; c++) {
                int o = (t * 3 + c) * 12;
                r[o] = p[c][0]; r[o + 1] = p[c][1]; r[o + 2] = p[c][2]; r[o + 3] = w[t];
                r[o + 4] = nx; r[o + 5] = ny; r[o + 6] = nz; r[o + 7] = k;
            }
        }
        return r;
    }

    /** Materialien der Stücke (je 8 float: Albedo, Art matt, Glanz): Geschiebelehm, Kaolinsand, Flugsand [G]. */
    public static float[] material() {
        float[][] a = {{0.42f, 0.32f, 0.24f}, {0.80f, 0.76f, 0.66f}, {0.68f, 0.57f, 0.40f}};
        float[] r = new float[8 * a.length];
        for (int i = 0; i < a.length; i++) { r[8 * i] = a[i][0]; r[8 * i + 1] = a[i][1]; r[8 * i + 2] = a[i][2]; r[8 * i + 4] = 0.04f; }
        return r;
    }

    // ------------------------------------------------------------------ Zeit

    /** Wendet die Stände der Änderung bis ts an; true, wenn sich das Raster geändert hat. Rückwärts: von vorn. */
    public boolean rasterBis(double ts) {
        boolean neu = false;
        if (ts < tRaster) {
            Arrays.fill(raster, 0);
            angewandt = 0;
            neu = true;
        }
        while (angewandt < aendT.length && aendT[angewandt] <= ts) {
            int[] z = aendZellen[angewandt];
            float[] w = aendWerte[angewandt];
            for (int i = 0; i < z.length; i++) raster[z[i]] = w[i];
            angewandt++;
            neu = true;
        }
        tRaster = ts;
        return neu;
    }

    /** Der Stand der Kehle zu ts (−1: vor dem ersten); true, wenn er sich geändert hat. */
    public boolean kehleBis(double ts) {
        int i = Arrays.binarySearch(kehleT, ts);
        if (i < 0) i = -i - 2;
        boolean neu = i != kehleStand;
        kehleStand = i;
        return neu;
    }

    /** Eine Momentaufnahme des Rasters als Korrektur des Geländes (eigene Kopie: der Ladefaden liest sie). */
    public Gelaendebild.Korrektur korrektur() {
        float[] d = raster.clone();
        // seit U8c (Lauf U8k): Schutt landwärts des Fußes nicht zeigen. Blöcke, die am unteren Hang liegen blieben, schütten ihren
        // Kegel dort auf (physics.kliff); im Gelände standen sie als graue Buckel auf der Wand (Lauf U8j). Zum Nivellieren (F76).
        for (int j = 0; j < rnz; j++) {
            int z = zeile(n0 - (rz0 + (j + 0.5) * rc));
            if (z < 0) continue;
            double grenze = kFussE[z] + SCHUTT_LANDWAERTS;
            for (int i = 0; i < rnx; i++)
                if (d[j * rnx + i] > 0 && e0 + rx0 + (i + 0.5) * rc > grenze) d[j * rnx + i] = 0;
        }
        double oMin = e0 + rx0, oMax = e0 + rx0 + rnx * rc, nMax = n0 - rz0, nMin = n0 - (rz0 + rnz * rc);
        return new Gelaendebild.Korrektur() {
            @Override public double[] rechteck() { return new double[] {oMin, nMin, oMax, nMax}; }
            @Override public float delta(double ost, double nord) { return (float) bilinear(d, ost - e0, n0 - nord); }
            @Override public float[] albedo() { return KEGEL_ALBEDO; }
        };
    }

    double bilinear(float[] d, double x, double z) {
        double u = (x - rx0) / rc - 0.5, v = (z - rz0) / rc - 0.5;
        if (u < -0.5 || v < -0.5 || u > rnx - 0.5 || v > rnz - 0.5) return 0;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fx = u - i, fz = v - j;
        return (at(d, i, j) * (1 - fx) + at(d, i + 1, j) * fx) * (1 - fz) + (at(d, i, j + 1) * (1 - fx) + at(d, i + 1, j + 1) * fx) * fz;
    }

    private double at(float[] d, int i, int j) {
        i = Math.max(0, Math.min(rnx - 1, i));
        j = Math.max(0, Math.min(rnz - 1, j));
        return d[j * rnx + i];
    }

    /** Zeile der Kante zum Nordwert (−1: keine näher als 3 m). */
    int zeile(double nord) {
        int lo = 0, hi = kNord.length - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (kNord[mid] > nord) lo = mid + 1; else hi = mid;
        }
        int best = lo;
        if (lo > 0 && Math.abs(kNord[lo - 1] - nord) < Math.abs(kNord[lo] - nord)) best = lo - 1;
        return Math.abs(kNord[best] - nord) <= 3 ? best : -1;
    }

    /**
     * Die Scheitel der Wand zur jetzigen Zeit: aus den gelesenen ({@code orig}, je 12 float, Raum von render.bau mit
     * Ursprung (be0, bn0): x = Ost − be0, z = bn0 − Nord) gesenkt, wo das Kliff fehlt, und in der Kehle zurückgesetzt.
     */
    public float[] wand(float[] orig, int erster, int zahl, double be0, double bn0) {
        if (wandZeile == null || wandErster != erster || wandZahl != zahl) vorbereiten(orig, erster, zahl, be0, bn0);
        float[] r = Arrays.copyOfRange(orig, erster * 12, (erster + zahl) * 12);
        float[] kv = kehleStand >= 0 ? kehle[kehleStand] : null;
        for (int v = 0; v < zahl; v++) {
            int o = v * 12, c = wandZelle[v];
            if (WAND_SENKEN && c >= 0) {
                int i = c % rnx, j = c / rnx;
                float fx = wandF[2 * v], fz = wandF[2 * v + 1];
                double d = (at(raster, i, j) * (1 - fx) + at(raster, i + 1, j) * fx) * (1 - fz) + (at(raster, i, j + 1) * (1 - fx) + at(raster, i + 1, j + 1) * fx) * fz;
                if (d < 0) r[o + 1] = (float) (r[o + 1] + d);
            }
            int z = wandZeile[v];
            if (kv != null && z >= 0 && kv[z] > 0.01) {
                double y = orig[(erster + v) * 12 + 1], q = (y - (kHFuss[z] + KEHLE_HOCH / 2)) / (KEHLE_HOCH / 2);
                if (Math.abs(q) < 1) r[o] = (float) (r[o] + kv[z] * Math.sqrt(1 - q * q));
            }
        }
        return r;
    }

    private int[] wandZeile, wandZelle;
    private float[] wandF;
    private int wandErster = -1, wandZahl = -1;

    /** Je Scheitel der Wand einmal: Zeile der Kante (nur im Band am Fuß, sonst −1), Zelle und Lage im Raster. */
    private void vorbereiten(float[] orig, int erster, int zahl, double be0, double bn0) {
        wandZeile = new int[zahl];
        wandZelle = new int[zahl];
        wandF = new float[2 * zahl];
        for (int v = 0; v < zahl; v++) {
            int o = (erster + v) * 12;
            double ost = be0 + orig[o], nord = bn0 - orig[o + 2];
            int z = zeile(nord);
            double dx = z >= 0 ? ost - kFussE[z] : 1e9;
            wandZeile[v] = z >= 0 && dx > -3 && dx < 15 ? z : -1;
            double u = (ost - e0 - rx0) / rc - 0.5, w = (n0 - nord - rz0) / rc - 0.5;
            if (u < -0.5 || w < -0.5 || u > rnx - 0.5 || w > rnz - 0.5) { wandZelle[v] = -1; continue; }
            int i = (int) Math.floor(u), j = (int) Math.floor(w);
            wandF[2 * v] = (float) (u - i);
            wandF[2 * v + 1] = (float) (w - j);
            wandZelle[v] = Math.max(0, j) * rnx + Math.max(0, i);
            if (i < 0 || j < 0) wandZelle[v] = -1;
        }
        wandErster = erster;
        wandZahl = zahl;
    }

    // ------------------------------------------------------------------ Stücke

    private Abbruch spielt;
    private boolean gemeldet;
    private int mz;
    private double mo, mn, mh;
    private double spielStart;

    /** Die Uhr der Szene lief von tVor nach ts (Zeitraffer zr); startet einen Abbruch, der dazwischen liegt. */
    public void uhr(double tVor, double ts, double zr, double jetztS) {
        if (spielt != null && jetztS - spielStart > spielt.dauer + 1) spielt = null;
        if (spielt != null || Double.isNaN(tVor) || ts <= tVor || ts - tVor > 600 || Math.abs(zr) > RAFFER_MAX) return;
        for (Abbruch a : abbrueche)
            if (a.t > tVor && a.t <= ts && !a.stuecke.isEmpty()) {
                spielt = a; spielStart = jetztS; gemeldet = false;
                System.out.printf(java.util.Locale.GERMANY, "Kliff: Abbruch %d spielt (%d Stücke, %.1f s)%n", a.nummer, a.stuecke.size(), a.dauer);
                return;
            }
    }

    /** Spielt gerade ein Abbruch? */
    public boolean spielt() { return spielt != null; }

    /** Seit U10: Nummer des Abbruchs, der spielt (−1: keiner). */
    public int spieltNummer() { Abbruch a = spielt; return a == null ? -1 : a.nummer; }

    /** Seit U10: wo der Abbruch beginnt, der spielt (Ost, Nord, Höhe, Volumen m³; Mittel der ersten Lagen), oder null. */
    public double[] spieltOrt() {
        Abbruch a = spielt;
        if (a == null || a.stuecke.isEmpty()) return null;
        double o = 0, n = 0, h = 0;
        for (Stueck st : a.stuecke) { o += st.bilder[1] + e0; n += n0 - st.bilder[3]; h += st.bilder[2]; }
        int z = a.stuecke.size();
        return new double[] {o / z, n / z, h / z, a.volumen};
    }

    /** Lagen aller Körper (je 16 double, Spalten, Körper → Welt in Ost, Nord, oben); NaN, wo keins fällt. */
    public double[] lagen(double jetztS) {
        double[] l = new double[16 * Math.max(1, koerper)];
        Arrays.fill(l, Double.NaN);
        Abbruch a = spielt;
        if (a == null) return l;
        double tau = jetztS - spielStart;
        for (Stueck s : a.stuecke) {
            float[] b = s.bilder;
            int n = b.length / 8;
            if (n == 0 || tau < b[0] || tau > s.ende) continue;
            int i = 0;
            while (i + 1 < n && b[(i + 1) * 8] <= tau) i++;
            int j = Math.min(n - 1, i + 1);
            double f = j == i || b[j * 8] <= b[i * 8] ? 0 : (tau - b[i * 8]) / (b[j * 8] - b[i * 8]);
            f = Math.max(0, Math.min(1, f));
            double px = b[i * 8 + 1] + f * (b[j * 8 + 1] - b[i * 8 + 1]), py = b[i * 8 + 2] + f * (b[j * 8 + 2] - b[i * 8 + 2]), pz = b[i * 8 + 3] + f * (b[j * 8 + 3] - b[i * 8 + 3]);
            double[] q = new double[4];
            double dot = 0;
            for (int k = 0; k < 4; k++) dot += b[i * 8 + 4 + k] * b[j * 8 + 4 + k];
            double sg = dot < 0 ? -1 : 1, qn = 0;
            for (int k = 0; k < 4; k++) { q[k] = (1 - f) * b[i * 8 + 4 + k] + f * sg * b[j * 8 + 4 + k]; qn += q[k] * q[k]; }
            qn = Math.sqrt(qn);
            for (int k = 0; k < 4; k++) q[k] /= qn;
            double[] R = drehung(q);
            // Körper (Ost, Nord, oben) = C · Kliff (x, y, z) mit C: (x, y, z) → (x, −z, y); M = C R Cᵀ
            double[][] C = {{1, 0, 0}, {0, 0, -1}, {0, 1, 0}};
            double[][] M = new double[3][3];
            for (int r = 0; r < 3; r++)
                for (int c = 0; c < 3; c++) {
                    double v = 0;
                    for (int u = 0; u < 3; u++) for (int w = 0; w < 3; w++) v += C[r][u] * R[u * 3 + w] * C[c][w];
                    M[r][c] = v;
                }
            int o = 16 * s.koerper;
            for (int c = 0; c < 3; c++) { l[o + 4 * c] = M[0][c]; l[o + 4 * c + 1] = M[1][c]; l[o + 4 * c + 2] = M[2][c]; l[o + 4 * c + 3] = 0; }
            l[o + 12] = px + e0; l[o + 13] = n0 - pz; l[o + 14] = py; l[o + 15] = 1;
            if (!gemeldet) { mz++; mo += px + e0; mn += n0 - pz; mh += py; }
        }
        if (!gemeldet && tau > 0.5) {            // seit U8c: einmal je Abbruch, wo die Stücke sind (Probe)
            gemeldet = true;
            System.out.printf(java.util.Locale.GERMANY, "Kliff: Abbruch %d nach %.1f s: %d Stücke im Bild%s%n", a.nummer, tau, mz,
                    mz == 0 ? "" : String.format(java.util.Locale.GERMANY, ", Mitte Ost %.0f Nord %.0f Höhe %.1f m", mo / mz, mn / mz, mh / mz));
        }
        if (!gemeldet) { mz = 0; mo = mn = mh = 0; }
        return l;
    }

    /** Drehmatrix (zeilenweise) aus der Quaternion (x, y, z, w). */
    static double[] drehung(double[] q) {
        double x = q[0], y = q[1], z = q[2], w = q[3];
        return new double[] {
                1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
                2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
                2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)};
    }
}
