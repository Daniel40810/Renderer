package com.dan.lauf.demo;

import com.dan.core.pruef.Attest;
import com.dan.core.raum.Blick;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Flotte;
import com.dan.lauf.Schwimmerangabe;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.physics.auftrieb.Koerper;
import com.dan.physics.auftrieb.Schiffbau;
import com.dan.physics.auftrieb.Vorgaben;
import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static com.dan.core.pruef.Attest.f;

/**
 * Prüfung T1 (Werkbuch HalligHooge 189, F306–F310): der Baumkurrenkutter aus dem Netz „Trawler BOA Activity G“ – Netz und
 * Atlas, Körper, der Fischer (schleppt bei Tag auf dem Rundkurs, liegt sonst vor Anker), im Bild mit Texturen.
 * <pre>
 * java … com.dan.lauf.demo.TrawlerCheck --szenen src/szenen/Hooge.szenen [--teil 1|2] [--ohne-modell]
 * </pre>
 * Teil 1 ohne Grafik (Container), Teil 2 auf der Bühne (Bilder docs/status/T1_*.png). Attest docs/status/T1_Trawler.md.
 */
public final class TrawlerCheck {
    static final Attest A = new Attest("com.dan.lauf.Fischer (T1: Baumkurrenkutter in der Norderaue)", "0.1");

    private TrawlerCheck() { }

