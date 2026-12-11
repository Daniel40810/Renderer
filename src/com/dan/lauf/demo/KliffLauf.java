package com.dan.lauf.demo;

import com.dan.core.gitter.Gelaende;
import com.dan.core.gitter.Gitter;
import com.dan.physics.kliff.bruch.Fracture;
import com.dan.lauf.Archivquelle;
import com.dan.lauf.Pegelreihe;
import com.dan.physics.kliff.Aenderung;
import com.dan.physics.kliff.Aufnahme;
import com.dan.physics.kliff.Auflauf;
import com.dan.physics.kliff.Kante;
import com.dan.physics.kliff.Kliffabbruch;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Die Kliffgeschichte eines Szenarios (seit Sylt 2 U8b, Werkbuch 2 Abschnitt 9 U8, F74 A): rechnet {@code physics.kliff}
 * einmal über die Stände eines Archivs und legt das Ergebnis neben die Stände (Ordner {@code kliff/}); die App spielt ab.
 * <ul>
 * <li>Pegel: η der tiefsten Zelle im Umkreis eines Bezugspunkts vor dem Kliff ({@code --pegel O N Umkreis}, Vorgabe der
 * Bezugspegel Kampen aus U4: 456 300, 6 089 500, 300 m).</li>
 * <li>Seegang je Zeile der Kante (F75): Hs und Tp im feinsten Gitter des Seegangs {@link #SEEWAERTS} m seewärts des Fußes
 * (linear zwischen den Ständen), die Neigung des Strands aus dem Gelände, R2 % nach Stockdon.</li>
 * </ul>
 * Ablage in {@code <Archiv>/kliff/}: {@code kliff.txt} (Kopf, Stücke, Bilanz), {@code kehle.f32} (je Stand die Kehle je
 * Zeile: double t, dann n float; DataOutput, big endian), {@code aenderung.bin} (je Stand mit Änderung: t, Zahl der
 * Zellen, je Zelle Index j·nx+i und neuer Wert), {@code stuecke.bin} (die Aufnahme der Abbrüche, {@link Aufnahme#schreibe}).
 * <p>
 * Aufruf: {@code --gebiet <Ordner> --archiv <Ordner> --kante <kante.csv> [--ab <ISO-Zeit>] [--qualitaet LOW|MEDIUM|HIGH]
 * [--pegel O N R] [--ohne-aufnahme]}.
 */
public final class KliffLauf {
    public static final String VERSION = "0.1";
    /** Abstand des Seegangs vor dem Fuß (m) [G]. */
    public static final double SEEWAERTS = 300;
    static final double[] KAMPEN = {456300, 6089500, 300};

    public static void main(String[] args) throws Exception {
        String gebiet = null, archiv = null, kanteCsv = null, ab = null;
        Fracture.Quality q = Fracture.Quality.MEDIUM;
        double[] pegelOrt = KAMPEN.clone();
        boolean aufnehmen = true;
        for (int i = 0; i < args.length; i++) {
            String v = i + 1 < args.length ? args[i + 1] : null;
            switch (args[i]) {
                case "--gebiet" -> gebiet = v;
                case "--archiv" -> archiv = v;
                case "--kante" -> kanteCsv = v;
                case "--ab" -> ab = v;
                case "--qualitaet" -> q = Fracture.Quality.valueOf(v);
                case "--pegel" -> pegelOrt = new double[]{Double.parseDouble(args[i + 1]), Double.parseDouble(args[i + 2]), Double.parseDouble(args[i + 3])};
                case "--ohne-aufnahme" -> aufnehmen = false;
                default -> { }
            }
        }
        if (gebiet == null || archiv == null || kanteCsv == null) {
            System.err.println("KliffLauf --gebiet <Ordner> --archiv <Ordner> --kante <kante.csv> [--ab ISO] [--qualitaet LOW|MEDIUM|HIGH]");
            System.exit(2);
        }
        long t0 = System.nanoTime();
        System.out.println("KliffLauf " + VERSION + " (physics.kliff " + Kliffabbruch.VERSION + "): " + archiv);
        Kante k = Kante.lies(new File(kanteCsv));
        System.out.println("  " + k.beschreibung());
        Gelaende g = Gelaende.ordner(new File(gebiet, "gelaende"));
        Gelaende.Abfrage abf = g.abfrage();
        Kliffabbruch.Hoehe h = (x, z) -> {
            float y = abf.hoehe(k.ost(x), k.nordAus(z), 1);
            return Float.isNaN(y) ? Double.NaN : y;
        };
        Kliffabbruch kl = new Kliffabbruch(h, k);
        kl.qualitaet = q;
        if (aufnehmen) kl.aufnahme = new Aufnahme();
        // Neigung des Strands je Zeile, einmal
        double[] beta = new double[k.n];
        for (int r = 0; r < k.n; r++) beta[r] = Auflauf.neigung(h, k.fussX(r), k.z(r), k.hFuss[r]);

        Path aus = Path.of(archiv, "kliff");
        Files.createDirectories(aus);
        // seit U8c: die Kante neben die Geschichte (die App liest beides aus dem Archiv)
        Files.copy(Path.of(kanteCsv), aus.resolve("kante.csv"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        try (Archivquelle quelle = new Archivquelle(Path.of(archiv));
             DataOutputStream kehleAus = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(aus.resolve("kehle.f32").toFile())));
             DataOutputStream aendAus = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(aus.resolve("aenderung.bin").toFile())));
             DataOutputStream stueckAus = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(aus.resolve("stuecke.bin").toFile())))) {
            Instant start = quelle.start;
            double tab = ab == null ? Double.NEGATIVE_INFINITY : (Instant.parse(ab).toEpochMilli() - start.toEpochMilli()) / 1000.0;
            com.dan.core.gitter.Gebiet ge;
            try {
                ge = com.dan.core.gitter.Gebiet.lies(new File(gebiet));
            } catch (Exception x) {
                ge = null;
                System.out.println("  Gebiet nicht lesbar (" + x.getMessage() + "): Pegel in der Zelle am Ort");
            }
            Pegelreihe pr = Pegelreihe.aus(quelle, start, ge, "Kliff", pegelOrt[0], pegelOrt[1], pegelOrt[2]);
            double[] tz = pr.zeiten(), eta = pr.pegel();
            boolean[] nass = pr.nassAlle();
            // Seegang: feinstes Gitter, das den Fuß enthält
            List<Gitter> sg = quelle.seegangGitter();
            double[] st = quelle.seegangZeiten();
            int kg = -1;
            for (int i = 0; i < sg.size(); i++) {
                Gitter gi = sg.get(i);
                if (gi.lage == Gitter.Lage.UTM && gi.enthaelt(k.fussE[k.n / 2] - SEEWAERTS, k.nord[k.n / 2]) && (kg < 0 || gi.dx < sg.get(kg).dx)) kg = i;
            }
            int[] zelle = new int[k.n];
            float[][] fa = null, fb = null;
            if (kg >= 0) {
                Gitter gi = sg.get(kg);
                for (int r = 0; r < k.n; r++) {
                    int ci = Math.max(0, Math.min(gi.nx - 1, gi.i(k.fussE[r] - SEEWAERTS))), cj = Math.max(0, Math.min(gi.ny - 1, gi.j(k.nord[r])));
                    zelle[r] = gi.index(ci, cj);
                }
                fa = new float[5][gi.zellen()];
                fb = new float[5][gi.zellen()];
                System.out.printf(Locale.GERMAN, "  Seegang aus %s (%,.0f m), %d Stände; Pegel aus %s%n", gi.name, gi.dx, st.length, pr.gitter.name);
            } else System.out.println("  kein Seegang am Kliff: Auflauf 0");
            int sa = -1;   // Stand des Seegangs in fa
            double[] r2 = new double[k.n];
            Aenderung ae = kl.aenderung;
            PrintWriter txt = new PrintWriter(Files.newBufferedWriter(aus.resolve("kliff.txt"), StandardCharsets.UTF_8));
            txt.printf(Locale.ROOT, "# Kliffgeschichte (KliffLauf %s, physics.kliff %s), Archiv %s, Beginn %s%n", VERSION, Kliffabbruch.VERSION, Path.of(archiv).getFileName(), start);
            txt.printf(Locale.ROOT, "kante\t%d\t%.1f\t%.1f\t%s%n", k.n, k.e0, k.n0, new File(kanteCsv).getName());
            txt.printf(Locale.ROOT, "raster\t%.1f\t%.1f\t%.1f\t%d\t%d%n", ae.x0, ae.z0, ae.cell, ae.nx, ae.nz);
            txt.printf(Locale.ROOT, "qualitaet\t%s%n", q);
            int staende = 0, aendStaende = 0;
            long aendZellen = 0;
            float[] vorher = new float[ae.d.length];
            double tPrev = Double.NaN, pegelMax = Double.NEGATIVE_INFINITY, r2Max = 0;
            for (int i = 0; i < tz.length; i++) {
                double t = tz[i];
                if (t < tab) continue;
                double pegel = nass[i] ? eta[i] : Double.NaN;
                if (kg >= 0) {
                    int j = java.util.Arrays.binarySearch(st, t);
                    if (j < 0) j = -j - 2;
                    j = Math.max(0, Math.min(st.length - 2, j));
                    if (j != sa) {
                        quelle.seegang(st[j], kg, fa);
                        quelle.seegang(st[j + 1], kg, fb);
                        sa = j;
                    }
                    double w = Math.max(0, Math.min(1, (t - st[j]) / (st[j + 1] - st[j])));
                    for (int r = 0; r < k.n; r++) {
                        int c = zelle[r];
                        double hs = fa[0][c] + w * (fb[0][c] - fa[0][c]), tp = fa[1][c] + w * (fb[1][c] - fa[1][c]);
                        r2[r] = Auflauf.r2(hs, tp, beta[r]);
                        r2Max = Math.max(r2Max, r2[r]);
                    }
                }
                double dh = Double.isNaN(tPrev) ? 0 : (t - tPrev) / 3600;
                tPrev = t;
                if (!Double.isNaN(pegel)) {
                    pegelMax = Math.max(pegelMax, pegel);
                    Kliffabbruch.Ergebnis e = kl.schritt(t, dh, pegel, r2);
                    if (e != null) {
                        txt.printf(Locale.ROOT, "stueck\t%d\t%.1f\t%s\t%.1f\t%.1f\t%.1f\t%s\t%.2f\t%.2f\t%.2f\t%.2f\t%.2f\t%.2f\t%.2f\t%.2f\t%.2f\t%.1f\t%d%n",
                                e.nummer(), e.t(), start.plusMillis(Math.round(e.t() * 1000)), e.nord(), e.nordVon(), e.nordBis(), e.gebrochen() ? "bricht" : "haelt",
                                e.volumen(), e.bloecke(), e.zerfallen(), e.ausgespuelt(), e.kegel(), e.kehle(), e.lc(), e.pegel(), e.auflauf(), e.rueckgang(), e.stuecke());
                        System.out.printf(Locale.GERMAN, "  %s  %s%n", start.plusMillis(Math.round(t * 1000)), kl.meldung);
                        if (kl.aufnahme != null && !kl.aufnahme.abbrueche.isEmpty()) {
                            Aufnahme.Abbruch a = kl.aufnahme.abbrueche.remove(kl.aufnahme.abbrueche.size() - 1);
                            if (e.gebrochen()) Aufnahme.schreibe(stueckAus, a);
                        }
                    }
                }
                // je Stand: die Kehle, und das geänderte Rechteck des Rasters
                kehleAus.writeDouble(t);
                for (double v : kl.kehle) kehleAus.writeFloat((float) v);
                int[] re = ae.nimm();
                if (re != null) {
                    // nur die Zellen, die sich geändert haben: Zahl, dann je Zelle Index (j · nx + i) und neuer Wert
                    int nz = 0;
                    for (int jj = re[1]; jj <= re[3]; jj++) for (int ii = re[0]; ii <= re[2]; ii++) if (ae.d[jj * ae.nx + ii] != vorher[jj * ae.nx + ii]) nz++;
                    if (nz > 0) {
                        aendAus.writeDouble(t);
                        aendAus.writeInt(nz);
                        for (int jj = re[1]; jj <= re[3]; jj++)
                            for (int ii = re[0]; ii <= re[2]; ii++) {
                                int c = jj * ae.nx + ii;
                                if (ae.d[c] == vorher[c]) continue;
                                aendAus.writeInt(c);
                                aendAus.writeFloat(ae.d[c]);
                                vorher[c] = ae.d[c];
                            }
                        aendStaende++;
                        aendZellen += nz;
                    }
                }
                staende++;
            }
            double[] b = kl.bilanz();
            txt.printf(Locale.ROOT, "staende\t%d\t%d\t%d%n", staende, aendStaende, aendZellen);
            txt.printf(Locale.ROOT, "bilanz\t%.3f\t%.3f\t%.3f\t%.3f\t%.3f\t%.3e%n", b[0], b[1], b[2], b[3], b[4], kl.bilanzFehler());
            txt.printf(Locale.ROOT, "sediment\t%.3f\t%.3f\t%.3f\t%.3f%n", kl.vKehle, kl.vKegel, kl.vAbtrag, kl.vAbgesenkt);
            txt.close();
            System.out.printf(Locale.GERMAN, "  %d Stände ab %s; Pegel bis %+.2f m NHN, Auflauf bis %.2f m; Kehle zuletzt bis %.2f m%n", staende,
                    start.plusMillis(Math.round(Math.max(tab, tz.length > 0 ? tz[0] : 0) * 1000)), pegelMax, r2Max, kl.tiefsteKehle());
            System.out.println("  " + kl.beschreibung());
            pruefe(kl.bilanzFehler() <= 0.01, "Bilanz: Kliff vorher = steht + Blöcke + zerfallen + ausgespült", String.format(Locale.GERMAN, "Fehler %.2e", kl.bilanzFehler()), "<= 1 %");
            double kv = ae.volumen()[0] + ae.volumen()[1] - kl.weg.volumen()[1];
            pruefe(Math.abs(kv - (kl.vKegel - kl.vAbtrag)) <= 0.01 * Math.max(1, kl.vKegel), "Raster: Kegel = aufgeschüttet − abgetragen",
                    String.format(Locale.GERMAN, "%.1f gegen %.1f m³", kv, kl.vKegel - kl.vAbtrag), "± 1 %");
            info("Abbrüche", String.format(Locale.GERMAN, "%d von %d gerechneten Stücken", kl.abbrueche, kl.gerechnet));
        }
        System.out.printf(Locale.GERMAN, "Fertig in %.1f min. %s%n", (System.nanoTime() - t0) / 6e10, verstoesse == 0 ? "Alles in Ordnung." : verstoesse + " Verstöße.");
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    static int verstoesse;

    static void pruefe(boolean ok, String was, String ist, String soll) {
        if (!ok) verstoesse++;
        System.out.printf(Locale.GERMAN, "  %-6s %s: %s  [%s]%n", ok ? "ok" : "FEHLT", was, ist, soll);
    }

    static void info(String was, String ist) { System.out.printf(Locale.GERMAN, "  info   %s: %s%n", was, ist); }
}
