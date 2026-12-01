# com.dan.weather – Wetterregie

Das Paket führt Regie über das Wetter und liefert nur Zahlen:

- Wind, Richtung, Böigkeit und die Böe des Augenblicks
- Bedeckung in Achteln, hohe Schicht, Wolkenart
- Regen, Sicht, Nebel
- Luftdruck mit Tendenz, Temperatur, Feuchte und Taupunkt
- Dünung und Gewitterstärke

Es kennt weder Meer noch Wolken noch Turm. Wer es einbindet, gibt die Zahlen an seine eigenen Packages weiter.

Der Kern braucht nur Java 21. Ein `gl/` gibt es nicht. Zum Herauskopieren reicht `src/com/dan/weather/`; nur `demo/WeatherDemo` braucht zusätzlich `FStyle.jar`.

## Was es kann

- **Sieben Lagen:** klar, aufziehend, Front, Sturm, Gewitter, abklingend, aufklarend. Jede Lage hat Zielwerte, etwa für den Sturm 22 m/s aus 250°, 7,5/8 Nimbostratus, 6 mm/h, 987 hPa und Dünung 3,4 m.
- **Weiche Übergänge:** An den Grenzen gehen die Lagen über bis zu 1,5 h ineinander über. Jede Größe läuft ihrem Ziel mit eigener Trägheit nach, der Wind etwa in 0,8 h, der Luftdruck in 2 h und der Regen in 0,3 h.
- **Vorlauf:**
  - Der Luftdruck folgt dem Ziel von 5 Stunden später. Das Barometer fällt also, bevor der Sturm kommt; im Sturmtag sind es 11 hPa in den 6 Stunden, bevor Bft 9 erreicht ist.
  - Die Dünung läuft dem Wind 3 Stunden voraus.
  - Die Cirren ziehen 2 Stunden vor der Front auf.
  - Die Bedeckung schließt sich gut eine halbe Stunde vor dem Regen.
- **Böen:** ein Ornstein-Uhlenbeck-Vorgang in Echtzeit, damit der Wind auch im Zeitraffer nicht flackert. Die stärkste Böe nach WMO liegt beim (1 + 2,5 · Böigkeit)-fachen des Mittelwinds.
- **Freie Regie:** Eine Markow-Kette mit lognormalen Verweildauern wählt die nächste Lage, etwa klar 16 h, Sturm 7 h und Gewitter 2 h. Über 60 Tage sind Sturm und Gewitter rund 9 % der Zeit.
- **Szenarien:** Ein Regiebuch ist eine Liste von Schritten. Jeder Schritt hat eine Lage, eine Dauer, einen Text, Vorgaben für einzelne Größen und einen Kamerawunsch. Als Text ist es lesbar und schreibbar (`toText`, `parse`), für Datei oder Datenbank. Vorhanden sind „Ein Sturmtag“, „Ein Nebeltag“, „Ruhige Tage“ und seit Haithabu Phase 3 „Ein Nebelmorgen im Herbst“ (`autumnFogMorning()`: Strahlungsnebel nach windstiller Nacht, der nach Sonnenaufgang steigt und am Vormittag fort ist; 10 Stunden ab 05:00, Zeitraffer 240).
- **Handregler:**
  - `set(Var, Wert)` überschreibt eine Größe sofort.
  - `release()` („Regie weiter“) gibt alle zurück; die Größen gleiten dann mit ihrer Trägheit zur Regie.
  - `running = false` hält die Regie an. Die Zeitleiste steht, Handregler wirken weiter.
- **Zustand lesen:** `values()` gibt die Größen, wie sie gerade stehen, `handValues()` die Handregler (NaN = Regie), `scenarioStart()` den Beginn des laufenden Regiebuchs, `target(Phase)` die Zielwerte einer Lage. Damit lässt sich die Regie speichern und an derselben Stelle fortsetzen.
- **Uhr:** `update(t, realDt)` nimmt die Szenenzeit in Sekunden seit 1970. Springt die Uhr rückwärts oder um mehr als 6 Stunden, stellt sich das Wetter sofort auf die neue Zeit ein.
- **Hilfen:**
  - Beaufort nach WMO
  - Taupunkt nach Magnus
  - die Felder eines Dosenbarometers
  - Tendenz in Worten nach WMO (über 3 Stunden)
  - die Lage für einen Regenbogen nach einem Schauer (`showerEnd`)


