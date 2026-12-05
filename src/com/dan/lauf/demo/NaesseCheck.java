package com.dan.lauf.demo;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Puffer;
import com.dan.core.raum.Blick;
import com.dan.core.szene.Naesse;
import com.dan.lauf.Archivquelle;
import com.dan.lauf.Buehne;
import com.dan.lauf.Naessefeld;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Prüfung von S10c (Seegang Werkbuch 120): Nässe mit Gedächtnis ({@link Naesse}, {@code core/gpu/naesse.glsl},
 * {@link Naessefeld}) und der Film im Tal (S10c-0, Wasser).
 * <ol>
 * <li><b>Formeln:</b> Lekner und Dorf gegen Ångströms Messung (Sand); Penman in zwei Wetterlagen; seit wann trocken ohne
 * Zustand (zwölf Zeiten) gegen mit Zustand (1-s-Schritt) an einer Tide; Austrittspunkt ohne Zustand gegen den Zeitschritt
 * nach Turner (flach und steil); Überlaufhöhe (Priority-Flood) gegen eine Iteration bis zum Festpunkt.</li>
 * <li><b>Feld in einer Testwelt:</b> Strand 1:50 mit einer Senke, Tide M₂; η₀ je Zeit gegen die Tide.</li>
 * <li><b>Karte gegen Prozessor:</b> {@code naesseprobe.comp} gegen {@link Naesse#ort} an 4096 Orten.</li>
 * <li><b>Im Bild:</b> Feld im Szenario, gleiche Szenenzeit auf zwei Wegen bitgleich, Film im Tal (Japsand bei Niedrigwasser,
 * an gegen aus über vier Augenblicke), der Befund B19 (Sturmflut mit Seegang) an und aus, Bilder, Kosten in 1080p.</li>
 * </ol>
 * Aufruf: {@code --szenen <Hooge.szenen>} [{@code --teil 1,2,3,4}]. Attest: {@code docs/status/S10c_Naesse.md}.
 */
public final class NaesseCheck {
    /** Seit SF209 A (Seegang Werkbuch 127): Ziel für die Kosten der Nässe in der schlechtesten Ansicht (Japsand, Luv, 1080p) [G];
     *  vorher 1 ms (A48: gemessen 1,2 … 2,1 ms über fünf Läufe, Streuung zwischen Läufen rund 0,5 ms). */
    static final double KOSTEN_MS = 1.5;

    static int steine, verstoesse;
    static final List<String> zeilen = new ArrayList<>();
    static final double M2 = 44712.0, A_TIDE = 1.2;

    public static void main(String[] args) throws Exception {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen", teile = "1,2,3,4";
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
            if (args[i].equals("--teil") && i + 1 < args.length) teile = args[++i];
        }
        long n0 = System.nanoTime();
        new File("docs/status").mkdirs();
        System.out.println("NaesseCheck – S10c, Naesse " + Naesse.VERSION + ", Naessefeld " + Naessefeld.VERSION);
        if (teile.contains("1")) teil1();
        if (teile.contains("2")) teil2();
        if (teile.contains("3")) teil3();
        if (teile.contains("4")) teil4(Szenen.lies(new File(datei)));
        String schluss = String.format(Locale.GERMAN, "%d Prüfsteine, %s. Laufzeit %.0f s.", steine, verstoesse == 0 ? "alles in Ordnung" : verstoesse + " Verstöße", (System.nanoTime() - n0) / 1e9);
        System.out.println();
        System.out.println(schluss);
        if (teile.equals("1,2,3,4")) {
            StringBuilder sb = new StringBuilder("# S10c Nässe mit Gedächtnis – Attest\n\n").append(Instant.now()).append("\n\n```\n");
            for (String z : zeilen) sb.append(z).append('\n');
            sb.append("```\n\n").append(schluss).append('\n');
            java.nio.file.Files.writeString(new File("docs/status/S10c_Naesse.md").toPath(), sb.toString(), StandardCharsets.UTF_8);
        }
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    static double tide(double t) { return A_TIDE * Math.cos(2 * Math.PI * t / M2); }

    // ------------------------------------------------------------------ Teil 1: Formeln

    static void teil1() {
        kopf("Teil 1 – Formeln");
        double ld = Naesse.albedoNass(0.182), ld2 = Naesse.albedoNass(0.141);
        pruefe(Math.abs(ld / 0.091 - 1) <= 0.10, "Lekner und Dorf: Sand trocken 0,182 → nass (Ångström gemessen 0,091)", f("%.4f (%+.1f %%)", ld, 100 * (ld / 0.091 - 1)), "± 10 %");
        A("Lekner und Dorf: schwarzer Schimmel 0,141 → %.4f (Ångström 0,084, %+.1f %%); heller Sand 0,35 → %.4f, Schlick 0,12 → %.4f",
                ld2, 100 * (ld2 / 0.084 - 1), Naesse.albedoNass(0.35), Naesse.albedoNass(0.12));
        // Penman: Oktober an der Hallig (bedeckt, frisch) und ein klarer Sommertag
        double eO = Naesse.penman(11, 9, 8, Naesse.strahlung(0.25, 0.9)), eS = Naesse.penman(20, 12, 5, Naesse.strahlung(0.85, 0.1));
        double eO2 = Naesse.penman(11, 9, 14, Naesse.strahlung(0.25, 0.9));
        pruefe(eO > 0.3 && eO < 3 && eS > 8 && eS < 20 && eO2 > eO, "Penman (Rate jetzt, auf den Tag gerechnet): Oktober bedeckt 0,3–3 mm/Tag, Sommermittag klar 8–20, mit mehr Wind mehr",
                f("Oktober %.2f (Wind 14 m/s: %.2f), Sommer %.2f mm/Tag", eO, eO2, eS), "[G]");
        Naesse.Wetter wO = Naesse.wetter(11, 9, 8, 0.25, 0.9), wS = Naesse.wetter(20, 12, 5, 0.85, 0.1);
        A("Trocknungszeit Sand: Oktober %.1f h, Sommer %.1f h; Gras %.1f h, %.1f h", wO.tSand / 3600, wS.tSand / 3600, wO.tGras / 3600, wS.tGras / 3600);
        // seit wann trocken: ohne Zustand (zwölf Zeiten) gegen mit Zustand (1 s)
        List<Double> rel = new ArrayList<>(), abs = new ArrayList<>();
        for (int s = 0; s < 24; s++) {
            double jetzt = 30000 + s * M2 / 24;
            float[] eta = new float[Naesse.K];
            double[] lag = new double[Naesse.K];
            for (int k = 0; k < Naesse.K; k++) { eta[k] = (float) tide(jetzt - Naesse.LAG[k]); lag[k] = Naesse.LAG[k]; }
            for (int i = 0; i < 60; i++) {
                double z = -A_TIDE + 2 * A_TIDE * (i + 0.5) / 60;
                double ohne = Naesse.seitTrocken(eta, lag, z, 0);
                double mit = Double.POSITIVE_INFINITY;
                for (int t = 0; t <= 21600; t++) if (tide(jetzt - t) >= z) { mit = t; break; }
                if (Double.isInfinite(mit) || mit <= 0) continue;
                abs.add(Math.abs(ohne - mit));
                rel.add(Math.abs(ohne - mit) / mit);
            }
        }
        double[] qr = quantile(rel), qa = quantile(abs);
        pruefe(qr[1] <= 0.02 && qa[2] <= 600, "Seit wann trocken ohne Zustand gegen mit Zustand (1 s), Tide M₂ 1,2 m, 24 Zeitpunkte × 60 Höhen",
                f("Fehler im Median %.2f %% (95 %%: %.1f %%), 95 %% der Fälle unter %.0f s (%d Fälle)", 100 * qr[1], 100 * qr[2], qa[2], rel.size()), "Median ≤ 2 %, 95 % ≤ 10 min");
        // Austrittspunkt: ohne Zustand gegen Zeitschritt (Turner 1993), flach und steil
        for (double tanb : new double[] {0.02, 0.1}) {
            double ve = Naesse.ve(tanb);
            List<Double> fe = new ArrayList<>();
            int faelle = 0;
            for (int s = 0; s < 48; s++) {
                double jetzt = 30000 + s * M2 / 48;
                float[] eta = new float[Naesse.K];
                double[] lag = new double[Naesse.K];
                for (int k = 0; k < Naesse.K; k++) { eta[k] = (float) tide(jetzt - Naesse.LAG[k]); lag[k] = Naesse.LAG[k]; }
                int nt = 21601;
                double[] tt = new double[nt], ee = new double[nt];
                for (int t = 0; t < nt; t++) { tt[t] = jetzt - 21600 + t; ee[t] = tide(tt[t]); }
                double ref = Naesse.austrittSchritt(tt, ee, ve), ohne = Naesse.austritt(eta, lag, 0, ve), jetztE = tide(jetzt);
                double hoch = ref - jetztE;
                if (hoch < 0.05) continue;
                faelle++;
                fe.add(Math.abs(ohne - ref) / hoch);
            }
            double[] q = quantile(fe);
            pruefe(q[2] <= 0.10, f("Austrittspunkt ohne Zustand gegen Zeitschritt (Turner), tan β %.2f, v_e %.2g m/s", tanb, ve),
                    f("Fehler bezogen auf die Höhe der Sickerfläche: Median %.1f %%, 95 %% unter %.1f %% (%d Fälle)", 100 * q[1], 100 * q[2], faelle), "95 % ≤ 10 %");
        }
        // Überlaufhöhe: Priority-Flood gegen Iteration
        int n = 64;
        float[] z = new float[n * n];
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                double x = i - 32, y = j - 32, r = Math.hypot(x, y);
                double v = 1.0 - 0.3 * Math.exp(-r * r / 50) - 0.01 * x;
                if (r > 14 && r < 17) v = Math.max(v, (Math.abs(y) < 1.5 && x > 0) ? 1.05 : 1.25);
                z[i + n * j] = (float) v;
            }
        float[] s = Naessefeld.ueberlaufPruefen(z, n);
        float[] it = z.clone();
        boolean[] rand = new boolean[n * n];
        for (int c = 0; c < n * n; c++) { int i = c % n, j = c / n; rand[c] = i == 0 || j == 0 || i == n - 1 || j == n - 1; if (!rand[c]) it[c] = Float.POSITIVE_INFINITY; }
        for (boolean geaendert = true; geaendert; ) {
            geaendert = false;
            for (int c = 0; c < n * n; c++) {
                if (rand[c]) continue;
                int i = c % n, j = c / n;
                float m = Math.min(Math.min(it[c - 1], it[c + 1]), Math.min(it[c - n], it[c + n]));
                float v = Math.max(z[c], m);
                if (v < it[c]) { it[c] = v; geaendert = true; }
            }
        }
        double d = 0;
        for (int c = 0; c < n * n; c++) d = Math.max(d, Math.abs(s[c] - it[c]));
        float mitte = s[32 + n * 32];
        pruefe(d == 0 && Math.abs(mitte - 1.05f) < 1e-6, "Überlaufhöhe (Priority-Flood) gegen Iteration bis zum Festpunkt; Senke mit Lücke im Wall auf 1,05 m",
                f("größter Unterschied %.2e, Überlauf in der Mitte %.4f m (Gelände %.4f m)", d, mitte, z[32 + n * 32]), "gleich, 1,05 m");
    }

    // ------------------------------------------------------------------ Teil 2: Feld in einer Testwelt

    static final double O0 = 500000, N0 = 6000000, JETZT = 1.2233 * M2;   // fallend, η ≈ 0,2 m; HW vor 2,75 h

    /** Strand 1:50 nach Westen (Linie bei O0), Senke 0,5 m tief bei O0 + 40, N0 + 10 (Überlauf rund 0,49 m); Tide M₂ um JETZT. */
    static Naesse.Feld testwelt() {
        Naessefeld.Quelle q = new Naessefeld.Quelle() {
            @Override public float hoehe(double o, double n) { return (float) strand(o, n); }
            @Override public boolean hat(int k) { return true; }
            @Override public float eta(int k, double o, double n) {
                double e = tide(JETZT - Naesse.LAG[k]);
                return e > strand(o, n) + 0.01 ? (float) e : Float.NaN;
            }
            // seit S10d: der Höchststand im Fenster (25 h) ist das Hochwasser der Tide
            @Override public float hoch(double o, double n) { return A_TIDE > strand(o, n) + 0.01 ? (float) A_TIDE : Float.NaN; }
            @Override public float hochTide(double o, double n) { return hoch(o, n); }
        };
        return Naessefeld.rechne(q, O0 + 30, N0, JETZT, Naessefeld.N, Naessefeld.DX, false);
    }

    static double strand(double o, double n) {
        double x = o - O0, r = Math.hypot(o - O0 - 40, n - N0 - 10);
        return 0.02 * x - 0.5 * Math.exp(-r * r / 72);
    }

    static void teil2() {
        kopf("Teil 2 – Feld in einer Testwelt (Strand 1:50, Senke, Tide M₂ 1,2 m, fallend)");
        Naesse.Feld f = testwelt();
        double d = 0;
        int zellen = 0;
        for (int c = 0; c < f.n * f.n; c++) {
            int o = Naesse.WERTE * c;
            for (int k = 0; k < Naesse.K; k++) {
                float v = f.zellen[o + k];
                if (v <= Naesse.NIE / 2) continue;
                d = Math.max(d, Math.abs(v - Naesse.halb((float) tide(JETZT - Naesse.LAG[k]))));   // seit A48 in halber Genauigkeit
                zellen++;
            }
        }
        A("Feld: %d gültige Zellen, %d nass jetzt, %.0f ms", f.gueltig, f.nass, f.ms);
        pruefe(d < 1e-5 && zellen > 0, "η₀ je Zeit gleich der Tide zu der Zeit (geflutet, bis 2,5 m darüber; seit A48 auf halbe Genauigkeit gerundet)", f("größter Unterschied %.2e m über %d Werte", d, zellen), "< 1e-5 m");
        // die Senke: Überlauf über dem Gelände in der Mitte
        int ci = (int) ((O0 + 40 - f.x0) / f.dx), cj = (int) ((N0 + 10 - f.y0) / f.dx), c = ci + f.n * cj;
        float sp = f.zellen[Naesse.WERTE * c + 13], zc = (float) strand(f.x0 + (ci + 0.5) * f.dx, f.y0 + (cj + 0.5) * f.dx);
        pruefe(sp - zc > 0.08, "Senke im Feld: Überlauf über dem Gelände in der Mitte", f("Überlauf %.3f m, Gelände %.3f m", sp, zc), "> 8 cm");
        // seit S10d: der Höchststand (Hochwasser 1,2 m), geflutet bis 2,5 m darüber; nicht unter dem höchsten η₀ der Zeiten
        double dh = 0;
        int hz = 0, land = 0;
        for (int cc = 0; cc < f.n * f.n; cc++) {
            int o = Naesse.WERTE * cc;
            float h = f.zellen[o + Naesse.HOCH];
            if (h <= Naesse.NIE / 2) continue;
            hz++;
            dh = Math.max(dh, Math.abs(h - Naesse.halb((float) A_TIDE)));
            double zz = strand(f.x0 + (cc % f.n + 0.5) * f.dx, f.y0 + (cc / f.n + 0.5) * f.dx);
            if (zz > A_TIDE) land++;
        }
        pruefe(dh < 1e-6 && hz > 0 && land > 0, "Seit S10d: Höchststand im Feld gleich dem Hochwasser (1,2 m), auch an Land darüber (geflutet)",
                f("größter Unterschied %.2e m, %d Zellen, davon %d über dem Hochwasser", dh, hz, land), "< 1e-6 m");
        // seit L8e3 (A48): über der Obergrenze der Masche ist nichts nass, keine Teek, kein Schlickfilm (das Gelände liest das
        // Feld darüber nicht mehr); 20000 Orte, je knapp über der Grenze
        java.util.Random rnd = new java.util.Random(48);
        float[] e = new float[Naesse.K];
        double[] rest = new double[4], ho = new double[3];
        int orte = 0, falsch = 0, drueber = 0;
        for (int i = 0; i < 20000; i++) {
            double ux = rnd.nextDouble() * (f.n - 1.5), uy = rnd.nextDouble() * (f.n - 1.5);
            double qO = f.x0 + (ux + 0.5) * f.dx, qN = f.y0 + (uy + 0.5) * f.dx;
            if (!Naesse.feldAm(f, qO, qN, 0, 0, e, rest, ho)) continue;
            float ob = Naesse.halb(Naesse.oben(f.zellen, f.n, (int) Math.floor(ux), (int) Math.floor(uy)));
            if (!(ob > Naesse.NIE / 2)) continue;
            orte++;
            double z = ob + 1e-3, r = ho[2];
            boolean nass = !Double.isInfinite(Naesse.seitTrocken(e, Naesse.LAG, z, r));
            boolean teek = Naesse.teek(z, ho[0], r, rest[1], e[0], 0.999) > 0 || Naesse.teek(z, ho[1], r, rest[1], e[0], 0.999) > 0;
            if (nass || teek || Naesse.schlickfilm(z, ho[0], e[0], 0) > 0) falsch++;
            double zg = strand(qO, qN);
            if (zg > ob) drueber++;
        }
        pruefe(orte > 0 && falsch == 0, "Seit L8e3 (A48): über der Obergrenze der Masche weder Nässe noch Teek noch Schlickfilm",
                f("%d Orte knapp darüber, %d mit etwas; Gelände über der Grenze an %d Orten (dort spart die Karte das Feld)", orte, falsch, drueber), "0");
    }

    // ------------------------------------------------------------------ Teil 3: Karte gegen Prozessor

    static void teil3() throws Exception {
        kopf("Teil 3 – naesse.glsl gegen core.szene.Naesse (Testwelt, Karte)");
        Naesse.Feld fe = testwelt();
        int n = 4096;
        double t = JETZT + 37.25, ao = fe.ost + 7.3, an = fe.nord - 4.1;
        Naesse.Wetter w = Naesse.wetter(11, 9, 8, 0.25, 0.9);
        try (Geraet g = new Geraet()) {
            Konto k = g.konto("Naesseprobe", 64L << 20);
            Kernel.Bindung P = Kernel.Bindung.PUFFER;
            try (Kernel kp = Kernel.lade(g, "/com/dan/lauf/demo/naesseprobe.comp", 16, null, P, P, P);
                 Puffer feld = Puffer.speicher(g, k, "Probe Nässe", Naesse.KOPF + 4L * fe.zellen.length);
                 Puffer orte = Puffer.speicher(g, k, "Probe Nässe, Orte", 32L * n);
                 Puffer aus = Puffer.speicher(g, k, "Probe Nässe, Aus", 32L * n)) {
                ByteBuffer bb = ByteBuffer.allocateDirect(Naesse.KOPF + 4 * fe.zellen.length).order(ByteOrder.nativeOrder());
                Naesse.kopfSchreiben(bb, fe, t, ao, an, w);
                for (int v : Naesse.packen(fe.zellen, fe.n)) bb.putInt(v);          // seit A48: halbe Genauigkeit
                bb.flip();
                feld.schreibe(bb, 0);
                float[] o = new float[8 * n];
                java.util.Random r = new java.util.Random(1885);
                for (int i = 0; i < n; i++) {
                    double x = -60 + 200 * r.nextDouble(), y = -150 + 300 * r.nextDouble();
                    if (i % 5 == 0) { x = 40 + 8 * (r.nextDouble() - 0.5); y = 10 + 8 * (r.nextDouble() - 0.5); }   // in der Senke
                    double z = strand(O0 + x, N0 + y) + (i % 3 == 0 ? 0.01 * r.nextGaussian() : 0);
                    o[8 * i] = (float) (O0 + x - ao);
                    o[8 * i + 1] = (float) (N0 + y - an);
                    o[8 * i + 2] = (float) z;
                    o[8 * i + 3] = (float) new double[] {1, 0.5, 0}[i % 3];
                    o[8 * i + 4] = (float) new double[] {0, 0.5, 1, 0}[i % 4];
                    o[8 * i + 5] = (float) (i % 7 == 0 ? 0.3 : 0);
                }
                orte.schreibe(o);
                Ablauf a = new Ablauf(g, g.grafik);
                ByteBuffer p = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
                p.putInt(0, n);
                a.rechne("Probe Nässe", kp, kp.satz(feld, orte, aus), p, Kernel.gruppen(n, 64), 1, 1,
                        Ablauf.und(Ablauf.liest(Ablauf.RECHNEN, feld, orte), Ablauf.schreibt(aus)));
                g.grafik.einmal(c -> a.aufnehmen(c, null));
                float[] res = aus.floats(8 * n);
                double[] lagK = new double[Naesse.K];
                for (int q = 0; q < Naesse.K; q++) lagK[q] = fe.staende[q] ? Naesse.LAG[q] : -1;
                double alter = (float) (t - fe.zeit);
                int vergleiche = 0, gleich = 0, da = 0, pf = 0, gl = 0, hGleich = 0, hDa = 0;
                double maxD = 0;
                float[] e = new float[Naesse.K];
                double[] rest = new double[4], hoch = new double[1];
                for (int i = 0; i < n; i++) {
                    boolean jd = Naesse.feldAm(fe, o[8 * i], o[8 * i + 1], ao, an, e, rest, hoch);
                    // seit S10d: der Höchststand
                    float hg = res[8 * i + 7];
                    if (jd && hoch[0] > Naesse.NIE / 2) { hDa++; if (Math.abs(hg - hoch[0]) <= 1e-4) hGleich++; }
                    double[] j = null;
                    if (jd) {
                        j = Naesse.ort(o[8 * i + 2], o[8 * i + 3], o[8 * i + 4], o[8 * i + 5], alter, e, lagK, rest[0], rest[1], w);
                        if (Double.isInfinite(j[3])) j = null;
                    }
                    boolean gd = res[8 * i + 5] > 0.5;
                    vergleiche++;
                    if (j == null || !gd) {
                        if ((j == null) == !gd) gleich++;
                        continue;
                    }
                    da++;
                    if (j[2] > 0.5) pf++;
                    if (j[1] > 0.5) gl++;
                    double dd = Math.max(Math.max(Math.abs(j[0] - res[8 * i]), Math.abs(j[1] - res[8 * i + 1])), Math.max(Math.abs(j[2] - res[8 * i + 2]), Math.abs(j[3] - res[8 * i + 4]) / Math.max(60, j[3])));
                    if (dd <= 2e-3) gleich++;
                    else maxD = Math.max(maxD, dd);
                }
                pruefe(gleich >= 0.995 * vergleiche && da > n / 4 && pf > 0 && gl > 0, "Karte gegen Prozessor: Sättigung, Glanz, Pfütze, seit trocken (4096 Orte)",
                        f("%d von %d gleich (≤ 2e-3), größter Unterschied der übrigen %.3f; %d Orte mit Feld, %d mit Pfütze, %d glänzend", gleich, vergleiche, maxD, da, pf, gl), "≥ 99,5 %");
                pruefe(hDa > n / 4 && hGleich == hDa, "Seit S10d: Höchststand auf der Karte gleich Java (bilinear über die Zellen, die ihn kennen)",
                        f("%d von %d gleich (≤ 1e-4 m)", hGleich, hDa), "alle");
                double ldG = res[6];
                pruefe(Math.abs(ldG - Naesse.albedoNass(0.182)) < 1e-5, "Albedo nass auf der Karte gleich Lekner und Dorf in Java", f("%.6f gegen %.6f", ldG, Naesse.albedoNass(0.182)), "< 1e-5");
            }
        }
    }

    // ------------------------------------------------------------------ Teil 4: im Bild

    static void teil4(Szenen sz) throws Exception {
        kopf("Teil 4 – im Bild");
        int B = 960, H = 540;
        // Japsand bei Niedrigwasser, steigend (Ruhiger Tag mit Seegang, 30.10., 12:29 MEZ): Film im Tal und Nässe
        Szenario rs = WindseeCheck.szenario(sz, "ruhigsee");
        double tSteig = ts(rs, "2026-10-30T11:29:00Z"), tFall = ts(rs, "2026-10-30T08:00:00Z");
        WindseeCheck.Ansicht japsand = new WindseeCheck.Ansicht("Japsand_Luv", 466300, 6047300, 6, 91, -8, 55);
        WindseeCheck.Ansicht japsandOben = new WindseeCheck.Ansicht("Japsand_oben", 466420, 6047300, 40, 91, -35, 60);
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(rs);
            Blick bl = WindseeCheck.blick(b, japsand, B, H);
            b.standbild(bl, tSteig);
            double ev = b.belichtung().ev();
            Naesse.Feld f1 = b.naessefeld().aktiv();
            pruefe(f1 != null && f1.gueltig > 1000, "Feld im Szenario (Japsand, steigend)", f1 == null ? "keins" : f("%d gültige Zellen, %d nass, %.0f ms, %d Stände gelesen; Zeiten mit Stand %s",
                    f1.gueltig, f1.nass, f1.ms, b.naessefeld().gelesen(), staende(f1)), "> 1000 Zellen");
            pruefe(f1 != null && f1.ms < 1500, "Rechenzeit des Felds (im Hintergrund)", f1 == null ? "–" : f("%.0f ms", f1.ms), "< 1,5 s [G]");
            // gleiche Szenenzeit auf zwei Wegen
            float[] z1 = f1 == null ? new float[0] : f1.zellen.clone();
            b.standbild(bl, tSteig - 1800);
            b.standbild(bl, tSteig);
            Naesse.Feld f3 = b.naessefeld().aktiv();
            pruefe(f3 != null && Arrays.equals(z1, f3.zellen), "Gleiche Szenenzeit auf zwei Wegen (direkt; über 30 min früher): Feld bitgleich", f3 == null ? "keins" : (Arrays.equals(z1, f3.zellen) ? "gleich" : "verschieden"), "bitgleich");
            // Film im Tal: in der Bildschleife mit der Fläche des Seegangs (Netz der Clipmap), je Augenblick an und aus
            // (Messschalter); erst, wenn die Fläche steht. Auge im Wasser 120 m vor der Kante des Japsands (von Osten her
            // die erste Stelle mit 30 cm Wasser), 8 m hoch, nach Osten über das flache Ufer
            double ow = 466300;
            for (; ow > 464000; ow -= 10) {
                double[] wa = b.wasserUndSeegang(ow, 6047300);
                if (!Double.isNaN(wa[0]) && wa[0] - b.gelaende.hoehe(ow, 6047300, 1) > 0.3) break;
            }
            WindseeCheck.Ansicht vorKante = new WindseeCheck.Ansicht("Japsand_vor_der_Kante", ow - 120, 6047300, 8, 91, -6, 55);
            Blick blK = WindseeCheck.blick(b, vorKante, B, H);
            A("Film im Tal: Auge bei O %.0f / N 6047300 (Kante bei O %.0f)", ow - 120, ow);
            int mess = b.wasserbild().mess;
            float[][] an = new float[4][], aus = new float[4][];
            laufend(b, blK, tSteig - 20, ev, 0.1, an, aus);
            b.wasserbild().mess = mess;
            int film = 0;
            for (int px = 0; px < B * H; px++) if (Math.abs(an[0][4 * px] - aus[0][4 * px]) + Math.abs(an[0][4 * px + 1] - aus[0][4 * px + 1]) > 1e-3) film++;
            double flA = flackern(an, B, H), flO = flackern(aus, B, H);
            A("Fläche des Seegangs in der Bildschleife: %s", b.wart().bereit() ? "steht" : "steht nicht");
            pruefe(film > 0, "Film im Tal (Japsand, Luv, Pegel −0,3 m steigend, Netz der Clipmap): Bildpunkte, die das Wasser statt des Sands zeichnet", f("%d Bildpunkte (%.2f %%)", film, 100.0 * film / (B * H)), "> 0");
            A("Änderung von Bild zu Bild (0,1 s) in der unteren Hälfte: mit Film %.4f, ohne %.4f (mittlere Änderung der Leuchtdichte, bezogen)", flA, flO);
            vier(new float[][] {an[0], an[1], aus[0], aus[1]}, B, H, "S10c_Japsand_Film.png", "Japsand Luv, Pegel −0,3 m steigend, mit dem Netz der Clipmap: oben mit Film im Tal (zwei Bilder, 0,1 s), unten ohne");
            b.seegangFlaeche(false);
            // Nässe an und aus, steigend und fallend, von oben
            for (Object[] fall : new Object[][] {{"steigend", tSteig}, {"fallend", tFall}}) {
                double t = (double) fall[1];
                for (WindseeCheck.Ansicht a : new WindseeCheck.Ansicht[] {japsand, japsandOben}) {
                    Blick bb = WindseeCheck.blick(b, a, B, H);
                    b.standbild(bb, t);
                    double e = b.belichtung().ev();
                    float[] mit = WindseeCheck.fest(b, bb, t, e);
                    b.naessefeld().an = false;
                    float[] ohne = WindseeCheck.fest(b, bb, t, e);
                    b.naessefeld().an = true;
                    WindseeCheck.paar(mit, ohne, B, H, "S10c_" + a.name() + "_" + fall[0] + ".png", f("%s, %s – links mit Nässe (S10c), rechts ohne", a.name(), fall[0]));
                    Naesse.Feld fx = b.naessefeld().aktiv();
                    A("%s %s: Unterschied mit/ohne im Mittel %.4f; Feld %s", a.name(), fall[0], WindseeCheck.mittelAbstand(mit, ohne), fx == null ? "keins" : f("%d gültig, %d nass", fx.gueltig, fx.nass));
                }
            }
        }
        // Hallig nach Landunter (Sturmflut, 25.10., 16:00 MEZ): Gras nass
        Szenario st = WindseeCheck.szenario(sz, "sturm");
        double tLu = ts(st, "2026-10-25T15:00:00Z");
        WindseeCheck.Ansicht hallig = new WindseeCheck.Ansicht("Hallig_Landunter", 468292, 6047691, 2.0, 80, -10, 60);
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(st);
            Blick bl = WindseeCheck.blick(b, hallig, B, H);
            b.standbild(bl, tLu);
            double e = b.belichtung().ev();
            float[] mit = WindseeCheck.fest(b, bl, tLu, e);
            b.naessefeld().an = false;
            float[] ohne = WindseeCheck.fest(b, bl, tLu, e);
            b.naessefeld().an = true;
            WindseeCheck.paar(mit, ohne, B, H, "S10c_Hallig_Landunter.png", "Hallig 40 min nach dem Landunter – links mit Nässe (S10c), rechts ohne");
            Naesse.Feld fx = b.naessefeld().aktiv();
            double dm = WindseeCheck.mittelAbstand(mit, ohne);
            pruefe(fx != null && fx.gueltig > 0 && dm > 0, "Hallig nach Landunter: das Feld kennt das Wasser von vorhin, das Bild ändert sich", f("Feld %s; Unterschied im Mittel %.4f", fx == null ? "keins" : f("%d gültig, %d nass", fx.gueltig, fx.nass), dm), "> 0");
        }
        // Befund B19: Sturmflut mit Seegang, 08:44, Blick vom Japsand nach Osten – an und aus
        Szenario se = WindseeCheck.szenario(sz, "seegang");
        double tB = ts(se, "2026-10-25T07:44:36Z");
        WindseeCheck.Ansicht b19 = new WindseeCheck.Ansicht("B19", 466300, 6047300, 8, 91, -20, 55);
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(se);
            Blick bl = WindseeCheck.blick(b, b19, B, H);
            b.standbild(bl, tB);
            double e = b.belichtung().ev();
            float[] alle = WindseeCheck.fest(b, bl, tB, e);
            b.uferfeld().an = false;
            float[] ohneBand = WindseeCheck.fest(b, bl, tB, e);
            b.uferfeld().an = true;
            b.naessefeld().an = false;
            float[] ohneNaesse = WindseeCheck.fest(b, bl, tB, e);
            b.naessefeld().an = true;
            int m0 = b.wasserbild().mess;
            b.wasserbild().mess = m0 | 4096;
            float[] ohneFilm = WindseeCheck.fest(b, bl, tB, e);
            b.wasserbild().mess = m0;
            vier(new float[][] {alle, ohneBand, ohneNaesse, ohneFilm}, B, H, "S10c_B19.png", "B19 Sturmflut mit Seegang 08:44, Japsand nach Osten: alles | ohne Uferband | ohne Nässe | ohne Film im Tal");
            A("B19: Unterschied ohne Uferband %s; ohne Nässe %s; ohne Film %s (je Viertel: links oben, rechts oben, links unten, rechts unten)",
                    viertel(alle, ohneBand, B, H), viertel(alle, ohneNaesse, B, H), viertel(alle, ohneFilm, B, H));
            pruefe(true, "B19 an und aus gerechnet (Bild S10c_B19.png)", "siehe Auskunft", "Befund");
        }
        // Kosten in 1080p: Nässe an gegen aus
        double[] k = kosten(sz, rs, tSteig, japsand);
        pruefe(k[1] - k[0] <= KOSTEN_MS, "Kosten der Nässe je Bild in 1080p (ms; seit SF209 A Ziel ≤ 1,5 in der schlechtesten Ansicht)",
                f("an %.2f, aus %.2f, Unterschied %.2f", k[1], k[0], k[1] - k[0]), "≤ 1,5");
    }

    /**
     * Bildschleife wie {@code SeegangAbnahme.bild} (Fläche des Seegangs an, Zeitraffer 1, feste Belichtung): bis die Fläche
     * steht (höchstens 400 Bilder zu dt), dann je Bild an (Messschalter wie gesetzt) und aus (MESS_FILM) zur selben Zeit.
     */
    static void laufend(Buehne b, Blick bl, double t0, double ev, double dt, float[][] an, float[][] aus) {
        b.brandung(true);
        b.seegangFlaeche(true);
        b.wasserbild().seegang = true;
        var bel = b.belichtung();
        double eMin = bel.evMin, eMax = bel.evMax;
        bel.evMin = bel.evMax = ev;
        bel.setze(ev);
        com.dan.lauf.Flaechenwart w = b.wart();
        int m0 = b.wasserbild().mess;
        double t = t0;
        for (int i = 0; i < 400; i++) {
            schleife(b, w, bl, t);
            t += dt;
            if (i > 30 && w.bereit() && !w.wechselt()) break;
        }
        for (int i = 0; i < an.length; i++) {
            b.wasserbild().mess = m0;
            schleife(b, w, bl, t);
            an[i] = b.letztesBild();
            b.wasserbild().mess = m0 | 4096;
            schleife(b, w, bl, t);
            aus[i] = b.letztesBild();
            t += dt;
        }
        b.wasserbild().mess = m0;
        bel.evMin = eMin;
        bel.evMax = eMax;
    }

    static void schleife(Buehne b, com.dan.lauf.Flaechenwart w, Blick bl, double t) {
        w.zeitraffer(1);
        w.vorBild(bl, t, System.nanoTime());
        b.bildzeiten(bl, t, 1, true);
        w.nachBild();
    }

    static String staende(Naesse.Feld f) {
        int n = 0;
        for (boolean b : f.staende) if (b) n++;
        return n + " von " + f.staende.length;
    }

    /** Szenenzeit (s, Zeit der Quelle) zu einem Zeitpunkt. */
    static double ts(Szenario s, String utc) throws Exception {
        try (Archivquelle q = new Archivquelle(s.archiv.toPath())) {
            return (Instant.parse(utc).toEpochMilli() - q.start.toEpochMilli()) / 1000.0;
        }
    }

    /** Mittlere Änderung der Leuchtdichte von Augenblick zu Augenblick in der unteren Hälfte, bezogen auf ihr Mittel. */
    static double flackern(float[][] p, int B, int H) {
        double s = 0, m = 0;
        int n = 0;
        for (int i = 0; i + 1 < p.length; i++)
            for (int y = H / 2; y < H; y++)
                for (int x = 0; x < B; x++) {
                    int k = 4 * (y * B + x);
                    double a = 0.2126 * p[i][k] + 0.7152 * p[i][k + 1] + 0.0722 * p[i][k + 2], b = 0.2126 * p[i + 1][k] + 0.7152 * p[i + 1][k + 1] + 0.0722 * p[i + 1][k + 2];
                    if (Double.isNaN(a) || Double.isNaN(b)) continue;
                    s += Math.abs(a - b);
                    m += a;
                    n++;
                }
        return n == 0 ? 0 : s / Math.max(1e-9, m);
    }

    static String viertel(float[] a, float[] b, int B, int H) {
        StringBuilder sb = new StringBuilder();
        for (int q = 0; q < 4; q++) {
            double s = 0;
            int n = 0;
            for (int y = (q / 2) * H / 2; y < (q / 2 + 1) * H / 2; y++)
                for (int x = (q % 2) * B / 2; x < (q % 2 + 1) * B / 2; x++) {
                    int k = 4 * (y * B + x);
                    double d = Math.abs(a[k] - b[k]) + Math.abs(a[k + 1] - b[k + 1]) + Math.abs(a[k + 2] - b[k + 2]);
                    if (Double.isNaN(d)) continue;
                    s += d / 3;
                    n++;
                }
            sb.append(q == 0 ? "" : " | ").append(f("%.4f", s / Math.max(1, n)));
        }
        return sb.toString();
    }

    /** Dauer je Bild (ms) in 1920 × 1080 {aus, an}: im Wechsel, zehn Runden nach zwei zum Anlaufen, Median. */
    static double[] kosten(Szenen sz, Szenario s, double t, WindseeCheck.Ansicht a) throws Exception {
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 1920, 1080)) {
            b.oeffne(s);
            Blick bl = WindseeCheck.blick(b, a, 1920, 1080);
            b.standbild(bl, t);
            b.standbild(bl, t);
            double[][] m = new double[2][10];
            for (int i = 0; i < 10; i++)
                for (int v = 0; v < 2; v++) {
                    b.naessefeld().an = v == 1;
                    // das Feld steht (gleiche Zeit): gemessen wird das Zeichnen, nicht das Rechnen des Felds
                    b.standbild(bl, t);
                    long n0 = System.nanoTime();
                    b.standbild(bl, t);
                    m[v][i] = (System.nanoTime() - n0) / 1e6 / 12;
                }
            b.naessefeld().an = true;
            double[] r = new double[2];
            for (int v = 0; v < 2; v++) {
                Arrays.sort(m[v]);
                r[v] = 0.5 * (m[v][4] + m[v][5]);
            }
            A("Dauer je Bild in 1080p, %s (Median aus 10 Standbildern / 12, im Wechsel): aus %.2f ms (%.2f … %.2f), an %.2f ms (%.2f … %.2f)", a.name(), r[0], m[0][0], m[0][9], r[1], m[1][0], m[1][9]);
            return r;
        }
    }

    static void vier(float[][] p, int B, int H, String name, String titel) throws Exception {
        BufferedImage im = new BufferedImage(2 * B, 2 * H + 20, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        for (int i = 0; i < 4; i++) g.drawImage(WindseeCheck.bild(p[i], B, H), (i % 2) * B, 20 + (i / 2) * H, null);
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        g.drawString(titel, 4, 14);
        g.dispose();
        ImageIO.write(im, "png", new File("docs/status/" + name));
    }

    // ------------------------------------------------------------------ Hilfen

    static double[] quantile(List<Double> l) {
        if (l.isEmpty()) return new double[] {Double.NaN, Double.NaN, Double.NaN};
        double[] a = l.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        return new double[] {a[a.length / 4], a[a.length / 2], a[(int) Math.min(a.length - 1, Math.floor(0.95 * a.length))]};
    }

    static void kopf(String s) {
        System.out.println();
        System.out.println("== " + s);
        zeilen.add("== " + s);
    }

    static void A(String fmt, Object... a) {
        String z = f(fmt, a);
        System.out.println("  info   " + z);
        zeilen.add("info " + z);
    }

    static void pruefe(boolean ok, String was, String ist, String soll) {
        steine++;
        if (!ok) verstoesse++;
        String z = (ok ? "  ok     " : "  FEHLT  ") + was + ": " + ist + "  [" + soll + "]";
        System.out.println(z);
        zeilen.add(z);
    }

    static String f(String fmt, Object... a) { return String.format(Locale.GERMAN, fmt, a); }
}
