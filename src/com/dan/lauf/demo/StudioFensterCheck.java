package com.dan.lauf.demo;

import com.dan.core.pruef.Attest;
import com.dan.core.raum.Blick;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Studiofenster;
import com.dan.lauf.Szenen;
import com.dan.lauf.Wellenstudio;
import com.dan.physics.boussinesq.gpu.Loeser;
import com.dan.render.wellenstudio.Ort;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.dan.core.pruef.Attest.f;

/**
 * Wellenstudio WH1–WH3 (Werkbuch Wellenstudio 12): das Fenster des Wellenstudios in der Anwendung ({@link Studiofenster}),
 * ohne Fenster wie die Bildschleife: je Ort die Ansicht in Hoch wie {@link SeegangAbnahme} eingerichtet (Fläche des
 * Seegangs steht, 40 s Vorlauf), dann {@link #MESS} Bilder ohne Studio, dann das Studio an (weit), {@link #LAUF_WEIT} s
 * Echtzeit zu 30 Bildern je s, Standbilder, Kosten; danach fein ({@link #LAUF_FEIN} s), Standbilder, Kosten.
 * <p>
 * Prüfsteine (höchstens drei, Werkbuch Wellenstudio 11, WH3): (1) das Fenster steht und in unter {@link #BRECHEN_S} s bricht die
 * erste Welle darin; (2) der Löser bleibt endlich (kein NaN); (3) Bildrate gemessen (nur gemessen, keine Grenze). Den Rand
 * beurteilt Daniel im Bild; seit WH1d misst die Prüfung dazu den Sprung der Farbe über den Rand (ΔE, {@link #randSprung}).
 * <p>
 * Aufruf: {@code java … com.dan.lauf.demo.StudioFensterCheck --szenen <Hooge.szenen> --aus <Ordner der Bilder> [--nur 1,2,3]}.
 */
public final class StudioFensterCheck {
    static final Attest A = new Attest("Wellenstudio in der Anwendung (WH1–WH3)", "Werkbuch Wellenstudio 12");
    /** Fälle: Szenario, Ansicht, Zeit (UTC), Kurzname. */
    static final String[][] FAELLE = {
            {"seegang", "brandung", "2026-10-25T12:30:00Z", "japsand"},
            {"xaver", "westspitze", "2013-12-05T13:30:00Z", "westspitze"},
            {"xaver", "landunter_hanswarft", "2013-12-05T13:30:00Z", "hanswarft"},
            // seit WH4 (WSF36 A): der Rand des Japsands, wo der Seegang bricht; fehlt die Ansicht in den Szenen, sucht die
            // Prüfung sie von der Ansicht „brandung“ aus (japsandRand) und schreibt sie als Vorschlag ins Attest
            {"seegang", "japsand_rand", "2026-10-25T12:30:00Z", "japsandrand"}};
    static final double LAUF_WEIT = 45, LAUF_FEIN = 30, BRECHEN_S = 30, DT = 1.0 / 30;
    static final int MESS = 60;
    /** Standbilder nach so vielen Sekunden Echtzeit mit Studio (weit) [G]. */
    static final double[] STAND = {20, 45};
    static Path aus = Path.of("docs", "status", "wellenstudio");

