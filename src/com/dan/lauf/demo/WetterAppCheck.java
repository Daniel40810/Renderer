package com.dan.lauf.demo;

import com.dan.core.pruef.Attest;
import com.dan.core.raum.Blick;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.lauf.Wetterlage;
import com.dan.render.wetter.Blitze;
import com.dan.render.wetter.Wetterbild;
import com.dan.render.wetter.Wetterwerte;
import com.dan.weather.Weather;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static com.dan.core.pruef.Attest.f;
import static com.dan.lauf.demo.WetterBildCheck.abstand;
import static com.dan.lauf.demo.WetterBildCheck.blick;
import static com.dan.lauf.demo.WetterBildCheck.geaendert;
import static com.dan.lauf.demo.WetterBildCheck.lage;
import static com.dan.lauf.demo.WetterBildCheck.schreibe;
import static com.dan.lauf.demo.WetterBildCheck.szenario;

/**
 * Prüfung von Wetter W4 (Wetter-Werkbuch 7, WF28–WF33 A): das Wetter in der Anwendung HalligHooge.
 * <ol>
 * <li><b>Ohne Karte:</b> die Szenendatei – jede Szene hat ein Wetter, das sich setzen lässt (Regiebücher, Lagen, Datei,
 * live, aus), die zwei neuen Szenen; das Regiebuch „Ein Gewitter über Hooge“ und der Schneesturm (Decke); die Uhr des
 * Bilds (Zeitraffer) und die Blitze für den Donner.</li>
 * <li><b>Bilder</b> (Hooge, 1280 × 720): Schnee auf den Dächern (Maske der Häuser: Bild mit und ohne Häuser) und auf
 * den Halmen (Maske des Bewuchses), Ringe des Regens auf dem Wasser (Auge 2,5 m über dem Wasser, Blick hinab), eine
 * Quelle des Winds (Archiv: Regie folgt; Regie: das Bild folgt), dazu Bilder für das Werkbuch.</li>
 * <li><b>Bildrate</b> 1920 × 1080 mit Schneesturm und Gewitter an der Hanswarft (≥ 30 Bilder/s).</li>
 * <li><b>Seit W5a</b> (Wetter-Werkbuch 8): keine Schraffur im Himmel des Gewitters (Teil 2); der Vorlauf des Wetters nach
 * einem Sprung der Zeit (Schneedecke wie Schritt für Schritt) und kein Live-Wetter in einer Aufnahme (Teil 4); seit W6a
 * (Wetter-Werkbuch 9) der Vorlauf auch in der App, wenn die Zeit nach dem Sprung ruht.</li>
 * </ol>
 * <pre>WetterAppCheck [--szenen …\Hooge.szenen] [--ohne-karte]</pre>
 */
public final class WetterAppCheck {
    static final Attest A = new Attest("Wetter W4 – das Wetter in der Anwendung", Wetterbild.VERSION);
    static final int BREITE = WetterBildCheck.BREITE, HOEHE = WetterBildCheck.HOEHE;

    public static void main(String[] args) throws Exception {
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen";
        boolean karte = true;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--ohne-karte")) karte = false;
            if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
        }
        long t0 = System.nanoTime();
        try {
            Files.createDirectories(Path.of("docs", "status"));
            Szenen sz = Szenen.lies(new File(datei));
            ohneKarte(sz);
            if (karte) {
                bilder(sz);
                bildrate(sz);
                vorlauf(sz);                                                // seit W5a
            }
        } catch (Throwable e) {
            A.fehler(e);
        }
        A.befund(f("Laufzeit %.1f s", (System.nanoTime() - t0) / 1e9));
        Path p = A.schreibe(Path.of("docs", "status", karte ? "W4_WetterApp.md" : "W4_WetterApp_ohne_Karte.md"), "W4 – das Wetter in der Anwendung HalligHooge");
        System.out.println("\nAttest: " + p);
        System.out.println(A.urteil());
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ 1 ohne Karte

