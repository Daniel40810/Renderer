package com.dan.weather.demo;

import com.dan.weather.Weather;
import com.dan.weather.Weather.Var;
import com.dan.weather.live.BrightSky;
import com.dan.weather.live.Json;
import com.dan.weather.live.LiveQuelle;
import com.dan.weather.live.Livewetter;
import com.dan.weather.live.Netz;
import com.dan.weather.live.OpenMeteo;
import com.dan.weather.live.Ort;
import com.dan.weather.live.Orte;
import com.dan.weather.live.Ortssuche;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Prüfung des Live-Wetters (Wetter W1) ohne Fenster. Ohne Netz an Beispielantworten im Format von Open-Meteo und
 * Bright Sky: JSON-Leser, Einheiten, Messung und Modell (WF14 A), Sicht und Nebel, Schauerzellen, Lagen aus dem
 * Wettercode, die Regie am Live-Wetter (WF13 A), freie Regie hinter dem Ende der Daten, Ablage und Orte. Mit
 * {@code --netz} dazu der echte Abruf für Hooge (Open-Meteo, Bright Sky, Ortssuche) und eine halbe Stunde Regie daran.
 * <pre>
 * LiveCheck [--netz] [--attest datei.md]
 * </pre>
 * Ende „Alles in Ordnung.“ oder die Zahl der Fehler; Exit 0 oder 1.
 */
public final class LiveCheck {
    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** 30.11.2026, 20:00 UTC: Zeit der Beispielmessung. */
    static final double T0 = 1796068800;
    private final List<String> lines = new ArrayList<>();
    private int bad;

    public static void main(String[] a) throws Exception {
        boolean netz = false;
        String attest = null;
        for (int i = 0; i < a.length; i++) {
            if (a[i].equals("--netz")) netz = true;
            else if (a[i].equals("--attest") && i + 1 < a.length) attest = a[++i];
        }
        LiveCheck c = new LiveCheck();
        c.ohneNetz();
        if (netz) c.mitNetz();
        c.lines.add(c.bad == 0 ? "Alles in Ordnung." : c.bad + " Fehler.");
        for (String l : c.lines) System.out.println(l);
        if (attest != null) {
            File f = new File(attest);
            if (f.getAbsoluteFile().getParentFile() != null) f.getAbsoluteFile().getParentFile().mkdirs();
            StringBuilder b = new StringBuilder("# Wetter W1 – LiveCheck\n\nStand " + Instant.now().atZone(ZONE).toLocalDateTime().withNano(0)
                    + (netz ? ", mit Netz" : ", ohne Netz") + ".\n\n```\n");
            for (String l : c.lines) b.append(l).append('\n');
            b.append("```\n");
            Files.writeString(f.toPath(), b.toString(), StandardCharsets.UTF_8);
        }
        System.exit(c.bad == 0 ? 0 : 1);
    }

    private void check(boolean ok, String what) {
        lines.add((ok ? "  ok    " : "  FEHLER") + " " + what);
        if (!ok) bad++;
    }

    private void info(String what) { lines.add("  info   " + what); }

    private static String f(String fmt, Object... a) { return String.format(Locale.GERMAN, fmt, a); }

    // ================================================================== ohne Netz

