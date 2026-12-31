package com.dan.lauf;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Die Szenendatei eines Projekts (Werkbuch HalligHooge Teil B, B.3; F71 A): Gebiet, Pegel, Ansichten und Szenarien als
 * Text, im Format des Rezepts der Aufbereitung – je Zeile {@code Schlüssel = Wert}, {@code #} beginnt einen Kommentar
 * (am Zeilenanfang oder nach einem Leerzeichen). Pfade ohne Laufwerk gelten relativ zum Ordner der Datei.
 * <pre>
 * gebiet                        = D:\Daten\HalligHooge\gebiet
 * pegel.name                    = Hooge
 * pegel.ort                     = 470410 6048090      # UTM Ost Nord
 * pegel.umkreis                 = 300                 # m: die tiefste Zelle im Umkreis gilt
 * pegel.marke                   = 2.01                # m NHN: Wasser darüber wird als Band gezeigt
 * pegel.marke.name              = Landunter
 *
 * ansicht.westspitze.name       = Deich an der Westspitze
 * ansicht.westspitze.ort        = 468290 6047690
 * ansicht.westspitze.hoehe      = 1.7 boden           # m über dem Boden; oder: 300 nhn
 * ansicht.westspitze.richtung   = 259                 # Grad von Nord über Ost; oder: sonne
 * ansicht.westspitze.neigung    = -2
 * ansicht.westspitze.bildwinkel = 55
 * ansicht.westspitze.wasser     = 1.5                 # seit S3c-5: mindestens so hoch über Wasser + Hs/2 (Vorgabe 1,5 m)
 *
 * szenario.sturm.name           = Sturmflut, 25.10.2026
 * szenario.sturm.archiv         = D:\Daten\HalligHooge\_p6\archiv
 * szenario.sturm.beginn         = 2026-10-25T10:00:00Z   # Szenenzeit beim Öffnen (ohne: der erste Stand)
 * szenario.sturm.zeitraffer     = 300
 * szenario.sturm.ansicht        = westspitze
 *
 * szenario.live.name            = Live
 * szenario.live.start           = 2026-10-29T00:00:00Z   # ohne archiv: der Lauf rechnet neben dem Bild
 * szenario.live.stufen          = G0 | G1 | G2 G3
 * szenario.live.fenster3        = 600 850 500 400        # G3 als Fenster: i0 j0 ni nj
 * szenario.live.sediment        = an                     # nur live, seit P9c: der Lauf rechnet das Sediment mit
 * szenario.sediment.schwebstoff = 20                     # g/m³, wo kein Netz des Sediments die Trübung gibt (seit P9b; sonst die Vorgabe 30)
 * szenario.sturm.wetter         = lage Sturm             # seit Wetter W4: live | aus | lage &lt;Lage&gt; | Name eines Regiebuchs
 * szenario.sturm.wetter.wind    = szene                  # seit Wetter W4: szene (Regie folgt dem Wind des Archivs) | regie
 *
 * belichtung                    = licht                  # seit Amrum E1: mittel (Vorgabe) | licht (nach dem Licht der Szene, heller Sand bleibt hell); auch je Szenario
 * belichtung.albedo             = 0.10                   # dabei: Albedo der gedachten Fläche (kleiner: heller)
 * haeuser.schatten              = sparsam                # seit Amrum K1: nur Häuser, Wege und Laternen in die Schattenkarten, deren Schatten im Bild zu sehen sein kann (Vorgabe alle; dasselbe Bild)
 * seegang.ruht                  = unsichtbar             # seit Amrum L1: Wellen, Schaum und Netz des Wassers ruhen, solange im Bild kein Wasser zu sehen ist (Vorgabe nie)
 * seegang.schaum                = sparsam                # seit Amrum L1: im Zeitraffer der Schaum in einem Teilschritt je Bild statt bis zu vier (Vorgabe genau)
 * himmel.uebergang              = weich                  # seit Amrum I1: die Himmelsansicht im Zeitraffer seltener rechnen und überblenden (Vorgabe sofort)
 * bewuchs.baeume                = fein                   # seit Amrum H1: Gehölze aus gemalten Zweigen, gebackene Ansichten in der Ferne (Vorgabe einfach)
 * bewuchs.sparsam               = an                     # seit Amrum E1: nur Gehölze im Bild und ihre Schatten zeichnen, die Ferne gröber (Vorgabe aus)
 * wolken.luft                   = an                     # seit Amrum F1: der bedeckte Himmel aus der Sonne nach der Luft, nicht aus der darüber (Vorgabe aus: zu hell)
 * schwimmer.start               = pegel                  # seit Amrum F1: sofort (Vorgabe) | pegel (Schiffe erst setzen, wenn das Wasser da ist)
 * </pre>
 * Ansichten und Szenarien stehen in der Reihenfolge der Datei.
 */
public final class Szenen {
    public final File datei;
    private final Map<String, String> werte = new LinkedHashMap<>();
    private final List<Ansicht> ansichten = new ArrayList<>();
    private final List<Szenario> szenarien = new ArrayList<>();

    private Szenen(File datei) { this.datei = datei; }

    public static Szenen lies(File datei) throws IOException {
        Szenen s = new Szenen(datei.getAbsoluteFile());
        int nr = 0;
        for (String zeile : Files.readAllLines(datei.toPath(), StandardCharsets.UTF_8)) {
            nr++;
            String z = zeile.strip();
            if (!z.isEmpty() && z.charAt(0) == '\uFEFF') z = z.substring(1).strip();
            if (z.startsWith("#")) continue;
            for (int i = 1; i < z.length(); i++)
                if (z.charAt(i) == '#' && Character.isWhitespace(z.charAt(i - 1))) {
                    z = z.substring(0, i).strip();
                    break;
                }
            if (z.isEmpty()) continue;
            int p = z.indexOf('=');
            if (p <= 0) throw new IOException(datei + ", Zeile " + nr + ": „Schlüssel = Wert“ erwartet: " + zeile);
            s.werte.put(z.substring(0, p).strip(), z.substring(p + 1).strip());
        }
        // seit W5 (Werkbuch HalligHooge 126, F214 A): ${name} in Werten – aus -Dszenen.<name>, sonst aus dem Schlüssel <name>
        // der Datei (etwa daten = D:\Daten\HalligHooge und gebiet = ${daten}\gebiet)
        for (int runde = 0; runde < 4; runde++)
            for (Map.Entry<String, String> e : s.werte.entrySet()) e.setValue(s.einsetzen(e.getValue()));
        for (String k : s.namen("ansicht")) s.ansichten.add(s.baueAnsicht(k));
        for (String k : s.namen("szenario")) s.szenarien.add(s.baueSzenario(k));
        return s;
    }

    private String einsetzen(String v) {
        int a = v.indexOf("${");
        while (a >= 0) {
            int e = v.indexOf('}', a);
            if (e < 0) break;
            String name = v.substring(a + 2, e), w = System.getProperty("szenen." + name);
            if (w == null) w = werte.get(name);
            if (w == null || w.contains("${" + name + "}")) {
                a = v.indexOf("${", e);
                continue;
            }
            v = v.substring(0, a) + w + v.substring(e + 1);
            a = v.indexOf("${", a + w.length());
        }
        return v;
    }

    /** Die Namen hinter einem Vorsatz ({@code ansicht.<name>.…}), in der Reihenfolge der Datei. */
    private Set<String> namen(String vorsatz) {
        Set<String> n = new LinkedHashSet<>();
        for (String k : werte.keySet())
            if (k.startsWith(vorsatz + ".")) {
                int e = k.indexOf('.', vorsatz.length() + 1);
                if (e > 0) n.add(k.substring(vorsatz.length() + 1, e));
            }
        return n;
    }

    private Ansicht baueAnsicht(String k) throws IOException {
        String v = "ansicht." + k + ".";
        double[] ort = zahlen(v + "ort");
        if (ort == null || ort.length != 2) throw new IOException(datei + ": " + v + "ort = Ost Nord fehlt");
        String[] h = text(v + "hoehe", "1.7 boden").split("\\s+");
        boolean boden = h.length < 2 || h[1].equalsIgnoreCase("boden");
        if (h.length >= 2 && !boden && !h[1].equalsIgnoreCase("nhn")) throw new IOException(datei + ": " + v + "hoehe = Zahl und „boden“ oder „nhn“ erwartet");
        String r = text(v + "richtung", "0");
        double richtung = r.equalsIgnoreCase("sonne") ? Double.NaN : zahl(datei, v + "richtung", r);
        Ansicht a = new Ansicht(k, text(v + "name", k), ort[0], ort[1], zahl(datei, v + "hoehe", h[0]), boden, richtung, zahl(v + "neigung", -2), zahl(v + "bildwinkel", 55));
        double[] fein = zahlen(v + "fein");                                  // seit S3c (SF27 A): Mitte des feinen Nahfelds
        if (fein != null && fein.length != 2) throw new IOException(datei + ": " + v + "fein = Ost Nord erwartet");
        a.fein = fein;
        a.ueberWasser = zahl(v + "wasser", Ansicht.UEBER_WASSER);       // seit S3c-5 (SF29 A): Mindesthöhe über dem Wasser
        if (!(a.ueberWasser >= 0)) throw new IOException(datei + ": " + v + "wasser = Meter über dem Wasser (≥ 0) erwartet");
        a.kutsche = text(v + "kutsche", null);                              // seit K3: auf dem Bock eines Pferdebusses
        String gang = text(v + "gang", "").strip();                         // seit FG1: zu Fuß ab hier
        a.gang = !gang.isEmpty() && !gang.equals("0") && !gang.equalsIgnoreCase("aus") && !gang.equalsIgnoreCase("nein");
        String bord = text(v + "bord", null);                               // seit S7c: an Bord eines Schwimmers
        if (bord != null) {
            String[] t = bord.strip().split("\\s+");
            a.bord = t[0];
            if (t.length == 4) a.bordAuge = new double[] {zahl(datei, v + "bord", t[1]), zahl(datei, v + "bord", t[2]), zahl(datei, v + "bord", t[3])};
            else if (t.length != 1) throw new IOException(datei + ": " + v + "bord = Schwimmer [x y z] erwartet");
        }
        return a;
    }

    private Szenario baueSzenario(String k) throws IOException {
        String v = "szenario." + k + ".";
        File archiv = pfad(v + "archiv");
        String start = text(v + "start", null), beginn = text(v + "beginn", null);
        if (archiv == null && start == null) throw new IOException(datei + ": " + v + "archiv oder " + v + "start fehlt");
        double[] f = zahlen(v + "fenster3");
        int[] f3 = null;
        if (f != null) {
            if (f.length != 4) throw new IOException(datei + ": " + v + "fenster3 = i0 j0 ni nj erwartet");
            f3 = new int[] {(int) f[0], (int) f[1], (int) f[2], (int) f[3]};
        }
        String an = text(v + "ansicht", null);
        if (an != null && ansicht(an) == null) throw new IOException(datei + ": " + v + "ansicht = " + an + " – diese Ansicht gibt es nicht");
        Szenario sz = new Szenario(k, text(v + "name", k), archiv, start == null ? null : zeit(v + "start", start), text(v + "stufen", "G0 | G1 | G2 G3"), f3,
                beginn == null ? null : zeit(v + "beginn", beginn), zahl(v + "zeitraffer", archiv != null ? 300 : 100), an);
        sz.schwebstoff = zahl(v + "schwebstoff", Double.NaN);
        sz.wetter = text(v + "wetter", null);                               // seit Wetter W4 (WF29 A)
        if (sz.wetter != null && sz.wetter.strip().toLowerCase(java.util.Locale.ROOT).startsWith("datei ")) {
            // ein Regiebuch als Datei neben der Szenendatei (Format wie Scenario.parse, Kopf wie die Ablage)
            File wf = new File(sz.wetter.strip().substring(6).strip().replace('\\', File.separatorChar).replace('/', File.separatorChar));
            if (!wf.isAbsolute()) wf = new File(datei.getParentFile(), wf.getPath());
            sz.wetter = "datei " + wf.getPath();
        }
        sz.wetterWind = text(v + "wetter.wind", null);
        sz.sediment = List.of("an", "ja", "true").contains(text(v + "sediment", "aus").trim().toLowerCase(java.util.Locale.ROOT));
        // seit S7b-2 (Seegang Werkbuch 88): die Schwimmer
        String sw = text(v + "schwimmer", null);
        if (sw != null) {
            List<Schwimmerangabe> l = new java.util.ArrayList<>();
            for (String n : sw.split("[\\s;]+")) if (!n.isEmpty()) l.addAll(schwimmer(n));
            sz.schwimmer = java.util.Collections.unmodifiableList(l);
        }
        // seit K3 (Werkbuch HalligHooge 181): die Pferdebusse, für alle Szenarien; szenario.<k>.kutschen = aus: keine
        if (!"aus".equalsIgnoreCase(text(v + "kutschen", "an").strip())) sz.kutschen = kutschen();
        // seit S7d4 (SF121 A): die Mitte der Körperfläche, je Szenario oder für alle
        double[] km = zahlen(v + "koerper");
        if (km == null) km = zahlen("seegang.koerper");
        if (km != null && km.length != 2) throw new IOException(datei + ": seegang.koerper = Ost Nord erwartet");
        sz.koerper = km;
        // seit Amrum E1: Belichtung nach dem Licht und sparsamer Bewuchs, für alle Szenarien oder je Szenario
        String be = text(v + "belichtung", text("belichtung", "mittel")).strip().toLowerCase(java.util.Locale.ROOT);
        if (!be.equals("mittel") && !be.equals("licht")) throw new IOException(datei + ": belichtung = mittel oder licht erwartet, nicht " + be);
        sz.belichtungLicht = be.equals("licht");
        sz.belichtungAlbedo = zahl(v + "belichtung.albedo", zahl("belichtung.albedo", Double.NaN));
        if (sz.belichtungAlbedo <= 0 || sz.belichtungAlbedo > 1) throw new IOException(datei + ": belichtung.albedo = Zahl über 0 bis 1 erwartet");
        sz.wolkenLuft = List.of("an", "ja", "true").contains(text(v + "wolken.luft", text("wolken.luft", "aus")).strip().toLowerCase(java.util.Locale.ROOT));   // seit Amrum F1
        String ss = text(v + "schwimmer.start", text("schwimmer.start", "sofort")).strip().toLowerCase(java.util.Locale.ROOT);
        if (!ss.equals("sofort") && !ss.equals("pegel")) throw new IOException(datei + ": schwimmer.start = sofort oder pegel erwartet, nicht " + ss);
        sz.schwimmerMitPegel = ss.equals("pegel");
        String hs = text(v + "haeuser.schatten", text("haeuser.schatten", "alle")).strip().toLowerCase(java.util.Locale.ROOT);           // seit Amrum K1
        if (!hs.equals("alle") && !hs.equals("sparsam")) throw new IOException(datei + ": haeuser.schatten = alle oder sparsam erwartet, nicht " + hs);
        sz.schattenSparsam = hs.equals("sparsam");
        String sr = text(v + "seegang.ruht", text("seegang.ruht", "nie")).strip().toLowerCase(java.util.Locale.ROOT);                    // seit Amrum L1
        if (!sr.equals("nie") && !sr.equals("unsichtbar")) throw new IOException(datei + ": seegang.ruht = nie oder unsichtbar erwartet, nicht " + sr);
        sz.wellenRuhen = sr.equals("unsichtbar");
        String sf = text(v + "seegang.schaum", text("seegang.schaum", "genau")).strip().toLowerCase(java.util.Locale.ROOT);              // seit Amrum L1
        if (!sf.equals("genau") && !sf.equals("sparsam")) throw new IOException(datei + ": seegang.schaum = genau oder sparsam erwartet, nicht " + sf);
        sz.schaumSparsam = sf.equals("sparsam");
        String hu = text(v + "himmel.uebergang", text("himmel.uebergang", "sofort")).strip().toLowerCase(java.util.Locale.ROOT);         // seit Amrum I1
        if (!hu.equals("sofort") && !hu.equals("weich")) throw new IOException(datei + ": himmel.uebergang = sofort oder weich erwartet, nicht " + hu);
        sz.himmelWeich = hu.equals("weich");
        String bb = text(v + "bewuchs.baeume", text("bewuchs.baeume", "einfach")).strip().toLowerCase(java.util.Locale.ROOT);          // seit Amrum H1
        if (!bb.equals("einfach") && !bb.equals("fein")) throw new IOException(datei + ": bewuchs.baeume = einfach oder fein erwartet, nicht " + bb);
        sz.bewuchsFein = bb.equals("fein");
        sz.bewuchsSparsam = List.of("an", "ja", "true").contains(text(v + "bewuchs.sparsam", text("bewuchs.sparsam", "aus")).strip().toLowerCase(java.util.Locale.ROOT));
        return sz;
    }

    /** Seit S7b-2: die Schwimmer zu einem Namen ({@code schwimmer.<name>.…}); eine Datei gibt viele. */
    /**
     * Seit S7e2 (Seegang Werkbuch 101, SF151 A): ein Trupp Eiderenten – anzahl Tiere um (ost, nord) in einer Sonnenblume
     * (goldener Winkel) bis zum Halbmesser, mit Zufall aus dem Namen; Erpel (schwarz-weiß) und Enten (braun) je zur Hälfte,
     * Kurs zufällig [G]. Jede hält ihren eigenen Platz (fest = trupp, Zahlen: Ost Nord des Platzes).
     */
    static List<Schwimmerangabe> trupp(String name, double ost, double nord, int anzahl, double halbmesser) {
        java.util.Random z = new java.util.Random(name.hashCode() * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L);
        List<Schwimmerangabe> l = new java.util.ArrayList<>();
        for (int i = 0; i < anzahl; i++) {
            double r = halbmesser * Math.sqrt((i + 0.5) / anzahl), a = i * Math.toRadians(137.508) + 0.3 * z.nextGaussian();
            double x = ost + r * Math.sin(a) + 0.3 * z.nextGaussian(), y = nord + r * Math.cos(a) + 0.3 * z.nextGaussian();
            Schwimmerangabe e = new Schwimmerangabe(name + "." + (i + 1), "eiderente", x, y, 360 * z.nextDouble(), "trupp", new double[] {x, y});
            e.farbe = z.nextBoolean() ? "erpel" : "ente";
            e.titel = "Eiderente";
            l.add(e);
        }
        return l;
    }

    public List<Schwimmerangabe> schwimmer(String n) throws IOException {
        String v = "schwimmer." + n + ".";
        File d = pfad(v + "datei");
        List<Schwimmerangabe> l = new java.util.ArrayList<>();
        if (d != null) {
            // je Zeile: art Ost Nord Farbe Kette(m) Name [Kennung …]; seit S7e1 auch pricke Ost Nord Seite Länge(m) Name; # Kommentar
            int nr = 0;
            for (String zeile : Files.readAllLines(d.toPath(), StandardCharsets.UTF_8)) {
                nr++;
                String z = zeile.strip();
                if (!z.isEmpty() && z.charAt(0) == '\uFEFF') z = z.substring(1).strip();
                if (z.isEmpty() || z.startsWith("#")) continue;
                String[] t = z.split("\\s+");
                if (t.length < 6) throw new IOException(d + ", Zeile " + nr + ": art Ost Nord Farbe Kette Name erwartet");
                // seit S7e2 (SF151 A): „trupp Ost Nord Anzahl Halbmesser Name“ – so viele Eiderenten um den Ort
                if ("trupp".equals(t[0])) { l.addAll(trupp(n + "." + t[5], zahl(d, "Ost", t[1]), zahl(d, "Nord", t[2]), (int) zahl(d, "Anzahl", t[3]), zahl(d, "Halbmesser", t[4]))); continue; }
                // seit S7e2: „art Ost Nord Farbe frei Name“ treibt frei (Treibgut), Kurs aus dem Namen [G]
                if ("frei".equals(t[4])) {
                    Schwimmerangabe a = new Schwimmerangabe(n + "." + t[5], t[0], zahl(d, "Ost", t[1]), zahl(d, "Nord", t[2]), Math.floorMod(t[5].hashCode() * 37, 360), "frei", new double[0]);
                    a.farbe = t[3];
                    a.titel = t[5];
                    l.add(a);
                    continue;
                }
                // seit S7e1 (SF149 A): „pricke Ost Nord Seite Länge Name“ steht fest im Grund
                boolean pricke = "pricke".equals(t[0]);
                Schwimmerangabe a = new Schwimmerangabe(n + "." + t[5], t[0], zahl(d, "Ost", t[1]), zahl(d, "Nord", t[2]), 0, pricke ? "pricke" : "kette",
                        new double[] {zahl(d, pricke ? "Länge" : "Kette", t[4])});
                a.farbe = t[3];
                a.titel = t[5];
                a.kennung = t.length > 6 ? String.join(" ", java.util.Arrays.copyOfRange(t, 6, t.length)) : null;
                l.add(a);
            }
            return l;
        }
        String art = text(v + "art", null);
        double[] ort = zahlen(v + "ort");
        if (art == null || ort == null || ort.length != 2) throw new IOException(datei + ": " + v + "art und " + v + "ort = Ost Nord erwartet (oder " + v + "datei)");
        String[] f = text(v + "fest", "frei").split("\\s+");
        double[] fz = new double[f.length - 1];
        for (int i = 1; i < f.length; i++) fz[i - 1] = zahl(datei, v + "fest", f[i]);
        Schwimmerangabe a = new Schwimmerangabe(n, art, ort[0], ort[1], zahl(v + "kurs", 0), f[0].toLowerCase(java.util.Locale.ROOT), fz);
        a.farbe = text(v + "farbe", null);
        a.titel = text(v + "name", n);
        // seit S7d (Seegang Werkbuch 89): Weg und Fahrplan einer Fähre; seit S7e2 (Datei 101) ein eigener Weg der Abfahrt
        a.route = route(pfad(v + "route"));
        a.routeAb = route(pfad(v + "route_ab"));
        // seit S7e2: Werte des Lotsen je Schiff, Wort Zahl … (fahrt, plan, anlegen, hebel, pegel) und „sturm weg“
        String lw = text(v + "lotse", null);
        if (lw != null) {
            String[] t = lw.strip().split("\\s+");
            for (int i = 0; i + 1 < t.length; i += 2)
                if (t[i].equalsIgnoreCase("sturm")) a.sturmWeg = t[i + 1].equalsIgnoreCase("weg");
                else a.lotse.put(t[i].toLowerCase(java.util.Locale.ROOT), zahl(datei, v + "lotse", t[i + 1].replace('\u2212', '-')));
        }
        // seit T1 (Werkbuch HalligHooge 189): Netz aus einer Datei, Fischen auf einem Rundkurs „Weg hh:mm hh:mm Fahrt“
        a.modell = pfad(v + "modell");
        String fi = text(v + "fischen", null);
        if (fi != null) {
            String[] t = fi.strip().split("\\s+");
            if (t.length != 4) throw new IOException(datei + ": " + v + "fischen = Weg hh:mm hh:mm Fahrt (UTC, m/s) erwartet");
            File rw = new File(t[0]);
            a.fischerei = route(rw.isAbsolute() ? rw : new File(datei.getParentFile(), t[0]));
            double[] hm = new double[2];
            for (int i = 0; i < 2; i++) {
                String[] z = t[1 + i].split(":");
                hm[i] = 3600 * zahl(datei, v + "fischen", z[0]) + 60 * (z.length > 1 ? zahl(datei, v + "fischen", z[1]) : 0);
            }
            a.fischBeginn = hm[0];
            a.fischEnde = hm[1];
            a.fischFahrt = zahl(datei, v + "fischen", t[3]);
        }
        String fp = text(v + "fahrplan", null);
        if (fp != null) {
            String[] t = fp.strip().split("\\s+");
            // seit S7d2: „tide −2:00 +1:30“ – Ankunft und Abfahrt gegen das Hochwasser am Pegel (SF117 A)
            boolean tide = t.length == 3 && t[0].equalsIgnoreCase("tide");
            if (tide) t = new String[] {t[1], t[2]};
            // seit S7e2: „13:20 18:30 Europe/Berlin“ – in der Ortszeit (mit Sommerzeit), sonst UTC
            if (!tide && t.length == 3) {
                try { a.zone = java.time.ZoneId.of(t[2]); } catch (RuntimeException e) { throw new IOException(datei + ": " + v + "fahrplan: Zeitzone " + t[2] + " unbekannt"); }
                t = new String[] {t[0], t[1]};
            }
            if (t.length != 2) throw new IOException(datei + ": " + v + "fahrplan = hh:mm hh:mm (Ankunft Abfahrt, UTC) oder tide -h:mm +h:mm erwartet");
            a.fahrplan = new double[2];
            a.nachTide = tide;
            for (int i = 0; i < 2; i++) {
                String w = t[i].replace('\u2212', '-');
                double vz = w.startsWith("-") ? -1 : 1;
                if (w.startsWith("-") || w.startsWith("+")) w = w.substring(1);
                String[] hm = w.split(":");
                a.fahrplan[i] = vz * (3600 * zahl(datei, v + "fahrplan", hm[0]) + 60 * (hm.length > 1 ? zahl(datei, v + "fahrplan", hm[1]) : 0));
            }
        }
        l.add(a);
        return l;
    }

    /** Seit S7e2: ein Weg aus einer Datei (je Zeile Ost Nord); null ohne Datei. */
    private static double[][] route(File rd) throws IOException {
        if (rd == null) return null;
        List<double[]> pk = new java.util.ArrayList<>();
        for (String zeile : Files.readAllLines(rd.toPath(), StandardCharsets.UTF_8)) {
            String z = zeile.strip();
            if (!z.isEmpty() && z.charAt(0) == '\uFEFF') z = z.substring(1).strip();
            if (z.isEmpty() || z.startsWith("#")) continue;
            String[] t = z.split("\\s+");
            pk.add(new double[] {zahl(rd, "Ost", t[0]), zahl(rd, "Nord", t[1])});
        }
        if (pk.size() < 2) throw new IOException(rd + ": mindestens zwei Punkte (Ost Nord) erwartet");
        return pk.toArray(new double[0][]);
    }

    private Instant zeit(String schluessel, String wert) throws IOException {
        try {
            return Instant.parse(wert);
        } catch (RuntimeException e) {
            throw new IOException(datei + ": " + schluessel + " = " + wert + " – Zeit in UTC wie 2026-10-25T10:00:00Z erwartet");
        }
    }

    private static double zahl(File datei, String schluessel, String wert) throws IOException {
        try {
            return Double.parseDouble(wert.replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new IOException(datei + ": " + schluessel + " = " + wert + " – Zahl erwartet");
        }
    }

    /** Der Wert zu einem Schlüssel, oder die Vorgabe. */
    public String text(String schluessel, String vorgabe) {
        String w = werte.get(schluessel);
        return w == null || w.isEmpty() ? vorgabe : w;
    }

    public double zahl(String schluessel, double vorgabe) throws IOException {
        String w = text(schluessel, null);
        return w == null ? vorgabe : zahl(datei, schluessel, w);
    }

    /** Mehrere Zahlen, durch Leerzeichen getrennt; null, wenn der Schlüssel fehlt. */
    public double[] zahlen(String schluessel) throws IOException {
        String w = text(schluessel, null);
        if (w == null) return null;
        String[] t = w.split("[\\s;]+");
        double[] r = new double[t.length];
        for (int i = 0; i < t.length; i++) r[i] = zahl(datei, schluessel, t[i]);
        return r;
    }

    /** Ein Pfad; ohne Laufwerk oder Wurzel relativ zum Ordner der Datei. Null, wenn der Schlüssel fehlt. */
    public File pfad(String schluessel) {
        String w = text(schluessel, null);
        if (w == null) return null;
        File f = new File(w);
        return f.isAbsolute() ? f : new File(datei.getParentFile(), w);
    }

    private Kutschenangabe kutschen;
    private boolean kutschenGelesen;

    /**
     * Seit K3 (Werkbuch HalligHooge 181): die Pferdebusse ({@code kutschen.datei}, {@code kutschen.gespanne},
     * {@code kutschen.faehren}, {@code kutschen.saison}, {@code kutschen.zone}, {@code kutschen.abfahrt},
     * {@code kutschen.zurueck}); null ohne {@code kutschen.datei}.
     */
    public synchronized Kutschenangabe kutschen() throws IOException {
        if (kutschenGelesen) return kutschen;
        kutschenGelesen = true;
        File d = pfad("kutschen.datei");
        if (d == null) return null;
        Kutschenangabe k = new Kutschenangabe(d);
        String g = text("kutschen.gespanne", "lang fuchs rotschimmel; lang brauner hellfuchs; kurz fuchs brauner");
        for (String t : g.split(";")) {
            String[] w = t.strip().split("\\s+");
            if (t.isBlank()) continue;
            if (w.length != 3) throw new IOException(datei + ": kutschen.gespanne = Bauart Fell Fell; … erwartet");
            k.gespanne.add(w);
        }
        for (String f : text("kutschen.faehren", "").split("[\\s,;]+")) if (!f.isEmpty()) k.faehren.add(f);
        String[] sa = text("kutschen.saison", "04-01 10-31").strip().split("\\s+");
        if (sa.length != 2) throw new IOException(datei + ": kutschen.saison = MM-TT MM-TT erwartet");
        k.saisonVon = java.time.MonthDay.parse("--" + sa[0]);
        k.saisonBis = java.time.MonthDay.parse("--" + sa[1]);
        k.zone = java.time.ZoneId.of(text("kutschen.zone", "Europe/Berlin").strip());
        k.abfahrt = 60 * zahl("kutschen.abfahrt", 10);
        k.zurueck = 60 * zahl("kutschen.zurueck", 15);
        kutschen = k;
        return k;
    }

    /** Der Ordner des Gebiets ({@code gebiet = …}). */
    public File gebiet() throws IOException {
        File g = pfad("gebiet");
        if (g == null) throw new IOException(datei + ": gebiet = Ordner fehlt");
        return g;
    }

    public List<Ansicht> ansichten() { return Collections.unmodifiableList(ansichten); }

    public List<Szenario> szenarien() { return Collections.unmodifiableList(szenarien); }

    /** Die Ansicht zu einem Schlüssel; null, wenn es sie nicht gibt. */
    public Ansicht ansicht(String schluessel) {
        for (Ansicht a : ansichten) if (a.schluessel.equals(schluessel)) return a;
        return null;
    }

    /** Das Szenario zu einem Schlüssel; null, wenn es das nicht gibt. */
    public Szenario szenario(String schluessel) {
        for (Szenario s : szenarien) if (s.schluessel.equals(schluessel)) return s;
        return null;
    }
}