    static void ohneKarte(Szenen sz) throws Exception {
        A.teil("1 Szenen, Regiebücher, Uhr, Blitze (ohne Karte)");
        int mit = 0, ok = 0;
        List<String> schlecht = new ArrayList<>();
        try (Wetterlage wl = new Wetterlage()) {
            wl.ordner = Files.createTempDirectory("wetter_w4").toFile();   // keine Ablage des Nutzers, kein Netz
            for (Szenario s : sz.szenarien()) {
                if (s.wetter != null) mit++;
                String w = Buehne.wetterText(s);
                if (w.equalsIgnoreCase("live")) {
                    ok++;
                    continue;                                               // live startete die Quelle (Netz); das prüft LiveCheck
                }
                try {
                    Buehne.setzeWetter(wl, w);
                    Weather.Snapshot st = wl.stand(1_793_000_000);
                    if (w.equalsIgnoreCase("aus") ? st == null : st != null) ok++;
                    else schlecht.add(s.schluessel);
                } catch (RuntimeException e) {
                    schlecht.add(s.schluessel + ": " + e.getMessage());
                }
            }
            A.pruefe(schlecht.isEmpty() && mit >= 14, "WF29 A: jede Szene hat ein Wetter, das sich setzen lässt", f("%d Szenen, %d mit Zeile wetter, %d gesetzt%s",
                    sz.szenarien().size(), mit, ok, schlecht.isEmpty() ? "" : ", Fehler " + schlecht), "alle, ≥ 14 mit Zeile");
            Szenario sch = szenario(sz, "schneesturm"), gew = szenario(sz, "gewitter");
            A.pruefe("regie".equals(sch.wetterWind) && "regie".equals(gew.wetterWind) && sch.archiv != null && gew.archiv != null,
                    "Neue Szenen „Schneesturm über Hooge“ und „Gewitter über Hooge“ mit Wind der Regie (WF30 A)", sch.name + "; " + gew.name, "beide");
            // Gewitter: das Regiebuch aus der Datei
            Buehne.setzeWetter(wl, Buehne.wetterText(gew));
            double t0 = 1_793_000_000, maxR = 0, maxB = 0, maxH = 0;
            int maxG = 0;
            for (double t = t0; t <= t0 + 4 * 3600; t += 60) {
                Weather.Snapshot st = wl.stand(t);
                maxR = Math.max(maxR, st.rain());
                maxG = Math.max(maxG, st.thunder());
                maxB = Math.max(maxB, st.wind());
                maxH = Math.max(maxH, st.hail());
            }
            A.pruefe(maxR >= 15 && maxG >= 3 && maxB >= 12 && maxH > 0.05, "Regiebuch „" + wl.szenario().name() + "“ (Datei): Wolkenbruch, Gewitter, Böenwalze, Graupel",
                    f("Regen bis %.0f mm/h, Gewitter bis %d, Wind bis %.0f m/s, Hagel bis %.2f", maxR, maxG, maxB, maxH), "≥ 15, ≥ 3, ≥ 12, > 0,05");
            // Schneesturm: die Decke wächst
            Buehne.setzeWetter(wl, Buehne.wetterText(sch));
            double maxDecke = 0;
            for (double t = t0; t <= t0 + 16 * 3600; t += 120) {
                wl.stand(t);
                maxDecke = Math.max(maxDecke, wl.werte.schneedecke);
            }
            A.pruefe(maxDecke > 0.05, "„Ein Schneesturm“: die Schneedecke wächst (Dächer und Halme bekommen Schnee)", f("bis %.0f cm", 100 * maxDecke), "> 5 cm");
        }
        // Uhr des Bilds
        Wetterwerte w = new Wetterwerte();
        w.zeit = 1_793_000_000;
        boolean ohneUhr = w.bildzeit() == w.zeit && w.zugFaktor() == 1;
        w.uhr = 12.5;
        w.raffer = 300;
        A.pruefe(ohneUhr && w.bildzeit() == 12.5 && w.zugFaktor() == 20, "Uhr des Bilds: Tropfen und Blitze in wirklicher Zeit, Wolken höchstens 20-fach",
                f("ohne Uhr die Szenenzeit (%s), mit Uhr %.1f s, Zug × %.0f bei Zeitraffer 300", ohneUhr, w.bildzeit(), w.zugFaktor()), "ja, 20");
        // Blitze für den Donner: Stufe 4 sechs je Minute im Mittel
        int n = 0;
        for (long k = 0; k < 4000; k++) if (Blitze.im(k, 4, 7) != null) n++;
        double jeMin = n / (4000 * Blitze.FACH / 60);
        A.pruefe(jeMin > 4.5 && jeMin < 7.5, "Blitze für den Donner (WF31 A): Stufe 4 rund 6 je Minute", f("%.1f je Minute (100 min)", jeMin), "4,5 … 7,5");
    }

