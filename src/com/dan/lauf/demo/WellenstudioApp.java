package com.dan.lauf.demo;

import com.dan.core.gpu.Ablauf;
import com.dan.core.gpu.Flaeche;
import com.dan.core.gpu.Geraet;
import com.dan.core.raum.Blick;
import com.dan.fbutton.FButton;
import com.dan.fcombobox.FComboBox;
import com.dan.fframe.FFrame;
import com.dan.flabel.FLabel;
import com.dan.fslider.FSlider;
import com.dan.render.wellenstudio.Ansicht;
import com.dan.render.wellenstudio.Ort;
import com.dan.lauf.Wellenstudio;
import com.dan.render.wellenstudio.Vergleich;
import java.awt.BorderLayout;
import java.awt.Canvas;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.OutputStream;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.DoubleConsumer;
import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;
import javax.swing.WindowConstants;

/**
 * Das Wellenstudio als Anwendung (Werkbuch Wellenstudio 1, WS1; in lauf.demo, weil nur dort FStyle zu Hause ist): ein
 * Fenster mit dem Bild des {@link Wellenstudio} und den Reglern für
 * Seegang, Wind, Wasserstand, Schwebstoff und Stunde; Ansichten zu den Referenzfotos; Vergleich mit dem Foto als Schieber
 * oder Überblendung; Standbild und Video auf Knopfdruck.
 * <p>
 * Bedienung im Bild: ziehen mit links dreht den Blick, mit rechts verschiebt das Auge, das Rad ändert den Bildwinkel;
 * W/S/A/D gehen, Q/E heben und senken, Leertaste hält die Zeit an.
 * <p>
 * Aufruf: {@code Wellenstudio [Ordner der Referenzbilder] [Ablage]}; Vorgabe: {@code ..\HalligHooge\docs\img} und
 * {@code ..\HalligHooge\docs\status\wellenstudio}.
 */
public final class WellenstudioApp {
    private static final Color GRUND = new Color(14, 22, 32), SCHRIFT = new Color(205, 220, 232), AKZENT = new Color(120, 200, 215);

    private final File referenzen, ablage;
    private final Canvas leinwand = new Canvas();
    private final ConcurrentLinkedQueue<Runnable> auftraege = new ConcurrentLinkedQueue<>();
    private volatile Wellenstudio studio;
    private volatile boolean laeuft = true, angehalten;
    private volatile double zeitraffer = 1;
    private final FLabel status = new FLabel(" ");
    // Kamera (lokal im Gitter)
    private volatile double xi, zeta, hoeheUeber = 1.7, richtung, neigung = -4, bildwinkel = 36;
    private volatile Ansicht ansicht = Ansicht.ALLE.get(0);
    private volatile Ort ort;
    private File gelaende;
    /** Orte: Name, Ost, Nord (Punkt am Ufer), Azimut zum Ufer, Wasserstand (m NHN); der erste ist der gerade Strand. */
    static final Object[][] ORTE = {
            {"Gerader Strand (zwei Sandbänke)", 0.0, 0.0, 90.0, 0.0},
            {"Steiler Strand (Shorebreak)", -1.0, 0.0, 90.0, 0.0},          // seit WS5c
            {"Japsand West (TrilaWatt)", 466_300.0, 6_047_300.0, 85.0, 1.5},
            {"Westspitze Hooge (TrilaWatt, DGM1)", 468_290.0, 6_047_690.0, 79.0, 3.0}};

    public static void main(String[] args) throws Exception {
        File ref = new File(args.length > 0 ? args[0] : "..\\HalligHooge\\docs\\img");
        File abl = new File(args.length > 1 ? args[1] : "..\\HalligHooge\\docs\\status\\wellenstudio");
        new WellenstudioApp(ref, abl).starte();
    }

