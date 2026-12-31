# com.dan.render.bewuchs – Gehölze und Halme

**Stand: P12c2 (19.11.2026), Version 0.1** (F135–F138 A). Bildmodul der Schicht `render` (Werkbuch HalligHooge,
Teil A, Abschnitt 12.13, Datei 75). Gehölze aus `core.szene.Gehoelz` (Ablage `bau/gehoelz.bin` des Gebiets, Schritt
`gehoelz` der Aufbereitung: Kronen aus bDOM minus DGM1 und NDVI) als Bäume und Sträucher im Wind, mit Laub nach dem
Tag des Jahres; Halme als Büschel in Ringen um das Auge, die in der Ferne in das Material des Geländes übergehen.

## Schicht

```
com.dan.render.bewuchs        core + core.gpu + LWJGL      Bewuchsbild (Bildteil), Shader
com.dan.render.bewuchs.baum   (Java)                       Erzeuger der Bäume, aus dem Element forest kopiert
```

`baum` ist eine Kopie aus `forest` (Species, TreeGenerator, TreeModel, TreeMesh, Noise2, Season; nur das Paket
umbenannt), weil die Schicht ein Element nicht einbinden darf (wie `clipmap` im Gelände). Neu dort: `ash()`,
`goatWillow()`, `elder()`, `dogRose()`; Laub der Hallig-Arten dichter (`cluster`, `leafDensity`).

Liest `Himmel/*` wie `render.bau` und, wenn vorhanden, `Bau/Schatten` und `Bau/Schattenwerte`: die Gehölze schreiben
ihre Tiefe in dieselben Karten (nach den Häusern, vor dem Gelände) und empfangen den Schatten der Häuser und ihren
eigenen. Darum steht der Teil im Rahmen **nach** den Häusern und **vor** dem Gelände:
`haeuser, bewuchs, gelaende, wasser, himmel, kimmung` (so baut es `lauf.Buehne`).

## Shader

| Teil | Aufgabe |
|---|---|
| `bewuchs.glsl` | Bindungen, Kopf (Matrix, Auge in zwei floats, Wind), `welt()`: Maß, Lage, Drehung, Biegung im Wind (Mitte, Böen, Schwanken, Flattern der Blätter) |
| `licht.comp` | Himmel und Boden als 9 Glieder (wie `render.bau`) |
| `baum.vert/.frag` | Gehölze (instanziert, eine Liste je Stufe); Licht zweiseitig, Blätter durchscheinend (0,35), Schatten aus `bauschatten.glsl` |
| `halm.vert` | Halme: Gestalt im Scheitelshader aus den Büscheln (8 Halme zu 15 Punkten), Höhe nach der Art des Bodens; Fragment wie `baum.frag` |
| `schatten.vert/.frag` | Gehölze in die Karten des Schattens der Häuser |

## Festlegungen [G]

- **Arten** (Regeln in der Aufbereitung nach Höhe und Nässe): Esche, Schwarzerle, Eberesche, Salweide, Holunder,
  Hundsrose; je zwei Varianten. Maß des Netzes nach der gemessenen Höhe und den Halbmessern der Krone in vier
  Richtungen (Halbmesser des Netzes = 90 % der Laubpunkte um den Stamm).
- **Stufen:** bis 120 m nah (volles Netz), bis 450 m mittel, darüber Silhouette; Schatten bis 250 m mit dem mittleren
  Netz, darüber mit der Silhouette.
- **Laub:** `Season` nach dem Tag des Jahres (Farbe, Fall); das Netz wird neu gebaut, wenn der Tag wechselt.
- **Wind:** aus der Physik der Luft am Boden (`lauf.Buehne` gibt ihn je Bild), Böigkeit 0,3; Biegung der Mitte
  min(0,0009 U², 0,08).
- **Halme:** Ringe 6 / 14 / 30 m mit Büscheln zu 0,25 / 0,45 / 0,9 m und 8 / 7 / 6 Halmen, höchstens 16 000 Büschel,
  neu gelegt, wenn das Auge mehr als 0,5 m wandert; Höhe Fenne 0,20, Salzwiese und Deich 0,12, Warft 0,08,
  Grasweg 0,06 m (je ×0,6 … 1,4); Albedo des Bodens; Übergang in das Material zwischen 22 und 30 m.
