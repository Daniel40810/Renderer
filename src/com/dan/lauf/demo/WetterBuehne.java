package com.dan.lauf.demo;

import com.dan.fcombobox.FComboBox;
import com.dan.fframe.FFrame;
import com.dan.fslider.FSlider;
import com.dan.lauf.Ansicht;
import com.dan.lauf.Buehne;
import com.dan.lauf.Szenario;
import com.dan.lauf.Szenen;
import com.dan.lauf.Wetterlage;
import com.dan.weather.Scenario;
import com.dan.weather.Weather;
import com.dan.weather.live.Ort;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Canvas;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.io.File;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Die Wetterbühne (Wetter-Werkbuch 5, W2, WF11 A, WF19 A): Hooge über {@link Buehne} mit dem Wetter aus
 * {@code com.dan.weather} – Live-Wetter über Hooge, die Szenarien der Regie oder eine Lage der freien Regie, darüber
 * Wolken, Nebel, Regen, Schnee, Hagel und Blitze aus render.wetter. Dazu Szenario, Ansicht und Zeitraffer der Szene wie
 * in {@link BildDemo}, die Stufe des Wetters und eine Zeile mit Wetter und Bildrate.
 * <pre>java --enable-native-access=ALL-UNNAMED -cp dist\Renderer.jar com.dan.lauf.demo.WetterBuehne [--szenen …] [--szenario ruhig]
 *     [--ansicht hanswarft_haeuser] [--wetter live|aus|„Name eines Szenarios“|Lage] [--stufe 0|1|2] [--sekunden n]</pre>
 */
public final class WetterBuehne {
    static final Color BG = new Color(10, 14, 18), INK = new Color(220, 230, 235), MUTED = new Color(140, 160, 170);
    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    /** Ein Eintrag der Wahl des Wetters. */
    record Wahl(String text, Wetterlage.Art art, Scenario szenario, Weather.Phase phase, com.dan.weather.db.Ablage.Aufzeichnung aufz) {
        Wahl(String text, Wetterlage.Art art, Scenario szenario, Weather.Phase phase) { this(text, art, szenario, phase, null); }

        @Override public String toString() { return text; }
    }

    private final Canvas leinwand = new Canvas();
    private final JLabel status = new JLabel(" "), wetterZeile = new JLabel(" ");
    private final FSlider raffer = new FSlider(0, 0, 350, 0);
    private final JLabel rafferText = new JLabel(" ");
    private volatile Buehne buehne;
    private volatile boolean zu;
    private Wahl start;
    private int stufe = 2;
    /** Szenenzeit beim Start (UTC); null: wie das Szenario. */
    private java.time.Instant beginn;
    private volatile long startMs;
    private Ansicht ansichtStart;
    private boolean aufzeichnenStart;
    /** Seit W3: die Ablage (Datenbank WETTER oder Dateien), vor dem Fenster geöffnet. */
    private com.dan.weather.db.Ablage ablage;
    private final JLabel ablageZeile = new JLabel(" ");

