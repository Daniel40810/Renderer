# com.dan.physics.gang – Gehen

**Stand: FG2 (01.12.2026), Version 0.2** (HalligHooge Werkbuch 192–195; F317–F330). Schicht `physics`, nur `java.*`.
Ein Mensch, der geht: Tempo aus Hang, Belag, Wasser und Richtung; Hindernisse und Wasser begrenzen; das Auge folgt dem
Boden. Kein Bild, kein Gelände: Die Welt kommt über die Schnittstelle `Umwelt`.

## Schicht

```
com.dan.physics.gang        nur java.*              Geher, Umwelt, Belag, Tempo, Stand, Kopf, Grundrisse,
                                                    seit FG2: Gangart, Wegsuche
com.dan.physics.gang.demo   dazu core (Attest)      GangCheck
```

Im Lauf füllt `com.dan.lauf.Gehwelt` die `Umwelt` aus Gelände, Brückendecks, Häusern und Gestaltkarte;
`com.dan.lauf.Gehblick` ist die Kamera dazu. Ein anderes Projekt schreibt seine eigene `Umwelt`.

## Achsen und Einheiten

x nach Ost, y nach Nord (m), Höhen in m; Richtungen in Grad von Nord über Ost; Zeit in echten Sekunden.

## Tempo (`Tempo`)

v = Hang × Belag × Wasser × Richtung.

| Teil | Regel | Quelle |
|---|---|---|
| Hang | W = 6 · exp(−3,5 · \|S + 0,05\|) km/h, S die Steigung in Gehrichtung über 2 m | Tobler 1993 |
| eben | 5,04 km/h = 1,40 m/s; 5 % bergab 1,67 m/s; 10 % bergauf 0,99 m/s | folgt |
| zügig | 3,0 m/s auf ebenem Weg, am Hang im selben Verhältnis | [G] |
| Belag | Weg 1,0; abseits 0,6 (Tobler: 3/5); Grasweg 0,8; Sand 0,6; Watt 0,5 | Tobler, sonst [G] |
| Wasser | 1 − d / 0,9 m, mindestens 0,15 (Kriechen, damit man aus tiefem Wasser herauskommt) | [G] |
| Richtung | seitwärts und rückwärts 0,6, dazwischen mit dem Kosinus zum Blick | [G] |
| Anlauf | 3,5 m/s² (1,40 m/s in 0,4 s) | [G] |

## Wasser und Stand (`Stand`, `Geher`)

- Tiefe d: was die `Umwelt` meldet (im Lauf Spiegel − Boden + Hs/2).
- Grenze des Stands nach Abt, Wittler, Taylor und Love (1989): d · v = 0,0929 · (e^(0,001906 · L · M + 1,09))² m²/s mit
  Größe L (m) und Masse M (kg). Beispiel der Arbeit (62 in, 105 lb: 11,7 ft²/s): 1,09 m²/s. 1,80 m und 75 kg: 1,37 m²/s.
- Über 0,9 m Tiefe oder über der Grenze geht kein Schritt dorthin, wo es tiefer wird, und keiner, wo bei gleicher Tiefe
  das Produkt wächst. Ein Schritt ins Flachere geht immer.

## Hindernisse (`Grundrisse`, `Geher`)

- `Umwelt.begehbar(ost, nord, halbmesser)`: Die Person ist ein Kreis von 0,30 m [G].
- `Grundrisse`: Wandstrecken je Haus; frei ist, wo keine Wand näher liegt als der Halbmesser und der Ort in keinem Haus
  liegt (Strahl nach Osten, nur bei geschlossenem Zug der Wände).
- Ist ein Schritt versperrt, sucht der Geher die kleinste Drehung (bis 85°, auf rund 0,3° eingegrenzt), mit der es geht,
  und geht dort mit dem Kosinus der Drehung: Er gleitet an der Wand entlang.
- Ein Bild wird in Teilschritte von höchstens 0,15 m zerlegt; dünne Wände werden nicht übersprungen.

## Rad (`Gangart`, `Tempo`, `Geher`; seit FG2, F327 A)

- `Gangart.RAD`: auf Wegen 5,0 m/s in der Ebene [G], am Hang im selben Verhältnis wie das Gehen (5 % bergab 5,96 m/s,
  5 % bergauf 4,20 m/s), auf einem Grasweg mal 0,6 [G]. Abseits der Wege, im Wasser, seitwärts und rückwärts wird
  geschoben: Es gilt das Gehen (ohne „zügig“).
- Rollt das Rad schneller als ein zügiger Schritt, fährt es mit 1,5 m/s² an, bremst mit 3,0 m/s² und dreht höchstens
  120 °/s [G] (bei 5 m/s ein Bogen von 2,4 m).
