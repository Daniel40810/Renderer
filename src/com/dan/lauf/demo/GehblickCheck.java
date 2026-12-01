package com.dan.lauf.demo;

import com.dan.core.raum.Blick;
import com.dan.core.szene.Bauten;
import com.dan.core.szene.Gestalt;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Gehblick;
import com.dan.lauf.Gehwelt;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.physics.gang.Geher;
import com.dan.physics.gang.Tempo;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.Instant;
import java.util.Locale;
import java.util.Random;

/**
 * Prüfung des Gehens mit der Bühne und der Karte (HalligHooge Werkbuch 192, 5.7), ohne Fenster:
 * <ul>
 * <li><b>9</b> Ohne Gehen ist das Bild wie vorher: das Standbild einer Ansicht vor und nach einem Gang (absetzen, 3 s
 * gehen, beenden) ist gleich, so genau wie zwei Standbilder hintereinander.</li>
 * <li><b>6, 12</b> Im Landunter (Szenario {@code sturm}, 25.10.2026 23:30 UTC) von der Hanswarft ins Wasser der Bühne:
 * Die Person erreicht das Wasser und geht nicht tiefer als 0,9 m; der Gehblick kostet je Bild höchstens 0,1 ms. Seit FG3
 * nach dem Umherirren gezielt vom Ringdeich nach Südwesten in die Fenne (im Sturm geht die Person langsamer; der Zufall
 * allein erreicht das Wasser nicht mehr sicher).</li>
 * <li><b>13</b> Der steile Blick vor die Füße (1,70 m; −3°, −30°, −60°, −89°) auf Klinker, Asphalt, Fenne, Deich und Warft:
 * Tafeln {@code FG1_Blick_<Belag>.png} und Kennzahlen. Ein Befund; geprüft wird nur, dass ein Bild da ist (kein NaN,
 * nicht schwarz).</li>
 * </ul>
 * <pre>GehblickCheck [--szenen …\Hooge.szenen]</pre>
 */
public final class GehblickCheck {
    static final int B = 480, H = 270;
    static int steine, verstoesse;

