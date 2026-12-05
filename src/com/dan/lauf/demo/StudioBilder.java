package com.dan.lauf.demo;

import com.dan.core.gpu.Geraet;
import com.dan.core.raum.Blick;
import com.dan.render.wellenstudio.Ansicht;
import com.dan.render.wellenstudio.Ort;
import com.dan.lauf.Wellenstudio;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Standbilder des Wellenstudios ohne Fenster (Wellenstudio WS1–WS3): je Ansicht die Lage des Referenzfotos rechnen,
 * vorlaufen lassen und ein Bild neben dem Foto ablegen ({@code <aus>/WS_<n>.png}).
 * <p>
 * Aufruf: {@code StudioBilder <Ordner der Referenzbilder> <Ausgabe> [nx ny dx] [Vorlauf s] [Ansichten, z. B. 0,2]}
 */
public final class StudioBilder {
    public static void main(String[] args) throws Exception {
        File ref = new File(args.length > 0 ? args[0] : "docs/img"), aus = new File(args.length > 1 ? args[1] : "docs/status");
        int nx = args.length > 2 ? Integer.parseInt(args[2]) : 512, ny = args.length > 3 ? Integer.parseInt(args[3]) : 512;
        double dx = args.length > 4 ? Double.parseDouble(args[4]) : 1.0, vor = args.length > 5 ? Double.parseDouble(args[5]) : 150;
        String wahl = args.length > 6 ? args[6] : "";
        int breite = Integer.getInteger("studio.breite", 1280);
        aus.mkdirs();
        try (Geraet g = new Geraet()) {
            Ort ort = Ort.gerade(nx, ny, dx, 0.0, 7.0, 465_400, 6_048_800, 90);
            try (Wellenstudio st = new Wellenstudio(g, ort, breite, breite * 9 / 16)) {
                for (int k = 0; k < Ansicht.ALLE.size(); k++) {
                    if (!wahl.isEmpty() && !(("," + wahl + ",").contains("," + k + ","))) continue;
                    Ansicht an = Ansicht.ALLE.get(k);
                    long t0 = System.nanoTime();
                    st.hs = an.hs();
                    st.tp = an.tp();
                    st.spreizung = an.spreizung();
                    st.wind = an.wind();
                    st.stunde = an.stunde();
                    st.bild.schwebstoff = an.schwebstoff();
                    st.loeser.anfang();
                    st.feld.neu();
                    st.seegang();
                    st.vorlauf(vor);
                    // seit WS3f: läuft der Löser aus dem Ruder? (NaN oder Spiegel mehr als 4 Hs vom Ruhewasser)
                    {
                        float[] w = st.loeser.feld(4), zb = st.loeser.feld(0);
                        int schlecht = 0;
                        for (int c = 0; c < w.length; c++) {
                            if (!Float.isFinite(w[c])) schlecht++;
                            else if (w[c] - zb[c] > 1e-3 && Math.abs(w[c] - ort.wasserstand) > 4 * an.hs()) schlecht++;   // nur nasse Zellen (WS3g)
                        }
                        if (schlecht > 0) System.out.printf("INSTABIL %s: %d Zellen (NaN oder |η| > 4 Hs)%n", an.name(), schlecht);
                        else System.out.printf("stabil %s nach %.0f s%n", an.name(), vor);
                    }
                    double tLauf = (System.nanoTime() - t0) * 1e-9;
                    BufferedImage refBild = an.referenz() == null ? null : foto(ref, an.referenz());
                    int h = refBild != null ? (int) Math.round((double) breite * refBild.getHeight() / refBild.getWidth()) : breite * 9 / 16;
                    Blick b = an.blick(ort);
                    BufferedImage bild = st.standbild(b, breite, h);
                    double tBild = (System.nanoTime() - t0) * 1e-9 - tLauf;
                    BufferedImage tafel = tafel(refBild, bild, an, st);
                    File f = new File(aus, System.getProperty("studio.praefix", "WS_") + k + ".png");
                    ImageIO.write(tafel, "png", f);
                    System.out.printf("%s: Vorlauf %.0f s Modellzeit in %.1f s, Bild in %.1f s, dt %.4f s -> %s%n", an.name(), vor, tLauf, tBild, st.dt(), f);
                    // Profil (seit WS3a); seit WS3e für mehrere Ansichten: studio.profil = true (nur Wellen 1) oder Liste wie 0,1
                    String pr = System.getProperty("studio.profil", "");
                    if (pr.equals("true") ? k == 0 : ("," + pr + ",").contains("," + k + ",")) {
                        File fp = new File(aus, System.getProperty("studio.praefix", "WS_") + "profil_" + k + ".csv");
                        profil(st, ort, 30, fp, an.name());
                    }
                    // seit WS1i: dasselbe Bild mit je einer Schicht aus (Eigenschaft studio.ohne = gischt,gelaende,kurz,schaum), zur
                    // Suche nach Fehlern im Bild; „schaum“ macht den Schaum schwarz statt ihn wegzulassen (man sieht, wo er liegt)
                    for (String sch : System.getProperty("studio.ohne", "").split(",")) {
                        if (sch.isBlank()) continue;
                        boolean gi = st.bild.gischtAn, ge = st.bild.gelaendeAn;
                        double fk = st.bild.faktorKurz, as = st.bild.albedoSchaum;
                        switch (sch.trim()) {
                            case "gischt" -> st.bild.gischtAn = false;
                            case "gelaende" -> st.bild.gelaendeAn = false;
                            case "kurz" -> st.bild.faktorKurz = 0;
                            case "schaum" -> st.bild.albedoSchaum = 0;
                            default -> { continue; }
                        }
                        BufferedImage b2 = st.standbild(b, breite, h);
                        File f2 = new File(aus, System.getProperty("studio.praefix", "WS_") + k + "_ohne_" + sch.trim() + ".png");
                        ImageIO.write(b2, "png", f2);
                        System.out.println("  ohne " + sch.trim() + " -> " + f2);
                        st.bild.gischtAn = gi;
                        st.bild.gelaendeAn = ge;
                        st.bild.faktorKurz = fk;
                        st.bild.albedoSchaum = as;
                    }
                }
            }
        }
    }

