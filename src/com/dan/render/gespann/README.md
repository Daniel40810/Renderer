# com.dan.render.gespann – Pferde und Wagen im Bild

**Stand: K1 (28.11.2026), Version 0.1** (HalligHooge Werkbuch 179). Bildmodul der Schicht `render`.
`Gespannbild` zeichnet Netze mit Knochen (Pferde, später Wagen und Kutscher) im selben Licht wie Häuser, Gehölze und
Schwimmer, mit deren Schatten, und zeichnet sich selbst in die Karte des Schattens von `render.bau`. Mähne und Schweif
wehen im Wind.

## Schicht

```
com.dan.render.gespann        core + core.gpu + LWJGL      Gespannbild (Bildteil), Shader
```

Das Package kennt keine Physik. Die Netze kommen als Zahlen (`physics.gespann.Gespannbau`), die Figuren je Bild ebenso
(`Gespannbild.figuren`): Teil, Lage des Körpers (16 double), Haltung (je Knochen 12 double, `Skelett.abbildungen`), Farben.

## Ablage

| Puffer | Inhalt |
|---|---|
| Scheitel | je Scheitel 16 float: Lage in Ruhe + Material; Normale + Haar; vier Knochen; vier Gewichte |
| Material | je Material 8 float: Albedo, Art; Glanz und drei Werte je Art (Fell: Huf, Behang, Maul) |
| Knochen | je Knochen jeder Figur eine mat4 von der Ruhe in den Raum relativ zum Auge (x Ost, y oben, z Süd), je Bild auf dem Prozessor in double aus Lage mal Haltung |
| Figuren | je Figur 4 vec4: erster Knochen, Teil, Wehen, Startwert; Fell und Schimmel; Haar und Behang |

## Shader

| Teil | Aufgabe |
|---|---|
| `gespann.glsl` | Bindungen, Haut (Σ w M p, wie `Skelett.haut`), Wehen im Wind, Erdkrümmung |
| `gespann.vert/.frag` | Bild: Fell (Ton, Rotschimmel, Behang, Huf, Maul), Haar (je Strang), Leder, Metall, Lack, Glas; Licht wie die Häuser |
| `schatten.vert/.frag` | Figuren in die Karten des Schattens |
| `licht.comp`, `kugel.glsl` | Himmel und Boden als 9 Glieder nach Kugelflächenfunktionen (Kopie aus render.schwimmer) |
| `probe.comp` | Lage aller Scheitel einer Figur wie im Bild, für die Prüfung gegen Java |

## Prüfung

`lauf.demo.GespannBildCheck` (Attest `docs/status/K1_Bild.md`): Lage im Bild gleich Java (± 1 mm), Bilder zur
Sichtprüfung `docs/status/K1_*.png`.
