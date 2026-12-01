package com.dan.lauf.demo;

import com.dan.core.gitter.Gelaende;
import com.dan.core.pruef.Attest;
import com.dan.core.raum.Blick;
import com.dan.core.szene.Bauten;
import com.dan.core.szene.Bruecken;
import com.dan.core.szene.Gestalt;
import com.dan.lauf.Gehblick;
import com.dan.lauf.Gehwelt;
import com.dan.physics.gang.Gangart;
import com.dan.physics.gang.Geher;
import com.dan.physics.gang.Stand;
import com.dan.physics.gang.Tempo;
import com.dan.physics.gang.Wegsuche;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.dan.core.pruef.Attest.f;

/**
 * Prüfsteine des Gehens im Gebiet, ohne Grafikkarte (HalligHooge Werkbuch 192, 5.7; Grenzen vor der Messung):
 * <ol start="3">
 * <li>Der Weg des Rundgangs (alle Fahrten einer {@code .weg}-Datei) zu Fuß: Die Person kommt an jedem Schlüsselbild an
 * (auf 3 m), bleibt nirgends stecken, und das Auge springt je Bild höchstens 3 cm (30 Bilder/s, ohne Kopfbewegung).</li>
 * <li>Brücken: auf jedem Deck liegt das Auge 1,70 m über dem Deck (± 5 cm; gemessen, wo das Deck der Boden ist), und die
 * Person kommt hinüber.</li>
 * <li>Häuser: Auf 1 000 Zufallswegen über Hanswarft und Kirchwarft kommt der Kreis keiner Wand näher als 0,30 m und nie in
 * ein Haus.</li>
 * <li>Wasser im Gebiet: Mit einem Spiegel von 3,0 m NHN geht es von der Hanswarft hinab bis 0,9 m Tiefe, nicht weiter;
 * das Auge bleibt 1,70 m über dem Boden.</li>
 * </ol>
 * <ol start="8">
 * <li>F322 A: Auf 1 000 Zufallswegen über die Fennen steht die Person nie in einem Graben, Priel oder Fething ohne Deck.</li>
 * </ol>
 * Dazu der {@link Gehblick}: Absetzen in einem Haus setzt daneben ab, Absetzen ohne Boden scheitert mit Meldung; Kosten
 * je Bild höchstens 0,1 ms (Prüfstein 12, hier ohne das Wasser der Bühne).
 * <p>
 * Seit FG2 (Werkbuch 194, Abschnitt 4; Grenzen vor der Messung):
 * <ul>
 * <li>Anleger und Stege: auf dem Anleger von Hooge liegt das Auge 1,70 m über dem Deck (± 5 cm); in keiner Richtung geht es
 * über die Kante ins Watt.</li>
 * <li>Wegsuche vom Anleger zur Hanswarft: mindestens 95 % auf Wegen, höchstens 1,25 × Luftlinie, in höchstens 3 s. Zehn
 * Paare von Orten: Jede Linie ist begehbar (alle 0,25 m geprüft). Vom Weg am Anleger bis ans Ende des Fähranlegers.</li>
 * <li>Geführt gehen ({@link Gehblick#gehezu}): kommt an (auf 1 m), in der geschätzten Zeit (± 5 %, mit dem Rad ± 10 %); die
 * Suche hält die Bildschleife nicht an (längstes Bild ≤ 5 ms); der Blick folgt dem Weg (im Mittel ≤ 15° neben der
 * Gehrichtung) und kehrt 1,5 s nach einer Drehung zurück; W beendet das Führen; ein Ziel ohne Boden gibt eine Meldung.</li>
 * </ul>
 * <pre>GehweltCheck --gebiet …\daten\gebiet [--weg …\rundgang\warften.weg]</pre>
 * Attest {@code docs/status/FG2_Gehwelt.md}.
 */
public final class GehweltCheck {
    static final Attest A = new Attest("com.dan.lauf (Gehwelt, Gehblick)", Gehblick.VERSION);
    static final double DT = 1.0 / 30;
    static Gelaende GEL;
    static Bruecken BR;
    static Bauten BAU;
    static Gestalt GE;
    static Bauten KOE;

    static com.dan.core.szene.Boden BODEN;

    static Gehwelt welt() {
        Gehwelt w = new Gehwelt(GEL, BR, BAU, GE, KOE);
        com.dan.core.szene.Boden b = BODEN;
        if (b != null) w.klasse = (o, n) -> b.klasse(o, n, true);
        return w;
    }

