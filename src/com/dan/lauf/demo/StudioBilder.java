package com.dan.lauf.demo;

import com.dan.core.gpu.Geraet;
import com.dan.core.raum.Blick;
import com.dan.render.wellenstudio.Ansicht;
import com.dan.render.wellenstudio.Ort;
import com.dan.lauf.Wellenstudio;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Standbilder des Wellenstudios ohne Fenster (Wellenstudio WS1–WS3): je Ansicht die Lage des Referenzfotos rechnen,
 * vorlaufen lassen und ein Bild neben dem Foto ablegen ({@code <aus>/WS_<n>.png}).
 * <p>
 * Aufruf: {@code StudioBilder <Ordner der Referenzbilder> <Ausgabe> [nx ny dx] [Vorlauf s] [Ansichten, z. B. 0,2]}
 */
public final class StudioBilder {
    public static void main(String[] args) throws Exception {
        File ref = new File(args.length > 0 ? args[0] : "docs/img"), aus = new File(args.length > 1 ? args[1] : "docs/status");
        int nx = args.length > 2 ? Integer.parseInt(args[2]) : 512, ny = args.length > 3 ? Integer.parseInt(args[3]) : 512;
        double dx = args.length > 4 ? Double.parseDouble(args[4]) : 1.0, vor = args.length > 5 ? Double.parseDouble(args[5]) : 150;
        String wahl = args.length > 6 ? args[6] : "";
        int breite = Integer.getInteger("studio.breite", 1280);
        aus.mkdirs();
        try (Geraet g = new Geraet()) {
            Wellenstudio st = null;
            String stOrt = null;
            try {
                for (int k = 0; k < Ansicht.ALLE.size(); k++) {
                    if (!wahl.isEmpty() && !(("," + wahl + ",").contains("," + k + ","))) continue;
                    Ansicht an = Ansicht.ALLE.get(k);
                    // seit WS5c je Ansicht ihr Ort (gerader oder steiler Strand); ein neues Studio, wenn er wechselt
                    if (st == null || !an.ort().equals(stOrt)) {
                        if (st != null) st.close();
                        st = new Wellenstudio(g, an.ortBauen(nx, ny, dx), breite, breite * 9 / 16);
                        stOrt = an.ort();
                    }
                    Ort ort = st.ort;
                    long t0 = System.nanoTime();
                    st.lage(an);
                    // seit WS4c2: Versuch ohne neue Ansicht – andere Stunde (studio.stunde) für alle Ansichten dieses Aufrufs
                    if (System.getProperty("studio.stunde") != null) st.stunde = Double.parseDouble(System.getProperty("studio.stunde"));
                    if (System.getProperty("studio.wind") != null) st.wind = Double.parseDouble(System.getProperty("studio.wind"));   // seit WS4c3
                    // seit WS4b2 (Versuch): andere Wolken für Ansichten mit Wolken (studio.wolken = Art,Bedeckung,hoch,Basis,Obergrenze) und
                    // höchstens so viele Meter je Schritt durch die Wolken (studio.wolkenweg, 0 aus)
                    String wv = System.getProperty("studio.wolken", "");
                    if (!wv.isBlank() && an.wolken().an()) {
                        String[] t = wv.split(",");
                        boolean frei = t.length > 5 ? t[5].trim().equals("1") : an.wolken().sonneFrei();
                        st.wolken(new Ansicht.Wolken(Double.parseDouble(t[1]), Integer.parseInt(t[0]), Double.parseDouble(t[2]), Double.parseDouble(t[3]),
                                Double.parseDouble(t[4]), 0, frei));
                        System.out.printf("  Wolken (Versuch): Art %s, Bedeckung %s, hoch %s, Basis %s m, Obergrenze %s m, Sonne frei %b%n", t[0], t[1], t[2], t[3], t[4], frei);
                    }
                    st.wetter.wegJeSchritt = Integer.getInteger("studio.wolkenweg", 0);
                    // seit WS4f (Werkbuch Wellenstudio 25): Versuche für den ganzen Lauf – Walze wie bis WS4e (studio.walze=alt); seit
                    // WS4g ist die Trübe der Brandung aus (WSF71 A), studio.truebe=an schaltet sie für Versuche ein
                    st.feld.walzeNach = "alt".equals(System.getProperty("studio.walze")) ? 0 : 1;
                    st.feld.truebeQuelle = "an".equals(System.getProperty("studio.truebe")) ? 1 / 1.5 : 0;
                    // seit WS4h (WSF74 A): Laufrichtung des Seegangs je Ansicht, studio.richtung = k:Grad (gegen +ξ, positiv längs +ζ,
                    // im Bild nach rechts); bricht die Welle schräg an, läuft der Bruch längs des Kamms. Vorgabe 0 (senkrecht zur Küste)
                    st.richtung = an.richtung();                                  // seit WS4i: Vorgabe der Ansicht (Wellen 4: −8°)
                    for (String rv : System.getProperty("studio.richtung", "").split(",")) {
                        String[] kv = rv.trim().split(":");
                        if (kv.length == 2 && Integer.parseInt(kv[0].trim()) == k) st.richtung = Double.parseDouble(kv[1].trim());
                    }
                    st.feld.kappenRichtung = st.richtung;
                    if (st.richtung != 0) System.out.printf(java.util.Locale.GERMANY, "  Seegang %.0f° schräg zur Küste (studio.richtung)%n", st.richtung);
                    st.loeser.anfang();
                    st.feld.neu();
                    st.seegang();
                    st.vorlauf(vor);
                    // seit WS3f: läuft der Löser aus dem Ruder? (NaN oder Spiegel mehr als 4 Hs vom Ruhewasser)
                    {
                        float[] w = st.loeser.feld(4), zb = st.loeser.feld(0);
                        int schlecht = 0;
                        for (int c = 0; c < w.length; c++) {
                            if (!Float.isFinite(w[c])) schlecht++;
                            else if (w[c] - zb[c] > 1e-3 && Math.abs(w[c] - st.wasserstand) > 4 * an.hs()) schlecht++;   // nur nasse Zellen (WS3g)
                        }
                        if (schlecht > 0) System.out.printf("INSTABIL %s: %d Zellen (NaN oder |η| > 4 Hs)%n", an.name(), schlecht);
                        else System.out.printf("stabil %s nach %.0f s%n", an.name(), vor);
                    }
                    String pfx0 = System.getProperty("studio.praefix", "WS_");
                    // seit WS4e: das Bild nach dem Vorlauf, vor einer Suche (studio.auchVorher = Liste der Ansichten), zum Vergleich
                    if (inListe("studio.auchVorher", k)) {
                        BufferedImage rv = an.referenz() == null ? null : foto(ref, an.referenz());
                        int hv = rv != null ? (int) Math.round((double) breite * rv.getHeight() / rv.getWidth()) : breite * 9 / 16;
                        BufferedImage bv = st.standbild(an.blick(ort), breite, hv);
                        BufferedImage tv = tafel(rv, bv, an, st);
                        if (rv != null) farbe(tv, rv, bv, k, an.name() + " (vor der Suche)", new File(aus, pfx0 + k + "_vorher_farbe.csv"));
                        ImageIO.write(tv, "png", new File(aus, pfx0 + k + "_vorher.png"));
                        System.out.println("  vor der Suche -> " + new File(aus, pfx0 + k + "_vorher.png"));
                    }
                    // seit WS4e (WSF66 B, WSF67 B): Stand und Augenblick, in denen im Feld „Wasser“ Wasser vor einer brechenden Welle liegt
                    Ansicht anB = an;
                    if (inListe("studio.feld", k)) {
                        BufferedImage rf = an.referenz() == null ? null : foto(ref, an.referenz());
                        anB = feldSuche(st, an, ort, k, Double.parseDouble(System.getProperty("studio.feld.bis", "45")), vor,
                                rf == null ? 16.0 / 9 : (double) rf.getWidth() / rf.getHeight());
                    }
                    // seit WS5g (WSF18 A): für Ansichten in studio.moment den Augenblick suchen, in dem vor der Kamera (10–32 m
                    // seewärts, ± 12 m quer) eine Welle hoch und steil steht: Kamm über 0,45 Hs und Front steiler als 0,35
                    if (("," + System.getProperty("studio.moment", "") + ",").contains("," + k + ",")) moment(st, an, ort, 40);
                    // seit WS4c1 (WSF22 A): der Augenblick, in dem die Welle gerade bricht (Lippe weiß, Front noch grün), im Blickfeld
                    if (("," + System.getProperty("studio.brechen", "") + ",").contains("," + k + ",")) {
                        BufferedImage rb = an.referenz() == null ? null : foto(ref, an.referenz());
                        brechMoment(st, an, ort, 60, rb == null ? 16.0 / 9 : (double) rb.getWidth() / rb.getHeight());
                        // seit WS4b2 (WSF28): so viele Sekunden nach dem Augenblick (der Schaum der Lippe braucht Zeit; Wellen 5 in WS4b1
                        // brach 1,2 s nach dem Vorlauf, im Bild ein dunkler Buckel ohne weißen Kamm)
                        // studio.brechen.nach: eine Zahl für alle oder je Ansicht „k:s“, z. B. 4:0.8
                        double nach = 0;
                        for (String nv : System.getProperty("studio.brechen.nach", "0").split(",")) {
                            String[] kv = nv.trim().split(":");
                            if (kv.length == 1 && !kv[0].isBlank()) nach = Double.parseDouble(kv[0]);
                            else if (kv.length == 2 && Integer.parseInt(kv[0].trim()) == k) nach = Double.parseDouble(kv[1]);
                        }
                        if (nach > 0) {
                            st.vorlauf(nach);
                            System.out.printf("  Bild %.1f s nach dem Augenblick%n", nach);
                        }
                    }
                    double tLauf = (System.nanoTime() - t0) * 1e-9;
                    BufferedImage refBild = an.referenz() == null ? null : foto(ref, an.referenz());
                    int h = refBild != null ? (int) Math.round((double) breite * refBild.getHeight() / refBild.getWidth()) : breite * 9 / 16;
                    Blick b = anB.blick(ort);                                     // seit WS4e der Stand der Feldsuche
                    b.richtung += Double.parseDouble(System.getProperty("studio.drehen", "0"));   // seit WS4c2: Blick gedreht (Grad, Versuch)
                    BufferedImage bild = st.standbild(b, breite, h);
                    final double evBild = st.rahmen.belichtung.ev();            // seit WS4f3: für die Varianten mit gehaltener Belichtung
                    System.out.printf("  %s, helles Perzentil %.0f cd/m²%n", st.rahmen.belichtung, st.rahmen.belichtung.spitze());   // seit WS5a
                    double tBild = (System.nanoTime() - t0) * 1e-9 - tLauf;
                    BufferedImage tafel = tafel(refBild, bild, an, st);
                    if (refBild != null) farbe(tafel, refBild, bild, k, an.name(), new File(aus, System.getProperty("studio.praefix", "WS_") + "farbe_" + k + ".csv"));
                    if (an.wolken().an()) rauschenAusgeben(bild, an.name() + (st.wetter.mitteln ? "" : " (ohne Mittel)"), st);   // seit WS4e
                    File f = new File(aus, System.getProperty("studio.praefix", "WS_") + k + ".png");
                    ImageIO.write(tafel, "png", f);
                    // seit WS4c1 (WSF21 A): Licht messen – Kette Szene → Bild je Feld, HDR-Bild und Himmelsbogen zur Sonne als Rohdaten
                    boolean licht = ("," + System.getProperty("studio.licht", "") + ",").contains("," + k + ",");
                    File roh = new File(System.getProperty("studio.roh", aus.getPath()));
                    String pfx = System.getProperty("studio.praefix", "WS_");
                    double[][] ketteBild = null;                                  // seit WS4g: je Feld Y der Szene und Y fürs Foto
                    if (licht) {
                        ketteBild = AbendlichtMessung.kette(st, refBild, k < FELD_NAMEN.length ? FELD_NAMEN[k] : null, k < FELDER.length ? FELDER[k] : null);
                        AbendlichtMessung.ablegen(st, b, roh, pfx + "hdr_" + k);
                        Blick mb = AbendlichtMessung.bogen(st, b);
                        BufferedImage bb = st.standbild(mb, breite, breite * 3 / 4);
                        ImageIO.write(bb, "png", new File(aus, pfx + "bogen_" + k + ".png"));
                        AbendlichtMessung.ablegen(st, mb, roh, pfx + "hdr_bogen_" + k);
                    }
                    System.out.printf("%s: Vorlauf %.0f s Modellzeit in %.1f s, Bild in %.1f s, dt %.4f s -> %s%n", an.name(), vor, tLauf, tBild, st.dt(), f);
                    // seit WSF26 (Werkbuch Wellenstudio 16): Bildfolge der Lippe nach dem Augenblick des Brechens, studio.lippenfolge =
                    // Sekunden danach (z. B. 0.3,0.5,0.7,0.9); je Bild die Kämme mit Lippe und ihr größter Fortschritt p
                    String lf = System.getProperty("studio.lippenfolge", "");
                    if (!lf.isBlank() && ("," + System.getProperty("studio.brechen", "") + ",").contains("," + k + ",")) {
                        double schon = 0;
                        for (String sx : lf.split(",")) {
                            double ziel = Double.parseDouble(sx.trim());
                            if (ziel > schon) st.vorlauf(ziel - schon);
                            schon = Math.max(schon, ziel);
                            BufferedImage bl2 = st.standbild(b, breite, h);
                            File fl = new File(aus, System.getProperty("studio.praefix", "WS_") + k + String.format(java.util.Locale.ROOT, "_lippe_%03.0f.png", 100 * ziel));
                            ImageIO.write(tafel(refBild, bl2, an, st), "png", fl);
                            st.g.ruhe();
                            float[] km = st.feld.kaemme();
                            int n = 0, mitLippe = 0;
                            double pM = 0, aM = 0;
                            for (int q = 0; q < km.length / 12; q++) {
                                if (km[12 * q + 7] < 0.5f) continue;
                                n++;
                                if (km[12 * q + 11] > 0.03f) {
                                    mitLippe++;
                                    pM = Math.max(pM, km[12 * q + 9]);
                                    aM = Math.max(aM, km[12 * q + 8]);
                                }
                            }
                            System.out.printf("  Lippe %.1f s nach dem Augenblick: %d Kämme, %d mit Lippe, größtes p %.2f, größtes Alter %.2f s -> %s%n", ziel, n, mitLippe, pM, aM, fl);
                        }
                    }
                    // Profil (seit WS3a); seit WS3e für mehrere Ansichten: studio.profil = true (nur Wellen 1) oder Liste wie 0,1
                    String pr = System.getProperty("studio.profil", "");
                    if (pr.equals("true") ? k == 0 : ("," + pr + ",").contains("," + k + ",")) {
                        File fp = new File(aus, System.getProperty("studio.praefix", "WS_") + "profil_" + k + ".csv");
                        profil(st, ort, 30, fp, an.name());
                    }
                    // seit WS1i: dasselbe Bild mit je einer Schicht aus (Eigenschaft studio.ohne = gischt,gelaende,kurz,schaum), zur
                    // Suche nach Fehlern im Bild; „schaum“ macht den Schaum schwarz statt ihn wegzulassen (man sieht, wo er liegt)
                    for (String sch : System.getProperty("studio.ohne", "").split(",")) {
                        if (sch.isBlank()) continue;
                        boolean gi = st.bild.gischtAn, ge = st.bild.gelaendeAn, ku = st.rahmen.kurve;
                        double fk = st.bild.faktorKurz, as = st.bild.albedoSchaum, sk = st.himmel.sichtKm, bl = st.rahmen.belichtung.blenden,
                                sa = st.rahmen.saettigung;
                        double[] wb = st.rahmen.weiss.clone();
                        boolean sl = st.rahmen.belichtung.spitzlicht, wo = st.wetter.an, mi = st.wetter.mitteln;
                        double tb = st.bild.truebeBild;
                        boolean la = st.bild.lippeAn, wa = st.bild.walzeAus, sd = st.bild.schaumDeckeAus;
                        int slicht = st.bild.schaumLicht;
                        double vbl = st.rahmen.verlaufBlenden;
                        int ww = st.wetter.wegJeSchritt;
                        double evV = evBild;                                              // seit WS4g: Belichtung der Variante
                        switch (sch.trim()) {
                            case "gischt" -> st.bild.gischtAn = false;
                            case "gelaende" -> st.bild.gelaendeAn = false;
                            case "kurz" -> st.bild.faktorKurz = 0;
                            case "schaum" -> st.bild.albedoSchaum = 0;
                            case "kurve" -> st.rahmen.kurve = false;                      // seit WS4a2: linear, nur Belichtung
                            case "dunst" -> st.himmel.sichtKm = 80;                       // seit WS4a2: klare Luft (Sicht 80 statt 30 km)
                            case "wolken" -> {                                            // seit WS4b: ohne das Wetterbild; nur wo die Ansicht Wolken hat
                                if (!an.wolken().an()) continue;
                                st.wetter.an = false;
                            }
                            case "truebe" -> st.bild.truebeBild = 0;                     // seit WS4f: ohne die Trübe der Brandung im Bild
                            // seit WS4g (WSF72 A): je Schicht aus – Lippe (ws_lippe), Walze (Hebung und Bild), flache Schaumdecke
                            case "lippe" -> st.bild.lippeAn = false;
                            case "walze" -> st.bild.walzeAus = true;
                            case "schaumdecke" -> st.bild.schaumDeckeAus = true;
                            case "verlauf" -> {                                           // seit WS4h (WSF75 A): ohne den Verlaufsfilter
                                if (vbl == 0) continue;
                                st.rahmen.verlaufBlenden = 0;
                            }
                            case "licht1", "licht2", "licht3", "licht4" -> st.bild.schaumLicht = sch.trim().charAt(5) - '0';   // seit WS4h (WSF76 A)
                            case "angleich" -> {                                          // seit WS4g (WSF73 A): Belichtung wie das Foto
                                // belichtet so, dass das Feld studio.angleich.feld (Vorgabe 1, „Wasser“) im Mittel die Leuchtdichte hat,
                                // die das Foto dort bräuchte (Kette, nur mit studio.licht); dazu das Weiß bei dieser Belichtung
                                int fi = Integer.getInteger("studio.angleich.feld", 1);
                                if (ketteBild == null || fi >= ketteBild.length || ketteBild[fi] == null || !(ketteBild[fi][0] > 0) || !(ketteBild[fi][1] > 0)) {
                                    System.out.println("  angleich: keine Kette (studio.licht) für dieses Feld – übersprungen");
                                    continue;
                                }
                                double d = Math.log(ketteBild[fi][1] / ketteBild[fi][0]) / Math.log(2);
                                evV = evBild + d;
                                System.out.printf(java.util.Locale.GERMANY, "  angleich: Belichtung %+.2f Blenden, damit %s wie im Foto (Szene Y %.0f, fürs Foto %.0f)%n",
                                        d, FELD_NAMEN[k][fi], ketteBild[fi][0], ketteBild[fi][1]);
                            }
                            case "wolkenmittel" -> {                                      // seit WS4e: je Bild für sich, wie bis WS4b (Sprenkel)
                                if (!an.wolken().an()) continue;
                                st.wetter.mitteln = false;
                            }
                            case "wolkenweg" -> {                                         // seit WS4b2: Schritte wie in der App (Sprenkel)
                                if (!an.wolken().an() || ww == 0) continue;
                                st.wetter.wegJeSchritt = 0;
                            }
                            case "fotograf" -> st.rahmen.belichtung.spitzlicht = false;   // seit WS5a: Messung nach dem Mittel wie bisher
                            case "abzug" -> {                                             // seit WS4a3: ohne Korrektur und Sättigung
                                st.rahmen.belichtung.blenden = 0;
                                st.rahmen.saettigung = 1;
                                st.rahmen.weiss = new double[] {1, 1, 1};                // seit WS4d auch ohne Weißabgleich
                            }
                            default -> { continue; }
                        }
                        long tv = System.nanoTime();
                        // seit WS4f2: bei schwarzem Schaum und ohne Trübe die Belichtung des Bilds halten (Befund B104: das Bild mit
                        // schwarzem Schaum war heller belichtet, die Deckung maß 0)
                        boolean halte = java.util.Set.of("schaum", "truebe", "lippe", "walze", "schaumdecke", "angleich", "licht1", "licht2", "licht3", "licht4")
                                .contains(sch.trim());   // Liste seit WS4g, licht seit WS4h
                        // seit WS4f3 (Befund B106): die Belichtung des Bilds selbst setzen – mit studio.licht stand nach dem Bogen
                        // (AbendlichtMessung) dessen Belichtung, WS4f2 hielt bei Wellen 3 0,85 Blenden zu dunkel
                        if (halte) st.rahmen.belichtung.setze(evV);
                        st.rahmen.belichtung.halten = halte;
                        BufferedImage b2;
                        try { b2 = st.standbild(b, breite, h); } finally { st.rahmen.belichtung.halten = false; }
                        String nv = System.getProperty("studio.praefix", "WS_") + k + "_ohne_" + sch.trim();
                        File f2 = new File(aus, nv + ".png");
                        // seit WS4a2 als Tafel mit Farbvergleich
                        BufferedImage t2 = tafel(refBild, b2, an, st);
                        if (refBild != null) farbe(t2, refBild, b2, k, an.name() + " ohne " + sch.trim(), new File(aus, nv + "_farbe.csv"));
                        if (an.wolken().an()) rauschenAusgeben(b2, an.name() + " ohne " + sch.trim(), st);   // seit WS4e
                        if (sch.trim().equals("schaum")) {                                                    // seit WS4f (WSF68 A)
                            schaumDeckung(bild, b2, k, "Schaum deckt (Bild gegen schwarzen Schaum)");
                            weissAnteil(refBild, bild, k);                                                    // seit WS4f2
                        }
                        // seit WS4g (WSF72 A): Anteil je Feld, den die Schicht ändert (Bild gegen Bild ohne sie, Luma um mehr als 8)
                        if (java.util.Set.of("lippe", "walze", "schaumdecke").contains(sch.trim()))
                            schaumDeckung(bild, b2, k, "Schicht " + sch.trim() + " ändert (Bild gegen ohne)");
                        // seit WS4g (WSF73 A): bei der Belichtung wie das Foto dasselbe mit schwarzem Schaum; Helligkeit des Weiß je Feld
                        if (sch.trim().equals("angleich") && refBild != null) {
                            st.bild.albedoSchaum = 0;
                            st.rahmen.belichtung.setze(evV);
                            st.rahmen.belichtung.halten = true;
                            BufferedImage b3;
                            try { b3 = st.standbild(b, breite, h); } finally { st.rahmen.belichtung.halten = false; st.bild.albedoSchaum = as; }
                            ImageIO.write(tafel(refBild, b3, an, st), "png", new File(aus, nv + "_schwarz.png"));
                            schaumHell(b2, b3, refBild, k);
                            st.rahmen.belichtung.setze(evV);                              // die Kette unten gilt für das Bild b2
                        }
                        ImageIO.write(t2, "png", f2);
                        if (licht) {                                                      // seit WS4c1: auch je Variante
                            AbendlichtMessung.kette(st, refBild, k < FELD_NAMEN.length ? FELD_NAMEN[k] : null, k < FELDER.length ? FELDER[k] : null);
                            AbendlichtMessung.ablegen(st, b, roh, nv.replace(pfx + k, pfx + "hdr_" + k));
                            if (sch.trim().equals("dunst")) {
                                Blick mb = AbendlichtMessung.bogen(st, b);
                                st.standbild(mb, breite, breite * 3 / 4);
                                AbendlichtMessung.ablegen(st, mb, roh, pfx + "hdr_bogen_" + k + "_ohne_dunst");
                            }
                        }
                        System.out.printf("  (%.1f s)%n", (System.nanoTime() - tv) * 1e-9);
                        System.out.println("  ohne " + sch.trim() + " -> " + f2);
                        st.bild.gischtAn = gi;
                        st.bild.gelaendeAn = ge;
                        st.bild.faktorKurz = fk;
                        st.bild.albedoSchaum = as;
                        st.rahmen.kurve = ku;
                        st.himmel.sichtKm = sk;
                        st.rahmen.belichtung.blenden = bl;
                        st.rahmen.saettigung = sa;
                        st.rahmen.weiss = wb;
                        st.rahmen.belichtung.spitzlicht = sl;
                        st.wetter.an = wo;
                        st.wetter.wegJeSchritt = ww;
                        st.wetter.mitteln = mi;
                        st.bild.truebeBild = tb;
                        st.bild.lippeAn = la;
                        st.bild.walzeAus = wa;
                        st.bild.schaumDeckeAus = sd;
                        st.bild.schaumLicht = slicht;
                        st.rahmen.verlaufBlenden = vbl;
                    }
                }
            } finally {
                if (st != null) st.close();
            }
        }
    }

