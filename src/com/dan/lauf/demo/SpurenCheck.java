package com.dan.lauf.demo;

import com.dan.core.gitter.Gitter;
import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Puffer;
import com.dan.core.raum.Blick;
import com.dan.core.szene.Bauten;
import com.dan.core.szene.Naesse;
import com.dan.core.szene.Tonereignisse;
import com.dan.core.szene.Uferband;
import com.dan.lauf.Archivquelle;
import com.dan.lauf.Buehne;
import com.dan.lauf.Naessefeld;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.lauf.Uferfeld;
import com.dan.lauf.Uferton;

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
 * Prüfung von S10d (Seegang Werkbuch 122): Spuren und Ton am Ufer, dazu A46 (die Höhe der Wellen im Netz nach der Tiefe).
 * <ol>
 * <li><b>Formeln (Java):</b> Teek-Band und Schlickfilm ({@link Naesse#teek}, {@link Naesse#schlickfilm}), Windschatten hinter
 * einer Wand ({@link Uferfeld#schutz}) gegen die Formel, Häuser als Raster, die Packung des Faktors der Tiefe im Scheitel,
 * der Ton am Ufer ({@link Uferton}) an einem flachen und einem steilen Strand (Klatschen und Glucksen selbst prüft
 * das Steuerhaus: lauf kennt soundscape nicht).</li>
 * <li><b>Karte gegen Prozessor:</b> {@code spurenprobe.comp} (Windschatten, Trübungssaum aus {@code uferband.glsl}) gegen
 * Java an 4096 Orten.</li>
 * <li><b>Im Bild:</b> A46 am Japsand (Film im Tal mit und ohne Begrenzung, Bildschleife), Höchststand im Feld gegen das
 * Archiv, Teek und Schlickfilm nach dem Landunter, Windschatten an der Hanswarft, Trübungssaum, Schaumstreifen (Sturm;
 * unter Bft 7 bitgleich), Ton am Ufer in der Bildschleife, Kosten in 1080p.</li>
 * </ol>
 * Aufruf: {@code --szenen <Hooge.szenen>} [{@code --teil 1,2,3}]. Attest: {@code docs/status/S10d_Spuren.md}.
 */
public final class SpurenCheck {
    static int steine, verstoesse;
    static final List<String> zeilen = new ArrayList<>();
    /** Messschalter des Wassers (wasser.glsl). */
    static final int MESS_FILM = 4096, MESS_TIEFE = 8192, MESS_SCHUTZ = 16384, MESS_SAUM = 32768, MESS_STREIFEN = 65536;

    public static void main(String[] args) throws Exception {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen", teile = "1,2,3";
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
            if (args[i].equals("--teil") && i + 1 < args.length) teile = args[++i];
        }
        long n0 = System.nanoTime();
        new File("docs/status").mkdirs();
        System.out.println("SpurenCheck – S10d, Naesse " + Naesse.VERSION + ", Uferton " + Uferton.VERSION);
        if (teile.contains("1")) teil1();
        if (teile.contains("2")) teil2();
        if (teile.contains("3")) teil3(Szenen.lies(new File(datei)));
        String schluss = String.format(Locale.GERMAN, "%d Prüfsteine, %s. Laufzeit %.0f s.", steine, verstoesse == 0 ? "alles in Ordnung" : verstoesse + " Verstöße", (System.nanoTime() - n0) / 1e9);
        System.out.println();
        System.out.println(schluss);
        if (teile.equals("1,2,3")) {
            StringBuilder sb = new StringBuilder("# S10d Spuren und Ton – Attest\n\n").append(Instant.now()).append("\n\n```\n");
            for (String z : zeilen) sb.append(z).append('\n');
            sb.append("```\n\n").append(schluss).append('\n');
            java.nio.file.Files.writeString(new File("docs/status/S10d_Spuren.md").toPath(), sb.toString(), StandardCharsets.UTF_8);
        }
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ Teil 1: Formeln

    static void teil1() {
        kopf("Teil 1 – Formeln");
        // Teek: Band auf der Linie (ohne Versatz, u = 0,5), Ränder, Streu seewärts, nicht unter dem Ruhewasser
        double tb = 0.05, hT = 1.5, r = 0.2, eta0 = 0.3, hb = 0.5 * Naesse.TEEK_BREITE;
        double mitte = Naesse.teek(hT + r, hT, r, tb, eta0, 0.5);
        double rand = Naesse.teek(hT + r + tb * (hb + 0.26), hT, r, tb, eta0, 0.5);
        double streu = Naesse.teek(hT + r - tb * 1.5, hT, r, tb, eta0, 0.5);
        double unter = Naesse.teek(hT + r, hT, r, tb, hT - 0.05, 0.5);
        double versatz = Naesse.teek(hT + r - tb * Naesse.TEEK_UNRUHE, hT, r, tb, eta0, 1.0);
        pruefe(mitte == 1 && rand == 0 && streu > 0.05 && streu <= 0.15 && unter == 0 && versatz == 1,
                "Teek-Linie: 1 auf der Linie z = hT + R, 0 jenseits von ± (B/2 + 0,25 m), dünne Streu seewärts (höchstens 0,15), keine, wo der Höchststand nicht 0,1 m über dem Ruhewasser liegt; mit u = 1 um die Unruhe seewärts verschoben",
                f("Linie %.2f, Rand %.2f, Streu 1,5 m seewärts %.3f, Höchststand am Ruhewasser %.2f, versetzt %.2f", mitte, rand, streu, unter, versatz), "1 / 0 / 0,05–0,15 / 0 / 1");
        // Breite des Bands waagerecht (Dichte > 0,5) auf 1:20 und 1:2
        for (double t2 : new double[] {0.05, 0.5}) {
            double von = Double.NaN, bis = Double.NaN;
            for (int i = -400; i <= 400; i++) {
                double d = i * 0.005, v = Naesse.teek(hT + r + t2 * d, hT, r, t2, eta0, 0.5);
                if (v > 0.5 && Double.isNaN(von)) von = d;
                if (v > 0.5) bis = d;
            }
            A("Teek auf tan β %.2f: Band (Dichte > 0,5) waagerecht von %+.2f bis %+.2f m (%.2f m breit, senkrecht %.3f m)", t2, von, bis, bis - von, t2 * (bis - von));
        }
        double sG = Naesse.schlickfilm(1.0, 1.6, 0.4, 0), sW = Naesse.schlickfilm(1.0, 1.6, 0.4, 1), sT = Naesse.schlickfilm(0.3, 1.6, 0.4, 0), sN = Naesse.schlickfilm(1.0, 1.01, 0.4, 0);
        pruefe(Math.abs(sG - Naesse.SCHLICKFILM) < 1e-9 && sW == 0 && sT == 0 && sN == 0, "Schlickfilm: auf Gras 0,6 m unter dem Höchststand voll, auf Watt keiner, unter dem Ruhewasser keiner, 1 cm unter dem Höchststand keiner",
                f("Gras %.3f, Watt %.3f, unter Wasser %.3f, knapp %.3f", sG, sW, sT, sN), f("%.2f / 0 / 0 / 0", Naesse.SCHLICKFILM));
        // Windschatten hinter einer Wand (4 m über dem Wasser, Wind nach Osten)
        int n = 200;
        double dx = 2;
        float[] z = new float[n * n], e0 = new float[n * n];
        for (int c = 0; c < n * n; c++) {
            int i = c % n;
            boolean wand = i >= 40 && i <= 45;
            z[c] = wand ? 4f : -1f;
            e0[c] = wand ? Float.NaN : 0f;
        }
        float[] sch = Uferfeld.schutz(z, e0, null, n, dx, 10, 0, false);
        double dmax = 0;
        int geprueft = 0;
        for (int i = 46; i < n; i++) {
            double x = (i - 45) * dx, soll = 0.15 + 0.85 * Uferband.smooth(2, 25, x / 4.0);
            if (x > Uferfeld.SCHUTZ_WEIT) soll = 1;
            dmax = Math.max(dmax, Math.abs(sch[i + n * 100] - soll));
            geprueft++;
        }
        double luv = 1;
        for (int i = 0; i < 40; i++) luv = Math.min(luv, sch[i + n * 100]);
        float[] still = Uferfeld.schutz(z, e0, null, n, dx, 0.2, 0, false);
        double minStill = 1;
        for (float v : still) minStill = Math.min(minStill, v);
        pruefe(dmax < 1e-6 && luv == 1 && minStill == 1, "Windschatten hinter einer Wand 4 m über dem Wasser (Wind nach Osten): U/U₀ = 0,15 + 0,85 · glatt(2, 25, x/H); im Luv und bei Windstille 1",
                f("größter Unterschied %.1e über %d Zellen; Luv %.2f; still %.2f; bei 2 H %.3f, 10 H %.3f, 20 H %.3f", dmax, geprueft, luv, minStill,
                        sch[45 + 4 + n * 100], sch[45 + 20 + n * 100], sch[45 + 40 + n * 100]), "< 1e-6, 1, 1");
        // Häuser als Raster
        Bauten.Gebaeude g = new Bauten.Gebaeude();
        g.first = 9.5f;
        g.huelle[0] = 10; g.huelle[1] = -30; g.huelle[2] = 20; g.huelle[3] = -20;      // Ost 1010–1020, Nord 2020–2030
        Bauten bt = new Bauten(1000, 2000, List.of(g), new float[0]);
        float[] hr = Uferfeld.hausRaster(bt, 1000, 2000, 2, 20);
        int drin = 0, falsch = 0;
        for (int j = 0; j < 20; j++)
            for (int i = 0; i < 20; i++) {
                double o = 1000 + (i + 0.5) * 2, no = 2000 + (j + 0.5) * 2;
                boolean soll = o >= 1010 && o <= 1020 && no >= 2020 && no <= 2030;
                float v = hr[i + 20 * j];
                if (soll && v == 9.5f) drin++;
                else if (soll != !Float.isNaN(v)) falsch++;
            }
        pruefe(drin == 25 && falsch == 0, "Häuser als Raster (Hülle 10 × 10 m, Zellen 2 m): First in den Zellen der Hülle", f("%d Zellen mit First, %d falsch", drin, falsch), "25 / 0");
        // Packung des Faktors der Tiefe im Scheitel (netz.comp → netz.vert)
        double fehler = 0;
        for (double art : new double[] {0, 0.5, 1})
            for (int k = 0; k <= 1000; k++) {
                double sT2 = k / 1000.0;
                float w = (float) (art + 2 * Math.round(1000 * sT2));
                float qt = (float) Math.floor(0.5f * w + 1e-3f);
                fehler = Math.max(fehler, Math.max(Math.abs((w - 2 * qt) - art), Math.abs(qt / 1000f - sT2)));
            }
        pruefe(fehler < 1e-6, "A46: Art und Faktor der Tiefe in einem float (Art + 2 · round(1000 s)) zurückgewonnen", f("größter Fehler %.1e", fehler), "< 1e-6");
        // der Ton am Ufer an einem flachen (1:20) und einem steilen (1:3) Strand, Hs 0,4 m, Tp 5 s, Wellen von Westen
        for (double t2 : new double[] {0.05, 0.33}) {
            Uferband.Feld fe = Uferfeld.rechne(strandQuelle(t2), 500020, 6000000, 0, Uferfeld.N, Uferfeld.DX, null, false);
            Uferton ut = new Uferton();
            Tonereignisse te = new Tonereignisse();
            double[] wind = {6, 0};
            for (int i = 0; i <= 1800; i++) ut.bild(fe, 500020, 6000000, 1000 + i / 30.0, 1, wind, te);
            int s1 = ut.schwappen, k1 = ut.klatschen, g1 = ut.glucksen, st = ut.stellen().size();
            Uferton ut2 = new Uferton();
            for (int i = 0; i <= 600; i++) ut2.bild(fe, 500020, 6000000, 1000 + i * 2.0, 60, wind, te);
            int gerafft = ut2.schwappen + ut2.klatschen + ut2.glucksen;
            boolean ok = t2 < 0.1 ? s1 > 5 && k1 == 0 : k1 > 5 && g1 > 0;
            pruefe(ok && gerafft == 0 && st > 0 && s1 + k1 + g1 < 60 * 8, f("Ton am Ufer, Strand 1:%.0f, 60 s bei 30 Bildern/s", 1 / t2),
                    f("%d Stellen; Schwappen %d, Klatschen %d, Glucksen %d; bei Zeitraffer 60: %d", st, s1, k1, g1, gerafft),
                    t2 < 0.1 ? "Schwappen > 5, kein Klatschen; gerafft 0" : "Klatschen > 5, Glucksen > 0; gerafft 0");
        }
    }

    /** Ein gerader Strand mit der Neigung tb, Linie bei Ost 500000, Wasser im Westen auf 0 m, Hs 0,4 m, Tp 5 s von Westen. */
    static Uferfeld.Quelle strandQuelle(double tb) {
        return new Uferfeld.Quelle() {
            @Override public float eta(double o, double n) { return hoehe(o, n) < 0 ? 0f : Float.NaN; }
            @Override public float hoehe(double o, double n) { return (float) Math.max(-3, (o - 500000) * tb); }
            @Override public double[] see(double o, double n) { return new double[] {0.4, 5, 1, 0}; }
        };
    }

    // ------------------------------------------------------------------ Teil 2: Karte gegen Prozessor

    static void teil2() throws Exception {
        kopf("Teil 2 – uferband.glsl (Windschatten, Trübungssaum) gegen Java");
        // ein Strand 1:20 mit einer Wand (Deich) quer im Wasser, Wind nach Osten
        Uferfeld.Quelle q = new Uferfeld.Quelle() {
            @Override public float eta(double o, double n) { return hoehe(o, n) < 0 ? 0f : Float.NaN; }
            @Override public float hoehe(double o, double n) {
                if (o > 499860 && o < 499866 && Math.abs(n - 6000000) < 60) return 3f;
                return (float) Math.max(-3, (o - 500000) * 0.05);
            }
            @Override public double[] see(double o, double n) { return new double[] {0.4, 5, 1, 0}; }
            @Override public double[] wind() { return new double[] {12, 1}; }
        };
        Uferband.Feld fe = Uferfeld.rechne(q, 499900, 6000000, 0, Uferfeld.N, Uferfeld.DX, null, false);
        double ao = 499903.7, an = 6000002.1, t = 1234.5;
        Uferband.Kopf k = fe.kopf(ao, an, t, 12, 1);
        int n = 4096;
        try (Geraet g = new Geraet()) {
            Konto kk = g.konto("Spurenprobe", 64L << 20);
            Kernel.Bindung P = Kernel.Bindung.PUFFER;
            try (Kernel kp = Kernel.lade(g, "/com/dan/lauf/demo/spurenprobe.comp", 16, null, P, P, P);
                 Puffer feld = Puffer.speicher(g, kk, "Probe Spuren", Uferband.KOPF + 4L * fe.zellen.length);
                 Puffer orte = Puffer.speicher(g, kk, "Probe Spuren, Orte", 16L * n);
                 Puffer aus = Puffer.speicher(g, kk, "Probe Spuren, Aus", 16L * n)) {
                ByteBuffer bb = ByteBuffer.allocateDirect(Uferband.KOPF + 4 * fe.zellen.length).order(ByteOrder.nativeOrder());
                Uferband.kopfSchreiben(bb, fe, k, t, ao, an);
                for (float v : fe.zellen) bb.putFloat(v);
                bb.flip();
                feld.schreibe(bb, 0);
                float[] o = new float[4 * n];
                java.util.Random r = new java.util.Random(1963);
                for (int i = 0; i < n; i++) {
                    o[4 * i] = (float) (-200 + 300 * r.nextDouble());
                    o[4 * i + 1] = (float) (-150 + 300 * r.nextDouble());
                    o[4 * i + 2] = (float) (0.05 + 0.6 * r.nextDouble());
                }
                orte.schreibe(o);
                Ablauf a = new Ablauf(g, g.grafik);
                ByteBuffer p = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
                p.putInt(0, n);
                a.rechne("Probe Spuren", kp, kp.satz(feld, orte, aus), p, Kernel.gruppen(n, 64), 1, 1,
                        Ablauf.und(Ablauf.liest(Ablauf.RECHNEN, feld, orte), Ablauf.schreibt(aus)));
                g.grafik.einmal(c -> a.aufnehmen(c, null));
                float[] res = aus.floats(4 * n);
                int gleichS = 0, gleichT = 0, lee = 0, saum = 0;
                double maxS = 0, maxT = 0;
                for (int i = 0; i < n; i++) {
                    double js = Uferband.schutz(k, o[4 * i], o[4 * i + 1]);
                    double[] w = Uferband.feld(k, o[4 * i], o[4 * i + 1]);
                    double jt = 0;
                    if (w != null && w[7] >= 0.02) {
                        double h = Math.max(o[4 * i + 2], 0.05), H = Math.min(w[7], 0.78 * h), ub = 0.5 * H * Math.sqrt(9.81 / h);
                        jt = 120 * Uferband.smooth(0.15, 0.6, ub) * (1 - Uferband.smooth(0.6, 1.6, o[4 * i + 2] / w[7]))
                                * (1 - Uferband.smooth(0.06, 0.15, w[2])) * Uferband.smooth(0.02, 0.2, o[4 * i + 2]);   // seit L8g: steil, Linie
                    }
                    if (Math.abs(js - res[4 * i]) <= 1e-4) gleichS++; else maxS = Math.max(maxS, Math.abs(js - res[4 * i]));
                    if (Math.abs(jt - res[4 * i + 1]) <= 0.05) gleichT++; else maxT = Math.max(maxT, Math.abs(jt - res[4 * i + 1]));
                    if (js < 0.5) lee++;
                    if (jt > 1) saum++;
                }
                pruefe(gleichS >= 0.999 * n && lee > 0, "Windschatten auf der Karte gleich Java (4096 Orte)", f("%d gleich (≤ 1e-4), größter Unterschied der übrigen %.2e; %d Orte im Lee (U/U₀ < 0,5)", gleichS, maxS, lee), "≥ 99,9 %, Lee > 0");
                pruefe(gleichT >= 0.999 * n && saum > 0, "Trübungssaum auf der Karte gleich Java (4096 Orte)", f("%d gleich (≤ 0,05 g/m³), größter Unterschied der übrigen %.3f; %d Orte mit Saum", gleichT, maxT, saum), "≥ 99,9 %, Saum > 0");
            }
        }
    }

    // ------------------------------------------------------------------ Teil 3: im Bild

    static void teil3(Szenen sz) throws Exception {
        kopf("Teil 3 – im Bild");
        int B = 960, H = 540;
        Szenario rs = WindseeCheck.szenario(sz, "ruhigsee");
        double tSteig = NaesseCheck.ts(rs, "2026-10-30T11:29:00Z");
        WindseeCheck.Ansicht japsand = new WindseeCheck.Ansicht("Japsand_Luv", 466300, 6047300, 6, 91, -8, 55);
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(rs);
            Blick bl = WindseeCheck.blick(b, japsand, B, H);
            b.standbild(bl, tSteig);
            double ev = b.belichtung().ev();
            // A46: Film im Tal mit und ohne Begrenzung der Höhe im Netz (Auge wie NaesseCheck vor der Kante des Japsands)
            double ow = 466300;
            for (; ow > 464000; ow -= 10) {
                double[] wa = b.wasserUndSeegang(ow, 6047300);
                if (!Double.isNaN(wa[0]) && wa[0] - b.gelaende.hoehe(ow, 6047300, 1) > 0.3) break;
            }
            WindseeCheck.Ansicht vorKante = new WindseeCheck.Ansicht("Japsand_vor_der_Kante", ow - 120, 6047300, 8, 91, -6, 55);
            Blick blK = WindseeCheck.blick(b, vorKante, B, H);
            int m0 = b.wasserbild().mess;
            float[][] an = laufend(b, blK, tSteig - 20, ev, 0.1, 4, new int[] {m0, m0 | MESS_FILM, m0 | MESS_TIEFE, m0 | MESS_TIEFE | MESS_FILM});
            int filmMit = 0, filmOhne = 0, wechselMit = 0, wechselOhne = 0;
            for (int i = 0; i < 4; i++)
                for (int px = 0; px < B * H; px++) {
                    boolean fm = unterschied(an[4 * i], an[4 * i + 1], px) > 1e-3, fo = unterschied(an[4 * i + 2], an[4 * i + 3], px) > 1e-3;
                    if (fm) filmMit++;
                    if (fo) filmOhne++;
                    // der Teil, der von Bild zu Bild springt (B20: flackert): Film jetzt, im nächsten Augenblick nicht, oder umgekehrt
                    if (i < 3) {
                        if (fm != (unterschied(an[4 * i + 4], an[4 * i + 5], px) > 1e-3)) wechselMit++;
                        if (fo != (unterschied(an[4 * i + 6], an[4 * i + 7], px) > 1e-3)) wechselOhne++;
                    }
                }
            float[][] mitT = {an[0], an[4], an[8], an[12]}, ohneT = {an[2], an[6], an[10], an[14]};
            double flM = NaesseCheck.flackern(mitT, B, H), flO = NaesseCheck.flackern(ohneT, B, H);
            NaesseCheck.vier(new float[][] {an[0], an[4], an[2], an[6]}, B, H, "S10d_A46_Japsand.png", "A46 Japsand vor der Kante, Pegel −0,3 m steigend, Netz der Clipmap: oben Höhe der Wellen nach der Tiefe (zwei Bilder, 0,1 s), unten wie vorher");
            A("A46: Bildpunkte, die der Film im Tal deckt (vier Augenblicke): mit Begrenzung %d, ohne %d; Änderung der Leuchtdichte von Bild zu Bild mit %.4f, ohne %.4f", filmMit, filmOhne, flM, flO);
            A("A46: Grund, der von Bild zu Bild auftaucht oder verschwindet (der Film im Tal wechselt, drei Wechsel): mit Begrenzung %d, ohne %d Bildpunkte (Auskunft: das flache Wasser liegt mit der Begrenzung auf den Rippeln)", wechselMit, wechselOhne);
            pruefe(filmMit > 0 || filmOhne > 0, "A46: das Netz zeichnet mit der Höhe des Grunds aus der Clipmap des Geländes (Film im Tal mit und ohne gerechnet)", f("Film mit %d, ohne %d Bildpunkte", filmMit, filmOhne), "gerechnet; Bewertung in der App");
            b.seegangFlaeche(false);
            b.wasserbild().mess = m0;
            // Trübungssaum: an und aus (vor der Kante des Japsands, Blick über das flache Wasser auf das Ufer, steigend)
            b.standbild(blK, tSteig);
            b.standbild(blK, tSteig);
            double evK = b.belichtung().ev();
            float[] mitK = WindseeCheck.fest(b, blK, tSteig, evK);
            b.wasserbild().mess = m0 | MESS_SAUM;
            float[] ohneK = WindseeCheck.fest(b, blK, tSteig, evK);
            b.wasserbild().mess = m0;
            double[] br = braun(mitK, ohneK, B * H);
            com.dan.core.szene.Uferband.Feld ufK = b.uferfeld().aktiv();
            WindseeCheck.paar(mitK, ohneK, B, H, "S10d_Saum_Japsand.png", "Vor der Kante des Japsands, steigend – links mit Trübungssaum (S10d), rechts ohne");
            pruefe(br[0] > 0 && br[1] > br[2], "Trübungssaum (vor der Kante des Japsands): Bildpunkte, die sich ändern, und dort mehr Rot gegen Blau (brauner)",
                    f("%.0f Bildpunkte; (R − B)/(R + B) mit %.4f, ohne %.4f; Feld des Uferbands %s", br[0], br[1], br[2], ufK == null ? "keins" : ufK.gueltig + " Zellen"), "> 0, brauner");
            b.standbild(bl, tSteig);
            float[] mit = WindseeCheck.fest(b, bl, tSteig, ev);
            // Schaumstreifen unter Bft 7: bitgleich
            b.wasserbild().mess = m0 | MESS_STREIFEN;
            float[] ohneSt = WindseeCheck.fest(b, bl, tSteig, ev);
            b.wasserbild().mess = m0;
            pruefe(Arrays.equals(mit, ohneSt), "Schaumstreifen bei Wind unter Bft 7 (Ruhiger Tag): an und aus bitgleich", Arrays.equals(mit, ohneSt) ? "gleich" : "verschieden", "bitgleich");
            // Ton am Ufer in der Bildschleife (Zeitraffer 1, 20 s): Ufer des Japsands nah am Auge
            WindseeCheck.Ansicht tonA = new WindseeCheck.Ansicht("Japsand_Ufer", ow + 15, 6047300, 1.7, 91, -10, 55);
            Blick blT = WindseeCheck.blick(b, tonA, B, H);
            ton(b, blT, tSteig, ev);
        }
        // Sturmflut: Höchststand gegen das Archiv, Teek und Schlickfilm nach dem Landunter, Windschatten, Schaumstreifen
        Szenario st = WindseeCheck.szenario(sz, "sturm");
        double tLu = NaesseCheck.ts(st, "2026-10-25T15:00:00Z");
        WindseeCheck.Ansicht hallig = new WindseeCheck.Ansicht("Hallig_Landunter", 468292, 6047691, 2.0, 80, -10, 60);
        WindseeCheck.Ansicht warft = new WindseeCheck.Ansicht("Hanswarft_Lee", 471050, 6046750, 3.0, 225, -6, 60);
        // das Landunter der Sturmflut im Archiv kommt am Abend (Fenne trocken bis 22 Uhr, 23:30 UTC rund 0,9 m Wasser)
        double tHw = NaesseCheck.ts(st, "2026-10-25T23:30:00Z");
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(st);
            Blick bl = WindseeCheck.blick(b, hallig, B, H);
            b.standbild(bl, tLu);
            double ev = b.belichtung().ev();
            Naesse.Feld f = b.naessefeld().aktiv();
            // Höchststand gegen das Archiv an zwanzig Orten des Felds, wo das Wasser in den Proben stand
            double[] vgl = hochGegenArchiv(b, st, f, tLu);
            // die Flut des Felds (Uferfeld.flut, wie für η₀ seit S10c) gibt einer nassen Zelle den Stand des Nachbarn, der sie zuerst
            // erreicht, auch wenn er etwas tiefer liegt: Abweichung höchstens das Gefälle des Höchststands über wenige Zellen [G: 2 cm]
            pruefe(vgl[0] >= 10 && vgl[1] <= 0.02, "Höchststand im Feld (25 h, Proben alle 30 min, je Block bilinear, geflutet) gegen dieselbe Rechnung ohne Flut aus der Quelle des Bilds an nassen Orten",
                    f("%.0f Orte, größter Unterschied %.4f m; Feld %.0f ms, %d Proben gelesen", vgl[0], vgl[1], f == null ? -1 : f.ms, b.naessefeld().probenGelesen()), "≥ 10 Orte, ≤ 2 cm (Flut)");
            if (f != null) {
                int staffel = 0, mitR = 0, hz = 0;
                for (int c = 0; c < f.n * f.n; c++) {
                    float h1 = f.zellen[Naesse.WERTE * c + Naesse.HOCH], h2 = f.zellen[Naesse.WERTE * c + Naesse.HOCH2];
                    if (h1 > Naesse.NIE / 2) hz++;
                    if (h1 > Naesse.NIE / 2 && h2 > Naesse.NIE / 2 && h2 < h1 - Naesse.TEEK_STAFFEL) staffel++;
                    if (f.zellen[Naesse.WERTE * c + Naesse.AUFLAUF] > 0.01f) mitR++;
                }
                A("Feld (A48, A55): %d Zellen mit Höchststand, %d mit zweiter Linie (letzte Tide 0,15 m tiefer), %d mit Auflauf über 1 cm", hz, staffel, mitR);
            }
            float[] mit = WindseeCheck.fest(b, bl, tLu, ev);
            b.gelaendebild().spurenAn = false;
            float[] ohne = WindseeCheck.fest(b, bl, tLu, ev);
            b.gelaendebild().spurenAn = true;
            double dm = WindseeCheck.mittelAbstand(mit, ohne);
            int teek = geaendert(mit, ohne, B * H);
            WindseeCheck.paar(mit, ohne, B, H, "S10d_Hallig_Spuren.png", "Hallig 40 min nach dem Landunter – links mit Teek-Linie und Schlickfilm (S10d), rechts ohne");
            pruefe(teek > 0, "Teek-Linie und Schlickfilm nach dem Landunter (Westspitze): Bildpunkte, die sich ändern", f("%d Bildpunkte (%.2f %%), Unterschied im Mittel %.4f", teek, 100.0 * teek / (B * H), dm), "> 0");
            // die Teek-Linie aus der Nähe: vom Deich der Westspitze nach Westen hinunter (Hochwasser 12:30 UTC rund 2,1 m NHN)
            WindseeCheck.Ansicht deich = new WindseeCheck.Ansicht("Westspitze_Deich", 468292, 6047691, 3.0, 259, -18, 60);
            Blick blD = WindseeCheck.blick(b, deich, B, H);
            b.standbild(blD, tLu);
            double evD = b.belichtung().ev();
            float[] mitD = WindseeCheck.fest(b, blD, tLu, evD);
            b.gelaendebild().spurenAn = false;
            float[] ohneD = WindseeCheck.fest(b, blD, tLu, evD);
            b.gelaendebild().spurenAn = true;
            WindseeCheck.paar(mitD, ohneD, B, H, "S10d_Westspitze_Teek.png", "Deich der Westspitze nach Westen, 15:00 UTC (Hochwasser 12:30) – links mit Teek-Linie und Schlickfilm (S10d), rechts ohne");
            A("Westspitze, Deich nach Westen: %d Bildpunkte anders (%.2f %%)", geaendert(mitD, ohneD, B * H), 100.0 * geaendert(mitD, ohneD, B * H) / (B * H));
            // Windschatten zum Hochwasser an der Hanswarft (Sturm aus Südwest)
            Blick blW = WindseeCheck.blick(b, warft, B, H);
            b.standbild(blW, tHw);
            b.standbild(blW, tHw);
            double evW = b.belichtung().ev();
            Uferband.Feld uf = b.uferfeld().aktiv();
            int[] lee = lee(uf);
            int m0 = b.wasserbild().mess;
            float[] mitS = WindseeCheck.fest(b, blW, tHw, evW);
            b.wasserbild().mess = m0 | MESS_SCHUTZ;
            float[] ohneS = WindseeCheck.fest(b, blW, tHw, evW);
            b.wasserbild().mess = m0 | MESS_STREIFEN;
            float[] ohneSt = WindseeCheck.fest(b, blW, tHw, evW);
            b.wasserbild().mess = m0;
            WindseeCheck.paar(mitS, ohneS, B, H, "S10d_Hanswarft_Windschatten.png", "Hanswarft im Landunter (23:30 UTC), von Nordosten im Lee – links mit Windschatten (S10d), rechts ohne");
            WindseeCheck.paar(mitS, ohneSt, B, H, "S10d_Hanswarft_Streifen.png", "Hanswarft im Landunter (23:30 UTC), von Nordosten – links mit Schaumstreifen (S10d), rechts ohne");
            A("Windschatten im Bild: mittlerer Unterschied %.2e (nachts: das Bild ist dunkel)", WindseeCheck.mittelAbstand(mitS, ohneS));
            double[] wind = {b.wasserbild().u10, b.wasserbild().v10};
            A("Wind am Auge %.1f m/s aus %.0f°", Math.hypot(wind[0], wind[1]), (Math.toDegrees(Math.atan2(-wind[0], -wind[1])) + 360) % 360);
            pruefe(lee[1] > 0, "Windschatten im Landunter an der Hanswarft (23:30 UTC): Zellen mit U/U₀ < 0,5 im Feld",
                    f("%d Zellen im Windschatten (U/U₀ < 1), davon %d im Lee (< 0,5); im Bild von Nordosten %d Bildpunkte anders", lee[0], lee[1], geaendert(mitS, ohneS, B * H)), "> 0");
            int streifen = geaendert(mitS, ohneSt, B * H);
            pruefe(Math.hypot(wind[0], wind[1]) < 13.9 ? streifen == 0 : streifen > 0, "Schaumstreifen zum Hochwasser der Sturmflut (ab Bft 7)", f("%d Bildpunkte anders", streifen), "> 0 ab 13,9 m/s, sonst 0");
        }
        // Kosten in 1080p: S10d an gegen aus
        double[] k = kosten(sz, rs, tSteig, japsand);
        pruefe(k[1] - k[0] <= 0.5, "Kosten von S10d je Bild in 1080p (ms; Standbild: ohne das Netz der Clipmap)", f("an %.2f, aus %.2f, Unterschied %.2f", k[1], k[0], k[1] - k[0]), "≤ 0,5 [G]");
    }

    /** Bildschleife (Fläche des Seegangs an, Zeitraffer 1, feste Belichtung), dann je Augenblick ein Bild je Messschalter. */
    static float[][] laufend(Buehne b, Blick bl, double t0, double ev, double dt, int n, int[] masken) {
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
            NaesseCheck.schleife(b, w, bl, t);
            t += dt;
            if (i > 30 && w.bereit() && !w.wechselt()) break;
        }
        float[][] o = new float[n * masken.length][];
        for (int i = 0; i < n; i++) {
            for (int m = 0; m < masken.length; m++) {
                b.wasserbild().mess = masken[m];
                NaesseCheck.schleife(b, w, bl, t);
                o[i * masken.length + m] = b.letztesBild();
            }
            t += dt;
        }
        b.wasserbild().mess = m0;
        bel.evMin = eMin;
        bel.evMax = eMax;
        return o;
    }

    /** Ton am Ufer in der Bildschleife: 20 s zu 10 Bildern/s, Zeitraffer 1. */
    static void ton(Buehne b, Blick bl, double t0, double ev) {
        b.seegangFlaeche(true);
        com.dan.lauf.Flaechenwart w = b.wart();
        long vor = b.tonEreignisse.letzte();
        long s0 = b.tonEreignisse.zahl(Tonereignisse.SCHWAPPEN), k0 = b.tonEreignisse.zahl(Tonereignisse.KLATSCHEN), g0 = b.tonEreignisse.zahl(Tonereignisse.GLUCKSEN);
        double t = t0;
        for (int i = 0; i < 200; i++) {
            NaesseCheck.schleife(b, w, bl, t);
            b.uferTon(bl, b.wasserbild().zeit, 1);
            t += 0.1;
        }
        long s = b.tonEreignisse.zahl(Tonereignisse.SCHWAPPEN) - s0, k = b.tonEreignisse.zahl(Tonereignisse.KLATSCHEN) - k0, g = b.tonEreignisse.zahl(Tonereignisse.GLUCKSEN) - g0;
        double naechst = 1e9;
        for (Tonereignisse.Ereignis e : b.tonEreignisse.seit(vor)) naechst = Math.min(naechst, Math.hypot(e.ost() - bl.ost, e.nord() - bl.nord));
        Uferband.Feld uf = b.uferfeld().aktiv();
        pruefe(s + k + g > 0 && s + k + g <= 20 * 10, "Ton am Ufer in der Bildschleife (Japsand, 20 s, Zeitraffer 1)",
                f("Schwappen %d, Klatschen %d, Glucksen %d; %d Stellen; nächstes Ereignis %.0f m vom Ohr; Feld %s", s, k, g, b.uferton.stellen().size(), naechst, uf == null ? "keins" : uf.gueltig + " Zellen"), "> 0, höchstens 10/s");
        b.seegangFlaeche(false);
    }

    /**
     * Höchststand im Feld gegen dieselbe Rechnung aus der Quelle des Bilds (je Ort das erste Gitter in der Folge der Reihe,
     * das feinste zuerst; je Block das Höchste je Zelle, am Ort je Block bilinear über die nassen Zellen, dann das Höchste):
     * {Orte, größter Unterschied}.
     */
    static double[] hochGegenArchiv(Buehne b, Szenario s, Naesse.Feld f, double t) throws Exception {
        if (f == null || b.bild() == null) return new double[] {0, Double.NaN};
        com.dan.lauf.Bild.Quelle q = b.bild().quelle;
        List<Gitter> gl = q.gitter();
        Integer[] ord = new Integer[gl.size()];
        for (int k = 0; k < ord.length; k++) ord[k] = k;
        Arrays.sort(ord, (x, y) -> Double.compare(gl.get(x).dx, gl.get(y).dx));
        double[] zs = q.zeiten();
        long mBis = (long) Math.floor(t / Naesse.TEEK_SCHRITT), mVon = (long) Math.ceil((t - Naesse.TEEK_FENSTER) / Naesse.TEEK_SCHRITT);
        long bVon = Math.floorDiv(mVon, Naesse.TEEK_BLOCK), bBis = Math.floorDiv(mBis, Naesse.TEEK_BLOCK);
        java.util.Map<Integer, List<float[]>> bloeckeJe = new java.util.HashMap<>();
        int orte = 0;
        double dmax = 0;
        java.util.Random r = new java.util.Random(25);
        for (int v = 0; v < 4000 && orte < 20; v++) {
            int ci = 20 + r.nextInt(f.n - 40), cj = 20 + r.nextInt(f.n - 40), c = ci + f.n * cj;
            double o = f.x0 + (ci + 0.5) * f.dx, n = f.y0 + (cj + 0.5) * f.dx;
            int k3 = -1;
            for (int k : ord) {
                Gitter g = gl.get(k);
                if (g.lage != Gitter.Lage.UTM) continue;
                double x = (o - g.x0) / g.dx - 0.5, y = (n - g.y0) / g.dy - 0.5;
                if (x < -0.5 || y < -0.5 || x > g.nx - 0.5 || y > g.ny - 0.5) continue;
                k3 = k;
                break;
            }
            if (k3 < 0) continue;
            Gitter g = gl.get(k3);
            final int kk = k3;
            List<float[]> bloecke = bloeckeJe.computeIfAbsent(kk, key -> {
                int z = g.zellen();
                float[] e = new float[z], h = new float[z], age = new float[z];
                List<float[]> l = new ArrayList<>();
                for (long bl = bVon; bl <= bBis; bl++) {
                    float[] bm = new float[z];
                    Arrays.fill(bm, Float.NaN);
                    for (long m = bl * Naesse.TEEK_BLOCK; m <= Math.min(mBis, bl * Naesse.TEEK_BLOCK + Naesse.TEEK_BLOCK - 1); m++) {
                        double ts = m * Naesse.TEEK_SCHRITT;
                        double tn = WindseeCheck.naechste(zs, ts);
                        if (Math.abs(tn - ts) > 0.5 * Naesse.TEEK_SCHRITT || !q.stand(tn, kk, e, h, age)) continue;
                        for (int cc = 0; cc < z; cc++) {
                            boolean nass = age[cc] > 0 || age[cc] == 0 && h[cc] > 0;
                            if (nass && !Float.isNaN(e[cc]) && (Float.isNaN(bm[cc]) || e[cc] > bm[cc])) bm[cc] = e[cc];
                        }
                    }
                    l.add(bm);
                }
                return l;
            });
            double x = (o - g.x0) / g.dx - 0.5, y = (n - g.y0) / g.dy - 0.5;
            int i0 = (int) Math.floor(x), j0 = (int) Math.floor(y);
            double soll = Double.NaN;
            boolean alle = true;
            for (float[] bm : bloecke) {
                double s2 = 0, w2 = 0;
                for (int d = 0; d < 4; d++) {
                    int i = i0 + (d & 1), j = j0 + (d >> 1);
                    if (i < 0 || j < 0 || i >= g.nx || j >= g.ny) { alle = false; continue; }
                    float val = bm[i + g.nx * j];
                    if (Float.isNaN(val)) continue;
                    double wv = ((d & 1) == 0 ? 1 - (x - i0) : x - i0) * ((d >> 1) == 0 ? 1 - (y - j0) : y - j0);
                    s2 += wv * val;
                    w2 += wv;
                }
                if (w2 > 1e-9 && (Double.isNaN(soll) || s2 / w2 > soll)) soll = s2 / w2;
            }
            float fh = f.zellen[Naesse.WERTE * c + Naesse.HOCH];
            // nur Orte, deren Gelände (2 m) unter dem Höchststand lag (sonst gilt die Flut von nebenan) und wo das Feld nichts von
            // den Zeiten zurück darüber legt
            if (!alle || Double.isNaN(soll) || fh <= Naesse.NIE / 2) continue;
            if (!(b.gelaende.hoehe(o, n, Naessefeld.DX) < soll - 0.01)) continue;
            boolean lagHoeher = false;
            for (int k = 0; k < Naesse.K; k++) lagHoeher |= f.zellen[Naesse.WERTE * c + k] > soll + 1e-4;
            if (lagHoeher) continue;
            dmax = Math.max(dmax, Math.abs(fh - soll));
            orte++;
        }
        return new double[] {orte, dmax};
    }

    /** {Zellen im Windschatten (U/U₀ < 1), davon im Lee (U/U₀ < 0,5)} im Feld des Uferbands. */
    static int[] lee(Uferband.Feld f) {
        if (f == null) return new int[] {0, 0};
        int nn = f.n * f.n, schatten = 0, lee = 0;
        if (f.zellen.length < Uferband.WERTE * nn + nn) return new int[] {0, 0};
        for (int c = 0; c < nn; c++) {
            float v = f.zellen[Uferband.WERTE * nn + c];
            if (v < 0.999f) schatten++;
            if (v < 0.5f) lee++;
        }
        return new int[] {schatten, lee};
    }

    /** Dauer je Bild (ms) in 1920 × 1080 {aus, an}: alle Teile von S10d (außer dem Netz) aus gegen an, Median aus zehn. */
    static double[] kosten(Szenen sz, Szenario s, double t, WindseeCheck.Ansicht a) throws Exception {
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 1920, 1080)) {
            b.oeffne(s);
            Blick bl = WindseeCheck.blick(b, a, 1920, 1080);
            b.standbild(bl, t);
            b.standbild(bl, t);
            int m0 = b.wasserbild().mess;
            double[][] m = new double[2][10];
            for (int i = 0; i < 10; i++)
                for (int v = 0; v < 2; v++) {
                    boolean an = v == 1;
                    b.wasserbild().mess = an ? m0 : m0 | MESS_TIEFE | MESS_SCHUTZ | MESS_SAUM | MESS_STREIFEN;
                    b.gelaendebild().spurenAn = an;
                    b.standbild(bl, t);
                    long n0 = System.nanoTime();
                    b.standbild(bl, t);
                    m[v][i] = (System.nanoTime() - n0) / 1e6 / 12;
                }
            b.wasserbild().mess = m0;
            b.gelaendebild().spurenAn = true;
            double[] r = new double[2];
            for (int v = 0; v < 2; v++) {
                Arrays.sort(m[v]);
                r[v] = 0.5 * (m[v][4] + m[v][5]);
            }
            A("Dauer je Bild in 1080p, %s (Median aus 10 Standbildern / 12, im Wechsel): aus %.2f ms (%.2f … %.2f), an %.2f ms (%.2f … %.2f)", a.name(), r[0], m[0][0], m[0][9], r[1], m[1][0], m[1][9]);
            return r;
        }
    }

    // ------------------------------------------------------------------ Hilfen

    static double unterschied(float[] a, float[] b, int px) {
        return Math.abs(a[4 * px] - b[4 * px]) + Math.abs(a[4 * px + 1] - b[4 * px + 1]) + Math.abs(a[4 * px + 2] - b[4 * px + 2]);
    }

    static int geaendert(float[] a, float[] b, int n) {
        int z = 0;
        for (int px = 0; px < n; px++) {
            double d = unterschied(a, b, px);
            if (d > 1e-4 && !Double.isNaN(d)) z++;
        }
        return z;
    }

    /** {geänderte Bildpunkte, (R − B)/(R + B) dort mit, ohne}. */
    static double[] braun(float[] mit, float[] ohne, int n) {
        double z = 0, rm = 0, ro = 0;
        for (int px = 0; px < n; px++) {
            double d = unterschied(mit, ohne, px);
            if (!(d > 1e-4)) continue;
            z++;
            rm += (mit[4 * px] - mit[4 * px + 2]) / Math.max(1e-6, mit[4 * px] + mit[4 * px + 2]);
            ro += (ohne[4 * px] - ohne[4 * px + 2]) / Math.max(1e-6, ohne[4 * px] + ohne[4 * px + 2]);
        }
        return new double[] {z, z > 0 ? rm / z : 0, z > 0 ? ro / z : 0};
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
