package com.dan.lauf.demo;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Bild;
import com.dan.core.gpu.Bildteil;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Konto;
import com.dan.core.pruef.Attest;
import com.dan.core.raum.Blick;
import com.dan.physics.gespann.Fahrweg;
import com.dan.physics.gespann.Gespann;
import com.dan.physics.gespann.Gespannbau;
import com.dan.physics.gespann.Pferd;
import com.dan.physics.gespann.Pferdekoerper;
import com.dan.render.air.Himmel;
import com.dan.render.frame.Rahmen;
import com.dan.render.gespann.Gespannbild;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static com.dan.core.pruef.Attest.f;

/**
 * Das Gespann im Bild ohne Gelände (HalligHooge Werkbuch 179, K1 und K2): eine Weide als Boden, darauf der Hooger
 * Pferdebus mit Fuchs und Rotschimmel im Schritt, erst geradeaus, dann in einer Kurve; Rahmen, Himmel und
 * {@link Gespannbild} wie in der Bühne.
 * <ol>
 * <li><b>Java gleich Bild:</b> die Lage jedes Scheitels, wie gespann.vert sie rechnet ({@code probe.comp}), gegen
 * {@code Gespannbau.haut} in Java (± 1 mm): beide Pferde mit Leinen und Strängen, der Wagen.</li>
 * <li><b>Bilder zur Sichtprüfung</b> ({@code docs/status/K2_*.png}): von der Seite, schräg von vorn, in der Kurve, nah am
 * Kopf, der Kutschblick vom Bock; dazu ein Streifen von zwölf Bildern eines Zyklus.</li>
 * </ol>
 * <pre>java --enable-native-access=ALL-UNNAMED -cp dist\Renderer.jar com.dan.lauf.demo.GespannBildCheck [--breite 1280 --hoehe 720]</pre>
 */
public final class GespannBildCheck {
    static final Attest A = new Attest("com.dan.render.gespann (K1, K2: Gespann im Bild)", Gespannbild.VERSION);
    // ein Punkt auf einer Fenne von Hooge, Boden 1,6 m NHN [G]
    static final double OST = 471000, NORD = 6047700, BODEN = 1.6;
    static final Instant ZEIT = Instant.parse("2026-10-30T12:30:00Z");