**Seit Glacier Phase 11:** `summerDay` (Vorgabe 196, Südhalbkugel 15) legt fest, wann Sommer ist: Tagesgang, Gewitter, Stürme und Nebel nach der Jahreszeit folgen ihm.

## „Ein Sturmtag“

28,3 Stunden ab 6 Uhr, im Zeitraffer 420 : 1 gut vier Minuten:

| Uhrzeit | Lage | Schritt |
|---|---|---|
| 06:00 | klar | Morgenstille mit Dunst |
| 09:00 | aufziehend | Dünung und Cirren ziehen auf |
| 12:00 | Front | Front mit Regenvorhang |
| 15:00 | Sturm | Sturm, Bft 9 |
| 18:30 | Gewitter | Gewitter in der Dämmerung |
| 20:30 | Sturm | Sturmnacht mit Leuchtfeuer |
| 03:00 | abklingend | Der Sturm flaut ab |
| 08:00 | abklingend | ein letzter Schauer nach Sonnenaufgang |
| 08:48 | aufklarend | Aufklaren mit Regenbogen |

## Benutzung

```java
Weather w = new Weather();
w.start(Scenario.stormDay(), uhrInSekunden);     // oder w.startFree(t, Weather.Phase.KLAR)
// je Bild
Weather.Snapshot s = w.update(uhrInSekunden, echtzeitDt);
meer.wind = s.wind(); meer.swell = s.swellHeight();
wolken.oktas = s.oktas(); wolken.type = CloudType.valueOf(s.cloud().name());
regen.rate = s.rain(); barometer.hPa = s.pressure();
// Handregler
w.set(Weather.Var.WIND, 25);
w.release();                                     // „Regie weiter“
```

## Aufbau

| Klasse | Aufgabe |
|---|---|
| `Weather` | Lagen, Zielwerte, Zeitleiste, Trägheit und Vorlauf, Böen, Handregler, `Snapshot` |
| `Scenario` | Regiebuch mit Schritten, „Ein Sturmtag“, „Ein Nebeltag“, „Ein Nebelmorgen im Herbst“, „Ruhige Tage“, Text hin und zurück |
| `demo/WeatherChart` | der Verlauf als Bild: Lagen, Luftdruck, Wind mit Böen, Regen mit Gewitter, Bedeckung und Sicht |
| `demo/WeatherDemo` | Fenster mit Kurven und laufendem Zeiger, Szenarien, Zeitraffer, Handregler; `--bild datei.png` schreibt die Barometerkurve |
| `demo/WeatherCheck` | Prüfung ohne Fenster, Ende „Alles in Ordnung.“ |

## Jahreszeit (seit Haithabu Phase 12)

- `climate`: zwölf Monatsmittel der Temperatur (etwa aus `com.dan.season.Climate`, als `double[]`, ohne Abhängigkeit). Damit liegen die Lagen um das Mittel des Tags statt um 11,5 °C.
- `anomaly`: Abweichung des Tags vom Klima in K.
- Der Tagesgang reicht von ±1,7 °C im Januar bis ±3,9 °C im Juli.
- Im Winter sind klare Lagen und Seenebel bis 2,5 K kälter, Fronten und Stürme bis 1,5 K milder [G].
- Die freie Regie gewichtet die Übergänge nach dem Tag: Gewitter fast nur im Sommer, Seenebel öfter im Herbst, Stürme öfter im Winter.
- Ohne `climate` bleibt alles wie bisher.

## Grenzen

- Die Zielwerte sind typisch für ein Sturmtief über der Deutschen Bucht im Herbst, keine Messreihe.
- Es gibt keinen Ort: Das Wetter ist überall gleich. Wo es regnet, entscheiden die Wolken der App.
- Nebel kommt nur aus Szenarien; die freie Regie bildet keinen Seenebel aus Taupunkt und Wassertemperatur.

