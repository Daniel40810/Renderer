package com.dan.render.water;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Bildteil;
import com.dan.core.gpu.Bildziel;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Puffer;
import com.dan.core.raum.Blick;
import com.dan.core.szene.Uferband;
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
 * Das Uferband auf der Karte (seit S10b, Seegang Werkbuch 119): ein Bildteil vor Gelände und Wasser. Je Bild fragt es
 * die Quelle nach dem Feld für das Auge (die Anwendung: {@code lauf.Uferfeld}), lädt ein neues Feld über einen
 * Zwischenpuffer hinter den Kopf, schreibt den Kopf ({@link Uferband#kopfSchreiben}: Lage relativ zum Auge, Phasen der
 * Klassen zur Szenenzeit, Wind) und legt den Puffer unter {@link Uferband#PUFFER} ab; Gelände (Bindung 18) und Wasser
 * (19 im alten Weg, 24 im Netz) lesen ihn mit {@code core/gpu/uferband.glsl}. Ohne Feld legt es nichts ab.
 */
public final class Uferbild implements Bildteil {
    /** Das Feld für ein Auge (UTM), null ohne. */
    public interface Quelle { Uferband.Feld feld(double ost, double nord); }

    private final Geraet g;
    private final Konto konto;
    private final Quelle quelle;
    private final DoubleSupplier zeit;
    private final Supplier<double[]> wind;
    private Puffer puffer;
    private final Puffer[] zwischen = new Puffer[3];
    private int zwischenNr;
    private Uferband.Feld oben;
    private final ByteBuffer kopf = ByteBuffer.allocateDirect(Uferband.KOPF).order(ByteOrder.nativeOrder());
    /** Hochgeladene Felder (für die Prüfung). */
    public volatile int hochgeladen;

    /** zeit: Szenenzeit des Bilds (s, wie die langen Wellen); wind: U₁₀ {Ost, Nord} (m/s). */
    public Uferbild(Geraet g, Konto konto, Quelle quelle, DoubleSupplier zeit, Supplier<double[]> wind) {
        this.g = g;
        this.konto = konto;
        this.quelle = quelle;
        this.zeit = zeit;
        this.wind = wind;
    }

    @Override public String name() { return "Uferband"; }

    @Override public synchronized void vorbereiten(Ablauf a, Bildziel z) {
        z.puffer.remove(Uferband.PUFFER);
        z.werte.remove(Uferband.PUFFER);
        Blick b = z.blick;
        if (b == null) return;
        Uferband.Feld f = quelle.feld(b.ost, b.nord);
        if (f == null) return;
        if (f != oben) {
            hochladen(a, f);
            oben = f;
        }
        double t = zeit.getAsDouble();
        double[] u = wind.get();
        Uferband.Kopf k = f.kopf(b.ost, b.nord, t, u != null ? u[0] : 0, u != null ? u[1] : 0);
        kopf.clear();
        Uferband.kopfSchreiben(kopf, f, k, t, b.ost, b.nord);
        kopf.flip();
        Puffer p = puffer;
        a.durchgang("Uferband, Kopf", new Ablauf.Zugriff[] {new Ablauf.Zugriff(p, VK_PIPELINE_STAGE_2_ALL_TRANSFER_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)},
                c -> vkCmdUpdateBuffer(c, p.handle, 0, kopf));
        z.puffer.put(Uferband.PUFFER, p);
        z.werte.put(Uferband.PUFFER, new double[] {f.x0, f.y0, f.dx, f.n});
    }

    /** Seit L8i (Befund B33): der Puffer, wie die Karte ihn liest (Kopf und Zellen), und das zuletzt hochgeladene Feld. */
    public synchronized Puffer puffer() { return puffer; }

    public synchronized Uferband.Feld oben() { return oben; }

    /** Zeichnet nichts: Gelände und Wasser lesen den Puffer. */
    @Override public void zeichnen(Ablauf a, Bildziel z) { }

    /** Die Zellen über einen Zwischenpuffer hinter den Kopf. */
    private void hochladen(Ablauf a, Uferband.Feld f) {
        long bytes = 4L * f.zellen.length;
        if (puffer == null || puffer.groesse < Uferband.KOPF + bytes) {
            g.ruhe();
            if (puffer != null) puffer.close();
            for (int i = 0; i < zwischen.length; i++) {
                if (zwischen[i] != null) zwischen[i].close();
                zwischen[i] = Puffer.geteilt(g, konto, "Uferband, zwischen " + i, bytes);
            }
            puffer = Puffer.speicher(g, konto, "Uferband", Uferband.KOPF + bytes);
        }
        ByteBuffer bb = ByteBuffer.allocateDirect((int) bytes).order(ByteOrder.nativeOrder());
        bb.asFloatBuffer().put(f.zellen);
        Puffer zw = zwischen[zwischenNr++ % zwischen.length], ziel = puffer;
        zw.schreibe(bb, 0);
        hochgeladen++;
        a.durchgang("Uferband hochladen", new Ablauf.Zugriff[] {
                new Ablauf.Zugriff(zw, VK_PIPELINE_STAGE_2_COPY_BIT, VK_ACCESS_2_TRANSFER_READ_BIT, 0),
                new Ablauf.Zugriff(ziel, VK_PIPELINE_STAGE_2_COPY_BIT, VK_ACCESS_2_TRANSFER_WRITE_BIT, 0)}, c -> {
            try (MemoryStack st = MemoryStack.stackPush()) {
                vkCmdCopyBuffer(c, zw.handle, ziel.handle, VkBufferCopy.calloc(1, st).srcOffset(0).dstOffset(Uferband.KOPF).size(bytes));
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