    /**
     * Felder für den Farbvergleich (seit WS4a), je Ansicht (Index wie {@link Ansicht#ALLE}) Name und Rechteck relativ zum Bild
     * (x0, y0, x1, y1). Erster Wurf nach dem Aufbau der Fotos; die Rahmen stehen in der Tafel, damit man sieht, ob sie passen.
     */
    static final String[][] FELD_NAMEN = {
        {"Himmel", "Wasser vorn", "Sand/Auflauf"},
        {"Himmel blau", "Brandung", "Auflauf"},
        {"Himmel", "Wasser", "Brecher"},
        {"Himmel", "Front (grün)", "Schaum vorn"},
        {"Himmel", "Wasser", "Brecher"},
    };
    static final double[][][] FELDER = {
        {{0.25, 0.02, 0.75, 0.10}, {0.25, 0.64, 0.75, 0.74}, {0.25, 0.92, 0.75, 0.98}},
        {{0.25, 0.30, 0.75, 0.42}, {0.25, 0.55, 0.75, 0.62}, {0.25, 0.86, 0.75, 0.94}},
        {{0.25, 0.03, 0.75, 0.15}, {0.25, 0.60, 0.75, 0.75}, {0.05, 0.46, 0.95, 0.60}},
        {{0.25, 0.03, 0.75, 0.15}, {0.05, 0.45, 0.35, 0.65}, {0.25, 0.88, 0.75, 0.97}},
        {{0.25, 0.03, 0.75, 0.15}, {0.25, 0.60, 0.75, 0.75}, {0.05, 0.40, 0.95, 0.56}},
    };
    // seit WS4f (WSF68 A): Feld „Brecher“ für Wellen 3 und 5, nach dem Foto (Wellen 3: Weißwasser und grüne Front 0,46 … 0,60;
    // Wellen 5: das Weiß im Gegenlicht 0,40 … 0,56, im Foto graublau, L* um 25). Die Feldsuche stellt den Brecher des Studios
    // über das Feld „Wasser“ wie im Foto