    /**
     * Profil quer zum Strand (seit WS3a, Werkbuch Wellenstudio 3): rechnet weitere {@code sekunden} Modellzeit und liest alle
     * 0,25 s Boden, Wasserspiegel und Brechstärke des Lösers. Je Spalte, gemittelt über die Küste und die Zeit (nur nasse
     * Punkte): Ruhetiefe d, Hrms = √8 σ(η), Hrms/d, Anteil der Punkte mit Brechen (Stärke > 0,1), mittlere Stärke, Anteil
     * nass. Schreibt die CSV-Datei und gibt alle 5 m eine Zeile aus (von der Erzeugungszone bis an den Strand).
     */
    static void profil(Wellenstudio st, Ort ort, double sekunden, File datei, String name) throws java.io.IOException {
        int nx = ort.nx, ny = ort.ny;
        double[] s1 = new double[nx], s2 = new double[nx], br = new double[nx], sst = new double[nx], nass = new double[nx];
        float[] d = st.loeser.feld(1), z = st.loeser.feld(0);
        int proben = 0;
        long t0 = System.nanoTime();
        for (double t = 0; t < sekunden - 1e-9; t += 0.25) {
            st.vorlauf(0.25);
            float[] w = st.loeser.feld(4), s = st.loeser.feld(11);
            for (int j = 0; j < ny; j++) {
                for (int i = 0; i < nx; i++) {
                    int c = j * nx + i;
                    if (w[c] - z[c] < 1e-3) continue;
                    double e = w[c] - ort.wasserstand;
                    s1[i] += e;
                    s2[i] += e * e;
                    nass[i]++;
                    if (s[c] > 0.1) br[i]++;
                    sst[i] += s[c];
                }
            }
            proben++;
        }
        StringBuilder csv = new StringBuilder("x_m;zum_Ufer_m;d_m;Hrms_m;Hrms_d;Anteil_brechend;Staerke_mittel;Anteil_nass\n");
        System.out.printf("Profil %s über %.0f s (%d Proben, %.1f s Rechnung): x, zum Ufer, d, Hrms, Hrms/d, brechend, Stärke, nass%n",
                name, sekunden, proben, (System.nanoTime() - t0) * 1e-9);
        for (int i = 0; i < nx; i++) {
            double m = Math.max(1, nass[i]), mu = s1[i] / m, var = Math.max(0, s2[i] / m - mu * mu), hr = Math.sqrt(8 * var);
            double dd = 0;
            for (int j = 0; j < ny; j++) dd += d[j * nx + i];
            dd /= ny;
            double x = (i + 0.5) * ort.dx, zu = ort.ufer - x;
            String z1 = String.format(java.util.Locale.ROOT, "%.2f;%.2f;%.3f;%.3f;%.3f;%.4f;%.4f;%.3f", x, zu, dd, hr, dd > 0.05 ? hr / dd : 0,
                    br[i] / m, sst[i] / m, nass[i] / ((double) proben * ny));
            csv.append(z1).append('\n');
            if (i % (int) Math.round(5 / ort.dx) == 0 && nass[i] > 0) System.out.println("  " + z1.replace(';', ' '));
        }
        java.nio.file.Files.writeString(datei.toPath(), csv.toString());
        System.out.println("  -> " + datei);
    }

    /**
     * Ein Referenzfoto: die Datei im Ordner, sonst im Unterordner {@code referenz} (die Fotos in docs\img sind WebP mit der
     * Endung .png, die ImageIO nicht liest; in docs\img\referenz liegen sie als PNG). null, wenn keins lesbar ist.
     */
    public static BufferedImage foto(File ordner, String name) {
        for (File f : new File[] {new File(ordner, name), new File(new File(ordner, "referenz"), name)}) {
            try {
                BufferedImage b = f.isFile() ? ImageIO.read(f) : null;
                if (b != null) return b;
            } catch (Exception e) {
                // weiter
            }
        }
        return null;
    }

    public static BufferedImage tafel(BufferedImage ref, BufferedImage bild, Ansicht an, Wellenstudio st) {
        int w = bild.getWidth(), h = bild.getHeight(), kopf = 34;
        int breite = ref != null ? 2 * w + 12 : w;
        BufferedImage t = new BufferedImage(breite, h + kopf, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = t.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(18, 24, 32));
        g.fillRect(0, 0, breite, h + kopf);
        g.setColor(new Color(220, 230, 240));
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16));
        String lage = String.format("Hs %.1f m, Tp %.0f s, Wind %.0f m/s, %02d:%02d, Modellzeit %.0f s", st.hs, st.tp, st.wind, (int) st.stunde,
                (int) Math.round((st.stunde % 1) * 60), st.loeser.zeit);
        if (ref != null) {
            g.drawString("Referenz: " + an.referenz(), 8, 23);
            g.drawString("Wellenstudio " + Wellenstudio.VERSION + ": " + an.name() + " – " + lage, w + 20, 23);
            g.drawImage(ref, 0, kopf, w, h, null);
            g.drawImage(bild, w + 12, kopf, null);
        } else {
            g.drawString("Wellenstudio " + Wellenstudio.VERSION + ": " + an.name() + " – " + lage, 8, 23);
            g.drawImage(bild, 0, kopf, null);
        }
        g.dispose();
        return t;
    }
}
