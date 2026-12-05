# S10b Uferband – Attest

2026-12-04T17:46:22.238656700Z

```
== Teil 1 – Formeln
  ok     Höhen nach Rayleigh (Glied, Anteil 0,0): H₁/₃/Hs und H_rms/Hs: 1,002, 0,708 (40000 Ereignisse)  [1 ± 0,03; 0,707 ± 0,02]
  ok     Auflauf: Anteil der Ereignisse über R₂ (Anteil 0,0; R₂ = 0,161 m bei Hs 0,5 m, T 3,05 s, 1:20): 2,00 %  [2 ± 0,3 %]
  ok     Höhen nach Rayleigh (Glied, Anteil 0,5): H₁/₃/Hs und H_rms/Hs: 1,000, 0,708 (40000 Ereignisse)  [1 ± 0,03; 0,707 ± 0,02]
  ok     Auflauf: Anteil der Ereignisse über R₂ (Anteil 0,5; R₂ = 0,161 m bei Hs 0,5 m, T 3,05 s, 1:20): 1,95 %  [2 ± 0,3 %]
  ok     Klassen: mittlere Teilnahme bei Gewicht 0,5: 0,500  [0,5 ± 0,02]
  ok     R₂: bis tan β 0,08 Stockdon (2006) genau; größter Schritt je 0,001 in tan β: genau, 1,40 %; 1:3 1,76 m, 1:20 0,23 m, 1:50 0,17 m (Hs 0,6, L₀ 25 m)  [genau; < 2 %]
info Zunge: Schicht 0,25 m auf 1:20, Löser 2400 Zellen zu 0,025 m; Auflauf 0,417 m bei 5,34 s, Front zurück (5 % über der Linie) bei 11,59 s; u₀²/2g = 0,500 m
  ok     Zunge: Dauer D = 2 u₀ / (g sin β) aus dem Auflauf des Lösers gegen seine Dauer (Front zurück): 11,68 s gegen 11,59 s (+0,8 %)  [± 15 %]
  ok     Zunge: Zeit des höchsten Stands p D gegen den Löser (p = 0,4 [G] statt 0,5: Rücklauf mit Reibung und Versickern länger): 4,67 s gegen 5,34 s (0,88)  [0,7 … 1,0]
  ok     Zunge: Spitze nach Ritter bei 3,19 s – Neigung von √h zwischen 1 und 2 m hinter der Front des Lösers: 0,0343 gegen 0,0334 /√m (+2,9 %); die Spitze nach Ritter läge 1,09 m vor der Front des Lösers (h ≥ 1e-5 m)  [± 20 %]
  ok     Zustandslos: zwei Augen (1,4 km auseinander) geben am selben Ort dasselbe (drei Zeiten): 0 von 630 Orten anders (> 1e-6), größter Unterschied 9,5e-08  [≤ 0,5 %]
  ok     Stetig je 0,02 s an 40 Orten über 120 s: Hülle (m), Glanz auf dem Trockenen: 0,028 m, 0,005; bedeckt 31,2 % der Zeit  [≤ 0,25 m; ≤ 0,05]
  ok     Brandung: Gewicht an der Linie (0,15 m) und in 3 m Tiefe; Schaum in 3 m: 1,00, 0,00; 0,00; frischer Schaum in 0,15 m 42 % der Zeit  [> 0,9, 0, 0]
  ok     Stetig in Tp (knapp unter und über T₆ und T₅ · Q^w, w = 0,02 / 0,5 / 0,999): Zunge, Schaum, Glanz, Nässe, Walzen, Gewicht: größter Unterschied 0,0011  [≤ 0,01]
  ok     Brandung: das Fenster der Ereignisse (5 voraus, 2 zurück) gegen ein weites (20, 8), 1:100, Tiefe 3 … 30 cm: größter Unterschied 0,0e+00; Schaum an 28 % der Orte  [0]
== Teil 2 – das Feld in einer Testwelt
  ok     Strand 1:25: Neigung und Normale an der Linie (±20 m), Median der Abweichung: 0,00 %, 0,00° (6217 Zellen)  [≤ 3 %, ≤ 2°]
  ok     Strand: η₀ an Land gefüllt (0,5 m), Hs bei senkrechtem Einfall unverändert: 10442 Zellen an Land, 0 mit anderem η₀, 0 mit anderem Hs  [0, 0]
info Dauer des Felds (320 × 320 Zellen zu 2 m, Testwelt ohne Kacheln): 10 ms auf allen Kernen, 19 ms in einem Faden; 27150 gültige Zellen
  ok     Deich mit Krone 2,8 m über η: der Polder dahinter (−1 m NHN) ist gesperrt: 0 von 50847 Zellen gültig  [0]
  ok     Deich mit Krone 1,2 m über η: Polder erreichbar über die Krone (Sperre − η₀), aber keine Welle läuft hinüber: 48951 Zellen, Sperre 1,20 … 1,20 m; 0 von 12000 Proben nass  [Krone ± 0,15 m; 0]
  ok     Flaches Watt 10 cm unter η₀, das das Wasser trocken nennt: keine Zunge 4, 60 und 120 m hinter der Linie (unter dem Ruhewasser zeichnet das Band nichts): nass in 0, 0, 0 von 4800 Proben  [0, 0, 0]
  ok     Watt knapp über η₀ (1:2000): Zunge 4 m hinter der Linie, keine 60 m und 120 m dahinter (Sperre aus dem Abstand): nass in 4705, 0, 0 von 4800 Proben  [> 0, 0, 0]
  ok     Lee: Wellen laufen vom Ufer weg – keine Zunge, keine Walzen, aber das Band ersetzt die Statistik an der Linie: 27150 gültige Zellen; nass 0, Schaum 0; Gewicht in 0,1 m Tiefe 1,00  [0, 0; > 0,9]
== Teil 3 – uferband.glsl gegen core.szene.Uferband (Testwelt, Karte)
  ok     Karte gegen Prozessor: alle Größen an Land und im Wasser (4 Zeiten, 4096 Orte je Zeit): 16383 von 16384 gleich (≤ 2e-3), größter Unterschied der übrigen 1,000; 5872 Orte mit Band an Land, 1412 mit Schaum im Wasser  [≥ 99,5 %]
== Teil 4 – im Bild, „Ruhiger Tag“, Wind aus West 8 m/s
  ok     Uferband bei Windstille gleich Uferband aus (Luv, feste Belichtung): größter Unterschied 0,00e+00; Feld 0 gültige Zellen, 149 ms, 1 Rechnungen  [bitgleich]
info Ufer Luv_flach: 470363 / 6047727, Normale seewärts (-0,57, 0,82), tan β 0,021, Hs 0,42 m
info Ufer Luv_steil: 473328 / 6041500, Normale seewärts (-1,00, -0,03), tan β 0,150, Hs 0,38 m
info Ufer Lee: 473653 / 6040409, Normale seewärts (0,68, -0,73), tan β 0,005, Hs 0,31 m
  ok     Ufer im Luv gefunden (Wasser mit Hs > 0,1 m an Land, Normale gegen den Wind): 3 Ufer  [≥ 1]
info Luv_Westspitze: Unterschied an/aus im Mittel 0,0075; Feld 89201 gültige Zellen, 40 ms
info Luv_flach: Unterschied an/aus im Mittel 0,0070; Feld 78122 gültige Zellen, 35 ms
info Luv_steil: Unterschied an/aus im Mittel 0,0018; Feld 91483 gültige Zellen, 46 ms
info Lee: Unterschied an/aus im Mittel 0,1282; Feld 90865 gültige Zellen, 30 ms
info Luv_flach_oben: Unterschied an/aus im Mittel 0,0062; Feld 72076 gültige Zellen, 42 ms
  ok     Feld im Bild: gültige Zellen am Ufer: 72076 gültige Zellen, 42 ms, 11 Rechnungen  [> 0]
info Dauer je Bild in 1080p, Luv_flach (Median aus 6 Standbildern / 12, im Wechsel): aus 32,88 ms (31,92 … 39,62), an 33,90 ms (32,74 … 37,08)
  FEHLT  Kosten des Uferbands je Bild in 1080p (ms): an 33,90, aus 32,88, Unterschied 1,02  [≤ 1]
```

26 Prüfsteine, 1 Verstöße. Laufzeit 123 s.