    public static void main(String[] args) {
        File szenen = null;
        boolean ohneModell = false;
        java.util.Set<String> nur = new java.util.HashSet<>();
        for (int i = 0; i < args.length; i++)
            switch (args[i]) {
                case "--szenen" -> szenen = new File(args[++i]);
                case "--teil" -> nur.add(args[++i]);
                case "--ohne-modell" -> ohneModell = true;
                default -> { }
            }
        System.out.println("TrawlerCheck – T1 (Werkbuch HalligHooge 189)");
        long t0 = System.nanoTime();
        try {
            if (szenen == null) throw new IllegalArgumentException("--szenen fehlt");
            Szenen sz = Szenen.lies(szenen);
            Schwimmerangabe tr = trawler(sz);
            if (ohneModell) tr.modell = null;
            if (nur.isEmpty() || nur.contains("1")) ohneBild(tr);
            if (nur.isEmpty() || nur.contains("2")) aufDerBuehne(sz);
        } catch (Throwable e) {
            A.fehler(e);
        }
        A.info("Dauer der Prüfung", f("%.1f s", (System.nanoTime() - t0) * 1e-9));
        Path pa = A.schreibe(Path.of("docs", "status", "T1_Trawler.md"), "T1 – Baumkurrenkutter in der Norderaue");
        if (pa != null) System.out.println("\nAttest: " + pa);
        System.out.println();
        System.out.println(A.pruefsteine() + " Prüfsteine. " + A.urteil());
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    /** Die Angabe des Trawlers aus dem Szenario ruhig. */
    static Schwimmerangabe trawler(Szenen sz) {
        Szenario s = sz.szenario("ruhig");
        if (s == null) throw new IllegalStateException("Szenario ruhig fehlt");
        for (Schwimmerangabe a : s.schwimmer) if ("baumkurrenkutter".equals(a.art)) return a;
        throw new IllegalStateException("kein Baumkurrenkutter im Szenario ruhig");
    }

    // ------------------------------------------------------------------ 1

    static final double T0 = 1000;

    static void ohneBild(Schwimmerangabe tr) throws Exception {
        A.teil("1 Netz, Körper und Fischer (ohne Grafik)");
        Koerper k = Vorgaben.baumkurrenkutter();
        double[] ka = k.form.kasten();
        A.info("Körper", f("%s; Kasten %.1f × %.1f m, Tiefgang %.2f m, GM aus der Vorgabe", k, ka[1] - ka[0], ka[3] - ka[2], k.hydro.tiefgang));
        A.pruefe(k.masse > 120e3 && k.masse < 300e3, "Masse des Baumkurrenkutters", f("%.0f t", k.masse / 1000), "120 … 300 t (Eurokutter rund 200 t) [G]");
        if (tr.modell != null) {
            long n0 = System.nanoTime();
            Schiffbau.Netz n = Schiffbau.lies(tr.modell, tr.modell.getName());
            int dr = n.scheitel.length / Schiffbau.FLOATS / 3, nm = n.material.length / Schiffbau.MAT;
            int[] jeArt = new int[8];
            double zMax = -1e9, xMin = 1e9, xMax = -1e9, yMax = 0;
            for (int i = 0; i < n.scheitel.length; i += Schiffbau.FLOATS) {
                int m = (int) n.scheitel[i + 3];
                jeArt[(int) n.material[m * Schiffbau.MAT + 3]]++;
                if (n.material[m * Schiffbau.MAT + 7] == 0) {
                    zMax = Math.max(zMax, n.scheitel[i + 2]);
                    xMin = Math.min(xMin, n.scheitel[i]);
                    xMax = Math.max(xMax, n.scheitel[i]);
                    yMax = Math.max(yMax, Math.abs(n.scheitel[i + 1]));
                }
            }
            A.pruefe(dr > 30000 && nm == 3 && n.atlasBreite == 3072 && n.atlasHoehe == 3072, "Netz und Atlas gelesen (F310 A: Texturen 2048²)",
                    f("%d Dreiecke, %d Materialien, Atlas %d × %d, %.1f s", dr, nm, n.atlasBreite, n.atlasHoehe, (System.nanoTime() - n0) * 1e-9), "rund 32 700, 3, 3072 × 3072");
            A.pruefe(jeArt[Schiffbau.TEXTUR] > 0 && jeArt[Schiffbau.DURCHSICHT] > 0, "Arten der Materialien: Textur und Durchsicht (Netz)",
                    f("Scheitel Textur %d, Durchsicht %d", jeArt[Schiffbau.TEXTUR], jeArt[Schiffbau.DURCHSICHT]), "beide > 0");
            A.pruefe(Math.abs((xMax - xMin) - 23.2) < 1 && Math.abs(2 * yMax - 6.5) < 0.5 && Math.abs(zMax - 17) < 1,
                    "Maße des Rumpfs und Masts im Körper (x vorn, z ab Unterkante)", f("Länge %.1f m, Breite %.1f m, Mast bis %.1f m", xMax - xMin, 2 * yMax, zMax), "23,2 m ü. a., 6,5 m, 17 m");
            // grün: der Rumpf aus Image_0 (F308 A) – mittlere Farbe der Stufe 0 des Rumpfs
            double[] c = new double[3];
            int s0 = Math.round(n.material[2] * n.atlasBreite), cnt = 0;
            for (int y = 0; y < s0; y += 8)
                for (int x = 0; x < s0; x += 8) {
                    int o = 4 * (y * n.atlasBreite + x);
                    for (int q = 0; q < 3; q++) c[q] += n.atlas[o + q] & 0xFF;
                    cnt++;
                }
            A.info("Mittlere Farbe des Rumpfs im Atlas (sRGB)", f("%.0f / %.0f / %.0f", c[0] / cnt, c[1] / cnt, c[2] / cnt));
        } else A.info("Netz", "ohne Modell (--ohne-modell oder nicht angegeben): Netz aus Schiffbau");

        // der Fischer: am Tag auf dem Weg, nachts vor Anker, der Wechsel um 17 Uhr, Zeitraffer
        double tag = Instant.parse("2026-10-30T00:00:00Z").toEpochMilli();
        Lauf fi = lauf(tr, tag + 8 * 3600e3, 600, 1);
        A.pruefe(fi.phase.equals("FISCHT") && fi.teil == 1, "08:00 UTC: er fischt, Bäume und Netz im Bild (F309 A)", "Phase " + fi.phase + ", Teil " + fi.teil, "FISCHT, 1");
        A.pruefe(Math.abs(fi.fahrt - tr.fischFahrt) <= 0.3, "Fahrt beim Schleppen (Mittel der letzten 300 s)", f("%.2f m/s (Hebel %.2f)", fi.fahrt, fi.hebel), f("%.1f ± 0,3 m/s", tr.fischFahrt));
        A.pruefe(fi.ablage <= 30, "Auf dem Rundkurs: größte Ablage quer", f("%.1f m (Weg %.0f m in 600 s)", fi.ablage, fi.weg), "≤ 30 m [G]");
        A.pruefe(fi.lichter == 5, "Lichter beim Schleppen (KVR Regel 26 b): grün über weiß, Seiten, Heck", fi.lichter + " Lichter", "5 (2 rundum, 2 Seiten, Heck; ohne Topp unter 50 m)");
        A.pruefe(fi.kraengung < 10, "Krängung beim Schleppen", f("höchstens %.1f°", fi.kraengung), "< 10°");
        Lauf an = lauf(tr, tag + 20 * 3600e3, 180, 1);
        double kette = tr.festZahlen.length > 2 ? tr.festZahlen[2] : 30;
        A.pruefe(an.phase.equals("ANKER") && an.teil == 0 && an.lichter == 1, "20:00 UTC: vor Anker, ohne Bäume und Netz, Ankerlicht", "Phase " + an.phase + ", Teil " + an.teil + ", " + an.lichter + " Licht", "ANKER, 0, 1");
        A.pruefe(an.vomAnker <= kette + 25, "Vor Anker: Abstand zum Anker", f("%.1f m nach 180 s", an.vomAnker), f("≤ Kette %.0f m + 25 m", kette));
        Lauf we = lauf(tr, tag + 17 * 3600e3 - 30e3, 90, 1);
        A.pruefe(we.phase.equals("ANKER") && we.wechsel.contains("FISCHT") && we.vomAnker <= kette + 25, "16:59:30 bis 17:01: er holt ein und liegt vor Anker",
                "Phasen " + we.wechsel + f(", %.1f m vom Anker", we.vomAnker), "FISCHT → ANKER");
        Lauf zr = lauf(tr, tag + 10 * 3600e3, 120, 60);
        A.pruefe(zr.phase.equals("FISCHT") && zr.ablage < 2 && Math.abs(zr.fahrt - tr.fischFahrt) < 0.05, "Zeitraffer 60: auf dem Weg nach der Uhr",
                f("Ablage %.2f m, Fahrt %.2f m/s", zr.ablage, zr.fahrt), "< 2 m, Fahrt des Plans");
        Lauf wi = lauf(tr, tag + 10 * 3600e3, 30, 1, 16);
        A.pruefe(wi.phase.equals("ANKER"), "Wind 16 m/s am Tag: er bleibt vor Anker", "Phase " + wi.phase, "ANKER (Wind über 14 m/s) [G]");
    }

    record Lauf(String phase, int teil, double fahrt, double hebel, double ablage, double weg, int lichter, double vomAnker, double kraengung, String wechsel) { }

    static Lauf lauf(Schwimmerangabe tr, double msStart, double dauer, double raffer) throws Exception { return lauf(tr, msStart, dauer, raffer, 3); }

    /** Eine Flotte nur mit dem Trawler, Grund −12 m, Pegel 0, Wind w nach Ost; ab msStart dauer s (Szene) mit raffer. */
    static Lauf lauf(Schwimmerangabe tr, double msStart, double dauer, double raffer, double wind) throws Exception {
        List<Schwimmerangabe> l = new ArrayList<>();
        l.add(tr);
        Flotte fl = new Flotte(l, (x, y) -> -12.0);
        try {
            fl.startMs = msStart - 1000 * T0;
            Flotte.Umwelt u = new Flotte.Umwelt() {
                @Override public double pegel(double ost, double nord) { return 0; }

                @Override public double[] wind() { return new double[] {wind, 0}; }

                @Override public double[] strom(double ost, double nord) { return new double[] {0, 0}; }
            };
            double dt = 1.0 / 30, t = T0;
            fl.neuSetzen();
            int n = (int) Math.round(dauer / (dt * raffer));
            double sumV = 0, sumH = 0, ablage = 0, weg = 0, kr = 0;
            int nv = 0;
            double[] vor = null;
            StringBuilder ph = new StringBuilder();
            String zuletzt = "";
            for (int i = 0; i < n; i++) {
                fl.vorBild(t, raffer, dt, u);
                fl.warte();
                if (fl.fehler != null) throw new IllegalStateException("Flotte: " + fl.fehler);
                Flotte.Schwimmer s = fl.schwimmer.get(0);
                Koerper k = s.koerper;
                String p = s.phase();
                if (!p.equals(zuletzt)) { ph.append(ph.length() > 0 ? " → " : "").append(p); zuletzt = p; }
                double[] o = k.lage(), v = k.geschwindigkeit();
                if (i > 30 && s.fischt()) ablage = Math.max(ablage, abstand(tr.fischerei, o[0], o[1]));
                if (vor != null && s.fischt()) weg += Math.hypot(o[0] - vor[0], o[1] - vor[1]);
                vor = new double[] {o[0], o[1]};
                if (i * dt * raffer >= dauer / 2) { sumV += Math.hypot(v[0], v[1]); sumH += k.hebel; nv++; }
                if (i > 30) kr = Math.max(kr, Math.abs(k.kraengung()));
                t += dt * raffer;
            }
            Flotte.Schwimmer s = fl.schwimmer.get(0);
            double[] o = s.koerper.lage();
            double[] li = fl.lichter(t, fl.lagen());
            double vomAnker = tr.festZahlen.length >= 2 ? Math.hypot(o[0] - tr.festZahlen[0], o[1] - tr.festZahlen[1]) : Double.NaN;
            A.info(f("Lauf ab %s, %.0f s, Zeitraffer %.0f, Wind %.0f m/s", Instant.ofEpochMilli((long) msStart), dauer, raffer, wind),
                    f("Phasen %s; Ort %.0f / %.0f, Kurs %.0f°, Hebel %.2f, Ruder %.2f", ph, o[0], o[1], s.koerper.kurs(), s.koerper.hebel, s.koerper.ruder));
            return new Lauf(s.phase(), (int) fl.teile()[0], sumV / Math.max(1, nv), sumH / Math.max(1, nv), ablage, weg, li.length / 11, vomAnker, kr, ph.toString());
        } finally {
            fl.close();
        }
    }

    /** Abstand des Punkts (x, y) zum geschlossenen Weg (m). */
    static double abstand(double[][] w, double x, double y) {
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < w.length; i++) {
            double[] a = w[i], b = w[(i + 1) % w.length];
            double sx = b[0] - a[0], sy = b[1] - a[1], l2 = sx * sx + sy * sy;
            double u = l2 > 0 ? Math.max(0, Math.min(1, ((x - a[0]) * sx + (y - a[1]) * sy) / l2)) : 0;
            best = Math.min(best, Math.hypot(a[0] + u * sx - x, a[1] + u * sy - y));
        }
        return best;
    }