    /** Farbvergleich (seit WS4a): mittleres sRGB je Feld in Foto und Studio, Lab (D65), ΔE76; Tabelle, CSV, Rahmen in der Tafel. */
    static void farbe(BufferedImage tafel, BufferedImage ref, BufferedImage bild, int k, String name, File datei) throws java.io.IOException {
        if (k >= FELDER.length) return;
        int w = bild.getWidth(), h = bild.getHeight(), kopf = 34;
        Graphics2D g = tafel.createGraphics();
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        StringBuilder csv = new StringBuilder("Feld;Foto_R;Foto_G;Foto_B;Studio_R;Studio_G;Studio_B;Foto_L;Foto_a;Foto_b;Studio_L;Studio_a;Studio_b;dE76\n");
        System.out.printf("Farbe %s (Foto gegen Studio, sRGB, ΔE76):%n", name);
        for (int f = 0; f < FELDER[k].length; f++) {
            double[] r = FELDER[k][f];
            double[] mf = mittel(ref, r), ms = mittel(bild, r);
            double[] lf = lab(mf), ls = lab(ms);
            double de = Math.sqrt(Math.pow(lf[0] - ls[0], 2) + Math.pow(lf[1] - ls[1], 2) + Math.pow(lf[2] - ls[2], 2));
            System.out.printf(java.util.Locale.GERMANY, "  %-14s Foto %3.0f %3.0f %3.0f  Studio %3.0f %3.0f %3.0f  Lab %.0f/%.0f/%.0f gegen %.0f/%.0f/%.0f  ΔE %.0f%n",
                    FELD_NAMEN[k][f], mf[0], mf[1], mf[2], ms[0], ms[1], ms[2], lf[0], lf[1], lf[2], ls[0], ls[1], ls[2], de);
            csv.append(String.format(java.util.Locale.ROOT, "%s;%.0f;%.0f;%.0f;%.0f;%.0f;%.0f;%.1f;%.1f;%.1f;%.1f;%.1f;%.1f;%.1f%n", FELD_NAMEN[k][f],
                    mf[0], mf[1], mf[2], ms[0], ms[1], ms[2], lf[0], lf[1], lf[2], ls[0], ls[1], ls[2], de));
            int x0 = (int) (r[0] * w), y0 = (int) (r[1] * h), x1 = (int) (r[2] * w), y1 = (int) (r[3] * h);
            g.setColor(new Color(255, 210, 0));
            g.drawRect(x0, kopf + y0, x1 - x0, y1 - y0);
            g.drawRect(w + 12 + x0, kopf + y0, x1 - x0, y1 - y0);
            g.drawString(FELD_NAMEN[k][f] + String.format(java.util.Locale.GERMANY, " ΔE %.0f", de), w + 12 + x0 + 4, kopf + y0 + 15);
        }
        g.dispose();
        java.nio.file.Files.writeString(datei.toPath(), csv.toString());
    }

