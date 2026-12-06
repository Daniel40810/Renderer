package com.dan.render.wellenstudio;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Abtaster;
import com.dan.core.gpu.Bild;
import com.dan.core.gpu.Bildteil;
import com.dan.core.gpu.Bildziel;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Puffer;
import com.dan.core.gpu.Zeichner;
import com.dan.core.raum.Blick;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.lwjgl.vulkan.VK13.*;

/**
 * Gelände und Wasser des Studios (Wellenstudio WS1, WS3) als ein {@link Bildteil}: Licht des Himmels als
 * Kugelflächenfunktionen ({@code ws_licht.comp}), dann das Gelände und das Wasser als Clipmap um das Auge
 * ({@code ws_netz.vert}, {@code ws_gelaende.frag}, {@code ws_wasser.frag}). Steht im Rahmen vor dem Himmel (der füllt,
 * was leer bleibt, und legt die Luftperspektive darüber).
 */
public final class Studiobild implements Bildteil {
    public static final int KOPF = 64 + 16 * 16, STUFEN = 10, ZELLEN = 128, RING = 3, KOMP = 256;
    private static final String P = "/com/dan/render/wellenstudio/";

    private final Geraet g;
    private final Zeichner zGelaende, zWasser, zAuflage, zGischt, zLippe;
    private final Kernel kLicht, kGischt;
    /** Seit WSF26: Felder, Kämme (ws_kamm.comp, im Wechsel) und Form der Lippe kommen aus dem Studiofeld. */
    private final Studiofeld sfeld;
    /** Gischt (WS3): Teilchen im Ring, Zähler. */
    public static final int TEILCHEN = 1 << 17;
    private final Puffer teilchen, zaehler;
    private long gischtSchritt;
    private final Puffer kopf, licht;
    private final Puffer[] wellenP = new Puffer[RING];
    private final Abtaster linear;
    private final ByteBuffer kb = ByteBuffer.allocateDirect(KOPF).order(ByteOrder.nativeOrder());
    private final Puffer feld;
    private int ring;

    // ---- was je Bild gilt (Studio setzt es)
    public volatile Ort ort;
    public volatile double wasserstand, modellzeit, anlauf = 1, tiefeDraussen = 5;
    /** Der einlaufende Seegang draußen (seewärts des Gitters). */
    public volatile Einzelwellen wellen;
    /** Wind lokal (ξ, ζ) in m/s. */
    public volatile double windXi, windZeta;
    public volatile double schwebstoff = 0.5, kWasser = 1.6, rrsFaktor = 1.0, albedoSchaum = 0.75, faktorKurz = 1.0;
    public volatile double[] sand = {0.66, 0.58, 0.44};
    public volatile double rippel = 1.0, schaumKorn = 0.45, schaumDeckung = 1.0, schaumGlanz = 0.0, durchscheinen = 1.0;
    public volatile boolean gelaendeAn = true, wasserAn = true, gischtAn = true, lippeAn = true;
    /**
     * Seit WH1 (Werkbuch Wellenstudio 12): eingebettet in das Bild einer Anwendung. Dann zeichnet das Studio nur im Gitter
     * des Lösers (kein Meer draußen, kein Gelände: das zeichnet die Anwendung), am Rand bei W, S und N über {@link #band}
     * gestreut in das Wasser der Anwendung hinein, und die Clipmap hat {@link #stufen} statt {@link #STUFEN} Stufen.
     */
    public volatile boolean eingebettet;
    /** Breite des Übergangs am Rand des Gitters (m), wie {@code SW_BAND} des Wassers der Anwendung (seit WH1). */
    public volatile double band = 8;
    /**
     * Seit WH4 (Werkbuch Wellenstudio 13, WSF34 A, WSF35 A): eingebettet zeichnet die Anwendung die Fläche des Lösers mit ihrer
     * Optik; das Wasser des Studios ist dann eine Auflage (Lippe, Durchscheinen, Schaum, Walze; vormultipliziert gemischt, ohne
     * Tiefe zu schreiben), am Rand wie die Fläche der Anwendung über {@link #band} (seeseitig), {@link #bandSeite} (Seiten) und
     * {@link #bandOst} (landwärts, 0: kein Übergang) ausgeblendet.
     */
    public volatile double bandSeite = 8, bandOst = 0;
    /**
     * Seit WH1b: Reflexion der Säule je Kanal (R, G, B; Fluss aus dem Wasser je Fluss auf die Fläche), wie das Wasser der
     * Anwendung sie aus dem Schwebstoff rechnet ({@code core.szene.Wasseralbedo.saeule}); null: R∞ aus {@link #schwebstoff}
     * wie für die Fotos gestellt. Eingebettet gibt sie die Anwendung, damit das Wasser im Fenster dieselbe Farbe hat wie
     * draußen (WH1: im Studio dreimal dunkler, der Rand sprang).
     */
    public volatile double[] rinf;
    /** Seit WS4f (Werkbuch Wellenstudio 25, WSF69 A): Trübe der Brandung im Bild (1 an, 0 aus; Feld C.w aus ws_feld.comp). */
    public volatile double truebeBild = 1;
    /** Seit WS4g (WSF72 A): Walze (Hebung und Bild) und flache Schaumdecke im Bild aus – zur Suche, welche Schicht was deckt. */
    public volatile boolean walzeAus = false, schaumDeckeAus = false;
    /** Seit WS4h (WSF76 A): nur ein Lichtanteil des Schaums (0 alle; 1 Sonne vorn, 2 Sonne hinten, 3 Himmel vorn, 4 Himmel hinten). */
    public volatile int schaumLicht = 0;
    /** Zahl der Stufen der Clipmap (seit WH1; eingebettet reichen 7, rund 4 km um das Auge). */
    public volatile int stufen = STUFEN;
    /** Modellzeit seit dem vorigen Bild (für die Gischt; 0: sie steht). Rate (Tropfen je m² und s bei voller Stärke). */
    public volatile double dtGischt, gischtRate = 45;