    public static void main(String[] args) throws Exception {
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen";
        for (int i = 0; i < args.length; i++) if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
        new File("docs/status").mkdirs();
        Szenen sz = Szenen.lies(new File(datei));
        Szenario ruhig = null, sturm = null;
        for (Szenario x : sz.szenarien()) {
            if (x.schluessel.equals("ruhig")) ruhig = x;
            if (x.schluessel.equals("sturm")) sturm = x;
        }
        Ansicht hw = sz.ansicht("hanswarft");
        long n0 = System.nanoTime();
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(ruhig);
            double t = (Instant.parse("2026-10-30T13:00:00Z").toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            System.out.printf(Locale.GERMAN, "GehblickCheck – %s, 30.10.2026 13:00 UTC, %d × %d%n", ruhig.name, B, H);

            // ---------------------------------------------------------------- 9
            Blick an = new Blick();
            hw.setze(an, b.gelaende, null, null);
            an.groesse(B, H);
            var bel = b.belichtung();
            b.standbild(an, t);
            double ev = bel.ev(), eMin = bel.evMin, eMax = bel.evMax;
            bel.evMin = bel.evMax = ev;
            bel.setze(ev);
            float[] p0 = b.standbild(an, t).clone(), p1 = b.standbild(an, t).clone();
            double zweimal = abstand(p0, p1);
            b.zuFuss(hw.ost, hw.nord, 200, -3, 60);
            Gehblick g = b.gehblick();
            g.vorgabe = new double[] {1, 0, 1};
            Blick lauf = an.kopie();
            for (int i = 0; i < 90; i++) {
                Blick x = g.weiter(1.0 / 30, t, lauf);
                if (x != null) lauf = x;
            }
            double gegangen = g.weg;
            b.zuFussEnde();
            bel.setze(ev);
            float[] p2 = b.standbild(an, t).clone();
            bel.evMin = eMin;
            bel.evMax = eMax;
            double danach = abstand(p0, p2);
            pruefe(b.gehblick() == null && gegangen > 1.5, "FG1: absetzen, 3 s gehen, beenden", String.format(Locale.GERMAN, "%.2f m gegangen, danach kein Gehblick", gegangen), "> 1,5 m (abseits der Wege 0,84 m/s), beendet");
            pruefe(danach <= Math.max(zweimal, 1e-6), "FG1 Prüfstein 9: Standbild der Ansicht „" + hw.name + "“ vor und nach einem Gang (größter Abstand je Kanal)",
                    String.format(Locale.GERMAN, "%.2e (zwei Standbilder hintereinander: %.2e)", danach, zweimal), "nicht größer als zwischen zwei Standbildern");

            // ---------------------------------------------------------------- 13
            Gehwelt w = new Gehwelt(b.gelaende, b.bruecken, Bauten.lies(new File(b.ordner, "bau")), b.gelaendebild().gestalt());
            int[] arten = {Gestalt.KLINKER, Gestalt.ASPHALT, Gestalt.FENNE, Gestalt.DEICH, Gestalt.WARFT};
            double[] neig = {-3, -30, -60, -89};
            System.out.println();
            System.out.println("13 Der steile Blick vor die Füße (1,70 m über dem Boden)");
            for (int art : arten) {
                double[] o = ort(w, art, hw.ost, hw.nord);
                String name = Gestalt.name(art);
                if (o == null) {
                    System.out.println("  info   " + name + ": kein Ort im Umkreis von 800 m um die Hanswarft");
                    continue;
                }
                BufferedImage tafel = new BufferedImage(neig.length * B / 2, H / 2 + 20, BufferedImage.TYPE_INT_RGB);
                Graphics2D gr = tafel.createGraphics();
                gr.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
                StringBuilder zeile = new StringBuilder();
                boolean da = true;
                for (int j = 0; j < neig.length; j++) {
                    Blick bl = new Blick(o[0], o[1], w.boden(o[0], o[1]) + 1.70, 200, neig[j], 60).groesse(B, H);
                    float[] p = b.standbild(bl, t);
                    double[] k = BlickBefund.kennzahlen(p);
                    zeile.append(String.format(Locale.GERMAN, "  %.0f°: Leuchte %.3f, Streuung %.3f", neig[j], k[0], k[1]));
                    da &= k[2] == 0 && k[0] > 0.02;
                    gr.drawImage(BlickBefund.bild(p).getScaledInstance(B / 2, H / 2, java.awt.Image.SCALE_SMOOTH), j * B / 2, 20, null);
                    gr.setColor(Color.YELLOW);
                    gr.drawString(String.format(Locale.GERMAN, "%.0f°", neig[j]), j * B / 2 + 4, 33);
                    if (neig[j] == -60) ImageIO.write(BlickBefund.bild(p), "png", new File("docs/status/FG1_Blick_" + name + "_60.png"));
                }
                gr.setColor(Color.WHITE);
                gr.drawString(String.format(Locale.GERMAN, "%s bei %.0f %.0f – Auge 1,70 m über dem Boden", name, o[0], o[1]), 4, 14);
                gr.dispose();
                ImageIO.write(tafel, "png", new File("docs/status/FG1_Blick_" + name + ".png"));
                pruefe(da, "FG1 Prüfstein 13: " + name + String.format(Locale.GERMAN, " (%.0f %.0f) – ein Bild in jeder Neigung (kein NaN, nicht schwarz)", o[0], o[1]), zeile.toString().strip(), "Befund, keine Grenze der Streuung");
            }
        }

        // -------------------------------------------------------------------- 6, 12 im Landunter
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(sturm);
            double t = (Instant.parse("2026-10-25T23:30:00Z").toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            System.out.println();
            System.out.println("6, 12 Im Landunter von der Hanswarft ins Wasser (" + sturm.name + ", 25.10.2026 23:30 UTC)");
            Blick an = new Blick();
            hw.setze(an, b.gelaende, null, null);
            an.groesse(B, H);
            b.standbild(an, t);                                               // das Wasser dieses Stands
            b.zuFuss(hw.ost, hw.nord, 250, -3, 60);
            Gehblick g = b.gehblick();
            g.geher.kopf.an = false;
            g.vorgabe = new double[] {1, 0, 1};
            Blick lauf = an.kopie();
            Random r = new Random(5);
            double tief = 0, produkt = 0, strom = 0, auge = 0;
            String sperre = null;
            for (int i = 0; i < 30 * 900; i++) {
                if (i % 900 == 899) lauf.richtung = 360 * r.nextDouble();
                Blick x = g.weiter(1.0 / 30, t, lauf);
                if (x == null) break;
                lauf = x;
                tief = Math.max(tief, g.tiefe);
                produkt = Math.max(produkt, g.produkt);
                strom = Math.max(strom, g.strom);
                auge = Math.max(auge, Math.abs(x.hoehe - g.geher.boden() - g.geher.auge + Geher.BUECKEN * g.geher.sturm));   // seit FG3: im Sturm gebückt
                if (g.sperre != null) sperre = g.sperre;
            }
            pruefe(g.steht, "FG1: auf der Hanswarft abgesetzt", g.steht ? String.format(Locale.GERMAN, "%.0f %.0f, gegangen %.0f m", g.ost, g.nord, g.weg) : String.valueOf(g.meldung), "steht");
            // seit FG3: Im Sturm geht die Person gebückt und langsamer; das Umherirren erreicht das Wasser nicht mehr sicher. Darum
            // danach gezielt: vom Ringdeich der Hanswarft nach Südwesten in die überflutete Fenne (wie die Ansicht fuss_landunter).
            double tiefIrren = tief;
            b.zuFuss(470850, 6046542.5, 215, -4, 60);
            lauf.richtung = 215;
            for (int i = 0; i < 30 * 300; i++) {
                Blick x = g.weiter(1.0 / 30, t, lauf);
                if (x == null) break;
                lauf = x;
                lauf.richtung = 215;
                tief = Math.max(tief, g.tiefe);
                produkt = Math.max(produkt, g.produkt);
                strom = Math.max(strom, g.strom);
                auge = Math.max(auge, Math.abs(x.hoehe - g.geher.boden() - g.geher.augeJetzt() + Geher.BUECKEN * g.geher.sturm));
                if (g.sperre != null) sperre = g.sperre;
            }
            System.out.printf(Locale.GERMAN, "  info   Umherirren: größte Tiefe %.3f m; danach vom Ringdeich nach Südwesten: %.3f m, Wind am Kopf %.1f m/s%s, Stand „%s“%n", tiefIrren, tief, g.wind, g.gebueckt ? " (gebückt)" : "", g.text());
            pruefe(tief > 0.3, "FG1 Prüfstein 6: die Person erreicht das Wasser der Bühne (größte Tiefe, m)", String.format(Locale.GERMAN, "%.3f", tief), "> 0,3");
            pruefe(tief <= Tempo.TIEFE_MAX + 0.02, "FG1 Prüfstein 6: größte Tiefe in 15 min Umherirren (m)", String.format(Locale.GERMAN, "%.3f (Sperre: %s)", tief, sperre), "≤ 0,92");
            pruefe(produkt <= g.geher.grenze() * 1.01 + 1e-9, "FG1 Prüfstein 6: größtes Produkt aus Tiefe und Strom (m²/s)",
                    String.format(Locale.GERMAN, "%.3f bei Strom bis %.2f m/s (Grenze %.3f)", produkt, strom, g.geher.grenze()), "≤ Grenze nach Abt u. a.");
            pruefe(auge <= 1e-9, "FG1: das Auge bleibt im Wasser 1,70 m über dem Boden (m)", String.format(Locale.GERMAN, "%.4f", auge), "0");
            pruefe(g.kostenMs <= 0.1, "FG1 Prüfstein 12: Kosten des Gehblicks je Bild mit dem Wasser der Bühne (ms)", String.format(Locale.GERMAN, "%.4f", g.kostenMs), "≤ 0,1");
            b.zuFussEnde();
        }
        System.out.printf(Locale.GERMAN, "%n%d Prüfsteine, %s. Laufzeit %.0f s.%n", steine, verstoesse == 0 ? "alles in Ordnung" : verstoesse + " Verstöße", (System.nanoTime() - n0) / 1e9);
        System.exit(verstoesse == 0 ? 0 : 1);
    }