    public static void main(String[] args) throws Exception {
        int breite = 1280, hoehe = 720;
        for (int i = 0; i + 1 < args.length; i++) {
            if (args[i].equals("--breite")) breite = Integer.parseInt(args[i + 1]);
            if (args[i].equals("--hoehe")) hoehe = Integer.parseInt(args[i + 1]);
        }
        Files.createDirectories(Path.of("docs", "status"));
        long t0 = System.nanoTime();
        try (Geraet g = new Geraet()) {
            Konto konto = g.konto("GespannBildCheck", 1L << 30);
            Pferdekoerper k = Pferdekoerper.lade();
            Gespann.Bauart ba = Gespann.Bauart.lang();
            Gespannbau.Netz pferd = Gespannbau.pferd(k, 3, true), wagen = Gespannbau.wagen(ba), boden = Gespannbau.boden(400, 40);
            List<Gespannbild.Teil> teile = List.of(new Gespannbild.Teil("Pferd", pferd.scheitel, pferd.material, pferd.knochen),
                    new Gespannbild.Teil("Wagen", wagen.scheitel, wagen.material, wagen.knochen),
                    new Gespannbild.Teil("Boden", boden.scheitel, boden.material, boden.knochen));
            try (Rahmen r = new Rahmen(g, konto, breite, hoehe);
                 Himmel h = new Himmel(g, konto);
                 Gespannbild gb = new Gespannbild(g, konto, teile);
                 Bild aus = new Bild(g, konto, "Ausgabe", breite, hoehe, Bild.RGBA8S)) {
                A.info("Gerät", g.name + " (" + g.treiber + ")");
                A.info("Netze", f("Pferd %d Dreiecke (%d Knochen), %s %d Dreiecke (%d Knochen)", pferd.scheitelZahl() / 3, pferd.knochen, ba.name(), wagen.scheitelZahl() / 3, wagen.knochen));
                gb.kruemmung = 0;
                gb.windOst = 4;
                gb.windNord = 5;
                Fahrt ft = new Fahrt(k, ba, gb);
                // ---- 1 Java gleich Bild
                A.teil("1 Java gleich Bild");
                ft.bis(14);
                double[] e = ft.auge(-6, 3, 1.8);
                String[] namen = {"Pferd links (Fuchs)", "Pferd rechts (Rotschimmel)", ba.name()};
                for (int f = 0; f < 3; f++) {
                    Gespannbau.Netz n = f < 2 ? pferd : wagen;
                    float[] pr = gb.probe(f, e[0], e[1], e[2]);
                    double[] hj = new double[3 * n.scheitelZahl()];
                    Gespannbau.haut(n.scheitel, ft.knochen(f), ft.lage(f), hj);
                    double max = 0;
                    for (int i = 0; i < n.scheitelZahl(); i++) {
                        double wx = hj[3 * i] - e[0], wy = hj[3 * i + 1] - e[1], wz = hj[3 * i + 2] - e[2];
                        max = Math.max(max, Math.max(Math.abs(wx - pr[4 * i]), Math.max(Math.abs(wz - pr[4 * i + 1]), Math.abs(-wy - pr[4 * i + 2]))));
                    }
                    A.hoechstens(f("%s: Lage aller %d Scheitel, Bild gegen Java", namen[f], n.scheitelZahl()), max, 1e-3, "m");
                }
                // ---- 2 Bilder
                A.teil("2 Bilder zur Sichtprüfung");
                record Ansicht(String name, double t, double dx, double dy, double dz, double richtung, double neigung, double winkel, boolean bock) { }
                List<Ansicht> ansichten = List.of(
                        new Ansicht("K2_Seite", 14, -12, -1.5, 1.6, 90, -2, 50, false),
                        new Ansicht("K2_Schraeg", 14, 7, 10, 1.7, 215, -4, 50, false),
                        new Ansicht("K2_Kopf", 14, -2.6, 5.4, 1.8, 150, -6, 32, false),
                        new Ansicht("K2_Kurve", 44, 0, 0, 0, 0, 0, 0, false),
                        new Ansicht("K2_Kutschblick", 30, 0, 0, 0, 0, -12, 72, true));
                for (Ansicht an : ansichten) {
                    ft.bis(an.t);
                    Blick b;
                    if (an.bock) {
                        double[] kb = ft.g.kutschblick();
                        b = new Blick(kb[0], kb[1], kb[2], Math.toDegrees(kb[3]), an.neigung, an.winkel);
                    } else if (an.name.equals("K2_Kurve")) {
                        // von außerhalb der Kurve, hoch, auf die Mitte des Gespanns
                        double mx = 0.5 * (ft.g.spitze[0] + ft.g.hinten[0]), my = 0.5 * (ft.g.spitze[1] + ft.g.hinten[1]);
                        b = blickAuf(mx + 14, my - 9, BODEN + 5.5, mx, my, BODEN + 1.0, 50);
                    } else {
                        double[] a = ft.auge(an.dx, an.dy, an.dz);
                        b = new Blick(a[0], a[1], a[2], an.richtung, an.neigung, an.winkel);
                    }
                    BufferedImage img = bild(g, r, h, gb, b, aus, breite, hoehe, an.t);
                    Path p = Path.of("docs", "status", an.name + ".png");
                    ImageIO.write(img, "png", p.toFile());
                    A.pruefe(gb.gezeichnet == 4, an.name, f("%s; %d Figuren gezeichnet", p, gb.gezeichnet), "alle 4");
                }
                // Streifen: zwölf Bilder eines Zyklus von der Seite, nah an den Pferden
                int sw = breite / 4, sh = hoehe / 3;
                BufferedImage streifen = new BufferedImage(4 * sw, 3 * sh, BufferedImage.TYPE_INT_RGB);
                ft.bis(20);
                double T = 1 / ft.g.pferde[0].takt;
                for (int i = 0; i < 12; i++) {
                    ft.bis(20 + T * i / 12);
                    double[] a = ft.augeAnPferden(-8, 0, 1.4);
                    Blick b = new Blick(a[0], a[1], a[2], 90, -2, 34);
                    BufferedImage img = bild(g, r, h, gb, b, aus, breite, hoehe, ft.t);
                    java.awt.Graphics2D gr = streifen.createGraphics();
                    gr.drawImage(img, (i % 4) * sw, (i / 4) * sh, sw, sh, null);
                    gr.dispose();
                }
                ImageIO.write(streifen, "png", Path.of("docs", "status", "K2_Zyklus.png").toFile());
                A.info("Zyklus", f("docs/status/K2_Zyklus.png: 12 Bilder je %.3f s (Takt %.2f Hz)", T / 12, ft.g.pferde[0].takt));
            }
        } catch (Throwable e) {
            A.fehler(e);
        }
        A.befund(f("Laufzeit %.1f s", (System.nanoTime() - t0) / 1e9));
        Path p = A.schreibe(Path.of("docs", "status", "K2_Bild.md"), "K1/K2 – das Gespann im Bild (render.gespann " + Gespannbild.VERSION + ")");
        System.out.println("\nAttest: " + p);
        System.out.println(A.zeilen.size() + " Prüfsteine. " + A.verstoesse() + " Verstöße.");
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    /** Blick von a auf z (Welt). */
    static Blick blickAuf(double ax, double ay, double az, double zx, double zy, double zz, double winkel) {
        double dx = zx - ax, dy = zy - ay, dz = zz - az;
        double richtung = Math.toDegrees(Math.atan2(dx, dy)), neigung = Math.toDegrees(Math.atan2(dz, Math.hypot(dx, dy)));
        return new Blick(ax, ay, az, richtung, neigung, winkel);
    }

    /** Ein Bild mit fester Belichtung (zwölf Durchläufe wie Buehne.standbild, damit der Himmel steht). */
    static BufferedImage bild(Geraet g, Rahmen r, Himmel h, Gespannbild gb, Blick b, Bild aus, int breite, int hoehe, double t) {
        List<Bildteil> teile = new ArrayList<>(List.of(gb, h));
        gb.zeit = t;
        for (int i = 0; i < 12; i++) {
            r.belichtung.sofort();
            Ablauf a = new Ablauf(g, g.grafik);
            r.bild(a, teile, b, ZEIT, aus, 0.5);
            g.grafik.einmal(c -> a.aufnehmen(c, null));
        }
        float[] px = aus.lies();
        return SeegangBilder.bild(px, breite, hoehe);
    }

    /** Das Gespann auf einem Weg: 40 m nach Norden, dann eine Kurve nach Osten, dann wieder gerade. */
    static final class Fahrt {
        final Pferdekoerper k;
        final Gespann.Bauart ba;
        final Gespannbild gb;
        Gespann g;
        double t = -1;
        final Gespannbau.Fell[] fell = {Gespannbau.Fell.fuchs(), Gespannbau.Fell.rotschimmel()};

        Fahrt(Pferdekoerper k, Gespann.Bauart ba, Gespannbild gb) {
            this.k = k;
            this.ba = ba;
            this.gb = gb;
        }

        /** Fährt von vorn bis t (s) und gibt die Figuren ans Bild. */
        void bis(double bis) {
            Fahrweg weg = new Fahrweg(new double[] {OST, NORD, OST, NORD + 60, OST + 25, NORD + 85, OST + 80, NORD + 85}, false);
            g = new Gespann(k, ba, weg, 10, 31);
            g.vSoll = 1.6;
            Pferd.Boden boden = (x, y) -> BODEN;
            double dt = 1 / 60.0;
            int n = (int) Math.floor(bis / dt);
            for (int i = 0; i < n; i++) g.schritt(dt, boden);
            double rest = bis - n * dt;
            if (rest > 1e-9) g.schritt(rest, boden);
            t = bis;
            int[] teil = {0, 0, 1, 2};
            double[] lagen = new double[16 * 4];
            int nkP = k.knochen + Gespann.EXTRA, nkW = ba.knochen();
            double[] kn = new double[12 * (2 * nkP + nkW + 1)];
            float[] farben = new float[12 * 4];
            for (int i = 0; i < 2; i++) {
                g.pferde[i].lage(lagen, 16 * i);
                g.abbildungenPferd(i, kn, 12 * nkP * i);
                Gespannbau.Fell fe = fell[i];
                float[] c = {(float) fe.r(), (float) fe.g(), (float) fe.b(), (float) fe.schimmel(), (float) fe.hr(), (float) fe.hg(), (float) fe.hb(), (float) fe.behang(), 1, 31 + i, 0, 0};
                System.arraycopy(c, 0, farben, 12 * i, 12);
            }
            g.lageKasten(lagen, 32);
            g.abbildungenWagen(kn, 12 * 2 * nkP);
            double[] lb = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, OST, NORD + 60, BODEN, 1};
            System.arraycopy(lb, 0, lagen, 48, 16);
            int o = 12 * (2 * nkP + nkW);
            kn[o] = 1; kn[o + 4] = 1; kn[o + 8] = 1;
            gb.figuren(teil, lagen, kn, farben);
        }

        /** Knochen der Figur f (für die Prüfung). */
        double[] knochen(int f) {
            if (f < 2) {
                double[] m = new double[12 * (k.knochen + Gespann.EXTRA)];
                g.abbildungenPferd(f, m, 0);
                return m;
            }
            double[] m = new double[12 * ba.knochen()];
            g.abbildungenWagen(m, 0);
            return m;
        }

        double[] lage(int f) {
            double[] l = new double[16];
            if (f < 2) g.pferde[f].lage(l, 0); else g.lageKasten(l, 0);
            return l;
        }

        /** Ein Auge relativ zur Mitte des Gespanns (dx Ost, dy Nord, dz über dem Boden). */
        double[] auge(double dx, double dy, double dz) {
            double mx = 0.5 * (g.spitze[0] + g.hinten[0]), my = 0.5 * (g.spitze[1] + g.hinten[1]);
            return new double[] {mx + dx, my + dy, BODEN + dz};
        }

        double[] augeAnPferden(double dx, double dy, double dz) {
            double mx = 0.5 * (g.pferde[0].x + g.pferde[1].x), my = 0.5 * (g.pferde[0].y + g.pferde[1].y);
            return new double[] {mx + dx, my + dy, BODEN + dz};
        }
    }
}
