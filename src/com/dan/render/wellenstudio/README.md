# com.dan.render.wellenstudio – Bild des Wellenstudios

**Stand: Wellenstudio WSF26c (06.12.2026).** Zeichnet Wasser, Brandung, Schaum, Gischt und Strand aus den Feldern des Boussinesq-Lösers (`physics.boussinesq`), für Standbilder und seit WH1 eingebettet im Bild einer Anwendung (Werkbuch Wellenstudio 1–12; das eigene Programm des Studios gibt es seit WH3 nicht mehr, `lauf.Studiofenster`). Die Schicht `render` kennt `physics` nicht: Die Schicht `lauf` (`lauf.Wellenstudio`) setzt beides zusammen.

## Klassen

| Klasse | Aufgabe |
|---|---|
| `Ansicht` | Kamera und Lage je Referenzfoto (`docs/img/Wellen*.png`): Ort, Blick, Bildwinkel, Seegang, Wind, Stunde, Tag. Seit WS4a3 kommt das Licht dazu: Sicht (km), Belichtungskorrektur (Blenden) und Abzug (Sättigung). Seit WS5a der Wasserstand (Wellen 2 Sturmflut +1,5 m), die Kamera steht an der Uferlinie bei diesem Stand. Seit WS5c ihr Ort (gerade oder steil) |
| `Ort` | Ausschnitt: Gitter, Boden, Lage in UTM, Drehung. `gerade`: Strand mit zwei Sandbänken (breite Brandung). `steil` (seit WS5c): ohne Bänke, Vorstrand 1 : 10, Shorebreak dicht am Ufer. `uferBei`: Uferlinie bei einem Wasserstand |
| `Einzelwellen` | Einlaufender Seegang seewärts des Gitters, für das Wasser draußen |
| `Studiofeld` | Felder des Bilds aus dem Löser (`ws_feld.comp`); Gedächtnis von Schaum (frisch, alt) und Nässe. Seit WS5a `schaum()` zum Messen; seit WS5b hält alter Schaum bei Wind länger (`Wellenstudio` setzt `tauAlt`) |
| `Studiobild` | Bildteil: Netz (Clipmap), Wasser, Gelände, Walze, Lippe (`ws_lippe.*`), Gischt als Teilchen. Seit WSF26 bekommt es das `Studiofeld` (Felder, Kämme, Form der Lippe) |
| `Lippenform` | Seit WSF26: Form der Lippe aus `core.szene.Brecherform` (Sturzbrecher `plunging`, Schwallbrecher `spilling`) im Fortschritt p als Tafel für die Karte: Haut (40 Punkte), Absenkung der Front zur Wand der Röhre (32 Werte), Spitze; Fallzeit `tFall` = √(2 H / g); `pruefung()` für Prüfstein L-1 |
| `Vergleich` | Referenzfoto über dem Bild (Schieber oder überblendet), nach der Filmkurve |

Seit WH1 (Werkbuch Wellenstudio 12):