    public static void main(String[] args) throws Exception {
        boolean[] d0aufzeichnen = {false};
        String datei = "..\\HalligHooge\\src\\szenen\\Hooge.szenen", wahl = "ruhig", ansicht = "hanswarft_haeuser", wetter = "live", zeit = "2026-10-30T11:00:00Z";
        double sekunden = 0;
        int stufe = 2;
        for (int i = 0; i + 1 < args.length; i++) {
            switch (args[i]) {
                case "--szenen" -> datei = args[i + 1];
                case "--szenario" -> wahl = args[i + 1];
                case "--ansicht" -> ansicht = args[i + 1];
                case "--wetter" -> wetter = args[i + 1];
                case "--stufe" -> stufe = Integer.parseInt(args[i + 1]);
                case "--sekunden" -> sekunden = Double.parseDouble(args[i + 1]);
                case "--zeit" -> zeit = args[i + 1];
                case "--aufzeichnen" -> d0aufzeichnen[0] = args[i + 1].equalsIgnoreCase("ja") || args[i + 1].equalsIgnoreCase("an");
                default -> { }
            }
        }
        Szenen szenen = Szenen.lies(new File(datei));
        Szenario s0 = szenen.szenario(wahl);
        if (s0 == null) s0 = szenen.szenarien().get(0);
        WetterBuehne d = new WetterBuehne();
        d.aufzeichnenStart = d0aufzeichnen[0];
        d.ablage = com.dan.weather.db.Ablage.oeffnen(com.dan.weather.live.LiveQuelle.standardOrdner());
        d.stufe = Math.max(0, Math.min(2, stufe));
        d.beginn = zeit.equalsIgnoreCase("szenario") ? null : java.time.Instant.parse(zeit);
        for (Wahl w : waehlbar(d.ablage)) if (w.text.equalsIgnoreCase(wetter) || w.text.toLowerCase(Locale.ROOT).contains(wetter.toLowerCase(Locale.ROOT))) {
            d.start = w;
            break;
        }
        d.ansichtStart = szenen.ansicht(ansicht);
        d.laufen(szenen, s0, d.ansichtStart, sekunden);
    }

    /**
     * Was man wählen kann: aus, live, die Szenarien der Regie, die Lagen der freien Regie; seit W3 dazu aus der Ablage die
     * eigenen Szenarien und die Aufzeichnungen.
     */
    static List<Wahl> waehlbar(com.dan.weather.db.Ablage ab) {
        List<Wahl> l = new ArrayList<>();
        l.add(new Wahl("Wetter aus", Wetterlage.Art.AUS, null, null));
        l.add(new Wahl("Live: " + Ort.HOOGE.name(), Wetterlage.Art.LIVE, null, null));
        for (Scenario s : Scenario.all()) l.add(new Wahl("Szenario: " + s.name(), Wetterlage.Art.SZENARIO, s, null));
        if (ab != null) {
            try {
                for (var b : ab.szenarien())
                    if (!"REGIE".equals(b.quelle())) l.add(new Wahl("Szenario (Ablage): " + b.name(), Wetterlage.Art.SZENARIO, b.szenario(), null));
                for (var a : ab.aufzeichnungen())
                    if (a.staende() > 1 && !"PRUEFUNG".equals(a.art())) l.add(new Wahl("Aufzeichnung: " + a, Wetterlage.Art.WIEDERGABE, null, null, a));
            } catch (Exception e) {
                com.dan.weather.db.Zugang.letzterFehler = "Ablage: " + e.getMessage();
            }
        }
        for (Weather.Phase p : Weather.Phase.values()) l.add(new Wahl("Lage: " + p.label, Wetterlage.Art.FREI, null, p));
        return l;
    }