    // ------------------------------------------------------------------ 2

    static void aufDerBuehne(Szenen sz) throws Exception {
        A.teil("2 Auf der Bühne (Szenario ruhig, Bilder docs/status/T1_*.png)");
        int breite = 1280, hoehe = 720;
        Buehne b = Buehne.ohneFenster(sz.gebiet(), breite, hoehe);
        try {
            SchwimmerCheck.pegel(b, sz);
            Szenario ruhig = sz.szenario("ruhig");
            b.oeffne(ruhig);
            Flotte fl = b.flotte();
            int k = -1;
            for (int i = 0; fl != null && i < fl.schwimmer.size(); i++) if ("baumkurrenkutter".equals(fl.schwimmer.get(i).angabe.art)) k = i;
            A.pruefe(k >= 0, "Trawler in der Flotte des Szenarios ruhig", k < 0 ? "fehlt" : f("Körper %d von %d", k + 1, fl.schwimmer.size()), "da");
            if (k < 0) return;
            double start = b.uhr().start.toEpochMilli();
            double tFisch = (Instant.parse("2026-10-30T10:00:00Z").toEpochMilli() - start) / 1000;
            double tNacht = (Instant.parse("2026-10-30T18:30:00Z").toEpochMilli() - start) / 1000;
            double tMittag = (Instant.parse("2026-10-30T12:00:00Z").toEpochMilli() - start) / 1000;
            // beim Fischen: von querab 140 m und vom Heck schräg 70 m
            bild(b, fl, k, tFisch, breite, hoehe, "T1_Fischen.png", 90, 140, 6, 40, "FISCHT");
            bild(b, fl, k, tFisch + 60, breite, hoehe, "T1_Fischen_nah.png", 150, 70, 8, 45, "FISCHT");
            // an Bord: vom Dach des Ruderhauses nach vorn über Deck, Galgen und Bäume (Ansicht bord_trawler)
            Ansicht ab = sz.ansicht("bord_trawler");
            if (ab != null) {
                Blick bl = new Blick();
                ab.setze(bl, b.gelaende, b.utm(), b.uhr().bei(tFisch + 120));
                bl.groesse(breite, hoehe);
                einschwingen(b, fl, bl, tFisch + 120);
                com.dan.lauf.Kamera kb = b.bordKamera(ab);
                Blick n = kb != null ? kb.weiter(0, tFisch + 130, bl) : null;
                if (n != null) bl = n;
                b.bordKamera(null);
                bl.groesse(breite, hoehe);
                float[] px = b.standbild(bl, tFisch + 130);
                javax.imageio.ImageIO.write(SeegangBilder.bild(px, breite, hoehe), "png", Path.of("docs", "status", "T1_Bord.png").toFile());
                A.pruefe(kb != null && n != null, "An Bord des Trawlers (Ansicht bord_trawler)", f("Bild docs/status/T1_Bord.png; Auge %.0f / %.0f, %.1f m NHN, Richtung %.0f°",
                        bl.ost, bl.nord, bl.hoehe, bl.richtung), "Bordkamera steht");
            }
            // vor Anker bei Tag (Prüfung: die Fischer bleiben vor Anker) und nachts mit dem Ankerlicht
            Flotte.nurAnker = true;
            try {
                bild(b, fl, k, tMittag, breite, hoehe, "T1_Anker.png", 60, 110, 5, 40, "ANKER");
            } finally {
                Flotte.nurAnker = false;
            }
            bild(b, fl, k, tNacht, breite, hoehe, "T1_Anker_Nacht.png", 60, 110, 5, 40, "ANKER");
            // der Krabbenkutter wie bisher (die Schwimmer ohne Atlas sehen aus wie vorher)
            Ansicht ak = sz.ansicht("kutter");
            if (ak != null) {
                Blick bl = new Blick();
                ak.setze(bl, b.gelaende, b.utm(), b.uhr().bei(tMittag));
                bl.groesse(breite, hoehe);
                einschwingen(b, fl, bl, tMittag);
                float[] px = b.standbild(bl, tMittag + 10);
                javax.imageio.ImageIO.write(SeegangBilder.bild(px, breite, hoehe), "png", Path.of("docs", "status", "T1_Kutter.png").toFile());
                A.pruefe(b.schwimmerbild().gezeichnet == fl.schwimmer.size(), "Ansicht kutter (Vergleich mit früheren Bildern)",
                        f("Bild docs/status/T1_Kutter.png, %d von %d Körpern gezeichnet", b.schwimmerbild().gezeichnet, fl.schwimmer.size()), "alle");
            }
        } finally {
            b.close();
        }
    }

