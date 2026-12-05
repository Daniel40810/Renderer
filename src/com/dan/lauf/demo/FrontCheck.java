package com.dan.lauf.demo;

import com.dan.core.gitter.Gitter;
import com.dan.core.raum.Blick;
import com.dan.core.szene.Spiegel;
import com.dan.core.szene.Spiegelbild;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Seit L8f (Seegang Werkbuch 124): die Front des Wassers unter der Zelle ({@link Spiegelbild#FRONT}, {@code wasser.glsl}
 * frontAm). Befund (Daniel, 04.12.): beim Landunter läuft die Wasserlinie über flachem Land, das ganz unter dem Spiegel
 * liegt, in Treppen von 20 und 40 m – den Kanten und Mitten der Zellen von G3 (der Saum aus C1b reicht bis zur Mitte der
 * trockenen Zelle).
 * <ol>
 * <li><b>Regel (Java):</b> eine Treppe nasser Zellen (Diagonale) im Gitter zu 20 m; die Linie, an der das Wasser endet,
 * je Zeile alle 0,5 m: längste gerade Strecke und größter Sprung mit und ohne Front; Reichweite in die trockene und in
 * die nasse Zelle; einheitliche Blöcke bitgleich wie ohne Front; das Rauschen in seinen Grenzen.</li>
 * <li><b>Im Bild:</b> die Ansicht des Befunds (Lesezeichen 9: Sturmflut mit Seegang, 25.10., 11:23:56 UTC, Westspitze von
 * oben) mit und ohne Front, dazu ohne Spuren (S10d), ohne Nässe (S10c), ohne Uferband (S10b) – zeichnen sie die Treppe
 * nach? Der Strand am Japsand (Ruhiger Tag mit Seegang, steigend) mit und ohne Front.</li>
 * <li><b>Zellkarte (seit L8g):</b> die Westspitze des Befunds von oben, 240 × 240 m zu 0,5 m: Wasser, Land, Gelände unter dem
 * Spiegel eines nassen Nachbarn ohne Wasser („Loch“), Kanten der Zellen von G3 mit Bauwerk und Schwelle; je Zelle mit Loch
 * der Grund.</li>
 * </ol>
 * Aufruf: {@code --szenen <Hooge.szenen>} [{@code --teil 1,2,3}]. Attest: {@code docs/status/L8f_Front.md}.
 */
public final class FrontCheck {
    static int steine, verstoesse;
    static final List<String> zeilen = new ArrayList<>();
    static final double O0 = 468_000, N0 = 6_047_000;

    public static void main(String[] args) throws Exception {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen", teile = "1,2,3";
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
            if (args[i].equals("--teil") && i + 1 < args.length) teile = args[++i];
        }
        long n0 = System.nanoTime();
        new File("docs/status").mkdirs();
        System.out.println("FrontCheck – L8f, Front des Wassers unter der Zelle");
        if (teile.contains("1")) teil1();
        if (teile.contains("2")) teil2(Szenen.lies(new File(datei)));
        if (teile.contains("3")) teil3(Szenen.lies(new File(datei)));
        if (teile.contains("4")) teil4(Szenen.lies(new File(datei)));
        String schluss = String.format(Locale.GERMAN, "%d Prüfsteine, %s. Laufzeit %.0f s.", steine, verstoesse == 0 ? "alles in Ordnung" : verstoesse + " Verstöße", (System.nanoTime() - n0) / 1e9);
        System.out.println();
        System.out.println(schluss);
        if (teile.equals("1,2,3")) {
            StringBuilder sb = new StringBuilder("# L8f Front – Attest\n\n").append(Instant.now()).append("\n\n```\n");
            for (String z : zeilen) sb.append(z).append('\n');
            sb.append("```\n\n").append(schluss).append('\n');
            java.nio.file.Files.writeString(new File("docs/status/L8f_Front.md").toPath(), sb.toString(), StandardCharsets.UTF_8);
        }
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ Teil 1: Regel

    static final int N = 40;
    static final double DX = 20;

    /** Ein Gitter 40 × 40 zu 20 m, nass (Spiegel 2 m) unterhalb der Treppe i + j < 40, das Auge in der Mitte. */
    static Spiegelbild treppe(boolean front) {
        Gitter g = Gitter.utm("Treppe", 32, O0, N0, DX, N, N);
        Spiegel sp = new Spiegel(g);
        float[] eta = new float[g.zellen()];
        boolean[] nass = new boolean[g.zellen()];
        for (int j = 0; j < N; j++)
            for (int i = 0; i < N; i++) {
                nass[i + N * j] = i + j < N;
                eta[i + N * j] = nass[i + N * j] ? 2f : 1f;
            }
        sp.stand(0, eta, nass);
        boolean alt = Spiegelbild.FRONT;
        Spiegelbild.FRONT = front;
        try {
            return new Spiegelbild(List.of(sp), O0 + 0.5 * N * DX + 0.3, N0 + 0.5 * N * DX + 0.7, 0);
        } finally {
            Spiegelbild.FRONT = alt;
        }
    }

    /** Wasser am Ort (Ost, Nord in UTM)? */
    static boolean wasser(Spiegelbild sb, double ost, double nord) { return !Float.isNaN(sb.etaBildUtm(ost, nord, null)); }

    /**
     * Je Zeile (Nord alle 0,5 m über 240 m in der Mitte) die Linie, an der das Wasser von Westen her endet (erster Ort ohne
     * Wasser, Schritt 0,25 m); dazu die längste gerade Strecke (gleiche Linie in Folge, m) und der größte Sprung (m).
     */
    static double[] linie(Spiegelbild sb) {
        int zeilenN = 480;
        double[] x = new double[zeilenN];
        for (int k = 0; k < zeilenN; k++) {
            double nord = N0 + 280 + 0.5 * k + 0.25;
            // die Treppe: nass bis i + j < 40; in dieser Zeile endet sie um Ost O0 + (40 − j) · 20
            double ost = O0 + 200;
            while (ost < O0 + 800 && wasser(sb, ost, nord)) ost += 0.25;
            x[k] = ost - O0;
        }
        double lauf = 0, laengste = 0, sprung = 0;
        int raster = 0;
        for (int k = 0; k < zeilenN; k++) {
            double m = x[k] % (0.5 * DX);
            if (m < 0.3 || m > 0.5 * DX - 0.3) raster++;
            if (k == 0) continue;
            double d = Math.abs(x[k] - x[k - 1]);
            sprung = Math.max(sprung, d);
            lauf = d < 1e-9 ? lauf + 0.5 : 0;
            laengste = Math.max(laengste, lauf);
        }
        return new double[] {laengste, sprung, (double) raster / zeilenN};
    }

    static void teil1() {
        kopf("Teil 1 – Regel (Java): Treppe nasser Zellen zu 20 m, Spiegel 2 m");
        Spiegelbild ohne = treppe(false), mit = treppe(true);
        double[] lo = linie(ohne), lm = linie(mit);
        pruefe(lo[0] >= 9 && lo[2] > 0.95, "Befund: ohne Front läuft die Linie in Treppen der halben Zellen (Saum bis zur Mitte)",
                f("gerade Strecken bis %.1f m, Sprünge bis %.2f m; %.0f %% der Zeilen enden auf einer Kante oder Mitte der Zellen", lo[0], lo[1], 100 * lo[2]), "≥ 9 m, > 95 %");
        pruefe(lm[0] <= 4 && lm[2] < 0.2, "Mit Front: keine geraden Strecken über 4 m, die Linie folgt nicht dem Raster [G]",
                f("gerade Strecken bis %.1f m, Sprünge bis %.2f m (Auskunft); %.1f %% der Zeilen auf Kante oder Mitte", lm[0], lm[1], 100 * lm[2]), "≤ 4 m, < 20 % (Zufall: 6 %)");
        // Reichweite: an einer geraden Kante liegt die Front von 0,15 Zellen in der nassen bis 0,45 in der trockenen Zelle; in
        // den Ecken rundet sie ab (nasse Ecke bis 0,31, trockene Ecke bis 0,48); Orte alle 1 m über 400 × 400 m
        double weitTrocken = 0, weitNass = 0;
        int trockenMit = 0, nassOhne = 0, einheitlich = 0, gleich = 0;
        for (int b = 0; b < 400; b++)
            for (int a = 0; a < 400; a++) {
                double ost = O0 + 200 + a + 0.37, nord = N0 + 200 + b + 0.61;
                int i = (int) Math.floor((ost - O0) / DX), j = (int) Math.floor((nord - N0) / DX);
                boolean zn = i + j < N;
                double ux = (ost - O0) / DX - i, uy = (nord - N0) / DX - j;
                // Abstand zur Kante der Treppe (in Zellen) in der eigenen Zelle: nass – zur Ost- oder Nordkante, wenn dort trocken
                double d;
                if (zn) d = Math.min(i + 1 + j < N ? 9 : 1 - ux, i + j + 1 < N ? 9 : 1 - uy);
                else d = Math.min(i - 1 + j < N ? ux : 9, i + j - 1 < N ? uy : 9);
                boolean w = wasser(mit, ost, nord);
                if (!zn && w) { trockenMit++; weitTrocken = Math.max(weitTrocken, d); }
                if (zn && !w) { nassOhne++; weitNass = Math.max(weitNass, d); }
                // einheitlicher Block (Ort mehr als eine halbe Zelle + 1 m von jeder Kante der Treppe): wie ohne Front
                double bx = (ost - O0) / DX - 0.5, by = (nord - N0) / DX - 0.5;
                int i0 = (int) Math.floor(bx), j0 = (int) Math.floor(by);
                boolean e00 = i0 + j0 < N, e11 = i0 + 1 + j0 + 1 < N, e10 = i0 + 1 + j0 < N, e01 = i0 + j0 + 1 < N;
                if (e00 == e11 && e00 == e10 && e00 == e01) {
                    einheitlich++;
                    float x = ohne.etaBildUtm(ost, nord, null), y = mit.etaBildUtm(ost, nord, null);
                    if (Float.floatToIntBits(x) == Float.floatToIntBits(y)) gleich++;
                }
            }
        pruefe(weitTrocken <= 0.48 && trockenMit > 0, "Wasser in trockenen Zellen höchstens 0,48 Zellen von der nassen Seitenzelle (Saum, nie über die Mitte)", f("%d Orte, am weitesten %.2f Zellen", trockenMit, weitTrocken), "≤ 0,48");
        pruefe(weitNass <= 0.32, "Kein Wasser in nassen Zellen höchstens 0,32 Zellen vor der trockenen (Ecken)", f("%d Orte, am weitesten %.2f Zellen", nassOhne, weitNass), "≤ 0,32");
        pruefe(einheitlich > 0 && gleich == einheitlich, "Einheitliche Blöcke (ganz nass oder ganz trocken): bitgleich wie ohne Front", f("%d von %d gleich", gleich, einheitlich), "alle");
        // das Rauschen: in ± FRONT_RAUSCH, Mittel nahe 0, auf Gittern zu 10 und 4 m (bei 20 m Zellen)
        double lo2 = 1, hi = -1, sum = 0;
        int n = 0;
        for (int k = 0; k < 200000; k++) {
            float ux = (float) ((k % 1000) * 0.0137), uy = (float) ((k / 1000) * 0.0291);
            float r = Spiegelbild.rausch(731, 417, ux, uy);
            lo2 = Math.min(lo2, r);
            hi = Math.max(hi, r);
            sum += r;
            n++;
        }
        pruefe(lo2 >= -Spiegelbild.FRONT_RAUSCH && hi <= Spiegelbild.FRONT_RAUSCH && Math.abs(sum / n) < 0.03, "Rauschen der Front in ± 0,3, im Mittel nahe 0",
                f("von %.3f bis %.3f, Mittel %.4f", lo2, hi, sum / n), "± 0,3; |Mittel| < 0,03");
        // stetig über die Zelle des Auges: dieselbe Stelle, vom Auge in zwei Zellen aus gerechnet, gleich (bis auf float)
        float r1 = Spiegelbild.rausch(10, 20, 1.3f, 0.6f), r2 = Spiegelbild.rausch(11, 20, 0.3f, 0.6f);
        pruefe(Math.abs(r1 - r2) < 1e-5, "Rauschen hängt am Ort, nicht an der Zelle des Auges", f("%.6f gegen %.6f", r1, r2), "< 1e-5");
    }

    // ------------------------------------------------------------------ Teil 2: im Bild

    static void teil2(Szenen sz) throws Exception {
        kopf("Teil 2 – im Bild (Befund 04.12.: Westspitze im Landunter von oben; Japsand)");
        int B = 1280, H = 720;
        Szenario se = WindseeCheck.szenario(sz, "seegang");
        double t9 = NaesseCheck.ts(se, "2026-10-25T11:23:56Z");
        // Lesezeichen 9: Auge 250 m über NHN, Blick 74° nach ONO, 46,6° hinab, Bildwinkel 10,7°
        WindseeCheck.Ansicht lz9 = new WindseeCheck.Ansicht("Lesezeichen_9", 468097.86, 6047560.05, 250, 73.98, -46.55, 10.72);
        boolean alt = Spiegelbild.FRONT;
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(se);
            Blick bl = WindseeCheck.blick(b, lz9, B, H);
            b.standbild(bl, t9);
            b.standbild(bl, t9);
            double ev = b.belichtung().ev();
            int m0 = b.wasserbild().mess;
            Spiegelbild.FRONT = true;
            float[] mit = bildNetz(b, bl, t9, ev);
            boolean altL = Spiegelbild.LOCH;
            Spiegelbild.LOCH = false;
            float[] ohneLoch = bildNetz(b, bl, t9, ev);
            Spiegelbild.LOCH = altL;
            WindseeCheck.paar(mit, ohneLoch, B, H, "L8h_Loch_Westspitze.png", "Lesezeichen 9: Westspitze – links mit Loch aus dem Uferband (L8h), rechts ohne");
            int dL = SpurenCheck.geaendert(mit, ohneLoch, B * H);
            pruefe(dL > 0, "Westspitze: das Loch aus dem Uferband füllt die Kerben hinter den Bauwerkskanten (seit L8h)", f("%d Bildpunkte anders (%.2f %%)", dL, 100.0 * dL / (B * H)), "> 0");
            Spiegelbild.FRONT = false;
            float[] ohne = bildNetz(b, bl, t9, ev);
            b.gelaendebild().spurenAn = false;
            float[] ohneSpuren = bildNetz(b, bl, t9, ev);
            b.gelaendebild().spurenAn = true;
            b.naessefeld().an = false;
            float[] ohneNaesse = bildNetz(b, bl, t9, ev);
            b.naessefeld().an = true;
            b.uferfeld().an = false;
            float[] ohneUfer = bildNetz(b, bl, t9, ev);
            b.uferfeld().an = true;
            b.wasserbild().mess = m0 | SpurenCheck.MESS_SAUM | SpurenCheck.MESS_TIEFE | SpurenCheck.MESS_STREIFEN | SpurenCheck.MESS_SCHUTZ;
            float[] ohneS10dW = bildNetz(b, bl, t9, ev);
            b.wasserbild().mess = m0;
            Spiegelbild.FRONT = true;
            WindseeCheck.paar(mit, ohne, B, H, "L8f_Front_Westspitze.png", "Lesezeichen 9: Westspitze im Landunter, 25.10. 11:24 UTC, von oben – links mit Front (L8f), rechts ohne (wie bisher)");
            WindseeCheck.paar(ohne, ohneSpuren, B, H, "L8f_Befund_Spuren.png", "ohne Front – links mit Spuren (S10d), rechts ohne");
            WindseeCheck.paar(ohne, ohneNaesse, B, H, "L8f_Befund_Naesse.png", "ohne Front – links mit Nässe (S10c), rechts ohne");
            WindseeCheck.paar(ohne, ohneUfer, B, H, "L8f_Befund_Uferband.png", "ohne Front – links mit Uferband (S10b), rechts ohne");
            WindseeCheck.paar(ohne, ohneS10dW, B, H, "L8f_Befund_S10d_Wasser.png", "ohne Front – links mit Saum, Tiefe, Streifen, Windschatten (S10d im Wasser), rechts ohne");
            int px = B * H;
            int dF = SpurenCheck.geaendert(mit, ohne, px);
            A("Befund, Bildpunkte anders gegen das Bild ohne Front: ohne Spuren %d, ohne Nässe %d, ohne Uferband %d, ohne S10d im Wasser %d (von %d)",
                    SpurenCheck.geaendert(ohne, ohneSpuren, px), SpurenCheck.geaendert(ohne, ohneNaesse, px), SpurenCheck.geaendert(ohne, ohneUfer, px), SpurenCheck.geaendert(ohne, ohneS10dW, px), px);
            pruefe(dF > 0, "Westspitze im Landunter: die Front ändert die Wasserlinie", f("%d Bildpunkte (%.2f %%)", dF, 100.0 * dF / px), "> 0");
        } finally {
            Spiegelbild.FRONT = alt;
            Spiegelbild.LOCH = true;
        }
        // der Strand am Japsand: eine gewöhnliche Wasserlinie, wo das Gelände schneidet
        Szenario rs = WindseeCheck.szenario(sz, "ruhigsee");
        double tSteig = NaesseCheck.ts(rs, "2026-10-30T11:29:00Z");
        WindseeCheck.Ansicht japsand = new WindseeCheck.Ansicht("Japsand_Luv", 466300, 6047300, 6, 91, -8, 55);
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(rs);
            Blick bl = WindseeCheck.blick(b, japsand, B, H);
            b.standbild(bl, tSteig);
            b.standbild(bl, tSteig);
            double ev = b.belichtung().ev();
            Spiegelbild.FRONT = true;
            float[] mit = bildNetz(b, bl, tSteig, ev);
            Spiegelbild.FRONT = false;
            float[] ohne = bildNetz(b, bl, tSteig, ev);
            WindseeCheck.paar(mit, ohne, B, H, "L8f_Front_Japsand.png", "Japsand, Luv, Ruhiger Tag mit Seegang, steigend – links mit Front (L8f), rechts ohne");
            int d = SpurenCheck.geaendert(mit, ohne, B * H);
            A("Japsand (Strand, das Gelände schneidet die Linie): %d Bildpunkte anders (%.2f %%)", d, 100.0 * d / (B * H));
            pruefe(true, "Japsand mit und ohne Front gerechnet (Bild L8f_Front_Japsand.png)", f("%d Bildpunkte anders", d), "Befund");
        } finally {
            Spiegelbild.FRONT = alt;
        }
    }

    // ------------------------------------------------------------------ Teil 3: Zellkarte

    static void teil3(Szenen sz) throws Exception {
        kopf("Teil 3 – Zellkarte der Westspitze (Lesezeichen 9, 25.10. 11:23:56 UTC)");
        float[] neu = null;
        Szenario se = WindseeCheck.szenario(sz, "seegang");
        double t9 = NaesseCheck.ts(se, "2026-10-25T11:23:56Z");
        WindseeCheck.Ansicht lz9 = new WindseeCheck.Ansicht("Lesezeichen_9", 468097.86, 6047560.05, 250, 73.98, -46.55, 10.72);
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 640, 360)) {
            b.oeffne(se);
            Blick bl = WindseeCheck.blick(b, lz9, 640, 360);
            b.standbild(bl, t9);
            b.standbild(bl, t9);
            double ev9 = b.belichtung().ev();
            Spiegelbild sb = b.wasserbild().spiegelbild();
            Spiegel sp = null;
            for (Spiegel x : sb.netze) if (Math.abs(x.gitter.dx - 20) < 1e-6) sp = x;
            if (sp == null) { pruefe(false, "Zellkarte: G3 im Spiegelbild", "nicht gefunden", "G3"); return; }
            // Mitte des Bilds auf dem Boden
            double[] r = bl.strahl(320, 180);
            double mo = bl.ost, mn = bl.nord, mh = bl.hoehe;
            for (int k = 0; k < 4000 && mh > b.gelaendeHoehe(mo, mn); k++) { mo += 0.5 * r[0]; mh += 0.5 * r[1]; mn -= 0.5 * r[2]; }
            A("Mitte des Bilds am Boden: O %.1f, N %.1f, Gelände %.2f m NHN", mo, mn, b.gelaendeHoehe(mo, mn));
            Gitter g = sp.gitter;
            int nx = g.nx, ny = g.ny;
            float s;
            int pa;
            synchronized (sp) { s = sp.gewicht(t9); pa = sp.platzA(); }
            final float sw = s;
            final int pA = pa, pB = 1 - pa;
            final Spiegel spf = sp;
            java.util.function.IntPredicate nass = c -> (sw < 1 && (spf.art[c] & (1 << pA)) != 0) || (sw > 0 && (spf.art[c] & (1 << pB)) != 0);
            java.util.function.IntToDoubleFunction eta = c -> spf.eta[pA][c] + sw * (spf.eta[pB][c] - spf.eta[pA][c]);
            // seit L8h: das Loch aus dem Uferband (wie wasser.glsl: trockene Zelle mit nasser Seitenzelle, Uferband.loch)
            com.dan.core.szene.Uferband.Feld uf = b.uferfeld().aktiv();
            com.dan.core.szene.Uferband.Kopf uk = uf != null ? uf.kopf(bl.ost, bl.nord, t9, 0, 0) : null;
            A("Uferband: %s", uk == null ? "keins" : f("%d × %d Zellen, %d Werte (mit Loch: %s)", uk.nx, uk.ny, uk.zellen.length,
                    uk.zellen.length >= (com.dan.core.szene.Uferband.WERTE + 2) * uk.nx * uk.ny ? "ja" : "nein"));
            int gefuellt = 0;
            List<double[]> gefuelltOrte = new ArrayList<>();
            int W = 480;
            double o0 = Math.floor(mo) - 120, n0 = Math.floor(mn) + 120;
            java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(W, W, java.awt.image.BufferedImage.TYPE_INT_RGB);
            int wasserPx = 0, lochPx = 0, landPx = 0;
            java.util.Map<Integer, double[]> loecher = new java.util.TreeMap<>();
            for (int y = 0; y < W; y++)
                for (int x = 0; x < W; x++) {
                    double o = o0 + 0.5 * x + 0.25, n = n0 - 0.5 * y - 0.25;
                    double z = b.gelaendeHoehe(o, n);
                    float e = sb.etaBildUtm(o, n, null);
                    int i = (int) Math.floor((o - g.x0) / g.dx), j = (int) Math.floor((n - g.y0) / g.dy);
                    int farbe;
                    if (i < 1 || j < 1 || i >= nx - 1 || j >= ny - 1) { im.setRGB(x, y, 0); continue; }
                    int c = i + nx * j;
                    if (Float.isNaN(e) && Spiegelbild.LOCH && uk != null && !nass.test(c) && (nass.test(c - 1) || nass.test(c + 1) || nass.test(c - nx) || nass.test(c + nx))) {
                        double el = com.dan.core.szene.Uferband.loch(uk, o - bl.ost, n - bl.nord);
                        if (!Double.isNaN(el)) { e = (float) el; if (z < e) { gefuellt++; if (gefuelltOrte.size() < 4096 && (x + y) % 3 == 0) gefuelltOrte.add(new double[] {o, n, el}); } }
                    }
                    if (!Float.isNaN(e) && z < e) {
                        wasserPx++;
                        int t = (int) Math.max(60, 200 - 120 * Math.min(1, (e - z) / 1.5));
                        farbe = (30 << 16) | ((t / 2) << 8) | t;
                    } else {
                        double nb = -1e9;
                        int[] nc = {c - 1, c + 1, c - nx, c + nx};
                        for (int m : nc) if (nass.test(m)) nb = Math.max(nb, eta.applyAsDouble(m));
                        if (nass.test(c)) nb = Math.max(nb, eta.applyAsDouble(c));
                        if (Float.isNaN(e) && z < nb) {
                            lochPx++;
                            farbe = 0xff9020;
                            double[] l = loecher.computeIfAbsent(c, k -> new double[] {1e9, -1e9, 0});
                            l[0] = Math.min(l[0], z);
                            l[1] = nb;
                            l[2]++;
                        } else {
                            landPx++;
                            int t = (int) Math.max(40, Math.min(200, 60 + 60 * (z - 1.0)));
                            farbe = ((t / 2) << 16) | (t << 8) | (t / 3);
                        }
                    }
                    // Kanten der Zellen: grau; Bauwerk rot; Schwelle über dem Spiegel des Nachbarn gelb
                    double fx = (o - g.x0) / g.dx - i, fy = (n - g.y0) / g.dy - j;
                    if (fx < 0.025) {
                        boolean bw = (sp.art[c] & Spiegel.WEST) != 0;
                        double sm = Math.max(nass.test(c) ? eta.applyAsDouble(c) : -1e9, nass.test(c - 1) ? eta.applyAsDouble(c - 1) : -1e9);
                        farbe = bw ? 0xff0000 : sp.schwelleW[c] > sm && sm > -1e8 ? 0xffff00 : 0x808080;
                    } else if (fy < 0.025) {
                        boolean bw = (sp.art[c] & Spiegel.SUED) != 0;
                        double sm = Math.max(nass.test(c) ? eta.applyAsDouble(c) : -1e9, nass.test(c - nx) ? eta.applyAsDouble(c - nx) : -1e9);
                        farbe = bw ? 0xff0000 : sp.schwelleS[c] > sm && sm > -1e8 ? 0xffff00 : 0x808080;
                    }
                    im.setRGB(x, y, farbe);
                }
            // Mitte des Bilds
            int cx = (int) ((mo - o0) / 0.5), cy = (int) ((n0 - mn) / 0.5);
            for (int k = -6; k <= 6; k++) {
                if (cx + k >= 0 && cx + k < W && cy >= 0 && cy < W) im.setRGB(cx + k, cy, 0xffffff);
                if (cy + k >= 0 && cy + k < W && cx >= 0 && cx < W) im.setRGB(cx, cy + k, 0xffffff);
            }
            javax.imageio.ImageIO.write(im, "png", new File("docs/status/L8g_Zellkarte_Westspitze.png"));
            A("Zellkarte 240 × 240 m (0,5 m): Wasser %d (davon aus dem Uferband gefüllt %d), Land %d, Loch (Gelände unter dem Spiegel eines nassen Nachbarn, ohne Wasser) %d Bildpunkte; Zellen mit Loch %d",
                    wasserPx, gefuellt, landPx, lochPx, loecher.size());
            int k = 0;
            for (var en : loecher.entrySet()) {
                if (k++ >= 12) break;
                int c = en.getKey(), i = c % nx, j = c / nx;
                double[] l = en.getValue();
                StringBuilder kanten = new StringBuilder();
                int[][] nbs = {{c - 1, 0}, {c + 1, 1}, {c - nx, 2}, {c + nx, 3}};
                String[] nam = {"W", "O", "S", "N"};
                for (int[] nb : nbs) {
                    if (!nass.test(nb[0])) continue;
                    int kc = nb[1] == 0 ? c : nb[1] == 1 ? c + 1 : nb[1] == 2 ? c : c + nx;
                    boolean west = nb[1] < 2;
                    boolean bw = (sp.art[kc] & (west ? Spiegel.WEST : Spiegel.SUED)) != 0;
                    float sch = west ? sp.schwelleW[kc] : sp.schwelleS[kc];
                    kanten.append(f(" %s nass η %.2f, Kante %s, Schwelle %.2f;", nam[nb[1]], eta.applyAsDouble(nb[0]), bw ? "Bauwerk" : "frei", sch));
                }
                A("Loch in Zelle (%d, %d) %s, η %.2f: Gelände ab %.2f m, Spiegel nebenan %.2f, %.0f Bildpunkte;%s", i, j, nass.test(c) ? "nass" : "trocken",
                        eta.applyAsDouble(c), l[0], l[1], l[2], kanten.length() == 0 ? " kein nasser Seitennachbar" : kanten.toString());
            }
            // von oben auf der Karte (Auge 400 m über der Mitte, senkrecht hinab, 240 m breit): mit und ohne Loch
            // Bildwinkel senkrecht: 240 m breit bei 16:9 sind 135 m hoch
            Blick oben = new Blick(mo, mn, 400, 0, -89.9, Math.toDegrees(2 * Math.atan(67.5 / 400))).groesse(640, 360);
            b.standbild(oben, t9);
            b.standbild(oben, t9);
            double evO = b.belichtung().ev();
            float[] mitO = WindseeCheck.fest(b, oben, t9, evO);
            boolean altL = Spiegelbild.LOCH;
            Spiegelbild.LOCH = false;
            float[] ohneO = WindseeCheck.fest(b, oben, t9, evO);
            Spiegelbild.LOCH = altL;
            WindseeCheck.paar(mitO, ohneO, 640, 360, "L8h_Loch_von_oben.png", "Westspitze von oben (240 × 135 m, Norden oben) – links mit Loch aus dem Uferband, rechts ohne");
            int dO = SpurenCheck.geaendert(mitO, ohneO, 640 * 360);
            // der Blick des Befunds (Netz der Clipmap): mit und ohne Loch
            float[] bMit = bildNetz(b, bl, t9, ev9);
            Spiegelbild.LOCH = false;
            float[] bOhne = bildNetz(b, bl, t9, ev9);
            Spiegelbild.LOCH = altL;
            WindseeCheck.paar(bMit, bOhne, 640, 360, "L8i_Loch_Westspitze.png", "Lesezeichen 9: links mit Loch aus dem Uferband, rechts ohne (Gelände ohne Mindesthöhe)");
            int dB = SpurenCheck.geaendert(bMit, bOhne, 640 * 360);
            A("Lesezeichen 9 (640 × 360): mit und ohne Loch %d Bildpunkte anders", dB);
            neu = bMit;
            pruefe(!Spiegelbild.LOCH || dB > 2000, "Seit L8i: das Loch füllt die Kerbe im Blick des Befunds (Gelände ohne Mindesthöhe)", f("%d Bildpunkte anders", dB), "> 2000 [G]");
            A("Von oben auf der Karte: mit und ohne Loch %d Bildpunkte anders (%.2f %%; die Zellkarte erwartet rund %d zu 0,5 m, hier %.2f m je Bildpunkt)", dO, 100.0 * dO / (640 * 360), gefuellt, 240.0 / 640);
            rueckLesen(b, bl, t9, gefuelltOrte);
            // seit L8j Auskunft (L8j: 200 Bildpunkte, Gelände 1,6 … 2,0 m – flacher, als das Uferband auf 2 m auflöst); geprüft wird
            // das Bild (Loch füllt die Kerbe im Blick des Befunds)
            A("Zellkarte der Westspitze (in Java): Loch hinter Bauwerkskanten %d Bildpunkte in %d Zellen, %d gefüllt (vor L8h 1297 in 13 Zellen)", lochPx, loecher.size(), gefuellt);
        }
        // seit L8i: wie bis L8h – das Gelände im Bild mit der Mindesthöhe der Bauwerke (die Dreiecke zwischen Deichlinie und
        // Kantenzug auf der Krone)
        boolean altM = com.dan.render.terrain.Gelaendebild.MINDEST;
        com.dan.render.terrain.Gelaendebild.MINDEST = true;
        try (Buehne b2 = Buehne.ohneFenster(sz.gebiet(), 640, 360)) {
            b2.oeffne(se);
            Blick bl2 = WindseeCheck.blick(b2, lz9, 640, 360);
            b2.standbild(bl2, t9);
            b2.standbild(bl2, t9);
            float[] alt = bildNetz(b2, bl2, t9, b2.belichtung().ev());
            if (neu != null) {
                WindseeCheck.paar(neu, alt, 640, 360, "L8i_Mindesthoehe_Westspitze.png", "Lesezeichen 9: links neu (Gelände ohne Mindesthöhe, mit Loch), rechts wie bis L8h (mit Mindesthöhe)");
                A("Westspitze neu gegen bis L8h: %d Bildpunkte anders", SpurenCheck.geaendert(neu, alt, 640 * 360));
            }
        } finally {
            com.dan.render.terrain.Gelaendebild.MINDEST = altM;
        }
    }

    // ------------------------------------------------------------------ Teil 4: Deiche ohne Mindesthöhe (seit L8k)

    /** Ein Blick des Rundgangs: Name, Szenario, Zeit (UTC), Ansicht. */
    record Deichblick(String name, String szenario, String zeit, WindseeCheck.Ansicht a) {}

    /**
     * Seit L8k (SF211 A, Seegang Werkbuch 126): Rundgang an Deichen und Kanten – je Blick das Bild wie jetzt (Gelände ohne
     * Mindesthöhe, Loch an) gegen wie bis L8h (mit Mindesthöhe, ohne Loch), dazu wie jetzt ohne Loch (zeigt, was das Loch
     * allein tut, etwa Wasser hinter einem Deich, den das Gelände nicht kennt).
     */
    static void teil4(Szenen sz) throws Exception {
        kopf("Teil 4 – Deiche ohne Mindesthöhe (Rundgang)");
        Deichblick[] bl = {
                new Deichblick("Hanswarft_Landunter", "sturm", "2026-10-25T22:30:00Z", new WindseeCheck.Ansicht("Hanswarft_Landunter", 470800, 6046470, 6, 45, 0, 50)),
                new Deichblick("Warften_von_oben", "sturm", "2026-10-25T23:00:00Z", new WindseeCheck.Ansicht("Warften_von_oben", 470650, 6046300, 120, 30, -22, 55)),
                new Deichblick("Hanswarft_Ringdeich_Tag", "sturm", "2026-10-25T13:00:00Z", new WindseeCheck.Ansicht("Hanswarft_Ringdeich_Tag", 470650, 6046300, 60, 30, -25, 45)),
                new Deichblick("Sommerdeich_Westspitze", "ruhig", "2026-10-30T11:50:32Z", new WindseeCheck.Ansicht("Sommerdeich_Westspitze", 468290, 6047690, 4.68, 45.5, 10.53, 55)),
                new Deichblick("Nordkante_Sturm", "sturm", "2026-10-26T00:00:00Z", new WindseeCheck.Ansicht("Nordkante_Sturm", 470338.2, 6047087.96, 94.45, 36.2, -13.96, 50)),
        };
        int B = 960, H = 540;
        boolean altM = com.dan.render.terrain.Gelaendebild.MINDEST, altL = Spiegelbild.LOCH;
        try {
            for (Deichblick d : bl) {
                Szenario s = WindseeCheck.szenario(sz, d.szenario());
                double t = NaesseCheck.ts(s, d.zeit());
                float[] neu, neuOhneLoch, alt;
                double ev;
                com.dan.render.terrain.Gelaendebild.MINDEST = false;
                try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
                    b.oeffne(s);
                    Blick k = WindseeCheck.blick(b, d.a(), B, H);
                    b.standbild(k, t);
                    b.standbild(k, t);
                    ev = b.belichtung().ev();
                    Spiegelbild.LOCH = true;
                    neu = bildNetz(b, k, t, ev);
                    Spiegelbild.LOCH = false;
                    neuOhneLoch = bildNetz(b, k, t, ev);
                }
                com.dan.render.terrain.Gelaendebild.MINDEST = true;
                try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
                    b.oeffne(s);
                    Blick k = WindseeCheck.blick(b, d.a(), B, H);
                    b.standbild(k, t);
                    b.standbild(k, t);
                    Spiegelbild.LOCH = false;
                    alt = bildNetz(b, k, t, ev);
                }
                WindseeCheck.paar(neu, alt, B, H, "L8k_" + d.name() + ".png", d.name() + " (" + d.zeit() + ") – links jetzt (ohne Mindesthöhe, mit Loch), rechts wie bis L8h (mit Mindesthöhe, ohne Loch)");
                int px = B * H, dA = SpurenCheck.geaendert(neu, alt, px), dL = SpurenCheck.geaendert(neu, neuOhneLoch, px);
                A("%s: jetzt gegen bis L8h %d Bildpunkte anders (%.2f %%); das Loch allein %d (%.2f %%)", d.name(), dA, 100.0 * dA / px, dL, 100.0 * dL / px);
            }
        } finally {
            com.dan.render.terrain.Gelaendebild.MINDEST = altM;
            Spiegelbild.LOCH = altL;
        }
        pruefe(true, "Rundgang an Deichen gerechnet (Bilder L8k_*.png)", "s. Auskunft", "Befund");
    }

    /**
     * Seit L8i (Befund B33): das Uferband, wie die Karte es liest, zurück – gegen das zuletzt hochgeladene Feld und das
     * aktive Feld in Java, dazu {@code ufLoch} auf der Karte (lochprobe.comp) gegen {@code Uferband.loch} an den Orten, die
     * die Zellkarte in Java füllt.
     */
    static void rueckLesen(Buehne b, Blick bl, double t, List<double[]> orte) throws Exception {
        b.standbild(bl, t);
        com.dan.render.water.Uferbild ub = b.uferbild();
        if (ub == null || ub.puffer() == null || ub.oben() == null) { A("Rücklesen: kein Uferband auf der Karte"); return; }
        com.dan.core.szene.Uferband.Feld fo = ub.oben(), fa = b.uferfeld().aktiv();
        com.dan.core.gpu.Puffer up = ub.puffer();
        int nn = fo.n * fo.n, W = com.dan.core.szene.Uferband.WERTE, K = com.dan.core.szene.Uferband.KOPF;
        A("Rücklesen: Feld oben %s (%d Werte, Mitte O %.1f N %.1f, Zeit %.0f), aktiv %s (%d Werte); Puffer %d Byte, gebraucht %d",
                fo == fa ? "= aktiv" : "≠ aktiv", fo.zellen.length, fo.ost, fo.nord, fo.zeit, fa == null ? "keins" : "da", fa == null ? 0 : fa.zellen.length,
                up.groesse, K + 4L * fo.zellen.length);
        java.nio.ByteBuffer kb = java.nio.ByteBuffer.allocateDirect(K).order(java.nio.ByteOrder.nativeOrder());
        up.lies(kb, 0);
        int gx = kb.getInt(0), gy = kb.getInt(4), gz = kb.getInt(8);
        float lo = kb.getFloat(16), ln = kb.getFloat(20), lz = kb.getFloat(24), lw = kb.getFloat(28);
        com.dan.core.szene.Uferband.Kopf kj = fo.kopf(bl.ost, bl.nord, t, 0, 0);
        A("Kopf auf der Karte: ufN (%d, %d, %d), ufLage (%.3f, %.3f, %.3f, %.5f); Java für das Auge: Lage (%.3f, %.3f), Zelle %.3f",
                gx, gy, gz, lo, ln, lz, lw, kj.lageOst, kj.lageNord, kj.zelle);
        long bytes = 4L * fo.zellen.length;
        java.nio.ByteBuffer zb = java.nio.ByteBuffer.allocateDirect((int) bytes).order(java.nio.ByteOrder.nativeOrder());
        up.lies(zb, K);
        float[] gzn = new float[fo.zellen.length];
        zb.asFloatBuffer().get(gzn);
        int[] anders = new int[3];
        for (int c = 0; c < gzn.length; c++) {
            if (Float.floatToIntBits(gzn[c]) == Float.floatToIntBits(fo.zellen[c])) continue;
            anders[c < W * nn ? 0 : c < (W + 1) * nn ? 1 : 2]++;
        }
        int lochJ = 0, lochG = 0, nullG = 0;
        for (int c = (W + 1) * nn; c < Math.min(gzn.length, (W + 2) * nn); c++) {
            if (fo.zellen[c] > com.dan.core.szene.Uferband.KEIN_LOCH / 2) lochJ++;
            if (gzn[c] > com.dan.core.szene.Uferband.KEIN_LOCH / 2) lochG++;
            if (gzn[c] == 0f) nullG++;
        }
        A("Zellen auf der Karte gegen das Feld oben: anders in Zellen %d, Windschatten %d, Loch %d; Zellen mit Loch: Java %d, Karte %d (davon 0,0: %d)",
                anders[0], anders[1], anders[2], lochJ, lochG, nullG);
        // ufLoch auf der Karte an den gefüllten Orten der Zellkarte
        int n = orte.size();
        if (n == 0) { A("Rücklesen: keine gefüllten Orte"); return; }
        com.dan.core.gpu.Geraet g = b.geraet();
        com.dan.core.gpu.Konto kk = g.konto("Lochprobe", 16L << 20);
        com.dan.core.gpu.Kernel.Bindung P = com.dan.core.gpu.Kernel.Bindung.PUFFER;
        try (com.dan.core.gpu.Kernel kp = com.dan.core.gpu.Kernel.lade(g, "/com/dan/lauf/demo/lochprobe.comp", 16, null, P, P, P);
             com.dan.core.gpu.Puffer op = com.dan.core.gpu.Puffer.speicher(g, kk, "Lochprobe, Orte", 16L * n);
             com.dan.core.gpu.Puffer ap = com.dan.core.gpu.Puffer.speicher(g, kk, "Lochprobe, Aus", 16L * n)) {
            float[] o = new float[4 * n];
            for (int i = 0; i < n; i++) {
                o[4 * i] = (float) (orte.get(i)[0] - bl.ost);
                o[4 * i + 1] = (float) (orte.get(i)[1] - bl.nord);
            }
            op.schreibe(o);
            com.dan.core.gpu.Ablauf a = new com.dan.core.gpu.Ablauf(g, g.grafik);
            java.nio.ByteBuffer p = java.nio.ByteBuffer.allocateDirect(16).order(java.nio.ByteOrder.nativeOrder());
            p.putInt(0, n);
            a.rechne("Lochprobe", kp, kp.satz(up, op, ap), p, com.dan.core.gpu.Kernel.gruppen(n, 64), 1, 1,
                    com.dan.core.gpu.Ablauf.und(com.dan.core.gpu.Ablauf.liest(com.dan.core.gpu.Ablauf.RECHNEN, up, op), com.dan.core.gpu.Ablauf.schreibt(ap)));
            g.grafik.einmal(c -> a.aufnehmen(c, null));
            float[] r = ap.floats(4 * n);
            int gleich = 0, kein = 0, null0 = 0, sonst = 0, rohKein = 0;
            double jMax = 0;
            String beispiel = "";
            for (int i = 0; i < n; i++) {
                double qo = o[4 * i], qn = o[4 * i + 1];
                double jl = com.dan.core.szene.Uferband.loch(kj, qo, qn);
                float gl = r[4 * i];
                if (r[4 * i + 1] <= -1e29f) rohKein++;
                if (gl <= -1e29f) kein++;
                else if (gl == 0f) null0++;
                else if (!Double.isNaN(jl) && Math.abs(gl - jl) < 1e-3) gleich++;
                else sonst++;
                if (i == n / 2) beispiel = f("Ort (%.1f, %.1f): Karte ufLoch %.3f, roh %.3f, Schutz %.3f, nx %.0f; Java %.3f (Zellkarte %.3f)", qo, qn, gl, r[4 * i + 1], r[4 * i + 2], r[4 * i + 3], jl, orte.get(i)[2]);
            }
            A("ufLoch auf der Karte an %d gefüllten Orten der Zellkarte: gleich Java %d, ohne Wert %d (roh ohne Wert %d), 0,0 %d, anders %d", n, gleich, kein, rohKein, null0, sonst);
            A("Beispiel: %s", beispiel);
        }
        // seit L8i: die Tiefe des Bilds ohne Loch (Standbild) an der Kerbe: Höhe des Treffpunkts auf der Karte gegen das
        // Gelände in Java am selben Ort
        boolean altL0 = Spiegelbild.LOCH;
        Spiegelbild.LOCH = false;
        b.standbild(bl, t);
        b.standbild(bl, t);
        float[] tf = b.tiefe();
        Spiegelbild.LOCH = altL0;
        double[] achse = bl.achse();
        int[][] pz = {{130, 232}, {150, 238}, {170, 244}, {190, 250}, {205, 240}, {200, 225}, {175, 230}, {140, 245}, {185, 236}, {300, 300}, {400, 120}};
        for (int[] pp : pz) {
            int k = pp[1] * 640 + pp[0];
            if (k >= tf.length) continue;
            float tz = tf[k];
            double[] r = bl.strahl(pp[0] + 0.5, pp[1] + 0.5);
            double ra = r[0] * achse[0] + r[1] * achse[1] + r[2] * achse[2];
            double dist = tz > 0 ? bl.nah / tz / ra : Double.NaN;
            double o = bl.ost + dist * r[0], hh = bl.hoehe + dist * r[1], nd = bl.nord - dist * r[2];
            A("Tiefe ohne Loch, Bildpunkt (%d, %d): Treffer O %.1f N %.1f in %.2f m NHN (Abstand %.1f m); Gelände Java dort %.2f m (Schritt 1 m), %.2f m (Schritt 4 m)",
                    pp[0], pp[1], o, nd, hh, dist, b.gelaendeHoehe(o, nd), b.gelaende.hoehe(o, nd, 4));
        }
        // seit L8i: die Kerbe im Bild (640 × 360) – je Bildpunkt der Ort am Boden und was Java und die Karte dort sagen
        Spiegelbild sb = b.wasserbild().spiegelbild();
        Spiegel g3 = null;
        for (Spiegel x : sb.netze) if (Math.abs(x.gitter.dx - 20) < 1e-6) g3 = x;
        int[][] px = {{110, 225}, {130, 232}, {150, 238}, {170, 244}, {190, 250}, {205, 240}, {200, 225}, {160, 222}, {120, 218}, {175, 230}, {140, 245}, {185, 236}};
        float sw;
        int pa;
        synchronized (g3) { sw = g3.gewicht(t); pa = g3.platzA(); }
        for (int[] pp : px) {
            double[] r = bl.strahl(pp[0], pp[1]);
            double o = bl.ost, nd = bl.nord, h = bl.hoehe;
            for (int s = 0; s < 8000 && h > b.gelaendeHoehe(o, nd); s++) { o += 0.1 * r[0]; h += 0.1 * r[1]; nd -= 0.1 * r[2]; }
            // auch der Punkt auf 2,05 m NHN (wo der Strahl den Spiegel träfe)
            double t2 = (bl.hoehe - 2.05) / -r[1];
            double o2 = bl.ost + t2 * r[0], n2 = bl.nord - t2 * r[2];
            double z = b.gelaendeHoehe(o, nd), z2 = b.gelaendeHoehe(o2, n2);
            float e = sb.etaBildUtm(o2, n2, null);
            int i = (int) Math.floor((o2 - g3.gitter.x0) / g3.gitter.dx), j = (int) Math.floor((n2 - g3.gitter.y0) / g3.gitter.dy), c = i + g3.gitter.nx * j;
            final Spiegel gg = g3;
            final float s0 = sw;
            final int pA = pa;
            java.util.function.IntPredicate nass = cc -> (s0 < 1 && (gg.art[cc] & (1 << pA)) != 0) || (s0 > 0 && (gg.art[cc] & (1 << (1 - pA))) != 0);
            boolean seite = nass.test(c - 1) || nass.test(c + 1) || nass.test(c - g3.gitter.nx) || nass.test(c + g3.gitter.nx);
            double lch = com.dan.core.szene.Uferband.loch(kj, o2 - bl.ost, n2 - bl.nord);
            double[] fw = com.dan.core.szene.Uferband.feld(kj, o2 - bl.ost, n2 - bl.nord);
            // die vier Zellen des Uferbands um den Ort: Gelände (aus η₀, Sperre nicht bekannt) – roh: Loch je Zelle
            int nnU = fo.n * fo.n;
            double ux = (o2 - bl.ost - kj.lageOst) / kj.zelle - 0.5, uy = (n2 - bl.nord - kj.lageNord) / kj.zelle - 0.5;
            int cx = (int) Math.floor(ux), cy = (int) Math.floor(uy);
            StringBuilder vier = new StringBuilder();
            for (int q = 0; q < 4; q++) {
                int ii = cx + (q & 1), jj = cy + (q >> 1);
                if (ii < 0 || jj < 0 || ii >= fo.n || jj >= fo.n) continue;
                float v = fo.zellen[(com.dan.core.szene.Uferband.WERTE + 1) * nnU + jj * fo.n + ii];
                float e0 = fo.zellen[com.dan.core.szene.Uferband.WERTE * (jj * fo.n + ii)], sp = fo.zellen[com.dan.core.szene.Uferband.WERTE * (jj * fo.n + ii) + 1];
                vier.append(f(" [%s η₀ %.2f Sp %.2f]", v > -1e29f ? f("%.2f", v) : "–", e0, sp));
            }
            A("Kerbe, Bildpunkt (%d, %d): Boden O %.1f N %.1f Gelände %.2f; auf 2,05 m: O %.1f N %.1f Gelände %.2f, η_Bild %s, G3 (%d, %d) %s%s; Loch Java %s; Feld %s;%s",
                    pp[0], pp[1], o, nd, z, o2, n2, z2, Float.isNaN(e) ? "–" : f("%.2f", e), i, j, nass.test(c) ? "nass" : "trocken", seite ? " mit nasser Seite" : "",
                    Double.isNaN(lch) ? "–" : f("%.2f", lch), fw == null ? "–" : f("η₀ %.2f Sperre %.2f tanβ %.2f", fw[0], fw[1], fw[2]), vier);
        }
    }

    /** Ein Bild mit dem Netz der Clipmap (wie in der App), fester Belichtung, Bildschleife bis zur Ruhe. */
    static float[] bildNetz(Buehne b, Blick bl, double t, double ev) {
        float[][] o = SpurenCheck.laufend(b, bl, t, ev, 0.0, 1, new int[] {b.wasserbild().mess});
        return o[0];
    }

    // ------------------------------------------------------------------ Ausgabe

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