    public static void main(String[] args) {
        String gebiet = "..\\HalligHooge\\daten\\gebiet", weg = null;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--gebiet") && i + 1 < args.length) gebiet = args[++i];
            if (args[i].equals("--weg") && i + 1 < args.length) weg = args[++i];
        }
        long t0 = System.nanoTime();
        try {
            File gb = new File(gebiet);
            GEL = Gelaende.ordner(new File(gb, "gelaende"));
            BR = Bruecken.lies(new File(gb, "gestalt"));
            BAU = Bauten.lies(new File(gb, "bau"));
            GE = Gestalt.lies(new File(gb, "gestalt"));
            KOE = Bauten.lies(new File(gb, "bau"), Bauten.KOERPER);
            try {
                BODEN = com.dan.core.szene.Boden.aus(gb, 0, 0);
            } catch (Exception e) {
                A.befund("Ohne die Klassen der Rauheit (" + e.getMessage() + "): außerhalb der Gestaltkarte gilt der Belag Watt.");
            }
            grundrisse();
            if (weg != null) rundgang(new File(weg));
            bruecken();
            haeuser();
            wasser();
            graeben();
            gehblick();
            decks();
            wegsuche();
            gefuehrt();
        } catch (Throwable e) {
            A.fehler(e);
        }
        try {
            A.befund(f("Laufzeit %.1f s", (System.nanoTime() - t0) / 1e9));
            Path p = A.schreibe(Path.of("docs", "status", "FG2_Gehwelt.md"), "FG1, FG2 – Gehen im Gebiet (lauf.Gehwelt, lauf.Gehblick " + Gehblick.VERSION + ")");
            if (p != null) System.out.println("\nAttest: " + p);
        } catch (Exception e) {
            System.out.println("Attest nicht geschrieben: " + e);
        }
        System.out.println("\n" + A.zeilen.size() + " Prüfsteine. " + A.verstoesse() + " Verstöße.");
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    static void grundrisse() {
        A.teil("Grundrisse");
        Gehwelt w = welt();
        A.info("Häuser, Wandstrecken am Boden", w.haeuser.haeuser + ", " + w.haeuser.strecken);
        A.pruefe(BAU == null || w.haeuser.haeuser >= 0.95 * BAU.gebaeude.size(), "Häuser mit Grundriss", w.haeuser.haeuser + " von " + (BAU == null ? 0 : BAU.gebaeude.size()), "≥ 95 %");
        A.pruefe(w.haeuser.geschlossen >= 0.9 * w.haeuser.haeuser, "Grundrisse mit geschlossenem Zug", w.haeuser.geschlossen + " von " + w.haeuser.haeuser, "≥ 90 % (die übrigen sperren nur über den Abstand zur Wand)");
        A.info("Decks der Brücken", String.valueOf(BR == null ? 0 : BR.decks.size()));
        A.info("Gestaltkarte", GE == null ? "keine" : GE.kacheln.size() + " Kacheln zu " + f("%.0f", GE.kantenlaenge()) + " m");
    }

    // ------------------------------------------------------------------ 3

    /** Liest die Schlüsselbilder aller Fahrten einer .weg-Datei: {Ost, Nord}. */
    static List<double[]> punkte(File weg) throws Exception {
        List<double[]> l = new ArrayList<>();
        boolean fahrt = false;
        for (String z : Files.readAllLines(weg.toPath(), StandardCharsets.UTF_8)) {
            if (z.startsWith("Fahrt:")) {
                fahrt = true;
                continue;
            }
            String[] t = z.strip().split("\\s+");
            if (fahrt && t.length >= 8 && t[0].indexOf(':') > 0 && (t[4].equals("nhn") || t[4].equals("boden"))) {
                double o = Double.parseDouble(t[1]), n = Double.parseDouble(t[2]);
                if (l.isEmpty() || Math.hypot(o - l.get(l.size() - 1)[0], n - l.get(l.size() - 1)[1]) > 0.5) l.add(new double[] {o, n});
            } else if (!z.isBlank() && !z.startsWith("#")) fahrt = false;
        }
        return l;
    }

    static void rundgang(File weg) throws Exception {
        A.teil("3 Der Weg des Rundgangs zu Fuß (" + weg.getName() + ")");
        List<double[]> alle = punkte(weg), p = new ArrayList<>();
        Gehwelt w = welt();
        Geher g = new Geher(w);
        g.kopf.an = false;
        // der Rundgang fährt an den Halten in Häuser und über einen Fething: Diese Schlüsselbilder kann niemand begehen
        for (double[] x : alle) if (w.begehbar(x[0], x[1], g.halbmesser)) p.add(x);
        A.info("Schlüsselbilder des Rundgangs, davon begehbar", alle.size() + ", " + p.size() + " (die übrigen liegen in einem Haus, einem Fething oder außerhalb des Geländes)");
        if (p.size() < 2) {
            A.pruefe(false, "begehbare Schlüsselbilder", String.valueOf(p.size()), "≥ 2");
            return;
        }
        double[] start = g.platz(p.get(0)[0], p.get(0)[1], Gehblick.UMKREIS);
        if (start == null) {
            A.pruefe(false, "Start am ersten Schlüsselbild", f("%.0f %.0f: kein Platz", p.get(0)[0], p.get(0)[1]), "Platz im Umkreis von 25 m");
            return;
        }
        g.setze(start[0], start[1]);
        A.info("Start", f("%.1f m neben dem ersten Schlüsselbild", Math.hypot(start[0] - p.get(0)[0], start[1] - p.get(0)[1])));
        double strecke = 0;
        for (int i = 1; i < p.size(); i++) strecke += Math.hypot(p.get(i)[0] - p.get(i - 1)[0], p.get(i)[1] - p.get(i - 1)[1]);
        double sprung = 0, alt = g.augeHoehe, zeit = 0, augeMax = 0, weit = 0;
        int verfehlt = 0, gleitet = 0;
        String wo = null;
        int durch = 0;
        for (int i = 1; i < p.size(); i++) {
            double[] z = p.get(i), v = p.get(i - 1);
            // fährt der Rundgang hier selbst durch ein Hindernis (gerade Linie nicht begehbar), geht es am nächsten Punkt weiter;
            // seit FG2 (Lauf FG2) auch über die Kante eines Anlegers: Der Rundgang fliegt von der Seite auf das Deck
            boolean frei = true;
            double lz = Math.hypot(z[0] - v[0], z[1] - v[1]), hAlt = w.boden(v[0], v[1]);
            for (double q = 0; q <= lz && frei; q += 0.25) {
                double qo = v[0] + (z[0] - v[0]) * q / lz, qn = v[1] + (z[1] - v[1]) * q / lz, hq = w.boden(qo, qn);
                frei = w.begehbar(qo, qn, g.halbmesser) && Math.abs(hq - hAlt) <= Geher.KANTE;
                hAlt = hq;
            }
            if (!frei) {
                durch++;
                g.setze(z[0], z[1]);
                alt = g.augeHoehe;
                continue;
            }
            if (Math.hypot(v[0] - g.ost, v[1] - g.nord) > 3) {
                g.setze(v[0], v[1]);
                alt = g.augeHoehe;
            }
            double frist = zeit + 120 + 3 * Math.hypot(z[0] - g.ost, z[1] - g.nord);
            while (Math.hypot(z[0] - g.ost, z[1] - g.nord) > 1.0 && zeit < frist) {
                double blick = (Math.toDegrees(Math.atan2(z[0] - g.ost, z[1] - g.nord)) + 360) % 360;
                g.schritt(DT, 1, 0, blick, true);
                zeit += DT;
                sprung = Math.max(sprung, Math.abs(g.augeHoehe - alt));
                alt = g.augeHoehe;
                augeMax = Math.max(augeMax, Math.abs(g.augeHoehe - g.boden() - g.auge));
                if (g.gleitet) gleitet++;
            }
            double d = Math.hypot(z[0] - g.ost, z[1] - g.nord);
            weit = Math.max(weit, d);
            if (d > 3) {
                verfehlt++;
                if (wo == null) wo = f("zuerst bei %.0f %.0f (%s, %s, %.1f m davor)", z[0], z[1], w.untergrund(z[0], z[1]), String.valueOf(g.sperre), d);
            }
        }
        A.info("Abschnitte, die der Rundgang selbst durch ein Hindernis oder über eine Kante fährt (übersprungen)", String.valueOf(durch));
        A.info("Schlüsselbilder, Länge", p.size() + ", " + f("%.0f m", strecke));
        A.pruefe(verfehlt == 0, "verfehlte Schlüsselbilder (über 3 m)", verfehlt + (wo == null ? "" : " – " + wo), "0");
        A.pruefe(sprung <= 0.03, "größter Sprung des Auges je Bild, zügig (m)", f("%.4f", sprung), "≤ 0,03");
        A.pruefe(augeMax <= 1e-9, "Auge über dem geglätteten Boden ohne Kopfbewegung (m)", f("%.4f gegen 1,70", augeMax), "0");
        A.info("gegangen, Dauer zügig, Schritte im Gleiten", f("%.0f m, %.0f min, %d", g.weg, zeit / 60, gleitet));
    }

