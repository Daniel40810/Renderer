package com.dan.physics.gespann.demo;

import com.dan.core.pruef.Attest;
import com.dan.physics.gespann.Fahrweg;
import com.dan.physics.gespann.Gang;
import com.dan.physics.gespann.Gespann;
import com.dan.physics.gespann.Gespannbau;
import com.dan.physics.gespann.Pferd;
import com.dan.physics.gespann.Pferdekoerper;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.dan.core.pruef.Attest.f;

/**
 * Prüfsteine des Pferds ohne Grafikkarte (HalligHooge Werkbuch 179, K1; Grenzen vor der Messung, Werkbuch 178, Abschnitt 4):
 * <ol>
 * <li>Netz: Gewichte je Ecke mit Summe 1 (± 1e-5), höchstens vier Knochen; Widerristhöhe 1,65 m (± 1 cm).</li>
 * <li>Stehen: über 10 s rührt sich kein Huf (Schlupf 0); Knochen behalten ihre Länge (± 1e-9 relativ) in jeder Haltung.</li>
 * <li>Fußfolge: Schritt im lateralen Viertakt (links hinten, links vorn, rechts hinten, rechts vorn), Trab diagonal.</li>
 * <li>Takt und Stützanteil: gemessen gegen Alexander und Jayes (± 2 %) und gegen β (± 0,02).</li>
 * <li>Huf in der Stütze: Schlupf ≤ 4 % der Schrittlänge (Grenze aus com.dan.bear), Höhe über dem Boden ≤ 1 cm; im
 * Schwung nie mehr als 5 mm unter dem Boden; bei 0,8 bis 2,0 m/s im Schritt und 3,0 m/s im Trab.</li>
 * <li>Kurve (Halbmesser 10 m) und Rampe einer Warft (1 : 8) mit denselben Grenzen.</li>
 * <li>Gangwechsel bei Fr = 0,5.</li>
 * <li>Gleicher Startwert, gleicher Lauf: bitgleich.</li>
 * </ol>
 * Dazu Auskünfte: Netz mit Haar und Geschirr, Kosten je Pferd und Bild, Senkung des Rumpfs. Seit K2 das Gespann:
 * <ol start="10">
 * <li>Schleppkurve: Spitze der Deichsel auf dem Kreis R = 15 m, Vorder- und Hinterachse auf √(R² − L_D²) und
 * √(R₁² − L_R²) (± 1 cm); kein Rad gleitet quer (≤ 1 mm/s).</li>
 * <li>Zug: auf der Rampe 1 : 8 wird das Gespann so langsam, dass F v die Leistung der Pferde trifft (± 2 %).</li>
 * <li>Pferde im Gespann: Schlupf ≤ 4 % durch die Kurve R = 12 m und die Rampe.</li>
 * <li>Die Spitze der Deichsel auf der Höhe der Kumte (± 2 cm); Leinen und Stränge (Auskunft).</li>
 * </ol>
 * Attest {@code docs/status/K1_Pferd.md}.
 */
public final class GespannCheck {
    static final Attest A = new Attest("com.dan.physics.gespann", Pferd.VERSION);
    static Pferdekoerper K;

