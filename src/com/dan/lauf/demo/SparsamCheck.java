package com.dan.lauf.demo;

import com.dan.core.pruef.Attest;
import com.dan.core.raum.Blick;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.render.bewuchs.Bewuchsbild;

import javax.imageio.ImageIO;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.dan.core.pruef.Attest.f;

/**
 * Der sparsame Bewuchs (Amrum, Lauf E1): je Ansicht drei Standbilder bei fester Belichtung – alle Gehölze wie bisher, nur die
 * sichtbaren und ihre Schatten, dazu gröbere Kronen in der Ferne – und die Zeiten der Karte.
 * <ul>
 * <li><b>Prüfstein S1:</b> Weglassen, was nicht zu sehen ist, ändert keinen Bildpunkt (bitgleich). Ohne das Wetter der Szene: Die
 * Wolken mitteln über die Bilder und rauschen je Bild anders. Zur Kontrolle dasselbe Bild zweimal.</li>
 * <li><b>Prüfstein S2:</b> mit gröberen Kronen im Mittel höchstens 1/255 anders [G].</li>
 * <li><b>Prüfstein S3:</b> der Bewuchs kostet sparsam weniger als bisher (Median aus 20 Bildern).</li>
 * </ul>
 * <pre>
 * java --enable-native-access=ALL-UNNAMED -Xmx12g -cp dist\Renderer.jar com.dan.lauf.demo.SparsamCheck --szenen ..\Amrum\src\szenen\Amrum.szenen
 *      --szenario sommerabend --ansichten leuchtturm,anleger [--bilder docs\status\E1] [--ohne-zeiten]
 * </pre>
 */
public final class SparsamCheck {
    private static final Attest A = new Attest("com.dan.lauf (Bewuchs, sparsam)", Bewuchsbild.VERSION);

