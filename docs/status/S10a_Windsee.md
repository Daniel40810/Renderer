# S10a Windsee – Attest

2026-12-03T20:46:06.810826500Z

```
== Teil 1 – Formel (Prüfstein 1)
  ok     voll ausgereift im Tiefen, U = 5 m/s: H_s g/U², ν: 0,2413, 0,1330  [0,2413, 0,133 ± 1 %]
  ok     voll ausgereift im Tiefen, U = 10 m/s: H_s g/U², ν: 0,2413, 0,1330  [0,2413, 0,133 ± 1 %]
  ok     voll ausgereift im Tiefen, U = 20 m/s: H_s g/U², ν: 0,2413, 0,1330  [0,2413, 0,133 ± 1 %]
  ok     kurzer Fetch im Tiefen, χ = 100: ε, ν gegen die führende Ordnung und gegen JONSWAP: ε 1,536e-05 (führend 1,538e-05, JONSWAP 1,600e-05), ν 0,628 (0,628, 0,629)  [± 2 %, JONSWAP ± 10 %]
  ok     kurzer Fetch im Tiefen, χ = 1000: ε, ν gegen die führende Ordnung und gegen JONSWAP: ε 1,487e-04 (führend 1,509e-04, JONSWAP 1,600e-04), ν 0,338 (0,337, 0,338)  [± 2 %, JONSWAP ± 10 %]
  ok     begrenzte Tiefe, δ = 0,01: ε, ν gegen die Grenze; hsTpGrenze gleich: 2,610e-06 gegen 2,663e-06, 1,119 gegen 1,125  [± 3 %]
  ok     begrenzte Tiefe, δ = 0,05: ε, ν gegen die Grenze; hsTpGrenze gleich: 2,129e-05 gegen 2,158e-05, 0,613 gegen 0,615  [± 3 %]
  ok     H_s wächst mit Wind, Fetch und Tiefe: ja  [monoton]
  ok     keine Windsee unter 1,5 m/s, ohne Fetch, ohne Tiefe: 0  [0]
  ok     mss gegen das Integral, H_s 0,17 m, T_p 1,73 s: 0,00748 gegen 0,00748  [± 1 %]
  ok     mss gegen das Integral, H_s 1,00 m, T_p 5,00 s: 0,00927 gegen 0,00927  [± 1 %]
  ok     mss gegen das Integral, H_s 0,05 m, T_p 0,80 s: 0,00151 gegen 0,00151  [± 1 %]
  ok     Schaumkrönchen: keine unter 3 m/s; eine junge See bricht mehr als eine alte: W(2,9) 0,0000 %, W(8, jung) 0,724 %, W(8, alt) 0,426 % (W_Z 0,470 %)  [0, jung > alt > 0]
== Teil 2 – Fetch in einer Testwelt (Prüfstein 3)
  ok     Wind von West: Fetch gegen den Abstand vom Westufer (Zellen): größte Abweichung 0,00  [≤ 1]
  ok     Wind von West, im Lee der Insel: Fetch vom Ostrand der Insel (Zellen): größte Abweichung 0,00  [≤ 1]
  ok     gleiche Tiefe: mittlere Tiefe längs des Fetchs gleich 2 m: 0,00e+00 m  [< 10⁻⁴]
  ok     Wind aus Südwest: Fetch längs der Diagonale (Zellen der Diagonale, außerhalb des Lees der Insel): größte Abweichung 0,00 bei 17324 Zellen  [≤ 1]
  ok     offene See am Westrand: Fetch F_RAND + Weg, Tiefe der Zelle: 101000 m  [101000 m]
  ok     feines Gitter (10 m) im groben (20 m) gegen das ganze Becken in 10 m, Wind aus WSW, ab 200 m vom Land: H_s: größte Abweichung 2,35 % (näher am Land 27,8 %)  [< 3 %]
  ok     wirksamer Fetch gegen genaue Strahlen, ab 200 m vom Land (zufällige Zellen): Median, 95 %: 0,3 %, 8,1 % (größte 26,3 %, 324 Zellen); näher am Land 0,4 %, 5,0 % (139)  [< 1 %, < 10 %]
== Teil 3 – das Feld über zwei Gitter (Windseefeld)
  ok     Netze: G2 bleibt 200 m, G3 wird 40 m: [Windsee G2 UTM 32, O 428000–502000, N 6011000–6097000, Zelle 200 m, 370 × 430, Windsee G3 UTM 32, O 454000–478000, N 6025000–6057000, Zelle 40 m, 600 × 800]  [2 Netze, 200 m und 40 m]
  ok     Zusammenziehen: drei von vier Teilen nass, Tiefe ihr Mittel: 2,000 m  [2 m]
info Dauer der Felder G2 + G3 (40 m): 159 ms (Arbeitsumgebung, 2 Kerne)
  ok     Luv (West) gegen Lee (Ost) der Insel bei Westwind 8 m/s: H_s (m): Luv 0,389, Lee 0,043, 6 km im Lee 0,389  [Luv > 3 · Lee, wächst im Lee]
  ok     Mitte der Insel (weiter als zwei Zellen vom Ufer) bleibt ohne Windsee: 0,000 m  [0]
  ok     trockene Zelle am Ufer gefüllt (das Bild mittelt dort nicht zur Null): 0,389 gegen 0,389 m  [> halb so hoch]
  ok     Faktor der Kräusel: Lee-Ufer gedämpft, Luv voll; 1 − exp(−F/25 m): Lee 0,55, Luv 1,000  [Lee < 0,8, Luv > 0,99]
  ok     Seegangsnetz: die Länge der Richtung trägt den Faktor (Netze der Windsee gekennzeichnet): 0,250, 1,000  [0,25, 1]
== Teil 4 – Windsee gegen physics.waves im Archiv „Ruhiger Tag mit Seegang“ (Prüfstein 2)
info 09 UTC: Wind 2,6 m/s aus 244°, 344 Zellen; H_s Windsee/Archiv Median 2,17 (25 % 1,80, 75 % 2,52); T_p Median 0,33
info 12 UTC: Wind 2,9 m/s aus 273°, 1528 Zellen; H_s Windsee/Archiv Median 1,65 (25 % 1,34, 75 % 2,10); T_p Median 0,76
info 15 UTC: Wind 2,4 m/s aus 294°, 1565 Zellen; H_s Windsee/Archiv Median 1,64 (25 % 1,23, 75 % 2,10); T_p Median 0,28
  ok     Prüfstein 2: Median H_s(Windsee)/H_s(physics.waves) über G3w, Tiefe ≥ 0,5 m, H_s ≥ 5 cm, 9/12/15 UTC: 1,71 (25 % 1,33, 75 % 2,16; 3437 Werte); T_p 0,29  [0,5 … 2]
== Teil 5 – im Bild, „Ruhiger Tag“ ohne Seegang im Archiv (Prüfsteine 10, 11; Bilder)
  ok     Prüfstein 10: Windsee aus – kein Netz des Seegangs im Bild: 0 Netze  [0]
  ok     Prüfstein 10: Windsee bei Windstille gleich Windsee aus (Luv, feste Belichtung): größter Unterschied 0,00e+00  [bitgleich]
  ok     Windsee an: zwei Netze im Bild (G2, G3): 2 Netze  [2]
info Luv_Westspitze: 150 m voraus Wasser 1,25 m NHN, H_s 0,187 m; Unterschied an/aus im Mittel 0,0252
info Lee_Vorland: 150 m voraus Wasser 1,31 m NHN, H_s 0,068 m; Unterschied an/aus im Mittel 0,0079
info Oben: 150 m voraus Wasser 1,29 m NHN, H_s 0,207 m; Unterschied an/aus im Mittel 0,0036
info Dauer der Windsee: 0,06 s je Rechnung (G2 + G3 zu 40 m, 2 Rechnungen)
  ok     Luv vor der Westspitze höher als Lee vor dem Vorland im Osten (H_s, m): Luv 0,155, Lee 0,095  [Luv > Lee]
  ok     Szenen mit Windsee: keine Brecher aus P13c (Luv; bis S10b): 0 Scheitel  [0]
info Dauer je Bild in 1080p, Luv_Westspitze (Median aus 6 Standbildern / 12, im Wechsel): aus 30,67 ms (29,43 … 33,44), an 38,80 ms (37,91 … 39,44), an ohne Höhe 33,14 ms (32,84 … 34,06)
info Dauer je Bild in 1080p, Oben (Median aus 6 Standbildern / 12, im Wechsel): aus 32,10 ms (31,13 … 33,63), an 38,46 ms (38,14 … 41,66), an ohne Höhe 36,85 ms (35,83 … 38,90)
  FEHLT  Prüfstein 11: Kosten der Windsee je Bild in 1080p, Luv (ms): an 38,80, aus 30,67, Unterschied 8,14; von oben 6,36  [≤ 1]
  ok     B1: Wechsel ruhig → ruhigsee → sturm nimmt die Netze des vorigen mit: 2, [G3w, G2w], 2  [2, nur Archiv, 2]
```

35 Prüfsteine, 1 Verstöße. Laufzeit 198 s.
