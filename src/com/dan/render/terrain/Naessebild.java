package com.dan.render.terrain;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Bildteil;
import com.dan.core.gpu.Bildziel;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Puffer;
import com.dan.core.raum.Blick;
import com.dan.core.szene.Naesse;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkBufferCopy;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

import static org.lwjgl.vulkan.VK10.vkCmdCopyBuffer;
import static org.lwjgl.vulkan.VK10.vkCmdUpdateBuffer;
import static org.lwjgl.vulkan.VK13.*;

/**
 * Die Nässe mit Gedächtnis auf der Karte (seit S10c, Seegang Werkbuch 120): ein Bildteil vor dem Gelände. Je Bild fragt
 * es die Quelle nach dem Feld für das Auge (die Anwendung: {@code lauf.Naessefeld}), lädt ein neues Feld über einen
 * Zwischenpuffer hinter den Kopf, schreibt den Kopf ({@link Naesse#kopfSchreiben}: Lage relativ zum Auge, Alter des
 * Felds, Trocknungszeiten aus dem Wetter) und legt den Puffer unter {@link Naesse#PUFFER} ab; das Gelände (Bindung 19)
 * liest ihn mit {@code core/gpu/naesse.glsl}. Ohne Feld legt es nichts ab.
 */
public final class Naessebild implements Bildteil {
    /** Das Feld für ein Auge (UTM), null ohne. */
    public interface Quelle { Naesse.Feld feld(double ost, double nord); }

    private final Geraet g;
    private final Konto konto;
    private final Quelle quelle;
    private final DoubleSupplier zeit;
    private final Supplier<Naesse.Wetter> wetter;
    private Puffer puffer;
    private final Puffer[] zwischen = new Puffer[3];
    private int zwischenNr;
    private Naesse.Feld oben;
    private final ByteBuffer kopf = ByteBuffer.allocateDirect(Naesse.KOPF).order(ByteOrder.nativeOrder());
    /** Hochgeladene Felder (für die Prüfung). */
    public volatile int hochgeladen;

    /** zeit: Szenenzeit (s, in der Zeit der Quelle); wetter: Trocknungszeiten (null: die Bezugswerte). */
    public Naessebild(Geraet g, Konto konto, Quelle quelle, DoubleSupplier zeit, Supplier<Naesse.Wetter> wetter) {
        this.g = g;
        this.konto = konto;
        this.quelle = quelle;
        this.zeit = zeit;
        this.wetter = wetter;
    }

    @Override public String name() { return "Nässe"; }

    @Override public synchronized void vorbereiten(Ablauf a, Bildziel z) {
        z.puffer.remove(Naesse.PUFFER);
        z.werte.remove(Naesse.PUFFER);
        Blick b = z.blick;
        if (b == null) return;
        Naesse.Feld f = quelle.feld(b.ost, b.nord);
        if (f == null) return;
        if (f != oben) {
            hochladen(a, f);
            oben = f;
        }
        Naesse.Wetter w = wetter != null ? wetter.get() : null;
        kopf.clear();
        Naesse.kopfSchreiben(kopf, f, zeit.getAsDouble(), b.ost, b.nord, w != null ? w : new Naesse.Wetter());
        kopf.flip();
        Puffer p = puffer;
        a.durchgang("Nässe, Kopf", new Ablauf.Zugriff[] {new Ablauf.Zugriff(p, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)},
                c -> vkCmdUpdateBuffer(c, p.handle, 0, kopf));
        z.puffer.put(Naesse.PUFFER, p);
        z.werte.put(Naesse.PUFFER, new double[] {f.x0, f.y0, f.dx, f.n});
    }

    /** Zeichnet nichts: das Gelände liest den Puffer. */
    @Override public void zeichnen(Ablauf a, Bildziel z) { }

    /** Die Zellen über einen Zwischenpuffer hinter den Kopf. */
    private void hochladen(Ablauf a, Naesse.Feld f) {
        int[] karte = Naesse.packen(f.zellen, f.n);                         // seit A48: halbe Genauigkeit, drei uvec4 je Zelle
        long bytes = 4L * karte.length;
        if (puffer == null || puffer.groesse < Naesse.KOPF + bytes) {
            g.ruhe();
            if (puffer != null) puffer.close();
            for (int i = 0; i < zwischen.length; i++) {
                if (zwischen[i] != null) zwischen[i].close();
                zwischen[i] = Puffer.geteilt(g, konto, "Nässe, zwischen " + i, bytes);
            }
            puffer = Puffer.speicher(g, konto, "Nässe", Naesse.KOPF + bytes);
        }
        ByteBuffer bb = ByteBuffer.allocateDirect((int) bytes).order(ByteOrder.nativeOrder());
        bb.asIntBuffer().put(karte);
        Puffer zw = zwischen[zwischenNr++ % zwischen.length], ziel = puffer;
        zw.schreibe(bb, 0);
        hochgeladen++;
        a.durchgang("Nässe hochladen", new Ablauf.Zugriff[] {
                new Ablauf.Zugriff(zw, VK_PIPELINE_STAGE_2_COPY_BIT, VK_ACCESS_2_TRANSFER_READ_BIT, 0),
                new Ablauf.Zugriff(ziel, VK_PIPELINE_STAGE_2_COPY_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)}, c -> {
            try (MemoryStack st = MemoryStack.stackPush()) {
                vkCmdCopyBuffer(c, zw.handle, ziel.handle, VkBufferCopy.calloc(1, st).srcOffset(0).dstOffset(Naesse.KOPF).size(bytes));
            }
        });
    }

    @Override public synchronized void close() {
        g.ruhe();
        if (puffer != null) puffer.close();
        for (Puffer p : zwischen) if (p != null) p.close();
        puffer = null;
    }
}
