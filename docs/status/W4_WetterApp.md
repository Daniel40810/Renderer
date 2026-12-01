# W4 – das Wetter in der Anwendung HalligHooge

Attest für `Wetter W4 – das Wetter in der Anwendung`, Version 0.1. Stand 01.12.2026 11:40, OpenJDK 64-Bit Server VM 21.0.11, 16 Kerne.

18 Prüfsteine, 0 Verstöße. Die Grenzwerte standen vor der Messung fest; [G] heißt gesetzt.

| Teil | Größe | Wert | Grenze | Urteil |
|---|---|---|---|---|
| 1 Szenen, Regiebücher, Uhr, Blitze (ohne Karte) | WF29 A: jede Szene hat ein Wetter, das sich setzen lässt | 16 Szenen, 14 mit Zeile wetter, 16 gesetzt | alle, ≥ 14 mit Zeile | ok |
| 1 Szenen, Regiebücher, Uhr, Blitze (ohne Karte) | Neue Szenen „Schneesturm über Hooge“ und „Gewitter über Hooge“ mit Wind der Regie (WF30 A) | Schneesturm über Hooge; Gewitter über Hooge | beide | ok |
| 1 Szenen, Regiebücher, Uhr, Blitze (ohne Karte) | Regiebuch „Ein Gewitter über Hooge“ (Datei): Wolkenbruch, Gewitter, Böenwalze, Graupel | Regen bis 22 mm/h, Gewitter bis 4, Wind bis 14 m/s, Hagel bis 0,15 | ≥ 15, ≥ 3, ≥ 12, > 0,05 | ok |
| 1 Szenen, Regiebücher, Uhr, Blitze (ohne Karte) | „Ein Schneesturm“: die Schneedecke wächst (Dächer und Halme bekommen Schnee) | bis 18 cm | > 5 cm | ok |
| 1 Szenen, Regiebücher, Uhr, Blitze (ohne Karte) | Uhr des Bilds: Tropfen und Blitze in wirklicher Zeit, Wolken höchstens 20-fach | ohne Uhr die Szenenzeit (true), mit Uhr 12,5 s, Zug × 20 bei Zeitraffer 300 | ja, 20 | ok |
| 1 Szenen, Regiebücher, Uhr, Blitze (ohne Karte) | Blitze für den Donner (WF31 A): Stufe 4 rund 6 je Minute | 5,9 je Minute (100 min) | 4,5 … 7,5 | ok |
| 2 Bilder (Hooge, 1280 × 720) | WF33 A: Schnee auf den Dächern (15 cm Decke, Bildpunkte der Häuser) | 37490 Bildpunkte, davon 42 % um mehr als 0,08 heller (die Dächer); Leuchte 0,355 gegen ohne Decke 0,292 (× 1,21) | > 2000, > 15 %, × > 1,1 | ok |
| 2 Bilder (Hooge, 1280 × 720) | WF33 A: Schnee auf Halmen und Gehölzen (Bildpunkte des Bewuchses) | 51930 Bildpunkte, Leuchte 0,307 gegen ohne Decke 0,146 (× 2,10) | > 2000, × > 1,2 | ok |
| 2 Bilder (Hooge, 1280 × 720) | WF33 A: Ringe des Regens auf dem Wasser (12 mm/h, ohne Tropfen in der Luft; Westspitze bei Hochwasser, unteres Drittel) | 3,0 % der Bildpunkte geändert (> 0,01), mittlerer Abstand 0,0025 | > 1 %, > 0,001 | ok |
| 2 Bilder (Hooge, 1280 × 720) | WF30 A, Archiv-Szene „Sturmflut, 25.10.2026“: die Regie folgt dem Wind des Archivs | Lage Sturm, Regie 13,7 m/s, Archiv 13,7 m/s | ± 0,5 m/s | ok |
| 2 Bilder (Hooge, 1280 × 720) | WF30 A, Wind der Regie: das Bild (Wasser, Bewuchs, Ton) folgt der Regie | Bild 7,00 m/s bei Regie 7 m/s, Archiv 13,7 m/s | ± 0,3 m/s | ok |
| 2 Bilder (Hooge, 1280 × 720) | WF29 A: „Gewitter über Hooge“ öffnet mit seinem Regiebuch und dem Wind der Regie | Ein Gewitter über Hooge | ja | ok |
| 2 Bilder (Hooge, 1280 × 720) | W5a: keine Schraffur im Himmel des Gewitters (oberes Siebtel: mittlere Abweichung vom Mittel der 3 × 3 Nachbarn) | 0,0016 (Lauf W4d: 0,0375; am Horizont 0,0007) | < 0,010 | ok |
| 2 Bilder (Hooge, 1280 × 720) | Bilder | W4_Schneesturm_Hanswarft, W4_Hanswarft_ohne_Decke, W4_Regenringe, W4_Wasser_trocken, W4_Gewitter_Westspitze |  | – |
| 3 Bildrate 1920 × 1080, Stufe hoch (≥ 30 Bilder/s) | Bildrate ohne Wetter | Karte 12,85 ms (78 Bilder/s), Wand 15,12 ms |  | – |
| 3 Bildrate 1920 × 1080, Stufe hoch (≥ 30 Bilder/s) | Bildrate Schneesturm mit Decke 15 cm an der Hanswarft | Karte 15,07 ms (66 Bilder/s), Wand 17,67 ms, ohne Wetter 12,85 ms | ≥ 30 Bilder/s | ok |
| 3 Bildrate 1920 × 1080, Stufe hoch (≥ 30 Bilder/s) | Bildrate Gewitter mit Regen 25 mm/h an der Hanswarft | Karte 15,81 ms (63 Bilder/s), Wand 18,54 ms, ohne Wetter 12,85 ms | ≥ 30 Bilder/s | ok |
| 4 Vorlauf des Wetters, kein Live in einer Aufnahme (W5a) | W5a: nach einem Sprung der Zeit läuft das Wetter vom Beginn der Szene vor (Vorschau, Film) | Schneedecke zu Beginn 0,0 cm, nach dem Sprung auf 15:20 UTC 3,0 cm, Schritt für Schritt 3,0 cm | 0, > 1 cm, gleich ± 2 mm | ok |
| 4 Vorlauf des Wetters, kein Live in einer Aufnahme (W5a) | W6a: auch in der App rechnet das Wetter nach einem Sprung nach, sobald die Zeit ruht | Schneedecke gleich nach dem Sprung 0,0 cm, 450 ms später 3,0 cm (Schritt für Schritt 3,0 cm); Vorlauf 0,5 ms | gleich ± 2 mm, < 100 ms | ok |
| 4 Vorlauf des Wetters, kein Live in einer Aufnahme (W5a) | W5a: kein Live-Wetter in einer Aufnahme (ein Film ist aus dem Archiv) | ohne Wetter | ohne Wetter | ok |

## Befund

- 4 Vorlauf des Wetters, kein Live in einer Aufnahme (W5a): Laufzeit 181,0 s

Alles in Ordnung.
