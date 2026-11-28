package com.dan.physics.gespann;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Der Körper eines Kaltbluts in Ruhe (HalligHooge Werkbuch 179, K1; F283 A): Knochen und Netz aus {@code pferd.netz}, das
 * {@code tools/pferd/pferd_netz.py} aus „Low Poly Horse“ (twin97, Blend Swap 78140, CC0) rechnet: zum Kaltblut
 * umgeformt, der Schweif hängend, einmal nach Catmull-Clark unterteilt, höchstens vier Knochen je Ecke.
 * <p>
 * <b>Raum des Körpers</b> wie {@code physics.auftrieb}: x vorn, y links, z oben (m); z = 0 am Boden unter den Hufen,
 * x = 0 in der Mitte zwischen Vorder- und Hinterhufen.
 * <p>
 * <b>Beine</b> ({@link Bein}): die Ketten der Datei. Vorn Schulterblatt ({@code chest}), Oberarm ({@code frontShoulder}),
 * Unterarm ({@code frontUpperLeg}), Röhre ({@code frontCalf}), Fessel mit Huf ({@code frontAnkle}); hinten Becken
 * ({@code hip}), Oberschenkel ({@code shoulder}), Unterschenkel ({@code thigh}), Röhre ({@code backCalf}), Fessel mit Huf
 * ({@code backAnkle}). Die Namen sind die der Datei.
 */
public final class Pferdekoerper {
    public static final String VERSION = "0.1";
    public static final String DATEI = "/com/dan/physics/gespann/pferd.netz";

    /** Ein Bein: Wurzel (Schulterblatt oder Becken) und vier Glieder bis zur Hufspitze. */
    public static final class Bein {
        public final String name;
        public final boolean vorn;
        /** +1 links, −1 rechts. */
        public final int seite;
        /** Wurzel, Oberarm/Oberschenkel, Unterarm/Unterschenkel, Röhre, Fessel. */
        public final int wurzel, glied1, glied2, roehre, fessel;
        /** Längen der vier Glieder (m). */
        public final double l1, l2, lr, lf;
        /** Höhe der Sohle unter der Spitze der Fessel in Ruhe (m, ≥ 0). */
        public final double sohle;

        Bein(Pferdekoerper k, String name, boolean vorn, int seite, String w, String a, String b, String r, String f) {
            this.name = name;
            this.vorn = vorn;
            this.seite = seite;
            wurzel = k.index(w);
            glied1 = k.index(a);
            glied2 = k.index(b);
            roehre = k.index(r);
            fessel = k.index(f);
            l1 = k.laenge(glied1);
            l2 = k.laenge(glied2);
            lr = k.laenge(roehre);
            lf = k.laenge(fessel);
            double tief = 0;
            for (int i = 0; i < k.ecken; i++)
                if (k.knochenEcke[4 * i] == fessel && k.gewichtEcke[4 * i] > 0.5f) tief = Math.max(tief, k.spitze[fessel][2] - k.lage[3 * i + 2]);
            sohle = tief;
        }
    }

    public final int knochen, ecken, dreiecke;
    public final double widerrist;
    public final String[] name;
    public final int[] eltern;
    /** Kopf, Spitze und Bezug der Rolle (Einheitsvektor) je Knochen, in Ruhe. */
    public final double[][] kopf, spitze, rolle;
    /** Je Ecke: Lage (3), Normale (3); Knochen (4) und Gewichte (4, Summe 1). */
    public final float[] lage, normale, gewichtEcke;
    public final int[] knochenEcke;
    /** Je Dreieck drei Ecken, gegen den Uhrzeigersinn von außen. */
    public final int[] dreieck;
    /** Die Beine: links vorn, rechts vorn, links hinten, rechts hinten. */
    public final Bein[] beine;
    /** Höhe des Hüftgelenks über dem Boden (m): das Maß h der Froude-Zahl. */
    public final double hueftHoehe;
    private final Map<String, Integer> nach = new HashMap<>();