- `Ort.ausHoehe(name, Hoehe, ost, nord, azimut, nx, ny, dx, wasserstand, uferAnteil)`: Ausschnitt aus einer beliebigen Höhe (etwa dem Gelände einer Anwendung); `welt(ξ, ζ)`, `tiefeMax(s)`.
- `Studiobild.eingebettet`: nur im Gitter zeichnen (kein Meer draußen, kein Gelände), am Rand bei W, S und N über `band` (8 m, wie `SW_BAND` des Wassers der Anwendung) je Bildpunkt gestreut ausblenden (`imFenster` in `ws_gemein.glsl`, Kopf `fenster`); `stufen` der Clipmap (eingebettet 7). `zeichnenTeil(a, z, wasser, gischt)`: die Anwendung zeichnet die Gischt erst nach ihrem Wasser.
- `Studiobild.rinf` (seit WH1b): R∞ je Kanal wie das Wasser der Anwendung (`core.szene.Wasseralbedo.saeule`), statt aus `schwebstoff` geschätzt.
- `Studiofeld` (seit WH1b–WH1g): Schaumkronen aus dem Wind, von den Kämmen vorgezogen (`kappe` = Anteil W der Fläche, daraus die Schwelle der Flecken nach `KAPPE_UEBER`; Flecken längs der Kämme, Lebensdauer `tauKappe`; im Gedächtnis `w` = Anteil aus Schaumkronen, daraus alter Schaum nur bis rund 0,2), `zoneRand`: in der Erzeugungszone kein Brechen, keine Lippe, keine Schaumkronen. Push-Konstanten von `ws_feld.comp` seit WH1d 112 Byte. Seit WH4c (Werkbuch Wellenstudio 14, WSF38 A): eine dritte, runde Lage im Rauschen der Flecken (rund zwei Zellen fein), Flanke −0,06 … +0,02 um die Mitte (dichter Kern, weicher Saum; `KAPPE_UEBER` = mittlere Deckung); im Gedächtnis zwei `vec4` je Zelle und Fach (64 Byte), das zweite trägt den Anteil der Schaumkronen am alten Schaum, der mit `tauAltKappe` (2 s) vergeht statt mit `tauAlt` (sonst lange gerade Streifen hinter jeder Schaumkrone); `w` ist ein Anteil, nicht mehr 0 oder 1.
- Seit WH4 (Werkbuch Wellenstudio 13, WSF34 A, WSF35 A): eingebettet zeichnet die Anwendung die Fläche des Lösers mit ihrer Optik (das Bild trägt das Wasser über dem Grund); das Wasser des Studios ist dann eine **Auflage** (`zAuflage`: vormultipliziert gemischt, ohne Tiefe zu schreiben, die Scheitel 3 cm + 1,5 ‰ des Abstands zum Auge hin): die überhängende Lippe als Wasser, Schaum und Walze (das Durchscheinen dünner Kämme nicht: als Licht auf der Fläche der Anwendung gab es ein Gitter heller Linien). Frischer Schaum aus Schaumkronen hebt keine Walze (`walze`: Anteil aus Schaumkronen in `B.z − 1`, wo Wasser steht; sonst schwebten sie als Klumpen). Am Rand blendet sie wie die Fläche der Anwendung aus (`randGewicht`: `band` seeseitig, `bandSeite` an den Seiten, `bandOst` landwärts); das gewürfelte Ausblenden (`imFenster`, WH1) ist weg. Ohne `eingebettet` (Messwerkzeug `StudioBilder`) zeichnet das Studio sein Wasser wie bisher selbst.
- `Studiofeld.swashBild(...)` mit `ws_swash.comp`: das Bild des Fensters im Aufbau des Auflaufs (`physics.swash`, `swash_bild.comp`) – je Zelle das Wasser über dem Grund (seit WH4; WH1–WH1g h = 0, das Wasser der Anwendung zeichnete im Rechteck nicht), Stand relativ zum Ruhewasser, Zeit zuletzt nass aus der Nässe des Gedächtnisses, danach je Zeile der Spülsaum (letzte Zelle von der See her mit Nässe über `nassSaum`).

Seit WSF26 (Werkbuch Wellenstudio 15/16, WSF41–WSF44 A): **die Lippe als gekrümmte Haut.**