## Seit Glacier Phase 3: Föhnsturm und eigenes Klima

- Neue Lage `Phase.FOEHN` („Föhnsturm“): stürmischer, böiger, trockener und warmer Fallwind mit großer Sicht und
  wenig tiefen Wolken. Die Kette der Deutschen Bucht erreicht ihn nicht.
- Eine App kann das Klima ersetzen: `transitions` (Übergänge je Lage), `targets` (Zielwerte je Lage, Spalten wie
  `Var`) und `dwellHours` (Verweildauern). Glacier setzt das Klima Patagoniens (Westwind vom Eisfeld, Fronten aus
  West, Föhnsturm, selten Gewitter). Ohne diese Felder läuft alles wie bisher.
- Rückfluss in Phase 16.

## Seit Rungholt Phase 3: Orkan

- Neue Lage `Phase.ORKAN` („Orkan“): Wind um 33 m/s aus Westnordwest, geschlossene Decke, Regen, Sicht 3 km, Druck 965 hPa, hohe See – das Wetter einer Sturmflut [G]. Die Standardkette erreicht ihn nicht; eine App gibt ihn über `transitions` frei oder startet ihn mit `startFree(t, Phase.ORKAN)` oder im Szenario. Danach folgt Sturm oder abklingend.
- Tabellen von Apps mit neun Zeilen (`transitions`, `targets`, `dwellHours` aus der Zeit vor dem Orkan) bleiben gültig: fehlende Zeilen nehmen die Vorgabe, fehlende Spalten zählen als 0. `WeatherCheck` prüft beides.

## Seit Brocken Phase 3: Höhe als Eingang, Lagen des Mittelgebirges

- **Drei neue Lagen** (die Standardkette erreicht sie nicht; eine App gibt sie über `transitions` frei oder setzt sie im Szenario):
  - `Phase.STAU` („Westlage mit Stau“): feuchte Luft vom Atlantik am Gebirge gehoben, tiefe Decke am Berg, Sprühregen.
  - `Phase.INVERSION` („Inversion“): Hochdruck, unten Hochnebel, darüber warme, trockene Luft mit großer Sicht.
  - `Phase.RAUEIS` („Raueislage“): Frost, Wind und unterkühlter Nebel am Berg; die freie Regie wählt sie fast nur im Winter, Inversionen öfter im Winterhalbjahr.
- **Höhe als Eingang:** `refHeight` ist die Höhe (m über dem Meer), für die die Werte der Regie gelten, etwa die einer Wetterwarte. Je Lage beschreibt `layers` (oder die Vorgabe `LAYERS`) die Schichtung: Temperaturabnahme in K je km, Wolkenunter- und -obergrenze (NaN: Basis aus Temperatur und Taupunkt mit 125 m je K, Obergrenze nach der Wolkenart), Unter- und Obergrenze einer Inversion und wie viel wärmer es über ihr ist. An den Grenzen der Lagen gehen auch die Schichten weich über.
- **Ausgang in jeder Höhe:** `Snapshot.temperatureAt(h)`, `dewPointAt(h)`, `cloudAt(h)` (wie sehr die Höhe in der Wolke liegt, 0..1), `visibilityAt(h)` (in der Wolke bis 60 m), dazu `cloudBase()`, `cloudTop()`, `lapse()` und die Inversion. Die Sicht der Regie gilt seitdem unter den Wolken.
- Ohne `refHeight` bleibt alles wie bisher: `hasHeight()` ist falsch, die Temperatur ist in jeder Höhe gleich, es gibt keine Wolke in der Höhe. Tabellen von Apps mit zehn Zeilen bleiben gültig (fehlende Zeilen nehmen die Vorgabe). `WeatherCheck` prüft Inversion, Stau, die Basis aus dem Taupunkt, den Fall ohne Höhe und das Raueis im Winter.
- Grenzen: eine Schicht mit einer Basis über der ganzen Szene; Luv und Lee kennt die Regie nicht (das bringt `com.dan.wind`).

## Seit Brocken Phase 5: Wind über das Jahr