    public Studiobild(Geraet g, Konto konto, Studiofeld sfeld) {
        this.g = g;
        this.sfeld = sfeld;
        this.feld = sfeld.feld;
        Kernel.Bindung Pu = Kernel.Bindung.PUFFER, X = Kernel.Bindung.TEXTUR;
        Zeichner.Art a = new Zeichner.Art();
        a.farben = new int[] {Bild.RGBA16F};
        // seit WSF26 dazu Kämme (7) und Form der Lippe (8): das Netz senkt die Front unter der Lippe zur Wand der Röhre ab
        zGelaende = Zeichner.lade(g, P + "ws_netz.vert", P + "ws_gelaende.frag", 16, null, a, Pu, Pu, Pu, Pu, X, Pu, X, Pu, Pu);
        Zeichner.Art b = new Zeichner.Art();
        b.farben = new int[] {Bild.RGBA16F};
        zWasser = Zeichner.lade(g, P + "ws_netz.vert", P + "ws_wasser.frag", 16, null, b, Pu, Pu, Pu, Pu, X, Pu, X, Pu, Pu);
        Zeichner.Art au = new Zeichner.Art();                                // seit WH4: eingebettet als Auflage
        au.farben = new int[] {Bild.RGBA16F};
        au.mischen = true;
        au.tiefeSchreiben = false;
        zAuflage = Zeichner.lade(g, P + "ws_netz.vert", P + "ws_wasser.frag", 16, null, au, Pu, Pu, Pu, Pu, X, Pu, X, Pu, Pu);
        kLicht = Kernel.lade(g, P + "ws_licht.comp", 0, null, Pu, Pu, X);
        Zeichner.Art gi = new Zeichner.Art();
        gi.farben = new int[] {Bild.RGBA16F};
        gi.mischen = true;
        gi.tiefeSchreiben = false;
        zGischt = Zeichner.lade(g, P + "ws_gischt.vert", P + "ws_gischt.frag", 0, null, gi, Pu, Pu, Pu, Pu, X, Pu, X, Pu);
        kGischt = Kernel.lade(g, P + "ws_gischt.comp", 64, null, Pu, Pu, Pu, Pu, Pu);           // seit WSF26 mit Kämmen und Form
        Zeichner.Art li = new Zeichner.Art();
        li.farben = new int[] {Bild.RGBA16F};
        zLippe = Zeichner.lade(g, P + "ws_lippe.vert", P + "ws_lippe.frag", 0, null, li, Pu, Pu, Pu, Pu, X, Pu, X, Pu, Pu);
        teilchen = Puffer.speicher(g, konto, "Studio, Gischt", 32L * TEILCHEN);
        zaehler = Puffer.speicher(g, konto, "Studio, Gischt-Zähler", 16);
        float[] leer = new float[8 * TEILCHEN];
        for (int i = 0; i < TEILCHEN; i++) leer[8 * i + 3] = -1;
        teilchen.schreibe(leer);
        zaehler.nullen();
        kopf = Puffer.speicher(g, konto, "Studio, Kopf", KOPF);
        licht = Puffer.speicher(g, konto, "Studio, Himmelslicht", 9 * 16);
        for (int i = 0; i < RING; i++) wellenP[i] = Puffer.geteilt(g, konto, "Studio, Einzelwellen " + i, 32L * KOMP);
        linear = new Abtaster(g, true, false);
    }