- `Studiofeld` rechnet je Schritt nach `ws_feld.comp` die Kämme (`ws_kamm.comp`, zwei Puffer im Wechsel): je Zeile bis zu 4 Kämme junger Brecher, je drei vec4 (`ws_form.glsl`). Jeder Kamm hat ein Alter: Er wird im vorigen Bild dort gesucht, wohin er mit c = √(g (d + H)) gelaufen ist. Fortschritt des Strahls p = (Alter − 0,2 s) / t_f, nach dem Aufschlag reißt die Haut in 0,3 s auf. Stärke = Überschlag (H/Breite, H/d) × Brechertyp × Rand des Fensters (`bandSee`, `bandSeite`, `bandOst` wie die Auflage).
- Brechertyp (`Studiofeld.brecher`, `Ort.brecher`): nach Battjes aus der Iribarren-Zahl am Ufer (`lauf.Studiofenster`; gerader Strand Schwall, steiler Sturz). Sturzbrecher: volle Lippe mit Röhre; Schwallbrecher: nur eine Krause, auf die Breite der Front des Lösers gestreckt; sonst keine.
- `ws_form.glsl`: Kämme und Tafel lesen, `formAbsenken`: unter der Lippe eines Sturzbrechers den Wasserspiegel zur einwertigen Wand der Röhre absenken (nur absenken, nie unter den Boden; Stärke wächst mit p). Das Bild der Anwendung (`ws_swash.comp`) und das Netz des Studios (`ws_netz.vert`, Wasser und Auflage) tun das gleich; die Scheitel rücken am Kamm nicht mehr vor (bis WSF26 die „Lippe“ im Netz, D.xy).
- `ws_lippe.vert`, `ws_lippe.frag`: die Haut aus der Tafel zwischen den Kämmen zweier Zeilen, Normale aus der Form; eine Optik mit dem Wasser der Anwendung (R∞, K), Licht durch die Dicke (Beer–Lambert), nach unten gespiegelt Wasser statt Himmel; weiß nach dem Schaum der Form; Löcher zur Spitze und beim Vergehen.
- `ws_gischt.comp` modus 2: Tropfen längs der Spitze, solange der Strahl fliegt, und ein Spritzer beim Aufschlag.
- Bindungen: Netz, Gelände, Wasser und Auflage haben dazu 7 Kämme und 8 Tafel; die Lippe ebenso; `ws_swash.comp` 2 und 3, `ws_gischt.comp` 3 und 4.
- Seit WSF47–WSF49 (Werkbuch Wellenstudio 16/17): beim Schwallbrecher keine Krause mehr (sie lag unter der breiten Front des Lösers und kostete bis 4,6 ms); Kämme ab 0,15 m Kamm − Tal (`Studiofeld.H_MIN`, wie ws_feld.comp), damit auch kleine Sturzbrecher bis zum Aufschlag verfolgt werden; Fallzeit (± 15 %) und Reichweite (± 20 %) längs des Kamms gestreut (`streuZeit`, `streuReichweite`, Rauschen über ζ, je Brecher neu), die Reichweite steht in b.w; der Rand der Spitze ist ausgefranst.

## Shader

- `ws_gemein.glsl`: gemeinsame Teile (Walze, gefiltertes Rauschen `fbmF`, kurze Wellen `kurzA`).
- `ws_netz.vert`: Netz mit der Hebung der Walze.
- `ws_wasser.frag`: Spiegelung (Fresnel), Glanz (GGX), Licht aus dem Wasser, Schaum und Walze. Seit WS4d ist die Spiegelung ein Mittel über fünf Neigungen der Facetten längs des Blicks (Gauß-Hermite, gewichtet nach der sichtbaren Fläche), nicht mehr eine gekippte Normale. Seit WS4a3 scheint die ganze steile Front durch (oliv bei trübem Wasser), und Schaum lässt Gegenlicht durch. Seit WS5b deckt viel alter Schaum die Fläche als löchriger Teppich.
- `ws_gelaende.frag`: Sand trocken und nass.
- `ws_gischt.*`: Gischt. Tropfen seit WS4c2 2–8 mm (vorher 4–16 mm, im Tele von Wellen 4 runde Scheiben).
- `ws_lippe.*`: Lippe. Seit WS4d läuft sie an den Enden des Kamms auf null aus; seit WSF26 die Haut aus `Lippenform` (oben).
- `ws_kamm.comp`: Kämme mit Alter, Fortschritt und Stärke (seit WSF26 im `Studiofeld`).
- `ws_form.glsl`: Form der Lippe und Röhre (seit WSF26).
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

