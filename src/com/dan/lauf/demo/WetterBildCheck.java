package com.dan.lauf.demo;

import com.dan.core.pruef.Attest;
import com.dan.core.raum.Blick;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.lauf.Wetterlage;
import com.dan.render.wetter.Blitze;
import com.dan.render.wetter.Niederschlagbild;
import com.dan.render.wetter.Wetterbild;
import com.dan.render.wetter.Wetterwerte;
import com.dan.render.wetter.Wolkenkarte;
import com.dan.weather.Scenario;
import com.dan.weather.Weather;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.dan.core.pruef.Attest.f;

/**
 * Das Wetter im Bild über Hooge (Wetter-Werkbuch 5, W2). Drei Teile:
 * <ol>
 * <li><b>Ohne Karte:</b> Wolkenkarte gleich verteilt (ein Anteil b der Karte liegt über 1 − b), Blitze bestimmt und so häufig
 * wie gesetzt, die Brücke von der Regie zu den Werten (Lagen → Wolken, Niederschlag, Nebel, Gewitter), die Schneedecke
 * wächst und schmilzt, Ablage der Werte, Zahl der Teilchen, die Himmelsregler neutral.</li>
 * <li><b>Bilder</b> ({@code docs/status/W2_*.png}): Hooge im Szenario „ruhig“ unter sieben Wettern; Prüfungen am Bild:
 * aus ist bitgleich mit ohne Wetter, unter der Decke ist der Himmel grau und der Boden dunkler, im Nebel fällt der
 * Kontrast, die Schneedecke hellt den Boden auf, Niederschlag zeichnet Teilchen, der Blitz leuchtet.</li>
 * <li><b>Bildrate</b> in 1920 × 1080, Stufe hoch: Kartenzeit je Bild (Median über 40) ohne und mit Wetter; Ziel ≥ 30 Bilder/s
 * (WF21 A).</li>
 * </ol>
 * <pre>java --enable-native-access=ALL-UNNAMED -cp dist\Renderer.jar com.dan.lauf.demo.WetterBildCheck [--ohne-karte] [--szenen …]</pre>
 */
public final class WetterBildCheck {
    static final Attest A = new Attest("com.dan.render.wetter (W2: Wetter im Bild)", Wetterbild.VERSION);
    static final int BREITE = 1280, HOEHE = 720;
    static final String ZEIT = "2026-10-30T11:00:00Z";

    public static void main(String[] args) throws Exception {
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen";
        boolean karte = true;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--ohne-karte")) karte = false;
            if (args[i].equals("--szenen") && i + 1 < args.length) datei = args[++i];
        }
        long t0 = System.nanoTime();
        try {
            ohneKarte();
            if (karte) {
                Files.createDirectories(Path.of("docs", "status"));
                Szenen sz = Szenen.lies(new File(datei));
                bilder(sz);
                bildrate(sz);
            }
        } catch (Throwable e) {
            A.fehler(e);
        }
        A.befund(f("Laufzeit %.1f s", (System.nanoTime() - t0) / 1e9));
        Path p = A.schreibe(Path.of("docs", "status", karte ? "W2_Wetterbild.md" : "W2_Wetterbild_ohne_Karte.md"), "W2 – das Wetter im Bild (render.wetter " + Wetterbild.VERSION + ")");
        System.out.println("\nAttest: " + p);
        System.out.println(A.urteil());
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    /** Ein eingeschwungener Stand der freien Regie in der Lage p (Werte von Hand: je Paar Var, Wert). */
    static Weather.Snapshot lage(Weather.Phase p, double t, Object... hand) {
        Weather w = new Weather();
        w.startFree(t, p);
        for (int i = 0; i + 1 < hand.length; i += 2) w.set((Weather.Var) hand[i], ((Number) hand[i + 1]).doubleValue());
        return w.update(t, 0);
    }

    // ------------------------------------------------------------------ 1 ohne Karte