    /** Die Flotte zur Zeit t neu setzen und 10 s laufen lassen (wie die Bildschleife mit Zeitraffer 1). */
    static void einschwingen(Buehne b, Flotte fl, Blick bl, double t) throws InterruptedException {
        Blick klein = bl.kopie();
        klein.groesse(320, 180);
        b.standbild(klein, t);
        fl.neuSetzen();
        double dt = 1.0 / 30;
        for (int i = 0; i < 300; i++) {
            b.flotteBild(t + i * dt, 1, dt);
            fl.warte();
        }
    }

    /**
     * Ein Bild des Trawlers zur Zeit t: das Auge seitab (Peilung vom Schiff: ± winkel Grad gegen den Kurs, die Seite zur
     * Sonne) in abstand m, hoch m über dem Wasser, Bildwinkel bw; die Phase soll so sein.
     */
    static void bild(Buehne b, Flotte fl, int k, double t, int breite, int hoehe, String datei, double winkel, double abstand, double hoch, double bw, String soll) throws Exception {
        Blick bl = new Blick();
        bl.groesse(breite, hoehe);
        // erst setzen, dann das Auge an das Schiff
        Schwimmerangabe a = fl.schwimmer.get(k).angabe;
        bl.ost = a.ost; bl.nord = a.nord - 200; bl.hoehe = 10; bl.richtung = 0; bl.neigung = -3; bl.bildwinkel = bw;
        einschwingen(b, fl, bl, t);
        Flotte.Schwimmer s = fl.schwimmer.get(k);
        double[] o = s.koerper.lage();
        double kurs = s.koerper.kurs();
        // die Seite zur Sonne (Vormittag: Süden) [G], sonst im Gegenlicht: Peilung kurs ± winkel, die näher an 165° liegt
        double w1 = (kurs + winkel + 360) % 360, w2 = (kurs - winkel + 360) % 360;
        double pe = Math.toRadians(Math.abs(Math.IEEEremainder(w1 - 165, 360)) <= Math.abs(Math.IEEEremainder(w2 - 165, 360)) ? w1 : w2);
        bl.ost = o[0] + abstand * Math.sin(pe);
        bl.nord = o[1] + abstand * Math.cos(pe);
        bl.hoehe = b.spiegel(bl.ost, bl.nord) + hoch;
        bl.richtung = (Math.toDegrees(Math.atan2(o[0] - bl.ost, o[1] - bl.nord)) + 360) % 360;
        bl.neigung = -Math.toDegrees(Math.atan2(hoch - 3, abstand));
        float[] px = b.standbild(bl, t + 10);
        javax.imageio.ImageIO.write(SeegangBilder.bild(px, breite, hoehe), "png", Path.of("docs", "status", datei).toFile());
        double[] li = fl.lichter(t + 10, fl.lagen());
        A.pruefe(soll.equals(s.phase()) && b.schwimmerbild().gezeichnet == fl.schwimmer.size(), "Bild " + datei,
                f("Phase %s, Ort %.0f / %.0f, Kurs %.0f°, Krängung %.1f°, Pegel %.2f m; %d von %d Körpern gezeichnet; Lichter der Flotte %d",
                        s.phase(), o[0], o[1], kurs, s.koerper.kraengung(), b.spiegel(o[0], o[1]), b.schwimmerbild().gezeichnet, fl.schwimmer.size(), li.length / 11), soll + ", alle gezeichnet");
    }
}