## Gegenlicht und Feldsuche (WS4e, Werkbuch Wellenstudio 24)

- WSF67 B: Durchscheinen von Kamm und Lippe nach der Einstrahlung auf ihre Rückseite (die Front waagerecht gespiegelt; bei der
  Lippe −n zum Auge), mindestens wie bisher von oben (`l.y`); bis WS4b galt nur `l.y`, bei 4,5° Sonne zwölfmal zu dunkel. Schaum,
  Walze und der Schaum der Lippe streuen nach vorn (`wsVorne` in `ws_gemein.glsl`: Henyey–Greenstein g 0,8, Chandrasekhar
  μ0 / (μ0 + μ), halb gewichtet); der Schaum der Lippe lässt Licht durch (`wsDurchSchaum`: Zweistrom, 150 je m); die Walze nach
  vorn mehr (0,6 + 1,2 · vorwärts) [G]. Seit WS4e4 scheint auch der Himmel hinter Schaum, Walze und Schaum der Lippe durch
  (`himmelE(−n)`, Anteile wie die Sonne): im Abendlicht ist der Himmel über der Sonnenseite viel heller als die tiefe Sonne auf
  der Fläche; WS4e3 maß den Schaum auf der Front von Wellen 5 grau vom Osthimmel (rund 800 cd/m²).
- WSF66 B: `StudioBilder` mit `studio.feld` sucht Stand (Lage zur Uferlinie, längs) und Augenblick, in denen im Feld „Wasser“ Wasser
  vor einer brechenden Welle liegt (`feldSuche`); `studio.auchVorher` legt das Bild vor der Suche ab; `Ansicht.mitStand`.
- WSF65 B: Rauschen je Bildpunkt (`StudioBilder.rauschen`) für Ansichten mit Wolken; `studio.ohne=wolkenmittel` wie bis WS4b.


## Walze nach dem Aufschlag und Trübe (WS4f, Werkbuch Wellenstudio 25)

- WSF68 A: `ws_feld.comp` führt die Dauer des Brechens mit der Welle (zweites vec4 des Gedächtnisses, y; zurückverfolgt mit
  √(g h) in Laufrichtung). Bei Sturzbrechern (`Studiofeld.walzeNach`) deckt die Walze ab `nachAb` (0,5 s, rund T_AUF + t_f der
  Lippe) die Front bis 0,1 … 0,35 statt 0,8 … 0,95. Seit WS4f2 zählt die Dauer nur am Kamm (Lage über 0,75) und die Front nimmt
  die ihres Kamms (WS4f1 zählte jede Zelle: die Front bricht nach Kennedy vor dem Kamm, Wellen 4 war im Augenblick des Brechens
  schon zu 94 % bedeckt); nach dem Aufschlag läuft die Uhr am Kamm 4 s weiter, die Walze (Schwall) vergeht 2 … 4 s danach, auch
  wenn der Löser nicht mehr bricht. Messung: `StudioBilder.schaumDeckung` (Bild gegen schwarzen Schaum, seit WS4f2 bei gehaltener
  Belichtung, `Belichtung.halten`) und `weissAnteil` (Foto und Studio nach Otsu).
- WSF69 A: Trübe aus aufgewirbeltem Sand (drittes Fach des zweiten vec4, z; mit der Strömung, Anstieg `truebeQuelle` mal
  Brechstärke, Walze oder Front, Absinken mit `truebeTau` 60 s); `FE` C.w trägt sie. `ws_wasser.frag`: K bis × 10, R∞ zum trüben
  Ende (wie Schwebstoff 1); `Studiobild.truebeBild` (0 aus, `studio.ohne=truebe`).

## Schichten, Belichtung wie das Foto, Trübe aus (WS4g, Werkbuch Wellenstudio 26)