    private Pferdekoerper(ByteBuffer b) {
        byte[] m = new byte[4];
        b.get(m);
        if (!new String(m, StandardCharsets.US_ASCII).equals("PFRD")) throw new IllegalArgumentException("pferd.netz: Kennung fehlt");
        int version = b.getInt();
        if (version != 1) throw new IllegalArgumentException("pferd.netz: Version " + version);
        knochen = b.getInt();
        ecken = b.getInt();
        dreiecke = b.getInt();
        widerrist = b.getFloat();
        name = new String[knochen];
        eltern = new int[knochen];
        kopf = new double[knochen][3];
        spitze = new double[knochen][3];
        rolle = new double[knochen][3];
        for (int i = 0; i < knochen; i++) {
            byte[] n = new byte[b.getShort()];
            b.get(n);
            name[i] = new String(n, StandardCharsets.UTF_8);
            nach.put(name[i], i);
            eltern[i] = b.getInt();
            for (int k = 0; k < 3; k++) kopf[i][k] = b.getFloat();
            for (int k = 0; k < 3; k++) spitze[i][k] = b.getFloat();
            for (int k = 0; k < 3; k++) rolle[i][k] = b.getFloat();
        }
        lage = new float[3 * ecken];
        normale = new float[3 * ecken];
        knochenEcke = new int[4 * ecken];
        gewichtEcke = new float[4 * ecken];
        for (int i = 0; i < ecken; i++) {
            for (int k = 0; k < 3; k++) lage[3 * i + k] = b.getFloat();
            for (int k = 0; k < 3; k++) normale[3 * i + k] = b.getFloat();
            for (int k = 0; k < 4; k++) knochenEcke[4 * i + k] = b.get() & 0xff;
            for (int k = 0; k < 4; k++) gewichtEcke[4 * i + k] = b.getFloat();
        }
        dreieck = new int[3 * dreiecke];
        for (int i = 0; i < dreieck.length; i++) dreieck[i] = b.getInt();
        beine = new Bein[] {
                new Bein(this, "links vorn", true, 1, "chest.l", "frontShoulder.l", "frontUpperLeg.l", "frontCalf.l", "frontAnkle.l"),
                new Bein(this, "rechts vorn", true, -1, "chest.r", "frontShoulder.r", "frontUpperLeg.r", "frontCalf.r", "frontAnkle.r"),
                new Bein(this, "links hinten", false, 1, "hip.l", "shoulder.l", "thigh.l", "backCalf.l", "backAnkle.l"),
                new Bein(this, "rechts hinten", false, -1, "hip.r", "shoulder.r", "thigh.r", "backCalf.r", "backAnkle.r")};
        hueftHoehe = 0.5 * (kopf[beine[2].glied1][2] + kopf[beine[3].glied1][2]);
    }

    /** Liest den Körper aus der Datei im Klassenpfad. */
    public static Pferdekoerper lade() {
        try (InputStream in = Pferdekoerper.class.getResourceAsStream(DATEI)) {
            if (in == null) throw new IllegalStateException("pferd.netz fehlt im Klassenpfad: " + DATEI);
            byte[] alles = in.readAllBytes();
            return new Pferdekoerper(ByteBuffer.wrap(alles).order(ByteOrder.LITTLE_ENDIAN));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Nummer eines Knochens nach Namen. */
    public int index(String n) {
        Integer i = nach.get(n);
        if (i == null) throw new IllegalArgumentException("kein Knochen " + n);
        return i;
    }

    /** Nummer oder −1. */
    public int suche(String n) { Integer i = nach.get(n); return i == null ? -1 : i; }

    public double laenge(int b) { return abstand(kopf[b], spitze[b]); }

    /** Steuerknochen der Datei (IK-Ziele und Pole) verformen nichts. */
    public boolean steuer(int b) {
        String n = name[b];
        return n.startsWith("frontLegIK") || n.startsWith("backLegIK") || n.startsWith("tailIK") || n.startsWith("pole");
    }

    /** Hängt der Knochen b (oder ein Vorfahr) an a? */
    public boolean unter(int b, int a) {
        for (int i = b; i >= 0; i = eltern[i]) if (i == a) return true;
        return false;
    }

    static double abstand(double[] a, double[] b) {
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return Math.sqrt(x * x + y * y + z * z);
    }
}
