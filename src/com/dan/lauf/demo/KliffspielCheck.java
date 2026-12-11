package com.dan.lauf.demo;

import com.dan.lauf.Kliffspiel;
import com.dan.render.terrain.Gelaendebild;

import java.io.File;
import java.util.Locale;

/**
 * Prüfung von {@link Kliffspiel} ohne Fenster (seit Sylt 2 U8c): liest die Kliffgeschichte eines Archivs, spielt sie über
 * die Zeit ab und prüft Raster, Kehle, Korrektur und die Lagen der Stücke.
 * <pre>java -cp dist\Renderer.jar com.dan.lauf.demo.KliffspielCheck &lt;Archiv&gt;</pre>
 */
public final class KliffspielCheck {
    static int verstoesse;

    static void pruefe(boolean ok, String was, String ist, String soll) {
        if (!ok) verstoesse++;
        System.out.printf(Locale.GERMAN, "  %-6s %s: %s  [%s]%n", ok ? "ok" : "FEHLT", was, ist, soll);
    }

    public static void main(String[] a) {
        File ar = new File(a[0]);
        Kliffspiel k = Kliffspiel.lies(ar);
        pruefe(k != null, "Geschichte lesbar", k == null ? "nein" : k.bericht, "ja");
        if (k == null) System.exit(1);
        // über die Zeit: Raster ändert sich, Kehle wächst und fällt
        int aenderungen = 0;
        double t0 = k.abbrueche.isEmpty() ? 0 : k.abbrueche.get(0).t() - 3600, t1 = t0 + 48 * 3600;
        for (double t = t0; t <= t1; t += 300) if (k.rasterBis(t)) aenderungen++;
        pruefe(aenderungen > 0, "Raster ändert sich über die Zeit", aenderungen + " Stände mit Änderung", "> 0");
        Gelaendebild.Korrektur kor = k.korrektur();
        double[] r = kor.rechteck();
        double mn = 0, mx = 0;
        for (double o = r[0]; o < r[2]; o += 2) for (double n = r[1]; n < r[3]; n += 2) { float d = kor.delta(o, n); mn = Math.min(mn, d); mx = Math.max(mx, d); }
        pruefe(mn < -0.5 && mx > 0.2, "Korrektur am Ende: Abbruch (−) und Kegel (+)", String.format(Locale.GERMAN, "%.2f bis %+.2f m", mn, mx), "< −0,5 und > +0,2 m");
        pruefe(kor.delta(r[0] - 10, r[1] - 10) == 0, "außerhalb des Rechtecks 0", "" + kor.delta(r[0] - 10, r[1] - 10), "0");
        // rückwärts: von vorn
        k.rasterBis(t0 - 1);
        Gelaendebild.Korrektur k0 = k.korrektur();
        double s0 = 0;
        for (double o = r[0]; o < r[2]; o += 4) for (double n = r[1]; n < r[3]; n += 4) s0 += Math.abs(k0.delta(o, n));
        pruefe(s0 == 0, "zurück vor den ersten Stand: keine Änderung", "" + s0, "0");
        // ein Abbruch spielt ab: Lagen orthonormal, Ort am Kliff
        Kliffspiel.Abbruch ab = null;
        for (Kliffspiel.Abbruch x : k.abbrueche) if (!x.stuecke().isEmpty() && (ab == null || x.stuecke().size() > ab.stuecke().size())) ab = x;
        if (ab != null) {
            k.uhr(ab.t() - 1, ab.t() + 1, 1, 1000);
            pruefe(k.spielt(), "Abbruch spielt, wenn die Uhr über seine Zeit läuft", "Nr. " + ab.nummer() + ", " + ab.stuecke().size() + " Stücke", "spielt");
            int gesehen = 0;
            double err = 0, dmax = 0, fall = 0;
            double[] erst = null;
            for (double tau = 0; tau <= ab.dauer(); tau += 0.5) {
                double[] l = k.lagen(1000 + tau);
                for (int b = 0; b < k.koerper; b++) {
                    int o = 16 * b;
                    if (Double.isNaN(l[o])) continue;
                    gesehen++;
                    for (int c1 = 0; c1 < 3; c1++)
                        for (int c2 = 0; c2 < 3; c2++) {
                            double d = 0;
                            for (int q = 0; q < 3; q++) d += l[o + 4 * c1 + q] * l[o + 4 * c2 + q];
                            err = Math.max(err, Math.abs(d - (c1 == c2 ? 1 : 0)));
                        }
                    double[] p = {l[o + 12], l[o + 13], l[o + 14]};
                    if (erst == null) erst = p;
                    dmax = Math.max(dmax, Math.hypot(p[0] - erst[0], p[1] - erst[1]));
                    fall = Math.max(fall, erst[2] - p[2]);
                }
            }
            pruefe(gesehen > 0 && err < 1e-4, "Lagen der Stücke: Drehung orthonormal", String.format(Locale.GERMAN, "%d Lagen, Fehler %.1e", gesehen, err), "< 1e-4");
            pruefe(erst != null && erst[0] > 455_000 && erst[0] < 459_000 && erst[1] > 6_087_000 && erst[1] < 6_092_000 && erst[2] > -2 && erst[2] < 40,
                    "Stücke am Kliff (UTM, NHN)", erst == null ? "–" : String.format(Locale.GERMAN, "O %.0f, N %.0f, %.1f m", erst[0], erst[1], erst[2]), "im Kliff");
            pruefe(fall > 0.5, "die Stücke fallen", String.format(Locale.GERMAN, "%.1f m tiefer, %.1f m weit", fall, dmax), "> 0,5 m");
            double[] l = k.lagen(1000 + ab.dauer() + 5);
            boolean leer = true;
            for (double v : l) if (!Double.isNaN(v)) { leer = false; break; }
            pruefe(leer, "nach dem Abbruch keine Stücke mehr", leer ? "keine" : "noch welche", "keine");
        }
        System.out.println(verstoesse == 0 ? "Alles in Ordnung." : verstoesse + " Verstöße.");
        System.exit(verstoesse == 0 ? 0 : 1);
    }
}