    void ohneNetz() throws IOException {
        lines.add("Teil 1: ohne Netz (Beispielantworten)");
        // ------------------------------------------------ JSON
        Object j = Json.parse("{\"a\": [1, -2.5e1, null, true], \"b\": {\"c\": \"M\\u00e4rz \\\"x\\\"\"}, \"d\": []}");
        String err = "";
        try { Json.parse("{\"a\": [1, 2}"); } catch (IllegalArgumentException e) { err = e.getMessage(); }
        double[] a = Json.nums(Json.list(j, "a"));
        check(a.length == 4 && a[1] == -25 && Double.isNaN(a[2]) && "März \"x\"".equals(Json.str(Json.obj(j, "b"), "c")) && err.contains("Stelle 11"),
                "JSON-Leser: Zahlen, null, Escapes (\\u00e4), Fehler mit Stelle („" + err + "“)");

        // ------------------------------------------------ Open-Meteo
        OpenMeteo.Modell m = OpenMeteo.lies(beispielOpenMeteo());
        double r1 = m.m("precipitation").at(T0 + 3600 - 450), s8 = m.m("snowfall").at(T0 + 8 * 3600), w3 = m.m("wind_speed_10m").at(T0 + 3 * 3600);
        check(m.m15().get("wind_speed_10m").size() == 209 && Math.abs(r1 - 2.0) < 1e-9 && Math.abs(s8 - 0.7) < 1e-9 && w3 == 8 && m.hoehe() == 1,
                f("Open-Meteo: 209 Werte je 15 min; 0,5 mm je 15 min = %.2f mm/h in der Mitte des Abschnitts; 0,175 cm je 15 min = %.2f cm/h; Wind %.1f m/s", r1, s8, w3));
        String url = OpenMeteo.url(Ort.HOOGE.breite(), Ort.HOOGE.laenge());
        check(url.startsWith("https://api.open-meteo.com/v1/dwd-icon?latitude=54.5710&longitude=8.5480") && url.contains("wind_speed_unit=ms") && url.contains("timeformat=unixtime"),
                "Open-Meteo: Abfrage für Hooge (" + url.length() + " Zeichen, Wind in m/s, Zeiten in s seit 1970)");

        // ------------------------------------------------ Bright Sky
        BrightSky.Messung ma = BrightSky.liesJetzt(beispielJetzt("rain", 0.3, 4000));
        check("Hallig Hooge".equals(ma.station()) && Math.abs(ma.abstandKm() - 1.2) < 1e-9 && ma.nachbarn().contains("Wrixum/Föhr") && ma.nachbarn().contains("Sankt Peter-Ording")
                        && Math.abs(ma.wind() - 10) < 1e-9 && Math.abs(ma.boe() - 15) < 1e-9 && Math.abs(ma.niederschlag() - 1.8) < 1e-9 && ma.sicht() == 4 && ma.zeit() == T0,
                f("Bright Sky jetzt: Station %s (%.1f km, Nachbarn %s), 36 km/h = %.1f m/s, Böe %.1f m/s, 0,3 mm je 10 min = %.1f mm/h, Sicht %.1f km",
                        ma.station(), ma.abstandKm(), ma.nachbarn(), ma.wind(), ma.boe(), ma.niederschlag(), ma.sicht()));
        BrightSky.Stunden st = BrightSky.liesStunden(beispielStunden());
        check(st.zeiten().length == 53 && Math.abs(st.r("sicht").at(T0 + 8 * 3600) - 1.5) < 1e-9 && "snow".equals(st.zustandAt(T0 + 8 * 3600 - 10)),
                f("Bright Sky Stunden: %d Stunden (eine doppelte fällt weg), Sicht im Schnee %.1f km, Zustand %s", st.zeiten().length, st.r("sicht").at(T0 + 8 * 3600), st.zustandAt(T0 + 8 * 3600 - 10)));
        String us = BrightSky.urlStunden(54.571, 8.548, T0, T0 + 3600);
        check(us.contains("date=2026-11-30T20:00:00%2B00:00&last_date=2026-11-30T21:00:00%2B00:00"), "Bright Sky: Zeiten der Abfrage in UTC, das + kodiert");

        // ------------------------------------------------ Messung und Modell
        Ort test = new Ort("Testort", 54.5, 8.5, "");
        Livewetter lw = new Livewetter(test, m, ma, st, 1, 1);
        double wNow = lw.value(Var.WIND, T0 + 300), wHalf = lw.value(Var.WIND, T0 + 1800), wLate = lw.value(Var.WIND, T0 + 7200);
        check(Math.abs(wNow - 10) < 0.1 && Math.abs(wHalf - 9) < 0.01 && wLate == 8 && lw.gewicht(T0 + 7200) == 0,
                f("Messung jetzt, Modell danach (WF14 A): Wind 5 min nach der Messung %.2f m/s (gemessen 10), nach 30 min %.2f, nach 2 h %.2f (Modell 8)", wNow, wHalf, wLate));
        double rr = lw.value(Var.RAIN, T0 + 2 * 3600), ss = lw.value(Var.SNOW, T0 + 8 * 3600);
        check(Math.abs(rr - 2.0) < 1e-9 && Math.abs(ss - 0.7) < 1e-9 && lw.value(Var.RAIN, T0 + 8 * 3600) < 1e-9 && lw.phase(T0 + 2 * 3600) == Weather.Phase.FRONT
                        && lw.phase(T0 + 8 * 3600) == Weather.Phase.SCHNEESTURM && lw.phase(T0 + 15 * 3600) == Weather.Phase.ABKLINGEND && lw.phase(T0 + 30 * 3600) == Weather.Phase.KLAR,
                f("Einheiten und Lagen: Regen %.1f mm/h (Code 63, Front), Schnee %.2f cm/h ohne Regen (Code 73, 15 m/s: Schneesturm), Schauer (Code 80: abklingend), klar",
                        rr, ss));
        double vis = lw.value(Var.VISIBILITY, T0 + 8 * 3600), fog = lw.value(Var.FOG, T0 + 8 * 3600);
        check(Math.abs(vis - 1.5) < 1e-9 && fog == 0, f("Sicht aus den Stundenwerten von Bright Sky: %.1f km im Schnee, kein Nebel", vis));
        // Schauerzellen: Mittel bleibt
        double sum = 0, mx = 0;
        int n = 0;
        for (double t = T0 + 12 * 3600; t < T0 + 24 * 3600; t += 30) { double v = lw.value(Var.RAIN, t); sum += v; mx = Math.max(mx, v); n++; }
        double zsum = 0;
        int zn = 0;
        for (double t = T0; t < T0 + 48 * 3600; t += 20) { zsum += lw.zelle(t); zn++; }
        check(Math.abs(sum / n - 1.0) < 0.08 && mx > 1.5 && Math.abs(zsum / zn - 1) < 0.02,
                f("Schauerzellen (WF13 A): Regenschauer im Mittel %.2f mm/h (Modell 1,0), Spitze %.1f mm/h; Mittel der Zellen über 48 h %.3f", sum / n, mx, zsum / zn));
        // Abruf später als die Messung: bis zum Abruf gilt die Messung
        Livewetter la = new Livewetter(test, m, ma, st, 1, (long) ((T0 + 1800) * 1000));
        double wa = la.value(Var.WIND, T0 + 1800 + 300), wb = la.value(Var.WIND, T0 + 1800 + 7200);
        check(Math.abs(wa - 10) < 0.1 && wb == 8 && Math.abs(la.gewicht(T0 + 1800) - 1) < 1e-9,
                f("Messung 30 min alt beim Abruf: 5 min nach dem Abruf %.2f m/s (gemessen 10), 2 h danach %.2f (Modell)", wa, wb));
        double tend = lw.tendency(T0 + 6 * 3600);
        check(Math.abs(tend - 0.6) < 1e-6, f("Tendenz des Luftdrucks aus dem Modell: %+.1f hPa in 3 h", tend));
        // Nebel jetzt: Sicht 354 m
        Livewetter lf = new Livewetter(test, m, BrightSky.liesJetzt(beispielJetzt("fog", 0.0, 354)), st, 1, 1);
        Weather wf = new Weather();
        wf.startLive(lf, T0 + 300);
        Weather.Snapshot sf = wf.snapshot();
        double soll = Math.exp(Math.log(8) * (1 - lf.gewicht(T0 + 300)) + Math.log(0.354) * lf.gewicht(T0 + 300));
        check(sf.phase() == Weather.Phase.NEBEL && Math.abs(sf.effectiveVisibilityKm() / soll - 1) < 0.01 && sf.fog() > 0.5 && sf.visibilityKm() == 1,
                f("Nebel jetzt: gemessen 354 m, in der Regie %.0f m (Soll %.0f m, Sicht 1 km mit Nebel %.2f), Lage %s", sf.effectiveVisibilityKm() * 1000, soll * 1000, sf.fog(), sf.phase().label));

        // ------------------------------------------------ Regie am Live-Wetter
        Weather w = new Weather();
        w.startLive(lw, T0);
        Weather.Snapshot s0 = w.snapshot();
        for (double t = T0 + 60; t <= T0 + 1800; t += 60) w.update(t, 1);
        Weather.Snapshot s30 = w.snapshot();
        double target = lw.value(Var.WIND, T0 + 1800);
        check(Math.abs(s0.wind() - 10) < 1e-6 && Math.abs(s30.wind() - target) < 0.35 && s30.scenario().equals("Live · Testort") && s30.stepText().contains("Open-Meteo"),
                f("Regie live (WF13 A): Start %.2f m/s, nach 30 min %.2f (Ziel %.2f, Glättung %.0f s), „%s“, „%s“", s0.wind(), s30.wind(), target, w.liveTauS, s30.scenario(), s30.stepText()));
        for (double t = T0 + 1800; t <= T0 + 8 * 3600; t += 300) w.update(t, 1);
        Weather.Snapshot sn8 = w.snapshot();
        check(sn8.phase() == Weather.Phase.SCHNEESTURM && sn8.precipType() == Weather.PrecipType.SCHNEE && Math.abs(sn8.snow() - 0.7) < 0.05 && sn8.rain() < 0.05,
                f("Regie live nach 8 h: %s, %s %.2f cm/h, Regen %.2f mm/h", sn8.phase().label, sn8.precipType().label, sn8.snow(), sn8.rain()));
        // hinter dem Ende der Daten: freie Regie ohne Sprung
        boolean finite = true;
        Weather.Snapshot prev = w.snapshot(), last = prev;
        double jump = 0;
        for (double t = T0 + 8 * 3600 + 300; t <= T0 + 70 * 3600; t += 300) {
            last = w.update(t, 1);
            finite &= Double.isFinite(last.wind()) && Double.isFinite(last.rain()) && Double.isFinite(last.pressure()) && Double.isFinite(last.snow());
            jump = Math.max(jump, Math.abs(last.wind() - prev.wind()));
            prev = last;
        }
        check(finite && last.scenario().endsWith("freie Regie") && !lw.covers(T0 + 60 * 3600) && jump < 3.5,
                f("hinter dem Ende der Daten (%.0f h): „%s“, alle Größen endlich, größter Sprung des Winds je 5 min %.1f m/s", (m.t1() - T0) / 3600, last.scenario(), jump));
        w.stopLive(T0 + 70 * 3600);
        check(w.feed() == null && w.update(T0 + 70 * 3600 + 600, 1).scenario().isEmpty(), "stopLive: freie Regie ohne Quelle");

        // ------------------------------------------------ Ablage und Orte
        File dir = Files.createTempDirectory("wetter").toFile();
        LiveQuelle q0 = new LiveQuelle(test, dir);
        File fm = q0.ablageDatei(test, "openmeteo"), fj = q0.ablageDatei(test, "brightsky_jetzt"), fs = q0.ablageDatei(test, "brightsky_stunden");
        fm.getParentFile().mkdirs();
        Files.writeString(fm.toPath(), beispielOpenMeteo(), StandardCharsets.UTF_8);
        Files.writeString(fj.toPath(), beispielJetzt("rain", 0.3, 4000), StandardCharsets.UTF_8);
        Files.writeString(fs.toPath(), beispielStunden(), StandardCharsets.UTF_8);
        LiveQuelle q = new LiveQuelle(test, dir);
        check(q.daten().hatDaten() && q.covers(T0 + 3600) && q.daten().jetzt != null && q.daten().stunden != null && q.zustand() == LiveQuelle.Zustand.START
                        && q.text(T0).contains("wartet") && Math.abs(q.value(Var.WIND, T0 + 7200) - 8) < 1e-9,
                "Ablage (WF16 A): ohne Netz liest die Quelle die abgelegten Antworten des Orts („" + q.text(T0) + "“), Datei " + fm.getName());
        List<Ort> orte = Orte.laden(dir);
        List<Ort> back = Orte.lies(Files.readString(new File(dir, Orte.DATEI).toPath(), StandardCharsets.UTF_8));
        boolean same = orte.size() == back.size();
        for (int i = 0; same && i < orte.size(); i++) same = orte.get(i).name().equals(back.get(i).name()) && Math.abs(orte.get(i).breite() - back.get(i).breite()) < 1e-4;
        String oerr = "";
        try { Orte.lies("# x\nHooge | 54,57 | 8,55 | Komma geht\nkaputt | Nord | 8"); } catch (IllegalArgumentException e) { oerr = e.getMessage(); }
        check(same && orte.get(0).equals(Ort.HOOGE) && orte.size() == 8 && oerr.contains("Zeile 3") && Orte.lies("A | 54,5 | 8,5").get(0).breite() == 54.5,
                f("Orte (WF15 A): %d Orte als Textdatei, Vorgabe Hooge, Komma oder Punkt, Fehler mit Zeile („%s“)", orte.size(), oerr));
        List<Ort> gef = Ortssuche.lies("{\"results\":[{\"name\":\"Hooge\",\"latitude\":54.5725,\"longitude\":8.5478,\"elevation\":2.0,\"admin1\":\"Schleswig-Holstein\",\"admin2\":\"Kreis Nordfriesland\",\"country\":\"Deutschland\"}],\"generationtime_ms\":0.5}");
        check(gef.size() == 1 && gef.get(0).hinweis().equals("Kreis Nordfriesland, Schleswig-Holstein, Deutschland, 2 m") && Ortssuche.lies("{\"generationtime_ms\":0.3}").isEmpty(),
                "Ortssuche: Antwort gelesen („" + (gef.isEmpty() ? "" : gef.get(0).hinweis()) + "“); ohne Treffer leer");
    }