    // ------------------------------------------------------------------ 2 Bilder

    static Weather.Snapshot fest(Weather.Phase p, double t, Object... hand) { return lage(p, t, hand); }

    /** Mittlere Leuchte der Bildpunkte, die in der Maske stehen. */
    static double leuchte(float[] p, boolean[] maske) {
        double s = 0;
        long n = 0;
        for (int k = 0; k < maske.length; k++)
            if (maske[k]) {
                s += 0.2126 * p[4 * k] + 0.7152 * p[4 * k + 1] + 0.0722 * p[4 * k + 2];
                n++;
            }
        return n == 0 ? Double.NaN : s / n;
    }

    /** Maske der Bildpunkte, die sich zwischen a und b um mehr als s unterscheiden. */
    static boolean[] maske(float[] a, float[] b, double s) {
        boolean[] m = new boolean[a.length / 4];
        for (int k = 0; k < m.length; k++)
            m[k] = Math.abs(a[4 * k] - b[4 * k]) + Math.abs(a[4 * k + 1] - b[4 * k + 1]) + Math.abs(a[4 * k + 2] - b[4 * k + 2]) > s;
        return m;
    }

    static int zahl(boolean[] m) {
        int n = 0;
        for (boolean x : m) if (x) n++;
        return n;
    }