- `windYear`: zwölf Faktoren auf den Wind der Lagen je Monat (zwischen den Monatsmitten glatt), damit die freie Regie den Jahresgang einer Station trifft (Brocken: im Januar 1,46, im August 0,80).
- `windSpread`, `directionSpread`: Streuung des Winds (Standardabweichung des Logarithmus, das Mittel bleibt) und der Richtung (Grad) von Abschnitt zu Abschnitt. Gewürfelt aus `seed` und dem Beginn des Abschnitts, ohne eine Zufallszahl der Regie zu verbrauchen: die Folge der Lagen bleibt dieselbe.
- Szenarien bleiben unberührt. Ohne diese Werte (null, 0) bleibt alles wie bisher.

## Seit Brocken Phase 16

- Fehler behoben: Begann ein Szenario (oder die freie Regie) vor der zuletzt gerechneten Zeit – etwa ein Regiebuch, das die Uhr vom Oktober in den Juni stellt –, kürzte die Zeitleiste die neuen Abschnitte nach der alten Zeit weg, und es galt eine fremde Lage. `start` und `startFree` vergessen jetzt die alte Zeit. `WeatherCheck` prüft es.

## Seit LituyaBay1958 W7: Übergang wählbar, Wechsel ohne Sprung, Nässe

- **`inertia`** (Vorgabe 1 = wie bisher): Faktor auf alle Trägheiten. Eine App mit einem Regler „Übergang in Minuten“ setzt `inertia = Minuten / 60`; 0 = sofort. Die Vorläufe (Luftdruck, Dünung, Cirren) bleiben.
- **`change(Scenario, t)`**: wie `start`, aber ohne Sprung. Größen, Handregler, Böen, Nässe und der Verlauf des Luftdrucks bleiben; ab `t` gilt das neue Regiebuch, und jede Größe gleitet mit ihrer Trägheit hinüber. Für eine Auswahl „Wetterlage“ in einer App: bei laufender Uhr `change`, bei stehender `start`.
- **Nässe der Oberflächen** (`Snapshot.wetness()`, 0..1): Regen benetzt (`wetFilm` mm Wasserfilm = ganz nass, Vorgabe 0,4), Nebel netzt schwach; es trocknet mit `dryRate` (Vorgabe 1,2 je Stunde bei trockener Luft, Sonne und 5 m/s), schneller mit Wind, langsamer bei feuchter Luft und Bedeckung [G]. Bei Sprüngen der Uhr das Gleichgewicht mit dem Regen; `setWetness` setzt sie von Hand (Standbild kurz nach einem Schauer).
- **Nullgradgrenze und Schneefallgrenze** (`Snapshot.freezingLevel()`, `snowLevel()`, mit Bezugshöhe aus der Temperatur in der Höhe, Inversionen eingeschlossen; Schneefallgrenze nach der Faustregel 300 m darunter).
- `WeatherCheck` prüft: Wechsel ohne Sprung (nach 1 min 1,4/8, nach 30 min 5,0/8; mit Trägheit 0,1 schon 8/8), Nässe nach Regen und Abtrocknen, Nullgradgrenze, und dass ohne die neuen Teile alles bleibt, wie es war.
- Ohne die neuen Eingänge bleibt alles wie bisher; der `Snapshot` hat eine Komponente mehr (`wetness`, am Ende).

```java
Weather w = new Weather();
w.inertia = 20 / 60.0;                      // Wechsel in rund 20 Minuten
w.start(lageKlar, t);                       // Start, Sprung, Standbild: sofort
w.change(lageRegen, t2);                    // bei laufender Uhr: gleitet hinüber
double nass = w.update(t3, dt).wetness();   // dunkler, glänzender Fels
```

## Seit Wetter W1: Live-Wetter, Schnee und Hagel

Die Regie zeigt jetzt auch echtes Wetter. Werkbuch: Wetter Werkbuch 3 (Befund, WF13–WF17) und 4 (Bau).

**Neue Größen und Lagen** (hinten angehängt, alte Zieltabellen mit 14 Spalten gelten weiter):