- **Aus:** `an = false` (`-Dlauf.bewuchs=aus`) zeichnet nichts; das Bild ist bitgleich zu dem ohne den Teil.

## Prüfung

```bash
java --enable-native-access=ALL-UNNAMED -Xmx8g -cp dist\Renderer.jar com.dan.lauf.demo.BewuchsCheck
java --enable-native-access=ALL-UNNAMED -Xmx12g -cp dist\Renderer.jar com.dan.lauf.demo.BewuchsLaufCheck --szenen ..\HalligHooge\src\szenen\Hooge.szenen
```

`BewuchsCheck` mit den Daten des Gebiets und einem Ersatzhimmel: Netze und Laub; Prüfstein 17 (Bild: Kronen von
oben ≥ 70 % bedeckt, Höhe Median ± 1 m); Prüfstein 16 (Halme gegen Boden ± 5 %); Prüfstein 9 (aus bitgleich).
`BewuchsLaufCheck` in der Szene: Prüfstein 18 (Kosten ≤ 3 ms, ≥ 30 Bilder/s) und die Bilder
`docs/status/P12c_Bewuchs.png`.

## Grenzen

- Die Gehölze werfen keinen Schatten auf die Halme jenseits der Karten der Häuser; keine Verdeckung des Himmelslichts
  in der Krone (innen so hell wie außen, bis auf den eigenen Schatten der Sonne).
- Halme nur um das Auge; weiter weg trägt das Material des Geländes das Gras.
- Arten nach Regeln, nicht kartiert; Stamm und Äste nach dem Erzeuger, nicht gemessen.

**Zonen der Salzwiese (P13b).** `Bewuchsbild` pflanzt Halme auch auf den Arten 6–9 (Höhe und Breite je Zone in `halm.vert`); die Jahreszeit kommt aus dem Tag (vierter Wert der Kachel): Queller rot von Tag 240 bis 335, Strandflieder lila von 185 bis 255, im Winter fahler. Ohne Zonen nimmt er die Arten aus `Zonen.ohneZone`.

**Kosten der Zonen (F157 A).** Je Büschel einer Zone weniger Halme, so dass Breite × Höhe im Mittel nicht über der Klasse Salzwiese (0,006 × 0,12 m) liegt (`flaechenFaktor` nach dem Tag im Jahr, höchstens 1). Art 13 (Schlick, F158 A) trägt keine Halme.

## Seit 0.2 (Amrum, Lauf E1): Nadelbäume und sparsames Zeichnen

Beides bleibt aus, bis ein Gebiet oder eine Szene es verlangt; Bilder ohne sind bitgleich zu 0.1.

**Nadelbäume.** `Gehoelz.KIEFER` (6) und `Gehoelz.FICHTE` (7), gezeichnet als `Species.coastPine()` und `coastSpruce()`: die
Waldkiefer und die Sitka-Fichte des Bestands, niedriger, tiefer beastet und vom Westwind geformt [G]. Die Aufbereitung vergibt
sie nicht (`ARTEN_HALLIG` = 6), ein Gebiet setzt sie selbst (Amrum aus ALKIS). Ihre Netze entstehen nur, wenn sie vorkommen.

**Sparsam** (`Bewuchsbild.sparsam`, in der Szenendatei `bewuchs.sparsam = an`, sonst `-Dlauf.bewuchs.sparsam=an`), für Gebiete mit
Zehntausenden Gehölzen:

- Gehölze außerhalb des Bildkegels fallen weg; Schattenwerfer außerhalb der Karte oder mit einem Schatten außerhalb des Bilds
  auch. Hülle: eine Kugel je Pflanze, für den Schatten bis 25 m unter den Fuß verlängert [G]. Das allein ändert keinen Bildpunkt.
- `grobFern`: ab 900 m Kronen mit 40, ab 2200 m mit 24 statt 104 Dreiecken, ohne Stamm; die weite Karte des Schattens immer mit
  40; das mittlere Netz im Schatten der mittleren Karte nur bis 120 m [G].

