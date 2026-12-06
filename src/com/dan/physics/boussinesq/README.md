# com.dan.physics.boussinesq – Brandung im Löser

**Stand: Wellenstudio WS3q (05.12.2026).** Eigener Löser der erweiterten Boussinesq-Gleichungen für das Wellenstudio (Werkbuch Wellenstudio 1–6). Er ist nach den veröffentlichten Gleichungen umgesetzt; Code von Celeris ist nicht übernommen.

## Gleichungen und Verfahren

- Erweiterte Boussinesq-Gleichungen nach Madsen und Sørensen (1992), B = 1/15, in der Form von Celeris (Tavakkol und Lynett 2017): U_t + F(U)_x + G(U)_y + S = 0 mit U = (w, P, Q).
- Hyperbolischer Teil mit finiten Volumen: seit WSF60 gemischte Rekonstruktion – wo die Dispersion gilt, MUSCL 4. Ordnung nach Yamamoto und Daiguji (κ = 1/3) ohne Begrenzer aus fünf Zellen, sonst minmod (θ = 1,3); `-Dboussinesq.rek=alt` überall θ = 1,3 (Werkbuch Wellenstudio 21). Hydrostatische Rekonstruktion nach Audusse u. a. (2004), Fluss nach Kurganov und Petrova.
- Dispersion: U → P tridiagonal je Zeile und Spalte, die übrigen Glieder explizit, Kreuzglieder verzögert.
- Zeitschritt: Adams-Bashforth 3. Ordnung.
- Brechen nach Kennedy u. a. (2000), mit Schwellen je Gitterweite. In den ersten 2 m der Erzeugungszone bricht nichts.
- Rand: Erzeugungszone im Westen. Sie relaxiert mit cos²-Rampe auf ein JONSWAP-Spektrum mit cos^2s-Spreizung (`Wellenfeld`). Seit WS3m relaxiert sie nur den schwingenden Teil (`mittelfrei`, gleitendes Mittel 30 s je Zelle). In y gilt der Rand periodisch oder als Wand mit Schwamm.

## Grenze der Dispersion (seit WS3o/WS3p, Befund B22)

`dispTiefe` begrenzt die Tiefe in allen Dispersionsgliedern; darüber gilt das Gelände als flach. Mit 0,5-m-Gitter und bis 7 m Tiefe wuchs am Ende der Zone eine Gitterschwingung bis |w| ≈ 10²⁰ m. Betroffen waren Wellen 2 ab 40 s und Wellen 1 ab 150 s. Mit 2,5 m (5 dx) halten beide 300 s, mit 3 m nicht. Ein Shapiro-Filter 4. Ordnung (`filterAlle`) half nicht.

Das Studio setzt `dispTiefe = 5 dx`. Die Wellenzahlen der Erzeugungszone rechnet `Wellenfeld.jonswap(…, dispTiefe)` in derselben Dispersion: ω² = g k² (d + B d_e³ k²) / (1 + (B + 1/3) k² d_e²) mit d_e = min(d, dispTiefe). Der Preis: Über d_e laufen kurze Wellen zu schnell. Tp 7 in 7 m ist 9 % zu schnell, Tp 5 20 %. Unter d_e, also in der Brandung, ist die Dispersion genau.

## Klassen

| Klasse | Aufgabe |
|---|---|
| `Referenz` | Der Löser auf dem Prozessor (double), Referenz für die Kernels und für Prüfungen |
| `Wellenfeld` | Einlaufender Seegang: JONSWAP mit Richtungsverteilung, Wellenzahlen in der Dispersion des Modells, Ziel der Zone |
| `gpu.Loeser` | Derselbe Löser auf der Karte (Vulkan), Kernels `bq_*.comp`, Felder im Puffer `zustand` (`F_*` wie in `bq_gemein.glsl`). Seit WH1 (Werkbuch Wellenstudio 12) für echtes Gelände: `anfangVerbunden()` füllt nur Senken, die mit dem seeseitigen Rand verbunden sind; `wasserstandHeben(s)` hebt oder senkt das Wasser in nassen Zellen mit (Tide), füllt trockene Zellen unter dem Spiegel neben nassen, Wellen und Flüsse bleiben. Seit WH4 (Werkbuch Wellenstudio 13) `anfangWellen()`: der Seegang von `feld` von Anfang an im ganzen Gitter (lineare Theorie: w, P, Q, U, V wie das Ziel der Zone; Hs je Zelle höchstens die halbe Tiefe), damit ein Fenster nicht erst eine bis zwei Minuten volllaufen muss |
| `gpu/bq_filter.comp` | Shapiro-Filter 4. Ordnung (Werkzeug der Suche B22, Vorgabe aus) |
| `demo.ReferenzPruefung` | Prüfungen der Referenz: Ruhe über unebenem Boden, Auflauf gegen Synolakis, Brechen am Hang |

Prüfungen auf der Karte stehen in `lauf.demo.BoussinesqPruefung` (Karte gegen Referenz) und `lauf.demo.GrabenSuche` (Langzeit 300 s).