| Neu | Inhalt |
|---|---|
| `Var.SNOW` | Schneefall als Neuschnee in cm/h (1 cm ≈ 1 mm Wasser), Trägheit 0,3 h |
| `Var.HAIL` | Hagel und Graupel 0..1 (unter 0,35 Graupel), Trägheit 0,08 h |
| `Phase.SCHNEEFALL`, `SCHNEESTURM`, `HAGELSCHAUER` | nur im Szenario oder live erreichbar; die Temperaturen der Schneelagen gelten absolut (keine Verschiebung nach `climate`) |
| `Snapshot.snow()`, `hail()`, `precipType()`, `precipitation()` | Niederschlagsart `PrecipType` (kein, Niesel, Regen, Schauer, Schneeregen, Schnee, Graupel, Hagel) aus Regen, Schnee, Hagel und Wolkenart |
| `Scenario.snowStorm()`, `hailShower()`, `steadyRain()`, `winterDay()`, `all()` | „Ein Schneesturm“, „Ein Hagelschauer“, „Landregen“, „Ein Wintertag“; `all()` gibt alle acht Regiebücher |

**Live:** `startLive(Feed, t)` hängt eine Quelle echten Wetters an, `stopLive(t)` löst sie. Die Werte der Quelle sind die Ziele; jede Größe folgt ihnen mit `liveTauS` (Vorgabe 300 s, WF13 A) statt mit der Trägheit der Lage, ohne Vorlauf. Was die Quelle nicht kennt (Dünung), nimmt die Lage. Böen laufen weiter. Deckt die Quelle eine Zeit nicht ab, geht es frei weiter ab ihrer letzten Lage (Name „… – freie Regie“); kommt sie wieder, gilt sie wieder. `runLive(Feed, t0, Stunden, Schritt, seed)` rechnet die Kurven der nächsten Stunden.

**`com.dan.weather.live`** (nur Java 21, `java.net.http`):

| Klasse | Aufgabe |
|---|---|
| `LiveQuelle` | Abruf im Hintergrund: Open-Meteo alle 15 min, Bright Sky alle 10 min (WF16 A); jede Antwort als Datei in `<ordner>/live/`; ohne Netz die Ablage; Zustand START, ONLINE, OFFLINE; ist selbst der `Feed` |
| `Livewetter` | ein Stand: Modell (Open-Meteo), Messung und Stundenwerte (Bright Sky). Messung jetzt, in der Stunde danach gleitend aufs Modell (WF14 A); Sicht und Nebel aus Bright Sky; Schauerzellen für den schauerartigen Teil (Mittel bleibt); Lage aus Wettercode und Werten |
| `OpenMeteo` | `/v1/dwd-icon`: 15-min-Werte (ICON-D2) und Stundenwerte; Summen werden zu Raten in mm/h bzw. cm/h |
| `BrightSky` | `/current_weather` (jüngste Messung der nächsten DWD-Station; für Hooge die Station „Hallig Hooge“, Bewölkung und Sicht von Nachbarn) und `/weather` (Stundenwerte, MOSMIX) |
| `Ort`, `Orte`, `Ortssuche` | Orte als Textdatei `<ordner>/orte.txt` (Vorgabe: Hooge und die Orte der übrigen Projekte), Suche nach Namen über die Ortssuche von Open-Meteo (WF15 A) |
| `Json`, `Reihe`, `Netz` | JSON-Leser ohne Bibliothek, Zeitreihen, Abruf über HTTPS |

Ordner: `-Dwetter.ordner=…`, sonst `<home>/.wetter`.

```java
LiveQuelle q = new LiveQuelle(Ort.HOOGE, LiveQuelle.standardOrdner());
q.start();                                  // erster Abruf sofort, dann alle 10 bzw. 15 min
w.startLive(q, uhr);                        // die Regie folgt dem echten Wetter
Weather.Snapshot s = w.update(uhr, dt);     // s.precipType(), s.snow(), s.hail(), s.stepText() = Quelle und Stand
```

