package com.dan.weather.demo;

import com.dan.fbutton.FButton;
import com.dan.fcheckbox.FCheckBox;
import com.dan.fcombobox.FComboBox;
import com.dan.fframe.FFrame;
import com.dan.fslider.FSlider;
import com.dan.ftextfield.FTextfield;
import com.dan.weather.Scenario;
import com.dan.weather.Weather;
import com.dan.weather.live.LiveQuelle;
import com.dan.weather.live.Livewetter;
import com.dan.weather.live.Ort;
import com.dan.weather.live.Orte;
import com.dan.weather.live.Ortssuche;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Demo der Wetterregie ohne Leuchtturm: der Verlauf als Kurven mit laufendem Zeiger, daneben die Werte der Regie.
 * Seit Wetter W1 mit zwei Quellen: ein Regiebuch (acht, darunter Schneesturm, Hagelschauer, Landregen, Wintertag)
 * oder <b>Live</b> für einen Ort aus der Liste oder der Ortssuche, dazu „Jetzt“ (Echtzeit) und „Vorhersage
 * abspielen“ (die nächsten 48 Stunden im Zeitraffer). Handregler für den Wind, „Regie weiter“ und „Regie läuft“.
 * <pre>
 * WeatherDemo                      Fenster mit „Ein Sturmtag“
 * WeatherDemo --live [Ort]         Fenster live (Vorgabe Hallig Hooge)
 * WeatherDemo --bild datei.png     Barometerkurve des Sturmtags als Bild (1800 × 1150)
 * WeatherDemo --bild datei.png --szenario "Ein Schneesturm"
 * </pre>
 */
public final class WeatherDemo {
    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private WeatherDemo() { }

