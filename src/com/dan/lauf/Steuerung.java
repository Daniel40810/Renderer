package com.dan.lauf;

import com.dan.core.gitter.Gelaende;
import com.dan.core.gitter.Gitter;
import com.dan.core.raum.Blick;

import java.awt.Component;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.time.Instant;

/**
 * Die Kamera mit Maus und Tasten (Werkbuch HalligHooge Teil B, B.3; aus {@code lauf.demo.BildDemo} herausgezogen):
 * Ziehen mit der Maus dreht und neigt, das Rad ändert den Bildwinkel; W A S D bewegen (mit Umschalt zehnmal
 * schneller), Q und E heben und senken. Die Geschwindigkeit wächst mit der Höhe über dem Boden. Seit S3c-5 (SF29 A)
 * bleibt das Auge über dem Wasser ({@link #wasser}). Seit FG1 (Werkbuch HalligHooge 192) gibt es dazu den Modus zu Fuß
 * ({@link #zuFuss(boolean)}): Dann dreht die Steuerung nur, und die Tasten gehen als Wunsch an den {@link Gehblick}.
 * <p>
 * Die Ereignisse kommen im Faden der Oberfläche, {@link #bewegen} ruft die Bildschleife; beides ist gesperrt.
 */
public final class Steuerung {
    private final Blick blick = new Blick();
    private double vor, seit, hoch, dreh, neig, schnell = 1, boden;
    /**
     * Seit S3c-5 (SF29 A): Wasser am Ort (Ost, Nord → {Spiegel m NHN oder NaN, Hs m}), von der Bühne gesetzt; null: ohne.
     * Das Auge bleibt mindestens {@link #ueberWasser} m über Spiegel plus Hs/2.
     */
    public volatile java.util.function.BiFunction<Double, Double, double[]> wasser;
    /** Mindesthöhe über dem Wasser (m), aus der zuletzt gesetzten Ansicht. */
    private double ueberWasser = Ansicht.UEBER_WASSER;
    private int mx, my;
    /**
     * Seit FG1 (Werkbuch HalligHooge 192, F318 A): zu Fuß. Die Steuerung dreht und neigt dann nur (Maus wie sonst, dazu die
     * Pfeiltasten); W A S D gehen als Wunsch an den {@link Gehblick} ({@link #wunsch}), Q und E sind ohne Wirkung, und das
     * Auge wird weder über den Boden noch über das Wasser gehoben (wer watet, bleibt im Wasser).
     */
    private volatile boolean zuFuss;
    private double pfeilDreh, pfeilNeig;
    /** Zu Fuß: Drehen und Neigen mit den Pfeiltasten (Grad je s) [G]. */
    public static final double PFEIL_DREH = 60, PFEIL_NEIG = 40;

    /** Seit FG1: schaltet den Modus zu Fuß (die Bühne, solange ein {@link Gehblick} gilt). */
    public void zuFuss(boolean an) { zuFuss = an; }

    public boolean zuFuss() { return zuFuss; }

    /** Seit FG1: der Wunsch der Tasten {vor, seit, schnell}: −1 … 1, −1 … 1, 10 mit Umschalt, sonst 1. */
    public synchronized double[] wunsch() { return new double[] {vor, seit, schnell}; }

    /** Hängt Maus und Tasten an eine Komponente (die Leinwand). */
    public void anbringen(Component c) {
        MouseAdapter m = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                mx = e.getX();
                my = e.getY();
                c.requestFocus();
            }

