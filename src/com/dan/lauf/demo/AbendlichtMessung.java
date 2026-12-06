package com.dan.lauf.demo;

import com.dan.core.gpu.Bildziel;
import com.dan.core.raum.Blick;
import com.dan.lauf.Wellenstudio;
import com.dan.render.air.Himmel;
import com.dan.render.frame.Filmkurve;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

/**
 * Messung des Lichts im Standbild (Wellenstudio WS4c1, WSF21 A): legt das HDR-Bild des letzten Standbilds als Rohdaten ab
 * (Szene in cd/m², ohne Vorbelichtung) und rechnet für die Farbfelder die Kette Szene → Belichtung → Kurve → Abzug, dazu
 * rückwärts: welche Farbe müsste die Szene im Feld haben, damit bei dieser Belichtung das Foto herauskommt.
 * <p>
 * Die Rohdaten ({@code <name>.f32}: RGB float32, little endian, Zeile für Zeile von oben; {@code <name>.txt}: Größe, Belichtung,
 * Blick, Sonne) wertet ein Skript außerhalb aus; sie gehören nicht ins Repository (Ordner {@code studio.roh}).
 */
public final class AbendlichtMessung {
    private AbendlichtMessung() { }

    /** Legt das HDR-Bild des letzten Standbilds ab (Szene in cd/m²) mit Blick, Belichtung und Sonne. */
    public static void ablegen(Wellenstudio st, Blick b, File ordner, String name) throws java.io.IOException {
        ordner.mkdirs();
        Bildziel z = st.rahmen.ziel();
        float[] px = z.hdr.lies();
        int w = z.breite, h = z.hoehe, n = px.length / (w * h);
        double vb = z.vorbelichtung;
        ByteBuffer bb = ByteBuffer.allocate(12 * w * h).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < w * h; i++) for (int c = 0; c < 3; c++) bb.putFloat((float) (px[n * i + c] / vb));
        java.nio.file.Files.write(new File(ordner, name + ".f32").toPath(), bb.array());
        double[] s = z.werte(Himmel.SONNE);
        String t = String.format(Locale.ROOT,
                "breite=%d%nhoehe=%d%nvorbelichtung=%.6e%nfaktor=%.6e%nev=%.4f%nblenden=%.3f%nsaettigung=%.3f%nkurve=%b%nsicht=%.1f%n"
                        + "ost=%.3f%nnord=%.3f%nauge=%.3f%nrichtung=%.4f%nneigung=%.4f%nbildwinkel=%.4f%nrollen=%.4f%n"
                        + "sonne=%.6f,%.6f,%.6f%nsonneHoehe=%.4f%nsonneAzimut=%.4f%nzeit=%.2f%n",
                w, h, vb, st.rahmen.belichtung.faktor(), st.rahmen.belichtung.ev(), st.rahmen.belichtung.blenden, st.rahmen.saettigung, st.rahmen.kurve,
                st.himmel.sichtKm, b.ost, b.nord, b.hoehe, b.richtung, b.neigung, b.bildwinkel, b.rollen, s[0], s[1], s[2], s[6], s[7], st.loeser.zeit);
        java.nio.file.Files.writeString(new File(ordner, name + ".txt").toPath(), t);
        System.out.printf(Locale.GERMANY, "  HDR abgelegt: %s (%d × %d, Sonne %.2f° hoch, Azimut %.2f°)%n", new File(ordner, name + ".f32"), w, h, s[6], s[7]);
    }

    /**
     * Blick für den Himmelsbogen: dasselbe Auge, zur Sonne gedreht (Azimut im Gitter aus ihrer Richtung in der Szene), Neigung
     * +12°, Bildwinkel 46° (von −11° bis +35°).
     */
    public static Blick bogen(Wellenstudio st, Blick b) {
        double[] s = st.rahmen.ziel().werte(Himmel.SONNE);
        Blick m = b.kopie();
        m.richtung = (Math.toDegrees(Math.atan2(s[0], -s[2])) + 360) % 360;
        m.neigung = 12;
        m.bildwinkel = 46;
        return m;
    }

    /**
     * Kette je Farbfeld: mittlere Szene (cd/m²) aus dem HDR-Bild, mal Belichtung; daraus linear, durch die Kurve, mit Abzug
     * (sRGB, Lab). Rückwärts: die Szene, die das Foto im Feld ergäbe (Kurve durch Iteration umgekehrt, Abzug umgekehrt).
     */
    public static double[][] kette(Wellenstudio st, BufferedImage foto, String[] namen, double[][] felder) {
        if (foto == null || namen == null) return null;
        double[][] erg = new double[felder.length][];                                // seit WS4g: je Feld {Y Szene, Y fürs Foto}
        Bildziel z = st.rahmen.ziel();
        float[] px = z.hdr.lies();
        int w = z.breite, h = z.hoehe, n = px.length / (w * h);
        double vb = z.vorbelichtung, f = st.rahmen.belichtung.faktor(), sa = st.rahmen.saettigung;
        double[] wb = st.rahmen.weiss;                                              // seit WS4d: Weißabgleich vor der Kurve
        Filmkurve k = new Filmkurve(st.rahmen.film);
        System.out.printf(Locale.GERMANY, "Kette Szene → Bild (Belichtung %.3e, Weißabgleich %.2f/%.2f/%.2f, Sättigung %.2f):%n", f, wb[0], wb[1], wb[2], sa);
        double lr = 0, lb = 0;
        int nw = 0;
        for (int q = 0; q < felder.length; q++) {
            double[] r = felder[q], m = new double[3];
            int x0 = (int) (r[0] * w), y0 = (int) (r[1] * h), x1 = (int) (r[2] * w), y1 = (int) (r[3] * h);
            long cnt = 0;
            for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) {
                int o = n * (y * w + x);
                double vf = st.rahmen.verlauf((y + 0.5) / h);                          // seit WS4h: durch den Verlaufsfilter
                for (int c = 0; c < 3; c++) m[c] += px[o + c] / vb * vf;
                cnt++;
            }
            for (int c = 0; c < 3; c++) m[c] /= Math.max(1, cnt);
            double[] e = {m[0] * f * wb[0], m[1] * f * wb[1], m[2] * f * wb[2]}, kv = k.anwenden(e[0], e[1], e[2]), ab = abzug(kv, sa);
            double[] fo = StudioBilder.mittel(foto, r), fl = new double[3];
            for (int c = 0; c < 3; c++) fl[c] = linear(fo[c] / 255);
            // rückwärts: Abzug umkehren, dann die Kurve (je Kanal multiplikativ, die Kurve steigt in jedem Kanal)
            double[] ziel = abzugZurueck(fl, sa), x = e.clone();
            for (int it = 0; it < 200; it++) {
                double[] y = k.anwenden(x[0], x[1], x[2]);
                for (int c = 0; c < 3; c++) x[c] *= Math.pow(Math.max(1e-6, ziel[c]) / Math.max(1e-6, y[c]), 0.7);
            }
            double[] y = k.anwenden(x[0], x[1], x[2]);
            double feh = Math.max(Math.abs(y[0] - ziel[0]), Math.max(Math.abs(y[1] - ziel[1]), Math.abs(y[2] - ziel[2])));
            System.out.printf(Locale.GERMANY, "  %-14s Szene %s cd/m² (Y %.0f, R/G %.2f, B/G %.2f)%n", namen[q], drei(m), y(m), m[0] / m[1], m[2] / m[1]);
            System.out.printf(Locale.GERMANY, "  %-14s   linear %s  Kurve %s  Abzug %s  Foto %s%n", "", lab(e), lab(kv), lab(ab), lab(fl));
            double[] sz = {x[0] / (f * wb[0]), x[1] / (f * wb[1]), x[2] / (f * wb[2])};
            System.out.printf(Locale.GERMANY, "  %-14s   fürs Foto bräuchte die Szene %s cd/m² (Y %.0f, R/G %.2f, B/G %.2f; Rest %.3f)%n", "",
                    drei(sz), y(sz), sz[0] / sz[1], sz[2] / sz[1], feh);
            erg[q] = new double[] {y(m), y(sz)};
            // seit WS4d (WSF24 A): Weißabgleich, mit dem diese Szene die Farbe des Fotos gäbe (Verhältnisse, Grün 1)
            double gr = (x[0] / x[1]) / (m[0] / m[1]), gb = (x[2] / x[1]) / (m[2] / m[1]);
            System.out.printf(Locale.GERMANY, "  %-14s   Weißabgleich fürs Foto: R ×%.2f, B ×%.2f%n", "", gr, gb);
            if (feh < 0.01 && gr > 0 && gb > 0) {
                lr += Math.log(gr);
                lb += Math.log(gb);
                nw++;
            }
        }
        if (nw > 0) System.out.printf(Locale.GERMANY, "  Weißabgleich fürs Foto im Mittel (Logarithmus, %d Felder): R ×%.2f, B ×%.2f%n", nw, Math.exp(lr / nw), Math.exp(lb / nw));
        return erg;
    }

    static double[] abzug(double[] c, double s) {
        double y = y(c);
        return new double[] {Math.max(0, y + s * (c[0] - y)), Math.max(0, y + s * (c[1] - y)), Math.max(0, y + s * (c[2] - y))};
    }

    static double[] abzugZurueck(double[] c, double s) {
        double y = y(c);
        return new double[] {Math.max(1e-6, y + (c[0] - y) / s), Math.max(1e-6, y + (c[1] - y) / s), Math.max(1e-6, y + (c[2] - y) / s)};
    }

    static double y(double[] c) { return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]; }

    static double linear(double v) { return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }

    static double srgb(double v) { v = Math.max(0, Math.min(1, v)); return v <= 0.0031308 ? 12.92 * v : 1.055 * Math.pow(v, 1 / 2.4) - 0.055; }

    static String drei(double[] m) { return String.format(Locale.GERMANY, "%.3g/%.3g/%.3g", m[0], m[1], m[2]); }

    /** Linear (Bildschirm) nach sRGB 0..255 und Lab, als Text. */
    static String lab(double[] lin) {
        double[] s = {255 * srgb(lin[0]), 255 * srgb(lin[1]), 255 * srgb(lin[2])}, l = StudioBilder.lab(s);
        return String.format(Locale.GERMANY, "%3.0f %3.0f %3.0f (L %.0f a %.0f b %.0f)", s[0], s[1], s[2], l[0], l[1], l[2]);
    }
}