    // ================================================================== mit Netz

    void mitNetz() throws IOException {
        lines.add("Teil 2: mit Netz (Hooge, " + Instant.now().atZone(ZONE).toLocalDateTime().withNano(0) + ")");
        Ort o = Ort.HOOGE;
        try {
            long a = System.nanoTime();
            String js = Netz.hole(OpenMeteo.url(o.breite(), o.laenge()), 30);
            OpenMeteo.Modell m = OpenMeteo.lies(js);
            double now = System.currentTimeMillis() / 1000.0;
            check(m.m("wind_speed_10m").size() >= 150 && m.covers(now) && m.covers(now + 47 * 3600) && Double.isFinite(m.m("wind_speed_10m").at(now)),
                    f("Open-Meteo: %d Werte je 15 min, %d Stundenwerte, Gitterpunkt %.3f° N %.3f° O in %.0f m, %.0f ms; jetzt Wind %.1f m/s, Code %.0f (%s)",
                            m.m("wind_speed_10m").size(), m.h("pressure_msl").size(), m.breite(), m.laenge(), m.hoehe(), (System.nanoTime() - a) / 1e6,
                            m.m("wind_speed_10m").at(now), m.m("weather_code").nearest(now), Livewetter.codeText(m.m("weather_code").nearest(now))));
            List<String> fehlt = new ArrayList<>();
            for (String k : OpenMeteo.M15.split(",")) if (!m.m15().containsKey(k)) fehlt.add(k);
            for (String k : OpenMeteo.H1.split(",")) if (!m.h1().containsKey(k)) fehlt.add(k + " (Stunde)");
            check(fehlt.isEmpty(), "Open-Meteo: alle Größen der Abfrage in der Antwort" + (fehlt.isEmpty() ? "" : "; es fehlen " + fehlt));
        } catch (Exception e) { check(false, "Open-Meteo: " + e.getMessage()); }
        try {
            BrightSky.Messung j = BrightSky.liesJetzt(Netz.hole(BrightSky.urlJetzt(o.breite(), o.laenge()), 30));
            double age = System.currentTimeMillis() / 1000.0 - j.zeit();
            check(j.station() != null && !j.station().equals("?") && age < 3 * 3600 && Double.isFinite(j.wind()),
                    f("Bright Sky jetzt: %s (%.1f km, Nachbarn %s), Messung von %s (vor %.0f min): Wind %.1f m/s aus %.0f°, Böe %.1f, %s, Sicht %.1f km, %.1f °C, %.0f %%, %.1f hPa, %.1f mm/h",
                            j.station(), j.abstandKm(), j.nachbarn().isEmpty() ? "keine" : j.nachbarn(), uhr(j.zeit()), age / 60, j.wind(), j.richtung(), j.boe(),
                            j.zustand(), j.sicht(), j.temperatur(), j.feuchte(), j.druck(), j.niederschlag()));
            double now = System.currentTimeMillis() / 1000.0;
            BrightSky.Stunden s = BrightSky.liesStunden(Netz.hole(BrightSky.urlStunden(o.breite(), o.laenge(), Math.floor(now / 3600) * 3600 - 3 * 3600, now + 49 * 3600), 30));
            check(s.zeiten().length >= 24 && s.r("sicht").covers(now + 24 * 3600),
                    f("Bright Sky Stunden: %d Stunden bis %s, Sicht in 24 h %.1f km", s.zeiten().length, uhr(s.zeiten()[s.zeiten().length - 1]), s.r("sicht").at(now + 24 * 3600)));
        } catch (Exception e) { check(false, "Bright Sky: " + e.getMessage()); }
        try {
            List<Ort> g = Ortssuche.suche("Hooge");
            Ort best = null;
            for (Ort x : g) if (Math.abs(x.breite() - 54.57) < 0.3 && Math.abs(x.laenge() - 8.55) < 0.3) { best = x; break; }
            check(best != null, f("Ortssuche „Hooge“: %d Treffer, %s", g.size(), best == null ? "keiner bei der Hallig" : best.name() + " " + best.lage() + " (" + best.hinweis() + ")"));
        } catch (Exception e) { check(false, "Ortssuche: " + e.getMessage()); }
        // die Quelle als Ganzes, dann eine halbe Stunde Regie daran
        File dir = Files.createTempDirectory("wetter").toFile();
        try (LiveQuelle q = new LiveQuelle(o, dir)) {
            q.jetztHolen();
            double now = System.currentTimeMillis() / 1000.0;
            Weather w = new Weather();
            w.startLive(q, now);
            Weather.Snapshot s = w.snapshot();
            for (double t = now + 60; t <= now + 1800; t += 60) s = w.update(t, 1);
            check(q.zustand() == LiveQuelle.Zustand.ONLINE && q.covers(now) && s.scenario().startsWith("Live"),
                    f("LiveQuelle %s%s, Ablage %d Dateien; Regie nach 30 min: %s", q.zustand().label, q.meldung().isEmpty() ? "" : " (" + q.meldung() + ")",
                            new File(dir, "live").list() == null ? 0 : new File(dir, "live").list().length, WeatherDemo.describe(s, ZONE).replace("<br>", " · ")));
        }
    }

