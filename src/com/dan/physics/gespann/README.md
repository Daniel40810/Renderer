# com.dan.physics.gespann – Pferd und Gespann

**Stand: K1 (28.11.2026), Version 0.1** (HalligHooge Werkbuch 178/179; F283–F290). Schicht `physics`, nur `java.*`.
Ein gehendes Kaltblut mit Gang nach der dynamischen Ähnlichkeit, Beinlösung und den Netzen für das Bild (Körper mit
Knochen, Mähne, Schopf, Schweif, Geschirr). Der Wagen und das Gespann folgen in K2, die Fahrt auf Hooge in K3.

## Schicht

```
com.dan.physics.gespann        nur java.*                Pferdekoerper, Skelett, Gang, Pferd, Gespannbau
com.dan.physics.gespann.demo   dazu core (Attest)        GespannCheck
```

Das Package kennt kein Bild. Die Netze sind Zahlen; `lauf` reicht sie an `render.gespann`.

## Achsen

- **Welt:** x nach Ost, y nach Nord, z nach oben (m); Kurs von Nord im Uhrzeigersinn (rad).
- **Körper:** x nach vorn, y nach links, z nach oben; z = 0 am Boden unter den Hufen, x = 0 zwischen Vorder- und Hinterhufen.

## Der Körper (`pferd.netz`)

Aus „Low Poly Horse“ von twin97 (Blend Swap 78140, **CC0**) mit `tools/pferd/pferd_netz.py` (liest die `.blend` direkt,
ohne Blender; `pip install blender-asset-tracer`):

| Schritt | Was [G] |
|---|---|
| Bauch lösen | Die Datei hängt die Mitte des Bauchs an Ober-, Unterarm und Oberschenkel beider Seiten. Diese Gewichte werden zur Mitte hin ausgeblendet und dem Rumpf gegeben (spine vorn, back hinten). |
| Schweif | in die hängende Lage, 62° unter die Waagerechte |
| Kaltblut | Rumpf × 1,40 breit und × 1,12 tief um die Wirbelsäule, Hals × 1,40, Kopf × 1,10, Beine × 1,55, Fessel mit Behang bis × 1,85; Beine unter dem Bauch auf 86 % |
| Unterteilen | einmal nach Catmull-Clark (die Datei trägt selbst einen Subsurf), Gewichte wie die Lage gemittelt, höchstens vier je Ecke |
| Maß | Widerrist 1,65 m (Rheinisch-Deutsches Kaltblut, Belgier 1,58–1,70) |

Ergebnis: 45 Knochen (37 verformen), 3 776 Ecken, 7 488 Dreiecke, Länge 2,56 m mit Kopf und Schweif, Volumen 0,76 m³
(rund 760 kg).

## Gang (`Gang`, `Pferd`)

- **Gangart nach der Froude-Zahl** Fr = v² / (g h), h = Höhe des Hüftgelenks (1,235 m): Schritt bis Fr = 0,5 (2,41 m/s),
  darüber Trab [B: Alexander und Jayes 1983].
- **Schrittlänge** λ = 2,3 h Fr^0,3 [B], Takt f = v / λ; bei 1,6 m/s λ 1,73 m, 0,92 Hz.
- **Stützanteil** β: Schritt 0,70 − 0,25 √Fr, Trab 0,45 [G nach Hildebrand 1965].
- **Fußfolge:** Schritt lateraler Viertakt (LH, LV, RH, RV), Trab diagonal.
- **Hufe:** Ein Huf in der Stütze steht fest am Boden der Welt. Ein Huf im Schwung fliegt ohne Ruck (Hogan) vom Abheben zum
  vorausberechneten Aufsetzen (Körper nach Geschwindigkeit und Gierrate), mit Hub vorn 12 cm, hinten 10 cm im Schritt [G].
  Im letzten Drittel der Stütze rollt er über die Zehe ab (bis 40°) [G].