    public static void main(String[] args) {
        long t0 = System.nanoTime();
        try {
            K = Pferdekoerper.lade();
            netz();
            stehen();
            fussfolge();
            taktUndStuetze();
            huf();
            kurveUndRampe();
            gangwechsel();
            bitgleich();
            auskunft();
            schleppkurve();
            zugUndRampe();
            gespannHufe();
            deichselUndLeinen();
        } catch (Throwable e) {
            A.fehler(e);
        }
        try {
            A.befund(f("Laufzeit %.1f s", (System.nanoTime() - t0) / 1e9));
            Path p = A.schreibe(Path.of("docs", "status", "K1_Pferd.md"), "K1 – das Pferd (physics.gespann " + Pferd.VERSION + ")");
            if (p != null) System.out.println("\nAttest: " + p);
        } catch (Exception e) {
            System.out.println("Attest nicht geschrieben: " + e);
        }
        System.out.println("\n" + A.zeilen.size() + " Prüfsteine. " + A.verstoesse() + " Verstöße.");
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ 1

    static void netz() {
        A.teil("1 Netz");
        double maxAbw = 0;
        int mehr = 0;
        for (int i = 0; i < K.ecken; i++) {
            double s = 0;
            int n = 0;
            for (int j = 0; j < 4; j++) { s += K.gewichtEcke[4 * i + j]; if (K.gewichtEcke[4 * i + j] > 0) n++; }
            maxAbw = Math.max(maxAbw, Math.abs(s - 1));
            if (n > 4) mehr++;
        }
        A.hoechstens("Summe der Gewichte je Ecke, größte Abweichung von 1", maxAbw, 1e-5, "");
        A.pruefe(mehr == 0, "Knochen je Ecke", f("%d Ecken mit mehr als vier", mehr), "≤ 4");
        double top = 0, xs = K.kopf[K.index("chest.l")][0];
        for (int i = 0; i < K.ecken; i++)
            if (Math.abs(K.lage[3 * i] - xs) < 0.1 && Math.abs(K.lage[3 * i + 1]) < 0.08) top = Math.max(top, K.lage[3 * i + 2]);
        A.hoechstens("Widerristhöhe (höchster Punkt ± 10 cm um das obere Ende der Schulterblätter) gegen 1,65 m", top - 1.65, 0.01, "m");
        A.info("Körper", f("%d Knochen, %d Ecken, %d Dreiecke; Hüfthöhe %.3f m", K.knochen, K.ecken, K.dreiecke, K.hueftHoehe));
    }

    // ------------------------------------------------------------------ 2

    static void stehen() {
        A.teil("2 Stehen und Knochenlängen");
        Pferd p = new Pferd(K, 1);
        Pferd.Boden flach = (x, y) -> 0;
        double[][] start = new double[4][3];
        double schlupf = 0;
        for (int n = 0; n <= 600; n++) {
            p.schritt(1 / 60.0, 0, 0, 0, flach);
            for (int i = 0; i < 4; i++) {
                double[] t = new double[3], w = new double[3];
                p.s.spitze(K.beine[i].fessel, t);
                p.nachWelt(t, w);
                if (n == 0) start[i] = w; else schlupf = Math.max(schlupf, Math.hypot(w[0] - start[i][0], w[1] - start[i][1]));
            }
        }
        A.hoechstens("Stehen 10 s: größte Bewegung eines Hufs", schlupf, 1e-9, "m");
        // Längen in vielen Haltungen
        double maxL = 0;
        Pferd q = new Pferd(K, 2);
        for (int n = 0; n <= 600; n++) {
            q.schritt(1 / 60.0, 0, 1.6 * n / 60.0, 0, flach);
            for (int b = 0; b < K.knochen; b++) {
                if (K.steuer(b)) continue;
                double[] h = {q.s.h[3 * b], q.s.h[3 * b + 1], q.s.h[3 * b + 2]}, sp = new double[3];
                q.s.spitze(b, sp);
                double l = Math.sqrt(Math.pow(sp[0] - h[0], 2) + Math.pow(sp[1] - h[1], 2) + Math.pow(sp[2] - h[2], 2)), l0 = K.laenge(b);
                maxL = Math.max(maxL, Math.abs(l - l0) / l0);
            }
        }
        A.hoechstens("Knochenlänge im Schritt (10 s), größte relative Abweichung", maxL, 1e-9, "");
    }

    // ------------------------------------------------------------------ 3, 4

    record Lauf(Pferd p, List<double[]> aufsetzen, double[] stuetzZeit, double zeit) { }

    static Lauf laufe(double v, double r, double rampe, double sekunden, long startwert) {
        Pferd p = new Pferd(K, startwert);
        List<double[]> auf = new ArrayList<>();
        p.huftritt = (bein, x, y, z) -> auf.add(new double[] {p.zeit, bein});
        Pferd.Boden boden = rampe == 0 ? (x, y) -> 0 : (x, y) -> Math.max(0, Math.min(4, (y - 5) * rampe));
        double dt = 1 / 60.0;
        double[] stuetz = new double[4];
        double gezaehlt = 0;
        int n = (int) Math.round(sekunden / dt);
        for (int i = 0; i <= n; i++) {
            double t = i * dt, x, y, kurs;
            if (r > 0) {
                double w = v * t / r;
                x = r - r * Math.cos(w);
                y = r * Math.sin(w);
                kurs = w;
            } else { x = 0; y = v * t; kurs = 0; }
            p.schritt(dt, x, y, kurs, boden);
            if (i == (int) (3 / dt)) { p.messungNeu(); auf.clear(); }
            if (i > (int) (3 / dt)) {
                gezaehlt += dt;
                for (int b = 0; b < 4; b++) if (p.stuetzt(b)) stuetz[b] += dt;
            }
        }
        for (int b = 0; b < 4; b++) stuetz[b] /= gezaehlt;
        return new Lauf(p, auf, stuetz, gezaehlt);
    }

    static void fussfolge() {
        A.teil("3 Fußfolge");
        Lauf l = laufe(1.6, 0, 0, 12, 3);
        // Reihenfolge der Beine beim Aufsetzen: 2 (links hinten), 0 (links vorn), 3 (rechts hinten), 1 (rechts vorn)
        int[] soll = {2, 0, 3, 1};
        StringBuilder folge = new StringBuilder();
        boolean ok = l.aufsetzen.size() >= 8;
        int start = -1;
        for (int i = 0; i < l.aufsetzen.size() && start < 0; i++) if ((int) l.aufsetzen.get(i)[1] == 2) start = i;
        for (int i = start; ok && i >= 0 && i < Math.min(l.aufsetzen.size(), start + 12); i++) {
            int b = (int) l.aufsetzen.get(i)[1];
            folge.append(new String[] {"LV", "RV", "LH", "RH"}[b]).append(' ');
            if (b != soll[(i - start) % 4]) ok = false;
        }
        A.pruefe(ok && start >= 0, "Schritt 1,6 m/s: Folge der Tritte", folge.toString().trim(), "LH LV RH RV …");
        // Abstand der Tritte im Viertakt: je ein Viertel des Zyklus
        double T = 1 / l.p.takt, maxAbw = 0;
        for (int i = start + 1; i < Math.min(l.aufsetzen.size(), start + 12); i++) {
            double d = l.aufsetzen.get(i)[0] - l.aufsetzen.get(i - 1)[0];
            maxAbw = Math.max(maxAbw, Math.abs(d / T - 0.25));
        }
        A.hoechstens("Schritt: Abstand der Tritte gegen ein Viertel des Zyklus", maxAbw, 0.02, "Zyklen");
        Lauf t = laufe(3.0, 0, 0, 12, 3);
        // Trab: LV mit RH und RV mit LH je gleichzeitig
        double maxPaar = 0;
        List<double[]> a = t.aufsetzen;
        for (int i = 0; i < a.size(); i++) {
            int b = (int) a.get(i)[1];
            int partner = b == 0 ? 3 : b == 3 ? 0 : b == 1 ? 2 : 1;
            double best = 9;
            for (double[] x : a) if ((int) x[1] == partner) best = Math.min(best, Math.abs(x[0] - a.get(i)[0]));
            maxPaar = Math.max(maxPaar, best * t.p.takt);
        }
        A.hoechstens("Trab 3,0 m/s: Versatz der diagonalen Paare", maxPaar, 0.02, "Zyklen");
    }

    static void taktUndStuetze() {
        A.teil("4 Takt und Stützanteil");
        for (double v : new double[] {0.8, 1.6, 2.0, 3.0}) {
            Lauf l = laufe(v, 0, 0, 15, 4);
            // Takt aus den Tritten eines Beins
            List<Double> z = new ArrayList<>();
            for (double[] x : l.aufsetzen) if ((int) x[1] == 0) z.add(x[0]);
            double takt = z.size() >= 3 ? (z.size() - 1) / (z.get(z.size() - 1) - z.get(0)) : Double.NaN;
            double soll = Gang.takt(v, K.hueftHoehe);
            A.hoechstens(f("%.1f m/s (%s, Fr %.2f): Takt %.3f gegen %.3f Hz nach Alexander und Jayes", v, l.p.art, Gang.froude(v, K.hueftHoehe), takt, soll), takt / soll - 1, 0.02, "");
            double beta = Gang.stuetzanteil(l.p.art, v, K.hueftHoehe), mb = 0;
            for (double s : l.stuetzZeit) mb = Math.max(mb, Math.abs(s - beta));
            A.hoechstens(f("%.1f m/s: Stützanteil je Bein gegen β = %.3f", v, beta), mb, 0.02, "");
        }
    }

    // ------------------------------------------------------------------ 5, 6

    static void huf() {
        A.teil("5 Huf in Stütze und Schwung");
        for (double v : new double[] {0.8, 1.2, 1.6, 2.0, 3.0}) pruefeHuf(f("%.1f m/s gerade", v), laufe(v, 0, 0, 15, 5));
    }

    static void pruefeHuf(String name, Lauf l) {
        Pferd p = l.p;
        A.hoechstens(name + ": Schlupf durch Schrittlänge (" + f("%.3f m", p.schlupf) + ")", p.schlupf / p.lambda, 0.04, "");
        A.hoechstens(name + ": Huf in der Stütze über dem Boden", p.hoeheFehler, 0.01, "m");
        A.hoechstens(name + ": Huf im Schwung unter dem Boden", Math.max(0, p.unterBoden), 0.005, "m");
    }

    static void kurveUndRampe() {
        A.teil("6 Kurve und Rampe");
        pruefeHuf("1,6 m/s auf dem Kreis r = 10 m", laufe(1.6, 10, 0, 20, 6));
        pruefeHuf("1,4 m/s die Rampe hinauf (1 : 8)", laufe(1.4, 0, 0.125, 20, 6));
    }

    static void gangwechsel() {
        A.teil("7 Gangwechsel");
        double vt = Math.sqrt(Gang.FR_TRAB * Gang.G * K.hueftHoehe);
        Gang.Art unter = Gang.art(vt * 0.98, K.hueftHoehe), ueber = Gang.art(vt * 1.02, K.hueftHoehe);
        A.pruefe(unter == Gang.Art.SCHRITT && ueber == Gang.Art.TRAB, "Wechsel bei Fr = 0,5", f("v = %.2f m/s: darunter %s, darüber %s", vt, unter, ueber), "Schritt / Trab");
    }

    static void bitgleich() {
        A.teil("8 Gleicher Startwert, gleicher Lauf");
        double[] a = haltungen(), b = haltungen();
        int gleich = 0;
        for (int i = 0; i < a.length; i++) if (Double.doubleToRawLongBits(a[i]) == Double.doubleToRawLongBits(b[i])) gleich++;
        A.pruefe(gleich == a.length, "Kreis 20 s, alle Abbildungen der Knochen", f("%d von %d Werten bitgleich", gleich, a.length), "bitgleich");
    }

    static double[] haltungen() {
        Lauf l = laufe(1.6, 10, 0, 20, 9);
        double[] m = new double[12 * K.knochen];
        l.p.s.abbildungen(m, 0);
        return m;
    }

    // ------------------------------------------------------------------ 10–13 (K2)

    /** quer[0]: größte Quergeschwindigkeit der Vorderräder und einer einzelnen Hinterachse, quer[1]: der Tandemachsen. */
    static Gespann fahre(Gespann.Bauart ba, Fahrweg weg, double v, double sekunden, Pferd.Boden boden, double[] quer) {
        Gespann g = new Gespann(K, ba, weg, 12, 21);
        g.vSoll = v;
        double dt = 1 / 60.0;
        int n = (int) Math.round(sekunden / dt);
        double[][] alt = null;
        for (int i = 0; i <= n; i++) {
            g.schritt(dt, boden);
            if (i == (int) (4 / dt)) for (Pferd p : g.pferde) p.messungNeu();
            if (quer != null) {
                double[][] jetzt = new double[g.bauart.raeder()][];
                for (int r = 0; r < jetzt.length; r++) jetzt[r] = radAufstand(g, r);
                if (alt != null && i > (int) (4 / dt))
                    for (int r = 0; r < jetzt.length; r++) {
                        double dx = jetzt[r][0] - alt[r][0], dy = jetzt[r][1] - alt[r][1], k = jetzt[r][2];
                        double q = Math.abs(dx * Math.cos(k) - dy * Math.sin(k)) / dt;         // quer zur Richtung des Rads
                        int idx = r >= 2 && ba.hinterachsen() == 2 ? 1 : 0;
                        quer[idx] = Math.max(quer[idx], q);
                    }
                alt = jetzt;
            }
        }
        return g;
    }

    /** Aufstand des Rads (über die Abbildung des Wagens und die Lage des Kastens, unabhängig von der Rechnung im Gespann). */
    static double[] radAufstand(Gespann g, int r) {
        double[] m = new double[12 * g.bauart.knochen()], l = new double[16];
        g.abbildungenWagen(m, 0);
        g.lageKasten(l, 0);
        double x = r < 2 ? g.bauart.xVorn() : g.bauart.xHinten((r - 2) / 2), y = (r % 2 == 0 ? 1 : -1) * g.bauart.spur() / 2, z = g.bauart.rad();
        int b = Gespann.RAD0 + r, a = 12 * b;
        double px = m[a] * x + m[a + 3] * y + m[a + 6] * z + m[a + 9], py = m[a + 1] * x + m[a + 4] * y + m[a + 7] * z + m[a + 10];
        // Richtung des Rads: Bild der x-Achse unter der Lenkung (Vorderachse) bzw. des Kastens
        int v = 12 * (r < 2 ? Gespann.VORDERACHSE : Gespann.KASTEN);
        double rx = m[v], ry = m[v + 1];
        double wx = l[0] * px + l[4] * py + l[12], wy = l[1] * px + l[5] * py + l[13];
        double kx = l[0] * rx + l[4] * ry, ky = l[1] * rx + l[5] * ry;
        return new double[] {wx, wy, Math.atan2(kx, ky)};
    }

    static Fahrweg kreis(double r) {
        int n = 720;
        double[] p = new double[2 * n];
        for (int i = 0; i < n; i++) { double w = 2 * Math.PI * i / n; p[2 * i] = r * Math.sin(w); p[2 * i + 1] = r * Math.cos(w); }
        return new Fahrweg(p, true);
    }

    static void schleppkurve() {
        A.teil("10 Schleppkurve (K2)");
        for (Gespann.Bauart ba : new Gespann.Bauart[] {Gespann.Bauart.lang(), Gespann.Bauart.kurz()}) {
            double R = 15;
            double[] quer = {0, 0};
            Gespann g = fahre(ba, kreis(R), 1.6, 80, (x, y) -> 0, quer);
            double r1 = Math.hypot(g.vorn[0], g.vorn[1]), r2 = Math.hypot(g.hinten[0], g.hinten[1]);
            double s1 = Math.sqrt(R * R - ba.deichsel() * ba.deichsel()), s2 = Math.sqrt(s1 * s1 - ba.radstand() * ba.radstand());
            A.hoechstens(f("%s: Vorderachse auf %.3f gegen %.3f m", ba.name(), r1, s1), r1 - s1, 0.01, "m");
            A.hoechstens(f("%s: Hinterachse auf %.3f gegen %.3f m", ba.name(), r2, s2), r2 - s2, 0.01, "m");
            A.hoechstens(ba.name() + ": größte Geschwindigkeit eines Rads quer zu seiner Richtung (Vorderräder, einzelne Hinterachse)", quer[0], 0.001, "m/s");
            if (ba.hinterachsen() == 2) {
                // Tandem: der starre Kasten dreht mit ω = v₂ / R₂, die Achsen stehen a = Tandem / 2 vor und hinter der Mitte
                double v2 = 1.6 * s2 / R, soll = v2 / s2 * 0.5 * ba.tandem();
                A.hoechstens(f("%s: Tandem radiert quer mit %.4f gegen ω a = %.4f m/s", ba.name(), quer[1], soll), quer[1] / soll - 1, 0.15, "");
            }
        }
    }

    static void zugUndRampe() {
        A.teil("11 Zug (K2)");
        Gespann.Bauart ba = Gespann.Bauart.lang();
        // gerader Weg nach Norden, ab y = 60 die Rampe 1 : 8 bis 4 m hoch
        Fahrweg weg = new Fahrweg(new double[] {0, 0, 0, 200}, false);
        Pferd.Boden rampe = (x, y) -> Math.max(0, Math.min(4, (y - 60) * 0.125));
        Gespann g = new Gespann(K, ba, weg, 12, 22);
        double dt = 1 / 60.0, vEben = Double.NaN, vRampe = Double.NaN, fRampe = 0;
        for (int i = 0; i < 60 * 80; i++) {
            g.schritt(dt, rampe);
            if (g.s > 40 && g.s < 41) vEben = g.v;
            if (g.s > 75 && g.s < 76) { vRampe = g.v; fRampe = g.zug; }
        }
        A.info(ba.name() + " in der Ebene", f("v %.2f m/s, Zug %.0f N (m g c_r = %.0f N)", vEben, Gespann.C_R * ba.masse() * Gang.G + 0.5 * Gespann.RHO * ba.cwA() * vEben * vEben, Gespann.C_R * ba.masse() * Gang.G));
        double soll = 2 * Gespann.P_PFERD / fRampe;
        A.hoechstens(f("Rampe 1 : 8: v %.2f m/s gegen P / F = %.2f m/s (Zug %.0f N)", vRampe, soll, fRampe), vRampe / soll - 1, 0.02, "");
    }

    static void gespannHufe() {
        A.teil("12 Pferde im Gespann (K2)");
        Gespann g = fahre(Gespann.Bauart.lang(), kreis(12), 1.6, 60, (x, y) -> 0, null);
        for (int i = 0; i < 2; i++) {
            Pferd p = g.pferde[i];
            A.hoechstens(f("Kreis R = 12 m, Pferd %s: Schlupf durch Schrittlänge", i == 0 ? "links" : "rechts"), p.schlupf / p.lambda, 0.04, "");
        }
        Fahrweg weg = new Fahrweg(new double[] {0, 0, 0, 200}, false);
        Gespann h = fahre(Gespann.Bauart.lang(), weg, 1.6, 70, (x, y) -> Math.max(0, Math.min(4, (y - 60) * 0.125)), null);
        for (int i = 0; i < 2; i++) {
            Pferd p = h.pferde[i];
            A.hoechstens(f("Rampe 1 : 8, Pferd %s: Schlupf durch Schrittlänge", i == 0 ? "links" : "rechts"), p.schlupf / Math.max(0.3, p.lambda), 0.04, "");
            A.hoechstens(f("Rampe 1 : 8, Pferd %s: Huf in der Stütze über dem Boden", i == 0 ? "links" : "rechts"), p.hoeheFehler, 0.01, "m");
        }
    }

    static void deichselUndLeinen() {
        A.teil("13 Deichsel, Leinen und Stränge (K2)");
        Gespann g = fahre(Gespann.Bauart.lang(), kreis(15), 1.6, 30, (x, y) -> 0, null);
        double[] m = new double[12 * g.bauart.knochen()], l = new double[16];
        g.abbildungenWagen(m, 0);
        g.lageKasten(l, 0);
        double x = g.bauart.xVorn() + g.bauart.deichsel(), z = g.bauart.unterkante() - 0.25;
        int a = 12 * Gespann.DEICHSEL;
        double px = m[a] * x + m[a + 6] * z + m[a + 9], py = m[a + 1] * x + m[a + 7] * z + m[a + 10], pz = m[a + 2] * x + m[a + 8] * z + m[a + 11];
        double wz = l[2] * px + l[6] * py + l[10] * pz + l[14];
        double kz = 0.5 * (g.pferde[0].zBoden + g.pferde[1].zBoden) + g.an.kumtZ() - Gespann.AUFHALTER;
        A.hoechstens(f("Spitze der Deichsel (%.2f m) gegen die Aufhalter unter den Kumten (Höhe)", wz), wz - kz, 0.02, "m");
        double[] mp = new double[12 * (K.knochen + Gespann.EXTRA)];
        g.abbildungenPferd(0, mp, 0);
        StringBuilder sb = new StringBuilder();
        String[] namen = {"Leine links", "Leine rechts", "Strang links", "Strang rechts"};
        for (int e = 0; e < 4; e++) {
            int b = 12 * (K.knochen + e);
            double sx = Math.sqrt(mp[b] * mp[b] + mp[b + 1] * mp[b + 1] + mp[b + 2] * mp[b + 2]);
            sb.append(f("%s%s %.2f m", sb.length() > 0 ? ", " : "", namen[e], sx * (e < 2 ? Gespannbau.LEINE_LAENGE : Gespannbau.STRANG_LAENGE)));
        }
        A.info("Pferd links: Längen im Kreis R = 15 m", sb.toString());
    }

    static void auskunft() {
        A.teil("9 Auskunft");
        Gespannbau.Netz n = Gespannbau.pferd(K, 3);
        int haar = 0, geschirr = 0;
        for (int i = 0; i < n.scheitelZahl(); i++) {
            int m = (int) n.scheitel[Gespannbau.FLOATS * i + 3];
            if (m == 1) haar++; else if (m >= 2) geschirr++;
        }
        A.info("Netz des Pferds", f("%d Dreiecke: Körper %d, Mähne, Schopf und Schweif %d, Geschirr %d", n.scheitelZahl() / 3, K.dreiecke, haar / 3, geschirr / 3));
        Pferd p = new Pferd(K, 1);
        Pferd.Boden flach = (x, y) -> 0;
        for (int i = 0; i < 300; i++) p.schritt(1 / 60.0, 0, 1.6 * i / 60.0, 0, flach);
        long t0 = System.nanoTime();
        int N = 3000;
        double senk = 0;
        double[] m = new double[12 * K.knochen];
        for (int i = 300; i < 300 + N; i++) {
            p.schritt(1 / 60.0, 0, 1.6 * i / 60.0, 0, flach);
            p.s.abbildungen(m, 0);
            senk = Math.max(senk, p.senkung);
        }
        A.info("Kosten je Pferd und Bild", f("%.0f µs (Gang, Beine, Abbildungen)", (System.nanoTime() - t0) / 1e3 / N));
        A.info("Senkung des Rumpfs im Schritt 1,6 m/s", f("höchstens %.1f cm", 100 * senk));
        A.info("Schritt 1,6 m/s", f("λ %.2f m, Takt %.2f Hz, β %.2f", p.lambda, p.takt, p.beta));
    }
}