    static String uhr(double t) {
        var z = Instant.ofEpochSecond((long) t).atZone(ZONE);
        return String.format(Locale.ROOT, "%02d:%02d", z.getHour(), z.getMinute());
    }

    // ================================================================== Beispielantworten

    /**
     * Open-Meteo wie {@link OpenMeteo#url}: 15-min-Werte von T0 − 2 h bis T0 + 50 h. Bis T0 + 6 h Regen (0,5 mm je
     * 15 min, Code 63, 8 m/s), bis 12 h Schnee (0,175 cm und 0,25 mm je 15 min, Code 73, 15 m/s), bis 24 h Schauer
     * (0,25 mm, Code 80, 9 m/s), danach klar (4 m/s). Stundenwerte T0 − 3 h bis T0 + 52 h.
     */
    static String beispielOpenMeteo() {
        StringBuilder t = new StringBuilder(), p = new StringBuilder(), r = new StringBuilder(), s = new StringBuilder(), c = new StringBuilder(),
                ws = new StringBuilder(), wd = new StringBuilder(), wg = new StringBuilder(), te = new StringBuilder(), rh = new StringBuilder();
        for (int k = 0; k < 209; k++) {
            double tt = T0 - 7200 + k * 900, h = (tt - T0) / 3600;
            // der Wert bei tt gilt für die vorangehenden 15 min: Abschnitte nach ihrer Mitte
            double hm = h - 0.125;
            boolean rain = hm < 6, snow = hm >= 6 && hm < 12, shower = hm >= 12 && hm < 24;
            String sep = k == 0 ? "" : ",";
            t.append(sep).append((long) tt);
            p.append(sep).append(rain ? "0.5" : snow ? "0.25" : shower ? "0.25" : "0.0");
            r.append(sep).append(rain ? "0.5" : "0.0");
            s.append(sep).append(snow ? "0.175" : "0.0");
            c.append(sep).append(rain ? 63 : snow ? 73 : shower ? 80 : 0);
            ws.append(sep).append(h < 6 ? 8 : h < 12 ? 15 : h < 24 ? 9 : 4);
            wd.append(sep).append(250);
            wg.append(sep).append(h < 6 ? 14 : h < 12 ? 24 : h < 24 ? 16 : 7);
            te.append(sep).append(h < 6 ? 6 : h < 12 ? -1 : 4);
            rh.append(sep).append(k == 5 ? "null" : "90");
        }
        StringBuilder ht = new StringBuilder(), hp = new StringBuilder(), hs = new StringBuilder(), cc = new StringBuilder(), cl = new StringBuilder(),
                cm = new StringBuilder(), ch = new StringBuilder(), pm = new StringBuilder(), hc = new StringBuilder();
        for (int k = 0; k < 56; k++) {
            double tt = T0 - 3 * 3600 + k * 3600, h = (tt - T0) / 3600, hm = h - 0.5;
            boolean rain = hm < 6, snow = hm >= 6 && hm < 12, shower = hm >= 12 && hm < 24;
            String sep = k == 0 ? "" : ",";
            ht.append(sep).append((long) tt);
            hp.append(sep).append(rain ? "2.0" : snow || shower ? "1.0" : "0.0");
            hs.append(sep).append(shower ? "1.0" : "0.0");
            cc.append(sep).append(rain || snow ? 100 : shower ? 60 : 10);
            cl.append(sep).append(rain || snow ? 90 : 40);
            cm.append(sep).append(50);
            ch.append(sep).append(20);
            pm.append(sep).append(1000 + h * 0.2);
            hc.append(sep).append(rain ? 63 : snow ? 73 : shower ? 80 : 0);
        }
        return "{\"latitude\":54.5,\"longitude\":8.5,\"generationtime_ms\":1.2,\"utc_offset_seconds\":0,\"timezone\":\"GMT\",\"timezone_abbreviation\":\"GMT\",\"elevation\":1.0,"
                + "\"minutely_15_units\":{\"time\":\"unixtime\",\"precipitation\":\"mm\",\"snowfall\":\"cm\"},"
                + "\"minutely_15\":{\"time\":[" + t + "],\"precipitation\":[" + p + "],\"rain\":[" + r + "],\"snowfall\":[" + s + "],\"weather_code\":[" + c
                + "],\"wind_speed_10m\":[" + ws + "],\"wind_direction_10m\":[" + wd + "],\"wind_gusts_10m\":[" + wg + "],\"temperature_2m\":[" + te
                + "],\"relative_humidity_2m\":[" + rh + "]},"
                + "\"hourly_units\":{\"time\":\"unixtime\"},"
                + "\"hourly\":{\"time\":[" + ht + "],\"precipitation\":[" + hp + "],\"showers\":[" + hs + "],\"cloud_cover\":[" + cc + "],\"cloud_cover_low\":[" + cl
                + "],\"cloud_cover_mid\":[" + cm + "],\"cloud_cover_high\":[" + ch + "],\"pressure_msl\":[" + pm + "],\"weather_code\":[" + hc + "]}}";
    }