    // ------------------------------------------------------------------ 4

    static void bruecken() {
        A.teil("4 Brücken");
        if (BR == null || BR.decks.isEmpty()) {
            A.info("Decks", "keine");
            return;
        }
        Gehwelt w = welt();
        int hinueber = 0, n = 0;
        double abw = 0, graben = 0, ueber = 0;
        StringBuilder nicht = new StringBuilder();
        for (Bruecken.Deck d : BR.decks) {
            int m = d.ost().length;
            if (d.laenge() < 1) continue;
            n++;
            Geher g = new Geher(w);
            g.kopf.an = false;
            // längs der Linie des Decks, von 1 m hinter dem Anfang bis 1 m vor das Ende (kurze Decks: ein Fünftel)
            double rand = Math.min(1, 0.2 * d.laenge());
            double[] a = aufLinie(d, rand), b = aufLinie(d, d.laenge() - rand);
            double[] st = g.platz(a[0], a[1], 1);
            if (st == null) {
                nicht.append(d.name()).append(" (kein Platz am Anfang) ");
                continue;
            }
            g.setze(st[0], st[1]);
            double mitte = Double.NaN, s = rand;
            for (int i = 0; i < 30 * 240 && Math.hypot(b[0] - g.ost, b[1] - g.nord) > 0.5; i++) {
                // das Ziel läuft 1,5 m voraus auf der Linie
                while (s < d.laenge() - rand && Math.hypot(aufLinie(d, s)[0] - g.ost, aufLinie(d, s)[1] - g.nord) < 1.5) s += 0.25;
                double[] z = aufLinie(d, Math.min(s, d.laenge() - rand));
                g.schritt(DT, 1, 0, (Math.toDegrees(Math.atan2(z[0] - g.ost, z[1] - g.nord)) + 360) % 360, false);
                double dk = BR.deck(g.ost, g.nord);
                // gemessen in der mittleren Hälfte der Brücke
                // und nur, wo das Deck der Boden ist: Stellenweise liegt das DGM1 über der Linie des Decks, dort gilt das Gelände
                double[] vorher = aufLinie(d, Math.max(0, s - 3)), nachher = aufLinie(d, Math.min(d.laenge(), s));
                boolean eben = w.boden(g.ost, g.nord) - dk < 0.01 && w.boden(vorher[0], vorher[1]) - BR.deck(vorher[0], vorher[1]) < 0.01
                        && w.boden(nachher[0], nachher[1]) - BR.deck(nachher[0], nachher[1]) < 0.01;
                if (GEL.hoehe(g.ost, g.nord, 1) > dk + 0.01) ueber = Math.max(ueber, GEL.hoehe(g.ost, g.nord, 1) - dk);
                if (!Double.isNaN(dk) && eben && s > 0.25 * d.laenge() && s < 0.75 * d.laenge()) {
                    mitte = Double.isNaN(mitte) ? Math.abs(g.augeHoehe - dk - g.auge) : Math.max(mitte, Math.abs(g.augeHoehe - dk - g.auge));
                    graben = Math.max(graben, dk - GEL.hoehe(g.ost, g.nord, 1));
                }
            }
            if (Math.hypot(b[0] - g.ost, b[1] - g.nord) <= 0.5) hinueber++;
            else nicht.append(d.name()).append(" (").append(g.sperre).append(") ");
            if (!Double.isNaN(mitte)) abw = Math.max(abw, mitte);
        }
        A.pruefe(hinueber == n, "Decks, über die die Person kommt", hinueber + " von " + n + (nicht.length() > 0 ? " – nicht: " + nicht.toString().strip() : ""), "alle");
        A.pruefe(abw <= 0.05, "Auge über dem Deck in der Mitte der Brücke, größte Abweichung von 1,70 m (m)", f("%.3f", abw), "≤ 0,05");
        A.info("das DGM1 liegt stellenweise über der Linie des Decks, dort gilt das Gelände (m)", f("bis %.2f", ueber));
        A.info("das Deck liegt dort bis so hoch über dem Gelände (m)", f("%.2f", graben));
    }