**Prüfung:** `WeatherCheck` (alle bisherigen Prüfsteine unverändert, dazu die vier neuen Regiebücher und alte Tabellen); `LiveCheck` ohne Netz an Beispielantworten, mit `--netz` dazu der echte Abruf für Hooge. `WeatherDemo --live [Ort]` öffnet das Fenster live; „Vorhersage abspielen“ zeigt die nächsten 48 Stunden im Zeitraffer 600 : 1.

**Quellen und Nutzung:** Open-Meteo (open-meteo.com, DWD ICON; frei für nicht-kommerzielle Nutzung, CC BY 4.0, Quelle nennen), Bright Sky (brightsky.dev, Daten des Deutschen Wetterdienstes), Ortssuche nach GeoNames über Open-Meteo.

## Seit Wetter W3: Ablage, Aufzeichnung, Wiedergabe

Werkbuch: Wetter Werkbuch 5 (Fragen WF22–WF27) und 6 (Bau). Alles in **`com.dan.weather.db`**, nur `java.sql` (WF23 A); den Treiber (`ojdbc11.jar`) bringt die Anwendung mit, ohne ihn arbeitet die Ablage in Dateien.

**Schema WETTER wie MDSYS** (WF22 A): eigenes Schema in `PDBORCL`, für alle Projekte. WETTER besitzt Tabellen, Sichten und das Paket; der Admin legt die **öffentlichen Synonyme** an und gibt das Recht dazu (`sql/00_dba.sql`, im Projekt HalligHooge als `db\WETTER_RECHTE.sql`). Jedes Schema liest dann ohne Vorsatz (`SELECT * FROM WE_AUFZEICHNUNG_V`) und schreibt über `WETTER_API` (Rechte des Eigentümers); unmittelbar in die Tabellen schreiben darf nur WETTER. Löschen darf, wer angelegt hat, oder WETTER.

| Objekt | Inhalt |
|---|---|
| `WE_SCHEMA` | Ausbaustufe (1) |
| `WE_ORT` | Orte (Name eindeutig, Breite, Länge, Hinweis) |
| `WE_SZENARIO` | Regiebücher als Text (`Scenario.parse`) mit Kopf: Name, Ort, Jahreszeit, Beginn, Zeitraffer, Stunden, Quelle (REGIE, IMPORT, APP), angelegt von (WF26 A) |
| `WE_AUFZEICHNUNG` | eine Aufzeichnung: Ort, Art (LIVE, SZENARIO, FREI, PRUEFUNG), Beginn, Ende, Schritt |
| `WE_STAND` | ein Stand der Regie alle 5 min (WF24 A): Lage und die 19 Größen, Text |
| `WE_ROH` | rohe Antworten (JSON) der Quellen, **in Tagesfächern** (Intervall-Partitionen); `AUFRAEUMEN` wirft Fächer älter als `roh.tage` (Vorgabe 14) weg |
| `WE_ORT_V`, `WE_AUFZEICHNUNG_V` | Sichten mit Zählern |
| `WETTER_API` | `ORT_SETZEN`, `SZENARIO_SETZEN`, `SZENARIO_LOESCHEN`, `AUFZEICHNUNG_BEGINNEN`, `…_BEENDEN`, `…_LOESCHEN`, `STAND_SCHREIBEN`, `ROH_SCHREIBEN`, `AUFRAEUMEN`, `VERSION` |

Schlüssel über Sequence und Trigger (kein IDENTITY), Quota 2 GB.

**Einrichten:** einmal als Admin `WETTER.sql` (Benutzer) und `WETTER_RECHTE.sql` (Rechte, Synonyme), dann
```
java -cp Renderer.jar;ojdbc11.jar com.dan.weather.db.Einrichten --zugang-aus …\WETTER.sql --pruefen-als …\db.properties
```
`--zugang-aus` liest Benutzer und Passwort aus dem `manage_user(…)` des Admin-Skripts und schreibt `<ordner>/wetter.properties` (`url`, `user`, `password`, `ablage=datenbank|dateien`, `roh.tage`); steht die Datei schon, bleibt sie. Einrichten löscht nie etwas, legt nur an, was fehlt, trägt die Startdaten ein (Orte, die acht Regiebücher) und prüft alles. `--pruefen-als` meldet sich als anderes Schema an und prüft den Weg über die Synonyme.

