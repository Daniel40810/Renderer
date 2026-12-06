package com.dan.lauf.demo;

import com.dan.core.raum.Blick;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.lauf.Wetterlage;
import com.dan.weather.Weather;

import java.awt.image.BufferedImage;
import java.io.File;
import java.time.Instant;
import javax.imageio.ImageIO;

/**
 * Die Wolken der Anwendung durch das Fernglas (seit WS4e, Werkbuch Wellenstudio 24, WSF65 B): dieselbe Bühne wie
 * HalligHooge, ohne Fenster. Szenario „ruhig“, Wetter fest: Schauerwolken (Cumulonimbus, 4,4/8) wie Wellen 2 im
 * Wellenstudio. Zwei Blicke: die Ansicht „fernglas“ der Szenendatei (5,6°, waagerecht) und derselbe Blick 3° gehoben (mehr
 * Wolke). Je Blick ein Bild je Bild für sich (wie bis WS4b) und eines mit dem Mittel über die Bilder (seit WS4e), dazu das
 * Rauschen je Bildpunkt im Himmel (wie StudioBilder).
 * <pre>WolkenFernglas [--szenen …\Hooge.szenen] [--aus Ordner] [--praefix WS4e1_]</pre>
 */
public final class WolkenFernglas {
    public static void main(String[] args) throws Exception {
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen", praefix = "WS4e_";
        File aus = new File("docs/status");
        for (int i = 0; i + 1 < args.length; i++) {
            if (args[i].equals("--szenen")) datei = args[++i];
            else if (args[i].equals("--aus")) aus = new File(args[++i]);
            else if (args[i].equals("--praefix")) praefix = args[++i];
        }
        aus.mkdirs();
        int breite = 1600, hoehe = 900;
        Szenen sz = Szenen.lies(new File(datei));
        Szenario s = WetterBildCheck.szenario(sz, "ruhig");
        long t0 = System.nanoTime();
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), breite, hoehe)) {
            b.oeffne(s);
            String zeitText = "2026-10-10T13:00:00Z";
            double tEpoch = Instant.parse(zeitText).getEpochSecond();
            double t = (Instant.parse(zeitText).toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            Blick fern = WetterBildCheck.blick(sz, b, "fernglas", t);
            Blick hoch = fern.kopie();
            hoch.neigung += 3;
            Wetterlage wl = b.wetter();
            wl.fest(WetterBildCheck.lage(Weather.Phase.KLAR, tEpoch, Weather.Var.COVER, 4.4, Weather.Var.CLOUD, 4, Weather.Var.VISIBILITY, 60,
                    Weather.Var.RAIN, 0, Weather.Var.THUNDER, 0), 0);
            var bel = b.belichtung();
            b.wetterbild().mitteln = false;
            b.standbild(fern, t);
            double ev = bel.ev();
            bel.evMin = bel.evMax = ev;                                         // eine Belichtung für alle Bilder
            System.out.printf("Bühne offen in %.1f s; %s; Fernglas %.1f°, Richtung %.0f°%n", (System.nanoTime() - t0) / 1e9, wl.text(), fern.bildwinkel, fern.richtung);
            for (Object[] bl : new Object[][] {{"fernglas", fern}, {"fernglas_hoch", hoch}}) {
                for (boolean mitteln : new boolean[] {false, true}) {
                    b.wetterbild().mitteln = mitteln;
                    bel.setze(ev);
                    float[] px = b.standbild((Blick) bl[1], t);
                    BufferedImage im = bild(px, breite, hoehe);
                    String name = praefix + bl[0] + (mitteln ? "_mittel" : "_einzeln");
                    ImageIO.write(im, "png", new File(aus, name + ".png"));
                    double[] oben = {0.05, 0.03, 0.95, ((String) bl[0]).endsWith("hoch") ? 0.6 : 0.4};
                    System.out.printf(java.util.Locale.GERMANY, "  %-28s Rauschen im Himmel %.3f (Bilder im Mittel %d, Wolken %d × %d) -> %s%n", name,
                            StudioBilder.rauschen(im, oben), b.wetterbild().gemittelt, b.wetterbild().wolkenBreite, b.wetterbild().wolkenHoehe,
                            new File(aus, name + ".png"));
                }
            }
        }
        System.out.printf("fertig in %.1f s%n", (System.nanoTime() - t0) / 1e9);
        System.exit(0);
    }

    static BufferedImage bild(float[] p, int w, int h) {
        BufferedImage im = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int n = p.length / (w * h);
        for (int k = 0; k < w * h; k++) {
            int r = Math.min(255, Math.max(0, Math.round(255 * p[n * k]))), g = Math.min(255, Math.max(0, Math.round(255 * p[n * k + 1]))),
                    bb = Math.min(255, Math.max(0, Math.round(255 * p[n * k + 2])));
            im.setRGB(k % w, k / w, r << 16 | g << 8 | bb);
        }
        return im;
    }
}
