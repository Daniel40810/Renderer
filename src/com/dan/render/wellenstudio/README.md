# com.dan.render.wellenstudio – Bild des Wellenstudios

**Stand: Wellenstudio WS4a4 (05.12.2026).** Zeichnet Wasser, Brandung, Schaum, Gischt und Strand aus den Feldern des Boussinesq-Lösers (`physics.boussinesq`), für Standbilder und Studio (Werkbuch Wellenstudio 1–6). Die Schicht `render` kennt `physics` nicht: Die Schicht `lauf` (`lauf.Wellenstudio`) setzt beides zusammen.

## Klassen

| Klasse | Aufgabe |
|---|---|
| `Ansicht` | Kamera und Lage je Referenzfoto (`docs/img/Wellen*.png`): Ort, Blick, Bildwinkel, Seegang, Wind, Stunde, Tag. Seit WS4a3 kommt das Licht dazu: Sicht (km), Belichtungskorrektur (Blenden) und Abzug (Sättigung) |
| `Ort` | Ausschnitt: Gitter, Boden (gerader Strand mit zwei Sandbänken), Lage in UTM, Drehung |
| `Einzelwellen` | Einlaufender Seegang seewärts des Gitters, für das Wasser draußen |
| `Studiofeld` | Felder des Bilds aus dem Löser (`ws_feld.comp`); Gedächtnis von Schaum (frisch, alt) und Nässe |
| `Studiobild` | Bildteil: Netz (Clipmap), Wasser, Gelände, Walze, Lippe (`ws_kamm.comp`, `ws_lippe.*`), Gischt als Teilchen |
| `Vergleich` | Referenzfoto über dem Bild (Schieber oder überblendet), nach der Filmkurve |

## Shader

- `ws_gemein.glsl`: gemeinsame Teile (Walze, gefiltertes Rauschen `fbmF`, kurze Wellen `kurzA`).
- `ws_netz.vert`: Netz mit der Hebung der Walze.
- `ws_wasser.frag`: Spiegelung (Fresnel), Glanz (GGX), Licht aus dem Wasser, Schaum und Walze. Seit WS4a3 scheint die ganze steile Front durch (oliv bei trübem Wasser), und Schaum lässt Gegenlicht durch.
- `ws_gelaende.frag`: Sand trocken und nass.
- `ws_gischt.*`: Gischt.
- `ws_lippe.*`: Lippe.

## Licht und Farbe (WS4a2–WS4a4)

Die Farbmessung in `lauf.demo.StudioBilder` vergleicht je Ansicht 2–3 Felder: mittleres sRGB, Lab, ΔE76. Gefunden wurde:

- Filmkurve und Dunst nehmen keine Farbe.
- Der Himmel dicht über der Kimm ist physikalisch fast weiß; die Fotos sind bearbeitet.
- Die Belichtung misst auf Wasser und Gelände. Ist das Wasser im Studio dunkler als im Foto, gleicht das die Korrektur je Ansicht aus.

Sichtweiten außer 30 und 80 km rechnen ihre Streutafeln beim ersten Mal rund 13 min und liegen dann in `~/.hallighooge/luft`.