    /** Bright Sky {@code /current_weather} um T0 an der Station „Hallig Hooge“, Bewölkung und Sicht von Nachbarn. */
    static String beispielJetzt(String condition, double prec10, double visM) {
        return "{\"weather\":{\"source_id\":1,\"timestamp\":\"2026-11-30T20:00:00+00:00\",\"cloud_cover\":100,\"condition\":\"" + condition + "\",\"dew_point\":4.5,"
                + "\"icon\":\"rain\",\"precipitation_10\":" + prec10 + ",\"precipitation_30\":0.9,\"precipitation_60\":1.8,\"pressure_msl\":999.0,\"relative_humidity\":95,"
                + "\"visibility\":" + visM + ",\"wind_direction_10\":240,\"wind_direction_30\":240,\"wind_speed_10\":36.0,\"wind_speed_30\":35.0,"
                + "\"wind_gust_direction_10\":240,\"wind_gust_speed_10\":54.0,\"temperature\":5.0,"
                + "\"fallback_source_ids\":{\"cloud_cover\":2,\"visibility\":3,\"pressure_msl\":2}},"
                + "\"sources\":[{\"id\":1,\"dwd_station_id\":\"05847\",\"observation_type\":\"synop\",\"lat\":54.57,\"lon\":8.55,\"station_name\":\"Hallig Hooge\",\"distance\":1200},"
                + "{\"id\":2,\"station_name\":\"Wrixum/Föhr\",\"distance\":20500},{\"id\":3,\"station_name\":\"Sankt Peter-Ording\",\"distance\":31800}]}";
    }