    /** Der Punkt auf der Linie eines Decks nach s Metern: {Ost, Nord}. */
    static double[] aufLinie(Bruecken.Deck d, double s) {
        double[] o = d.ost(), n = d.nord();
        for (int i = 1; i < o.length; i++) {
            double l = Math.hypot(o[i] - o[i - 1], n[i] - n[i - 1]);
            if (s <= l || i == o.length - 1) {
                double t = l > 0 ? Math.max(0, Math.min(1, s / l)) : 0;
                return new double[] {o[i - 1] + t * (o[i] - o[i - 1]), n[i - 1] + t * (n[i] - n[i - 1])};
            }
            s -= l;
        }
        return new double[] {o[0], n[0]};
    }

    // ------------------------------------------------------------------ 5, 8

    static double[] zufall(Gehwelt w, double[][] orte, double umkreis, int wege, int schritte, long saat) {
        Random r = new Random(saat);
        double nah = Double.MAX_VALUE;
        int innen = 0, gesperrt = 0, gleitet = 0, ohnePlatz = 0;
        for (int k = 0; k < wege; k++) {
            double[] o = orte[k % orte.length];
            Geher g = new Geher(w);
            g.kopf.an = false;
            double a0 = 2 * Math.PI * r.nextDouble(), r0 = umkreis * Math.sqrt(r.nextDouble());
            double[] st = g.platz(o[0] + r0 * Math.sin(a0), o[1] + r0 * Math.cos(a0), Gehblick.UMKREIS);
            if (st == null) {
                ohnePlatz++;
                continue;
            }
            g.setze(st[0], st[1]);
            double blick = 360 * r.nextDouble();
            for (int i = 0; i < schritte; i++) {
                if (i % 150 == 149) blick = (blick + 180 * (r.nextDouble() - 0.5) + 360) % 360;
                g.schritt(r.nextInt(4) == 0 ? 0.2 : DT, 1, 0, blick, k % 3 == 0);
                nah = Math.min(nah, w.haeuser.abstand(g.ost, g.nord));
                if (!w.haeuser.frei(g.ost, g.nord, 0)) innen++;
                if (w.gesperrt(g.ost, g.nord)) gesperrt++;
                if (g.gleitet) gleitet++;
            }
        }
        return new double[] {nah, innen, gesperrt, gleitet, ohnePlatz};
    }

    static void haeuser() {
        A.teil("5 Häuser (Hanswarft, Kirchwarft)");
        double[] e = zufall(welt(), new double[][] {{470900, 6046615}, {470560, 6047190}}, 90, 1000, 900, 11);
        A.pruefe(e[0] >= 0.30 - 1e-6, "kleinster Abstand zur Wand auf 1 000 Wegen (m)", f("%.4f", e[0]), "≥ 0,30");
        A.pruefe(e[1] == 0, "Schritte in einem Haus", f("%.0f", e[1]), "0");
        A.info("Schritte an Wand oder Graben entlang, Starts ohne Platz", f("%.0f, %.0f", e[3], e[4]));
    }

    static void graeben() {
        A.teil("8 Gräben, Priele im Land, Fethinge (F322 A)");
        if (GE == null) {
            A.info("Gestaltkarte", "keine");
            return;
        }
        double[] e = zufall(welt(), new double[][] {{470600, 6046900}, {470300, 6047300}, {469500, 6047300}, {471000, 6047500}}, 250, 1000, 1500, 23);
        A.pruefe(e[2] == 0, "Schritte in gesperrtem Wasser ohne Deck", f("%.0f", e[2]), "0");
        A.info("Schritte an Wand oder Graben entlang, Starts ohne Platz", f("%.0f, %.0f", e[3], e[4]));
    }

    // ------------------------------------------------------------------ 6

    static void wasser() {
        A.teil("6 Wasser im Gebiet (Spiegel 3,0 m NHN)");
        Gehwelt w = welt();
        w.wasserQuelle = (o, n) -> new double[] {3.0, 0};
        Geher g = new Geher(w);
        g.kopf.an = false;
        double[] st = g.platz(470900, 6046615, Gehblick.UMKREIS);
        if (st == null) {
            A.pruefe(false, "Platz auf der Hanswarft", "keiner", "Platz");
            return;
        }
        g.setze(st[0], st[1]);
        A.info("Start auf der Hanswarft", f("Boden %.2f m NHN, Tiefe %.2f m", g.boden(), g.tiefe));
        double tief = 0, auge = 0;
        Random r = new Random(5);
        double blick = 250;
        for (int i = 0; i < 30 * 1200; i++) {
            if (i % 600 == 599) blick = 360 * r.nextDouble();
            g.schritt(DT, 1, 0, blick, false);
            tief = Math.max(tief, g.tiefe);
            auge = Math.max(auge, Math.abs(g.augeHoehe - g.boden() - g.auge));
        }
        A.pruefe(tief > 0.5, "die Person erreicht das Wasser (größte Tiefe, m)", f("%.3f", tief), "> 0,5");
        A.pruefe(tief <= Tempo.TIEFE_MAX + 0.02, "größte Tiefe in 20 min Umherirren (m)", f("%.3f", tief), "≤ 0,92");
        A.pruefe(auge <= 1e-9, "Auge über dem geglätteten Boden im Wasser (m)", f("%.4f gegen 1,70", auge), "0");
    }