    @Override public String name() { return "Wellenstudio"; }

    /** Lage des Auges im Gitter (ξ, ζ) aus dem Blick, in double. */
    public static double[] lokal(Ort o, double ost, double nord) {
        double a = Math.toRadians(o.azimut), de = ost - o.ost0, dn = nord - o.nord0;
        return new double[] {de * Math.sin(a) + dn * Math.cos(a), -de * Math.cos(a) + dn * Math.sin(a)};
    }

    @Override public void zeichnen(Ablauf a, Bildziel z) { zeichnenTeil(a, z, true, true); }

    /**
     * Seit WH1: nur ein Teil (eine Anwendung zeichnet die Gischt erst nach ihrem Wasser, weil sie keine Tiefe schreibt).
     * {@code wasserTeil}: Kopf, Himmelslicht, Gelände, Wasser, Lippe; {@code gischtTeil}: die Gischt (liest Kopf und Licht
     * dieses Bilds, also nach dem Wasserteil im selben Ablauf).
     */
    public void zeichnenTeil(Ablauf a, Bildziel z, boolean wasserTeil, boolean gischtTeil) {
        Ort o = ort;
        if (o == null) return;
        if (!wasserTeil) {
            if (gischtTeil) gischtZeichnen(a, z);
            return;
        }
        Blick b = z.blick;
        // ---- Einzelwellen draußen (lokal, zur Modellzeit)
        int r = ring++ % RING;
        Einzelwellen wf = wellen;
        int nc = wf == null || eingebettet ? 0 : Math.min(wf.a().length, KOMP);
        if (nc > 0) {
            ByteBuffer wb = org.lwjgl.system.MemoryUtil.memAlloc(32 * nc).order(ByteOrder.nativeOrder());
            try {
                for (int q = 0; q < nc; q++) {
                    double al = (wf.phi()[q] - wf.omega()[q] * modellzeit) % (2 * Math.PI);
                    wb.putFloat(32 * q, (float) wf.a()[q]).putFloat(32 * q + 4, (float) wf.kx()[q]).putFloat(32 * q + 8, (float) wf.ky()[q]).putFloat(32 * q + 12, (float) Math.cos(al));
                    wb.putFloat(32 * q + 16, (float) Math.sin(al)).putFloat(32 * q + 20, 0).putFloat(32 * q + 24, 0).putFloat(32 * q + 28, 0);
                }
                wellenP[r].schreibe(wb, 0);
            } finally {
                org.lwjgl.system.MemoryUtil.memFree(wb);
            }
        }
        // ---- Kopf
        double[] ae = lokal(o, b.ost, b.nord);
        double A = Math.toRadians(o.azimut), R = 6_371_000 / (1 - 0.13);
        double[][] bas = b.basis();
        double t = 1 / Math.tan(Math.toRadians(b.bildwinkel) / 2);
        kb.clear();
        for (float f : b.ansichtProjektion()) kb.putFloat(f);
        kb.putFloat((float) ae[0]).putFloat((float) ae[1]).putFloat((float) b.hoehe).putFloat((float) (1 / (2 * R)));
        kb.putFloat((float) Math.sin(A)).putFloat((float) Math.cos(A)).putFloat((float) wasserstand).putFloat((float) (modellzeit % 3600));
        kb.putFloat(o.nx).putFloat(o.ny).putFloat((float) o.dx).putFloat((float) o.dy);
        kb.putFloat((float) (o.nx * o.dx)).putFloat((float) (o.ny * o.dy)).putFloat(o.periodischY ? 1 : 0).putFloat(nc);
        kb.putFloat((float) windXi).putFloat((float) windZeta).putFloat((float) Math.hypot(windXi, windZeta)).putFloat((float) faktorKurz);
        kb.putFloat((float) kWasser).putFloat((float) rrsFaktor).putFloat((float) albedoSchaum).putFloat((float) schwebstoff);
        kb.putFloat(z.breite).putFloat(z.hoehe).putFloat((float) (Math.toRadians(b.bildwinkel) / z.hoehe)).putFloat(stufen);
        kb.putFloat((float) bas[0][0]).putFloat((float) bas[0][1]).putFloat((float) bas[0][2]).putFloat((float) ((double) z.breite / z.hoehe / t));
        kb.putFloat((float) bas[1][0]).putFloat((float) bas[1][1]).putFloat((float) bas[1][2]).putFloat((float) (1 / t));
        kb.putFloat((float) bas[2][0]).putFloat((float) bas[2][1]).putFloat((float) bas[2][2]).putFloat((float) b.nah);
        kb.putFloat(0.25f).putFloat(ZELLEN).putFloat((float) tiefeDraussen).putFloat((float) anlauf);
        double[] sd = sand;
        kb.putFloat((float) sd[0]).putFloat((float) sd[1]).putFloat((float) sd[2]).putFloat((float) rippel);
        kb.putFloat((float) schaumKorn).putFloat((float) schaumDeckung).putFloat((float) schaumGlanz).putFloat((float) durchscheinen);
        kb.putFloat(eingebettet ? 1f : 0f).putFloat((float) Math.max(0.5, band)).putFloat((float) Math.max(0.5, bandSeite)).putFloat((float) Math.max(0, bandOst));   // seit WH1, WH4
        double[] ri = rinf;                                                  // seit WH1b
        if (ri != null) kb.putFloat((float) ri[0]).putFloat((float) ri[1]).putFloat((float) ri[2]).putFloat(1f);
        else kb.putFloat(0f).putFloat(0f).putFloat(0f).putFloat(0f);
        kb.putFloat((float) truebeBild).putFloat(walzeAus ? 1f : 0f).putFloat(schaumDeckeAus ? 1f : 0f).putFloat(schaumLicht);   // seit WS4f (WSF69 A), y z seit WS4g, w seit WS4h
        kb.flip();
        a.durchgang("Studio, Kopf", new Ablauf.Zugriff[] {new Ablauf.Zugriff(kopf, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)},
                c -> vkCmdUpdateBuffer(c, kopf.handle, 0, kb));
        Bild ansicht = z.geteilt("Himmel/Ansicht"), durch = z.geteilt("Himmel/Durchlaessigkeit");
        Puffer hw = z.puffer("Himmel/Werte");
        a.rechne("Studio, Himmelslicht", kLicht, kLicht.satz(hw, licht, linear.an(ansicht)), null, 1, 1, 1,
                Ablauf.und(Ablauf.liest(Ablauf.RECHNEN, hw), Ablauf.textur(Ablauf.RECHNEN, ansicht), Ablauf.schreibt(licht)));
        Puffer wl = wellenP[r];
        int scheitel = ZELLEN * ZELLEN * 6;
        Puffer km = sfeld.kamm(), tf = sfeld.tafel;                            // seit WSF26
        if (gelaendeAn) {
            long s = zGelaende.satz(kopf, feld, wl, hw, linear.an(durch), licht, linear.an(ansicht), km, tf);
            a.zeichne("Studio, Gelände", new Bild[] {z.hdr}, null, z.tiefe, null,
                    Ablauf.und(Ablauf.liest(Ablauf.ZEICHNEN, kopf, feld, wl, hw, licht, km, tf), Ablauf.textur(Ablauf.ZEICHNEN, durch, ansicht)),
                    c -> zGelaende.zeichne(c, s, push(0), scheitel, stufen));
        }
        if (wasserAn) {
            Zeichner zw = eingebettet ? zAuflage : zWasser;                  // seit WH4
            long s = zw.satz(kopf, feld, wl, hw, linear.an(durch), licht, linear.an(ansicht), km, tf);
            a.zeichne(eingebettet ? "Studio, Auflage" : "Studio, Wasser", new Bild[] {z.hdr}, null, z.tiefe, null,
                    Ablauf.und(Ablauf.liest(Ablauf.ZEICHNEN, kopf, feld, wl, hw, licht, km, tf), Ablauf.textur(Ablauf.ZEICHNEN, durch, ansicht)),
                    c -> zw.zeichne(c, s, push(1), scheitel, stufen));
        }
        // seit WSF26 (WSF41 A): die Lippe als gekrümmte Haut aus der Form des Kerns; die Kämme rechnet das Studiofeld je Schritt
        if (lippeAn && wasserAn && ort != null && ort.ny == sfeld.ny()) {
            Ort ol = ort;
            long s = zLippe.satz(kopf, feld, wl, hw, linear.an(durch), licht, linear.an(ansicht), km, tf);
            a.zeichne("Studio, Lippe", new Bild[] {z.hdr}, null, z.tiefe, null,
                    Ablauf.und(Ablauf.liest(Ablauf.ZEICHNEN, kopf, feld, wl, hw, licht, km, tf), Ablauf.textur(Ablauf.ZEICHNEN, durch, ansicht)),
                    c -> zLippe.zeichne(c, s, null, 6 * (Lippenform.S - 1), (ol.ny - 1) * Studiofeld.KAEMME));
        }
        letzterRing = r;
        if (gischtTeil) gischtZeichnen(a, z);
    }