    WellenstudioApp(File referenzen, File ablage) {
        this.referenzen = referenzen;
        this.ablage = ablage;
        // das Gelände des Gebiets: neben den Fotos (docs\img oder docs\img\referenz) im Projekt, sonst auf D:
        gelaende = new File(System.getProperty("studio.gelaende", ""));
        for (String r : new String[] {"..\\..\\daten\\gebiet\\gelaende", "..\\..\\..\\daten\\gebiet\\gelaende"})
            if (!gelaende.isDirectory()) gelaende = new File(referenzen, r);
        if (!gelaende.isDirectory()) gelaende = new File("D:\\Daten\\HalligHooge\\gebiet\\gelaende");
    }

    private static Ort ortBauen(Object[] o, File gelaende, int nx, int ny, double dx) throws java.io.IOException {
        if ((Double) o[1] == 0.0) return Ort.gerade(nx, ny, dx, 0.0, 7.0, 465_400, 6_048_800, 90);
        if ((Double) o[1] == -1.0) return Ort.steil(nx, ny, dx, 0.0, 7.0, 465_400, 6_048_800, 90);
        return Ort.ausGelaende((String) o[0], gelaende, (Double) o[1], (Double) o[2], (Double) o[3], nx, ny, dx, (Double) o[4]);
    }