    void laufen(Szenen szenen, Szenario s0, Ansicht a0, double sekunden) throws Exception {
        FFrame[] fenster = new FFrame[1];
        SwingUtilities.invokeAndWait(() -> fenster[0] = oeffnen(szenen, s0));
        Thread.sleep(400);
        String pegel = szenen.zahlen("pegel.ort") != null ? szenen.text("pegel.name", "Pegel") : null;
        Timer uhr = new Timer(250, e -> {
            Buehne b = buehne;
            if (b == null) return;
            Buehne.Zustand zs = b.zustand();
            status.setText(zs.text(ZONE, pegel));
            // die ersten 30 s: Zeitraffer des Reglers (das Szenario bringt seinen eigenen mit) und der Sprung zur Startzeit
            if (System.currentTimeMillis() - startMs < 30_000) {
                if (Math.abs(zs.gewollt - rafferWert()) > 0.5) b.zeitraffer(rafferWert());
                // seit W2d: so lange springen, bis die Szene dort steht (das Szenario setzt seine Zeit beim Laden selbst)
                if (beginn != null && b.uhr() != null) {
                    double ziel = (beginn.toEpochMilli() - b.uhr().start.toEpochMilli()) / 1000.0;
                    if (Math.abs(zs.t - ziel) > 120) b.zeit(ziel);
                }
            }
            Wetterlage wl0 = b.wetter();
            var az = wl0.aufzeichner();
            wetterZeile.setText(wl0.text() + (az != null ? " · " + az.text() : ""));
            String fe = com.dan.weather.db.Zugang.letzterFehler;
            ablageZeile.setText("<html>Ablage: " + (ablage == null ? "–" : ablage.name()) + (fe != null ? "<br>" + fe : "") + "</html>");
            rafferText.setText(String.format(Locale.GERMAN, "Zeitraffer %.0f", rafferWert()));
        });
        try (Buehne b = Buehne.oeffnen(szenen.gebiet(), leinwand)) {
            b.steuerung.anbringen(leinwand);
            double[] p = szenen.zahlen("pegel.ort");
            if (p != null) b.pegel(pegel, p[0], p[1], szenen.zahl("pegel.umkreis", 300));
            b.szenario(s0);
            Ansicht an = a0 != null ? a0 : s0.ansicht != null ? szenen.ansicht(s0.ansicht) : null;
            if (an != null) b.ansicht(an);
            b.zeitraffer(1);
            Wetterlage wl = b.wetter();
            wl.stufe = stufe;
            wl.aufzeichnen(aufzeichnenStart);
            setze(wl, start != null ? start : waehlbar(ablage).get(1));
            buehne = b;
            if (zu) b.beenden();
            startMs = System.currentTimeMillis();
            uhr.start();
            if (sekunden > 0) {
                Thread t = new Thread(() -> {
                    try {
                        for (double s = 0; s < sekunden; s += 2) {
                            Thread.sleep(2000);
                            Buehne.Zustand z = b.zustand();
                            System.out.printf(Locale.GERMAN, "%.0f s: %.1f Bilder/s · %s · %s%n", s + 2, z.bilderJeS, wl.text(), z.text(ZONE, pegel));
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    b.beenden();
                }, "probe");
                t.setDaemon(true);
                t.start();
            }
            b.laufen();
        } finally {
            uhr.stop();
            SwingUtilities.invokeLater(() -> fenster[0].dispose());
        }
    }

    static void setze(Wetterlage wl, Wahl w) {
        switch (w.art) {
            case AUS -> wl.aus();
            case LIVE -> wl.live(Ort.HOOGE);
            case SZENARIO -> wl.szenario(w.szenario);
            case FREI -> wl.frei(w.phase);
            case WIEDERGABE -> {
                try { wl.wiedergabe(w.aufz); } catch (Exception e) { com.dan.weather.db.Zugang.letzterFehler = "Wiedergabe: " + e.getMessage(); }
            }
            default -> { }
        }
    }

    double rafferWert() { return Math.pow(10, raffer.getValue() / 100.0); }

    private FFrame oeffnen(Szenen szenen, Szenario s0) {
        FFrame f = new FFrame("Wetterbühne · Hooge · " + szenen.datei.getName());
        JPanel root = f.getComponentPane();
        root.setLayout(new BorderLayout());
        root.setBackground(BG);
        leinwand.setPreferredSize(new Dimension(1600, 900));
        leinwand.setBackground(Color.BLACK);
        root.add(leinwand, BorderLayout.CENTER);
        JPanel rechts = new JPanel();
        rechts.setLayout(new BoxLayout(rechts, BoxLayout.Y_AXIS));
        rechts.setBackground(BG);
        rechts.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        rechts.add(marke("Wetter"));
        List<Wahl> ws = waehlbar(ablage);
        FComboBox wetter = new FComboBox(ws.toArray());
        wetter.setSelectedItem(start != null ? start : ws.get(1));
        wetter.addActionListener(e -> {
            Buehne b = buehne;
            if (b != null && wetter.getSelectedItem() != null) setze(b.wetter(), (Wahl) wetter.getSelectedItem());
        });
        wetter.setMaximumSize(new Dimension(300, 34));
        rechts.add(wetter);
        com.dan.fcheckbox.FCheckBox aufz = new com.dan.fcheckbox.FCheckBox("Live aufzeichnen (Stand alle 5 min, rohe Antworten)");
        aufz.setSelected(aufzeichnenStart);
        aufz.addActionListener(e -> {
            Buehne b = buehne;
            if (b != null) b.wetter().aufzeichnen(aufz.isSelected());
        });
        rechts.add(aufz);
        ablageZeile.setForeground(MUTED);
        ablageZeile.setFont(new Font("SansSerif", Font.PLAIN, 11));
        rechts.add(ablageZeile);
        rechts.add(marke("Stufe des Wetters"));
        FComboBox st = new FComboBox(new Object[] {"niedrig", "mittel", "hoch"});
        st.setSelectedIndex(stufe);
        st.addActionListener(e -> {
            Buehne b = buehne;
            if (b != null) b.wetter().stufe = st.getSelectedIndex();
        });
        st.setMaximumSize(new Dimension(300, 34));
        rechts.add(st);
        rechts.add(marke("Szenario der Szene"));
        FComboBox szenario = new FComboBox(szenen.szenarien().toArray());
        szenario.setSelectedItem(s0);
        szenario.addActionListener(e -> {
            Buehne b = buehne;
            if (b != null && szenario.getSelectedItem() != null) b.szenario((Szenario) szenario.getSelectedItem());
        });
        szenario.setMaximumSize(new Dimension(300, 34));
        rechts.add(szenario);
        rechts.add(marke("Ansicht"));
        FComboBox ansicht = new FComboBox(szenen.ansichten().toArray());
        if (ansichtStart != null) ansicht.setSelectedItem(ansichtStart);
        ansicht.addActionListener(e -> {
            Buehne b = buehne;
            if (b != null && ansicht.getSelectedItem() != null) b.ansicht((Ansicht) ansicht.getSelectedItem());
        });
        ansicht.setMaximumSize(new Dimension(300, 34));
        rechts.add(ansicht);
        rafferText.setForeground(MUTED);
        rechts.add(rafferText);
        raffer.setMaximumSize(new Dimension(300, 40));
        raffer.addChangeListener(e -> {
            Buehne b = buehne;
            if (b != null) b.zeitraffer(rafferWert());
        });
        rechts.add(raffer);
        JLabel hilfe = new JLabel("<html>Maus ziehen: drehen, neigen<br>Rad: Bildwinkel<br>W A S D: bewegen (Umschalt: schneller)<br>Q E: höher, tiefer<br><br>"
                + "Live: Open-Meteo (ICON-D2) und<br>Bright Sky (DWD), alle 10 bis 15 min</html>");
        hilfe.setForeground(MUTED);
        hilfe.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 0));
        rechts.add(hilfe);
        root.add(rechts, BorderLayout.EAST);
        for (JLabel l : new JLabel[] {status, wetterZeile}) {
            l.setForeground(INK);
            l.setFont(new Font("SansSerif", Font.PLAIN, 12));
            l.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
        }
        JPanel unten = new JPanel(new BorderLayout());
        unten.setBackground(new Color(8, 12, 15));
        unten.add(wetterZeile, BorderLayout.NORTH);
        unten.add(status, BorderLayout.SOUTH);
        root.add(unten, BorderLayout.SOUTH);
        f.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) { schliessen(); }

            @Override public void windowClosed(java.awt.event.WindowEvent e) { schliessen(); }
        });
        // seit W2c: gleich in voller Größe des Bildschirms (ohne Taskleiste) – nach dem Öffnen vergrößert, behielt die Fläche
        // ihre alte Größe (Befund W2b: weißer Streifen)
        java.awt.Rectangle r = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        f.setPreferredFrameSize(new Dimension(r.width, r.height));
        f.setBounds(r);
        f.setVisible(true);
        leinwand.requestFocus();
        return f;
    }

    private void schliessen() {
        zu = true;
        Buehne b = buehne;
        if (b != null) b.beenden();
    }

    private static JLabel marke(String text) {
        JLabel l = new JLabel(text);
        l.setForeground(MUTED);
        l.setBorder(BorderFactory.createEmptyBorder(10, 0, 2, 0));
        return l;
    }
}