    public static void main(String[] args) {
        String datei = "src\\szenen\\Amrum.szenen", szenario = "sommerabend", ansichten = "leuchtturm,anleger", bilder = null, ziel = "docs/status/E1_Sparsam.md";
        int breite = HausCheck.BREITE, hoehe = HausCheck.HOEHE;
        boolean zeiten = true;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--szenen" -> datei = args[++i];
                case "--szenario" -> szenario = args[++i];
                case "--ansichten" -> ansichten = args[++i];
                case "--bilder" -> bilder = args[++i];
                case "--attest" -> ziel = args[++i];
                case "--groesse" -> { String[] t = args[++i].split("x"); breite = Integer.parseInt(t[0]); hoehe = Integer.parseInt(t[1]); }
                case "--ohne-zeiten" -> zeiten = false;
                default -> { }
            }
        }
        System.setProperty("lauf.moewen", "aus");                            // sie fliegen in Echtzeit, zwei Bilder wären nie gleich
        System.out.println("SparsamCheck – nur zeichnen, was zu sehen ist (Amrum, Lauf E1)");
        try {
            Szenen sz = Szenen.lies(new File(datei));
            Szenario s = sz.szenario(szenario);
            if (s == null) throw new IllegalArgumentException("Szenario " + szenario + " steht nicht in " + datei);
            try (Buehne b = Buehne.ohneFenster(sz.gebiet(), breite, hoehe)) {
                if (!b.hatBewuchs()) throw new IllegalStateException("Das Gebiet hat keinen Bewuchs (bau/gehoelz.bin)");
                b.wetterDerSzene(false);
                b.oeffne(s);
                Bewuchsbild bw = b.bewuchsbild();
                A.info("Gehölze", f("%d: %s", bw.gehoelz.pflanzen.size(), arten(bw.gehoelz)));
                double t = s.beginn == null ? 0 : (s.beginn.toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
                var bel = b.belichtung();
                double evMin = bel.evMin, evMax = bel.evMax;
                for (String an : ansichten.split(",")) {
                    Ansicht a = sz.ansicht(an.strip());
                    if (a == null) { A.info("Ansicht " + an, "nicht in der Szenendatei"); continue; }
                    A.teil(a.name);
                    Blick bl = new Blick();
                    a.setze(bl, b.gelaende, b.utm(), b.uhr().bei(t));
                    bl.groesse(breite, hoehe);
                    bw.sparsam = false;
                    b.standbild(bl, t);
                    double ev = bel.ev();
                    bel.evMin = bel.evMax = ev;
                    try {
                        bel.setze(ev);
                        float[] voll = b.standbild(bl, t);
                        bel.setze(ev);
                        double[] d0 = anders(voll, b.standbild(bl, t));
                        bw.sparsam = true;
                        bw.grobFern = false;
                        bel.setze(ev);
                        float[] huelle = b.standbild(bl, t);
                        int[] zahl = bw.gezeichnet.clone();
                        bw.grobFern = true;
                        bel.setze(ev);
                        float[] spar = b.standbild(bl, t);
                        double[] d1 = anders(voll, huelle), d2 = anders(voll, spar);
                        A.info("Gezeichnete Gehölze", f("im Bild %d, Schatten nah %d, mittel %d, weit %d (vorher je alle)", zahl[0], zahl[1], zahl[2], zahl[3]));
                        A.info("Kontrolle: dasselbe Bild zweimal", f("%.0f Bildpunkte anders, größte Abweichung %.2f/255", d0[0], d0[1]));
                        A.pruefe(d1[0] == 0, "Prüfstein S1: ohne die unsichtbaren Gehölze", f("%.0f Bildpunkte anders, größte Abweichung %.2f/255", d1[0], d1[1]), "bitgleich");
                        A.pruefe(d2[2] <= 1, "Prüfstein S2: dazu gröbere Kronen in der Ferne", f("%.2f %% der Bildpunkte anders, Mittel %.3f/255, größte Abweichung %.0f/255",
                                100 * d2[0] / (breite * (double) hoehe), d2[2], d2[1]), "Mittel ≤ 1/255 [G]");
                        if (bilder != null) {
                            Path ord = Path.of(bilder).toAbsolutePath();
                            Files.createDirectories(ord.getParent());
                            ImageIO.write(bild(voll, breite, hoehe), "png", new File(ord + "_" + a.schluessel + "_voll.png"));
                            ImageIO.write(bild(spar, breite, hoehe), "png", new File(ord + "_" + a.schluessel + "_sparsam.png"));
                        }
                        if (zeiten) {
                            bw.sparsam = false;
                            Buehne.Bildzeiten zv = b.bildzeiten(bl, t, 20);
                            bw.sparsam = true;
                            Buehne.Bildzeiten zs = b.bildzeiten(bl, t, 20);
                            double kv = BewuchsLaufCheck.teil(zv.abschnitte()), ks = BewuchsLaufCheck.teil(zs.abschnitte());
                            A.info("Durchgänge voll", BewuchsLaufCheck.abschnitte(zv.abschnitte()));
                            A.info("Durchgänge sparsam", BewuchsLaufCheck.abschnitte(zs.abschnitte()));
                            A.pruefe(ks < kv, "Prüfstein S3: Bewuchs auf der Karte", f("%.2f ms statt %.2f ms; ganzes Bild %.1f ms statt %.1f ms", ks, kv,
                                    BewuchsLaufCheck.median(zs.karte()), BewuchsLaufCheck.median(zv.karte())), "weniger als bisher");
                        }
                    } finally {
                        bel.evMin = evMin;
                        bel.evMax = evMax;
                    }
                }
            }
        } catch (Throwable e) {
            A.fehler(e);
        }
        Path p = A.schreibe(Path.of(ziel), "Amrum E1 – SparsamCheck");
        if (p != null) System.out.println("\nAttest: " + p);
        System.out.println();
        System.out.println(A.pruefsteine() + " Prüfsteine. " + A.urteil());
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    private static java.awt.image.BufferedImage bild(float[] f, int w, int h) {
        var b = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int k = 0; k < w * h; k++) {
            int c = 0;
            for (int j = 0; j < 3; j++) c = c << 8 | (int) Math.round(255 * Math.max(0, Math.min(1, f[4 * k + j])));
            b.setRGB(k % w, k / w, c);
        }
        return b;
    }

    private static String arten(com.dan.core.szene.Gehoelz g) {
        int[] z = g.zahlJeArt();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < z.length; i++) if (z[i] > 0) s.append(s.length() > 0 ? ", " : "").append(com.dan.core.szene.Gehoelz.name(i)).append(' ').append(z[i]);
        return s.toString();
    }

    /** Zahl der anderen Bildpunkte, größte und mittlere Abweichung (in 1/255). */
    static double[] anders(float[] a, float[] b) {
        double n = 0, max = 0, summe = 0;
        for (int k = 0; k + 3 < a.length; k += 4) {
            boolean x = false;
            for (int c = 0; c < 3; c++) {
                double d = Math.abs(a[k + c] - b[k + c]);
                if (Float.floatToRawIntBits(a[k + c]) != Float.floatToRawIntBits(b[k + c])) x = true;
                max = Math.max(max, d);
                summe += d;
            }
            if (x) n++;
        }
        return new double[] {n, 255 * max, 255 * summe / (0.75 * a.length)};
    }
}