**Ablage** (WF27 A): `Ablage.oeffnen(ordner)` gibt die Datenbank, wenn `wetter.properties` sie will und sie in 3 s antwortet, sonst die **Dateiablage** unter `<ordner>/ablage` (Orte `orte.txt`, Szenarien `szenarien/*.txt`, Aufzeichnungen `aufzeichnungen/<id>/kopf.properties` + `staende.jsonl`, rohe Antworten `roh/<Tag>/…json`). Beide können dasselbe; `-Dwetter.ablage=dateien` schaltet die Datenbank ab. `Zugang.letzterFehler` sagt, warum es Dateien wurden.

| Klasse | Aufgabe |
|---|---|
| `Aufzeichner` | schreibt im Hintergrund: `stand(Snapshot)` alle `schritt` Sekunden Regiezeit (Vorgabe 300), `an(LiveQuelle)` hängt die rohen Antworten an, räumt einmal am Tag auf |
| `Wiedergabe` | eine Aufzeichnung als `Weather.Feed` (WF25 A): zwischen den Ständen linear, Richtung über den kürzeren Bogen, Wolkenart und Gewitter stufig; `ab(t, …)` legt sie auf eine neue Uhrzeit, damit sie im Zeitraffer läuft |
| `Stand` | ein Stand mit den 19 Größen, aus einem `Snapshot` |
| `Zugang`, `Datenbank`, `Dateiablage`, `Skript`, `Einrichten` | Zugang, die beiden Ablagen, Skripte zerlegen, Einrichten und Prüfen |

```java
Ablage ab = Ablage.oeffnen(LiveQuelle.standardOrdner());
Aufzeichner az = new Aufzeichner(ab, "Hallig Hooge", "LIVE", "Live Hooge", uhr, 300).an(quelle);
az.stand(w.update(uhr, dt));                                 // in jedem Takt, schreibt nur alle 5 min
var wg = new Wiedergabe(ab.staende(id), "Hooge", 300);
w.startLive(wg.ab(uhr, Double.NaN), uhr);                    // die Regie spielt die Aufzeichnung ab
```

**In den Fenstern:** `WeatherDemo` hat „Aufzeichnen“, „Aufzeichnungen laden“ und „Aufzeichnung abspielen“ (Zeitraffer 60 : 1) sowie „Import …“ und „Export …“ für Regiebücher; die Szenarien der Ablage stehen in der Liste. Die Wetterbühne (`lauf`) bietet die Aufzeichnungen und eigenen Szenarien als Wetter an und zeichnet live auf („Live aufzeichnen“, `--aufzeichnen ja`).

**Prüfung:** `AblageCheck` ohne Datenbank (Skripte, Regiebücher als Text, Dateiablage mit 6 h Sturmtag, Wiedergabe, Aufräumen, Zugang, Wahl der Ablage); mit `--db` dasselbe in der Datenbank, mit `--als …\db.properties` aus einem anderen Schema.

## Seit Wetter W4: das Wetter in der Anwendung HalligHooge

Werkbuch: Wetter Werkbuch 6 (Fragen WF28–WF33) und 7 (Bau). Die Bühne (`com.dan.lauf.Buehne`) führt das Wetter; die
Anwendung (Steuerhaus) zeigt es in allen Ansichten.

- **Szenen** (`szenario.<name>.wetter` in der Szenendatei): `live [Ort]`, `aus`, `lage <Lage>`, der Name eines Regiebuchs
  (Regie oder Ablage) oder `datei <Pfad>` (ein Regiebuch neben der Szenendatei, Format wie die Ablage). Ohne Zeile: live
  (WF28 A). `szenario.<name>.wetter.wind = szene | regie` (WF30 A).
- **Ein Wind** (WF30 A): `szene` – die Regie folgt dem Wind des Archivs oder des Laufs (`Weather.set(WIND, DIRECTION)`);
  `regie` – ihr Wind treibt das Bild (`lauf.Bild.windAussen`: Wasser, Seegang am Auge, Bewuchs, Kutschen, Schwimmer, Ton),
  die Physik des Laufs rechnet weiter mit ERA5.
