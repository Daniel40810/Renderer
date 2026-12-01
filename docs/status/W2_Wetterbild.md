# W2 – das Wetter im Bild (render.wetter 0.1)

Attest für `com.dan.render.wetter (W2: Wetter im Bild)`, Version 0.1. Stand 01.12.2026 12:08, OpenJDK 64-Bit Server VM 21.0.11, 16 Kerne.

38 Prüfsteine, 0 Verstöße. Die Grenzwerte standen vor der Messung fest; [G] heißt gesetzt.

| Teil | Größe | Wert | Grenze | Urteil |
|---|---|---|---|---|
| 1 Ohne Karte | Wolkenkarte: Anteil über 1 − b gegen b (vier Kanäle, b 0,2 0,5 0,8) | 7,63e-07 | ≤ 0,00200 | ok |
| 1 Ohne Karte | Wolkenkarte: dieselbe Saat, dieselbe Karte | gleich | gleich | ok |
| 1 Ohne Karte | Wolkenkarte kachelbar (Kanal r: Sprung über den Rand gegen Sprung innen) | 0,012 zu 0,011 | Rand < 2,5 · innen | ok |
| 1 Ohne Karte | Blitze, Stärke 1: je Stunde | 31 | 30 ± 25 % | ok |
| 1 Ohne Karte | Blitze, Stärke 2: je Stunde | 89 | 90 ± 25 % | ok |
| 1 Ohne Karte | Blitze, Stärke 3: je Stunde | 177 | 180 ± 25 % | ok |
| 1 Ohne Karte | Blitze, Stärke 4: je Stunde | 349 | 360 ± 25 % | ok |
| 1 Ohne Karte | Blitz zur Erde: zur selben Zeit derselbe | bei 5,03 s, 6,6 km | derselbe | ok |
| 1 Ohne Karte | Bahn des Blitzes: von der Basis (900 m) zum Boden | 224 Strecken, 0 … 900 m | > 100, 0 … 900 m | ok |
| 1 Ohne Karte | Licht des Blitzes: hell beim Schlag, nach 1 s aus | 1,9e+08 cd, 8,2e+04 cd | > 0,9 Spitze, < 1 % | ok |
| 1 Ohne Karte | Klar: wenig Wolken, trocken | Wetter an: Bedeckung 0,31 (Art 0, 625–1825 m), hoch 0,05, Regen 0,0 mm/h, Schnee 0,0 cm/h, Hagel 0,00, Wind 5,0 m/s, Sicht 30,00 km, Nebel 0,00, Nässe 0,00, Schneedecke 0,0 cm, Gewitter 0 | Bedeckung < 0,5 | ok |
| 1 Ohne Karte | Front: Nimbostratus, Regen, keine Sonne | Wetter an: Bedeckung 1,00 (Art 3, 300–2800 m), hoch 0,20, Regen 4,0 mm/h, Schnee 0,0 cm/h, Hagel 0,00, Wind 13,0 m/s, Sicht 8,00 km, Nebel 0,00, Nässe 0,98, Schneedecke 0,0 cm, Gewitter 0; T̄ 0,000, T_d 0,14 | bedeckt, Art 3, Regen > 1 mm/h | ok |
| 1 Ohne Karte | Gewitter: Cumulonimbus, Blitze, Schauer in der Ferne | Wetter an: Bedeckung 0,88 (Art 4, 500–6500 m), hoch 0,02, Regen 14,0 mm/h, Schnee 0,0 cm/h, Hagel 0,00, Wind 18,0 m/s, Sicht 4,00 km, Nebel 0,00, Nässe 0,99, Schneedecke 0,0 cm, Gewitter 3; Schauer 1,00 | Art 4, Gewitter ≥ 2 | ok |
| 1 Ohne Karte | Seenebel: Sicht unter 300 m, Nebel über die Luft hinaus | Sicht 0,13 km (Luft 14 km, Nebel 0,90), β 0,0307 /m | < 0,3 km, β > 0,01 | ok |
| 1 Ohne Karte | Schneesturm: Schneefall, Sturm, Frost, Sicht unter 1 km | Wetter an: Bedeckung 1,00 (Art 3, 300–2800 m), hoch 0,00, Regen 0,0 mm/h, Schnee 3,0 cm/h, Hagel 0,00, Wind 19,0 m/s, Sicht 0,50 km, Nebel 0,00, Nässe 0,00, Schneedecke 0,0 cm, Gewitter 0; -4,4 °C | Schnee ≥ 2,5 cm/h, Wind > 12 m/s | ok |
| 1 Ohne Karte | Hagelschauer: Hagel | Wetter an: Bedeckung 0,81 (Art 4, 500–6500 m), hoch 0,10, Regen 10,0 mm/h, Schnee 0,0 cm/h, Hagel 0,80, Wind 12,0 m/s, Sicht 3,00 km, Nebel 0,00, Nässe 0,98, Schneedecke 0,0 cm, Gewitter 2 | > 0,3 | ok |
| 1 Ohne Karte | Wind aus 270° (10 m/s): weht nach Ost | Ost 10,00, Nord 0,00 m/s | Ost 10, Nord 0 | ok |
| 1 Ohne Karte | Schneedecke: wächst im Schneesturm, schmilzt bei 5 °C | nach dem Szenario „Ein Schneesturm“ (16 h) 18,4 cm, nach 12 h Tau 9,2 cm | > 5 cm, dann 5 cm weniger | ok |
| 1 Ohne Karte | Ablage der Werte (wetter.glsl: an, Zeit mod 600, Augenhöhe; Schneedecke; Blitz; Dichte, Kachel) | wie der Aufbau | wie der Aufbau | ok |
| 1 Ohne Karte | Ohne Wetter: alles 0, Sonne 1, Himmel klar | neutral | neutral | ok |
| 1 Ohne Karte | Teilchen im Landregen: Tropfen und Spritzer, Stufe niedrig gut ein Drittel | hoch 13000 + 10000 Tropfen, 1500 Spritzer; niedrig 4550 + 3500 | > 5 000 nah | ok |
| 1 Ohne Karte | Teilchen im Hagelschauer: Körner | 2800 Körner, 18811 Tropfen | > 400 | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Wetter aus: bitgleich mit dem Bild ohne Wetter | bitgleich | bitgleich | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Klar | fest: klar, kein Niederschlag, Wind 5 m/s aus 260°, Sicht 30 km, 14,7 °C; Teilchen 0/0 Regen, 0/0 Schnee, 0 Hagel, 0 Spritzer; Wolken 640 × 360 |  | – |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Haufenwolken | fest: klar, kein Niederschlag, Wind 5 m/s aus 260°, Sicht 30 km, 14,7 °C; Teilchen 0/0 Regen, 0/0 Schnee, 0 Hagel, 0 Spritzer; Wolken 640 × 360 |  | – |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Landregen | fest: Front, Regen, Wind 13 m/s aus 225°, Sicht 8 km, 12,6 °C; Teilchen 13000/10000 Regen, 0/0 Schnee, 0 Hagel, 1500 Spritzer; Wolken 640 × 360 |  | – |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Gewitter | fest: Gewitter, Schauer, Wind 18 m/s aus 265°, Sicht 4 km, 10,8 °C; Teilchen 21708/16966 Regen, 0/0 Schnee, 0 Hagel, 2544 Spritzer; Wolken 640 × 360 |  | – |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Seenebel | fest: Seenebel, kein Niederschlag, Wind 3 m/s aus 200°, Sicht 127 m, 13,9 °C; Teilchen 0/0 Regen, 0/0 Schnee, 0 Hagel, 0 Spritzer; Wolken 640 × 360 |  | – |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Schneesturm | fest: Schneesturm, Schnee, Wind 19 m/s aus 50°, Sicht 500 m, -4,4 °C, Schnee 12 cm; Teilchen 0/0 Regen, 9428/8062 Schnee, 0 Hagel, 0 Spritzer; Wolken 640 × 360 |  | – |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Hagelschauer | fest: Hagelschauer, Hagel, Wind 12 m/s aus 280°, Sicht 3 km, 8,9 °C; Teilchen 18811/14649 Regen, 0/0 Schnee, 2800 Hagel, 2197 Spritzer; Wolken 640 × 360 |  | – |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Landregen: der Himmel grau (Sättigung oben) | 0,022 gegen klar 0,150 | < 0,6 · klar | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Landregen: der Boden dunkler (keine Sonne) | Leuchte 0,158 gegen klar 0,248 | < 0,85 · klar | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Seenebel: der Kontrast fällt | 0,088 gegen klar 0,270 | < 0,5 · klar | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Haufenwolken: anders als klar | anders | anders | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Schneedecke 12 cm: der Boden heller (Hanswarft von der Fenne) | Leuchte 0,589 gegen ohne 0,155 | > 1,3 · ohne | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Landregen: Teilchen im Bild (Hanswarft) | 24500 Teilchen, 0,56 % der Bildpunkte um mehr als 0,01 anders, mittlere Änderung 0,0002 | > 0,3 % | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Schneesturm: Teilchen im Bild (Hanswarft) | 17490 Teilchen, 0,30 % der Bildpunkte um mehr als 0,01 anders, mittlere Änderung 0,0001 | > 0,3 % | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Hagelschauer: Teilchen im Bild (Hanswarft) | 38457 Teilchen, 4,52 % der Bildpunkte um mehr als 0,01 anders, mittlere Änderung 0,0042 | > 0,3 % | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Blitz zur Erde: Bahn im Bild, hell beim Schlag | 224 Strecken, 5,3 km, 63 helle Bildpunkte gegen 0 eine Sekunde später | > 100 Strecken, > 50 helle mehr | ok |
| 2 Bilder (Szenario ruhig, 2026-10-30T11:00:00Z) | Bilder | docs/status/W2_*.png |  | – |
| 3 Bildrate 1920 × 1080, Stufe hoch (WF21 A: ≥ 30 Bilder/s) | Bildrate ohne Wetter | Karte 12,48 ms (80 Bilder/s), Wand 14,65 ms |  | – |
| 3 Bildrate 1920 × 1080, Stufe hoch (WF21 A: ≥ 30 Bilder/s) | Bildrate Haufenwolken | Karte 14,87 ms (67 Bilder/s, Wetter 2,45 ms: Himmel, bedeckt 0,55 ms; Wetter 1,45 ms; Wetter, Werte 0,00 ms; Wetter, Wolken 0,45 ms;), Wand 17,32 ms, ohne Wetter 12,48 ms | ≥ 30 Bilder/s | ok |
| 3 Bildrate 1920 × 1080, Stufe hoch (WF21 A: ≥ 30 Bilder/s) | Bildrate Landregen | Karte 14,83 ms (67 Bilder/s, Wetter 2,08 ms: Himmel, bedeckt 0,54 ms; Niederschlag 0,13 ms; Niederschlag, Kopf 0,00 ms; Wetter 1,03 ms; Wetter, Werte 0,00 ms; Wetter, Wolken 0,38 ms;), Wand 17,25 ms, ohne Wetter 12,48 ms | ≥ 30 Bilder/s | ok |
| 3 Bildrate 1920 × 1080, Stufe hoch (WF21 A: ≥ 30 Bilder/s) | Bildrate Gewitter | Karte 15,80 ms (63 Bilder/s, Wetter 2,95 ms: Himmel, bedeckt 0,55 ms; Niederschlag 0,24 ms; Niederschlag, Kopf 0,00 ms; Wetter 1,75 ms; Wetter, Werte 0,00 ms; Wetter, Wolken 0,41 ms;), Wand 17,98 ms, ohne Wetter 12,48 ms | ≥ 30 Bilder/s | ok |
| 3 Bildrate 1920 × 1080, Stufe hoch (WF21 A: ≥ 30 Bilder/s) | Bildrate Seenebel | Karte 14,91 ms (67 Bilder/s, Wetter 2,33 ms: Himmel, bedeckt 0,56 ms; Wetter 1,13 ms; Wetter, Werte 0,00 ms; Wetter, Wolken 0,64 ms;), Wand 17,29 ms, ohne Wetter 12,48 ms | ≥ 30 Bilder/s | ok |
| 3 Bildrate 1920 × 1080, Stufe hoch (WF21 A: ≥ 30 Bilder/s) | Bildrate Schneesturm | Karte 14,97 ms (67 Bilder/s, Wetter 2,05 ms: Himmel, bedeckt 0,53 ms; Niederschlag 0,11 ms; Niederschlag, Kopf 0,00 ms; Wetter 1,08 ms; Wetter, Werte 0,00 ms; Wetter, Wolken 0,33 ms;), Wand 17,40 ms, ohne Wetter 12,48 ms | ≥ 30 Bilder/s | ok |
| 3 Bildrate 1920 × 1080, Stufe hoch (WF21 A: ≥ 30 Bilder/s) | Bildrate Hagelschauer | Karte 15,58 ms (64 Bilder/s, Wetter 2,96 ms: Himmel, bedeckt 0,56 ms; Niederschlag 0,21 ms; Niederschlag, Kopf 0,00 ms; Wetter 1,77 ms; Wetter, Werte 0,00 ms; Wetter, Wolken 0,41 ms;), Wand 18,11 ms, ohne Wetter 12,48 ms | ≥ 30 Bilder/s | ok |

## Befund

- 3 Bildrate 1920 × 1080, Stufe hoch (WF21 A: ≥ 30 Bilder/s): Laufzeit 63,9 s

Alles in Ordnung.