    /** Der nächste Ort um (ost, nord), an dem die Gestaltkarte in 1 × 1 m diese Art trägt und man stehen kann; null: keiner in 800 m. */
    static double[] ort(Gehwelt w, int art, double ost, double nord) {
        for (double r = 2; r <= 800; r += 2) {
            int n = (int) Math.ceil(2 * Math.PI * r / 1);
            for (int i = 0; i < n; i++) {
                double a = 2 * Math.PI * i / n, o = ost + r * Math.sin(a), no = nord + r * Math.cos(a);
                boolean alle = w.begehbar(o, no, 0.3);
                for (int dx = -1; dx <= 1 && alle; dx++)
                    for (int dy = -1; dy <= 1 && alle; dy++) alle = w.art(o + 0.5 * dx, no + 0.5 * dy) == art;
                if (alle) return new double[] {o, no};
            }
        }
        return null;
    }

    static double abstand(float[] a, float[] b) {
        double m = 0;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            double d = Math.abs(a[i] - b[i]);
            if (d > m) m = d;                                                // NaN gegen NaN zählt nicht
        }
        return m;
    }

    static void pruefe(boolean ok, String was, String ist, String soll) {
        steine++;
        if (!ok) verstoesse++;
        System.out.println((ok ? "  ok     " : "  FEHLT  ") + was + ": " + ist + "  [" + soll + "]");
    }
}
