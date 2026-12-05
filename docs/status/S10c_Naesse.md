# S10c Nässe mit Gedächtnis – Attest

2026-12-04T17:44:17.762680100Z

```
== Teil 1 – Formeln
  ok     Lekner und Dorf: Sand trocken 0,182 → nass (Ångström gemessen 0,091): 0,0952 (+4,6 %)  [± 10 %]
info Lekner und Dorf: schwarzer Schimmel 0,141 → 0,0720 (Ångström 0,084, -14,3 %); heller Sand 0,35 → 0,2026, Schlick 0,12 → 0,0606
  ok     Penman (Rate jetzt, auf den Tag gerechnet): Oktober bedeckt 0,3–3 mm/Tag, Sommermittag klar 8–20, mit mehr Wind mehr: Oktober 2,12 (Wind 14 m/s: 2,57), Sommer 15,94 mm/Tag  [[G]]
info Trocknungszeit Sand: Oktober 2,8 h, Sommer 0,4 h; Gras 0,9 h, 0,2 h
  ok     Seit wann trocken ohne Zustand gegen mit Zustand (1 s), Tide M₂ 1,2 m, 24 Zeitpunkte × 60 Höhen: Fehler im Median 0,36 % (95 %: 2,8 %), 95 % der Fälle unter 304 s (578 Fälle)  [Median ≤ 2 %, 95 % ≤ 10 min]
  ok     Austrittspunkt ohne Zustand gegen Zeitschritt (Turner), tan β 0,02, v_e 2,7e-07 m/s: Fehler bezogen auf die Höhe der Sickerfläche: Median 0,3 %, 95 % unter 2,2 % (33 Fälle)  [95 % ≤ 10 %]
  ok     Austrittspunkt ohne Zustand gegen Zeitschritt (Turner), tan β 0,10, v_e 6,6e-06 m/s: Fehler bezogen auf die Höhe der Sickerfläche: Median 0,1 %, 95 % unter 3,4 % (32 Fälle)  [95 % ≤ 10 %]
  ok     Überlaufhöhe (Priority-Flood) gegen Iteration bis zum Festpunkt; Senke mit Lücke im Wall auf 1,05 m: größter Unterschied 0,00e+00, Überlauf in der Mitte 1,0500 m (Gelände 0,7000 m)  [gleich, 1,05 m]
== Teil 2 – Feld in einer Testwelt (Strand 1:50, Senke, Tide M₂ 1,2 m, fallend)
info Feld: 76160 gültige Zellen, 48000 nass jetzt, 455 ms
  ok     η₀ je Zeit gleich der Tide zu der Zeit (geflutet, bis 2,5 m darüber; seit A48 auf halbe Genauigkeit gerundet): größter Unterschied 0,00e+00 m über 924480 Werte  [< 1e-5 m]
  ok     Senke im Feld: Überlauf über dem Gelände in der Mitte: Überlauf 0,493 m, Gelände 0,334 m  [> 8 cm]
  ok     Seit S10d: Höchststand im Feld gleich dem Hochwasser (1,2 m), auch an Land darüber (geflutet): größter Unterschied 0,00e+00 m, 76160 Zellen, davon 20160 über dem Hochwasser  [< 1e-6 m]
  ok     Seit L8e3 (A48): über der Obergrenze der Masche weder Nässe noch Teek noch Schlickfilm: 14722 Orte knapp darüber, 0 mit etwas; Gelände über der Grenze an 3847 Orten (dort spart die Karte das Feld)  [0]
== Teil 3 – naesse.glsl gegen core.szene.Naesse (Testwelt, Karte)
  ok     Karte gegen Prozessor: Sättigung, Glanz, Pfütze, seit trocken (4096 Orte): 4096 von 4096 gleich (≤ 2e-3), größter Unterschied der übrigen 0,000; 2754 Orte mit Feld, 854 mit Pfütze, 1011 glänzend  [≥ 99,5 %]
  ok     Seit S10d: Höchststand auf der Karte gleich Java (bilinear über die Zellen, die ihn kennen): 4096 von 4096 gleich (≤ 1e-4 m)  [alle]
  ok     Albedo nass auf der Karte gleich Lekner und Dorf in Java: 0,095164 gegen 0,095164  [< 1e-5]
== Teil 4 – im Bild
  ok     Feld im Szenario (Japsand, steigend): 102400 gültige Zellen, 12732 nass, 388 ms, 48 Stände gelesen; Zeiten mit Stand 13 von 13  [> 1000 Zellen]
  ok     Rechenzeit des Felds (im Hintergrund): 388 ms  [< 1,5 s [G]]
  ok     Gleiche Szenenzeit auf zwei Wegen (direkt; über 30 min früher): Feld bitgleich: gleich  [bitgleich]
info Film im Tal: Auge bei O 465220 / N 6047300 (Kante bei O 465340)
info Fläche des Seegangs in der Bildschleife: steht nicht
  FEHLT  Film im Tal (Japsand, Luv, Pegel −0,3 m steigend, Netz der Clipmap): Bildpunkte, die das Wasser statt des Sands zeichnet: 0 Bildpunkte (0,00 %)  [> 0]
info Änderung von Bild zu Bild (0,1 s) in der unteren Hälfte: mit Film 0,0082, ohne 0,0082 (mittlere Änderung der Leuchtdichte, bezogen)
info Japsand_Luv steigend: Unterschied mit/ohne im Mittel 0,0192; Feld 102400 gültig, 12732 nass
info Japsand_oben steigend: Unterschied mit/ohne im Mittel 0,0295; Feld 102400 gültig, 23457 nass
info Japsand_Luv fallend: Unterschied mit/ohne im Mittel 0,0168; Feld 102400 gültig, 13002 nass
info Japsand_oben fallend: Unterschied mit/ohne im Mittel 0,0354; Feld 102400 gültig, 20640 nass
  ok     Hallig nach Landunter: das Feld kennt das Wasser von vorhin, das Bild ändert sich: Feld 102400 gültig, 61651 nass; Unterschied im Mittel 0,0110  [> 0]
info B19: Unterschied ohne Uferband 0,0000 | 0,0000 | 0,0000 | 0,0000; ohne Nässe 0,0084 | 0,0451 | 0,0031 | 0,0398; ohne Film 0,0000 | 0,0000 | 0,0000 | 0,0000 (je Viertel: links oben, rechts oben, links unten, rechts unten)
  ok     B19 an und aus gerechnet (Bild S10c_B19.png): siehe Auskunft  [Befund]
info Dauer je Bild in 1080p, Japsand_Luv (Median aus 10 Standbildern / 12, im Wechsel): aus 18,61 ms (18,08 … 18,87), an 20,22 ms (19,67 … 20,59)
  FEHLT  Kosten der Nässe je Bild in 1080p (ms; seit SF209 A Ziel ≤ 1,5 in der schlechtesten Ansicht): an 20,22, aus 18,61, Unterschied 1,60  [≤ 1,5]
```

20 Prüfsteine, 2 Verstöße. Laufzeit 215 s.
