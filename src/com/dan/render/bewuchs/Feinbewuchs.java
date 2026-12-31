package com.dan.render.bewuchs;

import com.dan.core.gpu.Abtaster;
import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Bild;
import com.dan.core.gpu.Bildziel;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Puffer;
import com.dan.core.gpu.Zeichner;
import com.dan.core.szene.Gehoelz;
import com.dan.render.bewuchs.baum.Feinnetz;
import com.dan.render.bewuchs.baum.Fernbild;
import com.dan.render.bewuchs.baum.Season;
import com.dan.render.bewuchs.baum.Species;
import com.dan.render.bewuchs.baum.Zweigbild;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkBufferCopy;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkViewport;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Die feinen Gehölze (seit Amrum H1, {@link Bewuchsbild#fein}): Zweige aus gemalten Nadeln und Blättern statt glatter Ballen.
 * <ul>
 * <li><b>Klassen:</b> je Art bis zu vier Höhen, je mit schmaler und breiter Krone, wie sie im Gebiet vorkommen; jede Pflanze nimmt die nächste und wird nur noch
 * wenig gestreckt ({@link Feinnetz}).</li>
 * <li><b>Stufen</b> nach dem Abstand, gemessen an der Brennweite und der Höhe der Pflanze: drei Netze, dahinter gebackene
 * Ansichten ({@link Fernbild}) auf einem Rechteck. An den Grenzen löst ein Muster die eine Stufe in die andere auf.</li>
 * <li><b>Erst Tiefe, dann Bild:</b> jedes Blatt hat Lücken; der erste Durchgang legt nur die Tiefe, der zweite rechnet das Licht
 * einmal je Bildpunkt. Gezeichnet wird von vorn nach hinten.</li>
 * <li><b>Licht:</b> je Zweig der Anteil des Himmels, den er in der Krone sieht, und je Pflanze das Licht unter dem Bestand,
 * gerechnet aus den Kronen der Nachbarn. Im Wald ist es dunkler als am Rand.</li>
 * <li><b>Schatten:</b> nahe Gehölze mit dem mittleren Netz, alle anderen mit der gebackenen Ansicht aus der Richtung der Sonne.</li>
 * </ul>
 * Ändert sich das Laub mit dem Tag, rechnet ein Faden im Hintergrund die betroffenen Klassen neu; das Bild übernimmt sie, wenn sie fertig sind.
 */
final class Feinbewuchs implements AutoCloseable {
    private static final int NETZE = Feinnetz.STUFEN;
    /** Grenzen der Netze (m bei der Brennweite {@link #F0}); die letzte je Pflanze {@link #FERN_JE_HOEHE} mal ihre Höhe [G]. */
    static final double WEIT0 = 48, WEIT1 = 105, FERN_JE_HOEHE = 8.5, FERN_MIN = 28, FERN_MAX = 190, SCHATTEN_NAH = 40, F0 = 1480;
    /** Wechsel der Stufe: Dauer des Übergangs (s), Spiel an der Grenze, und ab wann das Auge gesprungen ist (m, s). */
    static final double WECHSEL = 0.35, SPIEL = 0.03, SPRUNG_M = 8, SPRUNG_S = 0.7;
    private static final int KUEBEL = 96;
    /** Name der Karte und ihrer Lage im Bildziel. */
    static final String WALD = "Bewuchs/Wald";

    private final Geraet g;
    private final Gehoelz gehoelz;
    private final List<Feinnetz.Klasse> klassen = new ArrayList<>();
    private final int[] artVon;                 // je Klasse
    private final int[] klasseVon;              // je Pflanze
    private final float[] huelle, fern;         // je Pflanze Mitte und Halbmesser; Grenze zur gebackenen Ansicht (m)
    private final int[] erster, zahl, platz;    // je Klasse · NETZE + Stufe
    private final String[] stand;               // je Klasse: wofür das Laub gebaut ist
    private final Puffer scheitel, pflanzen, zusatz, klassenP, liste;
    private final Bild zweige, fernF, fernN;
    private final Abtaster kachel, rand, punkt, wiederholt;
    private final Zeichner zNetzT, zNetz, zFernT, zFern, zNetzS, zFernS;
    private final ByteBuffer listeB;
    private final int max;
    /** Der Wald als Karte für das Gelände: Deckung, Licht am Boden, Anteil Nadelbäume; Lage der Südwestecke (Raum der Bauten: x, z), Zelle, 1. */
    final Bild waldKarte;
    private final float[] waldLage;
    private final Puffer waldLageP;
    private final byte[] waldB;
    private final int waldN, waldM;
    int tag = -1;
    /** Gezeichnete Gehölze im letzten Bild je Stufe (0 bis 2 Netze, 3 gebacken) und Dreiecke im Bild. */
    final int[] jeStufe = new int[NETZE + 1];
    long dreiecke;
    /** Dauer des Aufbaus (s). */
    private final double bauzeit;

    private record Neu(int klasse, String stand, int[][] netze, Fernbild fern) { }
    private CompletableFuture<List<Neu>> arbeit;
    private record Alt(Puffer p, int[] rest) { }
    private final List<Alt> alt = new ArrayList<>();

    /** {@code weg}: Liegt der Ort (Ost, Nord) auf einem Weg? Stämme darauf rücken an den Rand; null: überall frei. */
    Feinbewuchs(Geraet g, Konto konto, Gehoelz gehoelz, int tag, java.util.function.BiPredicate<Double, Double> weg, java.util.function.DoubleBinaryOperator boden) {
        long uhr = System.nanoTime();
        this.g = g;
        this.gehoelz = gehoelz;
        int n = gehoelz.pflanzen.size();
        klasseVon = new int[n];
        stufeJetzt = new byte[n];
        Arrays.fill(stufeJetzt, (byte) -1);
        stufeAlt = new byte[n];
        seit = new double[n];
        gesehen = new int[n];
        waehleKlassen();
        artVon = new int[klassen.size()];
        for (int i = 0; i < n; i++) artVon[klasseVon[i]] = gehoelz.pflanzen.get(i).art;
        // ---- Pflanzen: gestreckt auf Höhe und Krone, Licht unter dem Bestand
        float[] p = new float[12 * n], z = new float[4 * n];
        huelle = new float[4 * n];
        fern = new float[n];
        float[][] wald = waldlicht(gehoelz);
        for (int i = 0; i < n; i++) {
            Gehoelz.Pflanze q = gehoelz.pflanzen.get(i);
            Feinnetz.Klasse k = klassen.get(klasseVon[i]);
            float rO = q.krone[0], rN = q.krone[2], rW = q.krone[4], rS = q.krone[6], H = k.gerippe.height;
            float sx = grenze((rO + rW) / (2 * k.kronenRadius)), sz = grenze((rN + rS) / (2 * k.kronenRadius)), sy = q.hoehe / H;
            int o = 12 * i;
            float[] ort = neben(q, weg, boden);
            p[o] = ort[0]; p[o + 1] = ort[1] - 0.1f; p[o + 2] = ort[2];
            p[o + 3] = (float) ((Bewuchsbild.zufall(i, 2) - 0.5) * (k.art.flagging > 0.3f ? 0.6 : 1.8));      // Windflüchter bleiben ausgerichtet
            p[o + 4] = sx; p[o + 5] = sy; p[o + 6] = sz; p[o + 7] = (float) Bewuchsbild.zufall(i, 3);
            float gr = Math.max(0.05f, k.kronenRadius);
            p[o + 8] = Math.max(-gr, Math.min(gr, (rO - rW) / 2 + q.x - ort[0])); p[o + 9] = Math.max(-gr, Math.min(gr, (rS - rN) / 2 + q.z - ort[2])); p[o + 10] = H; p[o + 11] = k.kronenRadius * 0.5f * (sx + sz);
            z[4 * i] = wald[0][i]; z[4 * i + 1] = wald[1][i]; z[4 * i + 2] = (float) Bewuchsbild.zufall(i, 6); z[4 * i + 3] = klasseVon[i];
            float quer = (k.weite + 0.4f) * Math.max(sx, sz) + (float) Math.hypot(p[o + 8], p[o + 9]) + 0.13f * q.hoehe + 0.3f, hoch = 0.55f * q.hoehe + 0.9f;
            huelle[4 * i] = ort[0]; huelle[4 * i + 1] = ort[1] + 0.5f * q.hoehe; huelle[4 * i + 2] = ort[2]; huelle[4 * i + 3] = (float) Math.hypot(quer, hoch);
            fern[i] = (float) Math.max(FERN_MIN, Math.min(FERN_MAX, FERN_JE_HOEHE * q.hoehe));
        }
        pflanzen = Puffer.speicher(g, konto, "Gehölze fein, Pflanzen", 4L * Math.max(12, p.length));
        pflanzen.schreibe(p);
        zusatz = Puffer.speicher(g, konto, "Gehölze fein, Zusatz", 4L * Math.max(4, z.length));
        zusatz.schreibe(z);
        // ---- der Wald für das Gelände
        float x0 = Float.MAX_VALUE, z0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, z1 = -Float.MAX_VALUE;
        for (Gehoelz.Pflanze q : gehoelz.pflanzen) { x0 = Math.min(x0, q.x); z0 = Math.min(z0, q.z); x1 = Math.max(x1, q.x); z1 = Math.max(z1, q.z); }
        x0 -= 24; z0 -= 24; x1 += 24; z1 += 24;
        float zelle = Math.max(3, Math.max(x1 - x0, z1 - z0) / 4000);
        waldN = (int) Math.ceil((x1 - x0) / zelle) + 1;
        waldM = (int) Math.ceil((z1 - z0) / zelle) + 1;
        waldB = waldKarte(gehoelz, x0, z0, zelle, waldN, waldM);
        waldLage = new float[] {x0, z0, zelle, 1};
        waldKarte = new Bild(g, konto, "Gehölze fein, Wald", waldN, waldM, Bild.RGBA8);
        waldKarte.schreibe(ByteBuffer.allocateDirect(waldB.length).put(waldB).flip());
        waldLageP = Puffer.speicher(g, konto, "Gehölze fein, Lage des Walds", 16);
        // ---- Zweige
        kachel = Abtaster.stufen(g, true);
        rand = Abtaster.stufen(g, false);
        punkt = new Abtaster(g, false, false);
        wiederholt = new Abtaster(g, true, true);
        Zweigbild zb = Zweigbild.hole();
        zweige = Bild.feld(g, konto, "Gehölze fein, Zweige", Zweigbild.N, Zweigbild.N, Bild.RGBA8, Zweigbild.SCHICHTEN, Zweigbild.STUFEN);
        zweige.schreibeStufen(zb.daten(), 0, Zweigbild.SCHICHTEN);
        // ---- Netze und Ansichten für den Tag; Platz für das ganze Jahr
        int K = klassen.size();
        erster = new int[K * NETZE];
        zahl = new int[K * NETZE];
        platz = new int[K * NETZE];
        stand = new String[K];
        this.tag = tag;
        List<Neu> teile = java.util.stream.IntStream.range(0, K).parallel().mapToObj(c -> {
            Neu t = baue(c, tag);
            Species sp = klassen.get(c).art;
            for (int s = 0; s < NETZE; s++) {
                int m = t.netze[s].length;
                if (sp.deciduous) for (int d : new int[] {20, 200, sp.colorFull, sp.bare - 6}) m = Math.max(m, Feinnetz.baue(klassen.get(c), s, d).length);
                platz[c * NETZE + s] = (int) (m * (sp.deciduous ? 1.12 : 1)) / Feinnetz.WORTE / 3 * 3 + 3;
            }
            return t;
        }).toList();
        int summe = 0;
        for (int j = 0; j < platz.length; j++) { erster[j] = summe; summe += platz[j]; }
        scheitel = Puffer.speicher(g, konto, "Gehölze fein, Scheitel", 4L * Feinnetz.WORTE * Math.max(3, summe));
        fernF = Bild.feld(g, konto, "Gehölze fein, Ansichten", Fernbild.B, Fernbild.H, Bild.RGBA8, K * Fernbild.ANSICHTEN, Fernbild.STUFEN);
        fernN = Bild.feld(g, konto, "Gehölze fein, Normalen", Fernbild.B, Fernbild.H, Bild.RGBA8, K * Fernbild.ANSICHTEN, Fernbild.STUFEN);
        float[] kw = new float[8 * K];
        for (Neu t : teile) {
            int c = t.klasse;
            for (int s = 0; s < NETZE; s++) {
                int j = c * NETZE + s;
                zahl[j] = Math.min(platz[j], t.netze[s].length / Feinnetz.WORTE / 3 * 3);
                if (zahl[j] > 0) scheitel.schreibe(worte(t.netze[s], zahl[j]), 4L * Feinnetz.WORTE * erster[j]);
            }
            fernF.schreibeStufen(Fernbild.daten(new Fernbild[] {t.fern}, 0), c * Fernbild.ANSICHTEN, Fernbild.ANSICHTEN);
            fernN.schreibeStufen(Fernbild.daten(new Fernbild[] {t.fern}, 1), c * Fernbild.ANSICHTEN, Fernbild.ANSICHTEN);
            masse(kw, c, t.fern);
            stand[c] = t.stand;
        }
        klassenP = Puffer.speicher(g, konto, "Gehölze fein, Klassen", 4L * kw.length);
        klassenP.schreibe(kw);
        max = 5 * Math.max(1, n);
        liste = Puffer.speicher(g, konto, "Gehölze fein, Liste", 4L * max);
        listeB = ByteBuffer.allocateDirect(4 * max).order(ByteOrder.nativeOrder());
        // ---- Zeichner
        String pf = "/com/dan/render/bewuchs/";
        Kernel.Bindung P = Kernel.Bindung.PUFFER, X = Kernel.Bindung.TEXTUR;
        Kernel.Bindung[] b = {P, P, P, P, P, P, X, P, X, X, P, X, P, X, X, X, P};
        Zeichner.Art t = new Zeichner.Art();
        t.farben = new int[0];
        Zeichner.Art f = new Zeichner.Art();
        f.farben = new int[] {Bild.RGBA16F};
        f.vergleich = VK_COMPARE_OP_EQUAL;
        f.tiefeSchreiben = false;
        Zeichner.Art s = new Zeichner.Art();
        s.farben = new int[0];
        s.vergleich = VK_COMPARE_OP_LESS_OR_EQUAL;
        zNetzT = Zeichner.lade(g, pf + "fein.vert", pf + "fein_tiefe.frag", 4, null, t, b);
        zNetz = Zeichner.lade(g, pf + "fein.vert", pf + "fein.frag", 4, null, f, b);
        zFernT = Zeichner.lade(g, pf + "fern.vert", pf + "fern_tiefe.frag", 4, null, t, b);
        zFern = Zeichner.lade(g, pf + "fern.vert", pf + "fern.frag", 4, null, f, b);
        zNetzS = Zeichner.lade(g, pf + "fein_schatten.vert", pf + "fein_tiefe.frag", 4, null, s, b);
        zFernS = Zeichner.lade(g, pf + "fern.vert", pf + "fern_tiefe.frag", 4, null, s, b);
        bauzeit = (System.nanoTime() - uhr) * 1e-9;
    }

    /**
     * Fuß der Pflanze: x, Boden, z. Die Aufbereitung setzt den Stamm unter die Mitte der Krone; steht er auf einem Weg, über den die
     * Krone nur ragt, rückt er bis 5 m weit an den nächsten freien Platz.
     */
    private float[] neben(Gehoelz.Pflanze q, java.util.function.BiPredicate<Double, Double> weg, java.util.function.DoubleBinaryOperator boden) {
        float[] o = {q.x, q.boden, q.z};
        double ost = gehoelz.e0 + q.x, nord = gehoelz.n0 - q.z;
        if (weg == null || !weg.test(ost, nord)) return o;
        for (double r = 0.75; r <= 5; r += 0.5)
            for (int a = 0; a < 16; a++) {
                double w = a * Math.PI / 8 + q.x, x = r * Math.cos(w), y = r * Math.sin(w), vor = 0.6;
                if (weg.test(ost + x, nord + y) || weg.test(ost + x + vor * Math.cos(w), nord + y + vor * Math.sin(w))) continue;
                double h = boden.applyAsDouble(ost + x, nord + y);
                if (Double.isNaN(h) || Math.abs(h - q.boden) > 3) continue;
                return new float[] {(float) (q.x + x), (float) h, (float) (q.z - y)};
            }
        return o;
    }

    private static float grenze(float v) { return Math.max(0.5f, Math.min(1.7f, v)); }

    private static void masse(float[] kw, int c, Fernbild f) {
        kw[8 * c] = f.breite; kw[8 * c + 1] = f.hoehe; kw[8 * c + 2] = c * Fernbild.ANSICHTEN; kw[8 * c + 3] = f.halb;
        for (int e = 0; e < f.hoch.length; e++) kw[8 * c + 4 + e] = f.hoch[e];
    }

    private static ByteBuffer worte(int[] w, int scheitel) {
        ByteBuffer b = ByteBuffer.allocateDirect(4 * Feinnetz.WORTE * scheitel).order(ByteOrder.nativeOrder());
        b.asIntBuffer().put(w, 0, Feinnetz.WORTE * scheitel);
        return b;
    }

    // ------------------------------------------------------------ Klassen

    /** Je Art die Größen: gleich viele Pflanzen je Klasse, Höhe und Krone aus der Mitte. */
    private void waehleKlassen() {
        for (int a = 0; a < Gehoelz.ARTEN; a++) {
            List<Integer> l = new ArrayList<>();
            for (int i = 0; i < klasseVon.length; i++) if (gehoelz.pflanzen.get(i).art == a) l.add(i);
            if (l.isEmpty()) continue;
            l.sort((i, j) -> Float.compare(gehoelz.pflanzen.get(i).hoehe, gehoelz.pflanzen.get(j).hoehe));
            Species sp = switch (a) {
                case Gehoelz.ESCHE -> Species.ash(); case Gehoelz.SCHWARZERLE -> Species.alder(); case Gehoelz.EBERESCHE -> Species.rowan();
                case Gehoelz.SALWEIDE -> Species.goatWillow(); case Gehoelz.HOLUNDER -> Species.elder(); case Gehoelz.HUNDSROSE -> Species.dogRose();
                case Gehoelz.KIEFER -> Species.coastPine(); default -> Species.coastSpruce();
            };
            int zweig = switch (a) {
                case Gehoelz.ESCHE -> Zweigbild.ESCHE; case Gehoelz.SCHWARZERLE -> Zweigbild.ERLE; case Gehoelz.EBERESCHE -> Zweigbild.EBERESCHE;
                case Gehoelz.SALWEIDE -> Zweigbild.WEIDE; case Gehoelz.HOLUNDER -> Zweigbild.HOLUNDER; case Gehoelz.HUNDSROSE -> Zweigbild.ROSE;
                case Gehoelz.KIEFER -> Zweigbild.KIEFER; default -> Zweigbild.FICHTE;
            };
            int rinde = a == Gehoelz.KIEFER ? Zweigbild.RINDE_PLATTEN : a == Gehoelz.FICHTE ? Zweigbild.RINDE_SCHUPPEN : Zweigbild.RINDE_RISSE;
            int viele = a == Gehoelz.KIEFER || a == Gehoelz.FICHTE ? 4 : a == Gehoelz.ESCHE ? 3 : 2, kn = Math.max(1, Math.min(viele, l.size() / 80 + 1)), von = klassen.size();
            for (int k = 0; k < kn; k++) {
                List<Integer> t = new ArrayList<>(l.subList(k * l.size() / kn, (k + 1) * l.size() / kn));
                if (t.isEmpty()) continue;
                // schmale und breite Kronen für sich: gestreckt sähen die Zweige der einen wie Fladen aus
                t.sort((i, j) -> Float.compare(gehoelz.pflanzen.get(i).kroneMittel() / gehoelz.pflanzen.get(i).hoehe, gehoelz.pflanzen.get(j).kroneMittel() / gehoelz.pflanzen.get(j).hoehe));
                int bn = t.size() > 60 ? 2 : 1;
                for (int b = 0; b < bn; b++) {
                    List<Integer> u = t.subList(b * t.size() / bn, (b + 1) * t.size() / bn);
                    float[] r = new float[u.size()], hh = new float[u.size()];
                    for (int i = 0; i < r.length; i++) { r[i] = gehoelz.pflanzen.get(u.get(i)).kroneMittel(); hh[i] = gehoelz.pflanzen.get(u.get(i)).hoehe; }
                    Arrays.sort(r);
                    Arrays.sort(hh);
                    float h = hh[hh.length / 2], rm = Math.max(0.35f, Math.min(r[r.length / 2], 0.8f * h));
                    klassen.add(new Feinnetz.Klasse(sp, h, rm, zweig, rinde, 1000L * a + 17L * k + 5L * b + 3));
                }
            }
            // die nächste Klasse nach Höhe und Krone, an den Grenzen gemischt
            for (int i : l) {
                Gehoelz.Pflanze q = gehoelz.pflanzen.get(i);
                double h = q.hoehe * (0.93 + 0.14 * Bewuchsbild.zufall(i, 1)), r = Math.max(0.3, q.kroneMittel()) * (0.93 + 0.14 * Bewuchsbild.zufall(i, 4));
                int best = von;
                double bd = 1e9;
                for (int c = von; c < klassen.size(); c++) {
                    double d = Math.abs(Math.log(h / klassen.get(c).hoehe)) + 1.2 * Math.abs(Math.log(r / klassen.get(c).kronenRadius));
                    if (d < bd) { bd = d; best = c; }
                }
                klasseVon[i] = best;
            }
        }
    }

    /**
     * Je Pflanze der Anteil des Himmelslichts am Boden (aus der Deckung der Kronen im Umkreis von 14 m) und die Höhe des
     * Bestands (m). Allein stehende Pflanzen haben fast volles Licht.
     */
    private static float[][] waldlicht(Gehoelz g) {
        int n = g.pflanzen.size();
        java.util.HashMap<Long, int[]> zellen = new java.util.HashMap<>();
        java.util.HashMap<Long, Integer> fuell = new java.util.HashMap<>();
        double c = 14;
        for (int i = 0; i < n; i++) {
            Gehoelz.Pflanze p = g.pflanzen.get(i);
            long s = zelle(Math.floor(p.x / c), Math.floor(p.z / c));
            int[] a = zellen.computeIfAbsent(s, k -> new int[8]);
            int z = fuell.getOrDefault(s, 0);
            if (z == a.length) { a = Arrays.copyOf(a, 2 * z); zellen.put(s, a); }
            a[z] = i;
            fuell.put(s, z + 1);
        }
        float[][] w = new float[2][n];
        java.util.stream.IntStream.range(0, n).parallel().forEach(i -> {
            Gehoelz.Pflanze p = g.pflanzen.get(i);
            double cx = Math.floor(p.x / c), cz = Math.floor(p.z / c), deck = 0, hs = p.hoehe, hg = 1;
            for (int u = -1; u <= 1; u++)
                for (int v = -1; v <= 1; v++) {
                    long s = zelle(cx + u, cz + v);
                    int[] a = zellen.get(s);
                    if (a == null) continue;
                    int m = fuell.get(s);
                    for (int j = 0; j < m; j++) {
                        if (a[j] == i) continue;
                        Gehoelz.Pflanze q = g.pflanzen.get(a[j]);
                        double d2 = (p.x - q.x) * (p.x - q.x) + (p.z - q.z) * (p.z - q.z), gw = Math.exp(-d2 / (2 * 7.0 * 7.0)), r = Math.min(q.kroneMittel(), 6);
                        // Laubfläche der Nachbarn, bezogen auf die gewichtete Fläche (2 π σ²); niedriges Gebüsch nimmt hohen Bäumen kein Licht
                        double hoch = Math.max(0, Math.min(1, q.hoehe / Math.max(1, p.hoehe) * 1.4 - 0.3));
                        deck += gw * Math.PI * r * r * hoch / (2 * Math.PI * 49);
                        hs += gw * hoch * q.hoehe;
                        hg += gw * hoch;
                    }
                }
            w[0][i] = (float) Math.max(0.16, Math.exp(-1.75 * deck));
            w[1][i] = (float) (hs / hg);
        });
        return w;
    }

    /** Karte des Walds (RGBA8, zeilenweise nach Süden): Deckung durch Kronen über 3 m Höhe, Licht am Boden, Anteil der Nadelbäume, 0. */
    private static byte[] waldKarte(Gehoelz g, float x0, float z0, float c, int n, int m) {
        float[] d = new float[n * m], na = new float[n * m];
        for (Gehoelz.Pflanze p : g.pflanzen) {
            if (p.hoehe < 3) continue;
            float r = Math.min(7, p.kroneMittel()) * 1.15f, cx = (p.x - x0) / c, cz = (p.z - z0) / c, rc = Math.max(1, r / c), stark = Math.min(1, (p.hoehe - 2.5f) / 3);
            for (int j = (int) Math.max(0, cz - rc); j <= Math.min(m - 1, cz + rc + 1); j++)
                for (int i = (int) Math.max(0, cx - rc); i <= Math.min(n - 1, cx + rc + 1); i++) {
                    float e = (float) Math.hypot(i + 0.5f - cx, j + 0.5f - cz) / rc;
                    if (e >= 1) continue;
                    float w = stark * (1 - e * e) * 1.5f;
                    d[j * n + i] += w;
                    if (p.art == Gehoelz.KIEFER || p.art == Gehoelz.FICHTE) na[j * n + i] += w;
                }
        }
        // Licht: über rund 6 m gemittelt (der Himmel kommt auch von der Seite)
        float[] l = weich(d, n, m, Math.max(1, Math.round(5 / c)));
        float[] nw = weich(na, n, m, 1), dw = weich(d, n, m, 1);
        byte[] b = new byte[4 * n * m];
        for (int i = 0; i < n * m; i++) {
            b[4 * i] = (byte) Math.round(255 * (1 - Math.exp(-2.2 * dw[i])));
            b[4 * i + 1] = (byte) Math.round(255 * Math.max(0.10, Math.exp(-2.1 * l[i])));
            b[4 * i + 2] = (byte) Math.round(255 * Math.min(1, nw[i] / Math.max(1e-3f, dw[i])));
            b[4 * i + 3] = (byte) 255;
        }
        return b;
    }

    /** Dreimal ein Kasten vom Halbmesser r. */
    private static float[] weich(float[] a, int n, int m, int r) {
        for (int k = 0; k < 2; k++) {
            float[] q = a, h = new float[n * m], v = new float[n * m];
            java.util.stream.IntStream.range(0, m).parallel().forEach(j -> {
                float s = 0;
                for (int i = -r; i < n; i++) {
                    if (i + r < n) s += q[j * n + i + r];
                    if (i - r - 1 >= 0) s -= q[j * n + i - r - 1];
                    if (i >= 0) h[j * n + i] = s / (2 * r + 1);
                }
            });
            java.util.stream.IntStream.range(0, n).parallel().forEach(i -> {
                float s = 0;
                for (int j = -r; j < m; j++) {
                    if (j + r < m) s += h[(j + r) * n + i];
                    if (j - r - 1 >= 0) s -= h[(j - r - 1) * n + i];
                    if (j >= 0) v[j * n + i] = s / (2 * r + 1);
                }
            });
            a = v;
        }
        return a;
    }

    /** Deckung, Licht am Boden und Nadelanteil an einem Ort im Raum der Bauten (0 … 1); außerhalb 0, 1, 0. */
    float[] waldBei(double x, double z) {
        int i = (int) Math.floor((x - waldLage[0]) / waldLage[2]), j = (int) Math.floor((z - waldLage[1]) / waldLage[2]);
        if (i < 0 || j < 0 || i >= waldN || j >= waldM) return new float[] {0, 1, 0};
        int o = 4 * (j * waldN + i);
        return new float[] {(waldB[o] & 255) / 255f, (waldB[o + 1] & 255) / 255f, (waldB[o + 2] & 255) / 255f};
    }

    private static long zelle(double x, double z) { return ((long) x << 32) ^ ((long) z & 0xffffffffL); }

    // ------------------------------------------------------------ Laub nach dem Tag

    /** Wofür das Laub der Art an diesem Tag steht; gleicher Text, gleiches Laub. */
    static String stand(Species sp, int tag) {
        Season s = Season.of(sp, tag, 0);
        if (s.evergreen) return "g" + Math.round(8 * s.flush) + "/" + Math.round(3 * Math.max(0, Math.cos(2 * Math.PI * (tag - 15) / 365.0)));
        return Math.round(12 * s.foliage) + "/" + Math.round(6 * s.flush) + "/" + Math.round(10 * s.autumn) + "/" + Math.round(14 * s.drop);
    }

    private Neu baue(int c, int tag) {
        Feinnetz.Klasse k = klassen.get(c);
        int[][] n = new int[NETZE][];
        for (int s = 0; s < NETZE; s++) n[s] = Feinnetz.baue(k, s, tag);
        return new Neu(c, stand(k.art, tag), n, new Fernbild(k, tag, n[0]));
    }

    /** Der Tag der Szene: neues Laub entsteht im Hintergrund und kommt mit {@link #uebernimm} ins Bild. */
    void tag(int t) {
        if (t == tag || arbeit != null) return;
        tag = t;
        List<Integer> l = new ArrayList<>();
        for (int c = 0; c < klassen.size(); c++) if (!stand(klassen.get(c).art, t).equals(stand[c])) l.add(c);
        if (l.isEmpty()) return;
        arbeit = CompletableFuture.supplyAsync(() -> {
            List<Neu> a = new ArrayList<>();
            for (int c : l) a.add(baue(c, t));
            return a;
        });
    }

    /** Wartet auf Laub in Arbeit (Standbilder). */
    void warte() { if (arbeit != null) arbeit.join(); }

    private void uebernimm(Ablauf a) {
        for (int i = alt.size() - 1; i >= 0; i--) if (--alt.get(i).rest[0] <= 0) { alt.get(i).p.close(); alt.remove(i); }
        if (arbeit == null || !arbeit.isDone()) return;
        List<Neu> l = arbeit.join();
        arbeit = null;
        float[] kw = new float[8 * klassen.size()];
        for (Neu t : l) {
            int c = t.klasse;
            stand[c] = t.stand;
            for (int s = 0; s < NETZE; s++) {
                int j = c * NETZE + s;
                zahl[j] = Math.min(platz[j], t.netze[s].length / Feinnetz.WORTE / 3 * 3);
                if (zahl[j] == 0) continue;
                kopiere(a, worte(t.netze[s], zahl[j]), scheitel, 4L * Feinnetz.WORTE * erster[j]);
            }
            fernF.hochladen(a, hin(Fernbild.daten(new Fernbild[] {t.fern}, 0)), c * Fernbild.ANSICHTEN, Fernbild.ANSICHTEN);
            fernN.hochladen(a, hin(Fernbild.daten(new Fernbild[] {t.fern}, 1)), c * Fernbild.ANSICHTEN, Fernbild.ANSICHTEN);
            masse(kw, c, t.fern);
            ByteBuffer m = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder());
            for (int e = 0; e < 8; e++) m.putFloat(kw[8 * c + e]);
            kopiere(a, m.flip(), klassenP, 32L * c);
        }
    }

    private Puffer hin(ByteBuffer b) {
        Puffer p = Puffer.neu(g, null, "Gehölze fein (hin)", b.remaining(), 0, Puffer.Art.WIRT);
        p.schreibe(b, 0);
        alt.add(new Alt(p, new int[] {6}));
        return p;
    }

    private void kopiere(Ablauf a, ByteBuffer b, Puffer ziel, long versatz) {
        int n = b.remaining();
        Puffer p = hin(b);
        a.durchgang(ziel.name() + ", hochladen", new Ablauf.Zugriff[] {new Ablauf.Zugriff(ziel, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)}, c -> {
            try (MemoryStack s = stackPush()) { vkCmdCopyBuffer(c, p.handle, ziel.handle, VkBufferCopy.calloc(1, s).srcOffset(0).dstOffset(versatz).size(n)); }
        });
    }

    // ------------------------------------------------------------ Bild

    /** Ein Posten: Netz (oder −1: gebacken), erste Stelle in der Liste, Zahl. */
    private record Posten(int netz, int anfang, int zahl) { }

    private List<Posten> bild = List.of();
    private final List<List<Posten>> schatten = new ArrayList<>(List.of(List.of(), List.of(), List.of()));

    /** Bestimmt, was gezeichnet wird, von vorn nach hinten. */
    private void listen(Bildziel z, double[] auge, double kruemmung, double grund, int[] gezeichnet, double jetzt) {
        int n = klasseVon.length, G = klassen.size() * NETZE;
        double[][] seiten = Bewuchsbild.seiten(z.blick.ansichtProjektion());
        double zoom = F0 / Math.max(1, 0.5 * z.blick.hoehe_px / Math.tan(Math.toRadians(z.blick.bildwinkel) / 2));
        double[] karten = z.werte.get("Bau/Kaskaden"), so = z.werte.get("Himmel/Sonne"), mo = z.werte.get("Himmel/Mond");
        double[] l = so != null && so[1] > Math.sin(Math.toRadians(-0.5)) ? so : mo != null && mo[1] > Math.sin(Math.toRadians(2)) ? mo : null;
        double kr = kruemmung > 0 ? 1 / (2 * kruemmung) : 0;
        // erst sichten: Abstand in Kübeln (log), Bild und Karten
        int[] wer = new int[n], kuebel = new int[n], anfang = new int[KUEBEL + 1];
        byte[] wo = new byte[n];
        float[] weit = new float[n];
        int m = 0;
        Arrays.fill(gezeichnet, 0);
        for (int i = 0; i < n; i++) {
            double x = huelle[4 * i] - auge[0], zz = huelle[4 * i + 2] - auge[2], d2 = x * x + zz * zz, y = huelle[4 * i + 1] - auge[1] - d2 * kr, r = huelle[4 * i + 3] + d2 * kr * 0.02 + 0.05;
            int w = 1;
            for (double[] s : seiten) if (s[0] * x + s[1] * y + s[2] * zz + s[3] < -r) { w = 0; break; }
            if (karten != null && l != null) {
                boolean wirft = w == 1;
                if (!wirft) {
                    double lang = Math.min(4000, (2 * r + grund) / Math.max(1e-3, l[1])), ex = x - l[0] * lang, ey = y - l[1] * lang, ez = zz - l[2] * lang;
                    wirft = true;
                    for (double[] s : seiten)
                        if (s[0] * x + s[1] * y + s[2] * zz + s[3] < -r && s[0] * ex + s[1] * ey + s[2] * ez + s[3] < -r) { wirft = false; break; }
                }
                if (wirft)
                    for (int k = 0; k < 3 && 16 * k + 15 < karten.length; k++) {
                        int o = 16 * k;
                        double sk = Math.sqrt(karten[o] * karten[o] + karten[o + 4] * karten[o + 4] + karten[o + 8] * karten[o + 8]) * r;
                        if (Math.abs(karten[o] * x + karten[o + 4] * y + karten[o + 8] * zz + karten[o + 12]) <= 1 + sk
                                && Math.abs(karten[o + 1] * x + karten[o + 5] * y + karten[o + 9] * zz + karten[o + 13]) <= 1 + sk) w |= 2 << k;
                    }
            }
            if (w == 0) continue;
            double d = Math.sqrt(d2 + y * y);
            weit[m] = (float) d;
            wo[m] = (byte) w;
            wer[m] = i;
            int kb = (int) Math.max(0, Math.min(KUEBEL - 1, 9 * Math.log(1 + d / 4)));
            kuebel[m++] = kb;
            anfang[kb + 1]++;
        }
        for (int k = 0; k < KUEBEL; k++) anfang[k + 1] += anfang[k];
        int[] folge = new int[m];
        for (int j = 0; j < m; j++) folge[anfang[kuebel[j]]++] = j;
        boolean sprung = letztesAuge == null || Math.hypot(Math.hypot(auge[0] - letztesAuge[0], auge[2] - letztesAuge[2]), auge[1] - letztesAuge[1]) > SPRUNG_M
                || jetzt <= letztesBild || jetzt - letztesBild > SPRUNG_S;
        letztesAuge = auge.clone();
        letztesBild = jetzt;
        bildNr++;
        // je Netz und Karte zählen, dann füllen; Eintrag: Pflanze, Anteil (7 Bit), Muster umgekehrt
        int[] zN = new int[G + 1], zS = new int[3 * (G + 1)];
        long[] ein = new long[2 * m];
        for (int j = 0; j < m; j++) {
            int i = wer[j];
            ein[2 * j] = ein[2 * j + 1] = -1;
            if ((wo[j] & 1) == 0) continue;
            // Stufe mit etwas Spiel; ein Wechsel löst sich über WECHSEL Sekunden auf, nicht über eine Strecke (sonst bliebe das Muster stehen)
            int stufe = stufe(i, weit[j] * zoom), vorher = stufeJetzt[i];
            boolean neu0 = sprung || vorher < 0 || gesehen[i] != bildNr - 1;
            if (!neu0 && vorher != stufe && stufe(i, weit[j] * zoom * (stufe > vorher ? 1 - SPIEL : 1 + SPIEL)) != stufe) stufe = vorher;
            if (neu0) { stufeJetzt[i] = (byte) stufe; seit[i] = -1e9; }
            else if (vorher != stufe) { stufeAlt[i] = (byte) vorher; stufeJetzt[i] = (byte) stufe; seit[i] = jetzt; }
            gesehen[i] = bildNr;
            double t = (jetzt - seit[i]) / WECHSEL;
            int naechste = stufeAlt[i], an = t < 1 ? (int) Math.round(127 * Math.max(0, t)) : 127;
            ein[2 * j] = netz(i, stufe) | (long) (i | an << 24) << 32;
            zN[netz(i, stufe)]++;
            jeZaehl[stufe]++;
            if (an < 127) {
                ein[2 * j + 1] = netz(i, naechste) | (long) (i | (127 - an) << 24 | 1 << 31) << 32;
                zN[netz(i, naechste)]++;
            }
        }
        for (int j = 0; j < m; j++)
            for (int k = 0; k < 3; k++) if ((wo[j] & 2 << k) != 0) { zS[k * (G + 1) + schattenNetz(wer[j], weit[j], k)]++; gezeichnet[1 + k]++; }
        int o = 0;
        List<Posten> neu = new ArrayList<>();
        int[] aN = new int[G + 1], aS = new int[3 * (G + 1)];
        // Netze zuerst (sie liegen vorn), die nahe Stufe vor der weiten
        for (int s = 0; s < NETZE; s++) for (int c = 0; c < klassen.size(); c++) o = posten(neu, c * NETZE + s, c * NETZE + s, zN, aN, 0, o);
        o = posten(neu, -1, G, zN, aN, 0, o);
        bild = neu;
        for (int k = 0; k < 3; k++) {
            List<Posten> sp = new ArrayList<>();
            for (int e = 0; e < G; e++) o = posten(sp, e, e, zS, aS, k * (G + 1), o);
            o = posten(sp, -1, G, zS, aS, k * (G + 1), o);
            schatten.set(k, sp);
        }
        if (o > max) throw new IllegalStateException("Gehölze fein: Liste zu lang, " + o + " von " + max);
        listeB.clear();
        for (int f : folge) {
            for (int e = 0; e < 2; e++) if (ein[2 * f + e] != -1) listeB.putInt(4 * aN[(int) (ein[2 * f + e] & 0xFFFFFF)]++, (int) (ein[2 * f + e] >>> 32));
            for (int k = 0; k < 3; k++) if ((wo[f] & 2 << k) != 0) listeB.putInt(4 * aS[k * (G + 1) + schattenNetz(wer[f], weit[f], k)]++, wer[f] | 127 << 24);
        }
        listeB.position(0).limit(4 * o);
        dreiecke = 0;
        for (Posten p : bild) dreiecke += (long) p.zahl * (p.netz < 0 ? 2 : zahl[p.netz] / 3);
        for (int s = 0; s <= NETZE; s++) { jeStufe[s] = jeZaehl[s]; gezeichnet[0] += jeZaehl[s]; jeZaehl[s] = 0; }
    }

    private final int[] jeZaehl = new int[NETZE + 1];
    private final byte[] stufeJetzt, stufeAlt;      // je Pflanze die gezeichnete Stufe und die, die sich gerade auflöst
    private final double[] seit;
    private final int[] gesehen;
    private int bildNr;
    private double[] letztesAuge;
    private double letztesBild = -1e9;

    /** Stufe einer Pflanze im Abstand D (m, umgerechnet auf {@link #F0}). */
    private int stufe(int i, double D) {
        double F = fern[i];
        return D < Math.min(WEIT0, 0.8 * F) ? 0 : D < Math.min(WEIT1, F) ? 1 : D < F ? 2 : 3;
    }

    private int netz(int i, int stufe) { return stufe == NETZE ? klassen.size() * NETZE : klasseVon[i] * NETZE + stufe; }

    private int schattenNetz(int i, float d, int k) { return k == 0 && d < Math.min(SCHATTEN_NAH, 0.35 * fern[i]) ? klasseVon[i] * NETZE + 1 : klassen.size() * NETZE; }

    private static int posten(List<Posten> l, int netz, int stelle, int[] z, int[] a, int v, int o) {
        a[v + stelle] = o;
        if (z[v + stelle] > 0) l.add(new Posten(netz, o, z[v + stelle]));
        return o + z[v + stelle];
    }

    /** Was die Durchgänge gemeinsam brauchen. */
    record Umfeld(Puffer kopf, Puffer himmelswerte, Bild durch, Puffer licht, Bild ansicht, Bild schatten, Puffer schattenwerte, Puffer wetter, Bild wolken, Bild leer) { }

    /** Listen, Laub und Wald; {@code kopf} ist schon geschrieben; {@code jetzt} die Zeit des Winds (s) für den Wechsel der Stufen. */
    void vorbereiten(Ablauf a, Bildziel z, double[] auge, double kruemmung, double grund, int[] gezeichnet, double jetzt) {
        uebernimm(a);
        // Lage des Walds relativ zum Auge (x Ost, z Süd), für das Gelände
        ByteBuffer lage = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());
        lage.putFloat((float) (waldLage[0] - auge[0])).putFloat((float) (waldLage[1] - auge[2])).putFloat(waldLage[2]).putFloat(1).flip();
        a.durchgang("Bewuchs, Wald", new Ablauf.Zugriff[] {new Ablauf.Zugriff(waldLageP, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)},
                c -> vkCmdUpdateBuffer(c, waldLageP.handle, 0, lage));
        z.geteilt.put(WALD, waldKarte);
        z.puffer.put(WALD, waldLageP);
        listen(z, auge, kruemmung, grund, gezeichnet, jetzt);
        a.durchgang("Bewuchs, Liste", new Ablauf.Zugriff[] {new Ablauf.Zugriff(liste, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)}, c -> {
            for (int off = 0; off < listeB.limit(); off += 65536) {
                ByteBuffer teil = listeB.duplicate();
                teil.position(off).limit(Math.min(listeB.limit(), off + 65536));
                vkCmdUpdateBuffer(c, liste.handle, off, teil.slice().order(ByteOrder.nativeOrder()));
            }
        });
    }

    private long satz(Zeichner q, Umfeld u, boolean schattenLesen) {
        Bild s = schattenLesen ? u.schatten : u.leer;
        return q.satz(scheitel, pflanzen, u.kopf, liste, u.schattenwerte, u.himmelswerte, punkt.an(u.durch), u.licht, punkt.an(u.ansicht), punkt.an(s), zusatz, kachel.an(zweige), u.wetter,
                wiederholt.an(u.wolken), rand.an(fernF), rand.an(fernN), klassenP);
    }

    private Ablauf.Zugriff[] liest(Umfeld u, boolean schattenLesen) {
        Bild s = schattenLesen ? u.schatten : u.leer;
        return Ablauf.und(Ablauf.liest(Ablauf.ZEICHNEN, scheitel, pflanzen, u.kopf, liste, u.schattenwerte, u.himmelswerte, u.licht, zusatz, u.wetter, klassenP),
                Ablauf.textur(Ablauf.ZEICHNEN, u.durch, u.ansicht, s, zweige, u.wolken, fernF, fernN));
    }

    void schatten(Ablauf a, Bild atlas, Umfeld u) {
        int N = atlas.hoehe, karten = Math.min(3, atlas.breite / Math.max(1, N));
        long sN = satz(zNetzS, u, false), sF = satz(zFernS, u, false);
        ByteBuffer push = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
        a.zeichne("Bewuchs, Schatten", new Bild[0], null, atlas, null, liest(u, false), c -> {
            try (MemoryStack s = stackPush()) {
                for (int k = 0; k < karten; k++) {
                    vkCmdSetViewport(c, 0, VkViewport.calloc(1, s).x(k * N).y(0).width(N).height(N).minDepth(0).maxDepth(1));
                    VkRect2D.Buffer sc = VkRect2D.calloc(1, s);
                    sc.get(0).offset().set(k * N, 0);
                    sc.get(0).extent().set(N, N);
                    vkCmdSetScissor(c, 0, sc);
                    push.putInt(0, k);
                    zeichne(c, schatten.get(k), zNetzS, sN, zFernS, sF, push);
                }
            }
        });
    }

    private void zeichne(org.lwjgl.vulkan.VkCommandBuffer c, List<Posten> l, Zeichner netz, long sN, Zeichner gebacken, long sF, ByteBuffer push) {
        for (Posten p : l) {
            if (p.netz < 0) gebacken.zeichne(c, sF, push, 6, p.zahl, 0, p.anfang);
            else if (zahl[p.netz] > 0) netz.zeichne(c, sN, push, zahl[p.netz], p.zahl, erster[p.netz], p.anfang);
        }
    }

    void bild(Ablauf a, Bildziel z, Umfeld u) {
        long t1 = satz(zNetzT, u, true), t2 = satz(zFernT, u, true), b1 = satz(zNetz, u, true), b2 = satz(zFern, u, true);
        ByteBuffer push = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).putInt(0, -1);
        a.zeichne("Bewuchs, Tiefe", new Bild[0], null, z.tiefe, null, liest(u, true), c -> zeichne(c, bild, zNetzT, t1, zFernT, t2, push));
        a.zeichne("Bewuchs", new Bild[] {z.hdr}, null, z.tiefe, null, liest(u, true), c -> zeichne(c, bild, zNetz, b1, zFern, b2, push));
    }

    /** Klassen, Dreiecke je Stufe und Speicher (für Prüfungen und das Protokoll). */
    String bericht() {
        StringBuilder s = new StringBuilder("Gehölze fein: " + klassen.size() + " Klassen");
        for (int c = 0; c < klassen.size(); c++)
            s.append(String.format(java.util.Locale.GERMAN, "%n  %-12s %5.1f m, Krone %4.1f m, Dreiecke %d / %d / %d", Gehoelz.name(artVon[c]), klassen.get(c).hoehe, klassen.get(c).kronenRadius,
                    zahl[c * NETZE] / 3, zahl[c * NETZE + 1] / 3, zahl[c * NETZE + 2] / 3));
        long b = scheitel.groesse + 2L * fernF.schichten * Bild.bytesJeSchicht(Fernbild.B, Fernbild.H, Bild.RGBA8, Fernbild.STUFEN)
                + zweige.schichten * Bild.bytesJeSchicht(Zweigbild.N, Zweigbild.N, Bild.RGBA8, Zweigbild.STUFEN);
        return s.append(String.format(java.util.Locale.GERMAN, "%n  Speicher %.0f MB (Netze %.0f), gebaut in %.1f s", b / 1048576.0, scheitel.groesse / 1048576.0, bauzeit)).toString();
    }

    @Override public void close() {
        if (arbeit != null) arbeit.join();
        for (Alt x : alt) x.p.close();
        for (AutoCloseable x : new AutoCloseable[] {zNetzT, zNetz, zFernT, zFern, zNetzS, zFernS, scheitel, pflanzen, zusatz, klassenP, liste, waldKarte, waldLageP, zweige, fernF, fernN, kachel, rand, punkt, wiederholt})
            try { x.close(); } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
