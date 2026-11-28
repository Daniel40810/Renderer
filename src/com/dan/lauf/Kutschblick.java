package com.dan.lauf;

import com.dan.core.raum.Blick;

/**
 * Der Blick vom Bock eines Pferdebusses (K3, Werkbuch HalligHooge 181, F290 B, F298 A): Das Auge sitzt neben dem Kutscher
 * auf dem Bock ({@code Gespann.Bauart.beifahrerAuge}), fest am Kasten, ohne Wiegen (das Auge folgt der Höhe des Kastens,
 * nicht seinem Nicken und Wanken). Die Maus dreht frei: Die Richtung dreht sich mit dem Kasten mit, dazu kommt, was die Maus
 * seit dem letzten Bild gedreht hat. Ohne sichtbares Gespann (im Stall) bleibt der Blick, wo er ist.
 */
public final class Kutschblick implements Kamera {
    public static final String VERSION = "0.1";
    private final Kutschen kutschen;
    /** Das Gespann (0 …). */
    public final int nr;
    /** Erste Richtung gegen die Fahrt (Grad), Neigung, Bildwinkel. */
    public double richtung, neigung = -4, bildwinkel = 70;
    private double kursAlt = Double.NaN, richtungAlt = Double.NaN;
    /** Seit dem letzten Bild: Auge (UTM, m NHN), Kurs des Kastens (Grad). */
    public final double[] auge = new double[3];
    public double kurs = Double.NaN;

    public Kutschblick(Kutschen k, int nr) {
        this.kutschen = k;
        this.nr = nr;
    }

    @Override public Blick weiter(double dt, double szenenzeit, Blick jetzt) {
        if (nr < 0 || nr >= kutschen.gespanne.length || !kutschen.sichtbar(nr)) { kursAlt = Double.NaN; return null; }
        double[] a = kutschen.gespanne[nr].kutschblick();
        auge[0] = a[0];
        auge[1] = a[1];
        auge[2] = a[2];
        kurs = (Math.toDegrees(a[3]) + 360) % 360;
        Blick b = jetzt.kopie();
        b.ost = a[0];
        b.nord = a[1];
        b.hoehe = a[2];
        if (Double.isNaN(kursAlt)) {
            b.richtung = (kurs + richtung + 360) % 360;
            b.neigung = neigung;
            b.bildwinkel = bildwinkel;
        } else {
            // die Maus hat seit dem letzten Bild von richtungAlt nach jetzt.richtung gedreht; der Kasten von kursAlt nach kurs
            double maus = Math.IEEEremainder(jetzt.richtung - richtungAlt, 360);
            double kasten = Math.IEEEremainder(kurs - kursAlt, 360);
            b.richtung = (richtungAlt + maus + kasten + 720) % 360;
        }
        b.rollen = 0;
        kursAlt = kurs;
        richtungAlt = b.richtung;
        return b;
    }
}