            @Override public void mouseDragged(MouseEvent e) {
                synchronized (Steuerung.this) {
                    double s = blick.bildwinkel / Math.max(1, c.getHeight());
                    dreh -= (e.getX() - mx) * s;
                    neig += (e.getY() - my) * s;
                }
                mx = e.getX();
                my = e.getY();
            }

            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                synchronized (Steuerung.this) {
                    blick.bildwinkel = Math.max(5, Math.min(100, blick.bildwinkel * Math.pow(1.1, e.getWheelRotation())));
                }
            }
        };
        c.addMouseListener(m);
        c.addMouseMotionListener(m);
        c.addMouseWheelListener(m);
        c.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) { taste(e, 1); }

            @Override public void keyReleased(KeyEvent e) { taste(e, 0); }
        });
        // seit FG1: verliert die Leinwand den Fokus, kommt kein keyReleased mehr; ohne dies ginge die Person weiter
        c.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusLost(java.awt.event.FocusEvent e) {
                synchronized (Steuerung.this) {
                    vor = seit = hoch = pfeilDreh = pfeilNeig = 0;
                    schnell = 1;
                }
            }
        });
    }

    private synchronized void taste(KeyEvent e, int an) {
        schnell = e.isShiftDown() ? 10 : 1;
        switch (e.getKeyCode()) {
            case KeyEvent.VK_W -> vor = an;
            case KeyEvent.VK_S -> vor = -an;
            case KeyEvent.VK_D -> seit = an;
            case KeyEvent.VK_A -> seit = -an;
            case KeyEvent.VK_Q -> hoch = an;
            case KeyEvent.VK_E -> hoch = -an;
            // seit FG1 (F318 A): die Pfeiltasten drehen und neigen, nur zu Fuß und nie mit Strg oder Alt (Zeitleiste)
            case KeyEvent.VK_RIGHT -> pfeilDreh = an == 1 && (e.isControlDown() || e.isAltDown()) ? pfeilDreh : an;
            case KeyEvent.VK_LEFT -> pfeilDreh = an == 1 && (e.isControlDown() || e.isAltDown()) ? pfeilDreh : -an;
            case KeyEvent.VK_UP -> pfeilNeig = an == 1 && (e.isControlDown() || e.isAltDown()) ? pfeilNeig : an;
            case KeyEvent.VK_DOWN -> pfeilNeig = an == 1 && (e.isControlDown() || e.isAltDown()) ? pfeilNeig : -an;
            default -> { }
        }
    }

    /** Je Bild: wendet Maus und Tasten seit dem vorigen Bild an; das Auge bleibt mindestens 1 m über dem Boden. */
    public synchronized void bewegen(double dt, Gelaende gel) {
        if (zuFuss) {                                                       // seit FG1: nur drehen und neigen
            blick.richtung = ((blick.richtung + dreh + pfeilDreh * PFEIL_DREH * dt) % 360 + 360) % 360;
            blick.neigung = Math.max(-89, Math.min(89, blick.neigung + neig + pfeilNeig * PFEIL_NEIG * dt));
            dreh = neig = 0;
            return;
        }
        blick.richtung = (blick.richtung + dreh + 360) % 360;
        blick.neigung = Math.max(-89, Math.min(89, blick.neigung + neig));
        dreh = neig = 0;
        double v = Math.max(5, blick.hoehe - boden) * dt * schnell;
        double a = Math.toRadians(blick.richtung);
        blick.ost += v * (vor * Math.sin(a) + seit * Math.cos(a));
        blick.nord += v * (vor * Math.cos(a) - seit * Math.sin(a));
        boden = gel != null ? gel.hoehe(blick.ost, blick.nord, 1) : 0;
        blick.hoehe = Math.max(boden + 1.0, blick.hoehe + hoch * v);
        ueberWasser();
    }

    /** Seit S3c-5 (SF29 A): hebt das Auge über das Wasser am Ort, wenn die Bühne es kennt. */
    private void ueberWasser() {
        java.util.function.BiFunction<Double, Double, double[]> w = wasser;
        if (w == null) return;
        double[] e = w.apply(blick.ost, blick.nord);
        if (e != null) Ansicht.hebe(blick, e[0], e[1], ueberWasser);
    }

    /** Setzt den Blick auf eine Ansicht (siehe {@link Ansicht#setze}). */
    public synchronized void setze(Ansicht a, Gelaende gel, Gitter utm, Instant zeit) {
        a.setze(blick, gel, utm, zeit);
        boden = gel != null ? gel.hoehe(blick.ost, blick.nord, 1) : 0;
        dreh = neig = 0;
        ueberWasser = a.ueberWasser;
        ueberWasser();
    }

    /** Setzt den Blick frei. */
    public synchronized void setze(double ost, double nord, double hoehe, double richtung, double neigung, double bildwinkel) {
        blick.ost = ost;
        blick.nord = nord;
        blick.hoehe = hoehe;
        blick.richtung = richtung;
        blick.neigung = neigung;
        blick.bildwinkel = bildwinkel;
    }

    /** Der Blick dieses Augenblicks, als Kopie. */
    public synchronized Blick blick() { return blick.kopie(); }
}