    static void bilder(Szenen sz) throws Exception {
        A.teil("2 Bilder (Hooge, " + BREITE + " × " + HOEHE + ")");
        Szenario sch = szenario(sz, "schneesturm");
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), BREITE, HOEHE)) {
            b.oeffne(sch);
            String zeit = "2026-10-30T10:30:00Z";
            double tE = Instant.parse(zeit).getEpochSecond();
            double t = (Instant.parse(zeit).toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            Blick haus = blick(sz, b, "hanswarft_haeuser", t);
            var bel = b.belichtung();
            b.standbild(haus, t);
            double ev = bel.ev();
            bel.evMin = bel.evMax = ev;
            Wetterlage wl = b.wetter();
            Weather.Snapshot schnee = fest(Weather.Phase.SCHNEESTURM, tE);
            b.niederschlagbild().an = false;
            // Masken: Häuser und Bewuchs (Bild mit und ohne sie, ohne Schnee)
            wl.fest(schnee, 0);
            bel.setze(ev);
            float[] ohneDecke = b.standbild(haus, t);
            b.haeuser(false);
            bel.setze(ev);
            float[] ohneHaeuser = b.standbild(haus, t);
            b.haeuser(true);
            b.bewuchs(false);
            bel.setze(ev);
            float[] ohneBewuchs = b.standbild(haus, t);
            b.bewuchs(true);
            boolean[] mH = maske(ohneDecke, ohneHaeuser, 0.03), mB = maske(ohneDecke, ohneBewuchs, 0.03);
            wl.fest(schnee, 0.15);
            bel.setze(ev);
            float[] mitDecke = b.standbild(haus, t);
            double lHo = leuchte(ohneDecke, mH), lHm = leuchte(mitDecke, mH), lBo = leuchte(ohneDecke, mB), lBm = leuchte(mitDecke, mB);
            // seit W4b: die Dächer sind ein Teil der Häuser (Wände bleiben dunkel) – gezählt wird, was um mehr als 0,08 heller wird
            int heller = 0;
            for (int k = 0; k < mH.length; k++)
                if (mH[k] && 0.2126 * (mitDecke[4 * k] - ohneDecke[4 * k]) + 0.7152 * (mitDecke[4 * k + 1] - ohneDecke[4 * k + 1])
                        + 0.0722 * (mitDecke[4 * k + 2] - ohneDecke[4 * k + 2]) > 0.08) heller++;
            double anteilD = heller / (double) Math.max(1, zahl(mH));
            A.pruefe(zahl(mH) > 2000 && anteilD > 0.15 && lHm > 1.1 * lHo, "WF33 A: Schnee auf den Dächern (15 cm Decke, Bildpunkte der Häuser)",
                    f("%d Bildpunkte, davon %.0f %% um mehr als 0,08 heller (die Dächer); Leuchte %.3f gegen ohne Decke %.3f (× %.2f)", zahl(mH), 100 * anteilD, lHm, lHo,
                            lHm / lHo), "> 2000, > 15 %, × > 1,1");
            A.pruefe(zahl(mB) > 2000 && lBm > 1.2 * lBo, "WF33 A: Schnee auf Halmen und Gehölzen (Bildpunkte des Bewuchses)",
                    f("%d Bildpunkte, Leuchte %.3f gegen ohne Decke %.3f (× %.2f)", zahl(mB), lBm, lBo, lBm / lBo), "> 2000, × > 1,2");
            schreibe(ohneDecke, "W4_Hanswarft_ohne_Decke");
            b.niederschlagbild().an = true;
            bel.setze(ev);
            schreibe(b.standbild(haus, t), "W4_Schneesturm_Hanswarft");
            // Regen auf dem Wasser: seit W4c an der Westspitze um 14:30 UTC (Hochwasser: das Wasser reicht bis an den unteren
            // Bildrand, wenige Meter vor dem Auge – dort löst ein Bildpunkt die Ringe von 3 cm auf); gemessen im unteren Drittel
            double tW = (Instant.parse("2026-10-30T14:30:00Z").toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            Blick wasser = blick(sz, b, "westspitze", tW);
            t = tW;
            Weather.Snapshot regen = fest(Weather.Phase.FRONT, tE, Weather.Var.RAIN, 12, Weather.Var.WIND, 3, Weather.Var.FOG, 0, Weather.Var.VISIBILITY, 20);
            Weather.Snapshot trocken = fest(Weather.Phase.FRONT, tE, Weather.Var.RAIN, 0, Weather.Var.WIND, 3, Weather.Var.FOG, 0, Weather.Var.VISIBILITY, 20);
            b.niederschlagbild().an = false;
            bel.evMin = -30;
            bel.evMax = 30;
            wl.fest(trocken, 0);
            b.standbild(wasser, t);
            double evW = bel.ev();
            bel.evMin = bel.evMax = evW;
            bel.setze(evW);
            float[] ohneR = b.standbild(wasser, t);
            wl.fest(regen, 0);
            bel.setze(evW);
            float[] mitR = b.standbild(wasser, t);
            int y0 = (int) (HOEHE * 2 / 3.0) * BREITE * 4;
            float[] uO = java.util.Arrays.copyOfRange(ohneR, y0, ohneR.length), uM = java.util.Arrays.copyOfRange(mitR, y0, mitR.length);
            double anteil = geaendert(uO, uM, 0.01), ab = abstand(uO, uM);
            // seit W4d: die Ringe (3 cm) löst ein Bildpunkt nur bis rund 15 m auf, dahinter wirken sie als Glitzern – im unteren
            // Drittel (rund 5 bis 15 m) ändert sich darum nur ein Teil der Bildpunkte [G]
            A.pruefe(anteil > 0.01 && ab > 0.001, "WF33 A: Ringe des Regens auf dem Wasser (12 mm/h, ohne Tropfen in der Luft; Westspitze bei Hochwasser, unteres Drittel)",
                    f("%.1f %% der Bildpunkte geändert (> 0,01), mittlerer Abstand %.4f", 100 * anteil, ab), "> 1 %, > 0,001");
            schreibe(mitR, "W4_Regenringe");
            schreibe(ohneR, "W4_Wasser_trocken");
            b.niederschlagbild().an = true;
        }
        // Eine Quelle des Winds (WF30 A)
        Szenario sturm = szenario(sz, "sturm");
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 640, 360)) {
            b.wetterDerSzene(true);
            b.oeffne(sturm);
            double t = (Instant.parse("2026-10-25T14:00:00Z").toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            Blick bl = blick(sz, b, "westspitze", t);
            b.standbild(bl, t);
            b.standbild(bl, t + 60);
            Wetterlage wl = b.wetter();
            Weather.Snapshot st = wl.stand();
            var bi = b.bild();
            double datenW = Math.hypot(bi.windDatenU, bi.windDatenV);
            A.pruefe(!b.windRegie() && st != null && Math.abs(st.wind() - datenW) < 0.5 && wl.art() == Wetterlage.Art.FREI,
                    "WF30 A, Archiv-Szene „" + sturm.name + "“: die Regie folgt dem Wind des Archivs", f("Lage %s, Regie %.1f m/s, Archiv %.1f m/s", st == null ? "–" : st.phase().label,
                            st == null ? Double.NaN : st.wind(), datenW), "± 0,5 m/s");
            b.windRegie(true);
            b.standbild(bl, t + 120);                                       // der Wechsel löst die Handwerte der Szene
            wl.regie.set(Weather.Var.WIND, 7);
            b.standbild(bl, t + 180);                                       // zwölf Durchgänge: ab dem zweiten liest das Bild den Wind der Regie
            double bw = Math.hypot(bi.windU, bi.windV);
            A.pruefe(Math.abs(bw - 7) < 0.3 && bi.windAussen != null, "WF30 A, Wind der Regie: das Bild (Wasser, Bewuchs, Ton) folgt der Regie",
                    f("Bild %.2f m/s bei Regie 7 m/s, Archiv %.1f m/s", bw, Math.hypot(bi.windDatenU, bi.windDatenV)), "± 0,3 m/s");
        }
        // Wetter der Szene beim Öffnen
        Szenario gew = szenario(sz, "gewitter");
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), BREITE, HOEHE)) {
            b.wetterDerSzene(true);
            b.oeffne(gew);
            Wetterlage wl = b.wetter();
            A.pruefe(wl.art() == Wetterlage.Art.SZENARIO && wl.szenario() != null && wl.szenario().name().contains("Gewitter") && b.windRegie(),
                    "WF29 A: „" + gew.name + "“ öffnet mit seinem Regiebuch und dem Wind der Regie", wl.szenario() == null ? "–" : wl.szenario().name(), "ja");
            double tE = Instant.parse("2026-10-30T14:30:00Z").getEpochSecond();
            double t = (Instant.parse("2026-10-30T14:30:00Z").toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            Blick bl = blick(sz, b, "westspitze", t);
            b.standbild(bl, t);
            wl.fest(fest(Weather.Phase.GEWITTER, tE, Weather.Var.RAIN, 25, Weather.Var.THUNDER, 4, Weather.Var.WIND, 15), 0);
            float[] gw = b.standbild(bl, t);
            schreibe(gw, "W4_Gewitter_Westspitze");
            // seit W5a (Befund W4d: feine Schraffur im Himmel, zu 0,76 mit dem Zittern der fernen Vorhänge verbunden)
            double schr = schraffur(gw, 0, HOEHE * 100 / 720);
            A.pruefe(schr < 0.01, "W5a: keine Schraffur im Himmel des Gewitters (oberes Siebtel: mittlere Abweichung vom Mittel der 3 × 3 Nachbarn)",
                    f("%.4f (Lauf W4d: 0,0375; am Horizont 0,0007)", schr), "< 0,010");
            A.info("Bilder", "W4_Schneesturm_Hanswarft, W4_Hanswarft_ohne_Decke, W4_Regenringe, W4_Wasser_trocken, W4_Gewitter_Westspitze");
        }
    }

    /**
     * Seit W5a: das feine Muster eines Bildausschnitts (Zeilen y0 bis y1): die mittlere Abweichung der Leuchte (sRGB) vom
     * Mittel ihrer 3 × 3 Nachbarn. Wolken und Himmel ändern sich langsam; Rauschen und Schraffur heben den Wert.
     */
    static double schraffur(float[] p, int y0, int y1) {
        double s = 0;
        long n = 0;
        for (int y = Math.max(1, y0); y < Math.min(HOEHE - 1, y1); y++)
            for (int x = 1; x < BREITE - 1; x++) {
                double m = 0;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) m += leuchte(p, (y + dy) * BREITE + x + dx);
                s += Math.abs(leuchte(p, y * BREITE + x) - m / 9);
                n++;
            }
        return n == 0 ? Double.NaN : s / n;
    }

    static double leuchte(float[] p, int k) { return 0.2126 * p[4 * k] + 0.7152 * p[4 * k + 1] + 0.0722 * p[4 * k + 2]; }

    // ------------------------------------------------------------------ 3 Bildrate

    static void bildrate(Szenen sz) throws Exception {
        A.teil("3 Bildrate 1920 × 1080, Stufe hoch (≥ 30 Bilder/s)");
        Szenario s = szenario(sz, "schneesturm");
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 1920, 1080)) {
            b.oeffne(s);
            String zeit = "2026-10-30T10:30:00Z";
            double tE = Instant.parse(zeit).getEpochSecond();
            double t = (Instant.parse(zeit).toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            Blick bl = blick(sz, b, "hanswarft_haeuser", t);
            b.standbild(bl, t);
            Wetterlage wl = b.wetter();
            record Fall(String name, Weather.Snapshot st, double decke) { }
            List<Fall> faelle = List.of(new Fall("ohne Wetter", null, 0), new Fall("Schneesturm mit Decke 15 cm", fest(Weather.Phase.SCHNEESTURM, tE), 0.15),
                    new Fall("Gewitter mit Regen 25 mm/h", fest(Weather.Phase.GEWITTER, tE, Weather.Var.RAIN, 25, Weather.Var.THUNDER, 4), 0));
            double ohne = Double.NaN;
            for (Fall fa : faelle) {
                if (fa.st == null) wl.aus();
                else wl.fest(fa.st, fa.decke);
                b.bildzeiten(bl, t, 5, true);
                Buehne.Bildzeiten bz = b.bildzeiten(bl, t, 40, true);
                double karte = bz.karte()[bz.karte().length / 2], wand = bz.wand()[bz.wand().length / 2];
                if (fa.st == null) ohne = karte;
                double fps = 1000 / karte;
                if (fa.st == null) A.info("Bildrate " + fa.name, f("Karte %.2f ms (%.0f Bilder/s), Wand %.2f ms", karte, fps, wand));
                else A.pruefe(fps >= 30, "Bildrate " + fa.name + " an der Hanswarft", f("Karte %.2f ms (%.0f Bilder/s), Wand %.2f ms, ohne Wetter %.2f ms", karte, fps, wand, ohne),
                        "≥ 30 Bilder/s");
            }
        }
    }

    // ------------------------------------------------------------------ 4 Vorlauf und Aufnahme (seit W5a)

    static void vorlauf(Szenen sz) throws Exception {
        A.teil("4 Vorlauf des Wetters, kein Live in einer Aufnahme (W5a)");
        Szenario sch = szenario(sz, "schneesturm");
        double tb, t, d2;
        Blick bl;
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 640, 360)) {
            b.wetterFilm(true);
            b.wetterDerSzene(true);
            b.oeffne(sch);
            // die Uhr zählt ab dem Anfang des Archivs; die Szene (und ihr Wetter) beginnt um 07:00 UTC (Befund Lauf WetterW5a)
            tb = b.uhr().t(sch.beginn);
            double eb = sch.beginn.toEpochMilli() / 1000.0;
            t = b.uhr().t(Instant.parse("2026-10-30T15:20:00Z"));
            bl = blick(sz, b, "hanswarft_haeuser", t);
            b.standbild(bl, tb);                                            // zu Beginn (dort beginnt die Regie, wie in der App)
            double d0 = b.wetter().werte.schneedecke;
            b.standbild(bl, t);                                             // Sprung: das Wetter läuft vom Beginn vor
            double d1 = b.wetter().werte.schneedecke;
            // Gegenprobe: dasselbe Regiebuch Schritt für Schritt (alle 2 min) vom Beginn bis 15:20 UTC
            try (Wetterlage wl = new Wetterlage()) {
                wl.ordner = Files.createTempDirectory("wetter_w5a").toFile();
                Buehne.setzeWetter(wl, Buehne.wetterText(sch));
                double e = eb + (t - tb);
                for (double tt = eb; tt < e; tt += 120) wl.stand(tt, 0);
                wl.stand(e, 0);
                d2 = wl.werte.schneedecke;
            }
            A.pruefe(d0 < 0.001 && d1 > 0.01 && Math.abs(d1 - d2) < 0.002, "W5a: nach einem Sprung der Zeit läuft das Wetter vom Beginn der Szene vor (Vorschau, Film)",
                    f("Schneedecke zu Beginn %.1f cm, nach dem Sprung auf 15:20 UTC %.1f cm, Schritt für Schritt %.1f cm", 100 * d0, 100 * d1, 100 * d2),
                    "0, > 1 cm, gleich ± 2 mm");
        }
        // seit W6a: dasselbe in der App (ohne wetterFilm) – das Wetter rechnet nach, sobald die Zeit 0,3 s ruht
        try (Buehne a = Buehne.ohneFenster(sz.gebiet(), 640, 360)) {
            a.wetterDerSzene(true);
            a.oeffne(sch);
            a.standbild(bl, tb);
            a.standbild(bl, t);                                         // Sprung wie am Schieber
            double c1 = a.wetter().werte.schneedecke;
            Thread.sleep(Buehne.WETTER_NACHRECHNEN_MS + 150);
            a.standbild(bl, t);                                         // die Zeit ruht: nachrechnen
            double c2 = a.wetter().werte.schneedecke, ms = a.wetterVorlaufMs();
            A.pruefe(Math.abs(c2 - d2) < 0.002 && ms < 100, "W6a: auch in der App rechnet das Wetter nach einem Sprung nach, sobald die Zeit ruht",
                    f("Schneedecke gleich nach dem Sprung %.1f cm, %d ms später %.1f cm (Schritt für Schritt %.1f cm); Vorlauf %.1f ms",
                            100 * c1, Buehne.WETTER_NACHRECHNEN_MS + 150, 100 * c2, 100 * d2, ms), "gleich ± 2 mm, < 100 ms");
        }
        // Live gehört nicht in eine Aufnahme (die Szene „ruhig“ für diese Probe mit Live-Wetter)
        Szenario ru = szenario(sz, "ruhig");
        String alt = ru.wetter;
        ru.wetter = "live";
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 320, 180)) {
            b.wetterFilm(true);
            b.wetterDerSzene(true);
            b.oeffne(ru);
            A.pruefe(!b.wetterAn(), "W5a: kein Live-Wetter in einer Aufnahme (ein Film ist aus dem Archiv)", b.wetterAn() ? "Wetter an: " + b.wetterKurz() : "ohne Wetter", "ohne Wetter");
        } finally {
            ru.wetter = alt;
        }
    }
}