    /** Mittleres sRGB (0..255) im Rechteck (relativ) eines Bilds, das auf die Größe skaliert gedacht ist. */
    static double[] mittel(BufferedImage b, double[] r) {
        int x0 = (int) (r[0] * b.getWidth()), y0 = (int) (r[1] * b.getHeight()), x1 = (int) (r[2] * b.getWidth()), y1 = (int) (r[3] * b.getHeight());
        double[] s = new double[3];
        long n = 0;
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
            int p = b.getRGB(x, y);
            s[0] += (p >> 16) & 255; s[1] += (p >> 8) & 255; s[2] += p & 255;
            n++;
        }
        for (int i = 0; i < 3; i++) s[i] /= Math.max(1, n);
        return s;
    }

    /** sRGB (0..255) nach CIE Lab (D65). */
    static double[] lab(double[] rgb) {
        double[] l = new double[3];
        for (int i = 0; i < 3; i++) { double c = rgb[i] / 255.0; l[i] = c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); }
        double X = (0.4124 * l[0] + 0.3576 * l[1] + 0.1805 * l[2]) / 0.95047, Y = 0.2126 * l[0] + 0.7152 * l[1] + 0.0722 * l[2],
                Z = (0.0193 * l[0] + 0.1192 * l[1] + 0.9505 * l[2]) / 1.08883;
        double fx = fl(X), fy = fl(Y), fz = fl(Z);
        return new double[] {116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz)};
    }

    private static double fl(double t) { return t > 0.008856 ? Math.cbrt(t) : 7.787 * t + 16.0 / 116; }

    /**
     * Profil quer zum Strand (seit WS3a, Werkbuch Wellenstudio 3): rechnet weitere {@code sekunden} Modellzeit und liest alle
     * 0,25 s Boden, Wasserspiegel und Brechstärke des Lösers. Je Spalte, gemittelt über die Küste und die Zeit (nur nasse
     * Punkte): Ruhetiefe d, Hrms = √8 σ(η), Hrms/d, Anteil der Punkte mit Brechen (Stärke > 0,1), mittlere Stärke, Anteil
     * nass. Schreibt die CSV-Datei und gibt alle 5 m eine Zeile aus (von der Erzeugungszone bis an den Strand).
     */
    /**
     * Sucht den Augenblick für das Bild (seit WS5g): rechnet in Schritten von 0,1 s weiter (höchstens {@code bis} s), bis vor
     * der Kamera (10–32 m seewärts von ihr, ± 12 m quer) ein Kamm höher als 0,45 Hs über dem Ruhewasser steht und die Front zur
     * Kamera steiler ist als 0,35. Sonst bleibt es beim letzten Schritt.
     */
    static void moment(Wellenstudio st, Ansicht an, Ort ort, double bis) {
        double zeta = an.laengs() * ort.ny * ort.dy, cam = ort.uferBei(st.wasserstand, zeta) + an.vorUfer();
        int i0 = (int) Math.max(1, (cam - 32) / ort.dx), i1 = (int) Math.min(ort.nx - 2, (cam - 10) / ort.dx);
        int j0 = (int) Math.round((zeta - 12) / ort.dy), j1 = (int) Math.round((zeta + 12) / ort.dy);
        double t = 0, bestK = 0, bestS = 0;
        while (t < bis - 1e-9) {
            st.vorlauf(0.1);
            t += 0.1;
            float[] w = st.loeser.feld(4), z = st.loeser.feld(0);
            double kamm = 0, steil = 0;
            for (int jj = j0; jj <= j1; jj++) {
                int j = ((jj % ort.ny) + ort.ny) % ort.ny;
                for (int i = i0; i <= i1; i++) {
                    int c = j * ort.nx + i;
                    if (w[c] - z[c] < 0.05) continue;
                    kamm = Math.max(kamm, w[c] - st.wasserstand);
                    steil = Math.max(steil, -(w[c + 1] - w[c - 1]) / (2 * ort.dx));   // Front zur Kamera (landwärts fallend)
                }
            }
            bestK = Math.max(bestK, kamm);
            bestS = Math.max(bestS, steil);
            if (kamm > 0.45 * an.hs() && steil > 0.35) {
                System.out.printf("  Augenblick nach %.1f s: Kamm %.2f m über Ruhewasser, Front %.2f steil%n", t, kamm, steil);
                return;
            }
        }
        System.out.printf("  kein Augenblick in %.0f s (höchster Kamm %.2f m, steilste Front %.2f)%n", bis, bestK, bestS);
    }

    /**
     * Sucht den Augenblick, in dem die Welle gerade bricht (seit WS4c1, WSF22 A): rechnet in Schritten von 0,1 s weiter (höchstens
     * {@code bis} s). Gesucht wird im Blickfeld: 8–20 m seewärts der Kamera, quer innerhalb 60 % des halben waagerechten
     * Bildwinkels. Je Zeile zählt der höchste Kamm: über 0,45 Hs, die Front landwärts davon (bis 3 m) steiler als 0,35, am Kamm
     * (± 1 m) eine Brechstärke des Lösers über 0,1 (die Lippe wird weiß), seit WS4c2 höchstens {@code studio.brechen.max} (Vorgabe
     * 1). Das muss auf mindestens
     * 1,5 m Kammlänge gelten ({@code studio.brechen.kamm}, seit WS4c3). Sonst bleibt es beim letzten Schritt.
     */
    static void brechMoment(Wellenstudio st, Ansicht an, Ort ort, double bis, double seiten) {
        double zeta = an.laengs() * ort.ny * ort.dy, cam = ort.uferBei(st.wasserstand, zeta) + an.vorUfer();
        double tanH = Math.tan(Math.toRadians(an.bildwinkel()) / 2) * seiten;
        int i0 = (int) Math.max(1, (cam - 20) / ort.dx), i1 = (int) Math.min(ort.nx - 2, (cam - 8) / ort.dx);
        // seit WS4c3: Kammlänge mit Treffer einstellbar (studio.brechen.kamm, m; Vorgabe 1,5)
        int jc = (int) Math.round(zeta / ort.dy), jw = (int) Math.ceil(0.6 * 20 * tanH / ort.dy),
                mind = Math.max(1, (int) Math.ceil(Double.parseDouble(System.getProperty("studio.brechen.kamm", "1.5")) / ort.dy - 1e-9));
        double t = 0, bestK = 0, bestS = 0, bestB = 0;
        // seit WS4c2: höchstens diese Brechstärke am Kamm (Versuch: Anfang des Brechens). Vorgabe 1: mit 0,5 fand WS4c2 in 60 s
        // keinen Augenblick, die Stärke springt in einem Schritt von 0,1 s von 0 auf 1
        double brMax = Double.parseDouble(System.getProperty("studio.brechen.max", "1"));
        int bestN = 0;
        while (t < bis - 1e-9) {
            st.vorlauf(0.1);
            t += 0.1;
            float[] w = st.loeser.feld(4), z = st.loeser.feld(0), s = st.loeser.feld(11);
            int treffer = 0;
            double kM = 0, sM = 0, bM = 0;
            for (int dj = -jw; dj <= jw; dj++) {
                int j = (((jc + dj) % ort.ny) + ort.ny) % ort.ny, ic = -1;
                double wc = -1e9;
                for (int i = i0; i <= i1; i++) {
                    int c = j * ort.nx + i;
                    if (w[c] - z[c] < 0.05 || Math.abs(dj * ort.dy) > 0.6 * (cam - i * ort.dx) * tanH) continue;
                    if (w[c] > wc) {
                        wc = w[c];
                        ic = i;
                    }
                }
                if (ic < 0) continue;
                double kamm = wc - st.wasserstand, steil = 0, br = 0;
                for (int i = ic + 1; i <= Math.min(ort.nx - 2, ic + 6); i++) {
                    int c = j * ort.nx + i;
                    if (w[c] - z[c] > 0.05) steil = Math.max(steil, -(w[c + 1] - w[c - 1]) / (2 * ort.dx));
                }
                for (int i = Math.max(0, ic - 2); i <= Math.min(ort.nx - 1, ic + 2); i++) br = Math.max(br, s[j * ort.nx + i]);
                kM = Math.max(kM, kamm);
                if (kamm > 0.45 * an.hs()) {
                    sM = Math.max(sM, steil);
                    if (steil > 0.35) bM = Math.max(bM, br);
                }
                if (kamm > 0.45 * an.hs() && steil > 0.35 && br > 0.1 && br <= brMax) treffer++;
            }
            bestK = Math.max(bestK, kM);
            bestS = Math.max(bestS, sM);
            bestB = Math.max(bestB, bM);
            bestN = Math.max(bestN, treffer);
            if (treffer >= mind) {
                System.out.printf("  Augenblick des Brechens nach %.1f s: Kamm bis %.2f m, Front bis %.2f steil, Brechstärke am Kamm bis %.2f, auf %.1f m Kamm%n",
                        t, kM, sM, bM, treffer * ort.dy);
                return;
            }
        }
        System.out.printf("  kein Augenblick des Brechens in %.0f s (höchster Kamm %.2f m, steilste Front %.2f, Brechstärke an steiler Front %.2f, längster Treffer %.1f m)%n",
                bis, bestK, bestS, bestB, bestN * ort.dy);
    }

    /**
     * Seit WS4f (WSF68 A): Anteil der Bildpunkte je Feld, die Schaum zeigen – das Bild gegen dasselbe mit schwarzem Schaum
     * (Albedo 0: Schaum, Walze, Schaum der Lippe; Luma um mehr als 8 dunkler).
     */
    static void schaumDeckung(BufferedImage mit, BufferedImage ohne, int k, String titel) {
        if (k >= FELDER.length) return;
        StringBuilder sb = new StringBuilder("  " + titel + ":");
        for (int f = 0; f < FELDER[k].length; f++) {
            double[] r = FELDER[k][f];
            int x0 = (int) (r[0] * mit.getWidth()), y0 = (int) (r[1] * mit.getHeight()), x1 = (int) (r[2] * mit.getWidth()), y1 = (int) (r[3] * mit.getHeight());
            long n = 0, s = 0;
            for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
                n++;
                if (Math.abs(luma(mit.getRGB(x, y)) - luma(ohne.getRGB(x, y))) > 8) s++;    // seit WS4g Betrag (eine Schicht kann abdunkeln)
            }
            sb.append(String.format(java.util.Locale.GERMANY, " %s %.2f;", FELD_NAMEN[k][f], n == 0 ? 0 : (double) s / n));
        }
        System.out.println(sb);
    }

    /**
     * Seit WS4f2 (WSF68 A): Anteil Weiß je Feld in Foto und Studio nach derselben Regel – heller als die Schwelle nach Otsu über
     * die unteren 60 % des Bilds (Wasser und Brandung), je Bild für sich. Im Studio misst der schwarze Schaum genauer
     * ({@link #schaumDeckung}); diese Regel gilt für beide gleich. Im Gegenlicht (Wellen 5) ist das Weiß im Foto dunkler als
     * der Glanz des Wassers – dort sagt sie nichts.
     */
    /**
     * Seit WS4g (WSF73 A): Helligkeit des Weiß je Feld bei der Belichtung wie das Foto. Studio: Bildpunkte, die mit schwarzem
     * Schaum um mehr als 8 Luma dunkler werden – Anteil, mittleres sRGB, L*. Foto: die helle Klasse nach Otsu innerhalb des
     * Felds (im Gegenlicht ist das Weiß dunkler als der Glanz des Wassers im übrigen Bild) – Anteil, mittleres sRGB, L*.
     */
    static void schaumHell(BufferedImage mit, BufferedImage schwarz, BufferedImage foto, int k) {
        if (k >= FELDER.length) return;
        for (int f = 0; f < FELDER[k].length; f++) {
            double[] r = FELDER[k][f];
            double[] ms = new double[3], mf = new double[3];
            long n = 0, ns = 0;
            int x0 = (int) (r[0] * mit.getWidth()), y0 = (int) (r[1] * mit.getHeight()), x1 = (int) (r[2] * mit.getWidth()), y1 = (int) (r[3] * mit.getHeight());
            for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
                n++;
                int p = mit.getRGB(x, y);
                if (luma(p) - luma(schwarz.getRGB(x, y)) > 8) {
                    ns++;
                    ms[0] += (p >> 16) & 255; ms[1] += (p >> 8) & 255; ms[2] += p & 255;
                }
            }
            int fx0 = (int) (r[0] * foto.getWidth()), fy0 = (int) (r[1] * foto.getHeight()), fx1 = (int) (r[2] * foto.getWidth()), fy1 = (int) (r[3] * foto.getHeight());
            long[] hist = new long[256];
            long nf = 0;
            for (int y = fy0; y < fy1; y++) for (int x = fx0; x < fx1; x++) { hist[(int) Math.min(255, Math.round(luma(foto.getRGB(x, y))))]++; nf++; }
            int t = otsuHist(hist, nf);
            long nh = 0;
            for (int y = fy0; y < fy1; y++) for (int x = fx0; x < fx1; x++) {
                int p = foto.getRGB(x, y);
                if (luma(p) > t) {
                    nh++;
                    mf[0] += (p >> 16) & 255; mf[1] += (p >> 8) & 255; mf[2] += p & 255;
                }
            }
            for (int c = 0; c < 3; c++) { ms[c] /= Math.max(1, ns); mf[c] /= Math.max(1, nh); }
            System.out.printf(java.util.Locale.GERMANY, "  Weiß bei Belichtung wie das Foto, %-14s Studio Anteil %.2f, sRGB %3.0f %3.0f %3.0f, L* %.0f   Foto (hell nach Otsu im Feld, Schwelle %d) Anteil %.2f, sRGB %3.0f %3.0f %3.0f, L* %.0f%n",
                    FELD_NAMEN[k][f], n == 0 ? 0 : (double) ns / n, ms[0], ms[1], ms[2], lStern(ms), t, nf == 0 ? 0 : (double) nh / nf, mf[0], mf[1], mf[2], lStern(mf));
        }
    }

    /** L* (D65) aus mittlerem sRGB 0 … 255. */
    static double lStern(double[] s) {
        double y = 0.2126 * AbendlichtMessung.linear(s[0] / 255) + 0.7152 * AbendlichtMessung.linear(s[1] / 255) + 0.0722 * AbendlichtMessung.linear(s[2] / 255);
        return y > 216.0 / 24389 ? 116 * Math.cbrt(y) - 16 : 24389.0 / 27 * y;
    }


    static void weissAnteil(BufferedImage foto, BufferedImage bild, int k) {
        if (k >= FELDER.length || foto == null) return;
        StringBuilder sb = new StringBuilder("  Weiß nach Otsu (Foto gegen Studio):");
        int[] tf = {otsu(foto), otsu(bild)};
        for (int f = 0; f < FELDER[k].length; f++) {
            double[] r = FELDER[k][f];
            double[] a = new double[2];
            for (int q = 0; q < 2; q++) {
                BufferedImage b = q == 0 ? foto : bild;
                int x0 = (int) (r[0] * b.getWidth()), y0 = (int) (r[1] * b.getHeight()), x1 = (int) (r[2] * b.getWidth()), y1 = (int) (r[3] * b.getHeight());
                long n = 0, s = 0;
                for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
                    n++;
                    if (luma(b.getRGB(x, y)) > tf[q]) s++;
                }
                a[q] = n == 0 ? 0 : (double) s / n;
            }
            sb.append(String.format(java.util.Locale.GERMANY, " %s %.2f gegen %.2f;", FELD_NAMEN[k][f], a[0], a[1]));
        }
        sb.append(String.format(java.util.Locale.GERMANY, " (Schwelle Luma %d und %d)", tf[0], tf[1]));
        System.out.println(sb);
    }

    /** Schwelle nach Otsu (1979) über die Luma der unteren 60 % des Bilds. */
    static int otsu(BufferedImage b) {
        long[] h = new long[256];
        long n = 0;
        for (int y = (int) (0.4 * b.getHeight()); y < b.getHeight(); y++)
            for (int x = 0; x < b.getWidth(); x++) {
                h[(int) Math.min(255, Math.max(0, Math.round(luma(b.getRGB(x, y)))))]++;
                n++;
            }
        return otsuHist(h, n);
    }

    /** Schwelle nach Otsu über ein Histogramm der Luma (256 Fächer, n Bildpunkte); seit WS4g eigene Methode. */
    static int otsuHist(long[] h, long n) {
        double summe = 0;
        for (int i = 0; i < 256; i++) summe += i * (double) h[i];
        double s0 = 0, best = -1;
        long w0 = 0;
        int t = 128;
        for (int i = 0; i < 256; i++) {
            w0 += h[i];
            if (w0 == 0) continue;
            long w1 = n - w0;
            if (w1 == 0) break;
            s0 += i * (double) h[i];
            double m0 = s0 / w0, m1 = (summe - s0) / w1, v = (double) w0 * w1 * (m0 - m1) * (m0 - m1);
            if (v > best) {
                best = v;
                t = i;
            }
        }
        return t;
    }

    static double luma(int p) { return 0.2126 * ((p >> 16) & 255) + 0.7152 * ((p >> 8) & 255) + 0.0722 * (p & 255); }

    static boolean inListe(String eigenschaft, int k) { return ("," + System.getProperty(eigenschaft, "") + ",").contains("," + k + ","); }

    /**
     * Rauschen je Bildpunkt (seit WS4e, WSF65 B): Helligkeit (Luma aus sRGB) minus ihr Mittel über 3 × 3, quadratisch gemittelt,
     * durch das Mittel – im Rechteck r (relativ). Glatte Flächen nahe 0, Sprenkel groß. Die Nachbildung von wolken.comp im
     * Prozessor (Arbeitsumgebung) gab für Wellen 2: je Bild für sich 0,41, gemittelt über 12 Bilder 0,12, mit 256 Schritten 0,12.
     */
    static double rauschen(BufferedImage b, double[] r) {
        int x0 = (int) (r[0] * b.getWidth()), y0 = (int) (r[1] * b.getHeight()), x1 = (int) (r[2] * b.getWidth()), y1 = (int) (r[3] * b.getHeight());
        int w = x1 - x0, h = y1 - y0;
        double[] y = new double[w * h];
        for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
            int p = b.getRGB(x0 + i, y0 + j);
            y[j * w + i] = 0.2126 * ((p >> 16) & 255) + 0.7152 * ((p >> 8) & 255) + 0.0722 * (p & 255);
        }
        double s = 0, m = 0;
        long n = 0;
        for (int j = 1; j < h - 1; j++) for (int i = 1; i < w - 1; i++) {
            double a = 0;
            for (int dj = -1; dj <= 1; dj++) for (int di = -1; di <= 1; di++) a += y[(j + dj) * w + i + di];
            a /= 9;
            double d = y[j * w + i] - a;
            s += d * d;
            m += y[j * w + i];
            n++;
        }
        return n == 0 ? 0 : Math.sqrt(s / n) / Math.max(1e-9, m / n);
    }

    /** Seit WS4e: Rauschen der Wolken (oberer Himmel) und im Feld des blauen Himmels, dazu die Zahl der Bilder im Mittel. */
    static void rauschenAusgeben(BufferedImage b, String name, Wellenstudio st) {
        double rw = rauschen(b, new double[] {0.05, 0.03, 0.95, 0.27}), rh = rauschen(b, FELDER[1][0]);
        System.out.printf(java.util.Locale.GERMANY, "  Rauschen %s: Wolken oben %.3f, Feld Himmel blau %.3f (Bilder im Mittel %d)%n", name, rw, rh, st.wetter.gemittelt);
    }

    /**
     * Zelle des Lösers, die ein Strahl durch den Bildpunkt (x, y relativ, y nach unten) auf dem Ruhewasser trifft, dann noch
     * {@code weiter} m waagerecht in Blickrichtung (seit WS4e); −1 außerhalb oder über der Kimm.
     */
    /**
     * Seit WS4j (Werkbuch Wellenstudio 29, WSF80 A): die Zelle, die der Sehstrahl durch den Bildpunkt (x, y) zuerst trifft – an der
     * Wasseroberfläche des Lösers (w, Gelände zb), nicht an der Ruhefläche. Schritte von einem halben Gitterabstand bis 30 m hinter
     * den Treffer der Ruhefläche (höchstens 250 m). Im Tele mit flachem Blick trifft der Strahl so die Front der nahen Welle
     * (Befund B114: die Feldsuche meldete Wasser hinter der Welle, im Bild lag dort die Walze). −1 ohne Treffer.
     */
    static int zelleStrahl(Ort o, Blick b, double x, double y, double seiten, double ws, float[] w, float[] zb) {
        double az = Math.toRadians(b.richtung), el = Math.toRadians(b.neigung), t = Math.tan(Math.toRadians(b.bildwinkel) / 2);
        double[] vorn = {Math.sin(az) * Math.cos(el), Math.cos(az) * Math.cos(el), Math.sin(el)};
        double[] rechts = {Math.cos(az), -Math.sin(az), 0};
        double[] oben = {rechts[1] * vorn[2] - rechts[2] * vorn[1], rechts[2] * vorn[0] - rechts[0] * vorn[2], rechts[0] * vorn[1] - rechts[1] * vorn[0]};
        double nx = 2 * x - 1, ny = 2 * y - 1;
        double[] d = new double[3];
        for (int c = 0; c < 3; c++) d[c] = vorn[c] + rechts[c] * nx * t * seiten - oben[c] * ny * t;
        double hl = Math.hypot(d[0], d[1]);
        if (hl < 1e-9) return -1;
        double sMax = d[2] < -1e-6 ? Math.min(250, (ws - b.hoehe) / d[2] * hl + 30) : 250;   // waagerechte Strecke
        double schritt = 0.5 * Math.min(o.dx, o.dy), a = Math.toRadians(o.azimut);
        for (double sh = schritt; sh <= sMax; sh += schritt) {
            double pe = b.ost + d[0] / hl * sh, pn = b.nord + d[1] / hl * sh, pz = b.hoehe + d[2] / hl * sh;
            double de = pe - o.ost0, dn = pn - o.nord0;
            double xi = de * Math.sin(a) + dn * Math.cos(a), zeta = -de * Math.cos(a) + dn * Math.sin(a);
            int i = (int) Math.floor(xi / o.dx), j = (int) Math.floor(zeta / o.dy);
            if (i < 1 || i >= o.nx - 1) continue;
            if (o.periodischY) j = ((j % o.ny) + o.ny) % o.ny;
            else if (j < 0 || j >= o.ny) continue;
            int c = j * o.nx + i;
            if (pz <= Math.max(w[c], zb[c])) return c;
        }
        return -1;
    }

    static int zelle(Ort o, Blick b, double x, double y, double seiten, double ws, double weiter) {
        double az = Math.toRadians(b.richtung), el = Math.toRadians(b.neigung), t = Math.tan(Math.toRadians(b.bildwinkel) / 2);
        double[] vorn = {Math.sin(az) * Math.cos(el), Math.cos(az) * Math.cos(el), Math.sin(el)};
        double[] rechts = {Math.cos(az), -Math.sin(az), 0};
        double[] oben = {rechts[1] * vorn[2] - rechts[2] * vorn[1], rechts[2] * vorn[0] - rechts[0] * vorn[2], rechts[0] * vorn[1] - rechts[1] * vorn[0]};
        double nx = 2 * x - 1, ny = 2 * y - 1;
        double[] d = new double[3];
        for (int c = 0; c < 3; c++) d[c] = vorn[c] + rechts[c] * nx * t * seiten - oben[c] * ny * t;
        if (d[2] > -1e-6) return -1;
        double tt = (ws - b.hoehe) / d[2];
        double pe = b.ost + tt * d[0], pn = b.nord + tt * d[1];
        double hl = Math.hypot(d[0], d[1]);
        pe += d[0] / hl * weiter;
        pn += d[1] / hl * weiter;
        double a = Math.toRadians(o.azimut), de = pe - o.ost0, dn = pn - o.nord0;
        double xi = de * Math.sin(a) + dn * Math.cos(a), zeta = -de * Math.cos(a) + dn * Math.sin(a);
        int i = (int) Math.floor(xi / o.dx), j = (int) Math.floor(zeta / o.dy);
        if (i < 1 || i >= o.nx - 1) return -1;
        if (o.periodischY) j = ((j % o.ny) + o.ny) % o.ny;
        else if (j < 0 || j >= o.ny) return -1;
        return j * o.nx + i;
    }

    /**
     * Sucht Stand und Augenblick für das Bild (seit WS4e, Werkbuch Wellenstudio 24, WSF66 B, WSF67 B): Im Feld „Wasser“ der
     * Ansicht (FELDER[k][1]) soll wie im Foto Wasser vor einer brechenden Welle liegen, nicht Weißwasser oder Auflauf auf dem
     * Sand. Stände: Lage zur Uferlinie von {@code vorUfer} der Ansicht in Schritten von 2 m bis −2 m (im Spülsaum), längs der
     * Küste 0,10 … 0,90 in Schritten von 0,05. Je Stand fest: 12 × 5 Punkte des Felds auf dem Ruhewasser, dazu fünf Spalten
     * (0,3 … 0,7 der Breite) von der Oberkante des Felds 0,5 … 12 m weiter seewärts. Je 0,1 s (höchstens {@code bis} s): eine
     * gebrochene Welle über der Oberkante, wenn in mindestens vier Spalten Weißwasser steht (Walze über 0,3 oder frischer Schaum
     * über 0,5, Wasser tiefer als die Grenze); dann zählt im Feld der Anteil Wasser (tiefer als die Grenze, Walze unter 0,2,
     * frischer Schaum unter 0,3, alter unter 0,4). Grenze der Tiefe {@code studio.feld.tiefe} (Zahl oder je Ansicht „k:m“,
     * Vorgabe 0,3 m). Der beste Anteil gewinnt; ab {@code studio.feld.ziel} (Vorgabe 0,6) sofort, sonst rechnet das Studio vom
     * Anfang bis zum besten Augenblick neu (der Löser ist bei gleichem Anfang gleich). Bis WS4e1 genügte über der Oberkante eine
     * Brechstärke über 0,1 (die Welle beginnt zu brechen, noch ohne Weißwasser) und im Feld Wasser über 0,1 m: Wellen 3 und 5 fanden
     * das schon nach 0,1 s, im Bild Auflauf über Sand mit Schaumspitze, bei Wellen 5 ohne sichtbaren Brecher. Seit WS4e3 zählt
     * Weißwasser nur auf der Seite zum Auge: vom Feld bis zum Kamm, der höchsten nassen Zelle der Spalte über 0,3 Hs.
     */
    static Ansicht feldSuche(Wellenstudio st, Ansicht an, Ort ort, int k, double bis, double vor, double seiten) {
        if (k >= FELDER.length || FELDER[k].length < 2) return an;
        double[] r = FELDER[k][1];
        double ws = st.wasserstand, ziel = Double.parseDouble(System.getProperty("studio.feld.ziel", "0.6")), grenze = 0.3;
        for (String tv : System.getProperty("studio.feld.tiefe", "").split(",")) {
            String[] kv = tv.trim().split(":");
            if (kv.length == 1 && !kv[0].isBlank()) grenze = Double.parseDouble(kv[0]);
            else if (kv.length == 2 && Integer.parseInt(kv[0].trim()) == k) grenze = Double.parseDouble(kv[1]);
        }
        // seit WS4i (WSF77 A): studio.feld.vorn = k:Anteil – zusätzlich Weißwasser im Feld 2 (Wellen 4: „Schaum vorn“, Schaum einer
        // früheren Welle vor der Kamera wie im Foto) mindestens zu diesem Anteil
        double vornMin = 0;
        for (String tv : System.getProperty("studio.feld.vorn", "").split(",")) {
            String[] kv = tv.trim().split(":");
            if (kv.length == 2 && Integer.parseInt(kv[0].trim()) == k) vornMin = Double.parseDouble(kv[1]);
        }
        double[] rv = vornMin > 0 && FELDER[k].length > 2 ? FELDER[k][2] : null;
        java.util.List<double[]> staende = new java.util.ArrayList<>();
        for (double vu = an.vorUfer(); vu >= -2.01; vu -= 2) for (int il = 0; il <= 16; il++) staende.add(new double[] {vu, 0.10 + 0.05 * il});
        int nS = staende.size();
        int[][] feldZ = new int[nS][], feldV = new int[nS][];
        // seit WS4j (WSF80 A): die Punkte der Felder je Schritt über den Sehstrahl gegen die Wasseroberfläche (studio.feld.strahl=aus:
        // wie bis WS4i fest auf der Ruhefläche)
        // seit WS4k (Werkbuch Wellenstudio 30, WSF82 A): Ziel „front“ je Ansicht (studio.feld.art = k:front): im Feld 1 nicht Wasser vor
        // der Welle, sondern ihre steile, ungebrochene Front – Treffer des Sehstrahls über 0,25 Hs über dem Ruhewasser, Gefälle
        // landwärts über 0,35, keine Walze und kein Schaum; dazu bricht der Kamm (Walze über 0,1 bis 3 m seewärts) an mindestens
        // einem Punkt. Wellen 4: das Feld „Front (grün)“ auf der Front unter der Lippe wie im Foto (B116)
        boolean front = false;
        for (String tv : System.getProperty("studio.feld.art", "").split(",")) {
            String[] kv = tv.trim().split(":");
            if (kv.length == 2 && Integer.parseInt(kv[0].trim()) == k && kv[1].trim().equals("front")) front = true;
        }
        boolean strahl = front || !"aus".equals(System.getProperty("studio.feld.strahl"));
        Blick[] blicke = new Blick[nS];
        int[][][] kammZ = new int[nS][5][];
        for (int c = 0; c < nS; c++) {
            Blick b = an.mitStand(staende.get(c)[0], staende.get(c)[1]).blick(ort);
            blicke[c] = b;
            feldZ[c] = new int[60];
            for (int iy = 0; iy < 5; iy++) for (int ix = 0; ix < 12; ix++)
                feldZ[c][iy * 12 + ix] = zelle(ort, b, r[0] + (r[2] - r[0]) * (ix + 0.5) / 12, r[1] + (r[3] - r[1]) * (iy + 0.5) / 5, seiten, ws, 0);
            if (rv != null) {
                feldV[c] = new int[60];
                for (int iy = 0; iy < 5; iy++) for (int ix = 0; ix < 12; ix++)
                    feldV[c][iy * 12 + ix] = zelle(ort, b, rv[0] + (rv[2] - rv[0]) * (ix + 0.5) / 12, rv[1] + (rv[3] - rv[1]) * (iy + 0.5) / 5, seiten, ws, 0);
            }
            for (int sp = 0; sp < 5; sp++) {
                kammZ[c][sp] = new int[24];
                for (int e = 0; e < 24; e++) kammZ[c][sp][e] = zelle(ort, b, 0.3 + 0.1 * sp, r[1], seiten, ws, 0.5 * (e + 1));
            }
        }
        double t = 0, best = -1, tBest = 0, vornBest = Double.NaN;
        int cBest = -1;
        int[] zBest = new int[4];
        while (t < bis - 1e-9) {
            st.vorlauf(0.1);
            t += 0.1;
            float[] w = st.loeser.feld(4), zb = st.loeser.feld(0), sb = st.feld.schaum();
            boolean[] mitKamm = new boolean[nS];
            boolean irgend = false;
            for (int c = 0; c < nS; c++) {
                int treffer = 0;
                for (int sp = 0; sp < 5; sp++) {
                    // seit WS4e3: der Kamm (höchste nasse Zelle der Spalte, über 0,3 Hs) und Weißwasser auf der Seite zum Auge, vom
                    // Feld bis zum Kamm (WS4e2: das Weißwasser hinter dem Kamm zählte mit, im Bild verdeckt; Wellen 5 ohne Weiß)
                    int[] zs = kammZ[c][sp];
                    int eK = -1;
                    double hK = 0.3 * an.hs();
                    for (int e = 0; e < zs.length; e++) {
                        int z = zs[e];
                        if (z < 0 || w[z] - zb[z] < 0.05) continue;
                        if (w[z] - ws > hK) { hK = w[z] - ws; eK = e; }
                    }
                    if (eK < 0) continue;
                    for (int e = 0; e <= eK; e++) {
                        int z = zs[e];
                        if (z < 0 || w[z] - zb[z] < 0.05) continue;
                        if (sb[4 * z + 3] > 0.3 || sb[4 * z] > 0.5) { treffer++; break; }
                    }
                }
                mitKamm[c] = treffer >= 4 || front;                                  // Ziel „front“: der Kamm zählt im Feld selbst
                irgend |= mitKamm[c];
            }
            if (!irgend) continue;
            for (int c = 0; c < nS; c++) {
                if (!mitKamm[c]) continue;
                if (strahl) {                                                         // seit WS4j: Treffer an der Oberfläche
                    for (int iy = 0; iy < 5; iy++) for (int ix = 0; ix < 12; ix++)
                        feldZ[c][iy * 12 + ix] = zelleStrahl(ort, blicke[c], r[0] + (r[2] - r[0]) * (ix + 0.5) / 12, r[1] + (r[3] - r[1]) * (iy + 0.5) / 5, seiten, ws, w, zb);
                    if (rv != null) for (int iy = 0; iy < 5; iy++) for (int ix = 0; ix < 12; ix++)
                        feldV[c][iy * 12 + ix] = zelleStrahl(ort, blicke[c], rv[0] + (rv[2] - rv[0]) * (ix + 0.5) / 12, rv[1] + (rv[3] - rv[1]) * (iy + 0.5) / 5, seiten, ws, w, zb);
                }
                double vornA = Double.NaN;
                if (rv != null) {                                                     // seit WS4i: Weißwasser vorn
                    int gv = 0, wv = 0;
                    for (int z : feldV[c]) {
                        if (z < 0) continue;
                        gv++;
                        if (w[z] - zb[z] >= 0.02 && (sb[4 * z + 3] > 0.2 || sb[4 * z] > 0.3 || sb[4 * z + 1] > 0.4)) wv++;
                    }
                    vornA = gv == 0 ? 0 : (double) wv / gv;
                    if (gv < 20 || vornA < vornMin) continue;
                }
                int wasser = 0, weiss = 0, trocken = 0, film = 0, gesamt = 0, brechend = 0;
                for (int z : feldZ[c]) {
                    if (z < 0) continue;
                    gesamt++;
                    double tief = w[z] - zb[z];
                    if (tief < 0.02) { trocken++; continue; }
                    boolean ws2 = sb[4 * z + 3] > 0.2 || sb[4 * z] > 0.3 || sb[4 * z + 1] > 0.4;   // seit WS4e2 strenger
                    if (ws2) weiss++;
                    else if (front) {                                                 // seit WS4k: steile Front statt Wasser
                        int i = z % ort.nx;
                        boolean steil = i >= 1 && i < ort.nx - 1 && (w[z - 1] - w[z + 1]) / (2 * ort.dx) > 0.35 && w[z] - ws > 0.25 * an.hs()
                                && tief > grenze;
                        if (steil) {
                            wasser++;
                            for (int kk = 1; kk <= (int) Math.ceil(3 / ort.dx) && i - kk >= 0; kk++)
                                if (sb[4 * (z - kk) + 3] > 0.1) { brechend++; break; }
                        } else film++;
                    }
                    else if (tief > grenze) wasser++;
                    else film++;
                }
                if (gesamt < 40) continue;
                if (front && brechend == 0) continue;
                double anteil = (double) wasser / gesamt;
                if (anteil > best) {
                    best = anteil;
                    tBest = t;
                    cBest = c;
                    vornBest = vornA;
                    zBest = new int[] {wasser, weiss, trocken, film};
                }
            }
            if (best >= ziel) break;
        }
        if (cBest < 0) {
            System.out.printf("  Feldsuche: in %.0f s kein Stand mit brechender Welle über dem Feld; Bild wie es ist%n", bis);
            return an;
        }
        double[] sb2 = staende.get(cBest);
        int g = zBest[0] + zBest[1] + zBest[2] + zBest[3];
        if (front) System.out.println("  Feldsuche mit Ziel „front“: „Wasser“ heißt im Feld steile, ungebrochene Front, „Film“ übriges Wasser");
        System.out.printf(java.util.Locale.GERMANY, "  Feldsuche: Stand %.0f m %s der Uferlinie, längs %.2f, nach %.1f s: im Feld Wasser %.2f, weiß %.2f, trocken %.2f, Film %.2f (%d Punkte)%s%n",
                Math.abs(sb2[0]), sb2[0] >= 0 ? "landwärts" : "seewärts", sb2[1], tBest, (double) zBest[0] / g, (double) zBest[1] / g, (double) zBest[2] / g, (double) zBest[3] / g, g,
                Double.isNaN(vornBest) ? "" : String.format(java.util.Locale.GERMANY, ", vorn weiß %.2f", vornBest));
        if (best < ziel && tBest < t - 1e-6) {
            System.out.printf(java.util.Locale.GERMANY, "  Feldsuche: Ziel %.2f nicht erreicht, rechne vom Anfang bis %.1f s nach dem Vorlauf neu%n", ziel, tBest);
            st.loeser.anfang();
            st.feld.neu();
            st.seegang();
            st.vorlauf(vor + tBest);
        }
        return an.mitStand(sb2[0], sb2[1]);
    }

    static void profil(Wellenstudio st, Ort ort, double sekunden, File datei, String name) throws java.io.IOException {
        int nx = ort.nx, ny = ort.ny;
        double[] s1 = new double[nx], s2 = new double[nx], br = new double[nx], sst = new double[nx], nass = new double[nx];
        double[] fr = new double[nx], al = new double[nx], wa = new double[nx], ws = new double[nx];   // Schaum (seit WS5a)
        float[] d = st.loeser.feld(1), z = st.loeser.feld(0);
        int proben = 0;
        long t0 = System.nanoTime();
        for (double t = 0; t < sekunden - 1e-9; t += 0.25) {
            st.vorlauf(0.25);
            float[] w = st.loeser.feld(4), s = st.loeser.feld(11), sb = st.feld.schaum();
            for (int j = 0; j < ny; j++) {
                for (int i = 0; i < nx; i++) {
                    int c = j * nx + i;
                    if (w[c] - z[c] < 1e-3) continue;
                    double e = w[c] - st.wasserstand;
                    s1[i] += e;
                    s2[i] += e * e;
                    nass[i]++;
                    if (s[c] > 0.1) br[i]++;
                    sst[i] += s[c];
                    fr[i] += sb[4 * c];
                    al[i] += sb[4 * c + 1];
                    wa[i] += sb[4 * c + 3];
                    // weiß wie im Bild grob: Walze (Brechen), dichter frischer Schaum (seit WS5a) oder Teppich aus altem (WS5b)
                    if (Math.max(sb[4 * c + 3], 0.6 * sb[4 * c]) > 0.3 || sb[4 * c] > 0.5 || (sb[4 * c + 1] > 0.5 && w[c] - z[c] > 0.25)) ws[i]++;   // Teppich seit WS5b/f (Mitte der Schwellen im Shader)
                }
            }
            proben++;
        }
        StringBuilder csv = new StringBuilder("x_m;zum_Ufer_m;d_m;Hrms_m;Hrms_d;Anteil_brechend;Staerke_mittel;Anteil_nass;Schaum_frisch;Schaum_alt;Walze;Anteil_weiss\n");
        System.out.printf("Profil %s über %.0f s (%d Proben, %.1f s Rechnung): x, zum Ufer, d, Hrms, Hrms/d, brechend, Stärke, nass, frisch, alt, Walze, weiß%n",
                name, sekunden, proben, (System.nanoTime() - t0) * 1e-9);
        double uferJetzt = ort.uferBei(st.wasserstand, 0.5 * ny * ort.dy);
        for (int i = 0; i < nx; i++) {
            double m = Math.max(1, nass[i]), mu = s1[i] / m, var = Math.max(0, s2[i] / m - mu * mu), hr = Math.sqrt(8 * var);
            double dd = 0;
            for (int j = 0; j < ny; j++) dd += d[j * nx + i];
            dd /= ny;
            double x = (i + 0.5) * ort.dx, zu = uferJetzt - x;
            String z1 = String.format(java.util.Locale.ROOT, "%.2f;%.2f;%.3f;%.3f;%.3f;%.4f;%.4f;%.3f;%.3f;%.3f;%.3f;%.3f", x, zu, dd, hr, dd > 0.05 ? hr / dd : 0,
                    br[i] / m, sst[i] / m, nass[i] / ((double) proben * ny), fr[i] / m, al[i] / m, wa[i] / m, ws[i] / m);
            csv.append(z1).append('\n');
            if (i % (int) Math.round(5 / ort.dx) == 0 && nass[i] > 0) System.out.println("  " + z1.replace(';', ' '));
        }
        java.nio.file.Files.writeString(datei.toPath(), csv.toString());
        System.out.println("  -> " + datei);
    }

    /**
     * Ein Referenzfoto: die Datei im Ordner, sonst im Unterordner {@code referenz} (die Fotos in docs\img sind WebP mit der
     * Endung .png, die ImageIO nicht liest; in docs\img\referenz liegen sie als PNG). null, wenn keins lesbar ist.
     */
    public static BufferedImage foto(File ordner, String name) {
        for (File f : new File[] {new File(ordner, name), new File(new File(ordner, "referenz"), name)}) {
            try {
                BufferedImage b = f.isFile() ? ImageIO.read(f) : null;
                if (b != null) return b;
            } catch (Exception e) {
                // weiter
            }
        }
        return null;
    }

    public static BufferedImage tafel(BufferedImage ref, BufferedImage bild, Ansicht an, Wellenstudio st) {
        int w = bild.getWidth(), h = bild.getHeight(), kopf = 34;
        int breite = ref != null ? 2 * w + 12 : w;
        BufferedImage t = new BufferedImage(breite, h + kopf, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = t.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(18, 24, 32));
        g.fillRect(0, 0, breite, h + kopf);
        g.setColor(new Color(220, 230, 240));
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 16));
        String lage = String.format("Hs %.1f m, Tp %.0f s, Wind %.0f m/s, %02d:%02d, Modellzeit %.0f s", st.hs, st.tp, st.wind, (int) st.stunde,
                (int) Math.round((st.stunde % 1) * 60), st.loeser.zeit);
        if (ref != null) {
            g.drawString("Referenz: " + an.referenz(), 8, 23);
            g.drawString("Wellenstudio " + Wellenstudio.VERSION + ": " + an.name() + " – " + lage, w + 20, 23);
            g.drawImage(ref, 0, kopf, w, h, null);
            g.drawImage(bild, w + 12, kopf, null);
        } else {
            g.drawString("Wellenstudio " + Wellenstudio.VERSION + ": " + an.name() + " – " + lage, 8, 23);
            g.drawImage(bild, 0, kopf, null);
        }
        g.dispose();
        return t;
    }
}