    void starte() throws Exception {
        FFrame[] f = new FFrame[1];
        EventQueue.invokeAndWait(() -> {
            f[0] = new FFrame("Wellenstudio " + Wellenstudio.VERSION + " – Brandung im Löser");
            f[0].setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            JPanel p = f[0].getComponentPane();
            p.setLayout(new BorderLayout());
            leinwand.setBackground(Color.BLACK);
            leinwand.setPreferredSize(new Dimension(1280, 720));
            p.add(leinwand, BorderLayout.CENTER);
            JScrollPane sp = new JScrollPane(pult());
            sp.setPreferredSize(new Dimension(390, 720));
            sp.setHorizontalScrollBarPolicy(javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            sp.setBorder(BorderFactory.createEmptyBorder());
            sp.getViewport().setBackground(GRUND);
            sp.getVerticalScrollBar().setUnitIncrement(16);
            // seit WS1e links: die Leinwand (schwer, Vulkan) wird bei Skalierung unter Windows größer als ihr Platz und deckte
            // rechts den Anfang der Regler zu; links beginnt sie erst nach den Reglern
            p.add(sp, BorderLayout.WEST);
            status.setForeground(SCHRIFT);
            status.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            p.add(status, BorderLayout.SOUTH);
            f[0].setPreferredFrameSize(new Dimension(1640, 860));
            f[0].pack();
            f[0].setExtendedState(JFrame.MAXIMIZED_BOTH);
            f[0].setVisible(true);
            f[0].addWindowListener(new java.awt.event.WindowAdapter() {
                @Override public void windowClosed(java.awt.event.WindowEvent e) { laeuft = false; }
            });
            steuerung();
        });
        Thread.sleep(400);
        schleife();
        EventQueue.invokeLater(() -> f[0].dispose());
        System.exit(0);
    }

    // ------------------------------------------------------------------ Bildschleife (eigener Faden: Gerät, Löser, Bild)

    private void schleife() throws Exception {
        Geraet.Optionen o = new Geraet.Optionen();
        o.flaeche = true;
        o.strahlen = false;
        int nx = Integer.getInteger("studio.nx", 512), ny = Integer.getInteger("studio.ny", 512);
        double dx = Double.parseDouble(System.getProperty("studio.dx", "1.0"));
        try (Geraet g = new Geraet(o); Flaeche fl = new Flaeche(g, leinwand, true)) {
            for (int i = 0; i < 50 && (fl.breite() == 0 || fl.hoehe() == 0); i++) { Thread.sleep(100); fl.neuBauen(); }
            ort = ortBauen(ORTE[0], gelaende, nx, ny, dx);
            studio = new Wellenstudio(g, ort, Math.max(16, fl.breite()), Math.max(16, fl.hoehe()));
            try {
                studio.vergleich.art = Vergleich.Art.AUS;
                waehle(Ansicht.ALLE.get(0), true);
                long letzte = System.nanoTime();
                double fps = 0, msLoeser = 0;
                int n = 0;
                long tFps = letzte;
                while (laeuft) {
                    Runnable r;
                    while ((r = auftraege.poll()) != null) r.run();
                    Object[] neuerOrt = ortWunsch;
                    if (neuerOrt != null) {
                        ortWunsch = null;
                        g.ruhe();
                        Vergleich.Art va = studio.vergleich.art;
                        studio.close();
                        ort = ortBauen(neuerOrt, gelaende, nx, ny, dx);
                        studio = new Wellenstudio(g, ort, Math.max(16, fl.breite()), Math.max(16, fl.hoehe()));
                        studio.wasserstand = (Double) neuerOrt[4];
                        studio.loeser.wasserstand(studio.wasserstand);
                        studio.loeser.anfang();
                        studio.vergleich.art = va;
                        waehle(ansicht, true);
                        EventQueue.invokeLater(() -> setze("wasserstand", studio.wasserstand));
                    }
                    final Wellenstudio st = studio;
                    long jetzt = System.nanoTime();
                    double dt = Math.min(0.1, (jetzt - letzte) * 1e-9);
                    letzte = jetzt;
                    Blick b = blick();
                    final double dtl = angehalten ? 0 : dt * zeitraffer;
                    boolean ok = fl.bild(null, 0, (c, ziel) -> {
                        if (st.rahmen.ziel().breite != ziel.breite || st.rahmen.ziel().hoehe != ziel.hoehe) {
                            g.ruhe();
                            st.rahmen.groesse(ziel.breite, ziel.hoehe);
                        }
                        Ablauf a = new Ablauf(g, g.grafik);
                        if (dtl > 0) st.laufe(a, dtl);
                        st.bild(a, b.groesse(ziel.breite, ziel.hoehe), ziel, dt);
                        a.aufnehmen(c, null);
                    });
                    if (!ok) Thread.sleep(20);
                    n++;
                    if (jetzt - tFps > 500_000_000L) {
                        fps = n / ((jetzt - tFps) * 1e-9);
                        n = 0;
                        tFps = jetzt;
                        String s = String.format(Locale.GERMANY, "  %.1f Bilder/s   Modellzeit %.1f s   Schritt %.4f s   Gitter %d × %d zu %.2f m   Wasserstand %.2f m NHN   Hs %.1f m  Tp %.1f s  Wind %.0f m/s   %s   %s",
                                fps, st.loeser.zeit, st.dt(), ort.nx, ort.ny, ort.dx, st.wasserstand, st.hs, st.tp, st.wind, angehalten ? "ANGEHALTEN" : "läuft ×" + zeitraffer, g.name);
                        EventQueue.invokeLater(() -> status.setText(s));
                    }
                }
                g.ruhe();
            } finally {
                g.ruhe();
                studio.close();
            }
        }
    }

    private volatile Object[] ortWunsch;

    private Blick blick() {
        double a = Math.toRadians(ort.azimut);
        Blick b = new Blick();
        b.ost = ort.ost0 + xi * Math.sin(a) - zeta * Math.cos(a);
        b.nord = ort.nord0 + xi * Math.cos(a) + zeta * Math.sin(a);
        b.hoehe = Math.max(ort.boden(xi, zeta), studio.wasserstand - 5) + hoeheUeber;
        b.richtung = ((richtung % 360) + 360) % 360;
        b.neigung = neigung;
        b.bildwinkel = bildwinkel;
        b.nah = 0.05;
        return b;
    }

    /** Eine Ansicht: Kamera, Foto und (mitLage) die Lage des Fotos; im Faden der Schleife. */
    private void waehle(Ansicht an, boolean mitLage) {
        Wellenstudio st = studio;
        ansicht = an;
        // seit WS5c: die Ansicht bringt ihren Ort mit (gerader oder steiler Strand); ein Gelände aus TrilaWatt bleibt
        if (mitLage && (ort.name.equals("Gerader Strand") || ort.name.equals("Steiler Strand"))) {
            Object[] soll = Ansicht.STEIL.equals(an.ort()) ? ORTE[1] : ORTE[0];
            boolean steil = ort.name.equals("Steiler Strand");
            if (steil != (soll == ORTE[1])) {
                ortWunsch = soll;                                            // die Schleife baut neu und wählt dann wieder
                return;
            }
        }
        zeta = an.laengs() * ort.ny * ort.dy;
        xi = ort.uferBei(mitLage ? an.wasserstand() : st.wasserstand, zeta) + an.vorUfer();   // seit WS5a am Ufer beim Wasserstand
        hoeheUeber = an.augenhoehe();
        richtung = ort.azimut + 180 + an.seitlich();
        neigung = an.neigung();
        bildwinkel = an.bildwinkel();
        try {
            st.vergleich.foto(an.referenz() == null ? null : StudioBilder.foto(referenzen, an.referenz()));
        } catch (Exception e) {
            st.vergleich.foto(null);
        }
        if (mitLage) {
            st.lage(an);
            st.seegang();
            EventQueue.invokeLater(this::reglerNachLage);
        }
    }

    // ------------------------------------------------------------------ Bedienfeld

    private final java.util.Map<String, FSlider> regler = new java.util.HashMap<>();

    /** Eine Spalte, die so breit ist wie der sichtbare Teil der Rolle (seit WS1c: vorher schnitt sie die Werte ab). */
    private static final class Spalte extends JPanel implements javax.swing.Scrollable {
        Spalte() { super(new GridBagLayout()); }
        private int zeile;
        @Override public java.awt.Component add(java.awt.Component c) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0;
            g.gridy = zeile++;
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.insets = new Insets(1, 0, 1, 0);
            super.add(c, g);
            return c;
        }
        void ende() {
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0;
            g.gridy = zeile++;
            g.weighty = 1;
            super.add(new JPanel() {{ setOpaque(false); }}, g);
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) { return 16; }
        @Override public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) { return 160; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    private JComponent pult() {
        Spalte p = new Spalte();
        p.setBackground(GRUND);
        p.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 14));
        p.add(ueberschrift("Ort"));
        FComboBox orte = new FComboBox(java.util.Arrays.stream(ORTE).map(o -> (String) o[0]).toArray(String[]::new));
        orte.addActionListener(e -> ortWunsch = ORTE[orte.getSelectedIndex()]);
        p.add(orte);
        p.add(ueberschrift("Ansicht"));
        FComboBox an = new FComboBox(Ansicht.ALLE.stream().map(Ansicht::name).toArray(String[]::new));
        an.addActionListener(e -> {
            Ansicht a = Ansicht.ALLE.get(an.getSelectedIndex());
            auftraege.add(() -> waehle(a, true));
        });
        p.add(an);
        p.add(ueberschrift("Seegang am Rand"));
        p.add(regler("hs", "Hs", 0.1, 3.5, 1.6, "%.1f m", v -> { studio.hs = v; auftraege.add(studio::seegang); }));
        p.add(regler("tp", "Tp", 3, 14, 7, "%.1f s", v -> { studio.tp = v; auftraege.add(studio::seegang); }));
        p.add(regler("richtung", "Richtung zur Normalen", -45, 45, 0, "%.0f°", v -> { studio.richtung = v; auftraege.add(studio::seegang); }));
        p.add(regler("spreizung", "Spreizung s", 0, 80, 40, "%.0f", v -> { studio.spreizung = v; auftraege.add(studio::seegang); }));
        p.add(ueberschrift("Wind und Wasser"));
        p.add(regler("wind", "Wind U10", 0, 30, 12, "%.0f m/s", v -> studio.wind = v));
        p.add(regler("windrichtung", "Wind zur Normalen", -90, 90, 0, "%.0f°", v -> studio.windRichtung = v));
        p.add(regler("wasserstand", "Wasserstand", -1.5, 3.5, 0, "%.2f m NHN", v -> auftraege.add(() -> { studio.wasserstand = v; studio.loeser.wasserstand(v); studio.seegang(); })));
        p.add(regler("schwebstoff", "Schwebstoff", 0, 1, 0.5, "%.2f", v -> studio.bild.schwebstoff = v));
        p.add(ueberschrift("Licht und Bild"));
        p.add(regler("stunde", "Stunde (Ortszeit)", 6, 20.5, 14, "%.2f h", v -> studio.stunde = v));
        p.add(regler("durchscheinen", "Durchscheinen der Kämme", 0, 3, 1, "%.2f", v -> studio.bild.durchscheinen = v));
        p.add(regler("schaum", "Deckung des Schaums", 0, 2, 1, "%.2f", v -> studio.bild.schaumDeckung = v));
        p.add(regler("kurz", "Kurze Windwellen", 0, 2.5, 1, "%.2f", v -> studio.bild.faktorKurz = v));
        p.add(regler("raffer", "Zeitraffer", 0.1, 4, 1, "%.2f ×", v -> zeitraffer = v));
        p.add(ueberschrift("Vergleich mit dem Foto"));
        FComboBox vg = new FComboBox(new String[] {"aus", "Schieber", "Überblenden"});
        vg.addActionListener(e -> studio.vergleich.art = Vergleich.Art.values()[vg.getSelectedIndex()]);
        p.add(vg);
        p.add(regler("teilung", "Schieber / Deckung", 0, 1, 0.5, "%.2f", v -> { studio.vergleich.teilung = v; studio.vergleich.deckung = v; }));
        p.add(ueberschrift("Ablage"));
        FButton neu = new FButton("Neu anlaufen lassen");
        neu.addActionListener(e -> auftraege.add(() -> { studio.loeser.anfang(); studio.feld.neu(); studio.seegang(); }));
        FButton foto = new FButton("Standbild mit Foto");
        foto.addActionListener(e -> auftraege.add(this::standbild));
        FButton video = new FButton("Video 20 s");
        video.addActionListener(e -> auftraege.add(this::video));
        for (JComponent c : List.of(neu, foto, video)) {
            c.setPreferredSize(new Dimension(300, 34));
            p.add(c);
        }
        FLabel hilfe = new FLabel("<html><body style='width:300px'>Im Bild: links ziehen dreht den Blick, rechts ziehen verschiebt das Auge, Rad = Bildwinkel. W/S/A/D gehen, Q/E heben/senken, Leertaste hält an.</body></html>");
        hilfe.setForeground(new Color(150, 170, 185));
        p.add(abstand(8));
        p.add(hilfe);
        p.ende();
        return p;
    }

    private void reglerNachLage() {
        Wellenstudio st = studio;
        setze("hs", st.hs);
        setze("tp", st.tp);
        setze("spreizung", st.spreizung);
        setze("wind", st.wind);
        setze("stunde", st.stunde);
        setze("schwebstoff", st.bild.schwebstoff);
        setze("wasserstand", st.wasserstand);                           // seit WS5a je Ansicht
    }

    private boolean stillSetzen;

    private void setze(String name, double v) {
        FSlider s = regler.get(name);
        if (s == null) return;
        double[] b = (double[]) s.getClientProperty("bereich");
        stillSetzen = true;
        s.setValue((int) Math.round((v - b[0]) / (b[1] - b[0]) * 1000));
        stillSetzen = false;
        ((Runnable) s.getClientProperty("beschriften")).run();
    }

    private JComponent regler(String name, String titel, double min, double max, double start, String format, DoubleConsumer was) {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        p.setAlignmentX(0f);
        p.setPreferredSize(new Dimension(300, 54));
        FLabel l = new FLabel(titel);
        l.setForeground(SCHRIFT);
        FLabel w = new FLabel("");
        w.setForeground(AKZENT);
        w.setHorizontalAlignment(SwingConstants.RIGHT);
        FSlider s = new FSlider(0, 1000, (int) Math.round((start - min) / (max - min) * 1000));
        s.putClientProperty("bereich", new double[] {min, max});
        Runnable beschriften = () -> w.setText(String.format(Locale.GERMANY, format, min + (max - min) * s.getValue() / 1000.0));
        s.putClientProperty("beschriften", beschriften);
        beschriften.run();
        s.addChangeListener(e -> {
            beschriften.run();
            if (!stillSetzen && studio != null) was.accept(min + (max - min) * s.getValue() / 1000.0);
        });
        regler.put(name, s);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 0, 0, 0);
        c.gridx = 0; c.gridy = 0; c.weightx = 1; c.anchor = GridBagConstraints.WEST;
        p.add(l, c);
        c.gridx = 1; c.weightx = 0; c.anchor = GridBagConstraints.EAST;
        p.add(w, c);
        c.gridx = 0; c.gridy = 1; c.gridwidth = 2; c.fill = GridBagConstraints.HORIZONTAL;
        p.add(s, c);
        return p;
    }

    private static JComponent ueberschrift(String t) {
        FLabel l = new FLabel(t);
        l.setForeground(new Color(150, 215, 225));
        l.setFont(l.getFont().deriveFont(Font.BOLD, 14f));
        l.setBorder(BorderFactory.createEmptyBorder(12, 0, 4, 0));
        l.setAlignmentX(0f);
        return l;
    }

    private static JComponent abstand(int h) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setMaximumSize(new Dimension(10, h));
        p.setPreferredSize(new Dimension(10, h));
        return p;
    }

    // ------------------------------------------------------------------ Kamera

    private void steuerung() {
        MouseAdapter m = new MouseAdapter() {
            int x0, y0;
            @Override public void mousePressed(MouseEvent e) { x0 = e.getX(); y0 = e.getY(); leinwand.requestFocus(); }
            @Override public void mouseDragged(MouseEvent e) {
                int dx = e.getX() - x0, dy = e.getY() - y0;
                x0 = e.getX();
                y0 = e.getY();
                double grad = bildwinkel / Math.max(1, leinwand.getHeight());
                if (javax.swing.SwingUtilities.isRightMouseButton(e)) {
                    double a = Math.toRadians(richtung - ort.azimut);
                    double vor = -dy * 0.1, quer = -dx * 0.1;
                    // vorwärts in Blickrichtung (lokal), quer dazu
                    double ax = Math.cos(a), az = -Math.sin(a);
                    xi += vor * ax + quer * az;
                    zeta += vor * az - quer * ax;
                } else {
                    richtung -= dx * grad;
                    neigung = Math.max(-89, Math.min(60, neigung + dy * grad));
                }
            }
            @Override public void mouseWheelMoved(MouseWheelEvent e) { bildwinkel = Math.max(5, Math.min(100, bildwinkel * Math.pow(1.08, e.getPreciseWheelRotation()))); }
        };
        leinwand.addMouseListener(m);
        leinwand.addMouseMotionListener(m);
        leinwand.addMouseWheelListener(m);
        leinwand.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                double a = Math.toRadians(richtung - ort.azimut), s = e.isShiftDown() ? 10 : 2;
                double ax = Math.cos(a), az = -Math.sin(a);
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_W -> { xi += s * ax; zeta += s * az; }
                    case KeyEvent.VK_S -> { xi -= s * ax; zeta -= s * az; }
                    case KeyEvent.VK_A -> { xi -= s * az; zeta += s * ax; }
                    case KeyEvent.VK_D -> { xi += s * az; zeta -= s * ax; }
                    case KeyEvent.VK_Q -> hoeheUeber = Math.min(200, hoeheUeber + 0.5 * s);
                    case KeyEvent.VK_E -> hoeheUeber = Math.max(0.3, hoeheUeber - 0.5 * s);
                    case KeyEvent.VK_SPACE -> angehalten = !angehalten;
                    default -> { }
                }
            }
        });
    }

    // ------------------------------------------------------------------ Ablage

    private String stempel() { return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")); }

    private void standbild() {
        try {
            ablage.mkdirs();
            Wellenstudio st = studio;
            Ansicht an = ansicht;
            BufferedImage ref = an.referenz() == null ? null : StudioBilder.foto(referenzen, an.referenz());
            int w = 1600, h = ref != null ? (int) Math.round(w * (double) ref.getHeight() / ref.getWidth()) : 900;
            BufferedImage b = st.standbild(blick(), w, h);
            BufferedImage t = StudioBilder.tafel(ref, b, an, st);
            File f = new File(ablage, "Wellenstudio_" + stempel() + ".png");
            ImageIO.write(t, "png", f);
            EventQueue.invokeLater(() -> status.setText("  Standbild: " + f.getAbsolutePath()));
        } catch (Exception e) {
            EventQueue.invokeLater(() -> status.setText("  Standbild fehlgeschlagen: " + e));
        }
    }

    /** 20 s Modellzeit mit 30 Bildern/s als MP4 (ffmpeg auf dem Suchpfad), sonst als PNG-Folge. */
    private void video() {
        try {
            ablage.mkdirs();
            Wellenstudio st = studio;
            int w = 1920, h = 1080, bilder = 600;
            String name = "Wellenstudio_" + stempel();
            Process p = null;
            OutputStream o = null;
            try {
                p = new ProcessBuilder("ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", w + "x" + h, "-r", "30", "-i", "-",
                        "-c:v", "libx264", "-preset", "veryfast", "-crf", "18", "-pix_fmt", "yuv420p", "-movflags", "+faststart", new File(ablage, name + ".mp4").getAbsolutePath())
                        .redirectErrorStream(true).start();
                o = p.getOutputStream();
            } catch (Exception e) {
                p = null;
            }
            File ordner = new File(ablage, name);
            if (p == null) ordner.mkdirs();
            byte[] zeile = new byte[3 * w * h];
            Blick b = blick();
            for (int i = 0; i < bilder; i++) {
                com.dan.core.gpu.Ablauf a = new com.dan.core.gpu.Ablauf(st.g, st.g.grafik);
                st.laufe(a, 1.0 / 30);
                st.g.grafik.einmal(c -> a.aufnehmen(c, null));
                BufferedImage img = st.standbild(b, w, h);
                if (p != null) {
                    int k = 0;
                    for (int y = 0; y < h; y++)
                        for (int x = 0; x < w; x++) {
                            int rgb = img.getRGB(x, y);
                            zeile[k++] = (byte) (rgb >> 16);
                            zeile[k++] = (byte) (rgb >> 8);
                            zeile[k++] = (byte) rgb;
                        }
                    o.write(zeile);
                } else ImageIO.write(img, "png", new File(ordner, String.format("%04d.png", i)));
                final int ii = i;
                if (i % 30 == 0) EventQueue.invokeLater(() -> status.setText("  Video: Bild " + ii + " von " + bilder));
            }
            if (p != null) {
                o.close();
                p.waitFor();
            }
            File ziel = p != null ? new File(ablage, name + ".mp4") : ordner;
            EventQueue.invokeLater(() -> status.setText("  Video: " + ziel.getAbsolutePath()));
        } catch (Exception e) {
            EventQueue.invokeLater(() -> status.setText("  Video fehlgeschlagen: " + e));
        }
    }
}
