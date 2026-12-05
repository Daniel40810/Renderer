# com.dan.render.wellenstudio – Bild des Wellenstudios

**Stand: Wellenstudio WS4d (05.12.2026).** Zeichnet Wasser, Brandung, Schaum, Gischt und Strand aus den Feldern des Boussinesq-Lösers (`physics.boussinesq`), für Standbilder und Studio (Werkbuch Wellenstudio 1–6). Die Schicht `render` kennt `physics` nicht: Die Schicht `lauf` (`lauf.Wellenstudio`) setzt beides zusammen.

## Klassen

| Klasse | Aufgabe |
|---|---|
| `Ansicht` | Kamera und Lage je Referenzfoto (`docs/img/Wellen*.png`): Ort, Blick, Bildwinkel, Seegang, Wind, Stunde, Tag. Seit WS4a3 kommt das Licht dazu: Sicht (km), Belichtungskorrektur (Blenden) und Abzug (Sättigung). Seit WS5a der Wasserstand (Wellen 2 Sturmflut +1,5 m), die Kamera steht an der Uferlinie bei diesem Stand. Seit WS5c ihr Ort (gerade oder steil) |
| `Ort` | Ausschnitt: Gitter, Boden, Lage in UTM, Drehung. `gerade`: Strand mit zwei Sandbänken (breite Brandung). `steil` (seit WS5c): ohne Bänke, Vorstrand 1 : 10, Shorebreak dicht am Ufer. `uferBei`: Uferlinie bei einem Wasserstand |
| `Einzelwellen` | Einlaufender Seegang seewärts des Gitters, für das Wasser draußen |
| `Studiofeld` | Felder des Bilds aus dem Löser (`ws_feld.comp`); Gedächtnis von Schaum (frisch, alt) und Nässe. Seit WS5a `schaum()` zum Messen; seit WS5b hält alter Schaum bei Wind länger (`Wellenstudio` setzt `tauAlt`) |
| `Studiobild` | Bildteil: Netz (Clipmap), Wasser, Gelände, Walze, Lippe (`ws_kamm.comp`, `ws_lippe.*`), Gischt als Teilchen |
| `Vergleich` | Referenzfoto über dem Bild (Schieber oder überblendet), nach der Filmkurve |

## Shader

- `ws_gemein.glsl`: gemeinsame Teile (Walze, gefiltertes Rauschen `fbmF`, kurze Wellen `kurzA`).
- `ws_netz.vert`: Netz mit der Hebung der Walze.
- `ws_wasser.frag`: Spiegelung (Fresnel), Glanz (GGX), Licht aus dem Wasser, Schaum und Walze. Seit WS4d ist die Spiegelung ein Mittel über fünf Neigungen der Facetten längs des Blicks (Gauß-Hermite, gewichtet nach der sichtbaren Fläche), nicht mehr eine gekippte Normale. Seit WS4a3 scheint die ganze steile Front durch (oliv bei trübem Wasser), und Schaum lässt Gegenlicht durch. Seit WS5b deckt viel alter Schaum die Fläche als löchriger Teppich.
- `ws_gelaende.frag`: Sand trocken und nass.
- `ws_gischt.*`: Gischt. Tropfen seit WS4c2 2–8 mm (vorher 4–16 mm, im Tele von Wellen 4 runde Scheiben).
- `ws_lippe.*`: Lippe. Seit WS4d läuft sie an den Enden des Kamms auf null aus.
- `ws_feld.comp`: Felder des Bilds. Die Walze einer brechenden Welle liegt auf der Front ab `Ort.walzeAb` bis `walzeVoll` (flach 0,45–0,7, steil seit WS4d 0,8–0,95).

## Licht und Farbe (WS4a2–WS4a4)

Die Farbmessung in `lauf.demo.StudioBilder` vergleicht je Ansicht 2–3 Felder: mittleres sRGB, Lab, ΔE76. Gefunden wurde:

- Filmkurve und Dunst nehmen keine Farbe.
- Der Himmel dicht über der Kimm ist physikalisch fast weiß; die Fotos sind bearbeitet.
- Die Belichtung misst auf Wasser und Gelände. Ist das Wasser im Studio dunkler als im Foto, gleicht das die Korrektur je Ansicht aus.

Sichtweiten außer 30 und 80 km rechnen ihre Streutafeln beim ersten Mal rund 13 min und liegen dann in `~/.hallighooge/luft`.

## Abendlicht (WS4c, Werkbuch Wellenstudio 9)

- Der Dunst der Luft (`core.szene.Atmosphere`) ist grau: Eine andere Sicht ändert die Farbe des Himmels nicht, nur seine Helligkeit (Einfachstreuung spektral, 80 bis 7 km). Die Farbe gibt die Höhe der Sonne.
- Wellen 5: Mit der Sonne bei 1° war die Farbe des Himmels in der Szene richtig (R/G 3,42, das Foto braucht 3,47), aber 1,3 Blenden zu hell; gelb wurde er erst in der Schulter der Kurve. Eine Glitzerbahn gab es nicht, durch den Dunst kamen rund 40 lx an. Im Foto steht die Sonne über dem Bildrand; mit 4,5° läuft die Bahn bis vor die Kamera, der Himmel wird golden (R/G 1,9).
- Seit WS4d: Spiegelung als Mittel über die Facetten (B33); Weißabgleich je Ansicht (`Ansicht.wbRot`, `wbBlau`, im Rahmen vor der Kurve) für die Farbe, die Kamera oder Bearbeitung dem Foto geben.

## Messen und Versuche (`lauf.demo.StudioBilder`)

| Eigenschaft | Wirkung |
|---|---|
| `studio.ohne` | dasselbe Bild ohne eine Schicht: `gischt`, `gelaende`, `kurz`, `schaum`, `kurve`, `dunst` (80 km), `fotograf`, `abzug` |
| `studio.profil` | Profil quer zum Strand (CSV) |
| `studio.moment` | Augenblick mit hohem, steilem Kamm vor der Kamera (WS5g) |
| `studio.brechen` | Augenblick, in dem die Welle im Blickfeld bricht (WS4c1); `studio.brechen.max`, `studio.brechen.kamm` |
| `studio.licht` | Licht messen (WS4c1, `AbendlichtMessung`): Kette Szene → Belichtung → Kurve → Abzug je Feld, rückwärts die Szene fürs Foto; HDR-Bild und Himmelsbogen zur Sonne als Rohdaten nach `studio.roh` (nicht ins Repository) |
| `studio.stunde`, `studio.wind`, `studio.drehen` | Versuch ohne neue Ansicht: Stunde, Wind, Blick gedreht (Grad) |