- Auge 1,90 m über dem Boden [G]; der Kopf ruht. `Geher.radTempo` stellt das Tempo ein.

## Kante (`Geher`; seit FG2)

Wo der Boden um mehr als 1,2 m springt [G] (der Rand eines Anlegers über dem Watt), geht kein Schritt; `sperre` nennt
„Kante“. Über eine Kante hinweg zählt für die Steigung der Boden am Ort: Am Rand eines Decks wird niemand langsamer.

## Wegsuche (`Wegsuche`; seit FG2, F324 A)

Der schnellste Weg über das begehbare Gelände, ohne Wegenetz: A* auf einem Gitter von 1 m über der `Umwelt`.

| Teil | Regel |
|---|---|
| Kosten | Gehzeit der Kante: Länge durch Tobler(Steigung zwischen den Zellen) × Belag × Wasser; mit dem Rad auf Wegen sein Tempo |
| gesperrt | Zelle, in deren Mitte man nicht stehen kann (`Geher.stehbar`); Kante mit einem Sprung des Bodens über 1,2 m; schräg nicht um eine Ecke |
| dünne Wand | steht neben einer der beiden Zellen etwas Gesperrtes oder liegt ein Hindernis im Kreis von 0,75 m um ihre Mitte, werden Punkte auf der Kante geprüft (höchstens 0,5 m auseinander) |
| Schätzung | Luftlinie durch das größte Tempo der Gangart: nie zu hoch, der Weg ist der schnellste auf dem Gitter |
| Feld | Rechteck um Start und Ziel plus 400 m; ohne Weg darin einmal mit 1 200 m; höchstens 16 Mio. Zellen (13 Byte je Zelle) |
| Ziel hinter Gräben | der Weg endet am erreichbaren Ort, der dem Ziel am nächsten liegt (`Weg.fehlt` in m), wenn der wenigstens 10 m näher liegt als der Start |
| Insel | vor der Suche wird vom Ziel aus geflutet (höchstens 150 000 Zellen): Trifft die Flut weder den Start noch den Rand des Felds, liegt das Ziel auf einer Insel; dann endet die Suche, sobald sie über 600 000 Zellen dem Ziel nicht näher gekommen ist [G] |
| Begradigen | Treppen des Gitters werden Geraden, wo die Gerade begehbar ist (alle 0,25 m geprüft) und nicht länger dauert |

`Wegsuche.Weg`: Linie, Länge, Gehzeit, Anteil auf Wegen, geöffnete Zellen, Rechenzeit, `fehlt`. Die Suche fragt die
`Umwelt` in ihrem Faden (im Lauf eine eigene `Gehwelt.fuerFaden()`); `abbruch` beendet sie von außen. Gemessen auf Hooge
(Rechner): Anleger – Hanswarft 1 478 m in 0,4 s (247 000 Zellen), die längste von zehn Suchen 1,1 s; ein Ziel in einer
Fenne hinter Gräben ohne die Inselprobe 14 s, mit ihr rund 1 s.

## Auge und Kopf (`Geher`, `Kopf`)

- Auge 1,70 m über dem Boden am Ort, geglättet mit 0,25 s Verzug und nie schneller als 0,8 m/s gehoben oder gesenkt [G].
  Nicht über eine Fläche gemittelt: Am Rand eines schmalen Stegs zöge der Graben daneben das Auge herab.
- Kopfbewegung (abschaltbar, F319 B): Hub ± 1,5 cm im Takt der Schritte, Pendeln ± 1,0 cm im halben Takt [G]. Takt 2,0
  Schritte je Sekunde bei 1,40 m/s (Hirasaki u. a. 1999; MacDougall und Moore 2005), ± 0,56 je m/s. Blickrichtung bleibt.

## Prüfung

`java -cp dist/Renderer.jar com.dan.physics.gang.demo.GangCheck` – 69 Prüfsteine ohne Grafikkarte und ohne Gebiet, Attest
`docs/status/FG2_Gang.md`. Im Gebiet: `com.dan.lauf.demo.GehweltCheck`; mit der Karte: `com.dan.lauf.demo.GehblickCheck` und `MitfahrtCheck`.

## Quellen

- Tobler, W. (1993): Three presentations on geographical analysis and modeling (Wanderfunktion; abseits der Wege 3/5).
- Abt, S. R., Wittler, R. J., Taylor, A., Love, D. J. (1989): Human stability in a high flood hazard zone. Water Resources
  Bulletin 25 (4).
- Hirasaki, E., Moore, S. T., Raphan, T., Cohen, B. (1999): Effects of walking velocity on vertical head and body movements
  during locomotion. Experimental Brain Research 127.
- MacDougall, H. G., Moore, S. T. (2005): Marching to the beat of the same drummer. Journal of Applied Physiology 99.