- **Vorderbein:** Das Schulterblatt schwingt um den Widerrist (±18° [G]). Oberarm und das Paar aus Unterarm und Röhre
  (Vorderfußwurzel im Schwung bis 62° gebeugt [G]) als Zweigelenk nach dem Kosinussatz, der Ellbogen hinten.
- **Hinterbein:** Reziprokapparat. Die Röhre bleibt parallel zum Oberschenkel, gesucht ist der eine Winkel θ, bei dem der
  Unterschenkel seine Länge behält (Nullstelle, die der vorigen am nächsten liegt).
- **Kurven:** Jedes Bein kippt um die Längsachse durch sein oberes Gelenk, bis der Huf auch seitlich trifft.
- **Rumpf:** Er hebt sich im doppelten Takt (1,6 cm), wiegt (1,2°) und neigt sich nach dem Boden unter Vorder- und
  Hinterhufen. Reicht ein stützendes Bein nicht hinab, senkt er sich vorn oder hinten (im Schritt bis rund 2,6 cm). Dazu
  Nicken des Halses (3°), Pendeln des Schweifs, Ohrenspiel [G].
- `huftritt` meldet jedes Aufsetzen (Bein, Ort) für den Klang.

## Fahrt auf Hooge (seit K3, Werkbuch HalligHooge 181)

- `Fahrweg(punkte, ring, rund, rechts)`: Ausrundung mit dem Halbmesser `rund`, danach um `rechts` m nach rechts versetzt
  (Hin und Zurück auf derselben Achse nebeneinander). Seit K3 teilen sich zwei Ecken ein kurzes Stück nach ihren Wünschen
  (vorher je höchstens 45 % des kürzeren Stücks: an Kreuzungen wurde der Bogen unnötig eng). `naechstes(x, y, von, bis)`.
- `Gespann.halt`: Stelle, an der die Deichselspitze hält (davor bremst der Kutscher mit `BREMSEN` 0,25 m/s²);
  `folge(sZiel, vPlan, dtUhr, boden)`: nach einem Plan statt nach dem Zug, die Beine im Takt von vPlan; `setze(s)`: neu
  aufstellen (Sprung). `Pferd.neuSetzen()`.

## Netze (`Gespannbau`)

Je Scheitel 16 float: Lage in Ruhe und Material; Normale und Haar (0 fest, sonst Anteil vom Ansatz zur Spitze); vier
Knochen; vier Gewichte. Materialien zu 8 float: Fell, Haar, Leder, Metall, Lack, Glas, Gummi, Holz, Stoff, Boden.

- **Pferd:** Körper (7 488 Dreiecke), Mähne über die linke Halsseite (34 Stränge, eng an der Kontur des Halses), Schopf,
  Schweif (18 Stränge entlang der Schweifknochen, nach unten fächernd), Kumt mit Messingbügeln, Zaum mit Nasenriemen,
  Genickstück, Backenstücken, Scheuklappen und Gebissringen, Rückengurt mit Kammdeckel, Umgang; zusammen 10 062 Dreiecke.
- **Fell** je Pferd (`Fell`): Fuchs, Rotschimmel, Brauner, Hellfuchs, nach den Fotos in `HalligHooge\docs\img\Kutsche1–6`.
- **Boden** für Proben ohne Gelände.

## Prüfung

`demo/GespannCheck` (ohne Grafikkarte, Attest `docs/status/K1_Pferd.md`): Netz, Stehen, Knochenlängen, Fußfolge, Takt
und Stützanteil, Huf in Stütze und Schwung bei 0,8–3,0 m/s, Kreis r = 10 m, Rampe 1 : 8, Gangwechsel, bitgleich.

**Seit K4:** Beim Halten (|v| ≤ 0,05 m/s) setzen laufende Schwünge noch auf, aber kein stehender Huf hebt mehr ab – vorher traten die Pferde am Halt auf der Stelle (0,6 Hz), sichtbar und, seit es den Hufschlag gibt, auch hörbar. Jedes Aufsetzen meldet `Pferd.huftritt` (Bein, Ort).
