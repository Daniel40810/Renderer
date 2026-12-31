package com.dan.render.bewuchs;

import com.dan.core.gpu.Abtaster;
import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Bild;
import com.dan.core.gpu.Bildteil;
import com.dan.core.gpu.Bildziel;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Puffer;
import com.dan.core.gpu.Zeichner;
import com.dan.core.raum.Blick;
import com.dan.core.gitter.Gelaende;
import com.dan.core.szene.Boden;
import com.dan.core.szene.Gehoelz;
import com.dan.core.szene.Gestalt;
import com.dan.render.bewuchs.baum.Season;
import com.dan.render.bewuchs.baum.Species;
import com.dan.render.bewuchs.baum.TreeGenerator;
import com.dan.render.bewuchs.baum.TreeMesh;
import com.dan.render.bewuchs.baum.TreeModel;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkViewport;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Der Bewuchs (seit P12c, Werkbuch HalligHooge Teil A, 12.13, F135–F137 A): die Gehölze der Hallig aus
 * {@code bau/gehoelz.bin} (Schritt gehoelz) als Netze aus dem Baumgenerator ({@code baum}, übernommen aus dem Bestand
 * {@code forest}, dazu Esche, Salweide, Holunder, Hundsrose).
 * <ul>
 * <li><b>Netze:</b> je Art zwei Varianten in drei Stufen: nah (Blätter als Büschel), mittel (Kronen als Ballen),
 * Silhouette. Laubfarbe und Laubfall nach dem Tag im Jahr (UTC) aus {@code Season}; neu gebaut, wenn der Tag wechselt.</li>
 * <li><b>Pflanzen:</b> das Netz gestreckt auf die gemessene Höhe und die mittleren Halbmesser der Krone (Ost–West,
 * Nord–Süd), die Krone um den Unterschied versetzt (oben voll); Windflüchter aus der Art (Wind aus 250°).</li>
 * <li><b>Stufe nach dem Abstand:</b> bis {@link #weitNah} nah, bis {@link #weitMittel} mittel, darüber Silhouette.</li>
 * <li><b>Wind:</b> mittlere Biegung mit U², Schwanken und Böen, Flattern des Laubs ({@code bewuchs.glsl}).</li>
 * <li><b>Licht</b> wie render.bau (Sonne, Mond, Himmel und Boden), Laub zweiseitig und durchscheinend [G].</li>
 * <li><b>Schatten:</b> die Gehölze zeichnen sich in die Karte, die render.bau unter „Bau/Schatten“ ablegt (in der Folge
 * des Rahmens nach den Häusern, vor dem Gelände): nahe Gehölze in Karte 0 und 1 mit dem mittleren Netz, ferne mit der
 * Silhouette, in Karte 2 alle als Silhouette. Ohne Häuser kein Schatten.</li>
 * </ul>
 * Seit Amrum E1 (abgeschaltet, bis eine Szene es einschaltet): {@link #sparsam} zeichnet nur, was im Bild liegt oder ins
 * Bild schattet, und die Ferne mit gröberen Kronen; dazu die Nadelbäume {@link Gehoelz#KIEFER} und {@link Gehoelz#FICHTE}.
 * Aus ({@link #an} = false oder {@code -Dlauf.bewuchs=aus}) zeichnet der Teil nichts: das Bild ist wie ohne ihn.
 */
public final class Bewuchsbild implements Bildteil {
    public static final String VERSION = "0.2";
    static final int VARIANTEN = 2, STUFEN = 3, FERN = 2, FLOATS = 12, KOPF = 64 + 3 * 16;

    /** An oder aus (Vorgabe an; {@code -Dlauf.bewuchs=aus}). */
    public volatile boolean an = !"aus".equals(System.getProperty("lauf.bewuchs"));
    /** Wind in 10 m (m/s) nach Ost und Nord; Zeit des Winds (s), NaN: die Uhr. */
    public volatile double windU, windV, windZeit = Double.NaN;
    /** Böigkeit (0 … 1) [G]. */
    public volatile double boeig = 0.3;
    /** Grenzen der Stufen (m) [G]; Schatten mit dem mittleren Netz bis {@link #schattenNah}. */
    public volatile double weitNah = 120, weitMittel = 450, schattenNah = 250;
    /**
     * Seit Amrum E1, für Gebiete mit Zehntausenden Gehölzen (Amrum 93 000, Hooge einige Hundert): Gehölze außerhalb des
     * Bildkegels fallen weg, ebenso Schattenwerfer außerhalb der Karte oder solche, deren Schatten das Bild nicht trifft
     * (Hülle: Kugel um die Pflanze, für den Schatten bis {@link #schattenGrund} m unter den Fuß verlängert). Das allein ändert
     * keinen Bildpunkt. Dazu ab {@link #weitFern} und {@link #weitGrob} gröbere Kronen ohne Stamm (40 und 24 statt 104 Dreiecke),
     * die weite Karte des Schattens immer mit der gröberen, und das mittlere Netz im Schatten nur bis {@link #weitNah} [G].
     * Vorgabe aus: Bild und Kosten wie bisher ({@code bewuchs.sparsam = an} in der Szenendatei, {@code -Dlauf.bewuchs.sparsam=an}).
     */
    public volatile boolean sparsam = "an".equals(System.getProperty("lauf.bewuchs.sparsam"));
    /** Nur mit {@link #sparsam}: Grenzen der gröberen Kronen (m) und Fallhöhe des Schattens unter den Fuß (m) [G]. */
    public volatile double weitFern = 900, weitGrob = 2200, schattenGrund = 25;
    /** Nur mit {@link #sparsam}: die gröberen Kronen; aus fällt nur weg, was nicht zu sehen ist, und das Bild ist bitgleich zu dem ohne sparsam. */
    public volatile boolean grobFern = true;
    /**
     * Seit Amrum H1: feine Gehölze ({@link Feinbewuchs}) – Zweige aus gemalten Nadeln und Blättern, Rinde, gebackene Ansichten in
     * der Ferne, Schatten im Bestand. Vorgabe aus: Bild und Kosten wie bisher ({@code bewuchs.baeume = fein} in der Szenendatei,
     * {@code -Dlauf.bewuchs.baeume=fein}). Zeichnet immer sparsam. Die Halme bleiben, wie sie sind.
     */
    public volatile boolean fein = "fein".equals(System.getProperty("lauf.bewuchs.baeume"));
    private Feinbewuchs feines;
    /** Seit Amrum H1: auf neues Laub warten, statt es nachzureichen (Standbilder und Filme). */
    public volatile boolean laubSofort;
    /** Gezeichnete Gehölze im letzten Bild: im Bild und je Karte des Schattens (für Prüfungen). */
    public final int[] gezeichnet = new int[4];
    /** Krümmung der Erde (R', m). */
    public double kruemmung;
    /** Tag im Jahr, für den das Laub zuletzt gebaut wurde; Zahl der Gehölze je Stufe im letzten Bild. */
    public volatile int tag = -1;
    public final int[] jeStufe = new int[STUFEN];

    private final Geraet g;
    private final Konto konto;
    public final Gehoelz gehoelz;
    private final Species[] arten = new Species[Gehoelz.ARTEN];
    /** Netze: je Art und Variante {@link #STUFEN}, danach (seit Amrum E1) je Art und Variante {@link #FERN} gröbere; null: Art kommt nicht vor. */
    private final TreeMesh[] netze = new TreeMesh[Gehoelz.ARTEN * VARIANTEN * (STUFEN + FERN)];
    /** Größter Abstand eines Scheitels vom Stamm je Netz der Pflanzen (m, ungestreckt), für die Hüllen. */
    private final float[] weite0 = new float[Gehoelz.ARTEN * VARIANTEN];
    /** Seit Amrum E1: je Pflanze Mitte und Halbmesser der Hülle (x, y, z, r) im Raum der Bauten. */
    private final float[] huelle;
    private final float[] hoehe0 = new float[Gehoelz.ARTEN * VARIANTEN], radius0 = new float[Gehoelz.ARTEN * VARIANTEN];
    private final int[] erster = new int[netze.length], zahl = new int[netze.length];
    private final int[] netzVon;        // je Pflanze: Art · VARIANTEN + Variante
    /**
     * Seit P12c3: je Netz (Art · VARIANTEN + Variante) das Laub des Tags am nahen Netz: Fläche (m²), Farbe (RGB, nach
     * Fläche gemittelt), Höhe unten und oben (5 % und 99 % der Laubpunkte, m), Farbe der Rinde, Halbmesser des Stamms (m).
     */
    private final double[][] laubDaten = new double[Gehoelz.ARTEN * VARIANTEN][];
    private final Puffer scheitel, pflanzen, kopf, liste, licht, ohneBau;
    private final Bild leer;
    private final Zeichner zBaum, zSchatten;
    private final Kernel kLicht;
    private final Abtaster punkt;
    /** Seit Wetter W4: kein Wetter, leere Wolkenkarte, Abtaster der Karte (linear, wiederholt) – Schnee auf Halmen und Laub. */
    private final Puffer ohneWetter;
    private final Bild ohneKarte;
    private final Abtaster wiederholt;
    private final ByteBuffer kopfB, listeB;
    private final long start = System.nanoTime();

    // ---- Halme (F135 A)
    /** Halme an oder aus (mit {@link #an}); Übergang in das Material zwischen {@link #halmVon} und {@link #halmBis} (m) [G]. */
    public volatile boolean halmeAn = true;
    public volatile double halmVon = 22, halmBis = 30, halmHoehe = 1;
    /** Ringe um das Auge: äußerer Radius (m), Kante der Zelle (m), Halme je Büschel [G]. */
    static final double[][] RINGE = {{6, 0.25, 8}, {14, 0.45, 7}, {30, 0.9, 6}};
    static final int HALME = 8, BUESCHEL_MAX = 16000;
    /** Seit Amrum H1: Gras im Wald, nur mit {@link #fein}; keine Art der Gestaltkarte, nur ein Wuchs in {@code halm.vert}. */
    static final int WALDGRAS = 40;
    private Gelaende halmGelaende;
    private Gestalt halmGestalt;
    private Boden halmBoden;
    private double[] halmAuge;
    private int bueschelZahl;
    private ByteBuffer bueschelB;
    private final Puffer bueschel, halmKopf;
    private final Zeichner zHalm;

    /** Aus einem Gebiet ({@code bau/gehoelz.bin}); null, wenn es keine Gehölze hat. */
    public static Bewuchsbild aus(Geraet g, Konto konto, File gebiet) throws IOException {
        Gehoelz h = Gehoelz.lies(new File(gebiet, "bau"));
        return h == null || h.pflanzen.isEmpty() ? null : new Bewuchsbild(g, konto, h);
    }

    public Bewuchsbild(Geraet g, Konto konto, Gehoelz gehoelz) {
        this.g = g;
        this.konto = konto;
        this.gehoelz = gehoelz;
        arten[Gehoelz.ESCHE] = Species.ash();
        arten[Gehoelz.SCHWARZERLE] = Species.alder();
        arten[Gehoelz.EBERESCHE] = Species.rowan();
        arten[Gehoelz.SALWEIDE] = Species.goatWillow();
        arten[Gehoelz.HOLUNDER] = Species.elder();
        arten[Gehoelz.HUNDSROSE] = Species.dogRose();
        int[] jeArt = gehoelz.zahlJeArt();                                   // seit Amrum E1: Nadelbäume nur, wo es welche gibt
        if (jeArt[Gehoelz.KIEFER] > 0) arten[Gehoelz.KIEFER] = Species.coastPine();
        if (jeArt[Gehoelz.FICHTE] > 0) arten[Gehoelz.FICHTE] = Species.coastSpruce();
        long platz = 0;
        for (int a = 0; a < Gehoelz.ARTEN; a++)
            for (int v = 0; v < VARIANTEN && arten[a] != null; v++) {
                int av = a * VARIANTEN + v;
                TreeModel m = TreeGenerator.grow(arten[a], 1000L * a + 17L * v + 3, 1f);
                hoehe0[av] = m.height;
                netze[av * STUFEN] = TreeMesh.build(m, 1);
                // Halbmesser der Krone, wie das Laub ihn zeigt (90 % der Laubpunkte um den Stamm), nicht die Reichweite der Äste
                radius0[av] = Math.max(0.3f, kronenRadius(netze[av * STUFEN], m.crownRadius));
                netze[av * STUFEN + 1] = TreeMesh.build(m, 2);
                netze[av * STUFEN + 2] = TreeMesh.silhouette(m, 8, 5);
                for (int s = 0; s < STUFEN; s++) platz += 3L * netze[av * STUFEN + s].nt;
                netze[fern(av, 0)] = TreeMesh.silhouetteFern(m, 5, 3);
                netze[fern(av, 1)] = TreeMesh.silhouetteFern(m, 4, 2);
                for (int s = 0; s < FERN; s++) platz += 3L * netze[fern(av, s)].nt;
                for (int s = 0; s < STUFEN; s++) {
                    TreeMesh t = netze[av * STUFEN + s];
                    for (int i = 0; i < t.nv; i++) weite0[av] = Math.max(weite0[av], (float) Math.hypot(t.pos[3 * i], t.pos[3 * i + 2]));
                }
            }
        scheitel = Puffer.speicher(g, konto, "Bewuchs, Scheitel", 4L * FLOATS * platz);
        // Pflanzen
        int n = gehoelz.pflanzen.size();
        netzVon = new int[n];
        float[] p = new float[12 * n];
        huelle = new float[4 * n];
        for (int i = 0; i < n; i++) {
            Gehoelz.Pflanze q = gehoelz.pflanzen.get(i);
            int v = (int) (zufall(i, 1) * VARIANTEN) % VARIANTEN, av = q.art * VARIANTEN + v;
            netzVon[i] = av;
            float rO = q.krone[0], rN = q.krone[2], rW = q.krone[4], rS = q.krone[6];
            float sx = (rO + rW) / (2 * radius0[av]), sz = (rN + rS) / (2 * radius0[av]), sy = q.hoehe / hoehe0[av];
            int o = 12 * i;
            p[o] = q.x; p[o + 1] = q.boden - 0.1f; p[o + 2] = q.z; p[o + 3] = (float) ((zufall(i, 2) - 0.5) * 0.6);   // Drehung ±0,3 rad [G]
            p[o + 4] = sx; p[o + 5] = sy; p[o + 6] = sz; p[o + 7] = (float) zufall(i, 3);
            p[o + 8] = (rO - rW) / 2; p[o + 9] = (rS - rN) / 2; p[o + 10] = hoehe0[av]; p[o + 11] = 0;
            // Hülle: die Pflanze gestreckt, die Krone versetzt, dazu die größte Biegung im Wind (bewuchs.glsl: 0,08 mal 1,3 und 0,02 der Höhe, Laub 0,24 m)
            float quer = weite0[av] * Math.max(Math.abs(sx), Math.abs(sz)) + (float) Math.hypot(p[o + 8], p[o + 9]) + 0.13f * q.hoehe + 0.3f, hoch = 0.55f * q.hoehe + 0.5f;
            huelle[4 * i] = q.x; huelle[4 * i + 1] = q.boden + 0.5f * q.hoehe; huelle[4 * i + 2] = q.z; huelle[4 * i + 3] = (float) Math.hypot(quer, hoch);
        }
        pflanzen = Puffer.speicher(g, konto, "Bewuchs, Pflanzen", 4L * Math.max(12, p.length));
        pflanzen.schreibe(p);
        kopf = Puffer.speicher(g, konto, "Bewuchs, Kopf", KOPF);
        liste = Puffer.speicher(g, konto, "Bewuchs, Liste", 4L * Math.max(4, 4 * n));
        licht = Puffer.speicher(g, konto, "Bewuchs, Himmelslicht", 9 * 16);
        ohneBau = Puffer.speicher(g, konto, "Bewuchs, ohne Schatten", 256);
        ohneBau.schreibe(new float[64]);
        leer = new Bild(g, konto, "Bewuchs, ohne Schatten", 1, 1, Bild.R32F);
        leer.schreibe(new float[] {1});
        kopfB = ByteBuffer.allocateDirect(KOPF).order(ByteOrder.nativeOrder());
        listeB = ByteBuffer.allocateDirect(4 * 4 * Math.max(1, n)).order(ByteOrder.nativeOrder());
        String pf = "/com/dan/render/bewuchs/";
        Kernel.Bindung P = Kernel.Bindung.PUFFER, X = Kernel.Bindung.TEXTUR;
        Zeichner.Art art = new Zeichner.Art();
        art.farben = new int[] {Bild.RGBA16F};
        // seit Wetter W4: 12 und 13 das Wetter (baum.frag); 10 und 11 sind die Plätze der Halme, für die Gehölze unbenutzt
        zBaum = Zeichner.lade(g, pf + "baum.vert", pf + "baum.frag", 0, null, art, P, P, P, P, P, P, X, P, X, X, P, P, P, X);
        Zeichner.Art st = new Zeichner.Art();
        st.farben = new int[0];
        st.vergleich = VK_COMPARE_OP_LESS_OR_EQUAL;
        zSchatten = Zeichner.lade(g, pf + "schatten.vert", pf + "schatten.frag", 4, null, st, P, P, P, P, P);
        kLicht = Kernel.lade(g, pf + "licht.comp", 0, null, P, X, P);
        punkt = new Abtaster(g, false, false);
        bueschel = Puffer.speicher(g, konto, "Bewuchs, Büschel", 48L * BUESCHEL_MAX);
        halmKopf = Puffer.speicher(g, konto, "Bewuchs, Halme", 16);
        bueschelB = ByteBuffer.allocateDirect(48 * BUESCHEL_MAX).order(ByteOrder.nativeOrder());
        zHalm = Zeichner.lade(g, pf + "halm.vert", pf + "baum.frag", 0, null, art, P, P, P, P, P, P, X, P, X, X, P, P, P, X);
        ohneWetter = Puffer.speicher(g, konto, "Bewuchs, ohne Wetter", 256);
        ohneWetter.schreibe(new float[64]);
        ohneKarte = new Bild(g, konto, "Bewuchs, ohne Wolkenkarte", 1, 1, Bild.R32F);
        ohneKarte.schreibe(new float[] {0.5f});
        wiederholt = new Abtaster(g, true, true);
        baue(300);
    }

    /** Stelle der gröberen Krone s (0, 1) von Art und Variante av in {@link #netze}. */
    private static int fern(int av, int s) { return Gehoelz.ARTEN * VARIANTEN * STUFEN + av * FERN + s; }

    @Override public String name() { return "Bewuchs"; }

    /** Laub und Rinde eines gebauten Netzes (Scheitel zu FLOATS wie im Puffer). */
    static double[] laubDaten(float[] d, int w, float h0) {
        double la = 0, lr = 0, lg = 0, lb = 0, ba = 0, br = 0, bg = 0, bb = 0;
        List<Float> ys = new ArrayList<>(), stamm = new ArrayList<>();
        for (int o = 0; o + 3 * FLOATS <= w; o += 3 * FLOATS) {
            int a = o, b = o + FLOATS, c = o + 2 * FLOATS;
            double ux = d[b] - d[a], uy = d[b + 1] - d[a + 1], uz = d[b + 2] - d[a + 2], vx = d[c] - d[a], vy = d[c + 1] - d[a + 1], vz = d[c + 2] - d[a + 2];
            double f = 0.5 * Math.sqrt(Math.pow(uy * vz - uz * vy, 2) + Math.pow(uz * vx - ux * vz, 2) + Math.pow(ux * vy - uy * vx, 2));
            boolean laub = d[a + 7] > 0.5f;
            double r = (d[a + 8] + d[b + 8] + d[c + 8]) / 3, g = (d[a + 9] + d[b + 9] + d[c + 9]) / 3, bl = (d[a + 10] + d[b + 10] + d[c + 10]) / 3;
            if (laub) {
                la += f;
                lr += f * r;
                lg += f * g;
                lb += f * bl;
                for (int e = 0; e < 3; e++) ys.add(d[o + e * FLOATS + 1]);
            } else {
                ba += f;
                br += f * r;
                bg += f * g;
                bb += f * bl;
                for (int e = 0; e < 3; e++)
                    if (d[o + e * FLOATS + 1] < 0.15f * h0) stamm.add((float) Math.hypot(d[o + e * FLOATS], d[o + e * FLOATS + 2]));
            }
        }
        ys.sort(null);
        stamm.sort(null);
        double y0 = ys.isEmpty() ? 0.4 * h0 : ys.get((int) (0.05 * (ys.size() - 1))), y1 = ys.isEmpty() ? h0 : ys.get((int) (0.99 * (ys.size() - 1)));
        double sr = stamm.isEmpty() ? 0.02 * h0 : stamm.get((int) (0.9 * (stamm.size() - 1)));
        return new double[] {la, la > 0 ? lr / la : 0, la > 0 ? lg / la : 0, la > 0 ? lb / la : 0, y0, y1,
                ba > 0 ? br / ba : 0.1, ba > 0 ? bg / ba : 0.08, ba > 0 ? bb / ba : 0.06, sr};
    }

    /**
     * Seit P12c3: die Kronen für die Referenz ({@code render.reference.Kronen}, F138 A), mit dem Laub des zuletzt gebauten
     * Tags. Je Pflanze 15 Werte im Raum der Bauten (x = Ost − e0, z = n0 − Nord): Mitte der Krone x, z; Boden (m NHN);
     * Halbachsen O–W und N–S (m); Höhe der Krone unten und oben über dem Boden (m); Blattfläche je Volumen (m²/m³);
     * Halbmesser des Stamms (m); Laub RGB; Rinde RGB.
     */
    public synchronized float[][] kronen() {
        int n = gehoelz.pflanzen.size();
        float[][] k = new float[n][];
        for (int i = 0; i < n; i++) {
            Gehoelz.Pflanze q = gehoelz.pflanzen.get(i);
            int av = netzVon[i];
            double[] L = laubDaten[av];
            if (L == null) continue;
            float rO = q.krone[0], rN = q.krone[2], rW = q.krone[4], rS = q.krone[6];
            double sx = (rO + rW) / (2 * radius0[av]), sz = (rN + rS) / (2 * radius0[av]), sy = q.hoehe / hoehe0[av];
            double r0 = radius0[av], v0 = 4.0 / 3 * Math.PI * r0 * r0 * Math.max(0.1, (L[5] - L[4]) / 2);
            double lad = L[0] / v0 / Math.cbrt(sx * sy * sz);
            k[i] = new float[] {q.x + (rO - rW) / 2, q.z + (rS - rN) / 2, q.boden - 0.1f, (rO + rW) / 2, (rN + rS) / 2, (float) (L[4] * sy), (float) (L[5] * sy),
                    (float) lad, (float) (L[9] * 0.5 * (sx + sz)), (float) L[1], (float) L[2], (float) L[3], (float) L[6], (float) L[7], (float) L[8]};
        }
        return k;
    }

    static float kronenRadius(TreeMesh m, float vorgabe) {
        float[] r = new float[m.nv];
        int n = 0;
        for (int i = 0; i < m.nv; i++)
            if (m.part[i] != TreeMesh.BARK && m.part[i] != TreeMesh.CONE) r[n++] = (float) Math.hypot(m.pos[3 * i], m.pos[3 * i + 2]);
        if (n < 10) return vorgabe;
        float[] a = java.util.Arrays.copyOf(r, n);
        java.util.Arrays.sort(a);
        return a[(int) (0.90 * (n - 1))];
    }

    /** Seit P12c: die Halme brauchen das Gelände (Höhe), die Gestaltkarte (Art) und den Boden (Albedo wie die Clipmap). */
    public void halme(Gelaende gelaende, Gestalt gestalt, Boden boden) {
        halmGelaende = gelaende;
        halmGestalt = gestalt;
        halmBoden = boden;
        halmAuge = null;
    }

    /** Zahl der Büschel im letzten Bild. */
    public int bueschel() { return bueschelZahl; }
    /** Seit P13b: Büschel je Art der letzten Auswahl (Index = Art, wie sie an die Karte geht; für Prüfungen). */
    public final int[] bueschelJeArt = new int[32];

    static boolean grasArt(int art) {
        return art == Gestalt.FENNE || art == Gestalt.DUENE || art == Gestalt.SALZWIESE || art == Gestalt.DEICH || art == Gestalt.WARFT || art == Gestalt.GRASWEG
                || art >= com.dan.core.szene.Zonen.ART_PIONIER && art <= com.dan.core.szene.Zonen.ART_FENNE_UNTEN;
    }

    /**
     * Seit P13b (F152 A): die Zonen der Salzwiese (Arten 6–9 der Gestalt, {@code core.szene.Zonen}) für die Halme; aus:
     * die Art ohne Zone, die Halme wie vor P13b.
     */
    public volatile boolean zonenAn = !"aus".equals(System.getProperty("lauf.vegetation"));
    private boolean zonenGelegt;
    private int tagGelegt = -2;

    /** Die Büschel um das Auge (Raum der Bauten), auf einem festen Raster der Welt je Ring. */
    private void bueschelBauen(double[] auge) {
        bueschelB.clear();
        java.util.Arrays.fill(bueschelJeArt, 0);
        int z = 0;
        double r0 = 0;
        for (int ring = 0; ring < RINGE.length; ring++) {
            double r1 = RINGE[ring][0], c = RINGE[ring][1];
            int halme = (int) RINGE[ring][2];
            int i0 = (int) Math.floor((auge[0] - r1) / c), i1 = (int) Math.floor((auge[0] + r1) / c);
            int j0 = (int) Math.floor((auge[2] - r1) / c), j1 = (int) Math.floor((auge[2] + r1) / c);
            for (int j = j0; j <= j1 && z < BUESCHEL_MAX; j++)
                for (int i = i0; i <= i1 && z < BUESCHEL_MAX; i++) {
                    long h = ((long) i * 73856093L) ^ ((long) j * 19349663L) ^ (ring * 83492791L);
                    double x = (i + zufall((int) h, 11)) * c, zz = (j + zufall((int) h, 12)) * c;
                    double d = Math.hypot(x - auge[0], zz - auge[2]);
                    if (d < r0 || d >= r1) continue;
                    double ost = gehoelz.e0 + x, nord = gehoelz.n0 - zz;
                    int[] w = halmGestalt.bei(ost, nord);
                    if (w == null) continue;
                    int art = zonenAn ? w[0] : com.dan.core.szene.Zonen.ohneZone(w[0]);
                    // seit Amrum H1: Gras im Wald (Drahtschmiele), in Flecken, im Licht unter den Kronen
                    if (fein && feines != null && art == Gestalt.KEINE) {
                        float[] wald = feines.waldBei(x, zz);
                        double fleck = 0.5 + 0.5 * Math.sin(x * 0.31 + 2 * Math.sin(zz * 0.17)) * Math.sin(zz * 0.27 + 1.7 * Math.sin(x * 0.13));
                        if (wald[0] < 0.3 || zufall((int) h, 15) > 0.15 + 0.75 * fleck) continue;
                        float yw = halmGelaende.hoehe(ost, nord, 1);
                        if (Float.isNaN(yw)) continue;
                        double hell = (0.55 + 0.45 * wald[1]) * (0.8 + 0.4 * zufall((int) h, 16));
                        bueschelB.putFloat((float) x).putFloat(yw).putFloat((float) zz).putFloat(WALDGRAS);
                        bueschelB.putFloat((float) (0.062 * hell)).putFloat((float) (0.084 * hell)).putFloat((float) (0.028 * hell)).putFloat((float) zufall((int) h, 13));
                        bueschelB.putFloat(halme).putFloat((float) c).putFloat(0).putFloat(0);
                        z++;
                        continue;
                    }
                    if (!grasArt(art)) continue;
                    if (art == Gestalt.DUENE && zufall((int) h, 14) < 0.4) continue;   // seit Sylt U6a: Strandhafer in Horsten, Sand dazwischen [G]
                    float y = halmGelaende.hoehe(ost, nord, 1);
                    if (Float.isNaN(y)) continue;
                    double[] alb = halmBoden.pixel(ost, nord);
                    int n = w[0] == Gestalt.GRASWEG ? Math.max(2, halme / 3) : halme;
                    if (art >= com.dan.core.szene.Zonen.ART_PIONIER && art <= com.dan.core.szene.Zonen.ART_FENNE_UNTEN)
                        n = Math.max(1, (int) Math.round(n * flaechenFaktor(art, tag > 0 ? tag : 300)));   // F157 A
                    if (art >= 0 && art < bueschelJeArt.length) bueschelJeArt[art]++;
                    bueschelB.putFloat((float) x).putFloat(y).putFloat((float) zz).putFloat(art);
                    bueschelB.putFloat((float) alb[0]).putFloat((float) alb[1]).putFloat((float) alb[2]).putFloat((float) zufall((int) h, 13));
                    bueschelB.putFloat(n).putFloat((float) c).putFloat(0).putFloat(0);
                    z++;
                }
            r0 = r1;
        }
        bueschelB.flip();
        bueschelZahl = z;
        halmAuge = auge.clone();
    }

    /**
     * F157 A: Anteil der Halme je Büschel einer Zone, damit Breite × Höhe der Halme im Mittel nicht über der Klasse
     * Salzwiese (0,006 × 0,12 m) liegt; Höhen und Breiten wie in {@code halm.vert} für den Tag im Jahr. Höchstens 1.
     */
    static double flaechenFaktor(int art, double tag) {
        double s = 0.5 - 0.5 * Math.cos(2 * Math.PI * (tag - 20.0) / 365.25), f;
        switch (art) {
            case com.dan.core.szene.Zonen.ART_PIONIER -> f = 0.010 * (0.04 + s * 0.16);
            case com.dan.core.szene.Zonen.ART_SALZ_UNTEN -> f = 0.005 * (0.08 + s * 0.07);
            case com.dan.core.szene.Zonen.ART_SALZ_OBEN -> f = 0.006 * (0.15 + s * 0.15);
            case com.dan.core.szene.Zonen.ART_FENNE_UNTEN -> f = 0.005 * 1.5 * (0.04 + s * 0.04);
            default -> { return 1; }
        }
        return Math.min(1, 0.006 * 0.12 / f);
    }

    static double zufall(int i, int k) {
        long h = (i * 0x9E3779B97F4A7C15L) ^ (k * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Seit P12c3: fester Tag im Jahr für das Laub (für Prüfungen); 0 oder weniger: der Tag der Zeit. */
    public volatile int tagFest = 0;

    /** Seit P12c3: der Tag des Laubs zur Zeit t (UTC, oder {@link #tagFest}). */
    public int tagFuer(java.time.Instant t) { return tagFest > 0 ? tagFest : t.atZone(ZoneOffset.UTC).getDayOfYear(); }

    /** Netze und Laub für den Tag im Jahr (1 … 365) bauen und hochladen. */
    public synchronized void baue(int t) {
        if (t == tag) return;
        List<float[]> teile = new ArrayList<>();
        int z = 0;
        float[] col = new float[3];
        for (int k = 0; k < netze.length; k++) {
            TreeMesh m = netze[k];
            if (m == null) continue;
            int av = k < fern(0, 0) ? k / STUFEN : (k - fern(0, 0)) / FERN;
            Species sp = arten[av / VARIANTEN];
            Season s = Season.of(sp, t, 0);
            float[] farbe = new float[3 * m.nv];
            s.colorize(m, farbe);
            float h0 = hoehe0[av];
            // Laub, das noch hängt: Blätter mit eigener Schwelle; Ballen (ohne Blattnummer) nach dem Anteil
            float bleibt = s.evergreen ? 1 : s.foliage * (1 - s.drop);
            float[] d = new float[3 * m.nt * FLOATS];
            int w = 0;
            for (int tr = 0; tr < m.nt; tr++) {
                int i0 = m.tri[3 * tr];
                byte teil = m.part[i0];
                boolean laub = teil != TreeMesh.BARK && teil != TreeMesh.CONE;
                if (laub) {
                    int li = m.leaf[i0];
                    if (li >= 0 && li < m.leafIds.length) {
                        if (s.fallen(m, li, 0) || s.foliage <= 0.02f) continue;
                    } else if (zufall(tr + 7919 * k, 9) >= bleibt) continue;
                }
                for (int e = 0; e < 3; e++) {
                    int i = m.tri[3 * tr + e];
                    float y = m.pos[3 * i + 1];
                    d[w++] = m.pos[3 * i]; d[w++] = y; d[w++] = m.pos[3 * i + 2];
                    d[w++] = (float) Math.pow(Math.max(0, Math.min(1, y / h0)), 1.5);
                    d[w++] = m.nrm[3 * i]; d[w++] = m.nrm[3 * i + 1]; d[w++] = m.nrm[3 * i + 2]; d[w++] = laub ? 1 : 0;
                    d[w++] = farbe[3 * i]; d[w++] = farbe[3 * i + 1]; d[w++] = farbe[3 * i + 2];
                    d[w++] = (float) zufall(m.leaf[i] + 31 * k, 5);
                }
            }
            if (k < fern(0, 0) && k % STUFEN == 0) laubDaten[av] = laubDaten(d, w, h0);
            erster[k] = z;
            zahl[k] = w / FLOATS;
            z += zahl[k];
            teile.add(java.util.Arrays.copyOf(d, w));
        }
        ByteBuffer b = ByteBuffer.allocateDirect(4 * FLOATS * Math.max(1, z)).order(ByteOrder.nativeOrder());
        for (float[] f : teile) for (float v : f) b.putFloat(v);
        b.flip();
        if (z > 0) scheitel.schreibe(b, 0);
        tag = t;
    }

    /** Zahl der Dreiecke der Stufe s (über alle Arten und Varianten, mit dem Laub des Tags). */
    public int dreiecke(int s) {
        int d = 0;
        for (int k = s; k < fern(0, 0); k += STUFEN) d += zahl[k] / 3;
        return d;
    }

    /** Lage des Auges im Raum der Bauten. */
    public double[] auge(Blick b) { return new double[] {b.ost - gehoelz.e0, b.hoehe, gehoelz.n0 - b.nord}; }

    /** Listen der Instanzen: je Liste und Netz Zahl und Anfang in der Folge der Pflanzen; Liste 0 das Bild, die übrigen je Karte des Schattens. */
    private record Listen(int[][] zaehl, int[][] anfang, int[] folge, int[][] jeKarte) { }

    /** Ordnet die Pflanzen: {@code netz[l][i]} ist das Netz der Pflanze i in der Liste l (−1: nicht). */
    private Listen ordne(int[][] netz, int[][] jeKarte) {
        int G = netze.length, n = gehoelz.pflanzen.size(), o = 0;
        int[][] zaehl = new int[netz.length][G], anfang = new int[netz.length][G];
        for (int l = 0; l < netz.length; l++) for (int i = 0; i < n; i++) if (netz[l][i] >= 0) zaehl[l][netz[l][i]]++;
        for (int l = 0; l < netz.length; l++) for (int k = 0; k < G; k++) { anfang[l][k] = o; o += zaehl[l][k]; }
        int[] folge = new int[o];
        for (int l = 0; l < netz.length; l++) {
            int[] pos = anfang[l].clone();
            for (int i = 0; i < n; i++) if (netz[l][i] >= 0) folge[pos[netz[l][i]]++] = i;
        }
        return new Listen(zaehl, anfang, folge, jeKarte);
    }

    /** Alle Pflanzen, wie seit P12c: Schatten nah (mittleres Netz), fern und alle (Silhouette). */
    private Listen listenVoll(double[] auge) {
        int n = gehoelz.pflanzen.size();
        int[][] netz = new int[4][n];
        java.util.Arrays.fill(jeStufe, 0);
        for (int i = 0; i < n; i++) {
            Gehoelz.Pflanze q = gehoelz.pflanzen.get(i);
            double d = Math.hypot(q.x - auge[0], q.z - auge[2]);
            int stufe = d < weitNah ? 0 : d < weitMittel ? 1 : 2, av = netzVon[i];
            boolean nahS = d < schattenNah;
            jeStufe[stufe]++;
            netz[0][i] = av * STUFEN + stufe;
            netz[1][i] = nahS ? av * STUFEN + 1 : -1;
            netz[2][i] = nahS ? -1 : av * STUFEN + 2;
            netz[3][i] = av * STUFEN + 2;
        }
        java.util.Arrays.fill(gezeichnet, n);
        return ordne(netz, new int[][] {{1}, {1, 2}, {3}});
    }

    /**
     * Seit Amrum E1: nur, was zu sehen ist. Eine Hülle fällt weg, wenn sie ganz außerhalb einer Seite des Bildkegels liegt; ein
     * Schattenwerfer, wenn seine Hülle außerhalb der Karte liegt oder die Hüllen am Anfang und am Ende seines Schattens
     * außerhalb derselben Seite. Beides ist vorsichtig: im Zweifel wird gezeichnet.
     */
    private Listen listenSparsam(Bildziel z, double[] auge) {
        int n = gehoelz.pflanzen.size();
        int[][] netz = new int[4][n];
        java.util.Arrays.fill(jeStufe, 0);
        java.util.Arrays.fill(gezeichnet, 0);
        double[][] seiten = seiten(z.blick.ansichtProjektion());
        double[] karten = z.werte.get("Bau/Kaskaden");
        double[] so = z.werte.get("Himmel/Sonne"), mo = z.werte.get("Himmel/Mond");
        double[] l = so != null && so[1] > Math.sin(Math.toRadians(-0.5)) ? so : mo != null && mo[1] > Math.sin(Math.toRadians(2)) ? mo : null;   // wie render.bau
        double kr = kruemmung > 0 ? 1 / (2 * kruemmung) : 0, nah = weitNah, mittel = weitMittel, fern = weitFern, grob = weitGrob, grund = schattenGrund;
        boolean grob0 = grobFern;
        for (int i = 0; i < n; i++) {
            double x = huelle[4 * i] - auge[0], zz = huelle[4 * i + 2] - auge[2], d2 = x * x + zz * zz, d = Math.sqrt(d2);
            double y = huelle[4 * i + 1] - auge[1] - d2 * kr, r = huelle[4 * i + 3] + d2 * kr * 0.02 + 0.05;
            int av = netzVon[i];
            boolean imBild = true;
            for (double[] s : seiten) if (s[0] * x + s[1] * y + s[2] * zz + s[3] < -r) { imBild = false; break; }
            if (imBild) {
                int stufe = d < nah ? 0 : d < mittel ? 1 : 2;
                jeStufe[stufe]++;
                gezeichnet[0]++;
                netz[0][i] = !grob0 || d < fern ? av * STUFEN + stufe : fern(av, d < grob ? 0 : 1);
            } else netz[0][i] = -1;
            netz[1][i] = netz[2][i] = netz[3][i] = -1;
            if (karten == null || l == null) continue;
            // der Schatten reicht vom Gehölz bis grund m unter seinen Fuß, bei tiefer Sonne höchstens 4 km weit
            boolean schattet = imBild;
            if (!schattet) {
                double lang = Math.min(4000, (2 * r + grund) / Math.max(1e-3, l[1])), ex = x - l[0] * lang, ey = y - l[1] * lang, ez = zz - l[2] * lang;
                schattet = true;
                for (double[] s : seiten)
                    if (s[0] * x + s[1] * y + s[2] * zz + s[3] < -r && s[0] * ex + s[1] * ey + s[2] * ez + s[3] < -r) { schattet = false; break; }
            }
            if (!schattet) continue;
            for (int k = 0; k < 3 && 16 * k + 15 < karten.length; k++) {
                int o = 16 * k;
                double sk = Math.sqrt(karten[o] * karten[o] + karten[o + 4] * karten[o + 4] + karten[o + 8] * karten[o + 8]) * r;
                if (Math.abs(karten[o] * x + karten[o + 4] * y + karten[o + 8] * zz + karten[o + 12]) > 1 + sk
                        || Math.abs(karten[o + 1] * x + karten[o + 5] * y + karten[o + 9] * zz + karten[o + 13]) > 1 + sk) continue;
                if (!grob0 && k == 0 && d >= schattenNah) continue;
                gezeichnet[1 + k]++;
                netz[1 + k][i] = !grob0 ? k < 2 && d < schattenNah ? av * STUFEN + 1 : av * STUFEN + 2
                        : k == 2 ? fern(av, 0) : d < (k == 0 ? schattenNah : nah) ? av * STUFEN + 1 : av * STUFEN + 2;
            }
        }
        return ordne(netz, new int[][] {{1}, {2}, {3}});
    }

    /**
     * Die vier Seiten des Bildkegels (links, rechts, oben, unten; Normale nach innen, auf Länge 1) aus Projektion mal
     * Ansicht, für Lagen relativ zum Auge, dazu die Ebene durch das Auge quer zum Blick.
     */
    static double[][] seiten(float[] m) {
        double[][] s = new double[5][4];
        for (int j = 0; j < 4; j++) {
            double w = m[4 * j + 3], x = m[4 * j], y = m[4 * j + 1];
            s[0][j] = w + x; s[1][j] = w - x; s[2][j] = w + y; s[3][j] = w - y; s[4][j] = w;
        }
        for (double[] e : s) {
            double k = Math.sqrt(e[0] * e[0] + e[1] * e[1] + e[2] * e[2]);
            for (int j = 0; j < 4; j++) e[j] /= Math.max(k, 1e-12);
        }
        return s;
    }

    /** Kopf der Gehölze: Ansicht, Auge, Wind. */
    private void kopfFuellen(Blick b, double[] auge) {
        kopfB.clear();
        for (float f : b.ansichtProjektion()) kopfB.putFloat(f);
        float hx = (float) auge[0], hy = (float) auge[1], hz = (float) auge[2];
        double R = kruemmung;
        kopfB.putFloat(hx).putFloat(hy).putFloat(hz).putFloat(R > 0 ? (float) (1 / (2 * R)) : 0);
        kopfB.putFloat((float) (auge[0] - hx)).putFloat((float) (auge[1] - hy)).putFloat((float) (auge[2] - hz)).putFloat((float) b.hoehe);
        double t = Double.isNaN(windZeit) ? (System.nanoTime() - start) * 1e-9 : windZeit;
        kopfB.putFloat((float) windU).putFloat((float) -windV).putFloat((float) (t % 3600)).putFloat((float) boeig);
        kopfB.flip();
    }

    /** Seit Amrum H1: baut die feinen Gehölze für den Tag im Jahr vorab (sonst mit dem ersten Bild, das sie braucht; einige Sekunden). */
    public synchronized void feinVorbereiten(int tag) {
        if (feines == null) feines = new Feinbewuchs(g, konto, gehoelz, tag, halmGestalt == null || halmGelaende == null ? null : (o, n) -> {
            int[] w = halmGestalt.bei(o, n);
            return w != null && Gestalt.weg(w[0]) && w[0] != Gestalt.GRASWEG;
        }, (o, n) -> halmGelaende.hoehe(o, n, 1));
    }

    /** Seit Amrum H1: Klassen, Dreiecke und Speicher der feinen Gehölze; null ohne. */
    public String feinBericht() { return feines == null ? null : feines.bericht(); }
    /** Seit Amrum H1: Gehölze je Stufe (drei Netze, gebacken) und Dreiecke im letzten Bild. */
    public int[] feinJeStufe() { return feines == null ? new int[4] : feines.jeStufe.clone(); }
    public long feinDreiecke() { return feines == null ? 0 : feines.dreiecke; }

    /** Seit Amrum H1: Tiefe, Bild und Schatten der feinen Gehölze. */
    private void zeichneFein(Ablauf a, Bildziel z, double[] auge) {
        feinVorbereiten(tag);
        feines.tag(tag);
        if (laubSofort) feines.warte();
        kopfFuellen(z.blick, auge);
        a.durchgang("Bewuchs, Kopf", new Ablauf.Zugriff[] {new Ablauf.Zugriff(kopf, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)},
                c -> vkCmdUpdateBuffer(c, kopf.handle, 0, kopfB));
        feines.vorbereiten(a, z, auge, kruemmung, schattenGrund, gezeichnet, Double.isNaN(windZeit) ? (System.nanoTime() - start) * 1e-9 : windZeit);
        // Luft im Schatten der Kronen streut kaum: wie viel davon das Auge umgibt (render.air liest es mit dem nächsten Bild)
        double ueber = halmGelaende == null ? 0 : auge[1] - halmGelaende.hoehe(gehoelz.e0 + auge[0], gehoelz.n0 - auge[2], 1);
        z.werte.put("Bewuchs/Waldluft", new double[] {(1 - feines.waldBei(auge[0], auge[2])[1]) * Math.max(0, Math.min(1, (14 - (Double.isNaN(ueber) ? 99 : ueber)) / 8))});
        Bild ansicht = z.geteilt("Himmel/Ansicht"), durch = z.geteilt("Himmel/Durchlaessigkeit");
        Puffer hw = z.puffer("Himmel/Werte");
        a.rechne("Bewuchs, Himmelslicht", kLicht, kLicht.satz(hw, punkt.an(ansicht), licht), null, 1, 1, 1,
                Ablauf.und(Ablauf.liest(Ablauf.RECHNEN, hw), Ablauf.textur(Ablauf.RECHNEN, ansicht), Ablauf.schreibt(licht)));
        Bild atlas = z.geteilt.get("Bau/Schatten");
        Puffer bauW = z.puffer.get("Bau/Schattenwerte");
        boolean mit = atlas != null && bauW != null;
        Feinbewuchs.Umfeld u = new Feinbewuchs.Umfeld(kopf, hw, durch, licht, ansicht, mit ? atlas : leer, mit ? bauW : ohneBau, z.puffer.getOrDefault("Wetter/Werte", ohneWetter),
                z.geteilt.getOrDefault("Wetter/Wolken", ohneKarte), leer);
        if (mit) feines.schatten(a, atlas, u);
        feines.bild(a, z, u);
    }

    @Override public void zeichnen(Ablauf a, Bildziel z) {
        if (!an || !fein) {                                                // seit Amrum H1: das Gelände zeichnet keinen Waldboden mehr
            z.geteilt.remove(Feinbewuchs.WALD);
            z.puffer.remove(Feinbewuchs.WALD);
            z.werte.remove("Bewuchs/Waldluft");
        }
        if (!an) return;
        Blick b = z.blick;
        if (z.zeit != null) baue(tagFuer(z.zeit));
        double[] auge = auge(b);
        if (fein) {                                                        // seit Amrum H1
            zeichneFein(a, z, auge);
            halme(a, z, auge);
            return;
        }
        // ---- Listen: Bild nach Stufe, Schatten nah (mittleres Netz), fern und alle (Silhouette); seit Amrum E1 sparsam je Karte
        int G = netze.length;
        Listen ls = sparsam ? listenSparsam(z, auge) : listenVoll(auge);
        int[][] zaehl = ls.zaehl, anfang = ls.anfang;
        listeB.clear();
        for (int v : ls.folge) listeB.putInt(v);
        listeB.flip();
        // ---- Kopf
        kopfFuellen(b, auge);
        a.durchgang("Bewuchs, Kopf", new Ablauf.Zugriff[] {
                new Ablauf.Zugriff(kopf, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0),
                new Ablauf.Zugriff(liste, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)}, c -> {
            vkCmdUpdateBuffer(c, kopf.handle, 0, kopfB);
            // seit Amrum E1 in Stücken: vkCmdUpdateBuffer nimmt höchstens 65536 Byte (ab 5461 Gehölzen mehr)
            for (int off = 0; off < listeB.limit(); off += 65536) {
                ByteBuffer teil = listeB.duplicate();
                teil.position(off).limit(Math.min(listeB.limit(), off + 65536));
                vkCmdUpdateBuffer(c, liste.handle, off, teil.slice().order(ByteOrder.nativeOrder()));
            }
        });
        Bild ansicht = z.geteilt("Himmel/Ansicht"), durch = z.geteilt("Himmel/Durchlaessigkeit");
        Puffer hw = z.puffer("Himmel/Werte");
        a.rechne("Bewuchs, Himmelslicht", kLicht, kLicht.satz(hw, punkt.an(ansicht), licht), null, 1, 1, 1,
                Ablauf.und(Ablauf.liest(Ablauf.RECHNEN, hw), Ablauf.textur(Ablauf.RECHNEN, ansicht), Ablauf.schreibt(licht)));
        // ---- Schatten in die Karte von render.bau
        Bild atlas = z.geteilt.get("Bau/Schatten");
        Puffer bauW = z.puffer.get("Bau/Schattenwerte");
        if (atlas != null && bauW != null) {
            int N = atlas.hoehe, karten = Math.min(3, atlas.breite / Math.max(1, N));
            long satzS = zSchatten.satz(scheitel, pflanzen, kopf, liste, bauW);
            ByteBuffer push = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
            a.zeichne("Bewuchs, Schatten", new Bild[0], null, atlas, null, Ablauf.liest(Ablauf.ZEICHNEN, scheitel, pflanzen, kopf, liste, bauW), c -> {
                try (MemoryStack s = stackPush()) {
                    for (int k = 0; k < karten; k++) {
                        vkCmdSetViewport(c, 0, VkViewport.calloc(1, s).x(k * N).y(0).width(N).height(N).minDepth(0).maxDepth(1));
                        VkRect2D.Buffer sc = VkRect2D.calloc(1, s);
                        sc.get(0).offset().set(k * N, 0);
                        sc.get(0).extent().set(N, N);
                        vkCmdSetScissor(c, 0, sc);
                        push.putInt(0, k);
                        for (int l : ls.jeKarte[k])
                            for (int g2 = 0; g2 < G; g2++)
                                if (zaehl[l][g2] > 0 && zahl[g2] > 0) zSchatten.zeichne(c, satzS, push, zahl[g2], zaehl[l][g2], erster[g2], anfang[l][g2]);
                    }
                }
            });
        }
        boolean halme = halmeBauen(a, auge);
        // ---- Gehölze
        Bild bauB = atlas != null && bauW != null ? atlas : leer;
        Puffer bw = atlas != null && bauW != null ? bauW : ohneBau;
        Puffer wetW = z.puffer.getOrDefault("Wetter/Werte", ohneWetter);        // seit Wetter W4
        Bild wetK = z.geteilt.getOrDefault("Wetter/Wolken", ohneKarte);
        long satz = zBaum.satz(scheitel, pflanzen, kopf, liste, bw, hw, punkt.an(durch), licht, punkt.an(ansicht), punkt.an(bauB), halmKopf, halmKopf, wetW,
                wiederholt.an(wetK));
        a.zeichne("Bewuchs", new Bild[] {z.hdr}, null, z.tiefe, null,
                Ablauf.und(Ablauf.liest(Ablauf.ZEICHNEN, scheitel, pflanzen, kopf, liste, bw, hw, licht, halmKopf, wetW),
                        Ablauf.textur(Ablauf.ZEICHNEN, durch, ansicht, bauB, wetK)),
                c -> {
                    for (int g2 = 0; g2 < G; g2++)
                        if (zaehl[0][g2] > 0 && zahl[g2] > 0) zBaum.zeichne(c, satz, null, zahl[g2], zaehl[0][g2], erster[g2], anfang[0][g2]);
                });
        halmeZeichnen(a, z, halme);
    }

    /** Seit Amrum H1 für sich: Büschel bauen und zeichnen. */
    private void halme(Ablauf a, Bildziel z, double[] auge) { halmeZeichnen(a, z, halmeBauen(a, auge)); }

    private boolean halmeBauen(Ablauf a, double[] auge) {
        // ---- Halme: Büschel neu, wenn das Auge 0,5 m gegangen ist
        boolean halme = halmeAn && halmGelaende != null && halmGestalt != null && halmBoden != null;
        if (halme && (halmAuge == null || Math.hypot(auge[0] - halmAuge[0], auge[2] - halmAuge[2]) > 0.5 || Math.abs(auge[1] - halmAuge[1]) > 2
                || zonenGelegt != zonenAn || tagGelegt != tag)) {
            zonenGelegt = zonenAn;
            tagGelegt = tag;
            bueschelBauen(auge);
            ByteBuffer bb = bueschelB.duplicate();
            ByteBuffer hk = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
            // P13b: der Tag im Jahr für die Halme der Salzwiese (Arten 6–9); ohne Tag Ende Oktober
            hk.putFloat((float) halmVon).putFloat((float) halmBis).putFloat((float) halmHoehe).putFloat(tag > 0 ? tag : 300).flip();
            a.durchgang("Bewuchs, Büschel", new Ablauf.Zugriff[] {
                    new Ablauf.Zugriff(bueschel, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0),
                    new Ablauf.Zugriff(halmKopf, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)}, c -> {
                for (int off = 0; off < bb.limit(); off += 65536) {
                    ByteBuffer teil = bb.duplicate();
                    teil.position(off).limit(Math.min(bb.limit(), off + 65536));
                    vkCmdUpdateBuffer(c, bueschel.handle, off, teil.slice().order(ByteOrder.nativeOrder()));
                }
                vkCmdUpdateBuffer(c, halmKopf.handle, 0, hk);
            });
        }
        return halme;
    }

    private void halmeZeichnen(Ablauf a, Bildziel z, boolean halme) {
        Bild ansicht = z.geteilt("Himmel/Ansicht"), durch = z.geteilt("Himmel/Durchlaessigkeit"), atlas = z.geteilt.get("Bau/Schatten");
        Puffer hw = z.puffer("Himmel/Werte"), bauW = z.puffer.get("Bau/Schattenwerte");
        Bild bauB = atlas != null && bauW != null ? atlas : leer;
        Puffer bw = atlas != null && bauW != null ? bauW : ohneBau;
        Puffer wetW = z.puffer.getOrDefault("Wetter/Werte", ohneWetter);
        Bild wetK = z.geteilt.getOrDefault("Wetter/Wolken", ohneKarte);
        if (halme && bueschelZahl > 0) {
            long satzH = zHalm.satz(scheitel, pflanzen, kopf, liste, bw, hw, punkt.an(durch), licht, punkt.an(ansicht), punkt.an(bauB), bueschel, halmKopf, wetW,
                    wiederholt.an(wetK));
            int bz = bueschelZahl;
            a.zeichne("Bewuchs, Halme", new Bild[] {z.hdr}, null, z.tiefe, null,
                    Ablauf.und(Ablauf.liest(Ablauf.ZEICHNEN, scheitel, pflanzen, kopf, liste, bw, hw, licht, bueschel, halmKopf, wetW),
                            Ablauf.textur(Ablauf.ZEICHNEN, durch, ansicht, bauB, wetK)),
                    c -> zHalm.zeichne(c, satzH, null, 15 * HALME, bz, 0, 0));
        }
    }

    @Override public void close() {
        if (feines != null) feines.close();
        zBaum.close();
        zHalm.close();
        bueschel.close();
        halmKopf.close();
        zSchatten.close();
        kLicht.close();
        punkt.close();
        ohneWetter.close();
        ohneKarte.close();
        wiederholt.close();
        scheitel.close();
        pflanzen.close();
        kopf.close();
        liste.close();
        licht.close();
        ohneBau.close();
        leer.close();
    }
}