    public static void main(String[] args) {
        File szenen = null;
        int breite = 1920, hoehe = 1080;
        String nur = "1,2,3,4";
        for (int i = 0; i < args.length; i++)
            switch (args[i]) {
                case "--szenen" -> szenen = new File(args[++i]);
                case "--aus" -> aus = Path.of(args[++i]);
                case "--nur" -> nur = args[++i];
                case "--groesse" -> { String[] g = args[++i].split("x"); breite = Integer.parseInt(g[0]); hoehe = Integer.parseInt(g[1]); }
                default -> { }
            }
        System.out.println("StudioFensterCheck – das Wellenstudio in der Anwendung (Werkbuch Wellenstudio 12); Bilder nach " + aus.toAbsolutePath());
        long t0 = System.nanoTime();
        try {
            if (szenen == null) throw new IllegalArgumentException("--szenen fehlt");
            Files.createDirectories(aus);
            Szenen sz = Szenen.lies(szenen);
            Buehne b = Buehne.ohneFenster(sz.gebiet(), breite, hoehe);
            A.info("Gerät", b.geraet().name + f(", %d × %d", breite, hoehe));
            try {
                String offen = null;
                for (int k = 0; k < FAELLE.length; k++) {
                    if (!nur.contains(String.valueOf(k + 1))) continue;
                    String[] fa = FAELLE[k];
                    A.teil(fa[3] + ": " + fa[0] + ", " + fa[1] + ", " + fa[2]);
                    if (!fa[0].equals(offen)) {
                        b.studio().an = false;
                        SchwimmerCheck.pegel(b, sz);
                        b.oeffne(SchaumCheck.szenario(sz, fa[0]));
                        b.wasserbild().seegang = true;
                        offen = fa[0];
                    }
                    fall(b, sz, fa, breite, hoehe);
                }
            } finally {
                b.close();
            }
        } catch (Throwable e) {
            A.fehler(e);
        }
        A.info("Dauer der Prüfung", f("%.1f s", (System.nanoTime() - t0) * 1e-9));
        Path pa = A.schreibe(aus.resolve("WH_Attest.md"), "Wellenstudio in der Anwendung (WH1–WH3)");
        if (pa != null) System.out.println("\nAttest: " + pa.toAbsolutePath());
        System.out.println();
        System.out.println(A.pruefsteine() + " Prüfsteine. " + A.urteil());
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    static void fall(Buehne b, Szenen sz, String[] fa, int breite, int hoehe) throws Exception {
        Ansicht an = sz.ansicht(fa[1]);
        if (an == null && fa[1].equals(JAPSAND_RAND)) an = japsandRand(b, sz, fa);
        if (an == null) {
            A.pruefe(false, "Ansicht", "keine Ansicht " + fa[1], "vorhanden");
            return;
        }
        SeegangAbnahme.Fall c = SeegangAbnahme.einrichten(b, an, fa, breite, hoehe, A);
        Blick bl = c.bl0;
        // ---- ohne Studio
        Messung ohne = messe(b, c, false);
        speichere(b, bl, c.zt[0], fa[3] + "_0_ohne.png", "ohne Studio");
        A.info("Kosten ohne Studio", ohne.text());
        // ---- weit
        Studiofenster sf = b.studio();
        sf.groesse = Studiofenster.Groesse.WEIT;
        sf.eigeneWerte = false;
        sf.an = true;
        long n0 = System.nanoTime();
        double tStart = c.zt[0], gesetztNach = Double.NaN, brichtNach = Double.NaN;
        int si = 0;
        boolean endlich = true, profilFrueh = false;
        int bilder = (int) Math.round(LAUF_WEIT / DT);
        for (int i = 0; i < bilder; i++) {
            schritt(b, c);
            double tm = c.zt[0] - tStart;
            if (Double.isNaN(gesetztNach) && sf.aktiv()) gesetztNach = (System.nanoTime() - n0) / 1e9;
            if (sf.aktiv() && Double.isNaN(brichtNach) && i % 30 == 0 && brechend(sf) > 0) brichtNach = tm;
            if (sf.aktiv() && !profilFrueh && tm >= 5) {                       // seit WH4: füllt der Anfang das Fenster?
                profilFrueh = true;
                A.info("Wellenhöhe im Fenster (weit, nach 5 s)", hsProfil(sf));
            }
            if (si < STAND.length && tm >= STAND[si] - 1e-6) {
                BufferedImage im = speichere(b, bl, c.zt[0] - DT, f("%s_1_weit_%02.0f.png", fa[3], STAND[si]), f("weit nach %.0f s", STAND[si]));
                if (si == STAND.length - 1) A.info("Rand im Bild (weit, Blick der Ansicht)", randSprung(im, bl, sf));
                si++;
            }
        }
        A.info("Fenster (weit)", sf.bericht);
        A.info("Lage (weit)", lage(sf));
        A.pruefe(sf.aktiv() && !Double.isNaN(brichtNach) && brichtNach < BRECHEN_S, "Fenster steht, erste brechende Welle (Prüfstein 1)",
                sf.aktiv() ? f("gesetzt nach %.1f s Uhr; bricht %s", gesetztNach, Double.isNaN(brichtNach) ? "nicht" : f("nach %.0f s Echtzeit (Anteil brechend jetzt %.2f %%)", brichtNach, 100 * brechend(sf)))
                        : "kein Fenster: " + sf.bericht, f("< %.0f s", BRECHEN_S));
        endlich &= endlich(sf);
        if (sf.aktiv()) {
            Messung weit = messe(b, c, true);
            A.info("Kosten mit Studio (weit)", weit.text() + f("; mehr gegen ohne: %+.1f ms je Bild (Bild %+.1f ms, Löser %.1f ms)", weit.karte + weit.loeser - ohne.karte, weit.karte - ohne.karte, weit.loeser));
            Blick nah = nah(sf, breite, hoehe);
            if (nah != null) A.info("Rand im Bild (weit, nah)", randSprung(speichere(b, nah, c.zt[0] - DT, fa[3] + "_2_weit_nah.png", "weit, am Ufer im Fenster"), nah, sf));
            Blick hoch = ueberblick(sf, breite, hoehe);
            if (hoch != null) {
                A.info("Rand im Bild (weit, oben)", randSprung(speichere(b, hoch, c.zt[0] - DT, fa[3] + "_3_weit_oben.png", "weit, von oben auf das Fenster"), hoch, sf));
                // seit WH4c: dasselbe ohne die Auflage des Studios (Schaum, Walze, Lippe) – nur die Fläche des Lösers in der Optik
                // der Anwendung; zeigt, ob die geraden Linien von oben (B54) im Schaum liegen oder in der Fläche
                Wellenstudio ws = sf.studio();
                if (ws != null) {
                    ws.bild.wasserAn = false;
                    try {
                        speichere(b, hoch, c.zt[0] - DT, fa[3] + "_3b_weit_oben_ohne_auflage.png", "weit, von oben, ohne die Auflage des Studios");
                    } finally {
                        ws.bild.wasserAn = true;
                    }
                }
            }
            A.info("Schaum im Fenster (weit)", schaumText(sf));
            A.info("Wellenhöhe im Fenster (weit, nach 47 s, B49)", hsProfil(sf));
        }
        // ---- fein
        sf.groesse = Studiofenster.Groesse.FEIN;
        sf.neuSetzen = true;
        bilder = (int) Math.round(LAUF_FEIN / DT);
        for (int i = 0; i < bilder; i++) schritt(b, c);
        A.info("Fenster (fein)", sf.bericht);
        endlich &= endlich(sf);
        if (sf.aktiv()) {
            speichere(b, bl, c.zt[0] - DT, fa[3] + "_4_fein.png", f("fein nach %.0f s", LAUF_FEIN));
            Blick nah = nah(sf, breite, hoehe);
            if (nah != null) A.info("Rand im Bild (fein, nah)", randSprung(speichere(b, nah, c.zt[0] - DT, fa[3] + "_5_fein_nah.png", "fein, am Ufer im Fenster"), nah, sf));
            Messung fein = messe(b, c, true);
            A.info("Kosten mit Studio (fein)", fein.text() + f("; mehr gegen ohne: %+.1f ms je Bild (Bild %+.1f ms, Löser %.1f ms)", fein.karte + fein.loeser - ohne.karte, fein.karte - ohne.karte, fein.loeser));
            A.info("Anteil brechend (fein)", f("%.2f %% (davon nach der Tiefe im Löser %.2f %%)", 100 * brechend(sf), 100 * brechend(sf, false)));
            A.info("Schaum im Fenster (fein)", schaumText(sf));
        }
        A.pruefe(endlich, "Löser endlich (Prüfstein 2)", endlich ? "ja" : "NaN oder unendlich im Wasserspiegel", "ja");
        A.pruefe(true, "Bildrate gemessen (Prüfstein 3, nur gemessen)", "siehe Kosten", "gemessen");
        sf.an = false;
        schritt(b, c);                                                             // nimmt die Ablage weg
    }

    /** Seit WH4: Schlüssel der Ansicht am Rand des Japsands; ihre Grundlage; Schritt (m) und Weite (m) der Suche [G]. */
    static final String JAPSAND_RAND = "japsand_rand", RAND_GRUNDLAGE = "brandung";
    static final double RAND_SCHRITT = 20, RAND_WEITE = 4000, RAND_ABSTAND = 150;

    /**
     * Seit WH4 (Werkbuch Wellenstudio 13, WSF36 A): die Ansicht am Rand des Japsands aus dem Abfall von Hs in den Netzen des
     * Seegangs. Von der Ansicht {@link #RAND_GRUNDLAGE} aus in ihre Blickrichtung (seewärts) je {@link #RAND_SCHRITT} m bis
     * {@link #RAND_WEITE} m Hs; die Mitte des Abfalls ist die erste Stelle mit Hs über der Hälfte zwischen Hs am Auge und dem
     * Größten. Das Auge steht {@link #RAND_ABSTAND} m landwärts davon, Höhe, Richtung, Neigung und Bildwinkel wie die Grundlage.
     * null ohne Abfall (das Größte weniger als 30 % über Hs am Auge).
     */
    static Ansicht japsandRand(Buehne b, Szenen sz, String[] fa) throws Exception {
        Ansicht g = sz.ansicht(RAND_GRUNDLAGE);
        if (g == null) return null;
        double t0 = (java.time.Instant.parse(fa[2]).toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
        Blick bb = new Blick();
        g.setze(bb, b.gelaende, b.utm(), b.uhr().bei(t0));
        bb.groesse(320, 180);
        b.standbild(bb, t0);                                                       // stellt die Szene auf die Zeit
        double r = Math.toRadians(g.richtung), dO = Math.sin(r), dN = Math.cos(r);
        int n = (int) (RAND_WEITE / RAND_SCHRITT);
        double[] hs = new double[n + 1];
        double h0 = Double.NaN, hMax = 0;
        int kMax = -1;
        StringBuilder profil = new StringBuilder();
        for (int k = 0; k <= n; k++) {
            double[] w = b.wasserUndSeegang(g.ost + k * RAND_SCHRITT * dO, g.nord + k * RAND_SCHRITT * dN);
            hs[k] = Double.isNaN(w[0]) ? Double.NaN : w[1];
            if (Double.isNaN(h0) && !Double.isNaN(hs[k])) h0 = hs[k];
            if (!Double.isNaN(hs[k]) && hs[k] > hMax) {
                hMax = hs[k];
                kMax = k;
            }
            if (k % 10 == 0) profil.append(f("%s%.0f m %s", profil.length() > 0 ? ", " : "", k * RAND_SCHRITT, Double.isNaN(hs[k]) ? "trocken" : f("%.2f", hs[k])));
        }
        A.info("Rand des Japsands: Hs seewärts von „" + RAND_GRUNDLAGE + "“ (" + f("%.0f°", g.richtung) + ")", profil.toString());
        if (Double.isNaN(h0) || hMax < 1.3 * h0) {
            A.info("Rand des Japsands", f("kein Abfall von Hs gefunden (am Auge %.2f m, größtes %.2f m)", h0, hMax));
            return null;
        }
        double mitte = h0 + 0.5 * (hMax - h0);
        int km = kMax;
        for (int k = 0; k <= kMax; k++) if (!Double.isNaN(hs[k]) && hs[k] >= mitte) { km = k; break; }
        double d = Math.max(0, km * RAND_SCHRITT - RAND_ABSTAND);
        double ost = Math.round(g.ost + d * dO), nord = Math.round(g.nord + d * dN);
        Ansicht a = new Ansicht(JAPSAND_RAND, "Rand des Japsands", ost, nord, g.hoehe, g.ueberBoden, g.richtung, g.neigung, g.bildwinkel);
        A.info("Rand des Japsands", f("Hs am Auge der Grundlage %.2f m, größtes %.2f m nach %.0f m, Mitte des Abfalls (%.2f m) nach %.0f m; Auge %.0f m davor bei (%.0f, %.0f)",
                h0, hMax, kMax * RAND_SCHRITT, mitte, km * RAND_SCHRITT, RAND_ABSTAND, ost, nord));
        A.info("Rand des Japsands: Vorschlag für Hooge.szenen", f("ansicht.%s.name = Rand des Japsands | ansicht.%s.ort = %.0f %.0f | ansicht.%s.hoehe = %s | ansicht.%s.richtung = %.0f | ansicht.%s.neigung = %.0f | ansicht.%s.bildwinkel = %.0f",
                JAPSAND_RAND, JAPSAND_RAND, ost, nord, JAPSAND_RAND, f("%.0f %s", g.hoehe, g.ueberBoden ? "boden" : "nhn"), JAPSAND_RAND, g.richtung, JAPSAND_RAND, g.neigung, JAPSAND_RAND, g.bildwinkel));
        return a;
    }

    /** Ein Bild wie die Anwendung: Studio (setzen, Lage, Schritte), dann der Wart der Fläche und das Bild. */
    static Buehne.Bildzeiten schritt(Buehne b, SeegangAbnahme.Fall c) {
        b.studioSchritt(c.bl0, c.zt[0], DT);
        return c.bild(b);
    }

    record Messung(double wand, double karte, double loeser, double schritte) {
        String text() {
            return f("%.1f ms je Bild auf der Karte (Mittel von %d Bildern, %.1f Bilder/s), Uhr %.1f ms; Löser allein %.1f ms je Bild bei %.1f Schritten", karte, MESS, 1000 / Math.max(1e-3, karte), wand, loeser, schritte);
        }
    }

    /** {@link #MESS} Bilder: Mittel der Zeit auf der Karte (Summe der Durchgänge), der Uhr und der Schritte des Lösers. */
    static Messung messe(Buehne b, SeegangAbnahme.Fall c, boolean studio) {
        double ka = 0, wa = 0, lo = 0, sch = 0;
        for (int i = 0; i < MESS; i++) {
            double l = studio ? b.studioSchritt(c.bl0, c.zt[0], DT) : 0;
            Buehne.Bildzeiten z = c.bild(b);
            ka += z.karte()[0];
            wa += z.wand()[0];
            lo += l;
            if (studio) sch += b.studio().schritteJeBild;
        }
        return new Messung(wa / MESS, ka / MESS, lo / MESS, sch / MESS);
    }

    /**
     * Anteil der Zellen, in denen gerade eine Welle bricht: der Löser nach der Tiefe (B.w &gt; 0,3) oder seit WH1b eine
     * Schaumkrone aus dem Wind (frischer Schaum B.x &gt; 0,5), aus dem Feld des letzten Schritts.
     */
    static double brechend(Studiofenster sf) { return brechend(sf, true); }

    static double brechend(Studiofenster sf, boolean mitKronen) {
        Wellenstudio s = sf.studio();
        if (s == null) return 0;
        s.g.ruhe();
        float[] bf = s.feld.schaum();
        int n = bf.length / 4, br = 0;
        for (int i = 0; i < n; i++) if (bf[4 * i + 3] > 0.3f || mitKronen && bf[4 * i] > 0.5f) br++;
        return (double) br / n;
    }

    /**
     * Seit WH4c (WSF38 A): Schaum in den nassen Zellen – Anteil mit frischem Schaum über 0,3, mit altem über 0,1 und über 0,3,
     * und das Mittel des alten. Streifen alten Schaums hinter den Schaumkronen heben die Anteile des alten.
     */
    static String schaumText(Studiofenster sf) {
        Wellenstudio s = sf.studio();
        if (s == null) return "kein Fenster";
        s.g.ruhe();
        float[] bf = s.feld.schaum();
        int n = bf.length / 4, nass = 0, fr = 0, a1 = 0, a3 = 0;
        double summe = 0;
        for (int i = 0; i < n; i++) {
            if (bf[4 * i + 2] < 1f) continue;                                    // seit WH4: im Wasser ist die Nässe 1 … 2
            nass++;
            if (bf[4 * i] > 0.3f) fr++;
            if (bf[4 * i + 1] > 0.1f) a1++;
            if (bf[4 * i + 1] > 0.3f) a3++;
            summe += bf[4 * i + 1];
        }
        if (nass == 0) return "keine nassen Zellen";
        return f("frisch über 0,3: %.1f %%; alt über 0,1: %.1f %%, über 0,3: %.1f %%; alt im Mittel %.3f (%d nasse Zellen)",
                100.0 * fr / nass, 100.0 * a1 / nass, 100.0 * a3 / nass, summe / nass, nass);
    }

    /**
     * Seit WH4 (B49): Hs je Abstand vom seeseitigen Rand, aus einem Augenblick: je Streifen von 32 m quer über alle Zellen mit
     * mehr als 0,3 m Wasser die Streuung σ des Spiegels um sein Mittel, Hs ≈ 4 σ [G]. Ein Augenblick streut; für den Verlauf reicht es.
     */
    static String hsProfil(Studiofenster sf) {
        Wellenstudio s = sf.studio();
        if (s == null) return "kein Fenster";
        s.g.ruhe();
        float[] w = s.loeser.feld(Loeser.F_W), z = s.loeser.feld(Loeser.F_Z);
        Ort o = s.ort;
        int streifen = Math.max(1, (int) Math.round(32 / o.dx));
        StringBuilder t = new StringBuilder();
        for (int i0 = 0; i0 < o.nx; i0 += streifen) {
            double su = 0, sq = 0;
            int n = 0;
            for (int j = 0; j < o.ny; j++)
                for (int i = i0; i < Math.min(o.nx, i0 + streifen); i++) {
                    int c = j * o.nx + i;
                    if (w[c] - z[c] < 0.3) continue;
                    su += w[c];
                    sq += (double) w[c] * w[c];
                    n++;
                }
            if (t.length() > 0) t.append(", ");
            if (n < 50) {
                t.append(f("%.0f m trocken", (i0 + 0.5 * streifen) * o.dx));
                continue;
            }
            double m = su / n, sig = Math.sqrt(Math.max(0, sq / n - m * m));
            t.append(f("%.0f m %.2f", (i0 + 0.5 * streifen) * o.dx, 4 * sig));
        }
        return "Hs (m) je Abstand vom seeseitigen Rand: " + t;
    }

    static boolean endlich(Studiofenster sf) {
        Wellenstudio s = sf.studio();
        if (s == null) return true;
        s.g.ruhe();
        float[] w = s.loeser.feld(Loeser.F_W);
        for (float v : w) if (!Float.isFinite(v)) return false;
        return true;
    }

    static String lage(Studiofenster sf) {
        double[] l = sf.imLoeser, s = sf.szenario;
        StringBuilder t = new StringBuilder();
        if (s != null) t.append(f("Szenario am Rand: Hs %.2f m, Tp %.1f s, %+.0f° zur Normale, Wind %.1f m/s aus %+.0f°, Wasserstand %.2f m NHN, Schwebstoff %.2f. ", s[0], s[1], s[2], s[3], s[4], s[5], s[6]));
        if (l != null) t.append(f("Im Löser: Hs %.2f m, Tp %.1f s, %+.0f°, s %.0f, Wind %.1f m/s, Wasserstand %.2f m NHN, am Rand %.1f m tief, größte Tiefe %.1f m, tan β %.3f, Iribarren %.2f",
                l[0], l[1], l[2], l[3], l[4], l[5], l[6], l[7], l[8], l[9]));
        if (l != null && l.length > 10) t.append(f(", Schaumkronen %.1f %% der Fläche", 100 * l[10]));
        return t.toString();
    }

    /** Am Ufer im Fenster: 12 m landwärts der Uferlinie, 1,7 m über dem Boden, Blick seewärts leicht nach unten. */
    static Blick nah(Studiofenster sf, int breite, int hoehe) {
        Ort o = sf.ort();
        Wellenstudio s = sf.studio();
        if (o == null || s == null) return null;
        double ze = 0.5 * o.ny * o.dy, lx = o.nx * o.dx;
        // offenes Wasser (Ufer mitten im Rechteck): im Wasser bei 0,6 L_x, 2,5 m über dem Spiegel, gegen die Wellen
        boolean offen = Math.abs(o.ufer - 0.5 * lx) < 1;
        double xi = offen ? 0.6 * lx : Math.min(lx - 5, o.uferBei(s.wasserstand, ze) + 12);
        double[] p = o.welt(xi, ze);
        double z = offen ? s.wasserstand + 0.8 : Math.max(o.boden(xi, ze), s.wasserstand);
        Blick b = new Blick(p[0], p[1], z + 1.7, (o.azimut + 180) % 360, offen ? -6 : -3, 50);
        b.groesse(breite, hoehe);
        return b;
    }

    /** Von oben schräg auf das Fenster: über dem Ufer 60 m hoch, 120 m landwärts, Blick seewärts 25° nach unten. */
    static Blick ueberblick(Studiofenster sf, int breite, int hoehe) {
        Ort o = sf.ort();
        Wellenstudio s = sf.studio();
        if (o == null || s == null) return null;
        double ze = 0.5 * o.ny * o.dy, xi = o.ufer + 120;
        double[] p = o.welt(xi, ze);
        Blick b = new Blick(p[0], p[1], s.wasserstand + 60, (o.azimut + 180) % 360, -25, 60);
        b.groesse(breite, hoehe);
        return b;
    }

    static BufferedImage speichere(Buehne b, Blick bl, double t, String datei, String was) throws Exception {
        float[] px = b.standbild(bl, t);
        File f = aus.resolve(datei).toFile();
        BufferedImage im = SeegangBilder.bild(px, bl.breite, bl.hoehe_px);
        ImageIO.write(im, "png", f);
        A.info("Standbild, " + was, f.getPath().replace('\\', '/'));
        return im;
    }

    /** Ränder des Fensters für {@link #randSprung}: seeseitig, Süd (ζ = 0), Nord (ζ = L_y), landwärts (nur mit Wasser dort). */
    static final String[] RAENDER = {"seeseitig", "Seite ζ 0", "Seite ζ L", "landwärts"};
    /** Abstand der Flecken vom Rand (m): innen hinter dem Band des Übergangs, außen [G]. */
    static final double RAND_INNEN = 14, RAND_AUSSEN = 6;

    /**
     * Seit WH1d (WH3): der Sprung der Farbe über den Rand des Fensters im Bild. Je Rand neun Paare von Flecken (7 × 7
     * Bildpunkte) auf dem Ruhewasser, {@link #RAND_INNEN} m innen (hinter dem Band des Übergangs) und {@link #RAND_AUSSEN} m außen,
     * nur wo innen Wasser ist (über 0,3 m tief) und beide Flecken im Bild liegen. Gemittelt in CIELAB (D65), ΔE76 der Mittel,
     * dazu L*, a*, b* innen gegen außen. Wellen und Schaum streuen je Fleck; das Mittel über neun Paare zeigt den Versatz.
     */
    static String randSprung(BufferedImage im, Blick bl, Studiofenster sf) {
        Ort o = sf.ort();
        Wellenstudio s = sf.studio();
        if (o == null || s == null) return "kein Fenster";
        double lx = o.nx * o.dx, ly = o.ny * o.dy, ws = s.wasserstand;
        StringBuilder t = new StringBuilder();
        for (int r = 0; r < 4; r++) {
            double[] si = new double[3], sa = new double[3];
            int n = 0;
            for (int k = 1; k <= 9; k++) {
                double u = k / 10.0, xiI, zeI, xiA, zeA;
                if (r == 0 || r == 3) {
                    zeI = zeA = u * ly;
                    xiI = r == 0 ? RAND_INNEN : lx - RAND_INNEN;
                    xiA = r == 0 ? -RAND_AUSSEN : lx + RAND_AUSSEN;
                } else {
                    xiI = xiA = u * lx;
                    zeI = r == 1 ? RAND_INNEN : ly - RAND_INNEN;
                    zeA = r == 1 ? -RAND_AUSSEN : ly + RAND_AUSSEN;
                }
                if (!(o.boden(xiI, zeI) < ws - 0.3)) continue;
                double[] li = fleck(im, bl, o.welt(xiI, zeI), ws), la = fleck(im, bl, o.welt(xiA, zeA), ws);
                if (li == null || la == null) continue;
                for (int c = 0; c < 3; c++) {
                    si[c] += li[c];
                    sa[c] += la[c];
                }
                n++;
            }
            if (t.length() > 0) t.append("; ");
            if (n < 3) {
                if (r < 3) t.append(RAENDER[r]).append(": nicht im Bild");
                else if (t.length() >= 2) t.setLength(t.length() - 2);
                continue;
            }
            for (int c = 0; c < 3; c++) {
                si[c] /= n;
                sa[c] /= n;
            }
            double de = Math.sqrt((si[0] - sa[0]) * (si[0] - sa[0]) + (si[1] - sa[1]) * (si[1] - sa[1]) + (si[2] - sa[2]) * (si[2] - sa[2]));
            t.append(f("%s: ΔE %.1f (innen L %.0f a %+.0f b %+.0f, außen L %.0f a %+.0f b %+.0f; %d Paare)", RAENDER[r], de, si[0], si[1], si[2], sa[0], sa[1], sa[2], n));
        }
        return t.toString();
    }

    /** Mittel eines Flecks von 7 × 7 Bildpunkten um den Bildpunkt von p (Ost, Nord) auf der Höhe h, in CIELAB; null außerhalb. */
    static double[] fleck(BufferedImage im, Blick bl, double[] p, double h) {
        double[] q = bl.bildpunkt(bl.relativ(p[0], p[1], h));
        if (q == null) return null;
        int x0 = (int) Math.round(q[0]) - 3, y0 = (int) Math.round(q[1]) - 3;
        if (x0 < 0 || y0 < 0 || x0 + 7 > im.getWidth() || y0 + 7 > im.getHeight()) return null;
        double[] lin = new double[3];
        for (int y = y0; y < y0 + 7; y++)
            for (int x = x0; x < x0 + 7; x++) {
                int rgb = im.getRGB(x, y);
                lin[0] += lin8((rgb >> 16) & 255);
                lin[1] += lin8((rgb >> 8) & 255);
                lin[2] += lin8(rgb & 255);
            }
        for (int c = 0; c < 3; c++) lin[c] /= 49;
        return lab(lin);
    }

    static double lin8(int v) {
        double c = v / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** Linear sRGB → CIELAB (D65). */
    static double[] lab(double[] rgb) {
        double X = 0.4124 * rgb[0] + 0.3576 * rgb[1] + 0.1805 * rgb[2], Y = 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2],
                Z = 0.0193 * rgb[0] + 0.1192 * rgb[1] + 0.9505 * rgb[2];
        double fx = labF(X / 0.95047), fy = labF(Y), fz = labF(Z / 1.08883);
        return new double[] {116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz)};
    }

    static double labF(double t) { return t > 216.0 / 24389 ? Math.cbrt(t) : (24389.0 / 27 * t + 16) / 116; }

    private StudioFensterCheck() { }
}