- WSF71 A: `Studiofeld.truebeQuelle` Vorgabe 0 (Trübe aus); `StudioBilder` mit `studio.truebe=an` für Versuche.
- WSF72 A: `Studiobild.walzeAus` (Hebung und Bild der Walze, `brandungV.y`, in `walze()` von `ws_gemein.glsl`) und
  `schaumDeckeAus` (flache Schaumdecke, `brandungV.z`, in `ws_wasser.frag`); `studio.ohne=lippe,walze,schaumdecke` je bei
  gehaltener Belichtung, dazu der Anteil je Feld, den die Schicht ändert.
- WSF73 A: `studio.ohne=angleich` (mit `studio.licht`) belichtet so, dass das Feld `studio.angleich.feld` (Vorgabe 1) die
  Leuchtdichte hat, die das Foto dort bräuchte (`AbendlichtMessung.kette` gibt je Feld Y der Szene und Y fürs Foto), und
  misst das Weiß je Feld (`StudioBilder.schaumHell`: Studio gegen schwarzen Schaum, Foto helle Klasse nach Otsu im Feld).

## Schräger Seegang, Verlaufsfilter, Lichtanteile des Schaums (WS4h, Werkbuch Wellenstudio 27)

- WSF74 A: `StudioBilder` mit `studio.richtung=k:Grad` (Laufrichtung gegen +ξ, positiv längs +ζ, im Bild nach rechts); setzt
  auch `Studiofeld.kappenRichtung` (Dauer des Brechens, Walze vorn).
- WSF75 A: `Ansicht.verlauf()` (Wellen 5: 2,5 Blenden über der Kimm bei 0,11, weich bis 0,36) → `Rahmen.verlauf*` in
  `Wellenstudio.lage`; `studio.ohne=verlauf` zum Vergleich.
- WSF76 A: `Studiobild.schaumLicht` (Kopf `brandungV.w`, `wsAnteil` in `ws_gemein.glsl`): nur ein Lichtanteil von Schaumdecke,
  Walze und Schaum der Lippe (1 Sonne vorn, 2 Sonne hinten und nach vorn gestreut, 3 Himmel vorn, 4 Himmel hinten);
  `studio.ohne=licht1` … `licht4` bei gehaltener Belichtung, mit `studio.licht` je als HDR abgelegt.

## Wellen 4 schräg, Schaum vorn, Weißabgleich Wellen 5 (WS4i, Werkbuch Wellenstudio 28)

- WSF77 A: `Ansicht.richtung()` (Wellen 4: −8°) → `Wellenstudio.lage` setzt `richtung` und `feld.kappenRichtung`;
  `studio.richtung` überschreibt je Lauf. `studio.feld.vorn=k:Anteil`: die Feldsuche verlangt zusätzlich Weißwasser im Feld 2
  (Wellen 4: „Schaum vorn“, Schaum einer früheren Welle vor der Kamera wie im Foto).
- WSF78 A: Wellen 5 Weißabgleich R ×1,17, B ×1,94 – Mittel (Logarithmus) über Himmel, Wasser und Weiß am Stand des Fotos.
- Seit WS4j (WSF80 A): die Feldsuche bestimmt die Punkte der Felder je Schritt über den Sehstrahl gegen die Wasseroberfläche des
  Lösers (`StudioBilder.zelleStrahl`, erster Treffer); `studio.feld.strahl=aus` wie bis WS4i auf der Ruhefläche.
- Seit WS4j (WSF81 A): `lauf.demo.Weissabgleich` sucht aus einem abgelegten HDR-Bild und dem Foto den Weißabgleich mit dem
  kleinsten mittleren ΔE über die Felder (Kette wie `ausgabe.frag`); Wellen 5 R ×1,90, B ×1,88.
- Seit WS4k (WSF82 A): Ziel der Feldsuche je Ansicht `studio.feld.art=k:front` – im Feld 1 die steile, ungebrochene Front
  (Sehstrahl trifft über 0,25 Hs, Gefälle landwärts über 0,35, ohne Walze und Schaum; der Kamm bricht bis 3 m seewärts).