    // ------------------------------------------------------------------ Gehblick, 12

    static void gehblick() {
        A.teil("Gehblick");
        Gehwelt w = welt();
        double[] wunsch = {1, 0, 1};
        Gehblick gb = new Gehblick(w, () -> wunsch);
        gb.geher.kopf.an = false;
        Blick jetzt = new Blick(0, 0, 100, 10, -40, 50);
        // in einem Haus absetzen: daneben
        double[] haus = null;
        for (int h = 0; h < w.haeuser.haeuser && haus == null; h++)
            if (w.haeuser.geschlossen(h)) {
                double[] b = w.haeuser.huelle(h);
                double x = 0.5 * (b[0] + b[2]), y = 0.5 * (b[1] + b[3]);
                if (!w.haeuser.frei(x, y, 0)) haus = new double[] {x, y};
            }
        if (haus != null) {
            gb.absetzen(haus[0], haus[1], 123, -3, 60);
            Blick b = gb.weiter(DT, 0, jetzt);
            boolean ok = b != null && gb.steht && w.haeuser.frei(gb.geher.ost, gb.geher.nord, 0.30);
            A.pruefe(ok, "Absetzen in einem Haus setzt daneben ab", ok ? f("%.1f m neben der Mitte des Hauses", Math.hypot(gb.geher.ost - haus[0], gb.geher.nord - haus[1])) : "nein", "frei, im Umkreis von 25 m");
            A.pruefe(b != null && b.richtung == 123 && b.neigung == -3 && b.bildwinkel == 60, "erster Blick: Richtung, Neigung, Bildwinkel", b == null ? "kein Blick" : f("%.0f°, %.0f°, %.0f°", b.richtung, b.neigung, b.bildwinkel), "123°, −3°, 60°");
            A.pruefe(b != null && Math.abs(b.hoehe - gb.geher.boden() - 1.70) < 1e-9, "Auge über dem Boden (m)", b == null ? "–" : f("%.3f", b.hoehe - gb.geher.boden()), "1,700");
        } else A.info("Absetzen in einem Haus", "kein Haus mit geschlossenem Grundriss");
        // ohne Boden: scheitert mit Meldung
        Gehblick g2 = new Gehblick(welt(), () -> wunsch);
        g2.absetzen(100000, 100000, Double.NaN, Double.NaN, Double.NaN);
        Blick b2 = g2.weiter(DT, 0, jetzt);
        A.pruefe(b2 == null && g2.gescheitert() && g2.meldung != null, "Absetzen ohne Boden scheitert mit Meldung", String.valueOf(g2.meldung), "kein Blick, Meldung");
        // Kosten je Bild
        if (gb.steht) {
            Blick b = jetzt.kopie();
            for (int i = 0; i < 3000; i++) {
                b.richtung = (i / 300 * 47) % 360;
                gb.weiter(DT, i * DT, b);
            }
            long t = System.nanoTime();
            int n = 20000;
            for (int i = 0; i < n; i++) {
                b.richtung = (i / 300 * 47) % 360;
                gb.weiter(DT, i * DT, b);
            }
            double ms = (System.nanoTime() - t) / 1e6 / n;
            A.pruefe(ms <= 0.1, "12 Kosten des Gehblicks je Bild, ohne das Wasser der Bühne (ms)", f("%.4f", ms), "≤ 0,1");
            A.info("Stand", gb.text());
        }
    }
    // ------------------------------------------------------------------ seit FG2

    /** Orte auf Hooge (UTM): am Anleger, Hanswarft, Kirchwarft, Westspitze, Fenne im Südwesten, auf dem Anleger der Fähre. */
    static final double[] ANLEGER = {471329, 6047924}, HANSWARFT = {470910, 6046614}, KIRCHWARFT = {470545, 6047380}, WESTSPITZE = {468292, 6047691},
            FENNE = {469600, 6046900}, FAEHRE = {471311, 6048010}, DECK = {471340, 6047970};