    /** Ring der Einzelwellen des letzten Wasserteils (die Gischt bindet denselben Puffer). */
    private int letzterRing;

    private void gischtZeichnen(Ablauf a, Bildziel z) {
        if (!gischtAn) return;
        if (dtGischt > 0) gischtSchritt(a, dtGischt);
        Bild ansicht = z.geteilt("Himmel/Ansicht"), durch = z.geteilt("Himmel/Durchlaessigkeit");
        Puffer hw = z.puffer("Himmel/Werte");
        Puffer wl = wellenP[letzterRing];
        long s = zGischt.satz(kopf, feld, wl, hw, linear.an(durch), licht, linear.an(ansicht), teilchen);
        a.zeichne("Studio, Gischt", new Bild[] {z.hdr}, null, z.tiefe, null,
                Ablauf.und(Ablauf.liest(Ablauf.ZEICHNEN, kopf, feld, wl, hw, licht, teilchen), Ablauf.textur(Ablauf.ZEICHNEN, durch, ansicht)),
                c -> zGischt.zeichne(c, s, null, 6 * TEILCHEN, 1));
    }

    private final ByteBuffer pushG = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).putInt(0, 0);
    private final ByteBuffer pushW = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).putInt(0, 1);

    private ByteBuffer push(int art) { return art == 0 ? pushG : pushW; }

    /** Gischt um dt weiter: neue Tropfen aus dem Feld, dann alle bewegen (in den Ablauf). */
    public void gischtSchritt(Ablauf a, double dt) {
        Ort o = ort;
        if (o == null || dt <= 0) return;
        ByteBuffer p = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder());
        int jede = 1;
        p.putInt(0, o.nx).putInt(4, o.ny).putInt(8, 0).putInt(12, TEILCHEN);
        p.putFloat(16, (float) dt).putFloat(20, (float) o.dx).putFloat(24, (float) o.dy).putFloat(28, (float) gischtRate);
        p.putFloat(32, (float) windXi).putFloat(36, (float) windZeta).putFloat(40, (float) wasserstand).putFloat(44, (float) (modellzeit % 3600));
        p.putInt(48, (int) (gischtSchritt++ & 0x7fffffff)).putInt(52, jede);
        Puffer km = sfeld.kamm(), tf = sfeld.tafel;
        long satz = kGischt.satz(feld, teilchen, zaehler, km, tf);
        int zellen = ((o.nx + jede - 1) / jede) * ((o.ny + jede - 1) / jede);
        a.rechne("Studio, Gischt neu", kGischt, satz, p, Kernel.gruppen(zellen, 64), 1, 1, new com.dan.core.gpu.Mittel[] {feld, teilchen, zaehler},
                new com.dan.core.gpu.Mittel[] {teilchen, zaehler});
        // seit WSF26 (WSF44 A): Tropfen an der Spitze des Strahls und beim Aufschlag, je Kamm eines Sturzbrechers
        if (lippeAn && o.ny == sfeld.ny()) {
            p.putInt(8, 2);
            a.rechne("Studio, Gischt der Lippe", kGischt, satz, p, Kernel.gruppen(o.ny * Studiofeld.KAEMME, 64), 1, 1,
                    new com.dan.core.gpu.Mittel[] {km, tf, teilchen, zaehler}, new com.dan.core.gpu.Mittel[] {teilchen, zaehler});
        }
        p.putInt(8, 1);
        a.rechne("Studio, Gischt bewegen", kGischt, satz, p, Kernel.gruppen(TEILCHEN, 64), 1, 1, new com.dan.core.gpu.Mittel[] {teilchen},
                new com.dan.core.gpu.Mittel[] {teilchen});
    }

    /** Alle Tropfen weg (Neustart). */
    public void gischtLeeren() {
        float[] leer = new float[8 * TEILCHEN];
        for (int i = 0; i < TEILCHEN; i++) leer[8 * i + 3] = -1;
        teilchen.schreibe(leer);
    }

    @Override public void close() {
        zGelaende.close();
        zWasser.close();
        zAuflage.close();
        zGischt.close();
        zLippe.close();
        kLicht.close();
        kGischt.close();
        teilchen.close();
        zaehler.close();
        kopf.close();
        licht.close();
        for (Puffer p : wellenP) p.close();
        linear.close();
    }
}
