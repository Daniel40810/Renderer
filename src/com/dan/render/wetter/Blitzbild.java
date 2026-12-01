package com.dan.render.wetter;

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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static org.lwjgl.vulkan.VK13.*;

/**
 * Die Bahn des Blitzes (seit Wetter W2): Blitze zur Erde aus {@link Blitze} (dieselbe Zeit, derselbe Blitz wie das Licht in
 * {@link Wetterbild}) als Bänder von der Wolkenbasis zum Boden, additiv, die Tiefe getestet (Häuser und Deich verdecken den
 * Fuß). Leuchtdichte des Kanals 4 · 10⁶ cd/m² in der Spitze [G] (weiß in jeder Belichtung), die Luft löscht nach der Sicht.
 * Folge: nach {@link Wetterbild}, damit die Wolken ihn nicht überdecken (er beginnt an der Basis).
 */
public final class Blitzbild implements Bildteil {
    public static final String VERSION = "0.1";
    static final int KOPF = 64 + 2 * 16, MAX = 512;
    static final double L_KANAL = 4e6;

    public final Wetterwerte werte;
    public volatile boolean an = true;
    public volatile double kruemmung = 6_371_000 / (1 - 0.13);
    /** Zuletzt gezeichnete Strecken. */
    public volatile int gezeichnet;

    private final Zeichner z;
    private final Puffer kopf, strecken;
    private final ByteBuffer kopfB = ByteBuffer.allocateDirect(KOPF).order(ByteOrder.nativeOrder()),
            streckenB = ByteBuffer.allocateDirect(32 * MAX).order(ByteOrder.nativeOrder());
    private long bahnSaat = Long.MIN_VALUE;
    private List<double[]> bahn;

    public Blitzbild(Geraet g, Konto konto, Wetterwerte werte) {
        this.werte = werte;
        kopf = Puffer.speicher(g, konto, "Blitz, Kopf", KOPF);
        strecken = Puffer.speicher(g, konto, "Blitz, Strecken", 32L * MAX);
        Kernel.Bindung P = Kernel.Bindung.PUFFER;
        Zeichner.Art art = new Zeichner.Art();
        art.farben = new int[] {Bild.RGBA16F};
        art.mischen = true;
        art.tiefeSchreiben = false;
        String pf = "/com/dan/render/wetter/";
        z = Zeichner.lade(g, pf + "blitz.vert", pf + "blitz.frag", 0, null, art, P, P);
    }

    @Override public String name() { return "Blitz"; }

    @Override public void zeichnen(Ablauf a, Bildziel ziel) {
        gezeichnet = 0;
        Wetterwerte w = werte;
        if (!an || !w.an || w.gewitter <= 0) return;
        Blitze.Blitz bz = Blitze.bei(w.bildzeit(), w.gewitter, w.saat);
        if (bz == null || bz.art() != 0) return;
        Blick b = ziel.blick;
        double boden = Double.isNaN(w.boden) ? 0 : w.boden;
        if (bz.saat() != bahnSaat) {
            bahn = Blitze.bahn(bz, Math.max(200, w.basis - boden));
            bahnSaat = bz.saat();
        }
        int n = Math.min(MAX, bahn.size());
        if (n == 0) return;
        double fx = bz.ost(), fy = boden - b.hoehe, fz = -bz.nord();
        streckenB.clear();
        for (int i = 0; i < n; i++) {
            double[] s = bahn.get(i);
            streckenB.putFloat((float) (fx + s[0])).putFloat((float) (fy + s[1])).putFloat((float) (fz - s[2])).putFloat((float) s[6]);
            streckenB.putFloat((float) (fx + s[3])).putFloat((float) (fy + s[4])).putFloat((float) (fz - s[5])).putFloat((float) s[7]);
        }
        streckenB.flip();
        double R = kruemmung, staerke = bz.staerke(w.bildzeit()) / bz.spitze();
        kopfB.clear();
        for (float f : b.ansichtProjektion()) kopfB.putFloat(f);
        kopfB.putFloat((float) (R > 0 ? 1 / (2 * R) : 0)).putFloat((float) (L_KANAL * staerke * ziel.vorbelichtung))
                .putFloat((float) (Math.toRadians(b.bildwinkel) / b.hoehe_px)).putFloat((float) (3.912 / (1000 * w.sichtGesamt())));
        kopfB.putFloat(n).putFloat(0).putFloat(0).putFloat(0);
        kopfB.flip();
        a.durchgang("Blitz, Kopf", new Ablauf.Zugriff[] {
                new Ablauf.Zugriff(kopf, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0),
                new Ablauf.Zugriff(strecken, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)}, c -> {
            vkCmdUpdateBuffer(c, kopf.handle, 0, kopfB);
            vkCmdUpdateBuffer(c, strecken.handle, 0, streckenB);
        });
        long satz = z.satz(kopf, strecken);
        int inst = 2 * n;
        gezeichnet = n;
        a.zeichne("Blitz", new Bild[] {ziel.hdr}, null, ziel.tiefe, null, Ablauf.liest(Ablauf.ZEICHNEN, kopf, strecken),
                c -> z.zeichne(c, satz, null, 6, inst, 0));
    }

    @Override public void close() {
        z.close();
        kopf.close();
        strecken.close();
    }
}