    static void decks() {
        A.teil("FG2 Anleger und Stege");
        Gehwelt w = welt();
        if (w.decks == null) {
            A.pruefe(false, "Decks aus bau/koerper.bin", "keine", "Anleger und Stege");
            return;
        }
        A.info("Decks aus bau/koerper.bin", w.decks.anleger + " Anleger, " + w.decks.stege + " Stege, " + w.decks.dreiecke + " Dreiecke");
        double h = w.boden(DECK[0], DECK[1]);
        A.pruefe("Anleger".equals(w.koerperdeck(DECK[0], DECK[1])) && w.begehbar(DECK[0], DECK[1], 0.30) && h > 2.5 && h < 3.6, "Anleger von Hooge: begehbar, Deck (m NHN)",
                f("%s, %.2f", w.untergrund(DECK[0], DECK[1]), h), "Anleger; 2,5 … 3,6");
        Geher g = new Geher(w);
        g.kopf.an = false;
        g.setze(DECK[0], DECK[1]);
        A.pruefe(Math.abs(g.augeHoehe - h - 1.70) <= 0.05, "Auge über dem Deck (m)", f("%.3f", g.augeHoehe - h), "1,70 ± 0,05");
        // die drei Anleger von Hooge und der Steg an der Hallig (Werkbuch 194, Prüfstein 5): je ein Ort auf dem Deck
        double[][] orte = {DECK, {471368, 6047966}, {471312, 6048004}, {470300, 6047628}};
        String[] namen = {"Anleger Mitte", "Anleger des Adler-Express", "Fähranleger", "Steg"};
        int gut = 0;
        StringBuilder werte = new StringBuilder();
        for (int i = 0; i < orte.length; i++) {
            double[] o = orte[i];
            double[] pl = w.koerperdeck(o[0], o[1]) != null ? g.platz(o[0], o[1], 3) : null;
            if (pl == null || w.koerperdeck(pl[0], pl[1]) == null) {
                werte.append(werte.length() == 0 ? "" : "; ").append(namen[i]).append(": kein Deck");
                continue;
            }
            g.setze(pl[0], pl[1]);
            double hd = w.boden(pl[0], pl[1]), ab = g.augeHoehe - hd;
            if (Math.abs(ab - 1.70) <= 0.05 && !Double.isNaN(w.decks.deck(pl[0], pl[1])) && Math.abs(hd - w.decks.deck(pl[0], pl[1])) < 1e-6) gut++;
            werte.append(werte.length() == 0 ? "" : "; ").append(f("%s %.2f m NHN, Auge %.2f m darüber", namen[i], hd, ab));
        }
        A.pruefe(gut == orte.length, "drei Anleger von Hooge und der Steg: Deck ist der Boden, Auge 1,70 m ± 0,05 darüber", gut + " von " + orte.length + " – " + werte, "alle");
        g.setze(DECK[0], DECK[1]);
        // in zwölf Richtungen je 90 s: nie ins Watt (der Boden bleibt über 1,5 m NHN), mindestens einmal hält die Kante
        int kanten = 0;
        double tief = Double.MAX_VALUE, augeAb = 0;
        for (int r = 0; r < 12; r++) {
            g.setze(DECK[0], DECK[1]);
            boolean kante = false;
            for (int i = 0; i < 90 * 30; i++) {
                g.schritt(DT, 1, 0, 30 * r, false);
                tief = Math.min(tief, w.boden(g.ost, g.nord));
                if ("Kante".equals(g.sperre)) kante = true;
            }
            for (int i = 0; i < 60; i++) g.schritt(DT, 0, 0, 30 * r, false);
            augeAb = Math.max(augeAb, Math.abs(g.augeHoehe - w.boden(g.ost, g.nord) - 1.70));
            if (kante) kanten++;
        }
        A.pruefe(tief > 1.5 && kanten >= 1, "vom Anleger in zwölf Richtungen: tiefster Boden (m NHN), Richtungen mit Kante", f("%.2f, %d", tief, kanten), "> 1,5; ≥ 1");
        A.pruefe(augeAb <= 0.05, "Auge über dem Boden danach, größte Abweichung von 1,70 m (m)", f("%.3f", augeAb), "≤ 0,05");
    }

    /** Ist die Linie begehbar (alle 0,25 m ein Ort zum Stehen, kein Sprung des Bodens über die Kante)? Gibt die erste Stelle, die es nicht ist. */
    static String begehbar(Gehwelt w, Wegsuche.Weg r) {
        double gr = Stand.grenze(1.80, 75);
        for (int i = 0; i + 1 < r.ost().length; i++) {
            double l = Math.hypot(r.ost()[i + 1] - r.ost()[i], r.nord()[i + 1] - r.nord()[i]);
            int n = Math.max(1, (int) Math.ceil(l / 0.25));
            double h0 = w.boden(r.ost()[i], r.nord()[i]);
            for (int j = 1; j <= n; j++) {
                double x = r.ost()[i] + (r.ost()[i + 1] - r.ost()[i]) * j / n, y = r.nord()[i] + (r.nord()[i + 1] - r.nord()[i]) * j / n, h1 = w.boden(x, y);
                if (j < n && !Geher.stehbar(w, 0.30, gr, x, y)) return f("%.1f %.1f gesperrt", x, y);
                if (Math.abs(h1 - h0) > Geher.KANTE) return f("%.1f %.1f Kante", x, y);
                h0 = h1;
            }
        }
        return null;
    }

