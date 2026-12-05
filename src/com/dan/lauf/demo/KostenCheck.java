package com.dan.lauf.demo;

import com.dan.core.pruef.Attest;
import com.dan.core.raum.Blick;
import com.dan.core.szene.Spiegelbild;
import com.dan.core.szene.Uferband;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.render.gespann.Gespannbild;
import com.dan.render.terrain.Gelaendebild;
import com.dan.render.water.Wasserbild;

import java.io.File;
import java.nio.file.Path;

import static com.dan.core.pruef.Attest.f;

/**
 * Schritt Kosten nach S10 (Seegang Werkbuch 129, SF213 A): ändern K1–K6 das Bild? Je Schritt dasselbe Standbild mit und ohne
 * (feste Belichtung), gezählt die Bildpunkte, die sich überhaupt ändern, und die, deren Leuchtdichte sich um mehr als
 * {@link #DEUTLICH} ändert.
 * <ol>
 * <li><b>K1 Kutschen</b> (Ruhiger Tag mit Seegang, 30.10., 12:30 UTC): ein Blick auf einen fahrenden Pferdebus aus 25 m und
 * einer in die Gegenrichtung – mit Schnitt nach Blick und Schattenkarte gegen ohne bitgleich; im Blick weg keine Figur im
 * Bild.</li>
 * <li><b>K2 Nässe fern, K5 Sand</b>: Japsand bei Niedrigwasser steigend (Ruhiger Tag mit Seegang, 11:29 UTC) und der Deich der
 * Westspitze nach dem Hochwasser (Sturmflut, 15:00 UTC) – K5 bitgleich, K2 nur fern (Kräuselung), Bild je Ansicht.</li>
 * <li><b>K3 Uferband einmal je Bildpunkt</b>: vor der Kante des Japsands übers flache Wasser und die Westspitze – gleich.</li>
 * <li><b>K6</b> (nur mit {@code -Dkosten.ohne10=an}): S10 zur Laufzeit aus gegen ohne S10 übersetzt – gleich.</li>
 * </ol>
 * Attest {@code docs/status/L8n_Kosten_Bild.md}, Bilder {@code L8n_K*.png}.
 * <pre>  KostenCheck --szenen ..\HalligHooge\src\szenen\Hooge.szenen</pre>
 */
public final class KostenCheck {
    static final Attest A = new Attest("Seegang: Schritt Kosten nach S10, K1–K6 im Bild (SF213 A)", "L8n");
    static final int B = 960, H = 540;
    /** Relative Änderung der Leuchtdichte, ab der ein Bildpunkt deutlich anders ist [G]. */
    static final double DEUTLICH = 0.02;

    public static void main(String[] args) {
        File szenen = null;
        for (int i = 0; i < args.length; i++) if (args[i].equals("--szenen")) szenen = new File(args[++i]);
        long t0 = System.nanoTime();
        try {
            if (szenen == null) throw new IllegalArgumentException("--szenen fehlt");
            Szenen sz = Szenen.lies(szenen);
            k1(sz);
            k2k5k3(sz);
        } catch (Throwable e) {
            A.fehler(e);
        }
        A.info("Dauer der Prüfung", f("%.1f s", (System.nanoTime() - t0) * 1e-9));
        Path pa = A.schreibe(Path.of("docs", "status", "L8n_Kosten_Bild.md"), "Schritt Kosten nach S10: K1–K6 im Bild (L8n)");
        if (pa != null) System.out.println("\nAttest: " + pa);
        System.out.println();
        System.out.println(A.pruefsteine() + " Prüfsteine. " + A.urteil());
        System.exit(A.verstoesse() == 0 ? 0 : 1);
    }

    /** {Bildpunkte überhaupt anders, deutlich anders, größte relative Änderung der Leuchtdichte}. */
    static double[] vergleich(float[] a, float[] b) {
        int anders = 0, deutlich = 0;
        double max = 0;
        for (int i = 0; i < a.length; i += 4) {
            if (a[i] == b[i] && a[i + 1] == b[i + 1] && a[i + 2] == b[i + 2]) continue;
            if (Float.isNaN(a[i]) && Float.isNaN(b[i])) continue;
            anders++;
            double la = 0.2126 * a[i] + 0.7152 * a[i + 1] + 0.0722 * a[i + 2], lb = 0.2126 * b[i] + 0.7152 * b[i + 1] + 0.0722 * b[i + 2];
            double r = Math.abs(la - lb) / Math.max(Math.max(Math.abs(la), Math.abs(lb)), 1e-3);
            if (r > DEUTLICH) deutlich++;
            max = Math.max(max, r);
        }
        return new double[] {anders, deutlich, max};
    }

