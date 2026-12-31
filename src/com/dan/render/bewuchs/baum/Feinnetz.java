package com.dan.render.bewuchs.baum;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Feine Netze der Gehölze (seit Amrum H1): Stamm und Äste als Röhren mit Rinde, das Laub als Zweige aus {@link Zweigbild}
 * statt als Ballen. Drei Stufen aus demselben Gerüst ({@link TreeGenerator}):
 * <ul>
 * <li>0 nah: je Zweigstelle zwei gekreuzte Zweige von rund einem halben Meter, Äste bis zur zweiten Ordnung, dürre Äste unten am Stamm,</li>
 * <li>1 mittel: ganze Äste von 1,25 m, dazu Stamm und Hauptäste,</li>
 * <li>2 weit: weniger und größere Äste, der Stamm.</li>
 * </ul>
 * Darüber zeichnet das Bildmodul gebackene Ansichten ({@link Fernbild}).
 * <p>
 * Ein Netz gilt für eine {@link Klasse}: eine Art in einer Größe, wie sie im Gebiet vorkommt. So wird ein Zweig beim Anpassen
 * an die gemessene Höhe und Krone höchstens um ein Viertel größer oder kleiner; bisher wurde ein Netz von 6 bis 16 m
 * auf 2,5 bis 28 m gestreckt und das Laub mit ihm.
 * <p>
 * Je Scheitel {@link #WORTE} Worte: Ankerpunkt auf dem Gerüst (m) und Biegung; Versatz vom Anker (m) und Phase; Normale mit Teil
 * (snorm8, w 1 Laub, 0 Holz), Farbe und Himmelsanteil (unorm8, Farbe als Wurzel), u v (half), Schicht des Bilds. Beim Strecken
 * wandert nur der Anker, Zweige und Stammdicke bleiben in Form.
 */
public final class Feinnetz {
    public static final int WORTE = 12, STUFEN = 3;

    /** Eine Art in einer Größe: Höhe und Halbmesser der Krone (m), Startwert. */
    public static final class Klasse {
        public final Species art;
        public final float hoehe, radius;
        public final int zweig, rinde;
        final long seed;
        public TreeModel gerippe;
        /** Halbmesser der Krone, wie das Laub ihn zeigt (90 % der Zweige), und größter Abstand vom Stamm, Fuß der Krone (m). */
        public float kronenRadius, weite, kronenFuss;
        List<Stelle> stellen;
        Dichte dichte;

        public Klasse(Species art, float hoehe, float radius, int zweig, int rinde, long seed) {
            this.art = passe(art, hoehe);
            this.hoehe = hoehe;
            this.radius = radius;
            this.zweig = zweig;
            this.rinde = rinde;
            this.seed = seed;
            wachse();
        }

        /** Wächst, bis der Halbmesser der Krone stimmt. */
        private void wachse() {
            for (int i = 0; i < 5; i++) {
                gerippe = TreeGenerator.grow(art, seed, 1f);
                stellen = stellen(this);
                float[] r = new float[stellen.size()];
                for (int k = 0; k < r.length; k++) r[k] = (float) Math.hypot(stellen.get(k).x, stellen.get(k).z);
                java.util.Arrays.sort(r);
                kronenRadius = r.length == 0 ? gerippe.crownRadius : r[(int) (0.9f * (r.length - 1))] + 0.2f;
                float f = radius / Math.max(0.1f, kronenRadius);
                if (Math.abs(f - 1) < 0.04f || i == 4) break;
                art.lengthRatio[1] *= Math.max(0.5f, Math.min(2, f));
            }
            weite = gerippe.crownRadius + 0.6f;
            kronenFuss = gerippe.height;
            List<Float> ys = new ArrayList<>();
            for (Stelle s : stellen) ys.add(s.y);
            ys.sort(null);
            if (!ys.isEmpty()) kronenFuss = ys.get((int) (0.04f * (ys.size() - 1)));
            dichte = new Dichte(this);
        }
    }

    /** Wuchs der Art für eine Höhe: große Nadelbäume im Bestand sind unten astfrei, kleine bis zum Boden beastet [G]. */
    private static Species passe(Species s0, float h) {
        Species s = s0.copy(s0.name, s0.latin);
        s.heightMin = s.heightMax = h;
        if (!s.conifer) {
            if (h > 5) s.crownBase = Math.max(0.12f, s.crownBase * 0.75f);
            else s.crownBase = Math.min(s.crownBase, 0.10f);           // Büsche sind bis unten belaubt
            s.angleUnten = Math.min(74, s.angle[1] + 18);
            // mehr und unregelmäßigere Äste als für die Ballen, sonst liegt das Laub in Stockwerken
            s.count[1] *= 1.45f;
            s.count[2] += 2;
            s.angleVar[1] += 8;
            s.tropism[1] += 0.03f;
            return s;
        }
        boolean kiefer = s.crown != Species.Crown.CONICAL;
        float cb = kiefer ? h < 5 ? 0.10f : h < 10 ? 0.28f : 0.44f : h < 5 ? 0.05f : h < 10 ? 0.12f : 0.26f;
        s.crownBase = cb;
        float krone = h * (1 - cb);
        s.whorl = kiefer ? 4 : 5;
        s.count = new float[] {0, Math.max(5 * s.whorl, Math.min(kiefer ? 60 : 105, s.whorl * krone / (kiefer ? 0.52f : 0.42f))), h < 5 ? 6 : 9};
        if (kiefer) {
            s.crown = h < 6 ? Species.Crown.ROUND : Species.Crown.OVOID;
            s.angle = new float[] {0, 48, 46};
            s.angleUnten = 86;
            s.tropism = new float[] {0, 0.05f, 0.14f};
            s.lengthRatio = new float[] {0, 0.27f, 0.42f};
            s.bark = new float[] {0.082f, 0.062f, 0.049f};
            s.barkTop = new float[] {0.215f, 0.118f, 0.066f};       // Spiegelrinde, an der Küste blasser als im Binnenland [G]
            s.barkTopFrom = 0.42f;
        } else {
            s.angle = new float[] {0, 58, 52};
            s.angleUnten = 94;
            s.tropism = new float[] {0, 0.015f, -0.10f};
            s.lengthRatio = new float[] {0, 0.21f, 0.36f};
            s.bark = new float[] {0.100f, 0.076f, 0.064f};
        }
        return s;
    }

    /** Eine Stelle für einen Zweig: Lage, Richtung, Fläche nach oben, Ast, Abstand von der Achse im Verhältnis zur Reichweite, Zufall. */
    static final class Stelle {
        float x, y, z, dx, dy, dz, aussen, ton, drop, phase, mass = 1;
        int ast, ordnung;
    }

    /** Alle Stellen für Zweige am Gerüst. */
    private static List<Stelle> stellen(Klasse k) {
        List<Stelle> l = new ArrayList<>();
        TreeModel m = k.gerippe;
        Species sp = k.art;
        Random r = new Random(k.seed * 77 + 5);
        boolean kiefer = k.zweig == Zweigbild.KIEFER, fichte = k.zweig == Zweigbild.FICHTE;
        float[] q = new float[7];
        int letzte = sp.levels;
        for (TreeModel.Branch b : m.branches) {
            if (b.level == 0) {
                // Wipfel
                for (int i = 0; i < (sp.conifer ? 7 : 3); i++) stelle(l, b, 1 - 0.012f * i * (sp.conifer ? 1.6f : 1), 0.35f + 0.09f * i, r, q, sp, kiefer, fichte, 1);
                continue;
            }
            if (b.level == 1 && !sp.conifer && letzte > 1 && b.length > 0.8f) { stelle(l, b, 0.98f, 0, r, q, sp, kiefer, fichte, 1); continue; }
            float von = b.level == 1 ? kiefer ? 0.45f : fichte ? 0.18f : 0.5f : kiefer ? 0.30f : fichte ? 0.08f : 0.25f;
            float schritt = (kiefer ? 0.19f : fichte ? 0.19f : 0.20f) * Math.min(1, 0.35f + 0.075f * k.hoehe);
            int n = Math.max(1, Math.round(b.length * (1 - von) / schritt));
            for (int i = 0; i < n; i++) {
                float s = von + (1 - von) * (i + 0.35f + 0.6f * r.nextFloat()) / n;
                stelle(l, b, Math.min(1, s), i == n - 1 ? 0.1f : 0.75f, r, q, sp, kiefer, fichte, 0);
            }
        }
        return l;
    }

    /** seit = Abgang zur Seite (0 in Richtung des Asts, 1 quer). */
    private static void stelle(List<Stelle> l, TreeModel.Branch b, float s, float seit, Random r, float[] q, Species sp, boolean kiefer, boolean fichte, int wipfel) {
        b.at(s, q);
        Stelle t = new Stelle();
        t.x = q[0]; t.y = q[1]; t.z = q[2];
        t.ast = b.id;
        t.ordnung = b.level;
        float tx = q[4], ty = q[5], tz = q[6];
        // quer: für die Fichte in der Ebene des Asts, sonst rundum, bei der Kiefer mehr nach oben
        float ax, ay, az;
        if (fichte && wipfel == 0) {
            float k = r.nextBoolean() ? 1 : -1;
            ax = -tz * k; ay = 0.15f * (float) r.nextGaussian(); az = tx * k;
        } else {
            double p = r.nextDouble() * 2 * Math.PI;
            ax = (float) Math.cos(p); az = (float) Math.sin(p); ay = (float) r.nextGaussian() * (sp.conifer ? 0.35f : 0.75f) + (kiefer ? 0.55f : 0.30f);
        }
        float dx = tx * (1 - 0.45f * seit) + ax * seit * 0.9f, dy = ty * (1 - 0.45f * seit) + ay * seit * 0.9f, dz = tz * (1 - 0.45f * seit) + az * seit * 0.9f;
        if (kiefer) dy += 0.28f;                      // Triebe der Kiefer richten sich auf
        if (fichte && wipfel == 0) dy -= 0.10f;       // Zweige der Fichte hängen
        float n = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + 1e-6f;
        t.dx = dx / n; t.dy = dy / n; t.dz = dz / n;
        t.ton = r.nextFloat(); t.drop = r.nextFloat(); t.phase = r.nextFloat();
        t.aussen = b.level == 0 ? 1 : s;
        l.add(t);
    }

    /** Laub je Raumwürfel: wie viel Himmel eine Stelle in der Krone sieht. */
    static final class Dichte {
        final float x0, y0, z0, c;
        final int nx, ny, nz;
        final float[] d;
        static final float[][] RICHTUNGEN = richtungen();

        Dichte(Klasse k) {
            float R = k.weite + 0.5f;
            c = Math.max(0.2f, R / 9);
            x0 = z0 = -R;
            nx = nz = (int) Math.ceil(2 * R / c);
            y0 = 0;
            ny = (int) Math.ceil((k.gerippe.height + 1) / c) + 1;
            d = new float[nx * ny * nz];
            float K = Zweigbild.KANTE * mass(k);
            float flaeche = 2 * K * K * 0.24f;          // zwei gekreuzte Zweige, ein Viertel gedeckt
            for (Stelle s : k.stellen) {
                int i = (int) ((s.x + 0.25f * s.dx - x0) / c), j = (int) ((s.y + 0.25f * s.dy - y0) / c), l = (int) ((s.z + 0.25f * s.dz - z0) / c);
                if (i >= 0 && j >= 0 && l >= 0 && i < nx && j < ny && l < nz) d[(l * ny + j) * nx + i] += flaeche / (c * c * c);
            }
        }

        private static float[][] richtungen() {
            float[][] r = new float[16][];
            for (int i = 0; i < 16; i++) {
                double y = 1 - (i + 0.5) / 16 * 1.35, h = Math.sqrt(Math.max(0, 1 - y * y)), a = i * 2.39996;
                r[i] = new float[] {(float) (h * Math.cos(a)), (float) y, (float) (h * Math.sin(a))};
            }
            return r;
        }

        /** Anteil des Lichts aus dem Halbraum, der bis (x, y, z) kommt. */
        float licht(float x, float y, float z) {
            float s = 0, g = 0;
            for (float[] r : RICHTUNGEN) {
                float w = 0.35f + 0.65f * Math.max(0, r[1]), t = 0;
                for (int k = 1; k <= 14; k++) {
                    float a = k * c * 0.9f;
                    int i = (int) Math.floor((x + r[0] * a - x0) / c), j = (int) Math.floor((y + r[1] * a - y0) / c), l = (int) Math.floor((z + r[2] * a - z0) / c);
                    if (i < 0 || j < 0 || l < 0 || i >= nx || j >= ny || l >= nz) break;
                    t += d[(l * ny + j) * nx + i];
                }
                s += w * (float) Math.exp(-0.42f * t * c * 0.9f);
                g += w;
            }
            return s / g;
        }
    }

    /** Größe eines Zweigs im Verhältnis zur Kachel: Büsche haben kleinere, große Bäume etwas größere [G]. */
    static float mass(Klasse k) { return Math.max(0.60f, Math.min(0.95f, 0.52f + 0.035f * k.hoehe)); }

    // ------------------------------------------------------------ Bauen

    private final Klasse k;
    private final Season jahr;
    private int[] w = new int[1 << 16];
    private int n;
    private final Random r;
    private final float H, mx, my;
    /** Zahl der Dreiecke im Laub und im Holz. */
    public int laub, holz;

    private Feinnetz(Klasse k, Season jahr, int stufe) {
        this.k = k;
        this.jahr = jahr;
        r = new Random(k.seed * 31 + stufe);
        H = k.gerippe.height;
        mx = k.kronenRadius;
        my = 0.5f * (H - k.kronenFuss);
    }

    /** Die Scheitel der Klasse k in der Stufe (0 bis 2) am Tag im Jahr. */
    public static int[] baue(Klasse k, int stufe, int tag) { return neu(k, stufe, tag).fertig(); }

    static Feinnetz neu(Klasse k, int stufe, int tag) {
        Feinnetz f = new Feinnetz(k, Season.of(k.art, tag, 0), stufe);
        f.holz(stufe);
        f.laub(stufe);
        return f;
    }

    int[] fertig() { return java.util.Arrays.copyOf(w, n); }

    private static int byteS(float v) { return Math.round(127 * Math.max(-1, Math.min(1, v))) & 0xFF; }
    private static int byteU(float v) { return Math.round(255 * Math.max(0, Math.min(1, v))) & 0xFF; }

    private void scheitel(float ax, float ay, float az, float ox, float oy, float oz, float nx, float ny, float nz, boolean laub, float[] c, float himmel, float phase, float u, float v, int schicht) {
        if (n + WORTE > w.length) w = java.util.Arrays.copyOf(w, w.length * 2);
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz) + 1e-9f, b = Math.max(0, Math.min(1, ay / H));
        w[n++] = Float.floatToRawIntBits(ax); w[n++] = Float.floatToRawIntBits(ay); w[n++] = Float.floatToRawIntBits(az); w[n++] = Float.floatToRawIntBits((float) Math.pow(b, 1.5));
        w[n++] = Float.floatToRawIntBits(ox); w[n++] = Float.floatToRawIntBits(oy); w[n++] = Float.floatToRawIntBits(oz); w[n++] = Float.floatToRawIntBits(phase);
        w[n++] = byteS(nx / l) | byteS(ny / l) << 8 | byteS(nz / l) << 16 | (laub ? 127 : 0) << 24;
        w[n++] = byteU((float) Math.sqrt(Math.max(0, c[0]))) | byteU((float) Math.sqrt(Math.max(0, c[1]))) << 8 | byteU((float) Math.sqrt(Math.max(0, c[2]))) << 16 | byteU(himmel) << 24;
        w[n++] = (Float.floatToFloat16(u) & 0xFFFF) | (Float.floatToFloat16(v) & 0xFFFF) << 16;
        w[n++] = schicht;
    }

    // ---- Holz

    private void holz(int stufe) {
        TreeModel m = k.gerippe;
        int[] seiten = stufe == 0 ? new int[] {12, 5, 3, 3} : stufe == 1 ? new int[] {8, 3, 0, 0} : new int[] {5, 0, 0, 0};
        boolean kahl = !jahr.evergreen && jahr.drop > 0.5f;            // im Winter tragen die Äste das Bild
        if (stufe == 1 && !k.art.conifer) seiten[2] = 3;
        if (stufe == 2 && kahl) seiten[1] = 3;
        for (TreeModel.Branch b : m.branches) {
            int s = seiten[Math.min(3, b.level)];
            if (s == 0 || b.level > 0 && stufe == 1 && b.rel < 0.25f) continue;
            if (b.level >= 2 && b.length < 0.5f) continue;
            // Zweige und Äste mit weniger Gliedern als das Gerüst
            int[] nr = b.level == 0 ? stufe == 2 ? weniger(b.nodes(), 6) : weniger(b.nodes(), 99) : weniger(b.nodes(), b.level == 1 && stufe == 0 ? 4 : 3);
            float[] x = new float[nr.length], y = new float[nr.length], z = new float[nr.length], rr = new float[nr.length], ha = new float[nr.length];
            for (int i = 0; i < nr.length; i++) {
                x[i] = b.x[nr[i]]; y[i] = b.y[nr[i]]; z[i] = b.z[nr[i]]; rr[i] = b.r[nr[i]];
                ha[i] = 0.25f + 0.75f * k.dichte.licht(x[i], y[i], z[i]);
            }
            roehre(x, y, z, rr, ha, s, k.rinde, b.level == 0 ? 1 : 0.85f, b.phase);
        }
        if (k.art.conifer && k.hoehe > 7 && stufe < 2) duerre(stufe);
    }

    /** Höchstens m von n Knoten, die Enden immer. */
    private static int[] weniger(int n, int m) {
        int a = Math.min(n, m);
        int[] o = new int[a];
        for (int i = 0; i < a; i++) o[i] = Math.round(i * (n - 1f) / (a - 1));
        return o;
    }

    /** Dürre Äste unterhalb der Krone, wie sie in dichten Kiefernbeständen stehen bleiben. */
    private void duerre(int stufe) {
        TreeModel.Branch t = k.gerippe.branches.get(0);
        float unten = 0.10f * H, oben = Math.max(unten + 0.5f, k.kronenFuss + 0.06f * H);
        int zahl = Math.round((oben - unten) * (stufe == 0 ? 3.2f : 1.2f));
        float[] q = new float[7];
        for (int i = 0; i < zahl; i++) {
            float y = unten + (oben - unten) * (i + r.nextFloat()) / zahl, h = (y - unten) / (oben - unten);
            t.at(y / t.length, q);
            double a = r.nextDouble() * 2 * Math.PI;
            float len = (0.25f + 0.32f * k.radius * h) * (0.5f + 0.8f * r.nextFloat()), dx = (float) Math.cos(a), dz = (float) Math.sin(a), dy = 0.12f - 0.3f * r.nextFloat();
            int g = 4;
            float[] x = new float[g], yy = new float[g], z = new float[g], rr = new float[g], ha = new float[g];
            for (int j = 0; j < g; j++) {
                float s = j / (float) (g - 1);
                x[j] = q[0] + dx * len * s; yy[j] = q[1] + (dy - 0.12f * s) * len * s; z[j] = q[2] + dz * len * s;
                rr[j] = (0.005f + 0.006f * Math.min(1, len)) * (1 - 0.6f * s);
                ha[j] = 0.25f + 0.75f * k.dichte.licht(x[j], yy[j], z[j]);
            }
            roehre(x, yy, z, rr, ha, 3, Zweigbild.RINDE_RISSE, 1.15f, 0);
            if (len > 0.45f && r.nextFloat() < 0.75f)
                karte(x[1], yy[1], z[1], dx, dy - 0.2f, dz, Zweigbild.KANTE * (0.9f + 0.9f * r.nextFloat() * Math.min(1.3f, len)), Zweigbild.KAHL, 1, new float[] {0.13f, 0.12f, 0.10f}, r.nextFloat(), false, 1);
        }
    }

    private void roehre(float[] x, float[] y, float[] z, float[] rad, float[] himmel, int s, int schicht, float hell, float phase) {
        int kn = x.length;
        float umfang = 2 * (float) Math.PI * rad[0], mal = Math.max(1, Math.round(umfang / Zweigbild.RINDE_KANTE)), laengs = mal / umfang;
        float ux = 1, uy = 0, uz = 0, v = phase;
        float[][] ring = null;
        for (int i = 0; i < kn; i++) {
            int a = Math.max(0, i - 1), b = Math.min(kn - 1, i + 1);
            float tx = x[b] - x[a], ty = y[b] - y[a], tz = z[b] - z[a], tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz) + 1e-9f;
            tx /= tl; ty /= tl; tz /= tl;
            float d = ux * tx + uy * ty + uz * tz;
            ux -= d * tx; uy -= d * ty; uz -= d * tz;
            float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
            if (ul < 1e-3f) { ux = -tz; uy = 0; uz = tx; ul = (float) Math.hypot(ux, uz); if (ul < 1e-3f) { ux = 0; uz = 1; ul = 1; } }
            ux /= ul; uy /= ul; uz /= ul;
            float vx = ty * uz - tz * uy, vy = tz * ux - tx * uz, vz = tx * uy - ty * ux;
            if (i > 0) v += (float) Math.sqrt(sq(x[i] - x[i - 1]) + sq(y[i] - y[i - 1]) + sq(z[i] - z[i - 1])) * laengs;
            float[][] neu = new float[s + 1][];
            for (int j = 0; j <= s; j++) {
                double an = 2 * Math.PI * j / s;
                float cs = (float) Math.cos(an), sn = (float) Math.sin(an), nx = ux * cs + vx * sn, ny = uy * cs + vy * sn, nz = uz * cs + vz * sn;
                float beule = s >= 8 ? 1 + 0.16f * (Noise2.value(2.1f * cs + 7 + phase * 3, y[i] * 0.9f + 1.7f * sn) - 0.5f) + (y[i] < 0.5f ? 0.12f * (float) Math.sin(an * 5 + phase * 9) * (1 - y[i] * 2) : 0) : 1;
                float rr = rad[i] * beule;
                float[] c = rinde(x[i] + nx * rr, y[i], z[i] + nz * rr, nx, nz, hell);
                neu[j] = new float[] {x[i], y[i], z[i], nx * rr, ny * rr, nz * rr, nx, ny, nz, c[0], c[1], c[2], himmel[i], mal * j / s, v};
            }
            if (ring != null)
                for (int j = 0; j < s; j++) {
                    holzEcke(ring[j], schicht); holzEcke(neu[j + 1], schicht); holzEcke(ring[j + 1], schicht);
                    holzEcke(ring[j], schicht); holzEcke(neu[j], schicht); holzEcke(neu[j + 1], schicht);
                    holz += 2;
                }
            ring = neu;
        }
    }

    private void holzEcke(float[] e, int schicht) {
        scheitel(e[0], e[1], e[2], e[3], e[4], e[5], e[6], e[7], e[8], false, new float[] {e[9], e[10], e[11]}, e[12], 0, e[13], e[14], schicht);
    }

    private static float sq(float v) { return v * v; }

    /** Farbe der Rinde: oben Spiegelrinde (Kiefer), am Fuß und auf der Wetterseite Algen und Flechten. */
    private float[] rinde(float x, float y, float z, float nx, float nz, float hell) {
        Species sp = k.art;
        float f = Noise2.value(x * 2.7f + 11, y * 1.3f + z * 2.1f), g = hell * (0.85f + 0.3f * f);
        float[] c = {sp.bark[0] * g, sp.bark[1] * g, sp.bark[2] * g};
        if (sp.barkTop != null) {
            float u = Math.max(0, Math.min(1, (y - sp.barkTopFrom * H) / (0.22f * H) + (f - 0.5f) * 0.7f));
            for (int i = 0; i < 3; i++) c[i] += (sp.barkTop[i] * g - c[i]) * u;
        }
        float wetter = 0.5f + 0.5f * (nx * (float) Math.sin(Math.toRadians(250)) - nz * (float) Math.cos(Math.toRadians(250)));
        float a = Math.max(0, Math.min(0.75f, (0.55f * wetter + 0.35f * (float) Math.exp(-y / 0.7f)) * (0.35f + sp.lichen) * (0.5f + 1.2f * f)));
        float[] alge = {0.095f, 0.115f, 0.060f};
        for (int i = 0; i < 3; i++) c[i] += (alge[i] - c[i]) * a;
        return c;
    }

    // ---- Laub

    private void laub(int stufe) {
        boolean winter = !jahr.evergreen;
        float da = jahr.foliage;
        List<Stelle> l = k.stellen;
        float M = mass(k);
        int ziel = stufe == 0 ? 3300 : stufe == 1 ? 600 : 240;
        // große Kronen brauchen mehr, Büsche weniger: nach der Fläche der Hülle
        float flaeche = 4 * (float) Math.PI * (float) Math.pow((Math.pow(mx * mx, 1.6) + 2 * Math.pow(mx * my, 1.6)) / 3, 1 / 1.6);
        ziel = (int) Math.max(stufe == 0 ? 160 : stufe == 1 ? 40 : 22, Math.min(ziel, flaeche * (stufe == 0 ? 25f : stufe == 1 ? 4.6f : 1.8f)));
        if (stufe == 0) {
            float p = Math.min(1, ziel / (float) l.size()), mal = M * Math.min(1.35f, (float) Math.sqrt(Math.max(1, ziel / (float) l.size())));
            for (Stelle s : l) {
                float zf = r.nextFloat(), gr = Zweigbild.KANTE * mal * (0.85f + 0.35f * r.nextFloat());
                int schicht = k.zweig + (k.art.conifer && r.nextBoolean() ? 1 : 0);
                if (zf >= p) continue;
                if (winter && (jahr.drop > 0.25f || da <= 0.02f) && r.nextFloat() < 0.34f)
                    karte(s.x, s.y, s.z, s.dx, s.dy, s.dz, gr * 1.2f, Zweigbild.KAHL, 1, k.art.bark, s.phase, false, 2);
                if (winter && (da <= 0.02f || s.drop < jahr.drop)) continue;
                karte(s.x, s.y, s.z, s.dx, s.dy, s.dz, gr * (winter ? 0.5f + 0.5f * da : 1), schicht, 0, farbe(s.ton), s.phase, true, 2);
            }
            return;
        }
        // Äste: so gewählt, dass sie die Krone gleichmäßig füllen (die Stelle mit dem größten Abstand zu den schon gewählten, unter einigen zufälligen)
        float gr0 = Zweigbild.KANTE_AST * Math.max(0.5f, Math.min(1.5f, M * (stufe == 1 ? 0.72f : 1.08f))) * Math.min(1.25f, Math.max(0.55f, mx / 2.6f));
        List<Stelle> wahl = new ArrayList<>();
        Random q = new Random(k.seed + 13 * stufe);
        for (int i = 0; i < ziel && !l.isEmpty(); i++) {
            Stelle best = null;
            float bd = -1;
            for (int c = 0; c < 9; c++) {
                Stelle s = l.get(q.nextInt(l.size()));
                float d = 1e9f;
                for (Stelle o : wahl) d = Math.min(d, sq(s.x - o.x) + 1.4f * sq(s.y - o.y) + sq(s.z - o.z));
                if (d > bd) { bd = d; best = s; }
            }
            wahl.add(best);
        }
        for (Stelle s : wahl) {
            float gr = gr0 * (0.8f + 0.4f * q.nextFloat());
            // der Ast beginnt weiter innen: seine Spitze liegt dort, wo die Zweige der nahen Stufe enden
            float ein = 0.45f * gr, hl = (float) Math.hypot(s.x, s.z) + 1e-3f, ex = s.x / hl, ez = s.z / hl;
            float dx = 0.5f * s.dx + 0.6f * ex, dy = 0.5f * s.dy + (k.zweig == Zweigbild.FICHTE ? 0.0f : 0.25f), dz = 0.5f * s.dz + 0.6f * ez;
            if (hl < 0.25f * mx) { dx = 0.4f * s.dx; dy = 1; dz = 0.4f * s.dz; }
            float nn = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= nn; dy /= nn; dz /= nn;
            int schicht = Zweigbild.AST + k.zweig + (k.art.conifer && q.nextBoolean() ? 1 : 0);
            if (winter && (jahr.drop > 0.25f || da <= 0.02f) && q.nextFloat() < 0.5f)
                karte(s.x - dx * ein, s.y - dy * ein, s.z - dz * ein, dx, dy, dz, gr, Zweigbild.KAHL, 1, k.art.bark, s.phase, false, stufe == 1 ? 2 : 1);
            if (winter && (da <= 0.02f || s.drop < jahr.drop)) continue;
            karte(s.x - dx * ein, s.y - dy * ein, s.z - dz * ein, dx, dy, dz, gr * (winter ? 0.6f + 0.4f * da : 1), schicht, 0, farbe(s.ton), s.phase, true, stufe == 1 ? 2 : 1);
        }
    }

    private float[] farbe(float ton) {
        float[] c = new float[3];
        jahr.leafColor(k.art, ton, c);
        float f = 0.86f + 0.28f * ton;
        c[0] *= f * (0.96f + 0.10f * ton);
        c[1] *= f;
        c[2] *= f;
        if (!jahr.evergreen) {
            // die Farben der Laubarten stammen von geschlossenen Ballen; einzelne Blätter an der Küste sind matter und dunkler [G]
            float g = 0.30f * c[0] + 0.59f * c[1] + 0.11f * c[2], m = 0.26f * (1 - jahr.autumn);
            for (int i = 0; i < 3; i++) c[i] = (c[i] + (g - c[i]) * m) * 0.82f;
        }
        return c;
    }

    /**
     * Ein Zweig als Karte: Ansatz (x, y, z), Richtung d, Kante gr; je Fläche zwei Hälften mit einem Knick längs (die Ränder
     * hängen), flaechen 2: eine zweite quer dazu. Die Normale zeigt aus der Krone heraus, damit die Krone als Ganzes Licht und
     * Schatten hat und nicht jede Karte für sich.
     */
    private void karte(float x, float y, float z, float dx, float dy, float dz, float gr, int schicht, int art, float[] c, float phase, boolean laubTeil, int flaechen) {
        float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + 1e-9f;
        dx /= dl; dy /= dl; dz /= dl;
        // quer: möglichst waagerecht, um die Achse gerollt
        float qx = -dz, qy = 0, qz = dx, ql = (float) Math.hypot(qx, qz);
        if (ql < 1e-3f) { qx = 1; qz = 0; ql = 1; }
        qx /= ql; qz /= ql;
        float ox = dy * qz - dz * qy, oy = dz * qx - dx * qz, oz = dx * qy - dy * qx;       // Normale der Karte
        if (oy < 0) { ox = -ox; oy = -oy; oz = -oz; }
        double roll = (r.nextDouble() - 0.5) * (k.zweig == Zweigbild.FICHTE ? 1.1 : 2.6);
        // Mitte der Karte und Richtung aus der Krone
        float gx = x + dx * gr * 0.5f, gy = y + dy * gr * 0.5f, gz = z + dz * gr * 0.5f;
        float ex = gx / mx, ey = (gy - k.kronenFuss - 0.85f * my) / Math.max(0.3f, my), ez = gz / mx, el = (float) Math.sqrt(ex * ex + ey * ey + ez * ez) + 1e-3f;
        float ha0 = k.dichte.licht(x + dx * gr * 0.2f, y + dy * gr * 0.2f, z + dz * gr * 0.2f), ha1 = k.dichte.licht(x + dx * gr * 0.85f, y + dy * gr * 0.85f, z + dz * gr * 0.85f);
        float zx = 0.35f * (float) r.nextGaussian(), zy = 0.25f * (float) r.nextGaussian(), zz = 0.35f * (float) r.nextGaussian();
        for (int f = 0; f < flaechen; f++) {
            double a = roll + f * Math.PI / 2;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float wx = qx * ca + ox * sa, wy = qy * ca + oy * sa, wz = qz * ca + oz * sa, mxx = -qx * sa + ox * ca, myy = -qy * sa + oy * ca, mzz = -qz * sa + oz * ca;
            float knick = laubTeil ? 0.20f * gr : 0.05f * gr, um = r.nextBoolean() ? 1 : -1;
            float nx = 0.85f * ex / el + 0.22f * mxx + zx, ny = 0.85f * ey / el + 0.35f + 0.22f * myy + zy, nz = 0.85f * ez / el + 0.22f * mzz + zz;
            if (f == 1) {
                // die Fläche quer dazu ist eben: ein Viereck
                float[][] e = new float[4][];
                for (int j = 0; j < 4; j++) {
                    float q = j == 0 || j == 3 ? -0.5f : 0.5f, t = j >= 2 ? 1 : 0;
                    e[j] = new float[] {dx * gr * t + wx * gr * q, dy * gr * t + wy * gr * q - 0.05f * gr * t, dz * gr * t + wz * gr * q, 0.5f + um * q, 1 - t, (t > 0.5f ? ha1 : ha0) * (laubTeil ? 1 : 0.9f), q};
                }
                for (int j : new int[] {0, 1, 2, 0, 2, 3})
                    scheitel(x, y, z, e[j][0], e[j][1], e[j][2], nx + 0.35f * wx * e[j][6] * 2, ny, nz + 0.35f * wz * e[j][6] * 2, true, c, e[j][5], phase, e[j][3], e[j][4], schicht);
                laub += 2;
                continue;
            }
            for (int h = -1; h <= 1; h += 2) {
                float[][] e = new float[4][];
                for (int j = 0; j < 4; j++) {
                    float q = (j == 1 || j == 2 ? 0.5f * h : 0), t = j >= 2 ? 1 : 0, s = Math.abs(q) * 2;
                    float vx = dx * gr * t + wx * gr * q - mxx * knick * s, vy = dy * gr * t + wy * gr * q - myy * knick * s - 0.05f * gr * t * t, vz = dz * gr * t + wz * gr * q - mzz * knick * s;
                    e[j] = new float[] {vx, vy, vz, 0.5f + um * q, 1 - t, (t > 0.5f ? ha1 : ha0) * (laubTeil ? 1 : 0.9f)};
                }
                int[] o = {0, 1, 2, 0, 2, 3};
                for (int j : o)
                    scheitel(x, y, z, e[j][0], e[j][1], e[j][2], nx + 0.35f * wx * h * (j == 1 || j == 2 ? 1 : 0), ny, nz + 0.35f * wz * h * (j == 1 || j == 2 ? 1 : 0), true, c, e[j][5], phase, e[j][3], e[j][4], schicht);
                laub += 2;
            }
        }
    }
}
