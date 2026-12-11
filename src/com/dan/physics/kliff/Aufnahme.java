package com.dan.physics.kliff;

import com.dan.physics.kliff.bruch.Fracture;
import com.dan.physics.kliff.bruch.Piece;
import com.dan.physics.kliff.bruch.Poly;
import com.dan.physics.kliff.bruch.Solid;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Aufzeichnung der fallenden Stücke (seit Sylt 2 U8a, F74, F78): je Stück einmal das Netz im Raum des Stücks (Dreiecke mit
 * Werkstoff: 0 Lehm, 1 Kaolinsand, 2 Flugsand) und seine Lage als Schlüsselbilder ({@link #TAKT} s: Zeit seit Beginn des
 * Stücks, Ort, Drehung als Quaternion), bis es zerfällt oder am Ende liegen bleibt (dann wird es Kegel). Die App spielt
 * ab, statt zu rechnen. Höchstens {@link #STUECKE_MAX} Stücke je Abbruch, die größten zuerst.
 */
public final class Aufnahme {
    /** Abstand der Schlüsselbilder (s) und größte Zahl der Stücke je Abbruch (F78). */
    public static final double TAKT = 0.1;
    public static final int STUECKE_MAX = 200;

    /** Werkstoff einer Zelle nach ihrem Mittelpunkt. */
    @FunctionalInterface public interface Werkstoff { int bei(double x, double y, double z); }

    /** Ein Stück: Netz (x, y, z je Ecke, je Dreieck drei), Werkstoff je Dreieck, Schlüsselbilder (t, px, py, pz, qx, qy, qz, qw). */
    public static final class Stueck {
        public final int id;
        public final float[] ecken;
        public final byte[] werkstoff;
        public final List<float[]> bilder = new ArrayList<>();
        public double volumen, ende = Double.NaN;
        public boolean zerfallen;

        Stueck(int id, float[] ecken, byte[] werkstoff, double volumen) {
            this.id = id;
            this.ecken = ecken;
            this.werkstoff = werkstoff;
            this.volumen = volumen;
        }
    }

    /** Ein Abbruch: Nummer des Stücks Kliff, Modellzeit des Beginns, die Stücke. */
    public static final class Abbruch {
        public final int nummer;
        public final double t;
        public final Map<Integer, Stueck> stuecke = new LinkedHashMap<>();
        public double dauer;

        Abbruch(int nummer, double t) { this.nummer = nummer; this.t = t; }
    }

    public final List<Abbruch> abbrueche = new ArrayList<>();
    private Abbruch jetzt;
    private Solid solid;
    private Werkstoff werkstoff;
    private double naechstes;

    void beginne(int nummer, double t, Solid s, Werkstoff w) {
        jetzt = new Abbruch(nummer, t);
        abbrueche.add(jetzt);
        solid = s;
        werkstoff = w;
        naechstes = 0;
    }

    void schritt(Fracture welt) {
        if (jetzt == null || welt.time() + 1e-9 < naechstes) return;
        naechstes = welt.time() + TAKT;
        List<Fracture.Pose> posen = welt.poses();
        for (Fracture.Pose p : posen) {
            Piece pc = p.piece();
            Stueck st = jetzt.stuecke.get(pc.id);
            if (st == null) {
                if (jetzt.stuecke.size() >= STUECKE_MAX) continue;
                st = netz(pc);
                jetzt.stuecke.put(pc.id, st);
            }
            double[] R = p.rotation(), t = p.position();
            double[] q = quaternion(R);
            st.bilder.add(new float[]{(float) welt.time(), (float) t[0], (float) t[1], (float) t[2], (float) q[0], (float) q[1], (float) q[2], (float) q[3]});
        }
    }

    void zerfall(double zeit, int id, double x, double y, double z, double vol) {
        if (jetzt == null) return;
        Stueck st = jetzt.stuecke.get(id);
        if (st != null && Double.isNaN(st.ende)) { st.ende = zeit; st.zerfallen = true; }
    }

    void ende(double zeit, List<Piece> liegen) {
        if (jetzt == null) return;
        jetzt.dauer = zeit;
        for (Stueck st : jetzt.stuecke.values()) if (Double.isNaN(st.ende)) st.ende = zeit;
        jetzt = null;
        solid = null;
    }

    private Stueck netz(Piece p) {
        List<float[]> tri = new ArrayList<>();
        List<Byte> mat = new ArrayList<>();
        for (int i = 0; i < p.cellCount(); i++) {
            int oc = p.originCell(i);
            byte m = 0;
            if (oc >= 0 && solid != null && oc < solid.cells()) {
                double[] c = solid.center(oc);
                m = (byte) werkstoff.bei(c[0], c[1], c[2]);
            }
            for (Poly.Face f : p.cell(i).faces) {
                int k = f.p.length / 3;
                for (int q = 1; q + 1 < k; q++) {
                    tri.add(new float[]{(float) f.p[0], (float) f.p[1], (float) f.p[2],
                            (float) f.p[q * 3], (float) f.p[q * 3 + 1], (float) f.p[q * 3 + 2],
                            (float) f.p[q * 3 + 3], (float) f.p[q * 3 + 4], (float) f.p[q * 3 + 5]});
                    mat.add(m);
                }
            }
        }
        float[] e = new float[tri.size() * 9];
        byte[] w = new byte[tri.size()];
        for (int i = 0; i < tri.size(); i++) { System.arraycopy(tri.get(i), 0, e, i * 9, 9); w[i] = mat.get(i); }
        return new Stueck(p.id, e, w, p.volume());
    }

    /** Quaternion (x, y, z, w) aus einer Drehmatrix (zeilenweise). */
    static double[] quaternion(double[] R) {
        double tr = R[0] + R[4] + R[8], x, y, z, w;
        if (tr > 0) {
            double s = Math.sqrt(tr + 1) * 2;
            w = 0.25 * s; x = (R[7] - R[5]) / s; y = (R[2] - R[6]) / s; z = (R[3] - R[1]) / s;
        } else if (R[0] > R[4] && R[0] > R[8]) {
            double s = Math.sqrt(1 + R[0] - R[4] - R[8]) * 2;
            w = (R[7] - R[5]) / s; x = 0.25 * s; y = (R[1] + R[3]) / s; z = (R[2] + R[6]) / s;
        } else if (R[4] > R[8]) {
            double s = Math.sqrt(1 + R[4] - R[0] - R[8]) * 2;
            w = (R[2] - R[6]) / s; x = (R[1] + R[3]) / s; y = 0.25 * s; z = (R[5] + R[7]) / s;
        } else {
            double s = Math.sqrt(1 + R[8] - R[0] - R[4]) * 2;
            w = (R[3] - R[1]) / s; x = (R[2] + R[6]) / s; y = (R[5] + R[7]) / s; z = 0.25 * s;
        }
        double n = Math.sqrt(x * x + y * y + z * z + w * w);
        return new double[]{x / n, y / n, z / n, w / n};
    }

    /** Zahl aller Schlüsselbilder (für den Bericht). */
    public int bilder() {
        int n = 0;
        for (Abbruch a : abbrueche) for (Stueck s : a.stuecke.values()) n += s.bilder.size();
        return n;
    }

    /** Schreibt einen Abbruch: Nummer, t, Dauer, Zahl der Stücke; je Stück id, Volumen, Ende, zerfallen, Netz, Bilder. */
    public static void schreibe(DataOutputStream o, Abbruch a) throws IOException {
        o.writeInt(a.nummer);
        o.writeDouble(a.t);
        o.writeDouble(a.dauer);
        o.writeInt(a.stuecke.size());
        for (Stueck s : a.stuecke.values()) {
            o.writeInt(s.id);
            o.writeFloat((float) s.volumen);
            o.writeFloat((float) s.ende);
            o.writeBoolean(s.zerfallen);
            o.writeInt(s.werkstoff.length);
            for (float v : s.ecken) o.writeFloat(v);
            o.write(s.werkstoff);
            o.writeInt(s.bilder.size());
            for (float[] b : s.bilder) for (float v : b) o.writeFloat(v);
        }
    }
}
