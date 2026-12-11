# com.dan.physics.kliff – Abbruch des Kliffs

**Stand: Sylt 2 U8a (11.12.2026), Version 0.1.** Der Kern des Kliffabbruchs aus Sylt v1.0 (`sylt.scene.Kliffabbruch`, Phase 12) ohne Bild, Klang und Faden, für den Nachlauf über ein Archiv (Werkbuch Sylt 2, Abschnitt 9, U8; F74: offline rechnen, die App spielt ab).

## Schicht

```
com.dan.physics.kliff          core (hier: nur java.*)       Kante, Aenderung, Auflauf, Kliffabbruch, Aufnahme
com.dan.physics.kliff.bruch    nur java.*                    Kopie von com.dan.fracture (Schichten importieren keine Element-Packages)
com.dan.physics.kliff.demo     dazu FStyle (nicht gebraucht) KliffCheck
```

Der Nachlauf über ein Archiv steht in `com.dan.lauf.demo.KliffLauf` (die Schicht `lauf` liest Archiv und Gelände).

## Was es rechnet

1. **Hohlkehle je Zeile der Kante** (1 m): erreichen Pegel und Auflauf R2 % (`Auflauf`, Stockdon u. a. 2006) den Fuß, wächst die Kehle mit K·a^1,5 m/h (K 0,38, im Kaolinsand ×1,6, hinter einem Sturzkegel langsamer) [G, wie v1.0].
2. **Auslösung:** Erreicht die Kehle 0,6 der kritischen Tiefe des Überhangs L_c = √(f_t h / 3ρg), wird dort ein Stück Kliff (30 m längs, vom Fuß bis 8 m hinter die Kante) als Körper aus Geschiebelehm über Kaolinsand in Zellen zerlegt (`bruch`), mit der Kehle ausgespült, durchnässt und der Spannung überlassen – in einem Zug (`rechneStueck`): bis 8 s Ruhe nach dem Bruch, ohne Bruch 20 s, höchstens 90 s, Schritt 1/120 s.
3. **Gelände:** Das Raster `Aenderung` zu 1 m (örtlicher Raum der `Kante`) trägt, was abbricht (`weg`, ≤ 0) und die Kegel (Böschung 34°, Auflockerung des Stoffs); die nächste Flut trägt Kegel ab, nie unter den Bestand.
4. **Bilanz:** Kliff vorher = steht + Blöcke + zerfallen + ausgespült; Kegel = (Blöcke + zerfallen) · Auflockerung.
5. **Aufnahme** (`Aufnahme`, F78): je Abbruch die Stücke mit Netz (Werkstoff je Dreieck) und Schlüsselbildern zu 0,1 s, höchstens 200 Stücke.

## Raum

x = Ost − e0, y = Höhe (m NHN), z = n0 − Nord; e0, n0 aus der Kante (ganze Meter).

## Prüfung

```bash
java -cp dist\Renderer.jar com.dan.physics.kliff.demo.KliffCheck [--schnell]
```

Ein Kliff aus Zahlen (200 m, Wand rund 20 m, Strand 1:30) und eine Sturmflut aus Zahlen: Auflauf, keine Kehle ohne Auflauf, Kehle und Auslösung, Bruch, Bilanz aufs m³, Kegel, Gelände, Aufnahme, Rückgang der Kante, Abtrag. Rund 2 min mit `--schnell`.

## Grenzen

- Pegel ein Bezugspunkt vor dem Kliff, Seegang 300 m vor dem Fuß; kein eigenes Brandungsmodell (F75).
- Die Zahlen der Stoffe sind die von v1.0 [G]; nachgezogen wird am Ende gegen Beobachtungen nach Xaver (F76).