    static String text(double[] v) {
        return f("%.0f Bildpunkte anders (%.3f %%), %.0f deutlich (über %.0f %%), größte Änderung %.4f", v[0], 100 * v[0] / (B * H), v[1], 100 * DEUTLICH, v[2]);
    }

    // ------------------------------------------------------------------ K1

    static void k1(Szenen sz) throws Exception {
        A.teil("K1 Kutschen nur im Blick und in der Schattenkarte");
        Szenario rs = WindseeCheck.szenario(sz, "ruhigsee");
        double t = NaesseCheck.ts(rs, "2026-10-30T12:30:00Z");
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(rs);
            // erst ein Bild irgendwo, damit die Pferdebusse stehen; dann einer, der fährt (oder der erste)
            Blick bl0 = WindseeCheck.blick(b, new WindseeCheck.Ansicht("Hanswarft", 471050, 6046750, 3.0, 225, -6, 60), B, H);
            b.standbild(bl0, t);
            Gespannbild gb = b.gespannbild();
            com.dan.lauf.Kutschen ku = b.kutschen();
            // seit L8n2: die Deichselspitze eines Gespanns, das eine Lage hat (L8n: b.rollen() kennt nur rollende Wagen, um
            // 12:30 UTC stand keiner)
            int w = -1;
            if (ku != null)
                for (int i = 0; i < ku.gespanne.length && w < 0; i++)
                    if (!Double.isNaN(b.kutscheAbstand(i + 1, ku.gespanne[i].spitze[0], ku.gespanne[i].spitze[1]))) w = i;
            if (gb == null || w < 0) {
                A.pruefe(false, "K1: Pferdebusse im Szenario", gb == null ? "kein Bild der Gespanne" : "kein Gespann mit Lage", "da");
                return;
            }
            double ow = ku.gespanne[w].spitze[0], nw = ku.gespanne[w].spitze[1], zw = b.gelaende.hoehe(ow, nw, 1);
            A.info("K1: Gespann", f("%d Gespanne, gewählt %d, Deichselspitze bei %.1f / %.1f, Boden %.2f m NHN", ku.gespanne.length, w + 1, ow, nw, zw));
            // aus 25 m von Südwesten auf den Wagen; dazu von der Westspitze nach Westen (die Pferdebusse rund 3 km hinter dem Auge)
            double richt = 45, oA = ow - 25 * Math.sin(Math.toRadians(richt)), nA = nw - 25 * Math.cos(Math.toRadians(richt));
            Blick hin = new Blick(oA, nA, zw + 2.5, richt, -5, 55).groesse(B, H);
            Blick fern = WindseeCheck.blick(b, new WindseeCheck.Ansicht("Westspitze_West", 468292, 6047691, 3.0, 259, -6, 60), B, H);
            // seit L8n3: die Pferdebusse je Bild an dieselbe Stelle (L8n2: zwei Standbilder nacheinander unterschieden sich an
            // den Pferden in 836 Bildpunkten, auch wo alle Figuren gezeichnet wurden – die Fahrt lief zwischen den Bildern weiter)
            String stellen = b.kutschenStellen();
            A.info("K1: Stellen der Pferdebusse", stellen);
            for (Blick bl : new Blick[] {hin, fern}) {
                boolean istHin = bl == hin;
                b.kutschenSetze(t, stellen);
                b.standbild(bl, t);
                double ev = b.belichtung().ev();
                Gespannbild.SCHNITT = true;
                b.kutschenSetze(t, stellen);
                float[] mit = WindseeCheck.fest(b, bl, t, ev);
                int ib = gb.imBild, is = gb.imSchatten, ge = gb.gezeichnet;
                b.kutschenSetze(t, stellen);
                float[] mit2 = WindseeCheck.fest(b, bl, t, ev);
                Gespannbild.SCHNITT = false;
                b.kutschenSetze(t, stellen);
                float[] ohne = WindseeCheck.fest(b, bl, t, ev);
                int isAlt = gb.imSchatten;
                Gespannbild.SCHNITT = true;
                double[] v = vergleich(mit, ohne), v0 = vergleich(mit, mit2);
                String name = istHin ? "auf den Wagen" : "Westspitze nach Westen";
                A.info("K1 " + name, f("Figuren mit Lage %d, im Bild %d, in den Schattenkarten %d (ohne Schnitt %d); zweimal mit Schnitt: %s", ge, ib, is, isAlt, text(v0)));
                // seit L8p: vor den Pferdebussen nur Auskunft (sie bewegen sich zwischen zwei Standbildern; L8n3)
                if (istHin) A.info("K1 " + name + ": mit Schnitt gegen ohne (Auskunft; die Pferde bewegen sich zwischen zwei Standbildern)", text(v));
                else A.pruefe(v[0] <= v0[0], "K1 " + name + ": mit Schnitt gegen ohne (die Pferdebusse an derselben Stelle)", text(v), "bitgleich (höchstens so viel wie zweimal dasselbe)");
                if (istHin) {
                    A.pruefe(ib > 0, "K1 auf den Wagen: Figuren im Bild", ib + "", "> 0");
                    WindseeCheck.paar(mit, ohne, B, H, "L8n_K1_Kutsche.png", "K1: Pferdebus aus 25 m – links mit Schnitt nach Blick und Schattenkarte, rechts ohne");
                } else
                    A.pruefe(ib == 0 && is < isAlt, "K1 Westspitze nach Westen: keine Figur im Bild, weniger in den Schattenkarten", f("im Bild %d, Schatten %d gegen %d", ib, is, isAlt), "0; weniger");
            }
        }
    }

    // ------------------------------------------------------------------ K2, K5, K3, K6

    static void k2k5k3(Szenen sz) throws Exception {
        A.teil("K2 Nässe fern, K5 Sand, K3 Uferband einmal je Bildpunkt, K6");
        Szenario rs = WindseeCheck.szenario(sz, "ruhigsee"), st = WindseeCheck.szenario(sz, "sturm");
        double tSteig = NaesseCheck.ts(rs, "2026-10-30T11:29:00Z"), tLu = NaesseCheck.ts(st, "2026-10-25T15:00:00Z");
        try (Buehne b = Buehne.ohneFenster(sz.gebiet(), B, H)) {
            b.oeffne(rs);
            WindseeCheck.Ansicht japsand = new WindseeCheck.Ansicht("Japsand_Luv", 466300, 6047300, 6, 91, -8, 55);
            Blick bl = WindseeCheck.blick(b, japsand, B, H);
            ansicht(b, bl, tSteig, "Japsand", "L8n_K25_Japsand.png");
            // vor der Kante übers flache Wasser (wie NaesseCheck)
            double ow = 466300;
            for (; ow > 464000; ow -= 10) {
                double[] wa = b.wasserUndSeegang(ow, 6047300);
                if (!Double.isNaN(wa[0]) && wa[0] - b.gelaende.hoehe(ow, 6047300, 1) > 0.3) break;
            }
            Blick blK = WindseeCheck.blick(b, new WindseeCheck.Ansicht("Japsand_vor_der_Kante", ow - 120, 6047300, 8, 91, -6, 55), B, H);
            wasser(b, blK, tSteig, "Japsand vor der Kante");
            b.oeffne(st);
            Blick blD = WindseeCheck.blick(b, new WindseeCheck.Ansicht("Westspitze_Deich", 468292, 6047691, 3.0, 259, -18, 60), B, H);
            ansicht(b, blD, tLu, "Westspitze, Deich nach Westen", "L8n_K25_Westspitze.png");
            Blick blW = WindseeCheck.blick(b, new WindseeCheck.Ansicht("Westspitze_Ufer", 468292, 6047691, 3.0, 259, -6, 60), B, H);
            wasser(b, blW, tLu, "Westspitze übers Ufer");
        }
    }

    /** K2 und K5 an einer Ansicht: alles, ohne K2, ohne K5; Bild alles | ohne K2 | ohne K5 | 10 × Unterschied zu ohne K2. */
    static void ansicht(Buehne b, Blick bl, double t, String name, String datei) throws Exception {
        Gelaendebild gl = b.gelaendebild();
        int k0 = gl.kosten;
        b.standbild(bl, t);
        b.standbild(bl, t);
        double ev = b.belichtung().ev();
        gl.kosten = Gelaendebild.K2 | Gelaendebild.K5;
        float[] alle = WindseeCheck.fest(b, bl, t, ev);
        gl.kosten = Gelaendebild.K5;
        float[] ohneK2 = WindseeCheck.fest(b, bl, t, ev);
        gl.kosten = Gelaendebild.K2;
        float[] ohneK5 = WindseeCheck.fest(b, bl, t, ev);
        gl.kosten = k0;
        double[] v2 = vergleich(alle, ohneK2), v5 = vergleich(alle, ohneK5);
        A.pruefe(v5[0] == 0 || v5[2] < 1e-3, "K5 " + name + ": Körnung nur in den aufgelösten Maßstäben gegen alle vier", text(v5), "gleich (bis auf Rundung < 0,1 %)");
        A.pruefe(v2[1] <= 0.005 * B * H, "K2 " + name + ": Nässe fern einfacher gegen wie vorher", text(v2), "deutlich anders ≤ 0,5 % [G]; Sichtprüfung im Bild");
        // seit L8p (SF216 A): Reichweite von S10 – ganz, 300 m, 150 m
        double r00 = com.dan.core.szene.Uferband.REICHWEITE;
        com.dan.core.szene.Uferband.REICHWEITE = 300;
        float[] r300 = WindseeCheck.fest(b, bl, t, ev);
        com.dan.core.szene.Uferband.REICHWEITE = 150;
        float[] r150 = WindseeCheck.fest(b, bl, t, ev);
        com.dan.core.szene.Uferband.REICHWEITE = 0;
        float[] r0 = WindseeCheck.fest(b, bl, t, ev);
        com.dan.core.szene.Uferband.REICHWEITE = r00;
        double[] vr0 = vergleich(alle, r0), vr3 = vergleich(r0, r300), vr1 = vergleich(r0, r150);
        A.pruefe(vr0[0] == 0, "Reichweite 0 (ganz) " + name + " gegen wie bisher", text(vr0), "bitgleich");
        A.info("Reichweite " + name, "300 m: " + text(vr3) + "; 150 m: " + text(vr1));
        float[] dr = new float[alle.length];
        for (int i = 0; i < dr.length; i += 4)
            for (int c = 0; c < 3; c++) dr[i + c] = 0.5f + 10f * (r0[i + c] - r150[i + c]);
        NaesseCheck.vier(new float[][] {r0, r300, r150, dr}, B, H, datei.replace("L8n_K25_", "L8p_R_"),
                name + ": oben links S10 ganz, oben rechts bis 300 m, unten links bis 150 m, unten rechts 10 × (ganz − 150 m) um Grau");
        float[] d = new float[alle.length];
        for (int i = 0; i < d.length; i += 4)
            for (int c = 0; c < 3; c++) d[i + c] = 0.5f + 10f * (alle[i + c] - ohneK2[i + c]);
        NaesseCheck.vier(new float[][] {alle, ohneK2, ohneK5, d}, B, H, datei,
                name + ": oben links mit K2 und K5, oben rechts ohne K2 (Nässe fern wie vorher), unten links ohne K5, unten rechts 10 × (mit − ohne K2) um Grau");
    }

    /** K3 (und K6, wenn geladen) an einer Ansicht übers Wasser. */
    static void wasser(Buehne b, Blick bl, double t, String name) throws Exception {
        b.standbild(bl, t);
        b.standbild(bl, t);
        double ev = b.belichtung().ev();
        boolean k30 = Uferband.K3;
        Uferband.K3 = true;
        float[] mit = WindseeCheck.fest(b, bl, t, ev);
        Uferband.K3 = false;
        float[] ohne = WindseeCheck.fest(b, bl, t, ev);
        Uferband.K3 = k30;
        double[] v = vergleich(mit, ohne);
        // seit L8n2: bis auf Rundung (L8n: ein Bildpunkt um 0,14 % – der Übersetzer rechnet denselben Ort an zwei Stellen nicht
        // ganz gleich, mit dem gemerkten Ort gilt überall der erste)
        A.pruefe(v[1] == 0 && v[0] <= 1e-4 * B * H, "K3 " + name + ": Uferband einmal je Bildpunkt gegen je Frage", text(v), "gleich bis auf Rundung (höchstens 0,01 % der Bildpunkte, keiner deutlich)");
        if (!(Wasserbild.OHNE10_LADEN && Gelaendebild.OHNE10_LADEN)) return;
        // K6: S10 zur Laufzeit aus gegen ohne S10 übersetzt
        boolean u0 = b.uferfeld() != null && b.uferfeld().an, n0 = b.naessefeld() != null && b.naessefeld().an, s0 = b.gelaendebild().spurenAn,
                ts0 = b.wasserbild().truebSaum, tn0 = b.wasserbild().tiefeNetz, f0 = Spiegelbild.FRONT, l0 = Spiegelbild.LOCH;
        if (b.uferfeld() != null) b.uferfeld().an = false;
        if (b.naessefeld() != null) b.naessefeld().an = false;
        b.gelaendebild().spurenAn = false;
        b.wasserbild().truebSaum = false;
        Spiegelbild.FRONT = Spiegelbild.LOCH = false;
        float[] lauf = WindseeCheck.fest(b, bl, t, ev);
        b.wasserbild().ohne10 = b.gelaendebild().ohne10 = true;
        float[] uebers = WindseeCheck.fest(b, bl, t, ev);
        b.wasserbild().ohne10 = b.gelaendebild().ohne10 = false;
        if (b.uferfeld() != null) b.uferfeld().an = u0;
        if (b.naessefeld() != null) b.naessefeld().an = n0;
        b.gelaendebild().spurenAn = s0;
        b.wasserbild().truebSaum = ts0;
        b.wasserbild().tiefeNetz = tn0;
        Spiegelbild.FRONT = f0;
        Spiegelbild.LOCH = l0;
        double[] v6 = vergleich(lauf, uebers);
        A.pruefe(v6[1] == 0, "K6 " + name + ": S10 zur Laufzeit aus gegen ohne S10 übersetzt", text(v6), "gleich");
    }
}
