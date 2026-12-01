package com.dan.physics.gang.demo;

import com.dan.core.pruef.Attest;
import com.dan.physics.gang.Belag;
import com.dan.physics.gang.Gangart;
import com.dan.physics.gang.Geher;
import com.dan.physics.gang.Grundrisse;
import com.dan.physics.gang.Kopf;
import com.dan.physics.gang.Stand;
import com.dan.physics.gang.Tempo;
import com.dan.physics.gang.Umwelt;
import com.dan.physics.gang.Wegsuche;

import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static com.dan.core.pruef.Attest.f;

/**
 * Prüfsteine des Gehens ohne Grafikkarte und ohne Gebiet (HalligHooge Werkbuch 192, 5.7; Grenzen vor der Messung):
 * <ol>
 * <li>Ebene, Weg: 1,40 m/s ± 1 %; zügig 3,0 m/s ± 1 %; aus dem Stand in 0,4 s.</li>
 * <li>Hang: Tempo nach Tobler bei −10, −5, +5, +10 % auf ± 1 %; abseits mal 0,6; seitwärts und rückwärts mal 0,6.</li>
 * <li>Auge: 1,70 m ± 2 cm über dem Boden im Stand und auf der Ebene; am Hang höchstens Tempo × Steigung × Verzug daneben;
 * über eine Stufe von 0,5 m kein Sprung über 3 cm je Bild bei 30 Bildern/s.</li>
 * <li>(Brücken: im Gebiet, {@code lauf.demo.GehweltCheck}.)</li>
 * <li>Häuser: Auf 1 000 Zufallswegen um ein Haus kommt der Kreis keiner Wand näher als 0,30 m und nie hinein; an der Wand
 * bleibt das Tempo längs der Wand (± 3 %).</li>
 * <li>Wasser: Das Tempo fällt mit der Tiefe; Halt bei 0,9 m; Grenze nach Abt u. a. auf 1 %; aus zu tiefem Wasser führt
 * ein Schritt ins Flachere und keiner ins Tiefere.</li>
 * <li>Kopfbewegung: aus Hub 0; an Hub ≤ 1,5 cm, Pendeln ≤ 1,0 cm, Takt 2,0 Schritte je Sekunde bei 1,40 m/s (± 2 %).</li>
 * <li>Rad (seit FG2, Werkbuch 194, F327 A): 5,0 m/s auf ebenem Weg, am Hang wie das Gehen, auf dem Grasweg mal 0,6, abseits
 * geschoben (alles ± 1 %); Auge 1,90 m ± 2 cm, der Kopf ruht; aus dem Stand in 3,3 s. Kante: über 2 m Sprung geht kein
 * Schritt, über 0,5 m schon.</li>
 * <li>Wegsuche (seit FG2, F324 A): auf der freien Ebene die Luftlinie (± 0,1 %) in Länge durch 1,40 m/s (± 1 %); durch die
 * Lücke einer Wand, nie näher als 0,30 m an ihr; nicht über eine dünne Wand genau zwischen den Zellen; über den Weg, wo der
 * schneller ist als die Wiese, mit dem Rad erst recht; hinter einem Graben endet der Weg am nächsten Ufer; Abbruch von
 * außen; zwei gleiche Suchen bitgleich.</li>
 * <li>Wind, Sturm, Boden (seit FG3, Werkbuch 196, F331–F336; Grenzen dort in Abschnitt 4): zu Fuß gegen und mit dem Wind
 * nach der Tabelle (± 2 %), ohne Wind 1,40 m/s (± 0,5 %), Seitenwind bremst nicht; Rad nach Leistung: 82 W für 5,0 m/s,
 * gegen und mit dem Wind nach der Tabelle (± 2 %), eben 5,00 m/s (± 1 %); ab 20 m/s gebückt mit halbem Tempo und 0,25 m
 * tieferem Auge, wieder aufrecht unter 17 m/s; Sandwatt 0,8, Mischwatt 0,6 und 5 cm tiefer, Schlick 0,35 und 20 cm tiefer,
 * Stein 0,3.</li>
 * <li>Wegsuche weit und fein (seit FG3): 4 km über offenes Watt mit dem groben Gitter, die Luftlinie auf 0,1 %; um das
 * Ende einer Lahnung, nie näher als 0,30 m; über einen Steg von 0,9 m Breite hin und zurück.</li>
 * </ol>
 * Dazu: gleicher Lauf, gleiche Zahlen (bitgleich); Kosten je Schritt. Attest {@code docs/status/FG3_Gang.md}.
 */
public final class GangCheck {
    static final Attest A = new Attest("com.dan.physics.gang", Geher.VERSION);
    static final double DT = 1.0 / 30;

    /** Eine Welt aus Formeln. */
    static class Welt implements Umwelt {
        double steigungOst;                                 // Boden = steigungOst · Ost
        double stufeBei = Double.NaN, stufe;                // ab Ost ≥ stufeBei um stufe höher
        Belag belag = Belag.WEG;
        Grundrisse haeuser;
        double tiefeJeM, tiefe0 = Double.NaN;               // Tiefe = tiefe0 + tiefeJeM · Ost (NaN: trocken)
        double stromJeM, strom0;                            // Strom nach Nord = strom0 + stromJeM · Ost
        double grabenVon = Double.NaN, grabenBis;           // seit FG2: gesperrt für grabenVon < Ost < grabenBis
        java.util.function.BiFunction<Double, Double, Belag> belagAm;   // seit FG2: Belag nach Ort (null: belag)
        double windOst, windNord;                           // seit FG3: Wind (m/s, wohin er weht)
        java.util.function.BiFunction<Double, Double, Boolean> flaeche; // seit FG3: nur hier ist Boden (null: überall)

        @Override public double boden(double o, double n) { return steigungOst * o + (!Double.isNaN(stufeBei) && o >= stufeBei ? stufe : 0); }

        @Override public boolean begehbar(double o, double n, double r) {
            if (!Double.isNaN(grabenVon) && o + r > grabenVon && o - r < grabenBis) return false;
            if (flaeche != null && !(flaeche.apply(o, n) && flaeche.apply(o + r, n) && flaeche.apply(o - r, n) && flaeche.apply(o, n + r) && flaeche.apply(o, n - r))) return false;
            return haeuser == null || haeuser.frei(o, n, r);
        }