    static void wegsuche() {
        A.teil("FG2 Wegsuche");
        Gehwelt w = welt();
        double gr = Stand.grenze(1.80, 75);
        Wegsuche s = new Wegsuche(w, 0.30, gr, Gangart.FUSS);
        s.suche(HANSWARFT[0], HANSWARFT[1], KIRCHWARFT[0], KIRCHWARFT[1]);              // warm
        Wegsuche.Weg r = s.suche(ANLEGER[0], ANLEGER[1], HANSWARFT[0], HANSWARFT[1]);
        double luft = Math.hypot(ANLEGER[0] - HANSWARFT[0], ANLEGER[1] - HANSWARFT[1]);
        if (r == null) A.pruefe(false, "Anleger – Hanswarft", "kein Weg: " + s.grund, "ein Weg");
        else {
            A.pruefe(r.aufWegen() >= 0.95, "Anleger – Hanswarft: Anteil auf Wegen", f("%.0f %%", 100 * r.aufWegen()), "≥ 95 %");
            A.pruefe(r.laenge() <= 1.25 * luft, "Anleger – Hanswarft: Länge gegen die Luftlinie", f("%.0f m, × %.2f", r.laenge(), r.laenge() / luft), "≤ 1,25");
            A.pruefe(r.ms() <= 3000, "Anleger – Hanswarft: Rechenzeit (ms)", f("%.0f", r.ms()), "≤ 3 000");
            A.info("Anleger – Hanswarft", f("%.1f min zu Fuß, %d Punkte, %d Zellen geöffnet", r.dauer() / 60, r.ost().length, r.zellen()));
        }
        Wegsuche.Weg rr = new Wegsuche(w, 0.30, gr, Gangart.RAD).suche(ANLEGER[0], ANLEGER[1], HANSWARFT[0], HANSWARFT[1]);
        A.pruefe(rr != null && r != null && rr.dauer() < 0.45 * r.dauer() && rr.aufWegen() >= 0.99, "mit dem Rad: Zeit gegen zu Fuß, Anteil auf Wegen",
                rr == null || r == null ? "kein Weg" : f("%.1f min gegen %.1f min, %.0f %%", rr.dauer() / 60, r.dauer() / 60, 100 * rr.aufWegen()), "< 45 %; ≥ 99 %");
        double[][] orte = {ANLEGER, HANSWARFT, KIRCHWARFT, FENNE, WESTSPITZE, {469000, 6047500}, {470000, 6047300}, {470300, 6047630}, {470850, 6046542.5}, FAEHRE, DECK};
        int gut = 0, paare = 0;
        double msMax = 0;
        StringBuilder schlecht = new StringBuilder();
        for (int i = 0; i + 1 < orte.length; i++) {
            paare++;
            Wegsuche.Weg p = s.suche(orte[i][0], orte[i][1], orte[i + 1][0], orte[i + 1][1]);
            String f = p == null ? "kein Weg (" + s.grund + ")" : p.fehlt() > 0 ? f("endet %.0f m vor dem Ziel", p.fehlt()) : begehbar(w, p);
            if (f == null) gut++;
            else schlecht.append(f(" [%d: %s]", i, f));
            if (p != null) msMax = Math.max(msMax, p.ms());
        }
        A.pruefe(gut == paare, "zehn Paare von Orten: Weg gefunden und begehbar", gut + " von " + paare + schlecht, "alle");
        A.info("längste Rechenzeit der zehn (ms)", f("%.0f", msMax));
        Wegsuche.Weg an = s.suche(ANLEGER[0], ANLEGER[1], FAEHRE[0], FAEHRE[1]);
        boolean ok = an != null && an.fehlt() == 0 && "Anleger".equals(w.koerperdeck(an.ost()[an.ost().length - 1], an.nord()[an.nord().length - 1]));
        A.pruefe(ok, "vom Weg am Anleger bis ans Ende des Fähranlegers", an == null ? "kein Weg: " + s.grund : f("%.0f m, Ende auf: %s", an.laenge(), w.untergrund(an.ost()[an.ost().length - 1], an.nord()[an.nord().length - 1])),
                "Weg, Ende auf dem Anleger");
        // ein Ziel hinter Gräben: Der Weg endet davor
        Wegsuche.Weg in = s.suche(ANLEGER[0], ANLEGER[1], 469500, 6047400);
        A.info("Ziel in einer Fenne hinter Gräben (469500 6047400)", in == null ? "kein Weg: " + s.grund : f("%.0f m, endet %.0f m vor dem Ziel, %.0f ms", in.laenge(), in.fehlt(), in.ms()));
    }

    /** Lässt den Gehblick Bilder rechnen, bis die Suche fertig ist (höchstens 60 s); gibt das längste Bild (ms). */
    static double warte(Gehblick gb, Blick[] b) throws InterruptedException {
        double max = 0;
        long t0 = System.nanoTime();
        b[0] = gb.weiter(DT, 0, b[0]);
        while (gb.sucht && System.nanoTime() - t0 < 60e9) {
            long n = System.nanoTime();
            b[0] = gb.weiter(DT, 0, b[0]);
            max = Math.max(max, (System.nanoTime() - n) / 1e6);
            Thread.sleep(2);
        }
        return max;
    }

    static double ab(double a, double b) { return Math.abs(((a - b + 180) % 360 + 360) % 360 - 180); }

