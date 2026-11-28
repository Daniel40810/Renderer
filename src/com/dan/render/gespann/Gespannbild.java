package com.dan.render.gespann;

import com.dan.core.gpu.Abtaster;
import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Bild;
import com.dan.core.gpu.Bildteil;
import com.dan.core.gpu.Bildziel;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Mittel;
import com.dan.core.gpu.Puffer;
import com.dan.core.gpu.Zeichner;
import com.dan.core.raum.Blick;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkViewport;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Pferde und Wagen im Bild (HalligHooge Werkbuch 179, K1; F283–F285 A): Netze mit Knochen, im selben Licht wie Häuser,
 * Gehölze und Schwimmer und mit deren Schatten; Mähne und Schweif wehen im Wind.
 * <ul>
 * <li><b>Teile</b> kommen als Zahlen ({@code physics.gespann.Gespannbau}, die Anwendung reicht sie herein): je Scheitel
 * {@link #FLOATS} float (Lage in Ruhe und Material; Normale und Haar; vier Knochen; vier Gewichte; seit A31 die Haarkarte), Materialien zu
 * {@link #MAT} float, die Zahl der Knochen.</li>
 * <li><b>Figuren</b> ({@link #figuren}) setzt die Anwendung je Bild: welcher Teil, die Lage des Körpers (16 double, Spalten,
 * Körper → Welt; x Ost, y Nord, z oben, UTM und NHN), die Haltung (je Knochen 12 double: die Spalten einer 3 × 4-Matrix,
 * Ruhe → Haltung im Raum des Körpers; {@code physics.gespann.Skelett#abbildungen}) und die Farben. Das Bild rechnet je
 * Knochen Lage mal Haltung in double relativ zum Auge in den Raum von render.bau um (x Ost, y oben, z Süd).</li>
 * <li><b>Schatten:</b> die Figuren zeichnen sich in die Karte, die render.bau unter „Bau/Schatten“ ablegt, und empfangen
 * ihn; ohne Häuser kein Schatten.</li>
 * </ul>
 * In der Folge des Rahmens nach den Schwimmern und vor dem Gelände.
 */
public final class Gespannbild implements Bildteil {
    public static final String VERSION = "0.1";
    public static final int FLOATS = 20, MAT = 8, FIGUR = 16;
    /** Bytes des Kopfs: vp, augeHi, augeLo, wind. */
    static final int KOPF = 64 + 3 * 16;

    /** Ein Netz mit seinen Materialien und der Zahl seiner Knochen. */
    public record Teil(String name, float[] scheitel, float[] material, int knochen) { }

    public volatile boolean an = true;
    /** Erdkrümmung mit Refraktion wie das Gelände; 0: ohne. */
    public volatile double kruemmung = 6_371_000 / (1 - 0.13);
    /** Wind in 10 m (Ost, Nord; m/s) und Zeit (s) für das Wehen von Mähne und Schweif. */
    public volatile double windOst, windNord, zeit;

    private final Geraet g;
    private final Konto konto;
    private final Zeichner zBild, zSchatten;
    private final Kernel kLicht, kProbe;
    private final Puffer pScheitel, pMaterial, kopf, licht, ohneBau;
    private Puffer pKnochen, pFiguren;
    private final Bild leer;
    private final Abtaster punkt;
    private final ByteBuffer kopfB;
    private final int[] erster, zahl, knochenJeTeil;
    public final int scheitel;
    private volatile Stand stand;
    /** Zuletzt gezeichnete Figuren (für Prüfungen). */
    public volatile int gezeichnet;

    /** Die Figuren eines Bilds. */
    private record Stand(int[] teil, double[] lagen, double[] knochen, float[] farben) { }

    public Gespannbild(Geraet g, Konto konto, List<Teil> teile) {
        this.g = g;
        this.konto = konto;
        int n = 0, m = 0;
        for (Teil t : teile) { n += t.scheitel().length; m += t.material().length; }
        float[] alle = new float[Math.max(FLOATS, n)], mats = new float[Math.max(MAT, m)];
        erster = new int[teile.size()];
        zahl = new int[teile.size()];
        knochenJeTeil = new int[teile.size()];
        int o = 0, om = 0;
        for (int i = 0; i < teile.size(); i++) {
            Teil t = teile.get(i);
            float[] s = t.scheitel();
            erster[i] = o / FLOATS;
            zahl[i] = s.length / FLOATS;
            knochenJeTeil[i] = t.knochen();
            int matVersatz = om / MAT;
            for (int k = 0; k < s.length; k++) alle[o + k] = s[k];
            for (int k = 0; k < zahl[i]; k++) alle[o + FLOATS * k + 3] += matVersatz;
            System.arraycopy(t.material(), 0, mats, om, t.material().length);
            o += s.length;
            om += t.material().length;
        }
        scheitel = n / FLOATS;
        pScheitel = Puffer.speicher(g, konto, "Gespann, Scheitel", 4L * alle.length);
        pScheitel.schreibe(alle);
        pMaterial = Puffer.speicher(g, konto, "Gespann, Material", 4L * mats.length);
        pMaterial.schreibe(mats);
        kopf = Puffer.speicher(g, konto, "Gespann, Kopf", KOPF);
        licht = Puffer.speicher(g, konto, "Gespann, Himmelslicht", 9 * 16);
        ohneBau = Puffer.speicher(g, konto, "Gespann, ohne Schatten", 256);
        ohneBau.schreibe(new float[64]);
        leer = new Bild(g, konto, "Gespann, ohne Schatten", 1, 1, Bild.R32F);
        leer.schreibe(new float[] {1});
        kopfB = ByteBuffer.allocateDirect(KOPF).order(ByteOrder.nativeOrder());
        String pf = "/com/dan/render/gespann/";
        Kernel.Bindung P = Kernel.Bindung.PUFFER, X = Kernel.Bindung.TEXTUR;
        Zeichner.Art art = new Zeichner.Art();
        art.farben = new int[] {Bild.RGBA16F};
        zBild = Zeichner.lade(g, pf + "gespann.vert", pf + "gespann.frag", 4, null, art, P, P, P, P, P, P, P, X, P, X, X);
        Zeichner.Art st = new Zeichner.Art();
        st.farben = new int[0];
        st.vergleich = VK_COMPARE_OP_LESS_OR_EQUAL;
        zSchatten = Zeichner.lade(g, pf + "schatten.vert", pf + "schatten.frag", 8, null, st, P, P, P, P, P, P);
        kLicht = Kernel.lade(g, pf + "licht.comp", 0, null, P, X, P);
        kProbe = Kernel.lade(g, pf + "probe.comp", 12, null, P, P, P, P, P, P);
        punkt = new Abtaster(g, false, false);
    }

    @Override public String name() { return "Gespann"; }

    public int teile() { return erster.length; }

    public int knochen(int teil) { return knochenJeTeil[teil]; }

    /**
     * Die Figuren dieses Bilds: je Figur der Teil, die Lage (16 double je Figur), die Haltung (je Knochen des Teils 12
     * double, die Figuren nacheinander) und die Farben (je Figur 12 float: Fell R G B und Schimmel, Haar R G B und Behang,
     * Wehen, Startwert, 0, 0). Eine Figur mit NaN in der Lage fehlt. null: keine.
     */
    public void figuren(int[] teil, double[] lagen, double[] knochen, float[] farben) {
        stand = teil == null ? null : new Stand(teil.clone(), lagen.clone(), knochen.clone(), farben.clone());
    }

    @Override public void zeichnen(Ablauf a, Bildziel z) {
        Stand st = stand;
        if (!an || st == null || st.teil.length == 0) { gezeichnet = 0; return; }
        Blick b = z.blick;
        int nf = st.teil.length;
        ByteBuffer kn = knochenRelativ(st, b.ost, b.nord, b.hoehe);
        ByteBuffer fi = figurenPuffer(st);
        int n = 0;
        boolean[] da = new boolean[nf];
        for (int f = 0; f < nf; f++) { da[f] = !Double.isNaN(st.lagen[16 * f + 12]); if (da[f]) n++; }
        gezeichnet = n;
        if (n == 0) return;
        // ---- Kopf
        kopfB.clear();
        for (float v : b.ansichtProjektion()) kopfB.putFloat(v);
        double R = kruemmung;
        kopfB.putFloat(0).putFloat(0).putFloat(0).putFloat(R > 0 ? (float) (1 / (2 * R)) : 0);
        kopfB.putFloat(0).putFloat(0).putFloat(0).putFloat((float) b.hoehe);
        kopfB.putFloat((float) windOst).putFloat(0).putFloat((float) -windNord).putFloat((float) zeit);
        kopfB.flip();
        hochladen(a, kn, fi);
        Bild ansicht = z.geteilt("Himmel/Ansicht"), durch = z.geteilt("Himmel/Durchlaessigkeit");
        Puffer hw = z.puffer("Himmel/Werte");
        a.rechne("Gespann, Himmelslicht", kLicht, kLicht.satz(hw, punkt.an(ansicht), licht), null, 1, 1, 1,
                Ablauf.und(Ablauf.liest(Ablauf.RECHNEN, hw), Ablauf.textur(Ablauf.RECHNEN, ansicht), Ablauf.schreibt(licht)));
        // ---- Schatten in die Karte von render.bau
        Bild atlas = z.geteilt.get("Bau/Schatten");
        Puffer bauW = z.puffer.get("Bau/Schattenwerte");
        if (atlas != null && bauW != null) {
            int N = atlas.hoehe, karten = Math.min(3, atlas.breite / Math.max(1, N));
            long satzS = zSchatten.satz(pScheitel, pMaterial, kopf, pKnochen, pFiguren, bauW);
            ByteBuffer push = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder());
            a.zeichne("Gespann, Schatten", new Bild[0], null, atlas, null, Ablauf.liest(Ablauf.ZEICHNEN, pScheitel, pMaterial, kopf, pKnochen, pFiguren, bauW), c -> {
                try (MemoryStack s = stackPush()) {
                    for (int k = 0; k < karten; k++) {
                        vkCmdSetViewport(c, 0, VkViewport.calloc(1, s).x(k * N).y(0).width(N).height(N).minDepth(0).maxDepth(1));
                        VkRect2D.Buffer sc = VkRect2D.calloc(1, s);
                        sc.get(0).offset().set(k * N, 0);
                        sc.get(0).extent().set(N, N);
                        vkCmdSetScissor(c, 0, sc);
                        for (int f = 0; f < nf; f++) {
                            if (!da[f]) continue;
                            push.putInt(0, k).putInt(4, f);
                            int t = st.teil[f];
                            zSchatten.zeichne(c, satzS, push, 3 * (zahl[t] / 3), 1, erster[t]);
                        }
                    }
                }
            });
        }
        // ---- Figuren
        Bild bauB = atlas != null && bauW != null ? atlas : leer;
        Puffer bw = atlas != null && bauW != null ? bauW : ohneBau;
        long satz = zBild.satz(pScheitel, pMaterial, kopf, pKnochen, pFiguren, bw, hw, punkt.an(durch), licht, punkt.an(ansicht), punkt.an(bauB));
        a.zeichne("Gespann", new Bild[] {z.hdr}, null, z.tiefe, null,
                Ablauf.und(Ablauf.liest(Ablauf.ZEICHNEN, pScheitel, pMaterial, kopf, pKnochen, pFiguren, bw, hw, licht), Ablauf.textur(Ablauf.ZEICHNEN, durch, ansicht, bauB)),
                c -> {
                    ByteBuffer push = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
                    for (int f = 0; f < nf; f++) {
                        if (!da[f]) continue;
                        push.putInt(0, f);
                        int t = st.teil[f];
                        zBild.zeichne(c, satz, push, 3 * (zahl[t] / 3), 1, erster[t]);
                    }
                });
    }

    /**
     * Prüfung: die Lagen der Scheitel der Figur f so, wie das Bild sie rechnet (ohne Wehen und Erdkrümmung), relativ zum
     * Auge (ost, nord, hoehe) im Raum des Bilds (x Ost, y oben, z Süd); je Scheitel 4 float.
     */
    public float[] probe(int f, double ost, double nord, double hoehe) {
        Stand st = stand;
        if (st == null) throw new IllegalStateException("Gespann: keine Figuren");
        int t = st.teil[f], nz = zahl[t];
        ByteBuffer kn = knochenRelativ(st, ost, nord, hoehe);
        ByteBuffer fi = figurenPuffer(st);
        try (Puffer aus = Puffer.speicher(g, konto, "Gespann, Probe", 16L * Math.max(1, nz))) {
            Ablauf a = new Ablauf(g);
            hochladenOhneKopf(a, kn, fi);
            ByteBuffer push = ByteBuffer.allocateDirect(12).order(ByteOrder.nativeOrder());
            push.putInt(0, f).putInt(4, nz).putInt(8, erster[t]);
            a.rechne("Gespann, Probe", kProbe, kProbe.satz(pScheitel, pMaterial, kopf, pKnochen, pFiguren, aus), push, Kernel.gruppen(nz, 64), 1, 1,
                    new Mittel[] {pScheitel, pKnochen, pFiguren}, new Mittel[] {aus});
            g.rechnen.einmal(c -> a.aufnehmen(c, null));
            return aus.floats(4 * nz);
        }
    }

    /** Je Knochen aller Figuren: Lage mal Haltung, relativ zum Auge, in den Raum des Bilds; als mat4 (Spalten). */
    private ByteBuffer knochenRelativ(Stand st, double ost, double nord, double hoehe) {
        int nf = st.teil.length, alle = 0;
        for (int f = 0; f < nf; f++) alle += knochenJeTeil[st.teil[f]];
        ByteBuffer bb = ByteBuffer.allocateDirect(64 * Math.max(1, alle)).order(ByteOrder.nativeOrder());
        int ok = 0;
        double[] m = new double[12];
        for (int f = 0; f < nf; f++) {
            int t = st.teil[f], nk = knochenJeTeil[t];
            int o = 16 * f;
            double[] l = st.lagen;
            boolean da = !Double.isNaN(l[o + 12]);
            for (int k = 0; k < nk; k++) {
                if (!da) { for (int i = 0; i < 16; i++) bb.putFloat(0); continue; }
                int h = 12 * (ok + k);
                // Welt = L · H: Spalten von H (c0, c1, c2, t) durch L
                for (int c = 0; c < 4; c++) {
                    double hx = st.knochen[h + 3 * c], hy = st.knochen[h + 3 * c + 1], hz = st.knochen[h + 3 * c + 2], w = c == 3 ? 1 : 0;
                    double wx = l[o] * hx + l[o + 4] * hy + l[o + 8] * hz + l[o + 12] * w;
                    double wy = l[o + 1] * hx + l[o + 5] * hy + l[o + 9] * hz + l[o + 13] * w;
                    double wz = l[o + 2] * hx + l[o + 6] * hy + l[o + 10] * hz + l[o + 14] * w;
                    if (c == 3) { wx -= ost; wy -= nord; wz -= hoehe; }
                    // Welt (E, N, U) → Raum (E, U, −N)
                    bb.putFloat((float) wx).putFloat((float) wz).putFloat((float) -wy).putFloat(c == 3 ? 1 : 0);
                }
            }
            ok += nk;
        }
        bb.flip();
        return bb;
    }

    private ByteBuffer figurenPuffer(Stand st) {
        int nf = st.teil.length;
        ByteBuffer bb = ByteBuffer.allocateDirect(4 * FIGUR * Math.max(1, nf)).order(ByteOrder.nativeOrder());
        int ok = 0;
        for (int f = 0; f < nf; f++) {
            int t = st.teil[f];
            float[] c = st.farben;
            int o = 12 * f;
            bb.putFloat(ok).putFloat(t).putFloat(c[o + 8]).putFloat(c[o + 9]);
            for (int i = 0; i < 8; i++) bb.putFloat(c[o + i]);
            bb.putFloat(0).putFloat(0).putFloat(0).putFloat(0);
            ok += knochenJeTeil[t];
        }
        bb.flip();
        return bb;
    }

    private void groessen(int kb, int fb) {
        if (pKnochen == null || pKnochen.groesse < kb) {
            if (pKnochen != null) pKnochen.close();
            pKnochen = Puffer.speicher(g, konto, "Gespann, Knochen", Math.max(kb, 64L * 1024));
        }
        if (pFiguren == null || pFiguren.groesse < fb) {
            if (pFiguren != null) pFiguren.close();
            pFiguren = Puffer.speicher(g, konto, "Gespann, Figuren", Math.max(fb, 64L * 16));
        }
    }

    private void hochladen(Ablauf a, ByteBuffer kn, ByteBuffer fi) {
        groessen(kn.limit(), fi.limit());
        Puffer pk = pKnochen, pf = pFiguren;
        a.durchgang("Gespann, Kopf", new Ablauf.Zugriff[] {
                new Ablauf.Zugriff(kopf, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0),
                new Ablauf.Zugriff(pk, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0),
                new Ablauf.Zugriff(pf, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)}, c -> {
            vkCmdUpdateBuffer(c, kopf.handle, 0, kopfB);
            stueckweise(c, pk, kn);
            stueckweise(c, pf, fi);
        });
    }

    private void hochladenOhneKopf(Ablauf a, ByteBuffer kn, ByteBuffer fi) {
        groessen(kn.limit(), fi.limit());
        Puffer pk = pKnochen, pf = pFiguren;
        a.durchgang("Gespann, Knochen", new Ablauf.Zugriff[] {
                new Ablauf.Zugriff(pk, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0),
                new Ablauf.Zugriff(pf, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)}, c -> {
            stueckweise(c, pk, kn);
            stueckweise(c, pf, fi);
        });
    }

    private static void stueckweise(org.lwjgl.vulkan.VkCommandBuffer c, Puffer p, ByteBuffer b) {
        for (int off = 0; off < b.limit(); off += 65536) {
            ByteBuffer teil = b.duplicate();
            teil.position(off).limit(Math.min(b.limit(), off + 65536));
            vkCmdUpdateBuffer(c, p.handle, off, teil.slice().order(ByteOrder.nativeOrder()));
        }
    }

    @Override public void close() {
        zBild.close();
        zSchatten.close();
        kLicht.close();
        kProbe.close();
        punkt.close();
        pScheitel.close();
        pMaterial.close();
        kopf.close();
        licht.close();
        ohneBau.close();
        leer.close();
        if (pKnochen != null) pKnochen.close();
        if (pFiguren != null) pFiguren.close();
    }
}