- **Uhr des Bilds** (`render.wetter.Wetterwerte.uhr`): Tropfen, Flocken und Blitze laufen in wirklicher Zeit, auch wenn die
  Szene im Zeitraffer läuft; die Wolken ziehen höchstens 20-mal schneller. Standbilder rechnen wie bisher auf der Szenenzeit.
- **Im Bild** (WF33 A): Schnee auf Dächern (`core/gpu/wetter.glsl` `wetterSchneeDach`, render.bau) und Halmen und Laub
  (`wetterSchneeHalm`, render.bewuchs), Nässe und Schatten der Wolken auch auf Häusern und Bewuchs, Ringe der Regentropfen auf
  dem Wasser (render.water, `regenRinge`).

**Prüfung:** `lauf.demo.WetterAppCheck` (Szenen, Regiebücher, Uhr, Blitze; Bilder: Schnee auf Dächern und Halmen, Regenringe,
eine Quelle des Winds; Bildrate).

## Seit Wetter W5a: Filme, Vorschaubilder, keine Schraffur

Werkbuch: Wetter Werkbuch 8. Die offenen Punkte nach der Abnahme von W4.

- **Schraffur im Himmel** (`render/wetter/wetter.comp`): Die fernen Vorhänge tasten nur noch bis zur Basis der Wolken ab,
  mit weißem Rauschen statt Interleaved Gradient Noise. Vorher lagen bei steilem Blick nur ein, zwei der zwölf Proben unter
  der Basis, und welche, entschied das Zittern: eine feine Schraffur über dem Himmel im Regen (zu 0,76 mit dem Zittern
  verbunden).
- **Vorlauf** (`Wetterlage.vorlauf`, `Buehne.wetterVorlauf`): das Wetter vom Beginn der Szene bis zu einer Zeit in Schritten
  von zwei Minuten, die Schneedecke von null an – die Decke wächst nur Schritt für Schritt. Eine neue Szene beginnt ohne Schnee.
- **Aufnahme** (`Buehne.wetterFilm`): Filme, Standbilder, Postkarten, Vergleiche und die Vorschaubilder der Szenarien
  zeigen das Wetter der Szene ohne Live-Wetter (das Wetter von heute gehört nicht zur Zeit des Archivs); springt die Zeit,
  läuft das Wetter vom Beginn der Szene (`szenario.<name>.beginn`, nicht vom Anfang des Archivs) vor. Die Vorschaubilder der
  Ansichten bleiben ohne Wetter (W5c).
- **Ein ruhiger Herbsttag** (W5c, HalligHooge `src/szenen/wetter/ruhig.wetter`): die drei ruhigen Szenen ohne Morgennebel.
- **Böen nach der Uhr des Bilds** (`Wetterlage.stand(t, realDt)`): Die Böen gehen mit der Uhr des Bilds, nicht mit der Uhr des
  Rechners – zweimal derselbe Film hat dasselbe Wetter.

**Prüfung:** `lauf.demo.WetterAppCheck` Teil 2 (Schraffur) und Teil 4 (Vorlauf, kein Live in einer Aufnahme);
`steuerhaus.demo.WetterFilmCheck` (Film mit Gewitter und Donner, zweimal derselbe Film, Schneesturm ab 15:20, Vorschaubilder).

## Seit Wetter W6a: Nachrechnen nach einem Sprung auch in der App

Werkbuch: Wetter Werkbuch 9. Springt die Zeit (Schieber, Lesezeichen, Szenario), rechnet das Wetter in der App nach, sobald
die Zeit 0,3 s ruht (`Buehne.WETTER_NACHRECHNEN_MS`): vom Beginn der Regie (`Wetterlage.beginn()` – ein Regiebuch, das man
mitten in der Szene wählt, beginnt dort; sonst der Beginn der Szene) bis zur neuen Zeit, mit der Schneedecke. Ein Vorlauf
über zwei Tage rechnet 10 bis 35 ms. In einer Aufnahme (Film, Vorschau) geschieht das sofort. Rückwärts abgespielt ist
kein Sprung (vorher galt dort jedes Bild als Sprung).
