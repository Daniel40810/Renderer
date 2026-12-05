package com.dan.render.wellenstudio;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Abtaster;
import com.dan.core.gpu.Auflage;
import com.dan.core.gpu.Bild;
import com.dan.core.gpu.Bildziel;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Zeichner;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

/**
 * Das Referenzfoto über dem Bild (Wellenstudio WS1): als Schieber (links das Foto, rechts das Studio) oder überblendet.
 * Eine {@link Auflage} nach der Filmkurve, damit das Foto seine Farben behält.
 */
public final class Vergleich implements Auflage {
    public enum Art { AUS, SCHIEBER, UEBERBLENDEN }

    private final Geraet g;
    private final Konto konto;
    private final Abtaster linear;
    private final Map<Integer, Zeichner> zeichner = new HashMap<>();
    private Bild foto;
    private double seite = 1.5;
    public volatile Art art = Art.AUS;
    /** Lage der Linie (0..1 der Breite) und Deckung beim Überblenden. */
    public volatile double teilung = 0.5, deckung = 0.5;

    public Vergleich(Geraet g, Konto konto) {
        this.g = g;
        this.konto = konto;
        linear = new Abtaster(g, true, false);
    }

    @Override public String name() { return "Vergleich"; }

    /** Ein neues Foto (null: keins). */
    public synchronized void foto(BufferedImage b) {
        g.ruhe();
        if (foto != null) foto.close();
        foto = null;
        if (b == null) return;
        int w = b.getWidth(), h = b.getHeight();
        ByteBuffer d = ByteBuffer.allocateDirect(4 * w * h).order(ByteOrder.nativeOrder());
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int rgb = b.getRGB(x, y);
                d.put((byte) (rgb >> 16)).put((byte) (rgb >> 8)).put((byte) rgb).put((byte) 255);
            }
        d.flip();
        foto = new Bild(g, konto, "Referenzfoto", w, h, Bild.RGBA8S);
        foto.schreibe(d);
        seite = (double) w / h;
    }

    @Override public synchronized void auflegen(Ablauf a, Bildziel z, Bild aus) {
        if (art == Art.AUS || foto == null) return;
        Zeichner zz = zeichner.computeIfAbsent(aus.format, fm -> {
            Zeichner.Art ar = new Zeichner.Art().ohneTiefe();
            ar.farben = new int[] {fm};
            ar.mischen = true;
            return Zeichner.lade(g, "/com/dan/render/wellenstudio/ws_voll.vert", "/com/dan/render/wellenstudio/ws_vergleich.frag", 32, null, ar, Kernel.Bindung.TEXTUR);
        });
        long satz = zz.satz(linear.an(foto));
        ByteBuffer p = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder());
        p.putInt(0, art.ordinal()).putFloat(4, (float) teilung).putFloat(8, (float) deckung).putFloat(12, (float) seite)
                .putFloat(16, aus.breite).putFloat(20, aus.hoehe);
        Bild f = foto;
        a.zeichne("Vergleich", new Bild[] {aus}, null, null, null, Ablauf.textur(Ablauf.ZEICHNEN, f), c -> zz.zeichne(c, satz, p, 3, 1));
    }

    @Override public synchronized void close() {
        for (Zeichner z : zeichner.values()) z.close();
        if (foto != null) foto.close();
        linear.close();
    }
}
