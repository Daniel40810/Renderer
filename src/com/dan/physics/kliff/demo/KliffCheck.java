package com.dan.physics.kliff.demo;

import com.dan.physics.kliff.bruch.Fracture;
import com.dan.physics.kliff.Aufnahme;
import com.dan.physics.kliff.Auflauf;
import com.dan.physics.kliff.Kante;
import com.dan.physics.kliff.Kliffabbruch;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Prüfung von {@code physics.kliff} ohne Fenster und ohne Gebiet (seit Sylt 2 U8a): ein Kliff aus Zahlen (200 m, Wand
 * 20 m, Strand 1:30), eine Sturmflut aus Zahlen. Endet mit „Alles in Ordnung.“ oder der Zahl der Verstöße.
 * <pre>java -cp dist\Renderer.jar com.dan.physics.kliff.demo.KliffCheck [--schnell]</pre>
 */
public final class KliffCheck {
    static int verstoesse, pruefungen;

    static void pruefe(boolean ok, String was, String ist, String soll) {
        pruefungen++;
        if (!ok) verstoesse++;
        System.out.printf(Locale.GERMAN, "  %-6s %s: %s  [%s]%n", ok ? "ok" : "FEHLT", was, ist, soll);
    }

    /** Kante aus Zahlen: N 6 089 000 bis 6 089 199, Fuß bei O 456 500 auf +3 m, Kante 30 m landwärts auf +23 m. */
    static Kante kante() {
        List<double[]> rows = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            double nord = 6_089_000.5 + i, w = 20 + 2 * Math.sin(i / 17.0);
            rows.add(new double[]{nord, 456_500, 3, 456_530, 3 + w, w});
        }
        return new Kante(rows);
    }

    /** Gelände dazu im örtlichen Raum: Strand 1:30 seewärts des Fußes, Wand bis zur Kante, dahinter eben. */
    static Kliffabbruch.Hoehe gelaende(Kante k) {
        return (x, z) -> {
            int r = k.rowNear(z, 1e9);
            double xf = k.fussX(r), xk = k.kanteX(r), hf = k.hFuss[r], hk = k.hKante[r];
            if (x <= xf) return hf - (xf - x) / 30;
            if (x >= xk) return hk;
            double s = (x - xf) / (xk - xf);
            return hf + (hk - hf) * (s * s * (3 - 2 * s));
        };
    }

    public static void main(String[] a) {
        boolean schnell = Arrays.asList(a).contains("--schnell");
        long t0 = System.nanoTime();
        System.out.println("KliffCheck – physics.kliff " + Kliffabbruch.VERSION);
        Kante k = kante();
        Kliffabbruch.Hoehe h = gelaende(k);
        System.out.println("  " + k.beschreibung());

        // 1. Auflauf nach Stockdon
        double r2 = Auflauf.r2(4, 10, 0.033), r2steil = Auflauf.r2(4, 10, 0.1);
        pruefe(r2 > 0.8 && r2 < 4, "Auflauf R2 % bei Hs 4 m, Tp 10 s, Strand 1:30 (dissipativ)", String.format(Locale.GERMAN, "%.2f m", r2), "0,8 bis 4 m [G]");
        pruefe(r2steil > r2, "steiler Strand (1:10), größerer Auflauf", String.format(Locale.GERMAN, "%.2f m", r2steil), "> " + String.format(Locale.GERMAN, "%.2f", r2));
        double beta = Auflauf.neigung(h, k.fussX(100), k.z(100), k.hFuss[100]);
        pruefe(Math.abs(beta - 1 / 30.0) < 0.003, "Neigung des Strands aus dem Gelände", String.format(Locale.GERMAN, "%.4f", beta), "1/30");

        // 2. ruhige See: keine Kehle
        Kliffabbruch ruhig = new Kliffabbruch(h, k);
        double[] r2null = new double[k.n];
        for (int i = 0; i < 40; i++) ruhig.schritt(i * 900, 0.25, 1.0, r2null);
        pruefe(ruhig.tiefsteKehle() == 0 && ruhig.gerechnet == 0, "Pegel +1 m ohne Auflauf: keine Kehle, kein Stück", ruhig.tiefsteKehle() + " m, " + ruhig.gerechnet, "0");

        // 3. Sturmflut: Pegel +3,2 m, Auflauf 1,6 m
        Kliffabbruch kl = new Kliffabbruch(h, k);
        kl.qualitaet = schnell ? Fracture.Quality.LOW : Fracture.Quality.MEDIUM;
        kl.aufnahme = new Aufnahme();
        double[] r2s = new double[k.n];
        Arrays.fill(r2s, 1.6);
        Kliffabbruch.Ergebnis erst = null;
        double tKehle = Double.NaN;
        for (int i = 0; i < 48 && erst == null; i++) {
            Kliffabbruch.Ergebnis e = kl.schritt(i * 900.0, 0.25, 3.2, r2s);
            if (Double.isNaN(tKehle) && kl.tiefsteKehle() > 0) tKehle = i * 0.25;
            if (e != null) { erst = e; System.out.println("  " + kl.meldung); }
        }
        pruefe(!Double.isNaN(tKehle), "Kehle wächst, sobald der Auflauf den Fuß erreicht", "nach " + tKehle + " h", "sofort");
        pruefe(erst != null, "ein Stück wird gerechnet, wenn die Kehle kritisch wird", erst == null ? "keins" : String.format(Locale.GERMAN, "Stück %d bei %.1f h, Kehle %.2f m, L_c %.2f m", erst.nummer(), erst.t() / 3600, erst.kehle(), erst.lc()),
                ">= " + Kliffabbruch.AUSLOESEN + " L_c");
        if (erst != null) {
            pruefe(erst.gebrochen(), "das Stück bricht", String.format(Locale.GERMAN, "%.0f m³ in %d Stücken, %.1f s", erst.volumen(), erst.stuecke(), erst.dauer()), "bricht [G]");
            double f = kl.bilanzFehler();
            double[] b = kl.bilanz();
            pruefe(f <= 0.01, "Bilanz: Kliff vorher = steht + Blöcke + zerfallen + ausgespült",
                    String.format(Locale.GERMAN, "%.1f = %.1f + %.1f + %.1f + %.1f (Fehler %.2e)", b[0], b[1], b[2], b[3], b[4], f), "<= 1 %");
            double locker = (b[2] + b[3]) * Kliffabbruch.lehm().bulking;
            pruefe(Math.abs(kl.vKegel - locker) <= 0.02 * Math.max(1, locker), "Kegel = (Blöcke + zerfallen) · Auflockerung (im Raster)",
                    String.format(Locale.GERMAN, "%.1f gegen %.1f m³", kl.vKegel, locker), "± 2 %");
            double[] vw = kl.weg.volumen();
            pruefe(Math.abs(-vw[1] - kl.vAbgesenkt) <= 1e-3 * Math.max(1, kl.vAbgesenkt), "Gelände abgesenkt = was vom Kliff fehlt (Raster)",
                    String.format(Locale.GERMAN, "%.1f gegen %.1f m³", -vw[1], kl.vAbgesenkt), "gleich");
            Aufnahme.Abbruch ab = kl.aufnahme.abbrueche.get(0);
            int bilder = kl.aufnahme.bilder();
            pruefe(!ab.stuecke.isEmpty() && bilder > 0, "Aufnahme: Stücke mit Netz und Schlüsselbildern",
                    String.format(Locale.GERMAN, "%d Stücke, %d Bilder, Dauer %.1f s", ab.stuecke.size(), bilder, ab.dauer), "> 0");
            // die Sturmflut weiter, 12 h: mehr Stücke, die Kante weicht zurück, die Flut trägt Kegel ab
            for (int i = 0; i < 48; i++) kl.schritt(1e5 + i * 900.0, 0.25, 3.2, r2s);
            double rueck = 0;
            for (Kliffabbruch.Ergebnis e : kl.ergebnisse) rueck = Math.max(rueck, e.rueckgang());
            pruefe(kl.abbrueche >= 2 && rueck > 0.5, "über 12 h: mehrere Abbrüche, die Kante weicht zurück",
                    String.format(Locale.GERMAN, "%d Abbrüche von %d Stücken, Kante bis %.1f m zurück", kl.abbrueche, kl.gerechnet, rueck), ">= 2, > 0,5 m");
            pruefe(kl.vAbtrag > 0 && kl.vAbtrag <= kl.vKegel + 1e-6, "die Flut trägt Kegel ab, nie mehr als aufgeschüttet",
                    String.format(Locale.GERMAN, "%.1f von %.1f m³", kl.vAbtrag, kl.vKegel), "0 < Abtrag <= Kegel");
            double kv = kl.aenderung.volumen()[0] + kl.aenderung.volumen()[1] - kl.weg.volumen()[1];
            pruefe(Math.abs(kv - (kl.vKegel - kl.vAbtrag)) <= 0.01 * Math.max(1, kl.vKegel), "Raster: Kegel im Gelände = aufgeschüttet − abgetragen",
                    String.format(Locale.GERMAN, "%.1f gegen %.1f m³", kv, kl.vKegel - kl.vAbtrag), "± 1 %");
            pruefe(kl.bilanzFehler() <= 0.01, "Bilanz über alle Stücke", String.format(Locale.GERMAN, "%.2e", kl.bilanzFehler()), "<= 1 %");
        }
        System.out.println("  " + kl.beschreibung());
        System.out.printf(Locale.GERMAN, "%d Prüfungen in %.1f s. %s%n", pruefungen, (System.nanoTime() - t0) / 1e9,
                verstoesse == 0 ? "Alles in Ordnung." : verstoesse + " Verstöße.");
        System.exit(verstoesse == 0 ? 0 : 1);
    }
}
