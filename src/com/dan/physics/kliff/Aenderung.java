package com.dan.physics.kliff;

/**
 * Die Änderung der Oberfläche (seit Sylt 2 U8a, wie v1.0 {@code sylt.scene.Aenderung}): ein Raster zu 1 m über dem Band
 * des Kliffs im örtlichen Raum ({@link Kante}), in dem Abbrüche, Sturzkegel und der Abtrag in der nächsten Flut die Höhe
 * ändern (m, auf das gemessene Gelände). Bilinear zwischen den Zellmitten wie eine Textur mit linearem Filter; darum
 * stimmen Bild und Physik.
 */
public final class Aenderung {
    public final double x0, z0, cell;
    public final int nx, nz;
    public final float[] d;
    private int di0 = Integer.MAX_VALUE, dj0 = Integer.MAX_VALUE, di1 = -1, dj1 = -1;

    public Aenderung(double x0, double z0, double cell, int nx, int nz) {
        this.x0 = x0;
        this.z0 = z0;
        this.cell = cell;
        this.nx = nx;
        this.nz = nz;
        d = new float[nx * nz];
    }

    public double cx(int i) { return x0 + (i + 0.5) * cell; }
    public double cz(int j) { return z0 + (j + 0.5) * cell; }
    public int i(double x) { return (int) Math.floor((x - x0) / cell); }
    public int j(double z) { return (int) Math.floor((z - z0) / cell); }

    /** Änderung der Zelle (i, j) um dh (m); merkt das Rechteck. Gibt die Volumenänderung zurück (m³). */
    public double add(int i, int j, double dh) {
        if (i < 0 || j < 0 || i >= nx || j >= nz || dh == 0) return 0;
        int k = j * nx + i;
        float alt = d[k];
        d[k] += (float) dh;
        di0 = Math.min(di0, i); dj0 = Math.min(dj0, j); di1 = Math.max(di1, i); dj1 = Math.max(dj1, j);
        return (d[k] - alt) * cell * cell;   // genau, was im float steht
    }

    /** Wert der Zelle (m). */
    public double at(int i, int j) { return i < 0 || j < 0 || i >= nx || j >= nz ? 0 : d[j * nx + i]; }

    /** Bilinear zwischen den Zellmitten, außen 0. */
    public double delta(double x, double z) {
        double u = (x - x0) / cell - 0.5, v = (z - z0) / cell - 0.5;
        if (u < -0.5 || v < -0.5 || u > nx - 0.5 || v > nz - 0.5) return 0;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fx = u - i, fz = v - j;
        double a = clampAt(i, j), b = clampAt(i + 1, j), c = clampAt(i, j + 1), e = clampAt(i + 1, j + 1);
        return (a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + e * fx) * fz;
    }

    private double clampAt(int i, int j) {
        i = Math.max(0, Math.min(nx - 1, i));
        j = Math.max(0, Math.min(nz - 1, j));
        return d[j * nx + i];
    }

    /** Das geänderte Rechteck seit dem letzten Abholen {i0, j0, i1, j1} oder null. */
    public int[] nimm() {
        if (di1 < 0) return null;
        int[] r = {di0, dj0, di1, dj1};
        di0 = dj0 = Integer.MAX_VALUE;
        di1 = dj1 = -1;
        return r;
    }

    /** Summe der Änderung (m³), positiv und negativ getrennt. */
    public double[] volumen() {
        double p = 0, n = 0, a = cell * cell;
        for (float v : d) { if (v > 0) p += v * a; else n += v * a; }
        return new double[]{p, n};
    }
}
