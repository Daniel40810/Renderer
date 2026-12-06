package com.dan.lauf.demo;

import com.dan.core.pruef.Attest;
import com.dan.core.raum.Blick;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Studiofenster;
import com.dan.lauf.Szenen;
import com.dan.lauf.Wellenstudio;
import com.dan.physics.boussinesq.gpu.Loeser;
import com.dan.render.wellenstudio.Lippenform;
import com.dan.render.wellenstudio.Ort;
import com.dan.render.wellenstudio.Studiofeld;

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
 * Seit WSF26 (Werkbuch Wellenstudio 15/16): Prüfsteine der Lippe L-1 (Form im Schnitt, aus der Tafel), L-2 (Zeit bis zum
 * Aufschlag), L-3 (Brechertyp), L-4 (kein Schwarz: Haut gegen das Wasser daneben, aus zwei Bildern mit und ohne Haut), L-5
 * (Rand), L-6 (Kosten der Haut); dazu für WSF45 am Rand des Japsands ein Bild ohne Auflage und eines mit markierten Zellen,
 * für WSF46 Schaum innen und außen am Rand von oben.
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
                case "--wsf58" -> wsf58 = true;                                   // seit WSF58: nur die Energiebilanz quer
                case "--wsf58b" -> { wsf58 = true; wsf58b = true; }              // seit WSF58b: Gitter und Höhe
                case "--wsf58c" -> { wsf58 = true; wsf58c = true; }              // seit WSF58c: der Begrenzer
                case "--wsf60" -> { wsf58 = true; wsf60 = true; }                // seit WSF60: alte gegen neue Rekonstruktion (D6)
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
            formPruefen();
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
                    if (wsf58) energie(b, sz, fa, breite, hoehe);
                    else fall(b, sz, fa, breite, hoehe);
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
        BufferedImage imOhne = speichere(b, bl, c.zt[0], fa[3] + "_0_ohne.png", "ohne Studio");
        A.info("Kosten ohne Studio", ohne.text());
        // ---- weit
        Studiofenster sf = b.studio();
        sf.groesse = Studiofenster.Groesse.WEIT;
        sf.eigeneWerte = false;
        sf.an = true;
        long n0 = System.nanoTime();
        int gesetztVor = sf.gesetzt;                                                // seit WSF26j
        double tStart = c.zt[0], gesetztNach = Double.NaN, brichtNach = Double.NaN;
        int si = 0;
        boolean endlich = true, profilFrueh = false;
        int bilder = (int) Math.round(LAUF_WEIT / DT);
        Lippen lip = new Lippen();                                                 // seit WSF26
        for (int i = 0; i < bilder; i++) {
            schritt(b, c);
            if (sf.aktiv()) lip.zaehle(sf, c.zt[0]);                             // seit WSF48: jedes Bild (L-2 vollständig)
            double tm = c.zt[0] - tStart;
            if (Double.isNaN(gesetztNach) && sf.aktiv()) gesetztNach = (System.nanoTime() - n0) / 1e9;
            if (sf.aktiv() && Double.isNaN(brichtNach) && i % 30 == 0 && brechend(sf) > 0) brichtNach = tm;
            if (sf.aktiv() && !profilFrueh && tm >= 5) {                       // seit WH4: füllt der Anfang das Fenster?
                profilFrueh = true;
                A.info("Wellenhöhe im Fenster (weit, nach 5 s)", hsProfil(sf));
            }
            if (si < STAND.length && tm >= STAND[si] - 1e-6) {
                BufferedImage im = speichere(b, bl, c.zt[0] - DT, f("%s_1_weit_%02.0f.png", fa[3], STAND[si]), f("weit nach %.0f s", STAND[si]));
                if (si == STAND.length - 1) {
                    A.info("Rand im Bild (weit, Blick der Ansicht)", randSprung(im, bl, sf));
                    hautVergleich(b, bl, c.zt[0] - DT, im, sf, fa[3] + "_1c_weit_45_ohne_haut.png", "weit");   // seit WSF26 (L-4)
                    diagnose(b, bl, c.zt[0] - DT, im, sf, fa[3]);                                              // seit WSF26 (WSF45, WSF50)
                    A.info("Weiß im Bild über dem Fenster (Blick der Ansicht, WSF51)", weissImFenster(imOhne, im, bl, sf));
                    A.info("Schaum am Rand im Feld (weit, WSF51)", schaumRandFeld(sf));
                    seeRandSchaum(b, bl, c.zt[0] - DT, im, sf, fa[3] + "_1g_weit_45_zone_alt.png", "weit, Blick der Ansicht", false);   // seit WSF52
                    A.info("Schaum und Wellen je Band quer (weit, WSF53)", seitenband(sf));                                // seit WSF53
                    A.info("Profil quer: Tiefe, Hs, Brechen, Weiß ohne/mit Studio (weit, WSF54)", profilQuer(sf, imOhne, im, bl));   // seit WSF54
                }
                si++;
            }
        }
        A.info("Fenster (weit)", sf.bericht);
        A.info("Lage (weit)", lage(sf));
        // seit WSF26j: bleibt das Fenster stehen? Bis WSF26i wurde es am Japsand (offenes Wasser) alle 10 s neu gesetzt
        A.pruefe(sf.gesetzt - gesetztVor == 1, "Fenster einmal gesetzt (weit, WSF26j)",
                f("%d-mal gesetzt; Modellzeit am Ende %.1f s", sf.gesetzt - gesetztVor, sf.studio() != null ? sf.studio().loeser.zeit : Double.NaN), "1-mal");
        kronenPruefen(sf, "weit");                                                   // seit WSF56
        lip.pruefe(sf, "weit");                                                      // seit WSF26 (L-2, L-3, L-5)
        A.pruefe(sf.aktiv() && !Double.isNaN(brichtNach) && brichtNach < BRECHEN_S, "Fenster steht, erste brechende Welle (Prüfstein 1)",
                sf.aktiv() ? f("gesetzt nach %.1f s Uhr; bricht %s", gesetztNach, Double.isNaN(brichtNach) ? "nicht" : f("nach %.0f s Echtzeit (Anteil brechend jetzt %.2f %%)", brichtNach, 100 * brechend(sf)))
                        : "kein Fenster: " + sf.bericht, f("< %.0f s", BRECHEN_S));
        endlich &= endlich(sf);
        if (sf.aktiv()) {
            Messung weit = messe(b, c, true);
            A.info("Kosten mit Studio (weit)", weit.text() + f("; mehr gegen ohne: %+.1f ms je Bild (Bild %+.1f ms, Löser %.1f ms)", weit.karte + weit.loeser - ohne.karte, weit.karte - ohne.karte, weit.loeser));
            kostenHaut(b, c, sf, weit, ohne, fa[3], 0);                                  // seit WSF26 (L-6)
            Blick nah = nah(sf, breite, hoehe);
            if (nah != null) A.info("Rand im Bild (weit, nah)", randSprung(speichere(b, nah, c.zt[0] - DT, fa[3] + "_2_weit_nah.png", "weit, am Ufer im Fenster"), nah, sf));
            Blick hoch = ueberblick(sf, breite, hoehe);
            if (hoch != null) {
                BufferedImage imOben = speichere(b, hoch, c.zt[0] - DT, fa[3] + "_3_weit_oben.png", "weit, von oben auf das Fenster");
                A.info("Rand im Bild (weit, oben)", randSprung(imOben, hoch, sf));
                A.info("Schaum am Rand (weit, oben, WSF46)", schaumRand(imOben, hoch, sf));                   // seit WSF26
                seeRandSchaum(b, hoch, c.zt[0] - DT, imOben, sf, fa[3] + "_3g_weit_oben_zone_alt.png", "weit, von oben", false);   // seit WSF52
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
            Blick rand = seeRandBlick(sf, breite, hoehe);                                // seit WSF26g: nah auf den seeseitigen Rand
            if (rand != null) {
                BufferedImage imRand = speichere(b, rand, c.zt[0] - DT, fa[3] + "_6_weit_seerand.png", "weit, nah auf den seeseitigen Rand (WSF52)");
                seeRandSchaum(b, rand, c.zt[0] - DT, imRand, sf, fa[3] + "_6g_weit_seerand_zone_alt.png", "weit, nah am seeseitigen Rand", true);
            }
            A.info("Schaum im Fenster (weit)", schaumText(sf));
            A.info("Wellenhöhe im Fenster (weit, nach 47 s, B49)", hsProfil(sf));
        }
        // ---- fein
        sf.groesse = Studiofenster.Groesse.FEIN;
        sf.neuSetzen = true;
        int gesetztFein = sf.gesetzt;                                               // seit WSF26j
        bilder = (int) Math.round(LAUF_FEIN / DT);
        for (int i = 0; i < bilder; i++) schritt(b, c);
        A.info("Fenster (fein)", sf.bericht);
        A.pruefe(sf.gesetzt - gesetztFein == 1, "Fenster einmal gesetzt (fein, WSF26j)",
                f("%d-mal gesetzt; Modellzeit am Ende %.1f s", sf.gesetzt - gesetztFein, sf.studio() != null ? sf.studio().loeser.zeit : Double.NaN), "1-mal");
        endlich &= endlich(sf);
        if (sf.aktiv()) {
            speichere(b, bl, c.zt[0] - DT, fa[3] + "_4_fein.png", f("fein nach %.0f s", LAUF_FEIN));
            Blick nah = nah(sf, breite, hoehe);
            if (nah != null) A.info("Rand im Bild (fein, nah)", randSprung(speichere(b, nah, c.zt[0] - DT, fa[3] + "_5_fein_nah.png", "fein, am Ufer im Fenster"), nah, sf));
            Messung fein = messe(b, c, true);
            A.info("Kosten mit Studio (fein)", fein.text() + f("; mehr gegen ohne: %+.1f ms je Bild (Bild %+.1f ms, Löser %.1f ms)", fein.karte + fein.loeser - ohne.karte, fein.karte - ohne.karte, fein.loeser));
            kostenHaut(b, c, sf, fein, ohne, fa[3], 1);                                  // seit WSF26 (L-6)
            A.info("Anteil brechend (fein)", f("%.2f %% (davon nach der Tiefe im Löser %.2f %%)", 100 * brechend(sf), 100 * brechend(sf, false)));
            kronenPruefen(sf, "fein");                                               // seit WSF56
            A.info("Schaum und Wellen je Band quer (fein, WSF53, WSF57)", seitenband(sf));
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

    /**
     * Seit WSF26g (WSF52): nah auf den seeseitigen Rand – 60 m landwärts vom Ende der Erzeugungszone, mitten längs, 25 m über dem
     * Wasser, Blick seewärts 22° nach unten: im Bild liegen draußen (−40 … 0 m), die Zone und der Übergang 60 bis 200 m vor dem Auge.
     */
    static Blick seeRandBlick(Studiofenster sf, int breite, int hoehe) {
        Ort o = sf.ort();
        Wellenstudio s = sf.studio();
        if (o == null || s == null) return null;
        double ze = 0.5 * o.ny * o.dy, xi = Math.min(o.nx * o.dx, s.loeser.zone + 60);
        double[] p = o.welt(xi, ze);
        Blick b = new Blick(p[0], p[1], s.wasserstand + 25, (o.azimut + 180) % 360, -22, 60);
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

    // ================================================================== seit WSF26 (Werkbuch Wellenstudio 15/16)

    /** Prüfstein L-1: die Form der Lippe aus der Tafel (Lippenform aus core.szene.Brecherform), ohne Karte. */
    static void formPruefen() {
        A.teil("Lippe: Form aus dem Kern (WSF26, L-1)");
        double[] r = Lippenform.pruefung();
        boolean ok = r[3] > 0 && r[0] >= 0.8 && r[0] <= 1.4 && r[2] >= 0.3;
        Lippenform.Form kr = Lippenform.form(1, Lippenform.HD[0], 1.0);
        boolean krauseOhneUeberhang = true;
        for (int q = 1; q < Lippenform.S; q++) if (kr.x[q] < kr.x[q - 1] - 1e-6) krauseOhneUeberhang = false;
        A.pruefe(ok && krauseOhneUeberhang, "Form im Schnitt (L-1)",
                f("Sturzbrecher bei p = 1: Spitze %.2f H vor dem Kamm, Überhang %s; Röhre bei p = 1 %.2f H, im Flug des Strahls höchstens %.2f H; Schwallbrecher: Krause bis %.2f H, %s",
                        r[0], r[3] > 0 ? "ja" : "nein", r[1], r[2], r[4], krauseOhneUeberhang ? "ohne Überhang" : "mit Überhang"),
                "Spitze 0,8–1,4 H, Röhre ≥ 0,3 H, Krause ohne Überhang");
        A.info("Fallzeit des Strahls", f("t_f = √(2 H / g): H 0,5 m %.2f s, 1 m %.2f s, 2 m %.2f s; Aufsteilen %.1f s, Aufreißen nach dem Aufschlag %.1f s",
                Lippenform.tFall(0.5), Lippenform.tFall(1), Lippenform.tFall(2), Lippenform.T_AUF, Lippenform.T_REISS));
    }

    /** Zählt die Kämme und Lippen eines Laufs (ws_kamm.comp, je Kamm 12 floats: a, b, c wie ws_form.glsl). */
    static final class Lippen {
        int bilder, kaemme, sturz, krause, ueberlang, imBand, bandUeber;
        double pMax, alterMax;
        /** Seit WSF48: je Lippe (Zeile, Beginn auf 0,1 s) ihr größtes p – erreicht die Spitze den Trog? */
        final java.util.Map<Long, Double> lippen = new java.util.HashMap<>();
        /** Seit WSF55: je Lippe ihre größte Höhe H (Kamm − Tal, m). */
        final java.util.Map<Long, Double> hoehe = new java.util.HashMap<>();
        double zelle = Double.NaN;

        void zaehle(Studiofenster sf, double t) {
            Wellenstudio s = sf.studio();
            Ort o = sf.ort();
            if (s == null || o == null) return;
            s.g.ruhe();
            float[] k = s.feld.kaemme();
            double lx = o.nx * o.dx, ly = o.ny * o.dy;
            bilder++;
            for (int q = 0; q < k.length / 12; q++) {
                int b = 12 * q;
                if (k[b + 7] < 0.5f) continue;
                kaemme++;
                float st = k[b + 11];
                if (st < 0.03f) continue;
                boolean sz = k[b + 6] < 0.5f;
                double H = Math.max(k[b + 2], 0.05), alter = k[b + 8], p = k[b + 9];
                if (sz) {
                    sturz++;
                    pMax = Math.max(pMax, p);
                    // seit WSF49 streut die Fallzeit um ± 15 % (Studiofeld.streuZeit)
                    double tfMax = Lippenform.tFall(H) * (1 + s.feld.streuZeit);
                    alterMax = Math.max(alterMax, alter - Lippenform.T_AUF - tfMax);
                    if (alter > Lippenform.T_AUF + tfMax + 0.5) ueberlang++;
                    long key = (long) (q / Studiofeld.KAEMME) * 1_000_000L + Math.round((t - alter) * 10);
                    lippen.merge(key, p, Math::max);
                    hoehe.merge(key, (double) k[b + 2], Math::max);                  // seit WSF55
                    zelle = o.dx;
                } else krause++;
                double xi = k[b], zeta = (q / Studiofeld.KAEMME + 0.5) * o.dy;
                double r = gewicht(xi, zeta, lx, ly, s.feld.bandSee, s.feld.bandSeite, s.feld.bandOst, o.periodischY);
                if (r < 1) {
                    imBand++;
                    if (st > r + 1e-3) bandUeber++;
                }
            }
        }

        void pruefe(Studiofenster sf, String gr) {
            Ort o = sf.ort();
            int typ = o == null ? 0 : o.brecher;
            boolean sturzOrt = typ == com.dan.core.szene.Brecherform.STURZ;
            A.info("Kämme und Lippen (" + gr + ")", f("%d Bilder gezählt, %d Kämme junger Brecher, davon mit Lippe: %d Sturz, %d Krause; Brechertyp des Orts %s",
                    bilder, kaemme, sturz, krause, typName(typ)));
            // seit WSF48 A vollständig: Die Spitze erreicht den Trog (p ≥ 0,95) bei mindestens der Hälfte der Lippen [G], und keine
            // Lippe bleibt länger als 0,2 s + t_f + 0,5 s. Je Lippe zählt ihr größtes p (Zeile, Beginn auf 0,1 s)
            int n = lippen.size(), erreicht = 0;
            for (double v : lippen.values()) if (v >= 0.95) erreicht++;
            boolean trog = !sturzOrt || n > 0 && erreicht >= 0.5 * n;
            // seit WSF55 A: Reicht die Spitze im Median weniger weit als eine Zelle (1,15 H < dx, L-1), ist die Lippe im Bild nicht
            // aufgelöst – dann wird der Trog nur gemessen (bekannte Abweichung, Hanswarft); „keine zu lang“ gilt weiter
            double hMed = median(hoehe.values()), reich = 1.15 * hMed;
            boolean unterZelle = sturzOrt && n > 0 && Double.isFinite(zelle) && reich < zelle;
            String text = sturz == 0 ? "keine Lippe eines Sturzbrechers"
                    : f("%d Lippen, davon %d mit der Spitze am Trog (p ≥ 0,95; %.0f %%); größtes p %.2f; höchstens %.2f s nach dem Aufschlag; %d zu lang; Höhe im Median %.2f m, Reichweite %.2f m, Zelle %.1f m",
                            n, erreicht, 100.0 * erreicht / Math.max(1, n), pMax, Math.max(0, alterMax), ueberlang, hMed, reich, zelle);
            if (unterZelle && !trog) text += " – Trog nur gemessen: Lippe kleiner als eine Zelle (WSF55)";
            A.pruefe(ueberlang == 0 && (trog || unterZelle), "Zeit bis zum Aufschlag (L-2, " + gr + ")", text,
                    "Spitze am Trog bei ≥ 50 % der Lippen (gemessen, wo die Reichweite unter einer Zelle liegt); keine länger als 0,2 s + t_f + 0,5 s");
            boolean l3 = sturzOrt ? sturz > 0 : sturz == 0;
            A.pruefe(l3, "Brechertyp (L-3, " + gr + ")", sturzOrt ? f("Sturzbrecher: %d Lippen", sturz) : f("%s: %d Lippen eines Sturzbrechers, %d Krausen (seit WSF47 keine)", typName(typ), sturz, krause),
                    sturzOrt ? "Lippen > 0" : "keine Lippe über 0,2 H");
            A.pruefe(bandUeber == 0, "Rand (L-5, " + gr + ")", f("%d Lippen im Übergangsband, %d stärker als das Gewicht des Bands", imBand, bandUeber),
                    "im Band ausgeblendet wie die Auflage");
        }
    }

    static String typName(int t) {
        return switch (t) {
            case com.dan.core.szene.Brecherform.SCHWALL -> "Schwallbrecher";
            case com.dan.core.szene.Brecherform.STURZ -> "Sturzbrecher";
            case com.dan.core.szene.Brecherform.REFLEXION -> "Reflexionsbrecher";
            default -> "Brandung am Hang";
        };
    }

    /** Gewicht des Übergangs wie ws_kamm.comp (0 am Rand, 1 innen). */
    static double gewicht(double xi, double zeta, double lx, double ly, double see, double seite, double ost, boolean periodisch) {
        double w = see > 0 ? xi / see : 1;
        if (!periodisch && seite > 0) w = Math.min(w, Math.min(zeta, ly - zeta) / seite);
        if (ost > 0) w = Math.min(w, (lx - xi) / ost);
        return Math.max(0, Math.min(1, w));
    }

    /**
     * Prüfstein L-4: dasselbe Bild ohne die Haut (die Röhre im Wasser bleibt); was sich ändert, ist die Haut. Ihre Leuchtdichte
     * (5 %-Quantil) gegen das mittlere Wasser daneben (dieselben Zeilen ± 40 Bildpunkte, ohne Haut, unter der Kimm) [G].
     */
    static void hautVergleich(Buehne b, Blick bl, double t, BufferedImage mit, Studiofenster sf, String datei, String gr) throws Exception {
        boolean vor = sf.lippeAn;
        BufferedImage ohne;
        sf.lippeAn = false;
        try {
            ohne = speichere(b, bl, t, datei, gr + ", ohne die Haut der Lippe");
        } finally {
            sf.lippeAn = vor;
        }
        int w = mit.getWidth(), h = mit.getHeight();
        boolean[] haut = new boolean[w * h];
        int n = 0, y0 = h, y1 = -1;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int a = mit.getRGB(x, y), c = ohne.getRGB(x, y);
                int d = Math.abs(((a >> 16) & 255) - ((c >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((c >> 8) & 255)) + Math.abs((a & 255) - (c & 255));
                if (d > 24) {
                    haut[y * w + x] = true;
                    n++;
                    y0 = Math.min(y0, y);
                    y1 = Math.max(y1, y);
                }
            }
        if (n < 50) {
            A.pruefe(true, "Kein Schwarz (L-4, " + gr + ")", f("Haut auf %d Bildpunkten, zu wenig zum Messen", n), "≥ 30 % des Wassers daneben");
            return;
        }
        double[] lh = new double[n];
        int k = 0;
        for (int i = 0; i < w * h; i++) if (haut[i]) lh[k++] = lum(mit.getRGB(i % w, i / w));
        java.util.Arrays.sort(lh);
        double q05 = lh[(int) (0.05 * (n - 1))], med = lh[n / 2];
        double su = 0;
        int m = 0;
        for (int y = Math.max(0, y0 - 40); y <= Math.min(h - 1, y1 + 40); y++)
            for (int x = 0; x < w; x++)
                if (!haut[y * w + x]) {
                    su += lum(ohne.getRGB(x, y));
                    m++;
                }
        double wasser = m > 0 ? su / m : 1;
        A.pruefe(q05 >= 0.3 * wasser, "Kein Schwarz (L-4, " + gr + ")",
                f("Haut auf %d Bildpunkten: Leuchtdichte 5 %%-Quantil %.3f, Median %.3f; Wasser daneben %.3f (%.0f %%)", n, q05, med, wasser, 100 * q05 / Math.max(1e-6, wasser)),
                "≥ 30 % des Wassers daneben");
    }

    /** Relative Leuchtdichte (linear) eines sRGB-Bildpunkts. */
    static double lum(int rgb) { return 0.2126 * lin8((rgb >> 16) & 255) + 0.7152 * lin8((rgb >> 8) & 255) + 0.0722 * lin8(rgb & 255); }

    /** Kosten aus der Prüfung WH4c (mehr gegen ohne, ms je Bild; weit, fein), nur zum Vergleich. */
    static final java.util.Map<String, double[]> WH4C = java.util.Map.of("japsand", new double[] {15.9, 11.0}, "westspitze", new double[] {14.8, 17.4},
            "hanswarft", new double[] {11.4, 13.5}, "japsandrand", new double[] {18.4, 9.0});

    /**
     * Prüfstein L-6: Kosten der Haut (und der Gischt an der Spitze) im selben Zustand, Haut aus gegen an. Die Messungen zweier
     * Läufe streuen um mehrere ms (WH4b gegen WH4c), darum gegen WH4c nur zur Auskunft.
     */
    static void kostenHaut(Buehne b, SeegangAbnahme.Fall c, Studiofenster sf, Messung mit, Messung ohne, String ort, int gr) {
        boolean vor = sf.lippeAn;
        Messung oh;
        sf.lippeAn = false;
        try {
            oh = messe(b, c, true);
        } finally {
            sf.lippeAn = vor;
        }
        double d = mit.karte - oh.karte;
        double[] w4 = WH4C.get(ort);
        String g = gr == 0 ? "weit" : "fein";
        A.pruefe(d <= 2.0, "Kosten der Haut (L-6, " + g + ")",
                f("Haut an %.1f, aus %.1f ms je Bild auf der Karte: %+.1f ms%s", mit.karte, oh.karte, d,
                        w4 == null ? "" : f("; Studio jetzt %+.1f ms gegen ohne Studio (WH4c %+.1f)", mit.karte + mit.loeser - ohne.karte, w4[gr])),
                "≤ +2 ms je Bild");
    }

    /**
     * WSF45 (B60): am Rand des Japsands (und an jedem Ort) dasselbe Bild ohne die Auflage des Studios und eines, in dem die
     * Zellen mit dünnem Wasser (0,2 … 5 cm, rot), trockene Zellen neben nassen (gelb) und Zellen mit Wasser unter dem Boden oder
     * ohne Zahl (magenta) markiert sind, je auf dem Wasserspiegel in das Bild gelegt.
     */
    static void diagnose(Buehne b, Blick bl, double t, BufferedImage mit, Studiofenster sf, String ort) throws Exception {
        Wellenstudio s = sf.studio();
        Ort o = sf.ort();
        if (s == null || o == null) return;
        s.bild.wasserAn = false;
        try {
            speichere(b, bl, t, ort + "_1b_weit_45_ohne_auflage.png", "weit nach 45 s, ohne die Auflage des Studios (WSF45)");
        } finally {
            s.bild.wasserAn = true;
        }
        s.g.ruhe();
        float[] fe = s.feld.felder();
        int nx = o.nx, ny = o.ny, duenn = 0, saum = 0, falsch = 0;
        BufferedImage m = new BufferedImage(mit.getWidth(), mit.getHeight(), BufferedImage.TYPE_INT_RGB);
        m.getGraphics().drawImage(mit, 0, 0, null);
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) {
                int c = j * nx + i;
                float w = fe[16 * c], z = fe[16 * c + 1], h = fe[16 * c + 10];
                int farbe;
                if (!Float.isFinite(w) || !Float.isFinite(h) || h < -1e-4f || w < z - 1e-3f) { farbe = 0xff00ff; falsch++; }
                else if (h > 0.002f && h < 0.05f) { farbe = 0xff2020; duenn++; }
                else if (h <= 0.002f && nassNachbar(fe, nx, ny, i, j)) { farbe = 0xffe000; saum++; }
                else continue;
                double[] p = o.welt((i + 0.5) * o.dx, (j + 0.5) * o.dy);
                double[] q = bl.bildpunkt(bl.relativ(p[0], p[1], Float.isFinite(w) ? w : s.wasserstand));
                if (q == null) continue;
                int x = (int) Math.round(q[0]), y = (int) Math.round(q[1]);
                for (int dy = 0; dy < 2; dy++)
                    for (int dx = 0; dx < 2; dx++)
                        if (x + dx >= 0 && y + dy >= 0 && x + dx < m.getWidth() && y + dy < m.getHeight()) m.setRGB(x + dx, y + dy, farbe);
            }
        // seit WSF50: die Ränder des Fensters und ihre Bänder auf dem Ruhewasser (rot seeseitig, orange 8 m innen; cyan die Seiten,
        // hellcyan ihr Band; blau landwärts)
        double lx = o.nx * o.dx, ly = o.ny * o.dy, see = Math.max(0.5, s.bild.band), seite = Math.max(0.5, s.bild.bandSeite), ost = s.bild.bandOst;
        linie(m, bl, o, s.wasserstand, 0, 0, 0, ly, 0xff0000);
        linie(m, bl, o, s.wasserstand, see, 0, see, ly, 0xff9000);
        if (!o.periodischY) {
            linie(m, bl, o, s.wasserstand, 0, 0, lx, 0, 0x00ffff);
            linie(m, bl, o, s.wasserstand, 0, ly, lx, ly, 0x00ffff);
            linie(m, bl, o, s.wasserstand, 0, seite, lx, seite, 0x90ffff);
            linie(m, bl, o, s.wasserstand, 0, ly - seite, lx, ly - seite, 0x90ffff);
        }
        linie(m, bl, o, s.wasserstand, lx, 0, lx, ly, 0x2060ff);
        if (ost > 0) linie(m, bl, o, s.wasserstand, lx - ost, 0, lx - ost, ly, 0x80a0ff);
        File f = aus.resolve(ort + "_1m_weit_45_markiert.png").toFile();
        ImageIO.write(m, "png", f);
        A.info("Standbild, weit nach 45 s, Zellen markiert (WSF45)", f.getPath().replace('\\', '/'));
        A.info("Zellen im Fenster (WSF45)", f("%d mit dünnem Wasser (0,2 … 5 cm, rot), %d trocken neben nassen (gelb), %d mit Wasser unter dem Boden oder ohne Zahl (magenta), von %d",
                duenn, saum, falsch, nx * ny));
        // seit WSF50: wo liegen die dunklen Bildpunkte (Leuchte unter der Hälfte des Medians ihrer Zeile) auf dem Wasser? Dazu
        // dasselbe Bild, in dem das Wasser der Anwendung den Löser nicht nimmt (Wasserbild.mess, Bit MESS_AUFLAUF)
        A.info("Dunkle Bildpunkte (WSF50, mit Studio)", dunkel(mit, bl, sf));
        com.dan.render.water.Wasserbild wb = b.wasserbild();
        int vorMess = wb.mess;
        BufferedImage ohneLoeser;
        wb.mess = vorMess | 32;
        try {
            ohneLoeser = speichere(b, bl, t, ort + "_1d_weit_45_ohne_loeser.png", "weit nach 45 s, das Wasser der Anwendung ohne den Löser im Rechteck (WSF50)");
        } finally {
            wb.mess = vorMess;
        }
        A.info("Dunkle Bildpunkte (WSF50, Wasser ohne Löser)", dunkel(ohneLoeser, bl, sf));
        // seit WSF50b: dasselbe ohne die phasengemittelte Brandung der Anwendung (render.brandung; im Fenster ausgespart, außen
        // an seinem Rand bleiben ihre Brecher stehen)
        com.dan.render.brandung.Brandungsbild bb = b.brandungsbild();
        boolean vorBr = bb.an;
        BufferedImage ohneBrandung;
        bb.an = false;
        try {
            ohneBrandung = speichere(b, bl, t, ort + "_1e_weit_45_ohne_brandung.png", "weit nach 45 s, ohne die Brandung der Anwendung (WSF50)");
        } finally {
            bb.an = vorBr;
        }
        A.info("Dunkle Bildpunkte (WSF50, ohne die Brandung der Anwendung)", dunkel(ohneBrandung, bl, sf));
        // seit WSF50c (B60): dasselbe auf dem alten Weg des Netzes (Wasserbild.mess, Bit MESS_RAND_ALT in wasser.glsl): der
        // Bildpunkt fällt weg, wenn seine Suche das Rechteck verlässt. Die Linie muss hier stehen und im Bild mit Studio fehlen
        BufferedImage randAlt;
        wb.mess = vorMess | MESS_RAND_ALT;
        try {
            randAlt = speichere(b, bl, t, ort + "_1f_weit_45_rand_alt.png", "weit nach 45 s, Rand des Netzes wie bis WSF26c (WSF50c)");
        } finally {
            wb.mess = vorMess;
        }
        String alt = dunkel(randAlt, bl, sf);
        int nAlt = dunkelBand;
        dunkel(mit, bl, sf);
        int nNeu = dunkelBand;
        A.info("Dunkle Bildpunkte (WSF50c, Rand des Netzes wie bis WSF26c)", alt);
        // seit WSF26g: nur die dunklen Bildpunkte im seeseitigen Band (ξ −4 … 12 m) zählen – in WSF26f fehlte der Prüfstein am
        // Japsand (83 Bildpunkte an der Kimm, 680 m weit) und an der Hanswarft (695 am Ufer), beide auf beiden Wegen gleich
        A.pruefe(nNeu == 0 || nNeu * 10 <= nAlt, "Dunkle Linie am seeseitigen Rand (B60, WSF50c)",
                f("im seeseitigen Band mit Studio %d dunkle Bildpunkte, auf dem alten Weg %d", nNeu, nAlt), "keine oder höchstens ein Zehntel des alten Wegs");
    }

    /** Seit WSF50c: Bit des alten Wegs am Rand des Auflaufs (wasser.glsl, MESS_RAND_ALT). */
    static final int MESS_RAND_ALT = 131072;

    /** Anzahl der dunklen Bildpunkte aus dem Text von {@link #dunkel} (0 bei „keine“). */
    static int anzahl(String s) {
        int k = s.indexOf(" Bildpunkte");
        if (k <= 0) return 0;
        try { return Integer.parseInt(s.substring(0, k).trim()); } catch (NumberFormatException e) { return 0; }
    }

    /** Linie von (ξ0, ζ0) nach (ξ1, ζ1) auf der Höhe h ins Bild (seit WSF50). */
    static void linie(BufferedImage m, Blick bl, Ort o, double h, double x0, double z0, double x1, double z1, int farbe) {
        double len = Math.hypot(x1 - x0, z1 - z0);
        int n = (int) Math.max(2, len / 0.5);
        for (int k = 0; k <= n; k++) {
            double u = (double) k / n;
            double[] p = o.welt(x0 + u * (x1 - x0), z0 + u * (z1 - z0));
            double[] q = bl.bildpunkt(bl.relativ(p[0], p[1], h));
            if (q == null) continue;
            int x = (int) Math.round(q[0]), y = (int) Math.round(q[1]);
            if (x >= 0 && y >= 0 && x < m.getWidth() && y < m.getHeight()) m.setRGB(x, y, farbe);
        }
    }

    /** Lage (ξ, ζ, Abstand vom Auge) des Bildpunkts auf dem Ruhewasser h; null über der Kimm. */
    static double[] aufWasser(Blick bl, Ort o, double h, double px, double py) {
        double[] v = bl.strahl(px, py);
        if (v[1] > -1e-4) return null;
        double t = (h - bl.hoehe) / v[1];
        double ost = bl.ost + t * v[0], nord = bl.nord - t * v[2];
        double[] l = com.dan.render.wellenstudio.Studiobild.lokal(o, ost, nord);
        return new double[] {l[0], l[1], t * Math.sqrt(v[0] * v[0] + v[2] * v[2])};
    }

    /**
     * Seit WSF50 (B60): dunkle Bildpunkte unter der Kimm – 8-Bit-Leuchte unter der Hälfte des Medians ihrer Zeile – und wo sie
     * auf dem Ruhewasser liegen: ξ vom seeseitigen Rand, Anteil im seeseitigen Band (ξ −4 … 12 m), Abstand vom Auge.
     */
    /** Seit WSF26g: Zahl der dunklen Bildpunkte im seeseitigen Band aus dem letzten Aufruf von {@link #dunkel}. */
    static int dunkelBand;

    static String dunkel(BufferedImage im, Blick bl, Studiofenster sf) {
        Ort o = sf.ort();
        Wellenstudio s = sf.studio();
        if (o == null || s == null) return "kein Fenster";
        int w = im.getWidth(), h = im.getHeight();
        List<double[]> pk = new ArrayList<>();
        int[] zeile = new int[w];
        for (int y = 0; y < h; y++) {
            if (bl.strahl(w / 2.0, y + 0.5)[1] > -1e-3) continue;
            for (int x = 0; x < w; x++) {
                int rgb = im.getRGB(x, y);
                zeile[x] = (int) Math.round(0.2126 * ((rgb >> 16) & 255) + 0.7152 * ((rgb >> 8) & 255) + 0.0722 * (rgb & 255));
            }
            int[] so = zeile.clone();
            java.util.Arrays.sort(so);
            double med = so[w / 2];
            for (int x = 0; x < w; x++) {
                if (zeile[x] >= 0.5 * med) continue;
                double[] l = aufWasser(bl, o, s.wasserstand, x + 0.5, y + 0.5);
                if (l != null) pk.add(l);
            }
        }
        dunkelBand = 0;
        if (pk.isEmpty()) return "keine";
        int n = pk.size(), band = 0, innen = 0;
        double[] xi = new double[n], ab = new double[n];
        double lx = o.nx * o.dx, ly = o.ny * o.dy;
        for (int k = 0; k < n; k++) {
            double[] l = pk.get(k);
            xi[k] = l[0];
            ab[k] = l[2];
            if (l[0] >= -4 && l[0] <= 12 && l[1] >= 0 && l[1] <= ly) band++;
            if (l[0] >= 0 && l[0] <= lx && l[1] >= 0 && l[1] <= ly) innen++;
        }
        java.util.Arrays.sort(xi);
        java.util.Arrays.sort(ab);
        dunkelBand = band;
        return f("%d Bildpunkte; im Rechteck %d (%.0f %%), im seeseitigen Band ξ −4 … 12 m %d (%.0f %%); ξ 5 / 50 / 95 %% = %.0f / %.0f / %.0f m; Abstand vom Auge im Median %.0f m",
                n, innen, 100.0 * innen / n, band, 100.0 * band / n, xi[(int) (0.05 * (n - 1))], xi[n / 2], xi[(int) (0.95 * (n - 1))], ab[n / 2]);
    }

    /**
     * Seit WSF51 A: Weiß im Bild über dem Wasser des Fensters (Blick der Ansicht), ohne Studio (die Brandung der Anwendung, vor
     * dem Setzen) gegen mit Studio – je Bildpunkt (jeder zweite) auf dem Ruhewasser, im Rechteck, über 0,3 m tief; weiß: L* über
     * {@link #WEISS_L}; getrennt bis 100 m vom Auge und dahinter.
     */
    static String weissImFenster(BufferedImage ohne, BufferedImage mit, Blick bl, Studiofenster sf) {
        Ort o = sf.ort();
        Wellenstudio s = sf.studio();
        if (o == null || s == null || ohne == null) return "kein Fenster";
        double lx = o.nx * o.dx, ly = o.ny * o.dy, ws = s.wasserstand;
        int[] n = new int[2], wo = new int[2], wm = new int[2];
        for (int y = 0; y < mit.getHeight(); y += 2)
            for (int x = 0; x < mit.getWidth(); x += 2) {
                double[] l = aufWasser(bl, o, ws, x + 0.5, y + 0.5);
                if (l == null || l[0] < 0 || l[0] > lx || l[1] < 0 || l[1] > ly) continue;
                if (!(o.boden(l[0], l[1]) < ws - 0.3)) continue;
                int k = l[2] < 100 ? 0 : 1;
                n[k]++;
                if (weiss(ohne.getRGB(x, y))) wo[k]++;
                if (weiss(mit.getRGB(x, y))) wm[k]++;
            }
        return f("bis 100 m vom Auge %d Punkte: weiß ohne Studio %.1f %%, mit Studio %.1f %%; dahinter %d Punkte: ohne %.1f %%, mit %.1f %% (L* über %.0f)",
                n[0], 100.0 * wo[0] / Math.max(1, n[0]), 100.0 * wm[0] / Math.max(1, n[0]), n[1], 100.0 * wo[1] / Math.max(1, n[1]), 100.0 * wm[1] / Math.max(1, n[1]), WEISS_L);
    }

    static boolean weiss(int rgb) { return lab(new double[] {lin8((rgb >> 16) & 255), lin8((rgb >> 8) & 255), lin8(rgb & 255)})[0] > WEISS_L; }

    /**
     * Seit WSF51 A: Schaum am Rand aus den Feldern – je Rand das Band (seeseitig 0–8 m, an den Seiten 0–30 m) und der Streifen
     * dahinter bis 40 m mehr: Anteil der nassen Zellen mit frischem Schaum über 0,3 und mit altem über 0,3; dazu der Anteil W der
     * Schaumkronen, mit dem die Anwendung draußen zeichnet.
     */
    static String schaumRandFeld(Studiofenster sf) {
        Wellenstudio s = sf.studio();
        Ort o = sf.ort();
        if (s == null || o == null) return "kein Fenster";
        s.g.ruhe();
        float[] fe = s.feld.felder();
        int nx = o.nx, ny = o.ny;
        double see = Math.max(0.5, s.bild.band), seite = Math.max(0.5, s.bild.bandSeite);
        StringBuilder t = new StringBuilder();
        for (int r = 0; r < 3; r++) {
            if (r > 0 && o.periodischY) break;
            int[] n = new int[2], fr = new int[2], al = new int[2];
            double b = r == 0 ? see : seite;
            for (int j = 0; j < ny; j++)
                for (int i = 0; i < nx; i++) {
                    double xi = (i + 0.5) * o.dx, ze = (j + 0.5) * o.dy;
                    double a = r == 0 ? xi : r == 1 ? ze : ny * o.dy - ze;
                    if (a > b + 40) continue;
                    int k = a <= b ? 0 : 1;
                    int c = j * nx + i;
                    if (fe[16 * c + 6] < 1f) continue;                           // nass: Nässe 1 … 2 (seit WH4)
                    n[k]++;
                    if (fe[16 * c + 4] > 0.3f) fr[k]++;
                    if (fe[16 * c + 5] > 0.3f) al[k]++;
                }
            if (t.length() > 0) t.append("; ");
            t.append(f("%s: im Band (%.0f m) frisch %.1f %%, alt %.1f %%; dahinter bis %.0f m frisch %.1f %%, alt %.1f %%", RAENDER[r], b,
                    100.0 * fr[0] / Math.max(1, n[0]), 100.0 * al[0] / Math.max(1, n[0]), b + 40, 100.0 * fr[1] / Math.max(1, n[1]), 100.0 * al[1] / Math.max(1, n[1])));
        }
        return t + f("; Schaumkronen der Anwendung draußen W %.1f %%", 100 * s.feld.kappe);
    }

    static boolean nassNachbar(float[] fe, int nx, int ny, int i, int j) {
        for (int d = 0; d < 4; d++) {
            int a = i + (d == 0 ? -1 : d == 1 ? 1 : 0), bb = j + (d == 2 ? -1 : d == 3 ? 1 : 0);
            if (a < 0 || bb < 0 || a >= nx || bb >= ny) continue;
            if (fe[16 * (bb * nx + a) + 10] > 0.002f) return true;
        }
        return false;
    }

    /** Schwelle für „weiß“ (L* über 65) [G]; Abstände vom Rand für den Schaum (m). */
    static final double WEISS_L = 65;

    /**
     * WSF46 (B61, B62): Schaum innen und außen am Rand im Bild – je Rand Bildpunkte auf dem Ruhewasser in Streifen von 2 bis
     * 32 m innen und außen (je 2 m, längs 37 Stellen), Anteil der weißen (L* über {@link #WEISS_L}).
     */
    static String schaumRand(BufferedImage im, Blick bl, Studiofenster sf) {
        Ort o = sf.ort();
        Wellenstudio s = sf.studio();
        if (o == null || s == null) return "kein Fenster";
        double lx = o.nx * o.dx, ly = o.ny * o.dy, ws = s.wasserstand;
        StringBuilder t = new StringBuilder();
        for (int r = 0; r < 4; r++) {
            int ni = 0, wi = 0, na = 0, wa = 0;
            for (int k = 1; k <= 37; k++) {
                double u = 0.025 * k;
                for (double a = 2; a <= 32; a += 2) {
                    for (int seite = 0; seite < 2; seite++) {
                        double ab = seite == 0 ? a : -a, xi, ze;
                        if (r == 0 || r == 3) {
                            ze = u * ly;
                            xi = r == 0 ? ab : lx - ab;
                        } else {
                            xi = u * lx;
                            ze = r == 1 ? ab : ly - ab;
                        }
                        if (!(o.boden(Math.max(0, Math.min(lx, xi)), Math.max(0, Math.min(ly, ze))) < ws - 0.3)) continue;
                        double[] p = o.welt(xi, ze);
                        double[] q = bl.bildpunkt(bl.relativ(p[0], p[1], ws));
                        if (q == null || q[0] < 0 || q[1] < 0 || q[0] >= im.getWidth() || q[1] >= im.getHeight()) continue;
                        int rgb = im.getRGB((int) q[0], (int) q[1]);
                        boolean weiss = lab(new double[] {lin8((rgb >> 16) & 255), lin8((rgb >> 8) & 255), lin8(rgb & 255)})[0] > WEISS_L;
                        if (seite == 0) { ni++; if (weiss) wi++; } else { na++; if (weiss) wa++; }
                    }
                }
            }
            if (t.length() > 0) t.append("; ");
            if (ni < 50 || na < 50) t.append(RAENDER[r]).append(": nicht im Bild");
            else t.append(f("%s: weiß innen %.1f %% (%d Punkte), außen %.1f %% (%d)", RAENDER[r], 100.0 * wi / ni, ni, 100.0 * wa / na, na));
        }
        return t + f(" (L* über %.0f, Streifen 2–32 m)", WEISS_L);
    }

    /** Ränder des Fensters für {@link #randSprung}: seeseitig, Süd (ζ = 0), Nord (ζ = L_y), landwärts (nur mit Wasser dort). */
    static final String[] RAENDER = {"seeseitig", "Seite ζ 0", "Seite ζ L", "landwärts"};

    /**
     * Seit WSF56 A: Stand des Nachführens der Schaumkronen; Prüfstein: in der Mitte gemessen W ± 20 % (Studiofenster.KRONEN_TOL)
     * nach dem Lauf [G]. Ohne Schaumkronen (W = 0) nur berichtet.
     */
    static void kronenPruefen(Studiofenster sf, String gr) {
        Wellenstudio s = sf.studio();
        if (s == null) return;
        double W = s.feld.kappe, m = sf.kronenGemessen;
        A.info("Schaumkronen nachgeführt (WSF56, " + gr + ")", sf.kronenText());
        if (W < 1e-3) return;
        boolean ok = Double.isFinite(m) && Math.abs(m / W - 1) <= Studiofenster.KRONEN_TOL;
        A.pruefe(ok, "Schaumkronen gegen W in der Mitte (WSF56, " + gr + ")",
                f("frisch aus Schaumkronen %.1f %% bei W %.1f %% (%.2f-mal), Faktor %.2f", 100 * m, 100 * W, m / W, s.feld.kappenFaktor),
                "W ± 20 %");
    }

    // ================================================================== seit WSF58 (Werkbuch Wellenstudio 20)

    static boolean wsf58;
    /** Seit WSF58: Dauer je Variante (s Modellzeit), Fenster der Mittel (s), Abstand der Proben (s), Streifen quer (m) [G]. */
    static final double E_DAUER = 120, E_FRUEH0 = 20, E_FRUEH1 = 60, E_SPAET0 = 80, E_SPAET1 = 120, E_PROBE = 0.5, E_STREIFEN = 32;
    /**
     * Varianten: Name, Manning n, Art des Brechens (Loeser.brechenArt), Größe (0 weit 1 m, 1 fein 0,5 m), Faktor auf Hs. WSF58: die
     * ersten vier; seit WSF58b (--wsf58b) Gitter und Höhe: ist es die Auflösung oder die Nichtlinearität?
     */
    static final Object[][] E_VARIANTEN = {{"wie gebaut", 0.02, 0, 0, 1.0}, {"ohne Reibung (n = 0)", 0.0, 0, 0, 1.0}, {"Brechen ohne Kammkriterium (η > 0,5 d)", 0.02, 1, 0, 1.0},
            {"ohne Brechen", 0.02, 2, 0, 1.0}};
    static final Object[][] E_VARIANTEN_B = {{"weit (1 m)", 0.02, 0, 0, 1.0}, {"weit, Hs × 0,25", 0.02, 0, 0, 0.25}, {"fein (0,5 m)", 0.02, 0, 1, 1.0},
            {"fein, Hs × 0,25", 0.02, 0, 1, 0.25}};
    /** Seit WSF58c: der Begrenzer der Steigungen (Spalte 5: true = MC, θ = 2). */
    static final Object[][] E_VARIANTEN_C = {{"weit, θ 1,3 (wie gebaut)", 0.02, 0, 0, 1.0, false}, {"weit, Begrenzer MC (θ 2)", 0.02, 0, 0, 1.0, true},
            {"weit, θ 1,3, Hs × 0,25", 0.02, 0, 0, 0.25, false}, {"weit, MC (θ 2), Hs × 0,25", 0.02, 0, 0, 0.25, true}};
    static boolean wsf58b, wsf58c;
    /**
     * Seit WSF60 (Werkbuch Wellenstudio 22): alte Rekonstruktion (θ 1,3) gegen die Mischung (Spalte 6: true = alt, Loeser.rekAlt).
     * Prüfstein D6: an der Hanswarft neu höchstens 2 % der Höhe je Wellenlänge (Anpassung von ln Hs spät über 48–368 m).
     */
    static final Object[][] E_VARIANTEN_60 = {{"weit, alt (θ 1,3)", 0.02, 0, 0, 1.0, false, true}, {"weit, neu (Mischung)", 0.02, 0, 0, 1.0, false, false},
            {"weit, neu, Hs × 0,25", 0.02, 0, 0, 0.25, false, false}};
    static boolean wsf60;

    /**
     * Seit WSF58 A: Wohin geht die Energie der Wellen hinter der Erzeugungszone? Je Variante ein neues Fenster (weit), {@link #E_DAUER}
     * s Modellzeit nur Schritte des Studios (ohne Bild); alle {@link #E_PROBE} s die Felder des Lösers. Je Streifen von 32 m quer, in
     * der Mitte längs (ohne die Seitenbänder): Hs aus der Streuung über die Zeit (4 σ, je Zelle über die Proben, gemittelt) früh (20–60
     * s) und spät (80–120 s); Tiefe; Energiefluss F = ρ g σ² √(g h); Anteil der Proben ohne Dispersion (Brechen oder trocken in der
     * Nähe, dort Flachwasser mit Stoßfangen); Reibung D_f = ρ g n² |u|³ / h^{1/3} (Mittel). Dazu je Streifen ΔF/Δx gegen D_f.
     */
    static void energie(Buehne b, Szenen sz, String[] fa, int breite, int hoehe) throws Exception {
        Ansicht an = sz.ansicht(fa[1]);
        if (an == null && fa[1].equals(JAPSAND_RAND)) an = japsandRand(b, sz, fa);
        if (an == null) return;
        SeegangAbnahme.Fall c = SeegangAbnahme.einrichten(b, an, fa, breite, hoehe, A);
        Studiofenster sf = b.studio();
        sf.groesse = Studiofenster.Groesse.WEIT;
        sf.eigeneWerte = false;
        sf.an = true;
        Object[][] varianten = wsf60 ? E_VARIANTEN_60 : wsf58c ? E_VARIANTEN_C : wsf58b ? E_VARIANTEN_B : E_VARIANTEN;
        String[] zusammen = new String[varianten.length];
        // die Lage des Szenarios an diesem Ort (seit WSF58c: erst setzen; in WSF58b blieb das Szenario des vorigen Orts stehen)
        sf.szenario = null;
        sf.neuSetzen = true;
        for (int i = 0; i < 300 && sf.szenario == null; i++) b.studioSchritt(c.bl0, c.zt[0], DT);
        double[] szen = sf.szenario != null ? sf.szenario.clone() : null;
        for (int v = 0; v < varianten.length; v++) {
            String name = (String) varianten[v][0];
            double n = (Double) varianten[v][1];
            int br = (Integer) varianten[v][2];
            sf.groesse = (Integer) varianten[v][3] == 1 ? Studiofenster.Groesse.FEIN : Studiofenster.Groesse.WEIT;
            double hsF = (Double) varianten[v][4];
            // seit WSF58b: die Werte des Szenarios als eigene Werte, Hs mit dem Faktor
            sf.eigeneWerte = hsF != 1.0 && szen != null;
            if (sf.eigeneWerte) {
                sf.hs = hsF * szen[0];
                sf.tp = szen[1];
                sf.richtung = szen[2];
                sf.spreizung = 30;
                sf.wind = szen[3];
                sf.windRichtung = szen[4];
                sf.schwebstoff = szen[6];
            }
            sf.neuSetzen = true;
            int vor = sf.gesetzt;
            long w0 = System.nanoTime();
            for (int i = 0; i < 600 && sf.gesetzt == vor; i++) b.studioSchritt(c.bl0, c.zt[0], DT);
            Wellenstudio s = sf.studio();
            if (s == null || sf.gesetzt == vor) {
                A.info("Energie quer (WSF58, " + name + ")", "kein Fenster: " + sf.bericht);
                continue;
            }
            s.loeser.manning = n;
            s.loeser.brechenArt = br;
            s.loeser.begrenzerMC = varianten[v].length > 5 && (Boolean) varianten[v][5];
            if (varianten[v].length > 6) s.loeser.rekAlt = (Boolean) varianten[v][6];
            Ort o = s.ort;
            int nx = o.nx, ny = o.ny, ns = (int) Math.ceil(nx * o.dx / E_STREIFEN);
            double ly = ny * o.dy, seite = o.periodischY ? 0 : s.loeser.schwammY + 10;
            int j0 = (int) Math.floor(seite / o.dy), j1 = ny - j0;
            int nz = (j1 - j0) * nx;
            double[][] su = new double[2][nz], sq = new double[2][nz];
            int[] proben = new int[2];
            double[] dispAus = new double[ns], reib = new double[ns], tiefe = new double[ns];
            int[] zz = new int[ns];
            double naechste = E_FRUEH0;
            int gesamt = 0;
            // seit WSF58b: Zeitreihen im späten Fenster für das Spektrum – je Streifen 8 Zellen um die Mitte in 3 Zeilen
            int jm = ny / 2, reihen = 3, jeStreifen = 8, maxProben = (int) ((E_SPAET1 - E_SPAET0) / E_PROBE) + 4;
            float[][] reihe = new float[ns * reihen * jeStreifen][maxProben];
            int[] reiheZelle = new int[reihe.length];
            for (int st = 0; st < ns; st++)
                for (int r = 0; r < reihen; r++)
                    for (int e = 0; e < jeStreifen; e++) {
                        int i = Math.min(nx - 1, (int) (((st + 0.5) * E_STREIFEN) / o.dx) - jeStreifen / 2 + e);
                        int j = Math.max(j0, Math.min(j1 - 1, jm + (r - 1) * (int) (8 / o.dy)));
                        reiheZelle[(st * reihen + r) * jeStreifen + e] = j * nx + i;
                    }
            int spaet = 0;
            float[] zb = s.loeser.feld(Loeser.F_Z);
            int bilder = 0, bilderMax = (int) (4 * E_DAUER / DT);
            while (s.loeser.zeit < E_DAUER && bilder++ < bilderMax) {
                b.studioSchritt(c.bl0, c.zt[0], DT);
                if (sf.studio() != s) break;
                if (s.loeser.zeit < naechste) continue;
                naechste += E_PROBE;
                double t = s.loeser.zeit;
                int k = t >= E_FRUEH0 && t < E_FRUEH1 ? 0 : t >= E_SPAET0 && t <= E_SPAET1 + 1 ? 1 : -1;
                if (k < 0) continue;
                s.g.ruhe();
                float[] w = s.loeser.feld(Loeser.F_W), P = s.loeser.feld(Loeser.F_P), Q = s.loeser.feld(Loeser.F_Q), di = s.loeser.feld(Loeser.F_DISP);
                proben[k]++;
                gesamt++;
                if (k == 1 && spaet < maxProben) {
                    for (int q = 0; q < reihe.length; q++) reihe[q][spaet] = w[reiheZelle[q]];
                    spaet++;
                }
                for (int j = j0; j < j1; j++)
                    for (int i = 0; i < nx; i++) {
                        int cc = j * nx + i, q = (j - j0) * nx + i;
                        su[k][q] += w[cc];
                        sq[k][q] += (double) w[cc] * w[cc];
                        if (k == 1) {
                            int st = Math.min(ns - 1, (int) ((i + 0.5) * o.dx / E_STREIFEN));
                            double h = w[cc] - zb[cc];
                            if (h < 0.05) continue;
                            zz[st]++;
                            tiefe[st] += s.loeser.s - zb[cc];
                            if (di[cc] < 0.5f) dispAus[st]++;
                            double u = Math.hypot(P[cc], Q[cc]) / h;
                            reib[st] += 1025 * 9.81 * n * n * u * u * u / Math.cbrt(h);
                        }
                    }
            }
            // Hs je Streifen aus der Streuung über die Zeit
            double[][] hsS = new double[2][ns];
            int[][] nS = new int[2][ns];
            for (int k = 0; k < 2; k++) {
                if (proben[k] < 10) continue;
                for (int j = j0; j < j1; j++)
                    for (int i = 0; i < nx; i++) {
                        int cc = j * nx + i, q = (j - j0) * nx + i;
                        if (s.loeser.s - zb[cc] < 0.3) continue;
                        double m = su[k][q] / proben[k], var = Math.max(0, sq[k][q] / proben[k] - m * m);
                        int st = Math.min(ns - 1, (int) ((i + 0.5) * o.dx / E_STREIFEN));
                        hsS[k][st] += var;
                        nS[k][st]++;
                    }
                for (int st = 0; st < ns; st++) hsS[k][st] = nS[k][st] > 0 ? 4 * Math.sqrt(hsS[k][st] / nS[k][st]) : Double.NaN;
            }
            // seit WSF58b: Anteil der Varianz über 1,5 f_p (Oberwellen und kurzer Seegang) je Streifen, aus dem Periodogramm der Reihen
            double fp = 1 / s.tp, df = 1 / (spaet * E_PROBE);
            double[] hoch = new double[ns];
            for (int st = 0; st < ns; st++) {
                double ges = 0, ob = 0;
                for (int q = st * reihen * jeStreifen; q < (st + 1) * reihen * jeStreifen; q++) {
                    float[] x = reihe[q];
                    double m = 0;
                    for (int t = 0; t < spaet; t++) m += x[t];
                    m /= Math.max(1, spaet);
                    for (int kf = 1; kf <= spaet / 2; kf++) {
                        double re = 0, im = 0, om = 2 * Math.PI * kf / spaet;
                        for (int t = 0; t < spaet; t++) {
                            re += (x[t] - m) * Math.cos(om * t);
                            im += (x[t] - m) * Math.sin(om * t);
                        }
                        double p = re * re + im * im;
                        ges += p;
                        if (kf * df > 1.5 * fp) ob += p;
                    }
                }
                hoch[st] = ges > 0 ? ob / ges : Double.NaN;
            }
            StringBuilder tx = new StringBuilder();
            double[] F = new double[ns];
            for (int st = 0; st < ns; st++) {
                double d = zz[st] > 0 ? tiefe[st] / zz[st] : Double.NaN, sig = hsS[1][st] / 4;
                F[st] = 1025 * 9.81 * sig * sig * Math.sqrt(9.81 * Math.max(d, 0.05));
            }
            for (int st = 0; st < ns; st++) {
                double xi = (st + 0.5) * E_STREIFEN, d = zz[st] > 0 ? tiefe[st] / zz[st] : Double.NaN;
                double dF = st > 0 && st < ns - 1 ? (F[st + 1] - F[st - 1]) / (2 * E_STREIFEN) : Double.NaN;
                tx.append(f(" | %.0f m: d %.2f, Hs früh %.3f / spät %.3f, F %.0f W/m, −dF/dx %.2f W/m², Reibung %.2f W/m², ohne Dispersion %.1f %%, über 1,5 f_p %.0f %%",
                        xi, d, hsS[0][st], hsS[1][st], F[st], -dF, zz[st] > 0 ? reib[st] / zz[st] : Double.NaN, zz[st] > 0 ? 100 * dispAus[st] / zz[st] : Double.NaN, 100 * hoch[st]));
            }
            int a48 = Math.min(ns - 1, (int) (48 / E_STREIFEN)), a112 = Math.min(ns - 1, (int) (112 / E_STREIFEN)), a176 = Math.min(ns - 1, (int) (176 / E_STREIFEN));
            zusammen[v] = f("%s: Hs spät bei 48 m %.3f, bei %.0f m %.3f (%.0f %%), bei %.0f m %.3f (%.0f %%)", name, hsS[1][a48], (a112 + 0.5) * E_STREIFEN, hsS[1][a112],
                    100 * hsS[1][a112] / hsS[1][a48], (a176 + 0.5) * E_STREIFEN, hsS[1][a176], 100 * hsS[1][a176] / hsS[1][a48]);
            A.info("Energie quer (WSF58, " + name + ")", f("%s, Hs im Löser %.2f m, Tp %.1f s; Zone %.0f m, %d + %d Proben, Modellzeit %.0f s, Uhr %.0f s", o.nx * o.dx + " × " + o.ny * o.dy + " m zu " + o.dx + " m",
                    s.hs, s.tp, s.loeser.zone, proben[0], proben[1], s.loeser.zeit, (System.nanoTime() - w0) * 1e-9) + tx);
            // seit WSF60: Dämpfung je Wellenlänge aus der Anpassung von ln Hs (spät) über die Streifen von 48 bis 368 m, λ aus Tp und der
            // mittleren Tiefe dieser Streifen (Dispersion des Lösers)
            double fx = 0, fy = 0, fxx = 0, fxy = 0, dSum = 0;
            int fn = 0;
            for (int st = 0; st < ns; st++) {
                double xi = (st + 0.5) * E_STREIFEN, hs1 = hsS[1][st];
                if (xi < 48 || xi > 368 || !(hs1 > 0) || zz[st] == 0) continue;
                double y = Math.log(hs1);
                fx += xi; fy += y; fxx += xi * xi; fxy += xi * y; fn++;
                dSum += tiefe[st] / zz[st];
            }
            if (fn >= 3) {
                double al = -(fn * fxy - fx * fy) / (fn * fxx - fx * fx), dm = dSum / fn;
                double lam = 2 * Math.PI / com.dan.physics.boussinesq.Wellenfeld.wellenzahl(2 * Math.PI / s.tp, dm, s.loeser.dispTiefe);
                double jeLam = 1 - Math.exp(-al * lam);
                String t = f("%.2f %% je Wellenlänge (λ %.1f m bei mittlerer Tiefe %.2f m, %d Streifen)", 100 * jeLam, lam, dm, fn);
                zusammen[v] += "; " + t;
                if (wsf60 && fa[3].equals("hanswarft") && name.equals("weit, neu (Mischung)"))
                    A.pruefe(jeLam <= 0.02, "D6 Dämpfung je Wellenlänge, Hanswarft weit, neu (WSF60)", t, "≤ 2 %");
                else A.info("Dämpfung je Wellenlänge (WSF60, " + name + ")", t);
            }
        }
        A.info("Energie quer (WSF58), zusammen", String.join("; ", java.util.Arrays.stream(zusammen).filter(java.util.Objects::nonNull).toList()));
        sf.eigeneWerte = false;
        sf.groesse = Studiofenster.Groesse.WEIT;
        sf.an = false;
        b.studioSchritt(c.bl0, c.zt[0], DT);
    }

    static double median(java.util.Collection<Double> v) {
        if (v.isEmpty()) return Double.NaN;
        double[] a = v.stream().mapToDouble(Double::doubleValue).sorted().toArray();
        return a[a.length / 2];
    }

    /** Seit WSF52: Bit des alten Wegs für den Schaum über der Erzeugungszone (wasser.glsl, MESS_ZONE_ALT). */
    static final int MESS_ZONE_ALT = 262144;

    /**
     * Seit WSF52 A (B61): Weiß im Bild quer über den seeseitigen Rand – Bildpunkte auf dem Ruhewasser, längs außerhalb der
     * Seitenbänder, in vier Streifen: draußen (ξ −40 … 0 m), über der Erzeugungszone (0 … Zone), dahinter (Zone + 10 … + 50 m);
     * je Anteil weiß (L* über {@link #WEISS_L}). Werte: n und weiß je Streifen.
     */
    static int[] weissQuer(BufferedImage im, Blick bl, Studiofenster sf) {
        Ort o = sf.ort();
        Wellenstudio s = sf.studio();
        int[] r = new int[6];
        if (o == null || s == null) return r;
        double ly = o.ny * o.dy, seite = o.periodischY ? 0 : Math.max(0.5, s.bild.bandSeite), zone = s.loeser.zone;
        for (int y = 0; y < im.getHeight(); y += 2)
            for (int x = 0; x < im.getWidth(); x += 2) {
                double[] l = aufWasser(bl, o, s.wasserstand, x + 0.5, y + 0.5);
                if (l == null || l[1] < seite || l[1] > ly - seite) continue;
                int k = l[0] >= -40 && l[0] < 0 ? 0 : l[0] >= 0 && l[0] < zone ? 1 : l[0] >= zone + 10 && l[0] < zone + 50 ? 2 : -1;
                if (k < 0) continue;
                r[2 * k]++;
                if (weiss(im.getRGB(x, y))) r[2 * k + 1]++;
            }
        return r;
    }

    static String weissQuerText(int[] r, double zone) {
        return f("draußen (−40 … 0 m) %.1f %% von %d, Zone (0 … %.0f m) %.1f %% von %d, dahinter (%.0f … %.0f m) %.1f %% von %d",
                100.0 * r[1] / Math.max(1, r[0]), r[0], zone, 100.0 * r[3] / Math.max(1, r[2]), r[2], zone + 10, zone + 50, 100.0 * r[5] / Math.max(1, r[4]), r[4]);
    }

    /**
     * Seit WSF52 A: dasselbe Bild auf dem alten Weg (MESS_ZONE_ALT) und je beide das Weiß quer über den seeseitigen Rand.
     * Prüfstein, wo der Rand im Bild liegt (je Streifen ≥ 500 Punkte) und die App draußen Schaum zeigt (≥ 0,5 % weiß): über der
     * Zone 0,5- bis 2-mal so weiß wie draußen [G]; sonst nur gemessen.
     */
    static void seeRandSchaum(Buehne b, Blick bl, double t, BufferedImage mit, Studiofenster sf, String datei, String wo, boolean pruefen) throws Exception {
        Wellenstudio s = sf.studio();
        if (s == null || sf.ort() == null) return;
        com.dan.render.water.Wasserbild wb = b.wasserbild();
        int vor = wb.mess;
        BufferedImage alt;
        wb.mess = vor | MESS_ZONE_ALT;
        try {
            alt = speichere(b, bl, t, datei, wo + ", Schaum der App wie bis WSF26e (WSF52)");
        } finally {
            wb.mess = vor;
        }
        double zone = s.loeser.zone;
        int[] n = weissQuer(mit, bl, sf), a = weissQuer(alt, bl, sf);
        A.info("Weiß quer über den seeseitigen Rand (" + wo + ", WSF52)", "jetzt: " + weissQuerText(n, zone) + "; bis WSF26e: " + weissQuerText(a, zone));
        double fd = (double) n[1] / Math.max(1, n[0]), fz = (double) n[3] / Math.max(1, n[2]);
        boolean sichtbar = n[0] >= 500 && n[2] >= 500 && fd >= 0.005;
        double q = fz / Math.max(fd, 1e-9);
        // seit WSF26g Prüfstein nur im Blick nah auf den Rand (beide Streifen 60 … 200 m vor dem Auge). Im Blick der Ansicht lagen sie
        // am Rand des Japsands verschieden weit (draußen 95 … 135 m, Zone 19 … 95 m), und L* über 65 nimmt in der Ferne den Glanz des
        // Himmels mit (WSF26f: 0,21-mal, gefehlt); dort und von oben nur gemessen
        if (!pruefen) {
            A.info("Schaum über den seeseitigen Rand (WSF52, " + wo + ", nur gemessen)", sichtbar ? f("über der Zone %.1f %% weiß, draußen %.1f %%: %.2f-mal", 100 * fz, 100 * fd, q)
                    : f("draußen %d Punkte, %.1f %% weiß; Zone %d Punkte", n[0], 100 * fd, n[2]));
            return;
        }
        A.pruefe(!sichtbar || q >= 0.5 && q <= 2, "Schaum über den seeseitigen Rand (WSF52, " + wo + ")",
                sichtbar ? f("über der Zone %.1f %% weiß, draußen %.1f %%: %.2f-mal", 100 * fz, 100 * fd, q)
                        : f("nur gemessen (draußen %d Punkte, %.1f %% weiß; Zone %d Punkte)", n[0], 100 * fd, n[2]),
                "über der Zone 0,5- bis 2-mal so weiß wie draußen");
    }

    /**
     * Seit WSF53 A: woher der Schaum in den Seitenbändern kommt – je Band quer (Seite: 0 … Band, Streifen: Band … Band + 40 m,
     * Mitte: der Rest), seewärts ohne die Erzeugungszone + 10 m, landwärts bis 20 m vor das Ufer, nur Zellen über 0,3 m tief:
     * Tiefe im Mittel, Hs (4 σ je Streifen von 32 m quer, gemittelt), Anteil frisch über 0,3 und davon aus Schaumkronen,
     * Anteil brechend (B.w über 0,3), Anteil flach (|∇η| bis 0,02: dort setzt ws_feld.comp die Lage auf der Welle auf 1 = Kamm).
     */
    static String seitenband(Studiofenster sf) {
        Wellenstudio s = sf.studio();
        Ort o = sf.ort();
        if (s == null || o == null) return "kein Fenster";
        s.g.ruhe();
        float[] fe = s.feld.felder();
        int nx = o.nx, ny = o.ny;
        double ly = ny * o.dy, seite = Math.max(0.5, s.bild.bandSeite), x0 = s.loeser.zone + 10, x1 = Math.min(nx * o.dx, o.ufer - 20);
        if (o.periodischY) return "periodisch längs, keine Seitenbänder";
        String[] name = {"Seite (0 … " + Math.round(seite) + " m)", "Streifen (" + Math.round(seite) + " … " + Math.round(seite + 40) + " m)", "Mitte"};
        int streifen = Math.max(1, (int) Math.round(32 / o.dx));
        StringBuilder t = new StringBuilder();
        for (int r = 0; r < 3; r++) {
            int n = 0, fr = 0, kr = 0, br = 0, fl = 0, frK = 0, al = 0;
            double tiefe = 0, hsSumme = 0, hsGewicht = 0, strom = 0, sFrisch = 0, sAlt = 0;
            for (int i0 = 0; i0 < nx; i0 += streifen) {
                double su = 0, sq = 0;
                int m = 0;
                for (int j = 0; j < ny; j++) {
                    double ze = (j + 0.5) * o.dy, a = Math.min(ze, ly - ze);
                    int rr = a <= seite ? 0 : a <= seite + 40 ? 1 : 2;
                    if (rr != r) continue;
                    for (int i = i0; i < Math.min(nx, i0 + streifen); i++) {
                        double xi = (i + 0.5) * o.dx;
                        if (xi < x0 || xi > x1) continue;
                        int c = j * nx + i;
                        float w = fe[16 * c], z = fe[16 * c + 1], h = fe[16 * c + 10];
                        if (!(h > 0.3f)) continue;
                        n++;
                        m++;
                        su += w;
                        sq += (double) w * w;
                        tiefe += s.wasserstand - z;
                        if (fe[16 * c + 4] > 0.3f) {
                            fr++;
                            if (fe[16 * c + 6] - 1f >= 0.5f) kr++;
                        }
                        if (fe[16 * c + 7] > 0.3f) br++;
                        if (Math.hypot(fe[16 * c + 2], fe[16 * c + 3]) <= 0.02) fl++;
                        // seit WSF57: Strömung (Betrag der Geschwindigkeit), Schaum aus Schaumkronen, alter Schaum, Mittel frisch/alt
                        strom += Math.hypot(fe[16 * c + 8], fe[16 * c + 9]);
                        if (fe[16 * c + 4] > 0.3f && fe[16 * c + 6] - 1f >= 0.5f) frK++;
                        if (fe[16 * c + 5] > 0.3f) al++;
                        sFrisch += fe[16 * c + 4];
                        sAlt += fe[16 * c + 5];
                    }
                }
                if (m >= 50) {
                    double mw = su / m;
                    hsSumme += m * 4 * Math.sqrt(Math.max(0, sq / m - mw * mw));
                    hsGewicht += m;
                }
            }
            if (t.length() > 0) t.append("; ");
            if (n < 50) {
                t.append(name[r]).append(": zu wenig Wasser");
                continue;
            }
            t.append(f("%s: Tiefe %.2f m, Hs %.2f m, frisch %.1f %% (davon aus Schaumkronen %.0f %%; frisch aus Schaumkronen %.1f %%), brechend %.1f %%, flach %.0f %%, Strömung %.2f m/s, alt über 0,3 %.1f %%, Mittel frisch %.3f / alt %.3f (%d Zellen)",
                    name[r], tiefe / n, hsGewicht > 0 ? hsSumme / hsGewicht : Double.NaN, 100.0 * fr / n, 100.0 * kr / Math.max(1, fr), 100.0 * frK / n, 100.0 * br / n, 100.0 * fl / n,
                    strom / n, 100.0 * al / n, sFrisch / n, sAlt / n, n));
        }
        return f("ξ %.0f … %.0f m; ", x0, x1) + t;
    }

    /**
     * Seit WSF54 A: Profil quer zum Ufer in der Mitte längs (ohne die Seitenbänder) je Streifen von 32 m: Tiefe am Ruhewasser,
     * Hs (4 σ), Hs/d, Anteil brechend im Löser (B.w über 0,3), frischer Schaum aus dem Brechen (nicht aus Schaumkronen), und im
     * Bild der Ansicht das Weiß ohne Studio (Brandung der App) und mit Studio, je Bildpunkt auf dem Ruhewasser dieses Streifens.
     * Dazu, von See her, wo der Löser zu brechen beginnt (brechend ab 2 %) und wo die App weiß wird (ab 5 %) [G].
     */
    static String profilQuer(Studiofenster sf, BufferedImage ohne, BufferedImage mit, Blick bl) {
        Wellenstudio s = sf.studio();
        Ort o = sf.ort();
        if (s == null || o == null) return "kein Fenster";
        s.g.ruhe();
        float[] fe = s.feld.felder();
        int nx = o.nx, ny = o.ny;
        double ly = ny * o.dy, seite = o.periodischY ? 0 : Math.max(0.5, s.bild.bandSeite), ws = s.wasserstand;
        int streifen = Math.max(1, (int) Math.round(32 / o.dx)), ns = (nx + streifen - 1) / streifen;
        double[] tiefe = new double[ns], hs = new double[ns];
        int[] n = new int[ns], br = new int[ns], fb = new int[ns], pn = new int[ns], po = new int[ns], pm = new int[ns];
        for (int k = 0; k < ns; k++) {
            double su = 0, sq = 0;
            for (int j = 0; j < ny; j++) {
                double ze = (j + 0.5) * o.dy;
                if (ze < seite || ze > ly - seite) continue;
                for (int i = k * streifen; i < Math.min(nx, (k + 1) * streifen); i++) {
                    int c = j * nx + i;
                    float w = fe[16 * c], z = fe[16 * c + 1], h = fe[16 * c + 10];
                    if (!(h > 0.05f)) continue;
                    n[k]++;
                    su += w;
                    sq += (double) w * w;
                    tiefe[k] += ws - z;
                    if (fe[16 * c + 7] > 0.3f) br[k]++;
                    if (fe[16 * c + 4] > 0.3f && fe[16 * c + 6] - 1f < 0.5f) fb[k]++;
                }
            }
            if (n[k] > 0) {
                double m = su / n[k];
                tiefe[k] /= n[k];
                hs[k] = 4 * Math.sqrt(Math.max(0, sq / n[k] - m * m));
            }
        }
        double lx = nx * o.dx;
        for (int y = 0; y < mit.getHeight(); y += 2)
            for (int x = 0; x < mit.getWidth(); x += 2) {
                double[] l = aufWasser(bl, o, ws, x + 0.5, y + 0.5);
                if (l == null || l[0] < 0 || l[0] >= lx || l[1] < seite || l[1] > ly - seite) continue;
                int k = Math.min(ns - 1, (int) (l[0] / (streifen * o.dx)));
                pn[k]++;
                if (ohne != null && weiss(ohne.getRGB(x, y))) po[k]++;
                if (weiss(mit.getRGB(x, y))) pm[k]++;
            }
        StringBuilder t = new StringBuilder();
        int kL = -1, kA = -1;
        double zone = s.loeser.zone;
        for (int k = 0; k < ns; k++) {
            double xi = (k + 0.5) * streifen * o.dx;
            if (n[k] < 50) {
                t.append(f(" | %.0f m trocken", xi));
                continue;
            }
            double fbr = (double) br[k] / n[k], wo = pn[k] >= 200 ? (double) po[k] / pn[k] : Double.NaN, wm = pn[k] >= 200 ? (double) pm[k] / pn[k] : Double.NaN;
            if (kL < 0 && xi > zone + 10 && fbr >= 0.02) kL = k;
            if (kA < 0 && wo >= 0.05) kA = k;
            t.append(f(" | %.0f m: d %.2f, Hs %.2f, Hs/d %.2f, brechend %.1f %%, Schaum aus Brechen %.1f %%, weiß ohne %s / mit %s",
                    xi, tiefe[k], hs[k], hs[k] / Math.max(tiefe[k], 0.05), 100 * fbr, 100.0 * fb[k] / n[k],
                    Double.isNaN(wo) ? "–" : f("%.1f %%", 100 * wo), Double.isNaN(wm) ? "–" : f("%.1f %%", 100 * wm)));
        }
        String beginn = (kL < 0 ? "Löser bricht nirgends ab 2 %" : f("Löser bricht ab ξ %.0f m (d %.2f m, Hs/d %.2f)", (kL + 0.5) * streifen * o.dx, tiefe[kL], hs[kL] / Math.max(tiefe[kL], 0.05)))
                + "; " + (kA < 0 ? "App ohne Studio nirgends ab 5 % weiß (im Bild)" : f("App weiß ab ξ %.0f m (d %.2f m, Hs/d im Löser %.2f)", (kA + 0.5) * streifen * o.dx, tiefe[kA], hs[kA] / Math.max(tiefe[kA], 0.05)));
        return beginn + t;
    }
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