    /** Die Seitenleiste: im Rollbereich so breit wie er, nur senkrecht zu rollen (seit W3). */
    static final class Seite extends JPanel implements javax.swing.Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) { return 24; }
        @Override public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) { return Math.max(24, r.height - 48); }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    public static void main(String[] a) throws Exception {
        String bild = null, live = null, szen = null;
        for (int i = 0; i < a.length; i++) {
            if (a[i].equals("--bild") && i + 1 < a.length) bild = a[++i];
            else if (a[i].equals("--live")) live = i + 1 < a.length && !a[i + 1].startsWith("--") ? a[++i] : Ort.HOOGE.name();
            else if (a[i].equals("--szenario") && i + 1 < a.length) szen = a[++i];
        }
        if (bild != null) {
            Scenario s = Scenario.stormDay();
            for (Scenario x : Scenario.all()) if (x.name().equals(szen)) s = x;
            BufferedImage img = chart(s, 1800, 1150, Double.NaN);
            File f = new File(bild);
            if (f.getAbsoluteFile().getParentFile() != null) f.getAbsoluteFile().getParentFile().mkdirs();
            ImageIO.write(img, "png", f);
            System.out.println("Bild: " + f.getPath());
            return;
        }
        String ort = live;
        SwingUtilities.invokeLater(() -> window(ort));
    }

    /** Beginn des Szenarios am 16.10.2026 in Berlin. */
    static double start(Scenario s) {
        return LocalDate.of(2026, 10, 16).atStartOfDay(ZONE).toEpochSecond() + s.startHour() * 3600;
    }

    /** Das Szenario als Bild (alle 5 Minuten Szenenzeit ein Punkt). */
    public static BufferedImage chart(Scenario s, int w, int h, double now) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        WeatherChart.draw(g, 0, 0, w, h, s, Weather.run(s, start(s), s.hours(), 300, 1885), now, ZONE);
        g.dispose();
        return img;
    }

    /** Die nächsten Stunden der freien Regie als Szenario (für die Vorschau). */
    static Scenario preview(Weather w, double t, double hours) {
        List<Scenario.Step> l = new ArrayList<>();
        for (Weather.Segment s : w.segments(t, t + hours * 3600)) {
            double a = Math.max(t, s.t0()), b = Math.min(t + hours * 3600, s.t1());
            if (b - a > 60) l.add(Scenario.Step.of((b - a) / 3600, s.phase(), s.phase().label, ""));
        }
        var z = java.time.Instant.ofEpochSecond((long) t).atZone(ZONE);
        return new Scenario("Freie Regie", z.getHour() + z.getMinute() / 60.0, 600, l);
    }

    /** Seit Wetter W1: die Lagen eines Laufs als Szenario (für das Band über den Kurven des Live-Wetters). */
    static Scenario bands(String name, List<Weather.Snapshot> run, double lapse) {
        List<Scenario.Step> l = new ArrayList<>();
        int a = 0;
        for (int i = 1; i <= run.size(); i++)
            if (i == run.size() || run.get(i).phase() != run.get(a).phase()) {
                double hrs = ((i < run.size() ? run.get(i).time() : run.get(i - 1).time() + 300) - run.get(a).time()) / 3600;
                l.add(Scenario.Step.of(hrs, run.get(a).phase(), run.get(a).phase().label, ""));
                a = i;
            }
        // fürs Band: Abschnitte unter 30 min gehen im vorigen auf (der erste im nächsten)
        List<Scenario.Step> m = new ArrayList<>();
        for (Scenario.Step st : l) {
            if (!m.isEmpty() && (st.hours() < 0.5 || m.get(m.size() - 1).phase() == st.phase())) {
                Scenario.Step p = m.remove(m.size() - 1);
                m.add(Scenario.Step.of(p.hours() + st.hours(), p.phase(), p.text(), ""));
            } else if (m.isEmpty() && st.hours() < 0.5 && l.size() > 1) {
                m.add(Scenario.Step.of(st.hours(), st.phase(), st.text(), ""));
            } else m.add(st);
        }
        if (m.size() > 1 && m.get(0).hours() < 0.5) {
            Scenario.Step s0 = m.remove(0), s1 = m.remove(0);
            m.add(0, Scenario.Step.of(s0.hours() + s1.hours(), s1.phase(), s1.text(), ""));
        }
        var z = java.time.Instant.ofEpochSecond((long) run.get(0).time()).atZone(ZONE);
        return new Scenario(name, z.getHour() + z.getMinute() / 60.0, Math.max(1, lapse), m);
    }

    static double now() { return System.currentTimeMillis() / 1000.0; }

    @SuppressWarnings("unchecked")
    static void window(String liveOrt) {
        Weather w = new Weather();
        Scenario[] cur = {Scenario.stormDay()};
        double[] t = {start(cur[0])}, lapse = {cur[0].lapse()};
        w.start(cur[0], t[0]);
        List<Weather.Snapshot>[] run = new List[]{Weather.run(cur[0], t[0], cur[0].hours(), 300, w.seed)};
        double[] runStart = {t[0]}, runHours = {cur[0].hours()};
        boolean[] live = {false};
        long[] liveRun = {0};

        // ---------------------------------------------------- Live-Quelle (WF15, WF16)
        File ordner = LiveQuelle.standardOrdner();
        List<Ort> orte;
        try { orte = new ArrayList<>(Orte.laden(ordner)); } catch (Exception e) { orte = new ArrayList<>(Orte.vorgabe()); }
        Ort start = orte.get(0);
        if (liveOrt != null) for (Ort o : orte) if (o.name().equalsIgnoreCase(liveOrt)) start = o;
        LiveQuelle quelle = new LiveQuelle(start, ordner);
        // seit Wetter W3: die Ablage (Datenbank WETTER oder Dateien unter ~/.wetter/ablage)
        com.dan.weather.db.Ablage ablage = com.dan.weather.db.Ablage.oeffnen(ordner);
        com.dan.weather.db.Aufzeichner[] aufz = {null};

        JComponent plot = new JComponent() {
            @Override protected void paintComponent(Graphics g0) {
                WeatherChart.draw((Graphics2D) g0, 0, 0, getWidth(), getHeight(), cur[0], run[0], t[0], ZONE);
            }
        };
        plot.setPreferredSize(new Dimension(1200, 860));

        Color bg = new Color(11, 17, 24), ink = new Color(230, 234, 238), muted = new Color(150, 165, 178), red = new Color(226, 67, 47);
        // seit W3 in einem Rollbereich: die Seite folgt seiner Breite (nur senkrecht rollen)
        JPanel side = new Seite();
        side.setBackground(bg);
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        JLabel title = label("com.dan.weather", red), state = label(" ", ink), lapseLbl = label("", ink), windLbl = label("Wind von Hand: aus", ink),
                liveLbl = label(" ", muted);
        title.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));

        Runnable rerun = () -> {
            if (live[0]) {
                // die nächsten 48 Stunden aus der Quelle, ab der laufenden Zeit
                runStart[0] = t[0];
                runHours[0] = 48;
                run[0] = Weather.runLive(quelle, t[0], 48, 300, w.seed);
                cur[0] = bands(quelle.name(), run[0], lapse[0]);
                liveRun[0] = System.currentTimeMillis();
            } else {
                runStart[0] = t[0];
                runHours[0] = cur[0].hours();
                run[0] = Weather.run(cur[0], t[0], cur[0].hours(), 300, w.seed);
            }
        };

        // ---------------------------------------------------- Szenarien
        // seit W3 dazu die eigenen Szenarien der Ablage (nicht die der Regie, die stehen schon da)
        List<Scenario> all = new ArrayList<>(Scenario.all());
        try { for (var b : ablage.szenarien()) if (!"REGIE".equals(b.quelle()) && all.stream().noneMatch(x -> x.name().equals(b.name()))) all.add(b.szenario()); }
        catch (Exception e) { com.dan.weather.db.Zugang.letzterFehler = "Szenarien der Ablage: " + e.getMessage(); }
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = all.get(i).name();
        FComboBox szen = new FComboBox(names);
        FButton play = new FButton("Szenario starten"), free = new FButton("Freie Regie"), regie = new FButton("Regie weiter");
        play.addActionListener(e -> {
            live[0] = false;
            cur[0] = all.get(Math.max(0, szen.getSelectedIndex()));
            t[0] = start(cur[0]);
            lapse[0] = cur[0].lapse();
            w.start(cur[0], t[0]);
            rerun.run();
        });
        free.addActionListener(e -> {
            live[0] = false;
            w.startFree(t[0], w.snapshot().phase());
            cur[0] = preview(w, t[0], 26);
            runStart[0] = t[0];
            runHours[0] = cur[0].hours();
            run[0] = Weather.run(cur[0], t[0], cur[0].hours(), 300, w.seed);
        });

        // ---------------------------------------------------- Live
        FComboBox ortBox = new FComboBox(orte.toArray());
        ortBox.setSelectedItem(start);
        FTextfield such = new FTextfield("");
        such.setToolTipText("Ortsname, dann „Suchen“");
        such.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        FButton suchen = new FButton("Suchen"), liveBtn = new FButton("Live"), jetzt = new FButton("Jetzt"), abspielen = new FButton("Vorhersage abspielen");
        List<Ort> orteListe = orte;
        Runnable goLive = () -> {
            live[0] = true;
            lapse[0] = 1;
            t[0] = now();
            quelle.start();
            w.startLive(quelle, t[0]);
            rerun.run();
        };
        liveBtn.addActionListener(e -> goLive.run());
        jetzt.addActionListener(e -> { if (!live[0]) goLive.run(); else { lapse[0] = 1; t[0] = now(); w.update(t[0], 0); rerun.run(); } });
        abspielen.addActionListener(e -> { if (!live[0]) goLive.run(); t[0] = now(); lapse[0] = 600; rerun.run(); });
        ortBox.addActionListener(e -> {
            if (ortBox.getSelectedItem() instanceof Ort o && !o.equals(quelle.ort())) {
                quelle.ort(o);
                if (!orteListe.contains(o)) {
                    orteListe.add(o);
                    try { Orte.schreib(new File(ordner, Orte.DATEI), orteListe); } catch (Exception ignore) { }
                }
                if (live[0]) { t[0] = now(); lapse[0] = 1; w.startLive(quelle, t[0]); rerun.run(); }
            }
        });
        suchen.addActionListener(e -> {
            String q = such.getText();
            liveLbl.setText("Suche „" + q + "“ …");
            new SwingWorker<List<Ort>, Void>() {
                @Override protected List<Ort> doInBackground() throws Exception { return Ortssuche.suche(q); }
                @Override protected void done() {
                    try {
                        List<Ort> r = get();
                        if (r.isEmpty()) { liveLbl.setText("Nichts gefunden für „" + q + "“."); return; }
                        for (Ort o : r) ortBox.addItem(o);
                        liveLbl.setText(r.size() + " Treffer, in der Liste unten: " + r.get(0).name() + " (" + r.get(0).hinweis() + ")");
                        ortBox.setSelectedItem(r.get(0));
                    } catch (Exception x) {
                        liveLbl.setText("<html><body style='width:250px'>Suche: " + x.getMessage() + "</body></html>");
                    }
                }
            }.execute();
        });
        quelle.hoerer(q -> SwingUtilities.invokeLater(() -> { if (live[0]) rerun.run(); }));

        // ---------------------------------------------------- Regler
        FSlider wind = new FSlider(0, 35, 5), speed = new FSlider(0, 600, 420);
        wind.addChangeListener(e -> { w.set(Weather.Var.WIND, wind.getValue()); windLbl.setText(f("Wind von Hand: %d m/s", wind.getValue())); });
        regie.addActionListener(e -> { w.release(); windLbl.setText("Wind von Hand: aus"); });
        speed.addChangeListener(e -> lapse[0] = Math.max(live[0] ? 1 : 0, speed.getValue()));
        // ---------------------------------------------------- seit W3: Ablage, Aufzeichnung, Wiedergabe, Import und Export
        JLabel ablageLbl = label(" ", muted);
        FButton importBtn = new FButton("Import …"), exportBtn = new FButton("Export …"), ladenBtn = new FButton("Aufzeichnungen laden"),
                abspielBtn = new FButton("Aufzeichnung abspielen");
        FComboBox aufzBox = new FComboBox(new Object[0]);
        aufzBox.setPreferredSize(new Dimension(300, 32));
        aufzBox.setMaximumSize(new Dimension(300, 32));
        FCheckBox aufzeichnen = new FCheckBox("Aufzeichnen (alle 5 min, live auch roh)");
        importBtn.addActionListener(e -> {
            javax.swing.JFileChooser fc = new javax.swing.JFileChooser();
            if (fc.showOpenDialog(importBtn) != javax.swing.JFileChooser.APPROVE_OPTION) return;
            try {
                var b = com.dan.weather.db.Dateiablage.szenarioAus(java.nio.file.Files.readString(fc.getSelectedFile().toPath()));
                var neu = new com.dan.weather.db.Ablage.Szenariobuch(b.szenario(), b.ort(), b.jahreszeit(), "IMPORT");
                ablage.szenario(neu);
                all.removeIf(x -> x.name().equals(b.name()));
                all.add(b.szenario());
                szen.addItem(b.name());
                szen.setSelectedItem(b.name());
                liveLbl.setText("Importiert: " + b.name());
            } catch (Exception x) {
                liveLbl.setText("<html><body style='width:250px'>Import: " + x.getMessage() + "</body></html>");
            }
        });
        exportBtn.addActionListener(e -> {
            Scenario sc = all.get(Math.max(0, szen.getSelectedIndex()));
            javax.swing.JFileChooser fc = new javax.swing.JFileChooser();
            fc.setSelectedFile(new File(sc.name().replaceAll("[^A-Za-z0-9äöüÄÖÜß _-]", "_") + ".txt"));
            if (fc.showSaveDialog(exportBtn) != javax.swing.JFileChooser.APPROVE_OPTION) return;
            try {
                java.nio.file.Files.writeString(fc.getSelectedFile().toPath(),
                        com.dan.weather.db.Dateiablage.szenarioText(new com.dan.weather.db.Ablage.Szenariobuch(sc, null, null, "APP")));
                liveLbl.setText("Exportiert: " + fc.getSelectedFile().getName());
            } catch (Exception x) {
                liveLbl.setText("Export: " + x.getMessage());
            }
        });
        ladenBtn.addActionListener(e -> {
            try {
                aufzBox.removeAllItems();
                for (var a : ablage.aufzeichnungen()) if (a.staende() > 1) aufzBox.addItem(a);
                liveLbl.setText(aufzBox.getItemCount() + " Aufzeichnungen in der Ablage");
            } catch (Exception x) {
                liveLbl.setText("Aufzeichnungen: " + x.getMessage());
            }
        });
        abspielBtn.addActionListener(e -> {
            if (!(aufzBox.getSelectedItem() instanceof com.dan.weather.db.Ablage.Aufzeichnung a)) return;
            try {
                var wg = new com.dan.weather.db.Wiedergabe(ablage.staende(a.id()), a.ort() == null ? "#" + a.id() : a.ort(), a.schritt());
                live[0] = false;
                t[0] = wg.beginn();
                lapse[0] = 60;
                w.startLive(wg.ab(t[0], Double.NaN), t[0]);
                double h = Math.max(1, (wg.ende() - wg.beginn()) / 3600);
                runStart[0] = t[0];
                runHours[0] = h;
                run[0] = Weather.runLive(wg, t[0], h, 300, w.seed);
                cur[0] = bands("Aufzeichnung " + a, run[0], lapse[0]);
                liveLbl.setText("Wiedergabe: " + a + " (60 : 1)");
            } catch (Exception x) {
                liveLbl.setText("Wiedergabe: " + x.getMessage());
            }
        });
        aufzeichnen.addActionListener(e -> {
            if (aufzeichnen.isSelected()) {
                try {
                    String ortName = live[0] ? quelle.ort().name() : null;
                    aufz[0] = new com.dan.weather.db.Aufzeichner(ablage, ortName, live[0] ? "LIVE" : "SZENARIO",
                            live[0] ? "Live " + ortName + " (WeatherDemo)" : cur[0].name() + " (WeatherDemo)", t[0], 300);
                    if (live[0]) aufz[0].an(quelle);
                } catch (Exception x) {
                    aufzeichnen.setSelected(false);
                    liveLbl.setText("Aufzeichnung: " + x.getMessage());
                }
            } else if (aufz[0] != null) {
                aufz[0].close();
                aufz[0] = null;
            }
        });
        FCheckBox running = new FCheckBox("Regie läuft");
        running.setSelected(true);
        running.addActionListener(e -> w.running = running.isSelected());
        for (Component c : new Component[]{title, state, label("Szenario", muted), szen, play, free, label("Live", muted), ortBox, such, suchen, liveBtn, jetzt, abspielen,
                liveLbl, lapseLbl, speed, windLbl, wind, regie, running,
                label("Ablage", muted), ablageLbl, importBtn, exportBtn, aufzeichnen, ladenBtn, aufzBox, abspielBtn}) {
            if (c instanceof JComponent jc) jc.setAlignmentX(Component.LEFT_ALIGNMENT);
            side.add(c);
            side.add(javax.swing.Box.createVerticalStrut(6));
        }
        side.setPreferredSize(null);

        long[] last = {System.nanoTime()};
        new Timer(50, e -> {
            long nowNs = System.nanoTime();
            double dt = (nowNs - last[0]) / 1e9;
            last[0] = nowNs;
            t[0] += dt * lapse[0];
            Weather.Snapshot s = w.update(t[0], dt);
            com.dan.weather.db.Aufzeichner az = aufz[0];
            if (az != null) az.stand(s);
            String fe = com.dan.weather.db.Zugang.letzterFehler;
            ablageLbl.setText("<html><body style='width:270px'>" + ablage.name() + (az != null ? "<br>" + az.text() : "") + (fe != null ? "<br>" + fe : "")
                    + "</body></html>");
            if (live[0]) {
                // Echtzeit: alle 5 min neu; Zeitraffer: am Ende des Laufs neu ab der laufenden Zeit
                if (t[0] > runStart[0] + runHours[0] * 3600 - 600 || lapse[0] <= 1 && System.currentTimeMillis() - liveRun[0] > 300_000) rerun.run();
                liveLbl.setText("<html><body style='width:250px'>" + liveText(quelle) + "</body></html>");
            } else if (t[0] > runStart[0] + runHours[0] * 3600) {
                cur[0] = preview(w, t[0], 26);
                runStart[0] = t[0];
                runHours[0] = cur[0].hours();
                run[0] = Weather.run(cur[0], t[0], cur[0].hours(), 300, w.seed);
            }
            lapseLbl.setText(lapse[0] <= 1 ? "Echtzeit (1 : 1)" : f("Zeitraffer %.0f : 1", lapse[0]));
            state.setText("<html><body style='width:270px'>" + describe(s, ZONE) + "</body></html>");
            plot.repaint();
        }).start();
        // FFrame zeichnet Titel und Rahmen selbst: der Inhalt gehört in getComponentPane(), nicht in getContentPane()
        FFrame fr = new FFrame("com.dan.weather – Wetterregie und Live-Wetter");
        JPanel root = fr.getComponentPane();
        root.setLayout(new BorderLayout());
        root.add(plot, BorderLayout.CENTER);
        // seit W3 mit Ablage: die Seite kann länger als der Bildschirm werden
        javax.swing.JScrollPane sideScroll = new javax.swing.JScrollPane(side, javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sideScroll.setBorder(BorderFactory.createEmptyBorder());
        sideScroll.getViewport().setBackground(bg);
        sideScroll.getVerticalScrollBar().setUnitIncrement(24);
        sideScroll.setPreferredSize(new Dimension(336, 860));
        root.add(sideScroll, BorderLayout.EAST);
        fr.setPreferredFrameSize(new Dimension(1560, 940));
        fr.setSize(1560, 940);
        fr.setLocationRelativeTo(null);
        fr.setVisible(true);
        fr.setExtendedState(java.awt.Frame.MAXIMIZED_BOTH);   // seit Wetter W1: maximiert, das Fenster ist breiter als manche Schirme
        if (liveOrt != null) goLive.run();
    }

    /** Zustand der Live-Quelle in Worten. */
    static String liveText(LiveQuelle q) {
        Livewetter d = q.daten();
        StringBuilder b = new StringBuilder();
        b.append(q.ort().name()).append(" (").append(q.ort().lage()).append("): ").append(q.zustand().label);
        if (d.jetzt != null)
            b.append(f("<br>Messung %s %s: %.1f m/s, %s, Sicht %.1f km", d.jetzt.station(), LiveCheck.uhr(d.jetzt.zeit()), d.jetzt.wind(),
                    com.dan.weather.live.BrightSky.zustandText(d.jetzt.zustand()), d.jetzt.sicht()));
        if (d.modell != null) b.append(f("<br>Modell: Code %s (%s)", (int) d.code(now()), Livewetter.codeText(d.code(now()))));
        if (!q.meldung().isEmpty()) b.append("<br>").append(q.meldung());
        b.append("<br>Ablage: ").append(q.ordner().getPath());
        return b.toString();
    }

    /** Eine Beschreibung der Lage in Worten (auch für HUDs). */
    public static String describe(Weather.Snapshot s, ZoneId zone) {
        var z = java.time.Instant.ofEpochSecond((long) s.time()).atZone(zone);
        Weather.PrecipType pt = s.precipType();
        String prec = switch (pt) {
            case KEIN -> "kein Niederschlag";
            case SCHNEE -> f("Schnee %.1f cm/h", s.snow());
            case SCHNEEREGEN -> f("Schneeregen %.1f mm/h + %.1f cm/h", s.rain(), s.snow());
            case GRAUPEL, HAGEL -> f("%s %.2f, Regen %.1f mm/h", pt.label, s.hail(), s.rain());
            default -> f("%s %.1f mm/h", pt.label, s.rain());
        };
        String next = s.nextInH() > 0 ? f("nächste Lage: %s in %.1f h", s.next().label, s.nextInH()) : "keine andere Lage in Sicht";
        return f("%s%02d:%02d · %s%s<br>Bft %d (%.1f m/s, Böen bis %.0f) aus %03.0f°<br>%.1f/8 %s, hohe Schicht %.0f %%<br>%s · Sicht %s<br>"
                        + "%.1f hPa %s (%+.1f/3 h), Feld „%s“<br>%.1f °C, Taupunkt %.1f °C · Dünung %.1f m · Gewitter %d<br>%s%s",
                s.scenario().isEmpty() ? "" : s.scenario() + "<br>", z.getHour(), z.getMinute(),
                s.stepText().contains(s.phase().label) ? s.stepText() : s.stepText() + " · Lage „" + s.phase().label + "“",   // seit Wetter W2 (offen aus W1)
                s.running() ? "" : " (angehalten)",
                s.beaufort(), s.wind(), s.gustMax(), s.fromDeg(), s.oktas(), s.cloud().name().charAt(0) + s.cloud().name().substring(1).toLowerCase(Locale.ROOT),
                s.high() * 100, prec, s.effectiveVisibilityKm() < 1 ? f("%.0f m", s.effectiveVisibilityKm() * 1000) : f("%.0f km", s.effectiveVisibilityKm()),
                s.pressure(), s.tendencyText(), s.tendency(), s.barometerWord(), s.temperature(), s.dewPoint(), s.swellHeight(), s.thunder(), next,
                anyOverride(s) ? "<br>Handregler aktiv" : "");
    }

    static boolean anyOverride(Weather.Snapshot s) {
        for (boolean b : s.overridden()) if (b) return true;
        return false;
    }

    static JLabel label(String t, Color c) {
        JLabel l = new JLabel(t);
        l.setForeground(c);
        l.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        return l;
    }

    static String f(String fmt, Object... a) { return String.format(Locale.GERMAN, fmt, a); }
}
