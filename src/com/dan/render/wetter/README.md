# render.wetter – das Wetter im Bild (seit Wetter W2)

Wetter-Werkbuch 5 (WF18 A: ein Bildmodul in Vulkan, das HalligHooge in W4 ohne zweiten Bau nutzt). Das Modul kennt die
Wetterregie (`com.dan.weather`) nicht: Die Anwendung (`lauf.Wetterlage`) setzt je Bild die `Wetterwerte`, die sich die
drei Bildteile teilen.

| Teil | Wann | Was |
|---|---|---|
| `Wetterbild` („Wetter“) | vorbereiten; zeichnen nach Himmel und Kimmung | legt `Wetter/Werte` und `Wetter/Wolken` ab; `wolken.comp` (halbe Auflösung, Stufe niedrig Viertel), `wetter.comp` (Wolken auf den Himmel, Nebel unter 1 km, ferne Vorhänge unter Schauerzellen, Licht der Blitze auf dem Boden) |
| `Blitzbild` („Blitz“) | nach dem Wetter | Bahn des Blitzes zur Erde, additiv, Tiefe getestet |
| `Niederschlagbild` („Niederschlag“) | nach der Gischt | Tropfen (nah, mittel), Flocken, Hagel mit Sprüngen, Spritzer; ohne Speicher je Teilchen |

Geteilt über `core/gpu/wetter.glsl` (wie `bauschatten.glsl`): Aufbau der Werte, Säule der Wolken, Schatten der Wolken am
Ort (geteilt durch die mittlere Durchlässigkeit, die der Himmel schon in `farbe` trägt), Nässe, Schneedecke. Gelände liest es
(Bindungen 16 und 17); ohne Wetter ist alles neutral.

Der Himmel (render.air) hat dafür vier Regler, die lauf setzt: `wolken` (bedeckte Ansicht nach CIE, `bedeckt.comp`),
`wolkenDiffus` (T_d der Decke), `wolkenSonne` (T̄ für Sonne und Mond in `farbe`), `wolkenStreu` (Luftperspektive unter der
Decke). Mit 0, 1, 1, 1 ist der Himmel bitgleich wie vorher. Die klare Ansicht liegt zusätzlich unter `Himmel/AnsichtKlar`.

Prüfung: `lauf.demo.WetterBildCheck` (ohne Karte, Bilder `docs/status/W2_*.png`, Bildrate 1920 × 1080). Bühne zum Ansehen:
`lauf.demo.WetterBuehne` (Live-Wetter über Hooge, Szenarien, Lagen).

[G] heißt gesetzt (nicht gemessen): Dicke und Dichte der Wolkenarten, Zahl der Teilchen, Blitzraten, Leuchtdichten, Schmelzrate.

**Seit WS4e (Werkbuch Wellenstudio 24, WSF65 B): Mittel der Wolken über die Bilder.** Ursache der Sprenkel im Tele: Das Feine der
Karte (Kanal b, Wellenlängen 18 … 147 m) wird längs des Strahls in Schritten von 150 … 470 m abgetastet, der Zufall des Anfangs
je Bildpunkt machte daraus je Bildpunkt einen Zufallswert (Nachbildung im Prozessor: Rauschen je Bildpunkt 0,41, mit 256
Schritten 0,12, ohne Feines 0,04). Jetzt rückt der Anfang je Bild um den goldenen Schnitt weiter, `wolken.comp` mischt mit dem
Mittel bis zum vorigen Bild (zwei Bilder im Wechsel, nach der Richtung im vorigen Bild; dessen Achsen und Vorbelichtung kopiert
`Wetterbild` je Bild aus den Himmelswerten). Gleich gewichtet bis `mittelBilder` (Vorgabe 10, Messwerkzeug 32), danach gleitend.
Neu beginnt es bei anderer Größe, anderem Bildziel, Sprung des Auges über 30 m, anderen Wolken, Sprung im Zug über 100 m und
während eines Blitzes. `mitteln = false`: wie bisher. Prüfung: `lauf.demo.WolkenFernglas` (Bühne der Anwendung, Fernglas).