    /** Bright Sky {@code /weather}: Stunden T0 − 3 h bis T0 + 49 h (dazu eine doppelte Stunde), Schnee von 7 bis 12 h. */
    static String beispielStunden() {
        StringBuilder b = new StringBuilder("{\"weather\":[");
        for (int k = 0; k <= 52; k++) {
            double tt = T0 - 3 * 3600 + k * 3600, h = (tt - T0) / 3600;
            String z = h <= 6 ? "rain" : h <= 12 ? "snow" : "dry";
            String ts = Instant.ofEpochSecond((long) tt).toString().replace("Z", "+00:00");
            b.append(k == 0 ? "" : ",").append("{\"timestamp\":\"").append(ts).append("\",\"source_id\":7,\"cloud_cover\":90,\"condition\":\"").append(z)
                    .append("\",\"precipitation\":").append(h <= 12 ? 1.0 : 0).append(",\"visibility\":").append(h > 6 && h <= 12 ? 1500 : 8000)
                    .append(",\"wind_speed\":30,\"wind_direction\":250,\"wind_gust_speed\":50,\"temperature\":3,\"relative_humidity\":90,\"pressure_msl\":1001}");
            if (k == 10) b.append(",{\"timestamp\":\"").append(ts).append("\",\"visibility\":99999}");
        }
        return b.append("],\"sources\":[{\"id\":7,\"station_name\":\"Hallig Hooge\"}]}").toString();
    }

}
