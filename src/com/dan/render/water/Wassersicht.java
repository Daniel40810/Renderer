package com.dan.render.water;

import com.dan.core.gpu.Geraet;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkPhysicalDeviceFeatures;
import org.lwjgl.vulkan.VkQueryPoolCreateInfo;

import java.nio.LongBuffer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.VK10.*;

/**
 * Seit Amrum L1: Ist im Bild Wasser zu sehen? Die Karte zählt die Bildpunkte, die das Wasser wirklich zeichnet (Verdeckungsabfrage um
 * die Durchgänge „Wasser, Netz“ und „Wasser“). Häuser, Gehölze, Schiffe und Gelände stehen dann schon in der Tiefe, was dahinter liegt,
 * zählt also nicht. Das Zählen ändert am Bild nichts.
 * <p>
 * Der Prozessor liest das Ergebnis {@link #RING} Bilder später, ohne auf die Karte zu warten: Dieses Bild ist dann sicher fertig
 * ({@code core.gpu.Flaeche} hat höchstens zwei unterwegs). Kann die Karte nicht genau zählen ({@link #genau}), sagt die Zahl nur „keiner“
 * (0) oder „mindestens einer“.
 */
public final class Wassersicht implements AutoCloseable {
    /** So viele Bilder später wird gelesen. */
    public static final int RING = 3;
    /** Abfragen je Bild: das Netz der Wellen und das Wasser darum. */
    static final int JE_BILD = 2;
    /** Kein Ergebnis (noch keins, oder das Bild hatte kein Wasser gezeichnet). */
    public static final long UNBEKANNT = -1;

    private final Geraet g;
    private final long pool;
    /** Zählt die Karte genau ({@code occlusionQueryPrecise})? */
    public final boolean genau;
    /** Je Platz im Ring: die gestellten Abfragen (Bits); 0: nichts zu lesen. */
    private final int[] gestellt = new int[RING];
    private int naechster;

    Wassersicht(Geraet g) {
        this.g = g;
        try (MemoryStack s = stackPush()) {
            VkPhysicalDeviceFeatures f = VkPhysicalDeviceFeatures.malloc(s);
            vkGetPhysicalDeviceFeatures(g.device.getPhysicalDevice(), f);       // core.gpu schaltet alles ein, was die Karte kann
            genau = f.occlusionQueryPrecise();
            LongBuffer lp = s.mallocLong(1);
            ok(vkCreateQueryPool(g.device, VkQueryPoolCreateInfo.calloc(s).sType$Default().queryType(VK_QUERY_TYPE_OCCLUSION).queryCount(RING * JE_BILD), null, lp),
                    "vkCreateQueryPool");
            pool = lp.get(0);
        }
    }

    private static void ok(int rc, String was) {
        if (rc != VK_SUCCESS) throw new IllegalStateException(was + ": " + rc);
    }

    /** Beginnt ein Bild; zurück sein Platz im Ring. Was dort lag und nicht gelesen wurde, ist weg. */
    int bild() {
        int p = naechster;
        naechster = (naechster + 1) % RING;
        gestellt[p] = 0;
        return p;
    }

    /** Leert den Platz auf der Karte: vor den Abfragen des Bilds und außerhalb eines Durchgangs, der zeichnet. */
    void leeren(VkCommandBuffer c, int platz) { vkCmdResetQueryPool(c, pool, platz * JE_BILD, JE_BILD); }

    /** Meldet beim Aufbau des Ablaufs, dass das Bild die Abfrage nr (0 Netz, 1 Wasser) stellt. */
    void stellt(int platz, int nr) { gestellt[platz] |= 1 << nr; }

    /** Um die Zeichenaufrufe, im selben Durchgang. */
    void von(VkCommandBuffer c, int platz, int nr) { vkCmdBeginQuery(c, pool, platz * JE_BILD + nr, genau ? VK_QUERY_CONTROL_PRECISE_BIT : 0); }

    void bis(VkCommandBuffer c, int platz, int nr) { vkCmdEndQuery(c, pool, platz * JE_BILD + nr); }

    /**
     * Vor einem neuen Bild: die Bildpunkte mit Wasser im Bild vor {@link #RING} Bildern. {@link #UNBEKANNT}, wenn dieses Bild kein Wasser
     * gezeichnet hat oder die Karte (wider Erwarten) nicht fertig ist.
     */
    long lies() {
        int p = naechster, q = gestellt[p];
        if (q == 0) return UNBEKANNT;
        try (MemoryStack s = stackPush()) {
            LongBuffer lb = s.mallocLong(2);
            long summe = 0;
            for (int i = 0; i < JE_BILD; i++) {
                if ((q & 1 << i) == 0) continue;
                lb.clear();
                int rc = vkGetQueryPoolResults(g.device, pool, p * JE_BILD + i, 1, lb, 16, VK_QUERY_RESULT_64_BIT | VK_QUERY_RESULT_WITH_AVAILABILITY_BIT);
                if (rc != VK_SUCCESS && rc != VK_NOT_READY) ok(rc, "vkGetQueryPoolResults");
                if (lb.get(1) == 0) return UNBEKANNT;
                summe += lb.get(0);
            }
            return summe;
        }
    }

    /** Vergisst, was im Ring liegt (es wird kein Wasser gezeichnet). */
    void vergiss() { java.util.Arrays.fill(gestellt, 0); }

    @Override public void close() { vkDestroyQueryPool(g.device, pool, null); }
}
