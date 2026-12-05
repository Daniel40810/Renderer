package com.dan.render.wellenstudio;

/**
 * Der einlaufende Seegang draußen, seewärts des Gitters (Wellenstudio WS1): je Einzelwelle Amplitude (m), ω (rad/s),
 * kx, ky (rad/m, lokal) und Phase. lauf füllt sie aus dem Spektrum des Lösers (render kennt physics nicht).
 */
public record Einzelwellen(double[] a, double[] omega, double[] kx, double[] ky, double[] phi) { }