    static void gefuehrt() throws InterruptedException {
        A.teil("FG2 Geführt gehen");
        double[] wunsch = {0, 0, 1};
        Gehblick gb = new Gehblick(welt(), () -> wunsch);
        gb.geher.kopf.an = false;
        Blick[] b = {new Blick(0, 0, 100, 10, -3, 60)};
        gb.absetzen(HANSWARFT[0], HANSWARFT[1], 15, -3, 60);
        b[0] = gb.weiter(DT, 0, b[0]);
        for (int i = 0; i < 2000; i++) gb.weiter(DT, 0, b[0]);                          // warm
        gb.gehezu(KIRCHWARFT[0], KIRCHWARFT[1]);
        double lang = warte(gb, b);
        String m = gb.meldung;
        gb.meldung = null;
        Wegsuche.Weg r = gb.route;
        A.pruefe(gb.fuehrt && r != null && m != null && m.startsWith("Weg zu Fuß"), "Hanswarft – Kirchwarft: Weg gefunden, Meldung", String.valueOf(m), "Weg zu Fuß: …");
        A.pruefe(lang <= 5, "die Suche hält die Bildschleife nicht an: längstes Bild (ms)", f("%.2f", lang), "≤ 5");
        if (r == null) return;
        int n = 0, gemessen = 0, gedreht = -1;
        double sprung = 0, neben = 0, nach1 = Double.NaN, nach5 = Double.NaN;
        while (gb.fuehrt && n * DT < 1.5 * r.dauer()) {
            Blick ein = b[0].kopie();
            if (n == 60 * 30) {                                                      // nach 60 s dreht die Maus um 50°
                ein.richtung = (ein.richtung + 50) % 360;
                gedreht = n;
            }
            Blick nb = gb.weiter(DT, n * DT, ein);
            sprung = Math.max(sprung, Math.abs(nb.hoehe - b[0].hoehe));
            double kurs = gb.geher.kurs;
            if (!Double.isNaN(kurs)) {
                if (gedreht < 0 || n > gedreht + 8 * 30) {
                    neben += ab(nb.richtung, kurs);
                    gemessen++;
                }
                if (n == gedreht + 30) nach1 = ab(nb.richtung, kurs);
                if (n == gedreht + 5 * 30) nach5 = ab(nb.richtung, kurs);
            }
            b[0] = nb;
            n++;
        }
        double weit = Math.hypot(gb.geher.ost - KIRCHWARFT[0], gb.geher.nord - KIRCHWARFT[1]);
        m = gb.meldung;
        gb.meldung = null;
        A.pruefe(!gb.fuehrt && weit <= 1.0 && m != null && m.startsWith("Angekommen"), "kommt an: Abstand zum Ziel (m), Meldung", f("%.2f, %s", weit, m), "≤ 1,0; Angekommen …");
        A.pruefe(Math.abs(n * DT - r.dauer()) <= 0.05 * r.dauer(), "Gehzeit gegen die Schätzung (s)", f("%.0f gegen %.0f (%+.1f %%)", n * DT, r.dauer(), 100 * (n * DT / r.dauer() - 1)), "± 5 %");
        A.pruefe(sprung <= 0.03, "größter Sprung des Auges je Bild (m)", f("%.4f", sprung), "≤ 0,03");
        A.pruefe(gemessen > 0 && neben / gemessen <= 15, "der Blick folgt dem Weg: im Mittel neben der Gehrichtung (Grad)", f("%.1f", neben / Math.max(1, gemessen)), "≤ 15");
        A.pruefe(nach1 >= 30 && nach5 <= 20, "nach einer Drehung um 50°: 1 s danach noch frei, 5 s danach zurück (Grad neben der Gehrichtung)", f("%.0f, %.0f", nach1, nach5), "≥ 30; ≤ 20");
        // W beendet das Führen
        gb.gehezu(HANSWARFT[0], HANSWARFT[1]);
        warte(gb, b);
        gb.meldung = null;
        for (int i = 0; i < 150; i++) b[0] = gb.weiter(DT, 0, b[0]);
        boolean lief = gb.fuehrt && gb.tempo > 1;
        wunsch[0] = 1;
        b[0] = gb.weiter(DT, 0, b[0]);
        wunsch[0] = 0;
        A.pruefe(lief && !gb.fuehrt && "Geführtes Gehen beendet".equals(gb.meldung), "W beendet das Führen", lief ? String.valueOf(gb.meldung) : "lief nicht", "Geführtes Gehen beendet");
        // ein Ziel ohne Boden
        gb.meldung = null;
        gb.gehezu(100000, 100000);
        warte(gb, b);
        A.pruefe(!gb.fuehrt && gb.meldung != null && gb.meldung.startsWith("Dort kann man nicht stehen"), "ein Ziel ohne Boden: Meldung", String.valueOf(gb.meldung), "Dort kann man nicht stehen …");
        // mit dem Rad
        gb.meldung = null;
        gb.absetzen(HANSWARFT[0], HANSWARFT[1], 15, -3, 60);
        b[0] = gb.weiter(DT, 0, b[0]);
        gb.gangart(Gangart.RAD);
        gb.gehezu(KIRCHWARFT[0], KIRCHWARFT[1]);
        warte(gb, b);
        r = gb.route;
        m = gb.meldung;
        gb.meldung = null;
        if (r == null || !gb.fuehrt) {
            A.pruefe(false, "mit dem Rad Hanswarft – Kirchwarft", String.valueOf(m), "ein Weg");
            return;
        }
        n = 0;
        int faehrt = 0;
        double vMax = 0, augeMax = 0;
        while (gb.fuehrt && n * DT < 2 * r.dauer()) {
            b[0] = gb.weiter(DT, n * DT, b[0]);
            if (gb.radelt) faehrt++;
            vMax = Math.max(vMax, gb.tempo);
            augeMax = Math.max(augeMax, b[0].hoehe - gb.geher.boden());
            n++;
        }
        weit = Math.hypot(gb.geher.ost - KIRCHWARFT[0], gb.geher.nord - KIRCHWARFT[1]);
        A.pruefe(!gb.fuehrt && weit <= 1.0, "mit dem Rad: kommt an (m vor dem Ziel)", f("%.2f", weit), "≤ 1,0");
        A.pruefe(Math.abs(n * DT - r.dauer()) <= 0.10 * r.dauer(), "mit dem Rad: Fahrzeit gegen die Schätzung (s)", f("%.0f gegen %.0f (%+.1f %%)", n * DT, r.dauer(), 100 * (n * DT / r.dauer() - 1)), "± 10 %");
        A.pruefe(faehrt >= 0.85 * n && vMax > 4.5 && Math.abs(augeMax - 1.90) <= 0.05, "mit dem Rad: Anteil gefahren, größtes Tempo (m/s), Auge (m)", f("%.0f %%, %.1f, %.2f", 100.0 * faehrt / Math.max(1, n), vMax, augeMax),
                "≥ 85 %; > 4,5; 1,90 ± 0,05");
        A.info("Stand am Ziel", gb.text());
    }
}
