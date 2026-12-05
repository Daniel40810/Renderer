# S10d Spuren und Ton – Attest

2026-12-04T17:40:41.664365Z

```
== Teil 1 – Formeln
  ok     Teek-Linie: 1 auf der Linie z = hT + R, 0 jenseits von ± (B/2 + 0,25 m), dünne Streu seewärts (höchstens 0,15), keine, wo der Höchststand nicht 0,1 m über dem Ruhewasser liegt; mit u = 1 um die Unruhe seewärts verschoben: Linie 1,00, Rand 0,00, Streu 1,5 m seewärts 0,090, Höchststand am Ruhewasser 0,00, versetzt 1,00  [1 / 0 / 0,05–0,15 / 0 / 1]
info Teek auf tan β 0,05: Band (Dichte > 0,5) waagerecht von -0,48 bis +0,48 m (0,95 m breit, senkrecht 0,048 m)
info Teek auf tan β 0,50: Band (Dichte > 0,5) waagerecht von -0,47 bis +0,47 m (0,94 m breit, senkrecht 0,470 m)
  ok     Schlickfilm: auf Gras 0,6 m unter dem Höchststand voll, auf Watt keiner, unter dem Ruhewasser keiner, 1 cm unter dem Höchststand keiner: Gras 0,550, Watt 0,000, unter Wasser 0,000, knapp 0,000  [0,55 / 0 / 0 / 0]
  ok     Windschatten hinter einer Wand 4 m über dem Wasser (Wind nach Osten): U/U₀ = 0,15 + 0,85 · glatt(2, 25, x/H); im Luv und bei Windstille 1: größter Unterschied 2,8e-08 über 154 Zellen; Luv 1,00; still 1,00; bei 2 H 0,150, 10 H 0,387, 20 H 0,897  [< 1e-6, 1, 1]
  ok     Häuser als Raster (Hülle 10 × 10 m, Zellen 2 m): First in den Zellen der Hülle: 25 Zellen mit First, 0 falsch  [25 / 0]
  ok     A46: Art und Faktor der Tiefe in einem float (Art + 2 · round(1000 s)) zurückgewonnen: größter Fehler 3,0e-08  [< 1e-6]
  ok     Ton am Ufer, Strand 1:20, 60 s bei 30 Bildern/s: 8 Stellen; Schwappen 16, Klatschen 0, Glucksen 0; bei Zeitraffer 60: 0  [Schwappen > 5, kein Klatschen; gerafft 0]
  ok     Ton am Ufer, Strand 1:3, 60 s bei 30 Bildern/s: 8 Stellen; Schwappen 0, Klatschen 25, Glucksen 45; bei Zeitraffer 60: 0  [Klatschen > 5, Glucksen > 0; gerafft 0]
== Teil 2 – uferband.glsl (Windschatten, Trübungssaum) gegen Java
  ok     Windschatten auf der Karte gleich Java (4096 Orte): 4096 gleich (≤ 1e-4), größter Unterschied der übrigen 0,00e+00; 194 Orte im Lee (U/U₀ < 0,5)  [≥ 99,9 %, Lee > 0]
  ok     Trübungssaum auf der Karte gleich Java (4096 Orte): 4096 gleich (≤ 0,05 g/m³), größter Unterschied der übrigen 0,000; 3774 Orte mit Saum  [≥ 99,9 %, Saum > 0]
== Teil 3 – im Bild
info A46: Bildpunkte, die der Film im Tal deckt (vier Augenblicke): mit Begrenzung 122535, ohne 114122; Änderung der Leuchtdichte von Bild zu Bild mit 0,0081, ohne 0,0081
info A46: Grund, der von Bild zu Bild auftaucht oder verschwindet (der Film im Tal wechselt, drei Wechsel): mit Begrenzung 150021, ohne 138843 Bildpunkte (Auskunft: das flache Wasser liegt mit der Begrenzung auf den Rippeln)
  ok     A46: das Netz zeichnet mit der Höhe des Grunds aus der Clipmap des Geländes (Film im Tal mit und ohne gerechnet): Film mit 122535, ohne 114122 Bildpunkte  [gerechnet; Bewertung in der App]
  ok     Trübungssaum (vor der Kante des Japsands): Bildpunkte, die sich ändern, und dort mehr Rot gegen Blau (brauner): 3569 Bildpunkte; (R − B)/(R + B) mit -0,0454, ohne -0,0931; Feld des Uferbands 98596 Zellen  [> 0, brauner]
  ok     Schaumstreifen bei Wind unter Bft 7 (Ruhiger Tag): an und aus bitgleich: gleich  [bitgleich]
  ok     Ton am Ufer in der Bildschleife (Japsand, 20 s, Zeitraffer 1): Schwappen 5, Klatschen 0, Glucksen 0; 8 Stellen; nächstes Ereignis 1 m vom Ohr; Feld 98596 Zellen  [> 0, höchstens 10/s]
  ok     Höchststand im Feld (25 h, Proben alle 30 min, je Block bilinear, geflutet) gegen dieselbe Rechnung ohne Flut aus der Quelle des Bilds an nassen Orten: 20 Orte, größter Unterschied 0,0113 m; Feld 187 ms, 110 Proben gelesen  [≥ 10 Orte, ≤ 2 cm (Flut)]
info Feld (A48, A55): 102400 Zellen mit Höchststand, 0 mit zweiter Linie (letzte Tide 0,15 m tiefer), 0 mit Auflauf über 1 cm
  ok     Teek-Linie und Schlickfilm nach dem Landunter (Westspitze): Bildpunkte, die sich ändern: 125106 Bildpunkte (24,13 %), Unterschied im Mittel 0,0110  [> 0]
info Westspitze, Deich nach Westen: 28885 Bildpunkte anders (5,57 %)
info Windschatten im Bild: mittlerer Unterschied 2,04e-04 (nachts: das Bild ist dunkel)
info Wind am Auge 14,0 m/s aus 264°
  ok     Windschatten im Landunter an der Hanswarft (23:30 UTC): Zellen mit U/U₀ < 0,5 im Feld: 5400 Zellen im Windschatten (U/U₀ < 1), davon 2414 im Lee (< 0,5); im Bild von Nordosten 2146 Bildpunkte anders  [> 0]
  ok     Schaumstreifen zum Hochwasser der Sturmflut (ab Bft 7): 40 Bildpunkte anders  [> 0 ab 13,9 m/s, sonst 0]
info Dauer je Bild in 1080p, Japsand_Luv (Median aus 10 Standbildern / 12, im Wechsel): aus 20,12 ms (19,58 … 22,29), an 20,03 ms (19,80 … 21,64)
  ok     Kosten von S10d je Bild in 1080p (ms; Standbild: ohne das Netz der Clipmap): an 20,03, aus 20,12, Unterschied -0,08  [≤ 0,5 [G]]
```

18 Prüfsteine, alles in Ordnung. Laufzeit 180 s.