    static void ohneKarte() {
        A.teil("1 Ohne Karte");
        float[] k = Wolkenkarte.rechnen(1885);
        double fehler = 0;
        for (int c = 0; c < 4; c++) for (double b : new double[] {0.2, 0.5, 0.8}) fehler = Math.max(fehler, Math.abs(Wolkenkarte.anteil(k, c, b) - b));
        A.hoechstens("Wolkenkarte: Anteil über 1 − b gegen b (vier Kanäle, b 0,2 0,5 0,8)", fehler, 0.002, "");
        float[] k2 = Wolkenkarte.rechnen(1885);
        A.pruefe(java.util.Arrays.equals(k, k2), "Wolkenkarte: dieselbe Saat, dieselbe Karte", "gleich", "gleich");
        // Kachelbar: der Rand passt zum gegenüberliegenden (Mittel der Sprünge wie im Inneren)
        double rand = 0, innen = 0;
        int n = Wolkenkarte.N;
        for (int y = 0; y < n; y++) {
            rand += Math.abs(k[4 * (y * n + n - 1)] - k[4 * (y * n)]);
            innen += Math.abs(k[4 * (y * n + n / 2)] - k[4 * (y * n + n / 2 - 1)]);
        }
        A.pruefe(rand < 2.5 * innen, "Wolkenkarte kachelbar (Kanal r: Sprung über den Rand gegen Sprung innen)", f("%.3f zu %.3f", rand / n, innen / n), "Rand < 2,5 · innen");
        // Blitze: bestimmt und so häufig wie gesetzt
        int[] soll = {0, 30, 90, 180, 360};
        for (int s = 1; s <= 4; s++) {
            int z = 0;
            for (long j = 0; j < 4 * 3600 / Blitze.FACH; j++) if (Blitze.im(j, s, 1885) != null) z++;
            double jeStunde = z / 4.0;
            A.pruefe(Math.abs(jeStunde - soll[s]) < 0.25 * soll[s] + 4, f("Blitze, Stärke %d: je Stunde", s), f("%.0f", jeStunde), f("%d ± 25 %%", soll[s]));
        }
        Blitze.Blitz b1 = null;
        for (long j = 0; j < 5000 && b1 == null; j++) {
            Blitze.Blitz b = Blitze.im(j, 4, 1885);
            if (b != null && b.art() == 0) b1 = b;
        }
        boolean bestimmt = b1 != null && Blitze.bei(b1.t0() + 0.01, 4, 1885) != null && Blitze.bei(b1.t0() + 0.01, 4, 1885).saat() == b1.saat();
        A.pruefe(bestimmt, "Blitz zur Erde: zur selben Zeit derselbe", bestimmt ? f("bei %.2f s, %.1f km", b1.t0(), b1.abstand() / 1000) : "keiner", "derselbe");
        if (b1 != null) {
            List<double[]> bahn = Blitze.bahn(b1, 900);
            double unten = Double.MAX_VALUE, oben = -1;
            for (double[] s : bahn) {
                unten = Math.min(unten, Math.min(s[1], s[4]));
                oben = Math.max(oben, Math.max(s[1], s[4]));
            }
            A.pruefe(bahn.size() > 100 && unten <= 1e-9 && oben <= 900 + 1e-6, "Bahn des Blitzes: von der Basis (900 m) zum Boden", f("%d Strecken, %.0f … %.0f m", bahn.size(), unten, oben), "> 100, 0 … 900 m");
            double sp = b1.staerke(b1.t0() + 0.001), spaet = b1.staerke(b1.t0() + 1.0);
            A.pruefe(sp > 0.9 * b1.spitze() && spaet < 0.01 * b1.spitze(), "Licht des Blitzes: hell beim Schlag, nach 1 s aus", f("%.2g cd, %.2g cd", sp, spaet), "> 0,9 Spitze, < 1 %");
        }
        // Brücke: Lagen → Werte
        double t = Instant.parse(ZEIT).getEpochSecond();
        Wetterwerte w = new Wetterwerte();
        Wetterlage.uebertragen(lage(Weather.Phase.KLAR, t), 0, w);
        A.pruefe(w.an && w.bedeckung < 0.5 && w.regen == 0 && w.gewitter == 0, "Klar: wenig Wolken, trocken", w.toString(), "Bedeckung < 0,5");
        Wetterlage.uebertragen(lage(Weather.Phase.FRONT, t), 0, w);
        A.pruefe(w.bedeckung > 0.9 && w.art == 3 && w.regen > 1 && w.sonne() < 0.05 && w.diffus() < 0.3, "Front: Nimbostratus, Regen, keine Sonne",
                f("%s; T̄ %.3f, T_d %.2f", w, w.sonne(), w.diffus()), "bedeckt, Art 3, Regen > 1 mm/h");
        Wetterlage.uebertragen(lage(Weather.Phase.GEWITTER, t), 0, w);
        A.pruefe(w.art == 4 && w.gewitter >= 2 && w.schauer() > 0.3, "Gewitter: Cumulonimbus, Blitze, Schauer in der Ferne", f("%s; Schauer %.2f", w, w.schauer()), "Art 4, Gewitter ≥ 2");
        Wetterlage.uebertragen(lage(Weather.Phase.NEBEL, t), 0, w);
        A.pruefe(w.sichtGesamt() < 0.3 && w.nebelBeta() > 0.01, "Seenebel: Sicht unter 300 m, Nebel über die Luft hinaus", f("Sicht %.2f km (Luft %.0f km, Nebel %.2f), β %.4f /m",
                w.sichtGesamt(), w.sichtKm, w.nebel, w.nebelBeta()), "< 0,3 km, β > 0,01");
        Wetterlage.uebertragen(lage(Weather.Phase.SCHNEESTURM, t), 0, w);
        A.pruefe(w.schnee >= 2.5 && Math.hypot(w.windOst, w.windNord) > 12 && w.temperatur < 0 && w.sichtKm < 1, "Schneesturm: Schneefall, Sturm, Frost, Sicht unter 1 km", w + f("; %.1f °C", w.temperatur), "Schnee ≥ 2,5 cm/h, Wind > 12 m/s");
        Wetterlage.uebertragen(lage(Weather.Phase.HAGELSCHAUER, t), 0, w);
        A.pruefe(w.hagel > 0.3, "Hagelschauer: Hagel", w.toString(), "> 0,3");
        // Wind: aus 270° weht nach Ost
        Wetterlage.uebertragen(lage(Weather.Phase.KLAR, t, Weather.Var.DIRECTION, 270, Weather.Var.WIND, 10), 0, w);
        A.pruefe(w.windOst > 9.9 && Math.abs(w.windNord) < 0.1, "Wind aus 270° (10 m/s): weht nach Ost", f("Ost %.2f, Nord %.2f m/s", w.windOst, w.windNord), "Ost 10, Nord 0");
        // Schneedecke über einen Schneesturm (4 h), dann Tauwetter (12 h bei 5 °C)
        Scenario sst = Scenario.snowStorm();
        List<Weather.Snapshot> run = Weather.run(sst, t, sst.hours(), 300, 1885);
        double m = 0;
        for (int i = 1; i < run.size(); i++) m = schnee(m, run.get(i), 300);
        double nachSturm = m;
        Weather.Snapshot tau = lage(Weather.Phase.KLAR, t, Weather.Var.TEMPERATURE, 5);
        for (int i = 0; i < 144; i++) m = schnee(m, tau, 300);
        A.pruefe(nachSturm > 0.05 && m < nachSturm - 0.05, "Schneedecke: wächst im Schneesturm, schmilzt bei 5 °C",
                f("nach dem Szenario „%s“ (%.0f h) %.1f cm, nach 12 h Tau %.1f cm", sst.name(), sst.hours(), 100 * nachSturm, 100 * m), "> 5 cm, dann 5 cm weniger");
        // Ablage
        Wetterlage.uebertragen(lage(Weather.Phase.FRONT, t), 0.03, w);
        w.zeit = 1234.5;
        float[] p = w.packen(470800, 6046470, 3.4, new double[] {100, -2, -200, 5e7, 0, 400});
        boolean ok = p.length == Wetterwerte.FLOATS && p[0] == 1 && Math.abs(p[1] - 34.5f) < 1e-3 && Math.abs(p[2] - 3.4f) < 1e-5 && Math.abs(p[29] - 0.03f) < 1e-6
                && p[39] == 5e7f && p[37] == -2f && p[41] == 400f && p[8] == (float) w.beta() && p[11] == (float) Wetterwerte.KACHEL;
        A.pruefe(ok, "Ablage der Werte (wetter.glsl: an, Zeit mod 600, Augenhöhe; Schneedecke; Blitz; Dichte, Kachel)", ok ? "wie der Aufbau" : java.util.Arrays.toString(p), "wie der Aufbau");
        Wetterwerte aus = new Wetterwerte();
        float[] q = aus.packen(0, 0, 0, null);
        boolean leer = true;
        for (float x : q) leer &= x == 0;
        A.pruefe(leer && aus.sonne() == 1 && aus.bedeckt() == 0 && aus.nebelBeta() == 0, "Ohne Wetter: alles 0, Sonne 1, Himmel klar", leer ? "neutral" : "nicht neutral", "neutral");
        // Teilchen
        Wetterlage.uebertragen(lage(Weather.Phase.FRONT, t), 0, w);
        w.stufe = 2;
        int[] nh = Niederschlagbild.zahlen(w, 1.7);
        w.stufe = 0;
        int[] nn = Niederschlagbild.zahlen(w, 1.7);
        A.pruefe(nh[0] > 5000 && nh[5] > 0 && nn[0] < 0.5 * nh[0], "Teilchen im Landregen: Tropfen und Spritzer, Stufe niedrig gut ein Drittel",
                f("hoch %d + %d Tropfen, %d Spritzer; niedrig %d + %d", nh[0], nh[1], nh[5], nn[0], nn[1]), "> 5 000 nah");
        Wetterlage.uebertragen(lage(Weather.Phase.HAGELSCHAUER, t), 0, w);
        w.stufe = 2;
        int[] nhg = Niederschlagbild.zahlen(w, 1.7);
        A.pruefe(nhg[4] > 400, "Teilchen im Hagelschauer: Körner", f("%d Körner, %d Tropfen", nhg[4], nhg[0]), "> 400");
    }

