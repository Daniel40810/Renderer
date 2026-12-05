package com.dan.render.wellenstudio;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Geraet;
import com.dan.core.gpu.Kernel;
import com.dan.core.gpu.Konto;
import com.dan.core.gpu.Mittel;
import com.dan.core.gpu.Puffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.lwjgl.system.MemoryUtil.memAlloc;
import static org.lwjgl.system.MemoryUtil.memFree;

/**
 * Die Felder des Bilds aus dem Löser (Wellenstudio WS1, WS3; {@code ws_feld.comp}): je Zelle vier vec4 im Puffer
 * {@link #feld} für Gelände und Wasser, dazu das Gedächtnis von Schaum und Nässe (zwei Fächer im Wechsel).
 */
public final class Studiofeld implements AutoCloseable {
    public final Puffer feld, gedaechtnis;
    private final Puffer zustand;
    private final int nx, ny, n;
    private final double dx, dy;
    private final boolean periodisch;
    private final Kernel k;
    private final long satz;
    private int fach;
    private boolean anfang = true;
    /** Zeiten (s): frischer Schaum, alter Schaum, nasser Sand; Stärke der Quelle. */
    public double tauFrisch = 2.0, tauAlt = 9, tauNass = 240, quelle = 1.0;
    /** Walze der gesättigten Brandung (nach H/d, ganze Front weiß): 1 an, 0 aus (seit WS5h; der Ort setzt sie). */
    public double weissFaktor = 1;
    /** Lage auf der Front, ab der die Walze einer brechenden Welle beginnt und wo sie voll ist (seit WS4d; der Ort setzt sie). */
    public double walzeAb = 0.45, walzeVoll = 0.7;

    /** Aus dem Zustand eines Lösers (Felder wie physics.boussinesq: z an 0, w an 4, P an 5, Q an 6, η_t an 9, Alter des Brechens an 10, Stärke an 11). */
    public Studiofeld(Geraet g, Konto konto, Puffer zustand, int nx, int ny, double dx, double dy, boolean periodisch) {
        this.zustand = zustand;
        this.nx = nx;
        this.ny = ny;
        this.n = nx * ny;
        this.dx = dx;
        this.dy = dy;
        this.periodisch = periodisch;
        feld = Puffer.speicher(g, konto, "Studio, Feld", 64L * n);
        gedaechtnis = Puffer.speicher(g, konto, "Studio, Gedächtnis", 32L * n);
        k = Kernel.lade(g, "/com/dan/render/wellenstudio/ws_feld.comp", 64, null, Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER, Kernel.Bindung.PUFFER);
        satz = k.satz(zustand, feld, gedaechtnis);
    }

    /** Beim nächsten Schritt alles neu (kein Schaum, Nässe nach dem Wasser). */
    public void neu() { anfang = true; }

    /** Ein Schritt um dt (Modellzeit seit dem letzten). */
    public void schritt(Ablauf a, double dt) {
        ByteBuffer p = memAlloc(64).order(ByteOrder.nativeOrder());
        try {
            p.putInt(0, nx).putInt(4, ny).putInt(8, n).putInt(12, fach);
            p.putFloat(16, (float) dt).putFloat(20, (float) dx).putFloat(24, (float) dy).putFloat(28, periodisch ? 1f : 0f);
            p.putFloat(32, (float) tauFrisch).putFloat(36, (float) tauAlt).putFloat(40, (float) tauNass).putFloat(44, (float) quelle);
            p.putFloat(48, anfang ? 1f : 0f).putFloat(52, (float) weissFaktor).putFloat(56, (float) walzeAb).putFloat(60, (float) walzeVoll);
            a.rechne("Studio, Feld", k, satz, p, Kernel.gruppen(n, 64), 1, 1, new Mittel[] {zustand, gedaechtnis}, new Mittel[] {feld, gedaechtnis});
        } finally {
            memFree(p);
        }
        fach = 1 - fach;
        anfang = false;
    }

    /**
     * Schaum und Brechen je Zelle für Prüfungen (seit WS5a): B = (frisch, alt, Nässe, Brechen) als 4 floats je Zelle, aus
     * dem Feld des letzten Schritts. Liest den ganzen Puffer (64 Byte je Zelle).
     */
    public float[] schaum() {
        ByteBuffer b = memAlloc((int) (64L * n)).order(ByteOrder.nativeOrder());
        try {
            feld.lies(b, 0);
            java.nio.FloatBuffer f = b.asFloatBuffer();
            float[] r = new float[4 * n];
            for (int c = 0; c < n; c++)
                for (int k = 0; k < 4; k++) r[4 * c + k] = f.get(16 * c + 4 + k);
            return r;
        } finally {
            memFree(b);
        }
    }

    @Override public void close() {
        k.close();
        feld.close();
        gedaechtnis.close();
    }
}