        @Override public double[] wasser(double o, double n) {
            if (Double.isNaN(tiefe0)) return null;
            double d = tiefe0 + tiefeJeM * o;
            return d > 0 ? new double[] {d, 0, strom0 + stromJeM * o} : null;
        }

        @Override public Belag belag(double o, double n) { return belagAm != null ? belagAm.apply(o, n) : belag; }

        @Override public double[] wind(double o, double n) { return windOst == 0 && windNord == 0 ? null : new double[] {windOst, windNord}; }
    }

    public static void main(String[] args) {
        long t0 = System.nanoTime();
        try {
            ebene();
            hang();
            auge();
            haus();
            wasser();
            kopf();
            rad();
            wegsuche();
            wind();
            wegsucheWeit();
            bitgleich();
        } catch (Throwable e) {
            A.fehler(e);
        }
        try {
            A.befund(f("Laufzeit %.1f s", (System.nanoTime() - t0) / 1e9));
            Path p = A.schreibe(Path.of("docs", "status", "FG3_Gang.md"), "FG1 bis FG3 – Gehen, Rad, Wegsuche, Wind (physics.gang " + Geher.VERSION + ")");
            if (p != null) System.out.println("\nAttest: " + p);
        } catch (Exception e) {
            System.out.println("Attest nicht geschrieben: " + e);
        }
        System.out.println("\n" + A.zeilen.size() + " Prüfsteine. " + A.verstoesse() + " Verstöße.");
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    /** Geht s Sekunden und gibt das mittlere Tempo der zweiten Hälfte zurück. */
    static double gehe(Geher g, double s, double vor, double seit, double blick, boolean zuegig) {
        int n = (int) Math.round(s / DT);
        double w0 = 0;
        for (int i = 0; i < n; i++) {
            if (i == n / 2) w0 = g.weg;
            g.schritt(DT, vor, seit, blick, zuegig);
        }
        return (g.weg - w0) / ((n - n / 2) * DT);
    }

    static Geher neu(Welt w) {
        Geher g = new Geher(w);
        g.kopf.an = false;
        g.setze(0, 0);
        return g;
    }

    static void pruefe(String was, double wert, double soll, double rel) {
        A.pruefe(Math.abs(wert - soll) <= rel * Math.abs(soll), was, f("%.4f", wert), f("%.4f ± %.0f %%", soll, 100 * rel));
    }

    // ------------------------------------------------------------------ 1

    static void ebene() {
        A.teil("1 Ebene");
        Welt w = new Welt();
        pruefe("Tempo auf ebenem Weg (m/s)", gehe(neu(w), 10, 1, 0, 90, false), 1.40, 0.01);
        pruefe("zügig auf ebenem Weg (m/s)", gehe(neu(w), 10, 1, 0, 90, true), 3.0, 0.01);
        Geher g = neu(w);
        int n = 0;
        while (g.tempo < 0.99 * Tempo.EBEN && n < 300) {
            g.schritt(DT, 1, 0, 0, false);
            n++;
        }
        A.pruefe(Math.abs(n * DT - 0.4) <= 0.05, "aus dem Stand auf Schritttempo (s)", f("%.2f", n * DT), "0,40 ± 0,05");
        gehe(g, 2, 0, 0, 0, false);
        A.pruefe(g.tempo == 0, "ohne Taste steht die Person (m/s)", f("%.4f", g.tempo), "0");
    }

    // ------------------------------------------------------------------ 2

    static void hang() {
        A.teil("2 Hang, Belag, Richtung");
        for (double s : new double[] {-0.10, -0.05, 0.05, 0.10}) {
            Welt w = new Welt();
            w.steigungOst = s;
            double soll = 6 * Math.exp(-3.5 * Math.abs(s + 0.05)) / 3.6;
            pruefe(f("Tempo bei %+.0f %% (m/s)", 100 * s), gehe(neu(w), 10, 1, 0, 90, false), soll, 0.01);
        }
        Welt w = new Welt();
        w.belag = Belag.ABSEITS;
        pruefe("abseits der Wege (m/s)", gehe(neu(w), 10, 1, 0, 90, false), 0.6 * Tempo.EBEN, 0.01);
        w.belag = Belag.WEG;
        pruefe("seitwärts (m/s)", gehe(neu(w), 10, 0, 1, 90, false), 0.6 * Tempo.EBEN, 0.01);
        pruefe("rückwärts (m/s)", gehe(neu(w), 10, -1, 0, 90, false), 0.6 * Tempo.EBEN, 0.01);
        Geher g = neu(w);
        gehe(g, 5, 0, 1, 0, false);
        A.pruefe(g.ost > 3 && Math.abs(g.nord) < 1e-6, "D geht nach rechts (Blick Nord: nach Ost)", f("Ost %.2f, Nord %.2f", g.ost, g.nord), "Ost > 3, Nord 0");
    }

    // ------------------------------------------------------------------ 3

    static void auge() {
        A.teil("3 Auge");
        Welt w = new Welt();
        Geher g = neu(w);
        double max = 0;
        for (int i = 0; i < 300; i++) {
            g.schritt(DT, 1, 0, 90, false);
            max = Math.max(max, Math.abs(g.augeHoehe - w.boden(g.ost, g.nord) - g.auge));
        }
        A.pruefe(max <= 0.02, "Ebene: Auge gegen 1,70 m über dem Boden (m)", f("%.4f", max), "≤ 0,02");
        w = new Welt();
        w.steigungOst = 0.10;
        g = neu(w);
        max = 0;
        for (int i = 0; i < 600; i++) {
            g.schritt(DT, 1, 0, 90, false);
            if (i > 60) max = Math.max(max, Math.abs(g.augeHoehe - w.boden(g.ost, g.nord) - g.auge));
        }
        double grenze = g.tempo * 0.10 * Geher.GLATT_S + 0.02;
        A.pruefe(max <= grenze, "Hang 10 %: Auge gegen 1,70 m über dem Boden (m)", f("%.4f", max), f("≤ %.4f (Tempo × Steigung × Verzug + 2 cm)", grenze));
        w = new Welt();
        w.stufeBei = 5;
        w.stufe = 0.5;
        g = neu(w);
        double alt = g.augeHoehe, sprung = 0;
        for (int i = 0; i < 400; i++) {
            g.schritt(DT, 1, 0, 90, false);
            sprung = Math.max(sprung, Math.abs(g.augeHoehe - alt));
            alt = g.augeHoehe;
        }
        A.pruefe(sprung <= 0.03, "Stufe 0,5 m: größter Sprung des Auges je Bild (m)", f("%.4f", sprung), "≤ 0,03");
        A.pruefe(Math.abs(g.augeHoehe - 0.5 - g.auge) <= 0.02, "nach der Stufe wieder 1,70 m über dem Boden (m)", f("%.4f", g.augeHoehe - 0.5), "1,70 ± 0,02");
    }

    // ------------------------------------------------------------------ 5

    static void haus() {
        A.teil("5 Häuser");
        // ein Haus 10 × 8 m, um 30° gedreht, Mitte bei (20, 0)
        double c = Math.cos(Math.toRadians(30)), s = Math.sin(Math.toRadians(30));
        double[][] e = {{-5, -4}, {5, -4}, {5, 4}, {-5, 4}};
        double[] wand = new double[16];
        for (int i = 0; i < 4; i++) {
            double[] a = e[i], b = e[(i + 1) % 4];
            wand[4 * i] = 20 + a[0] * c - a[1] * s;
            wand[4 * i + 1] = a[0] * s + a[1] * c;
            wand[4 * i + 2] = 20 + b[0] * c - b[1] * s;
            wand[4 * i + 3] = b[0] * s + b[1] * c;
        }
        Welt w = new Welt();
        w.haeuser = new Grundrisse(List.of(wand));
        A.pruefe(w.haeuser.geschlossen == 1, "Grundriss geschlossen", w.haeuser.geschlossen + " von " + w.haeuser.haeuser, "1 von 1");
        A.pruefe(!w.haeuser.frei(20, 0, 0.3) && w.haeuser.frei(30, 0, 0.3), "im Haus gesperrt, daneben frei", "geprüft", "ja");
        Random r = new Random(7);
        double nah = Double.MAX_VALUE;
        int innen = 0, anDerWand = 0;
        for (int k = 0; k < 1000; k++) {
            Geher g = new Geher(w);
            g.kopf.an = false;
            double a0 = 2 * Math.PI * r.nextDouble();
            g.setze(20 + 14 * Math.sin(a0), 14 * Math.cos(a0));
            double blick = (Math.toDegrees(Math.atan2(20 - g.ost, -g.nord)) + 40 * (r.nextDouble() - 0.5) + 360) % 360;
            for (int i = 0; i < 450; i++) {
                if (i % 90 == 89) blick = (blick + 120 * (r.nextDouble() - 0.5) + 360) % 360;
                g.schritt(r.nextBoolean() ? DT : 0.2, 1, 0, blick, k % 3 == 0);
                nah = Math.min(nah, w.haeuser.abstand(g.ost, g.nord));
                if (!w.haeuser.frei(g.ost, g.nord, 0)) innen++;
                if (g.gleitet) anDerWand++;
            }
        }
        A.pruefe(nah >= 0.30 - 1e-9, "kleinster Abstand zur Wand auf 1 000 Wegen (m)", f("%.4f", nah), "≥ 0,30");
        A.pruefe(innen == 0, "Schritte im Haus", String.valueOf(innen), "0");
        A.info("Schritte an der Wand entlang", String.valueOf(anDerWand));
        // gleiten: gegen eine lange Wand längs der Nordrichtung bei Ost = 5, Blick 60° (30° zur Wand)
        Welt w2 = new Welt();
        w2.haeuser = new Grundrisse(List.of(new double[] {5, -1000, 5, 1000}));
        Geher g = new Geher(w2);
        g.kopf.an = false;
        g.setze(0, 0);
        double v = gehe(g, 20, 1, 0, 60, false);
        pruefe("Tempo längs der Wand bei 30° zur Wand (m/s)", v, Tempo.EBEN * Math.cos(Math.toRadians(60)), 0.03);
        A.pruefe(g.ost <= 5 - 0.30 + 1e-9 && g.ost > 5 - 0.32, "Abstand beim Gleiten (m)", f("%.4f", 5 - g.ost), "0,30 … 0,32");
    }

    // ------------------------------------------------------------------ 6

    static void wasser() {
        A.teil("6 Wasser");
        // ein Strand: nach Osten wird es 5 cm je m tiefer, ab Ost = 0
        Welt w = new Welt();
        w.tiefe0 = 0;
        w.tiefeJeM = 0.05;
        Geher g = neu(w);
        g.setze(-3, 0);
        double vAlt = Double.MAX_VALUE;
        boolean faellt = true;
        for (int i = 0; i < 3000; i++) {
            g.schritt(DT, 1, 0, 90, false);
            if (g.tiefe > 0.05 && g.tiefe < 0.75 && i % 30 == 0) {
                faellt &= g.tempo <= vAlt + 1e-9;
                vAlt = g.tempo;
            }
        }
        A.pruefe(faellt, "Tempo fällt mit der Tiefe", faellt ? "ja" : "nein", "ja");
        A.pruefe(Math.abs(g.tiefe - Tempo.TIEFE_MAX) <= 0.01 && g.tempo < 1e-6, "Halt an der Tiefe (m)", f("%.3f bei %.3f m/s", g.tiefe, g.tempo), "0,90 ± 0,01, Tempo 0");
        A.pruefe("Wasser zu tief".equals(g.sperre), "Grund der Sperre", String.valueOf(g.sperre), "Wasser zu tief");
        // Abt u. a.: das Beispiel der Arbeit und die Person der App
        pruefe("Grenze für 1,57 m und 105 lb (m²/s)", Stand.grenze(1.57, 105 * 0.45359237), 11.7 * 0.09290304, 0.01);
        A.info("Grenze für 1,80 m und 75 kg (m²/s)", f("%.3f", Stand.grenze(1.80, 75)));
        // ein Priel: 0,5 m tief, der Strom wächst nach Osten um 0,1 m/s je m
        w = new Welt();
        w.tiefe0 = 0.5;
        w.tiefeJeM = 0;
        w.stromJeM = 0.1;
        g = neu(w);
        for (int i = 0; i < 6000; i++) g.schritt(DT, 1, 0, 90, false);
        pruefe("Halt am Produkt aus Tiefe und Strom (m²/s)", g.produkt, g.grenze(), 0.01);
        A.pruefe("Strömung zu stark".equals(g.sperre), "Grund der Sperre", String.valueOf(g.sperre), "Strömung zu stark");
        // schon zu tief (die Flut kam): hinaus geht es, hinein nicht
        w = new Welt();
        w.tiefe0 = 1.2;
        w.tiefeJeM = 0.05;
        g = neu(w);
        double o0 = g.ost;
        gehe(g, 5, 1, 0, 90, false);
        A.pruefe(g.ost - o0 < 1e-6, "aus 1,2 m Tiefe ins Tiefere (m)", f("%.4f", g.ost - o0), "0");
        gehe(g, 20, 1, 0, 270, false);
        A.pruefe(o0 - g.ost > 2, "aus 1,2 m Tiefe ins Flachere (m in 20 s)", f("%.2f", o0 - g.ost), "> 2");
        // ebener Grund unter 1,2 m Wasser: man kommt langsam voran
        w = new Welt();
        w.tiefe0 = 1.2;
        g = neu(w);
        double v = gehe(g, 10, 1, 0, 90, false);
        pruefe("auf ebenem Grund unter 1,2 m Wasser (m/s)", v, Tempo.KRIECHEN * Tempo.EBEN, 0.02);
    }

    // ------------------------------------------------------------------ 7

    static void kopf() {
        A.teil("7 Kopfbewegung");
        Welt w = new Welt();
        Geher g = neu(w);
        double hub = 0, seit = 0;
        for (int i = 0; i < 600; i++) {
            g.schritt(DT, 1, 0, 0, false);
            hub = Math.max(hub, Math.abs(g.kopf.hub));
            seit = Math.max(seit, Math.abs(g.augeOst - g.ost));
        }
        A.pruefe(hub == 0 && seit == 0, "aus: Hub und Pendeln (m)", f("%.4f, %.4f", hub, seit), "0, 0");
        g = neu(w);
        g.kopf.an = true;
        hub = seit = 0;
        int n = 6000, wechsel = 0;
        double alt = 0;
        for (int i = 0; i < n; i++) {
            g.schritt(0.005, 1, 0, 0, false);
            hub = Math.max(hub, Math.abs(g.kopf.hub));
            seit = Math.max(seit, Math.abs(g.augeOst - g.ost));
            if (i > 400 && alt < 0 && g.kopf.hub >= 0) wechsel++;
            alt = g.kopf.hub;
        }
        A.pruefe(hub <= Kopf.HUB + 1e-9 && hub > 0.9 * Kopf.HUB, "an: Hub (m)", f("%.4f", hub), "0,0135 … 0,0150");
        A.pruefe(seit <= Kopf.PENDELN + 1e-9 && seit > 0.9 * Kopf.PENDELN, "an: Pendeln zur Seite (m)", f("%.4f", seit), "0,0090 … 0,0100");
        pruefe("Takt bei 1,40 m/s (Schritte je s)", wechsel / ((n - 400) * 0.005), 2.0, 0.02);
        A.info("Schrittlänge bei 1,40 m/s (m)", f("%.2f", Tempo.EBEN / Tempo.takt(Tempo.EBEN)));
        A.info("Takt bei 0,6 / 2,2 / 3,0 m/s", f("%.2f / %.2f / %.2f", Tempo.takt(0.6), Tempo.takt(2.2), Tempo.takt(3.0)));
        gehe(g, 3, 0, 0, 0, false);
        A.pruefe(Math.abs(g.kopf.hub) < 1e-4, "im Stand ruht der Kopf (m)", f("%.5f", g.kopf.hub), "< 0,0001");
    }

    // ------------------------------------------------------------------ bitgleich, Kosten

    // ------------------------------------------------------------------ 8 (seit FG2)

    static void rad() {
        A.teil("8 Rad, Kante");
        Welt w = new Welt();
        Geher g = neu(w);
        g.gangart = Gangart.RAD;
        g.setze(0, 0);
        int n = 0;
        while (g.tempo < 0.99 * Tempo.RAD && n < 600) {
            g.schritt(DT, 1, 0, 90, false);
            n++;
        }
        A.pruefe(Math.abs(n * DT - Tempo.RAD / Geher.BESCHLEUNIGUNG_RAD) <= 0.2, "Rad aus dem Stand auf 5 m/s (s)", f("%.2f", n * DT), f("%.2f ± 0,2", Tempo.RAD / Geher.BESCHLEUNIGUNG_RAD));
        pruefe("Rad auf ebenem Weg (m/s)", gehe(g, 10, 1, 0, 90, false), 5.0, 0.01);
        A.pruefe(g.radelt, "das Rad fährt", String.valueOf(g.radelt), "ja");
        A.pruefe(Math.abs(g.augeHoehe - 1.90) <= 0.02 && g.kopf.hub == 0, "Auge auf dem Rad (m), Hub des Kopfs (m)", f("%.3f, %.4f", g.augeHoehe, g.kopf.hub), "1,90 ± 0,02; 0");
        for (double s : new double[] {-0.05, 0.05}) {
            Welt h = new Welt();
            h.steigungOst = s;
            Geher r = neu(h);
            r.gangart = Gangart.RAD;
            pruefe(f("Rad am Hang %+.0f %% (m/s)", 100 * s), gehe(r, 16, 1, 0, 90, false), Tempo.rad(s), 0.01);
        }
        Welt gw = new Welt();
        gw.belag = Belag.GRASWEG;
        Geher r = neu(gw);
        r.gangart = Gangart.RAD;
        pruefe("Rad auf dem Grasweg (m/s)", gehe(r, 10, 1, 0, 90, false), 5.0 * Tempo.RAD_GRASWEG, 0.01);
        Welt ab = new Welt();
        ab.belag = Belag.ABSEITS;
        r = neu(ab);
        r.gangart = Gangart.RAD;
        pruefe("Rad abseits geschoben (m/s)", gehe(r, 10, 1, 0, 90, false), 1.40 * 0.6, 0.01);
        A.pruefe(!r.radelt, "abseits fährt das Rad nicht", String.valueOf(r.radelt), "nein");
        // vom Weg auf die Wiese: bremst mit BREMSEN_RAD auf das Schieben
        Welt halb = new Welt();
        halb.belagAm = (o, no) -> o < 60 ? Belag.WEG : Belag.ABSEITS;
        r = neu(halb);
        r.gangart = Gangart.RAD;
        double vMax = 0;
        for (int i = 0; i < 40 * 30; i++) {
            r.schritt(DT, 1, 0, 90, false);
            vMax = Math.max(vMax, r.tempo);
        }
        A.pruefe(vMax > 4.9 && Math.abs(r.tempo - 0.84) < 0.01, "vom Weg auf die Wiese: erst gefahren, dann geschoben (m/s)", f("%.2f, %.2f", vMax, r.tempo), "> 4,9; 0,84 ± 0,01");
        // Kante
        Welt k = new Welt();
        k.stufeBei = 5;
        k.stufe = -2;
        Geher f1 = neu(k);
        gehe(f1, 8, 1, 0, 90, false);
        A.pruefe(f1.ost < 5 && f1.ost > 4.8 && "Kante".equals(f1.sperre), "vor einer Kante von 2 m bleibt die Person stehen (Ost m, Grund)", f("%.2f, %s", f1.ost, f1.sperre), "4,8 … 5; Kante");
        k.stufe = -0.5;
        Geher f2 = neu(k);
        gehe(f2, 8, 1, 0, 90, false);
        A.pruefe(f2.ost > 9, "über eine Stufe von 0,5 m geht sie (Ost m)", f("%.2f", f2.ost), "> 9");
    }

    // ------------------------------------------------------------------ 9 (seit FG2)

    static Wegsuche suche(Welt w, Gangart art) { return new Wegsuche(w, 0.30, Stand.grenze(1.80, 75), art); }

    /** Kleinster Abstand der Linie zu den Wänden: geprüft alle 0,1 m mit dem Kreis r. */
    static boolean frei(Welt w, Wegsuche.Weg r, double kreis) {
        for (int i = 0; i + 1 < r.ost().length; i++) {
            double l = Math.hypot(r.ost()[i + 1] - r.ost()[i], r.nord()[i + 1] - r.nord()[i]);
            int n = Math.max(1, (int) Math.ceil(l / 0.1));
            for (int j = 0; j <= n; j++)
                if (!w.begehbar(r.ost()[i] + (r.ost()[i + 1] - r.ost()[i]) * j / n, r.nord()[i] + (r.nord()[i + 1] - r.nord()[i]) * j / n, kreis)) return false;
        }
        return true;
    }

    static void wegsuche() {
        A.teil("9 Wegsuche");
        Welt w = new Welt();
        Wegsuche.Weg r = suche(w, Gangart.FUSS).suche(0, 0, 100, 37);
        double luft = Math.hypot(100, 37);
        A.pruefe(r != null && Math.abs(r.laenge() - luft) <= 0.001 * luft, "freie Ebene: Länge des Wegs (m)", r == null ? "kein Weg" : f("%.2f", r.laenge()), f("%.2f ± 0,1 %%", luft));
        A.pruefe(r != null && Math.abs(r.dauer() - luft / 1.40) <= 0.01 * luft / 1.40, "freie Ebene: Gehzeit (s)", r == null ? "–" : f("%.1f", r.dauer()), f("%.1f ± 1 %%", luft / 1.40));
        A.pruefe(r != null && r.fehlt() == 0 && r.aufWegen() > 0.999, "Ziel erreicht, Anteil auf Wegen", r == null ? "–" : f("%.0f m fehlen, %.0f %%", r.fehlt(), 100 * r.aufWegen()), "0 m; 100 %");
        // Wand mit Lücke von 2 m bei Nord 0
        Welt l = new Welt();
        l.haeuser = new Grundrisse(List.of(new double[] {50.3, -60, 50.3, -1}, new double[] {50.3, 1, 50.3, 60}));
        r = suche(l, Gangart.FUSS).suche(0, 20, 100, 20);
        double soll = Math.hypot(50.3, 19.3) + Math.hypot(49.7, 19.3);                 // durch die Lücke, 0,30 m von ihrem Rand
        A.pruefe(r != null && r.laenge() >= soll - 0.01 && r.laenge() <= 1.01 * soll, "durch die Lücke einer Wand: Länge (m)", r == null ? "kein Weg" : f("%.2f", r.laenge()), f("%.2f … + 1 %%", soll));
        A.pruefe(r != null && frei(l, r, 0.299), "die Linie bleibt 0,30 m von der Wand", r == null ? "–" : frei(l, r, 0.299) ? "ja" : "nein", "ja");
        // eine dünne Wand genau zwischen den Mitten der Zellen (Ost 50,0), ohne Lücke bis ± 30 m
        Welt d = new Welt();
        d.haeuser = new Grundrisse(List.of(new double[] {50, -30, 50, 30}));
        r = suche(d, Gangart.FUSS).suche(0.5, 0.5, 100.5, 0.5);
        soll = 2 * Math.hypot(50, 30);
        A.pruefe(r != null && r.laenge() > soll - 0.5 && frei(d, r, 0.299), "nicht über eine dünne Wand zwischen den Zellen: Länge (m)", r == null ? "kein Weg" : f("%.1f%s", r.laenge(), frei(d, r, 0.299) ? "" : ", durch die Wand"),
                f("> %.1f, frei", soll - 0.5));
        // ein Weg im Winkel über die Wiese: Ost bis 100, dann Nord bis 100
        Welt v = new Welt();
        v.belagAm = (o, n) -> (Math.abs(n) <= 1.5 && o >= -1.5 && o <= 101.5) || (Math.abs(o - 100) <= 1.5 && n >= -1.5 && n <= 101.5) ? Belag.WEG : Belag.ABSEITS;
        r = suche(v, Gangart.FUSS).suche(0, 0, 100, 100);
        A.pruefe(r != null && r.aufWegen() >= 0.95 && Math.abs(r.dauer() - 200 / 1.40) <= 0.03 * 200 / 1.40, "der Weg im Winkel schlägt die Wiese: Anteil auf Wegen, Zeit (s)",
                r == null ? "kein Weg" : f("%.0f %%, %.1f", 100 * r.aufWegen(), r.dauer()), f("≥ 95 %%; %.1f ± 3 %%", 200 / 1.40));
        Wegsuche.Weg q = suche(v, Gangart.RAD).suche(0, 0, 100, 100);
        A.pruefe(q != null && q.aufWegen() >= 0.99 && Math.abs(q.dauer() - 40) <= 1.2, "mit dem Rad über den Weg: Anteil, Zeit (s)", q == null ? "kein Weg" : f("%.0f %%, %.1f", 100 * q.aufWegen(), q.dauer()), "≥ 99 %; 40 ± 3 %");
        // ohne den Vorteil des Wegs (alles Weg) geht es schräg
        r = suche(new Welt(), Gangart.FUSS).suche(0, 0, 100, 100);
        A.pruefe(r != null && r.laenge() < 141.6, "ohne Wiese die Schräge (m)", r == null ? "kein Weg" : f("%.1f", r.laenge()), "< 141,6");
        // Graben ohne Übergang: der Weg endet am Ufer
        Welt gr = new Welt();
        gr.grabenVon = 60;
        gr.grabenBis = 62;
        long t0 = System.nanoTime();
        Wegsuche s = suche(gr, Gangart.FUSS);
        r = s.suche(0, 0, 100, 0);
        double ms = (System.nanoTime() - t0) / 1e6;
        A.pruefe(r != null && r.fehlt() > 39.5 && r.fehlt() < 41.5 && r.ost()[r.ost().length - 1] < 60, "hinter einem Graben: Der Weg endet am Ufer (fehlt m, Ende Ost m)",
                r == null ? "kein Weg: " + s.grund : f("%.1f, %.1f", r.fehlt(), r.ost()[r.ost().length - 1]), "39,5 … 41,5; < 60");
        A.info("Suche bis an den Rand des weiten Felds (Zellen, ms)", r == null ? "–" : f("%d, %.0f", r.zellen(), ms));
        // Ziel im Graben weiter als der Umkreis: kein Platz
        gr.grabenBis = 200;
        r = s.suche(0, 0, 100, 0);
        A.pruefe(r == null && "kein Platz am Ziel".equals(s.grund), "Ziel 38 m im Gesperrten", r == null ? s.grund : "Weg", "kein Platz am Ziel");
        // Abbruch
        Wegsuche ab = suche(new Welt(), Gangart.FUSS);
        ab.abbruch = true;
        r = ab.suche(0, 0, 500, 300);
        A.pruefe(r == null && "abgebrochen".equals(ab.grund), "Abbruch von außen", r == null ? ab.grund : "Weg", "abgebrochen");
        // bitgleich
        Wegsuche.Weg a1 = suche(l, Gangart.FUSS).suche(0, 20, 100, 20), a2 = suche(l, Gangart.FUSS).suche(0, 20, 100, 20);
        boolean gl = a1 != null && a2 != null && java.util.Arrays.equals(a1.ost(), a2.ost()) && java.util.Arrays.equals(a1.nord(), a2.nord()) && a1.dauer() == a2.dauer();
        A.pruefe(gl, "zwei gleiche Suchen", gl ? "bitgleich" : "verschieden", "bitgleich");
        // geführt: die Linie abgehen, Ankunft und Zeit
        Geher g = neu(l);
        g.setze(0, 20);
        double[] st = a1.strecke();
        double t = 0, fort = 0;
        int i = 0;
        while (t < 400 && Math.hypot(g.ost - 100, g.nord - 20) > 0.7) {
            while (i < st.length - 2 && st[i + 1] < fort + 1.5) i++;
            double zs = Math.min(st[st.length - 1], fort + 1.5), tt = st[i + 1] > st[i] ? Math.max(0, Math.min(1, (zs - st[i]) / (st[i + 1] - st[i]))) : 0;
            double zx = a1.ost()[i] + tt * (a1.ost()[i + 1] - a1.ost()[i]), zy = a1.nord()[i] + tt * (a1.nord()[i + 1] - a1.nord()[i]);
            g.schritt(DT, 1, 0, Math.toDegrees(Math.atan2(zx - g.ost, zy - g.nord)), false);
            fort = Math.max(fort, g.weg);
            t += DT;
        }
        A.pruefe(Math.hypot(g.ost - 100, g.nord - 20) <= 0.7 && Math.abs(t - a1.dauer()) <= 0.05 * a1.dauer(), "die Linie abgegangen: Ankunft, Zeit gegen die Schätzung (s)",
                f("%.2f m vor dem Ziel, %.1f gegen %.1f", Math.hypot(g.ost - 100, g.nord - 20), t, a1.dauer()), "≤ 0,7 m; ± 5 %");
    }

    // ------------------------------------------------------------------ 10, 11 (seit FG3)

    /** Geht in einer Welt mit dem Wind (nach Ost, m/s) nach Osten und gibt das Tempo zurück. */
    static double imWind(double windOst, double windNord, Gangart art) {
        Welt w = new Welt();
        w.windOst = windOst;
        w.windNord = windNord;
        Geher g = neu(w);
        g.gangart = art;
        return gehe(g, 20, 1, 0, 90, false);
    }

    static void wind() {
        A.teil("10 Wind, Sturm, Boden (FG3)");
        pruefe("ohne Wind (m/s)", imWind(0, 0, Gangart.FUSS), 1.40, 0.005);
        // die Tabelle aus Werkbuch 196, 2.2: Wind, zu Fuß gegen, zu Fuß mit
        double[][] t = {{5, 1.34, 1.42}, {10, 1.23, 1.51}, {15, 1.07, 1.65}};
        for (double[] z : t) {
            pruefe(f("zu Fuß gegen %.0f m/s Wind (m/s)", z[0]), imWind(-z[0], 0, Gangart.FUSS), z[1], 0.02);
            pruefe(f("zu Fuß mit %.0f m/s Wind (m/s)", z[0]), imWind(z[0], 0, Gangart.FUSS), z[2], 0.02);
        }
        // 20 und 30 m/s: die Zahl der Tabelle gilt aufrecht (Tempo.imWind); der Geher geht dort gebückt
        pruefe("aufrecht gegen 20 m/s (m/s)", Tempo.imWind(0, false, 1, -20, 75), 0.89, 0.02);
        pruefe("aufrecht mit 20 m/s (m/s)", Tempo.imWind(0, false, 1, 20, 75), 1.38, 0.02);
        pruefe("aufrecht gegen 30 m/s (m/s)", Tempo.imWind(0, false, 1, -30, 75), 0.53, 0.02);
        pruefe("aufrecht mit 30 m/s (m/s)", Tempo.imWind(0, false, 1, 30, 75), 0.81, 0.02);
        pruefe("Seitenwind 15 m/s bremst nicht (m/s)", imWind(0, 15, Gangart.FUSS), 1.40, 0.005);
        double kraft = 0.5 * Tempo.RHO * Tempo.CWA_FUSS * 16.5 * 16.5;
        A.pruefe(Math.abs(kraft - 60) <= 3, "Kraft bei 15 m/s Gegenwind und 1,5 m/s (N)", f("%.1f", kraft), "60 ± 3 (Windkanal)");
        // Rad nach Leistung
        A.pruefe(Math.abs(Tempo.leistung(5.0, 75) - 82) <= 1, "Leistung für 5,0 m/s auf ebenem Weg (W)", f("%.1f", Tempo.leistung(5.0, 75)), "82 ± 1");
        pruefe("Rad ohne Wind (m/s)", imWind(0, 0, Gangart.RAD), 5.00, 0.01);
        double[][] r = {{5, 4.03, 7.90}, {10, 2.36, 8.00}, {15, 1.41, 8.00}};
        for (double[] z : r) {
            pruefe(f("Rad gegen %.0f m/s Wind (m/s)", z[0]), imWind(-z[0], 0, Gangart.RAD), z[1], 0.02);
            pruefe(f("Rad mit %.0f m/s Wind (m/s)", z[0]), imWind(z[0], 0, Gangart.RAD), z[2], 0.02);
        }
        pruefe("Rad gegen 20 m/s, aufrecht gerechnet (m/s)", Tempo.radFahrt(0, -20, 5.0, 75), 0.89, 0.02);
        pruefe("Rad gegen 30 m/s, aufrecht gerechnet (m/s)", Tempo.radFahrt(0, -30, 5.0, 75), 0.43, 0.02);
        pruefe("Rad 5 % bergauf (m/s)", Tempo.rad(0.05), 2.70, 0.02);
        pruefe("Rad 5 % bergab (m/s)", Tempo.rad(-0.05), 8.00, 0.01);
        boolean schiebt = !Tempo.faehrt(Gangart.RAD, 0, Belag.WEG, 0, 1, 5.0, -25, 75), faehrt = Tempo.faehrt(Gangart.RAD, 0.10, Belag.WEG, 0, 1, 5.0, 0, 75);
        A.pruefe(schiebt && faehrt, "gegen 25 m/s wäre Fahren langsamer als Schieben: geschoben; 10 % bergauf wird gefahren", schiebt + ", " + faehrt, "ja, ja");
        // Sturm (F336 A): ab 20 m/s gebückt, unter 17 m/s wieder aufrecht
        Welt w = new Welt();
        Geher g = neu(w);
        w.windOst = -19;
        double v19 = gehe(g, 10, 1, 0, 90, false);
        A.pruefe(!g.gebueckt, "bei 19 m/s aufrecht", f("%s, %.2f m/s", g.gebueckt ? "gebückt" : "aufrecht", v19), "aufrecht");
        w.windOst = -21;
        double v21 = gehe(g, 10, 1, 0, 90, false), soll = 0.5 * Tempo.imWind(0, false, 1, -21, 75);
        A.pruefe(g.gebueckt && Math.abs(v21 - soll) <= 0.02 * soll, "bei 21 m/s gebückt mit halbem Tempo (m/s)", f("%s, %.3f", g.gebueckt ? "gebückt" : "aufrecht", v21), f("gebückt, %.3f ± 2 %%", soll));
        A.pruefe(Math.abs(g.augeHoehe - (1.70 - Geher.BUECKEN)) <= 0.02, "Auge gebückt (m)", f("%.3f", g.augeHoehe), f("%.2f ± 0,02", 1.70 - Geher.BUECKEN));
        w.windOst = -18;
        gehe(g, 5, 1, 0, 90, false);
        boolean noch = g.gebueckt;
        w.windOst = -16;
        gehe(g, 5, 1, 0, 90, false);
        A.pruefe(noch && !g.gebueckt && Math.abs(g.augeHoehe - 1.70) <= 0.02, "bei 18 m/s noch gebückt, bei 16 m/s aufrecht (Auge m)", f("%s, %s, %.3f", noch, !g.gebueckt, g.augeHoehe), "ja, ja, 1,70 ± 0,02");
        // im Sturm wird das Rad geschoben
        Geher rg = neu(w);
        rg.gangart = Gangart.RAD;
        w.windOst = -22;
        gehe(rg, 6, 1, 0, 90, false);
        A.pruefe(!rg.radelt && rg.gebueckt, "im Sturm wird das Rad geschoben", f("fährt %s, gebückt %s", rg.radelt, rg.gebueckt), "nein, ja");
        // der Blick schwankt im Sturm, abgeschaltet nicht
        Geher k = new Geher(w);
        k.setze(0, 0);
        double seitMax = 0, rollMax = 0;
        for (int i = 0; i < 900; i++) {
            k.schritt(DT, 0, 0, 90, false);
            seitMax = Math.max(seitMax, Math.abs(k.kopf.seit));
            rollMax = Math.max(rollMax, Math.abs(k.kopf.rollen));
        }
        A.pruefe(seitMax > 0.02 && seitMax <= Kopf.SCHWANKEN + 1e-9 && rollMax > 0.7 && rollMax <= Kopf.ROLLEN + 1e-9, "im Sturm schwankt der Blick im Stand: zur Seite (m), Rollen (Grad)",
                f("%.3f, %.2f", seitMax, rollMax), f("0,02 … %.2f; 0,7 … %.1f", Kopf.SCHWANKEN, Kopf.ROLLEN));
        k.kopf.an = false;
        k.schritt(DT, 0, 0, 90, false);
        A.pruefe(k.kopf.seit == 0 && k.kopf.rollen == 0, "Kopfbewegung aus: kein Schwanken", f("%.4f, %.4f", k.kopf.seit, k.kopf.rollen), "0, 0");
        // Boden (F331 A, F333 A)
        A.pruefe(Belag.watt(0.05) == Belag.SANDWATT && Belag.watt(0.12) == Belag.MISCHWATT && Belag.watt(0.6) == Belag.SCHLICK && Belag.watt(Double.NaN) == Belag.WATT,
                "Watt nach dem Schlickanteil 5, 12, 60 %, ohne Angabe", Belag.watt(0.05) + ", " + Belag.watt(0.12) + ", " + Belag.watt(0.6) + ", " + Belag.watt(Double.NaN), "SANDWATT, MISCHWATT, SCHLICK, WATT");
        Object[][] bo = {{Belag.SANDWATT, 0.8, 0.0}, {Belag.MISCHWATT, 0.6, 0.05}, {Belag.SCHLICK, 0.35, 0.20}, {Belag.STEIN, 0.3, 0.0}};
        for (Object[] z : bo) {
            Welt b = new Welt();
            b.belag = (Belag) z[0];
            Geher q = neu(b);
            double v = gehe(q, 10, 1, 0, 90, false);
            A.pruefe(Math.abs(v - 1.40 * (double) z[1]) <= 0.01 * 1.40 * (double) z[1] && Math.abs(q.augeHoehe - (1.70 - (double) z[2])) <= 0.02, z[0] + ": Tempo (m/s), Auge (m)",
                    f("%.3f, %.3f", v, q.augeHoehe), f("%.3f ± 1 %%, %.2f ± 0,02", 1.40 * (double) z[1], 1.70 - (double) z[2]));
        }
    }

    static void wegsucheWeit() {
        A.teil("11 Wegsuche weit und fein (FG3)");
        // offenes Sandwatt, 4 km
        Welt w = new Welt();
        w.belag = Belag.SANDWATT;
        Wegsuche ws = suche(w, Gangart.FUSS);
        Wegsuche.Weg r = ws.suche(0, 0, 3900, 900);
        double luft = Math.hypot(3900, 900);
        A.pruefe(r != null && ws.grob == 1 && Math.abs(r.laenge() - luft) <= 0.001 * luft, "4 km über offenes Watt: grobes Gitter, Länge (m)",
                r == null ? "kein Weg" : f("grob %d, %.1f", ws.grob, r.laenge()), f("grob 1, %.1f ± 0,1 %%", luft));
        A.pruefe(r != null && Math.abs(r.dauer() - luft / (1.40 * 0.8)) <= 0.01 * luft / (1.40 * 0.8), "… Gehzeit auf Sandwatt (s)", r == null ? "–" : f("%.0f", r.dauer()), f("%.0f ± 1 %%", luft / 1.12));
        A.befund(r == null ? "kein Weg" : f("4 km über offenes Watt (Zellen, ms): %d, %.0f", r.zellen(), r.ms()));
        // quer eine Lahnung von 600 m: um ihr Ende, nie näher als 0,30 m
        Welt l = new Welt();
        l.belag = Belag.SANDWATT;
        l.haeuser = new Grundrisse(List.of(new double[] {1500.3, -400, 1500.3, 200.4}));
        ws = suche(l, Gangart.FUSS);
        r = ws.suche(0, 0, 3000, 0);
        double um = Math.hypot(1500.3, 200.7) * 2;
        A.pruefe(r != null && ws.grob == 1 && frei(l, r, 0.299) && r.laenge() >= um - 1 && r.laenge() <= um * 1.01, "um das Ende einer Lahnung: Länge (m), Abstand gehalten",
                r == null ? "kein Weg" : f("grob %d, %.1f, %s", ws.grob, r.laenge(), frei(l, r, 0.299)), f("grob 1, %.1f … %.1f, ja", um - 1, um * 1.01));
        // das Land im Watt bleibt genau: beide Enden an Land, kein grobes Gitter
        Welt la = new Welt();
        ws = suche(la, Gangart.FUSS);
        r = ws.suche(0, 0, 900, 0);
        A.pruefe(r != null && ws.grob == 0, "an Land ohne das grobe Gitter", r == null ? "kein Weg" : "grob " + ws.grob, "grob 0");
        // ein Steg von 0,9 m Breite: Land für Ost ≤ 0, Steg bis Ost 30, dahinter eine Plattform von 4 × 4 m
        Welt st = new Welt();
        st.flaeche = (o, n) -> o <= 0 || (o > 0 && o <= 30 && Math.abs(n) <= 0.45) || (o > 30 && o <= 34 && Math.abs(n) <= 2);
        ws = suche(st, Gangart.FUSS);
        r = ws.suche(-20, 5, 32, 0);
        // die Linie wird beim Begradigen alle 0,125 m getastet: dazwischen darf der Kreis dem Rand um 2 cm näher kommen
        A.pruefe(r != null && r.fehlt() < 0.5 && ws.fein >= 1 && frei(st, r, 0.28), "über einen Steg von 0,9 m auf die Plattform (m fehlen, feines Gitter, Kreis 0,28 m frei)",
                r == null ? "kein Weg: " + ws.grund : f("%.1f, fein %d, frei %s, %.1f m", r.fehlt(), ws.fein, frei(st, r, 0.28), r.laenge()), "0, fein ≥ 1, frei");
        ws = suche(st, Gangart.FUSS);
        r = ws.suche(32, 0, -20, 5);
        A.pruefe(r != null && r.fehlt() < 0.5 && ws.fein >= 1 && frei(st, r, 0.28), "… und zurück an Land", r == null ? "kein Weg: " + ws.grund : f("%.1f, fein %d, %.1f m", r.fehlt(), ws.fein, r.laenge()), "0, fein ≥ 1, frei");
    }

    static void bitgleich() {
        A.teil("Gleicher Lauf, Kosten");
        double[] a = lauf(), b = lauf();
        A.pruefe(java.util.Arrays.equals(a, b), "zwei gleiche Läufe", java.util.Arrays.equals(a, b) ? "bitgleich" : "verschieden", "bitgleich");
        Welt w = new Welt();
        w.steigungOst = 0.02;
        Geher g = neu(w);
        for (int i = 0; i < 20000; i++) g.schritt(DT, 1, 0.3, i % 360, false);
        long t = System.nanoTime();
        int n = 200000;
        for (int i = 0; i < n; i++) g.schritt(DT, 1, 0.3, i % 360, false);
        A.info("Kosten je Schritt in der Welt aus Formeln (µs)", f("%.2f", (System.nanoTime() - t) / 1e3 / n));
    }

    static double[] lauf() {
        Welt w = new Welt();
        w.steigungOst = 0.03;
        w.haeuser = new Grundrisse(List.of(new double[] {8, -3, 8, 3, 8, 3, 12, 3, 12, 3, 12, -3, 12, -3, 8, -3}));
        Geher g = neu(w);
        g.kopf.an = true;
        Random r = new Random(3);
        double blick = 90;
        for (int i = 0; i < 3000; i++) {
            if (i % 100 == 0) blick = 360 * r.nextDouble();
            g.schritt(DT, 1, 0, blick, false);
        }
        return new double[] {g.ost, g.nord, g.augeHoehe, g.weg, g.kopf.phase};
    }
}