    static double schnee(double m, Weather.Snapshot s, double dt) {
        double h = dt / 3600;
        m += Math.max(0, s.snow()) * 0.01 * h;
        if (s.temperature() > 0.5) m -= 0.0017 * (s.temperature() - 0.5) * h;
        m -= 0.0002 * Math.max(0, s.rain()) * h;
        return Math.max(0, m);
    }

    // ------------------------------------------------------------------ 2 Bilder

    record Wetter(String name, Weather.Phase phase, double schnee, Object[] hand) { }

    static void bilder(Szenen sz) throws Exception {
        A.teil("2 Bilder (Szenario ruhig, " + ZEIT + ")");
        Szenario s = szenario(sz, "ruhig");
        File gb = sz.gebiet();
        double tEpoch = Instant.parse(ZEIT).getEpochSecond();
        try (Buehne b = Buehne.ohneFenster(gb, BREITE, HOEHE)) {
            b.oeffne(s);
            double t = (Instant.parse(ZEIT).toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            Blick west = blick(sz, b, "westspitze", t), haus = blick(sz, b, "hanswarft_haeuser", t), vogel = blick(sz, b, "vogelblick", t);
            // Belichtung aus dem klaren Bild, dann fest für alle (sonst gleicht sie Wolken und Nebel aus)
            var bel = b.belichtung();
            float[] ohne = b.standbild(west, t);
            double ev = bel.ev();
            bel.evMin = bel.evMax = ev;
            bel.setze(ev);
            ohne = b.standbild(west, t);
            Wetterlage wl = b.wetter();
            wl.aus();
            bel.setze(ev);
            float[] aus = b.standbild(west, t);
            A.pruefe(java.util.Arrays.equals(ohne, aus), "Wetter aus: bitgleich mit dem Bild ohne Wetter", gleich(ohne, aus), "bitgleich");
            Map<String, float[]> bild = new LinkedHashMap<>();
            List<Wetter> wetter = List.of(
                    new Wetter("Klar", Weather.Phase.KLAR, 0, new Object[0]),
                    new Wetter("Haufenwolken", Weather.Phase.KLAR, 0, new Object[] {Weather.Var.COVER, 4.5, Weather.Var.CLOUD, 0}),
                    new Wetter("Landregen", Weather.Phase.FRONT, 0, new Object[0]),
                    new Wetter("Gewitter", Weather.Phase.GEWITTER, 0, new Object[0]),
                    new Wetter("Seenebel", Weather.Phase.NEBEL, 0, new Object[0]),
                    new Wetter("Schneesturm", Weather.Phase.SCHNEESTURM, 0.12, new Object[0]),
                    new Wetter("Hagelschauer", Weather.Phase.HAGELSCHAUER, 0, new Object[0]));
            for (Wetter wt : wetter) {
                Weather.Snapshot st = lage(wt.phase, tEpoch, wt.hand);
                wl.fest(st, wt.schnee);
                bel.setze(ev);
                float[] px = b.standbild(west, t);
                bild.put(wt.name, px);
                schreibe(px, "W2_" + wt.name);
                int[] n = b.niederschlagbild().gezeichnet;
                A.info(wt.name, f("%s; Teilchen %d/%d Regen, %d/%d Schnee, %d Hagel, %d Spritzer; Wolken %d × %d", wl.text(), n[0], n[1], n[2], n[3], n[4], n[5],
                        b.wetterbild().wolkenBreite, b.wetterbild().wolkenHoehe));
            }
            // Prüfungen am Bild
            double[] kH = mittel(bild.get("Klar"), 0, 0.18), fH = mittel(bild.get("Landregen"), 0, 0.18);
            A.pruefe(fH[3] < 0.6 * kH[3] + 0.02, "Landregen: der Himmel grau (Sättigung oben)", f("%.3f gegen klar %.3f", fH[3], kH[3]), "< 0,6 · klar");
            double[] kB = mittel(bild.get("Klar"), 0.65, 1), fB = mittel(bild.get("Landregen"), 0.65, 1);
            A.pruefe(fB[0] < 0.85 * kB[0], "Landregen: der Boden dunkler (keine Sonne)", f("Leuchte %.3f gegen klar %.3f", fB[0], kB[0]), "< 0,85 · klar");
            double cK = kontrast(bild.get("Klar")), cN = kontrast(bild.get("Seenebel"));
            A.pruefe(cN < 0.5 * cK, "Seenebel: der Kontrast fällt", f("%.3f gegen klar %.3f", cN, cK), "< 0,5 · klar");
            A.pruefe(!java.util.Arrays.equals(bild.get("Haufenwolken"), bild.get("Klar")), "Haufenwolken: anders als klar", "anders", "anders");
            // Schneedecke: dasselbe Wetter mit und ohne Decke
            Weather.Snapshot sturm = lage(Weather.Phase.SCHNEESTURM, tEpoch);
            b.niederschlagbild().an = false;
            wl.fest(sturm, 0.12);
            bel.setze(ev);
            float[] mitDecke = b.standbild(haus, t);
            wl.fest(sturm, 0);
            bel.setze(ev);
            float[] ohneDecke = b.standbild(haus, t);
            b.niederschlagbild().an = true;
            schreibe(mitDecke, "W2_Schneedecke_Hanswarft");
            double[] mD = mittel(mitDecke, 0.6, 1), oD = mittel(ohneDecke, 0.6, 1);
            A.pruefe(mD[0] > 1.3 * oD[0], "Schneedecke 12 cm: der Boden heller (Hanswarft von der Fenne)", f("Leuchte %.3f gegen ohne %.3f", mD[0], oD[0]), "> 1,3 · ohne");
            // Niederschlag: dasselbe Wetter mit und ohne Teilchen
            for (Wetter wt : wetter) {
                if (!List.of("Landregen", "Schneesturm", "Hagelschauer").contains(wt.name)) continue;
                Weather.Snapshot st = lage(wt.phase, tEpoch, wt.hand);
                wl.fest(st, wt.schnee);
                b.niederschlagbild().an = true;
                bel.setze(ev);
                float[] mit = b.standbild(haus, t);
                int[] n = b.niederschlagbild().gezeichnet.clone();
                b.niederschlagbild().an = false;
                bel.setze(ev);
                float[] ohneT = b.standbild(haus, t);
                b.niederschlagbild().an = true;
                schreibe(mit, "W2_" + wt.name + "_Hanswarft");
                double d = abstand(mit, ohneT), anteil = geaendert(mit, ohneT, 0.01);
                int summe = 0;
                for (int x : n) summe += x;
                A.pruefe(summe > 0 && anteil > 0.003, wt.name + ": Teilchen im Bild (Hanswarft)", f("%d Teilchen, %.2f %% der Bildpunkte um mehr als 0,01 anders, mittlere Änderung %.4f",
                        summe, 100 * anteil, d), "> 0,3 %");
            }
            // Blitz: ein Schlag zur Erde in Blickrichtung (Westspitze), beim Schlag und eine Sekunde später
            Weather.Snapshot gew = lage(Weather.Phase.GEWITTER, tEpoch);
            wl.fest(gew, 0);
            Blitze.Blitz bz = null;
            long k0 = (long) Math.floor(tEpoch / Blitze.FACH);
            for (long j = k0; j < k0 + 200000 && bz == null; j++) {
                Blitze.Blitz c = Blitze.im(j, gew.thunder(), wl.werte.saat);
                if (c == null || c.art() != 0 || c.abstand() > 9000) continue;
                double az = Math.toDegrees(Math.atan2(c.ost(), c.nord()));
                double dAz = ((az - west.richtung) % 360 + 540) % 360 - 180;
                if (Math.abs(dAz) < 12) bz = c;
            }
            if (bz == null) A.pruefe(false, "Blitz in Blickrichtung gefunden", "keiner", "einer");
            else {
                double tb = t + (bz.t0() + 0.004 - tEpoch);
                bel.setze(ev);
                float[] blitz = b.standbild(west, tb);
                int strecken = b.blitzbild().gezeichnet;
                bel.setze(ev);
                float[] danach = b.standbild(west, tb + 1.0);
                schreibe(blitz, "W2_Blitz");
                long hellB = hell(blitz), hellD = hell(danach);
                A.pruefe(strecken > 100 && hellB > hellD + 50, "Blitz zur Erde: Bahn im Bild, hell beim Schlag",
                        f("%d Strecken, %.1f km, %d helle Bildpunkte gegen %d eine Sekunde später", strecken, bz.abstand() / 1000, hellB, hellD), "> 100 Strecken, > 50 helle mehr");
            }
            // Wolken von oben: Haufen im Vogelblick (Schatten auf dem Land)
            wl.fest(lage(Weather.Phase.KLAR, tEpoch, Weather.Var.COVER, 4.5, Weather.Var.CLOUD, 0), 0);
            bel.setze(ev);
            schreibe(b.standbild(vogel, t), "W2_Haufenwolken_Vogelblick");
            wl.fest(lage(Weather.Phase.KLAR, tEpoch, Weather.Var.COVER, 4.5, Weather.Var.CLOUD, 0), 0);
            bel.setze(ev);
            schreibe(b.standbild(haus, t), "W2_Haufenwolken_Hanswarft");
            A.info("Bilder", "docs/status/W2_*.png");
        }
    }

    static Szenario szenario(Szenen sz, String schluessel) {
        for (Szenario x : sz.szenarien()) if (x.schluessel.equals(schluessel)) return x;
        throw new IllegalArgumentException("Szenario " + schluessel + " fehlt in " + sz.datei);
    }

    static Blick blick(Szenen sz, Buehne b, String ansicht, double t) {
        Ansicht a = sz.ansicht(ansicht);
        if (a == null) throw new IllegalArgumentException("Ansicht " + ansicht + " fehlt");
        Blick bl = new Blick();
        a.setze(bl, b.gelaende, b.utm(), b.uhr().bei(t));
        return bl;
    }

    static void schreibe(float[] p, String name) throws Exception {
        BufferedImage im = new BufferedImage(BREITE, HOEHE, BufferedImage.TYPE_INT_RGB);
        for (int k = 0; k < BREITE * HOEHE; k++) {
            int r = Math.min(255, Math.max(0, Math.round(255 * p[4 * k]))), g = Math.min(255, Math.max(0, Math.round(255 * p[4 * k + 1]))),
                    bb = Math.min(255, Math.max(0, Math.round(255 * p[4 * k + 2])));
            im.setRGB(k % BREITE, k / BREITE, r << 16 | g << 8 | bb);
        }
        ImageIO.write(im, "png", Path.of("docs", "status", name + ".png").toFile());
    }

    static String gleich(float[] a, float[] b) {
        long n = 0;
        for (int i = 0; i < a.length; i++) if (Float.floatToRawIntBits(a[i]) != Float.floatToRawIntBits(b[i])) n++;
        return n == 0 ? "bitgleich" : n + " Werte anders";
    }

    /** Mittel der Zeilen y0 … y1 (Anteile der Höhe): Leuchte, r, g, Sättigung. */
    static double[] mittel(float[] p, double y0, double y1) {
        int a = (int) (y0 * HOEHE), e = (int) (y1 * HOEHE);
        double l = 0, r = 0, g = 0, s = 0;
        long n = 0;
        for (int y = a; y < e; y++)
            for (int x = 0; x < BREITE; x++) {
                int k = 4 * (y * BREITE + x);
                double R = p[k], G = p[k + 1], B = p[k + 2], mx = Math.max(R, Math.max(G, B)), mn = Math.min(R, Math.min(G, B));
                l += 0.2126 * R + 0.7152 * G + 0.0722 * B;
                r += R;
                g += G;
                s += mx > 1e-4 ? (mx - mn) / mx : 0;
                n++;
            }
        return new double[] {l / n, r / n, g / n, s / n};
    }

    /** Standardabweichung der Leuchte über das Bild. */
    static double kontrast(float[] p) {
        double s = 0, q = 0;
        int n = BREITE * HOEHE;
        for (int k = 0; k < n; k++) {
            double l = 0.2126 * p[4 * k] + 0.7152 * p[4 * k + 1] + 0.0722 * p[4 * k + 2];
            s += l;
            q += l * l;
        }
        double m = s / n;
        return Math.sqrt(Math.max(0, q / n - m * m));
    }

    static double abstand(float[] a, float[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i += 4) s += Math.abs(a[i] - b[i]) + Math.abs(a[i + 1] - b[i + 1]) + Math.abs(a[i + 2] - b[i + 2]);
        return s / (3.0 * a.length / 4);
    }

    /** Anteil der Bildpunkte, die sich um mehr als s (in einem Kanal) unterscheiden. */
    static double geaendert(float[] a, float[] b, double s) {
        long n = 0;
        for (int i = 0; i < a.length; i += 4)
            if (Math.abs(a[i] - b[i]) > s || Math.abs(a[i + 1] - b[i + 1]) > s || Math.abs(a[i + 2] - b[i + 2]) > s) n++;
        return n / (a.length / 4.0);
    }

    static long hell(float[] p) {
        long n = 0;
        for (int i = 0; i < p.length; i += 4) if (p[i] > 0.97 && p[i + 1] > 0.97 && p[i + 2] > 0.97) n++;
        return n;
    }

    // ------------------------------------------------------------------ 3 Bildrate

    static void bildrate(Szenen sz) throws Exception {
        A.teil("3 Bildrate 1920 × 1080, Stufe hoch (WF21 A: ≥ 30 Bilder/s)");
        Szenario s = szenario(sz, "ruhig");
        double tEpoch = Instant.parse(ZEIT).getEpochSecond();
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), 1920, 1080)) {
            b.oeffne(s);
            double t = (Instant.parse(ZEIT).toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
            Blick bl = blick(sz, b, "hanswarft_haeuser", t);
            b.standbild(bl, t);
            Wetterlage wl = b.wetter();
            record Fall(String name, Weather.Phase p, double schnee) { }
            List<Fall> faelle = List.of(new Fall("ohne Wetter", null, 0), new Fall("Haufenwolken", Weather.Phase.KLAR, 0), new Fall("Landregen", Weather.Phase.FRONT, 0),
                    new Fall("Gewitter", Weather.Phase.GEWITTER, 0), new Fall("Seenebel", Weather.Phase.NEBEL, 0), new Fall("Schneesturm", Weather.Phase.SCHNEESTURM, 0.12),
                    new Fall("Hagelschauer", Weather.Phase.HAGELSCHAUER, 0));
            double ohne = Double.NaN;
            for (Fall fa : faelle) {
                if (fa.p == null) wl.aus();
                else if (fa.name.equals("Haufenwolken")) wl.fest(lage(fa.p, tEpoch, Weather.Var.COVER, 4.5, Weather.Var.CLOUD, 0), 0);
                else wl.fest(lage(fa.p, tEpoch), fa.schnee);
                b.bildzeiten(bl, t, 5, true);
                Buehne.Bildzeiten bz = b.bildzeiten(bl, t, 40, true);
                double karte = bz.karte()[bz.karte().length / 2], wand = bz.wand()[bz.wand().length / 2];
                double wetterMs = 0;
                StringBuilder ab = new StringBuilder();
                for (var e : bz.abschnitte().entrySet())
                    if (e.getKey().startsWith("Wetter") || e.getKey().startsWith("Niederschlag") || e.getKey().startsWith("Blitz") || e.getKey().startsWith("Himmel, bedeckt")) {
                        wetterMs += e.getValue();
                        ab.append(f("%s %.2f ms; ", e.getKey(), e.getValue()));
                    }
                if (fa.p == null) ohne = karte;
                double fps = 1000 / karte;
                if (fa.p == null) A.info("Bildrate " + fa.name, f("Karte %.2f ms (%.0f Bilder/s), Wand %.2f ms", karte, fps, wand));
                else A.pruefe(fps >= 30, "Bildrate " + fa.name, f("Karte %.2f ms (%.0f Bilder/s, Wetter %.2f ms: %s), Wand %.2f ms, ohne Wetter %.2f ms",
                        karte, fps, wetterMs, ab.toString().trim(), wand, ohne), "≥ 30 Bilder/s");
            }
        }
    }
}