Die Liste der Instanzen geht jetzt in Stücken zu 64 KiB auf die Karte: `vkCmdUpdateBuffer` nimmt nicht mehr, ab 5461 Gehölzen war
sie zu lang.

```bash
java --enable-native-access=ALL-UNNAMED -Xmx12g -cp dist\Renderer.jar com.dan.lauf.demo.SparsamCheck --szenen ..\Amrum\src\szenen\Amrum.szenen --ansichten leuchtturm,anleger
```

## Seit 0.3 (Amrum, Lauf H1): feine Gehölze

`Bewuchsbild.fein` (in der Szenendatei `bewuchs.baeume = fein`, sonst `-Dlauf.bewuchs.baeume=fein`; Vorgabe `einfach`). Aus: bitgleich
zu 0.2. Anlass: Aus der Nähe waren die Kronen glatte Ballen mit ein paar Streifen davor, die Stämme einfarbige Röhren, und ein
Netz von 6 bis 16 m wurde auf 2,5 bis 28 m gestreckt, das Laub mit ihm.

| Klasse | Aufgabe |
|---|---|
| `baum.Zweigbild` | malt beim ersten Gebrauch 24 Bilder zu 512² (Nadelpaare und Blätter einzeln, mit Tiefe): zehn Zweige zu 0,5 m, ein dürrer Zweig, drei Rinden (nahtlos, mit Neigung), zehn ganze Äste zu 1,25 m. Verkleinerte Stufen halten die Deckung |
| `baum.Feinnetz` | Netze einer `Klasse` (Art in einer Größe, die im Gebiet vorkommt; das Gerüst aus `TreeGenerator`) in drei Stufen: Zweige, Äste, wenige Äste. Je Zweig der Anteil des Himmels, den er in der Krone sieht (Raumwürfel, 16 Richtungen). Dürre Äste am Stamm |
| `baum.Fernbild` | gebackene Ansichten zu 128 × 192: acht Azimute mal drei Winkel, Farbe mit Deckung, Normale mit Himmelsanteil |
| `Feinbewuchs` | Klassen nach den Pflanzen des Gebiets (bis acht je Art: Höhe mal Breite der Krone), Listen, Durchgänge, Schatten, Laub nach dem Tag (im Hintergrund), Karte des Walds |

- **Stufen** nach dem Abstand, umgerechnet auf die Brennweite (`F0` = 1480 Bildpunkte): `WEIT0`, `WEIT1`, dann 8,5 mal die Höhe der
  Pflanze; dahinter ein Rechteck aus zwei Dreiecken mit der gebackenen Ansicht. Wechselt eine Pflanze die
  Stufe, löst ein Muster in 0,35 s die eine in die andere auf; ein stehendes Bild zeigt es nicht.
- **Zwei Durchgänge:** „Bewuchs, Tiefe“ (nur Lücken und Tiefe, von vorn nach hinten), dann „Bewuchs“ (Licht, Tiefe gleich).
- **Strecken:** nur das Gerüst wird gestreckt, Zweige und Stammdicke behalten ihre Größe (Mittel der Streckung, 0,7 bis 1,4).
- **Licht:** Laub streut um die Krone und lässt Licht durch; Himmel mal Himmelsanteil in der Krone mal Licht unter dem Bestand
  (Laubfläche der Nachbarn, Halbwert 7 m) [G].
- **Schatten:** bis 40 m das mittlere Netz, sonst die gebackene Ansicht aus der Richtung der Quelle.
- **Wald** für das Gelände: `Bewuchs/Wald` (Deckung, Licht am Boden, Nadelanteil; 3 m) und seine Lage. `render.terrain` zeichnet damit
  Streu, Moos und Gras statt der Kronen aus dem Luftbild, `render.air` nimmt aus `Bewuchs/Waldluft` das Licht aus der Luft vor dem Auge.
- **Halme:** im Wald Gras in Flecken (`WALDGRAS`).

Grenzen: Sehr nahe Zweige (unter 1 m) zeigen, dass sie Flächen sind. Die gebackenen Ansichten haben eine Tiefe, keine eigene Form;
beim Umkreisen wechseln sie weich zwischen acht Azimuten. Ohne Kantenglättung flimmern Zweige in Bewegung wie die Halme.
