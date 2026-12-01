# Wetter W1 – LiveCheck

Stand 2026-11-30T22:05:24, mit Netz.

```
Teil 1: ohne Netz (Beispielantworten)
  ok     JSON-Leser: Zahlen, null, Escapes (\u00e4), Fehler mit Stelle („JSON, Stelle 11: Komma oder ] erwartet bei „{"a": [1, 2}““)
  ok     Open-Meteo: 209 Werte je 15 min; 0,5 mm je 15 min = 2,00 mm/h in der Mitte des Abschnitts; 0,175 cm je 15 min = 0,70 cm/h; Wind 8,0 m/s
  ok     Open-Meteo: Abfrage für Hooge (453 Zeichen, Wind in m/s, Zeiten in s seit 1970)
  ok     Bright Sky jetzt: Station Hallig Hooge (1,2 km, Nachbarn Wrixum/Föhr, Sankt Peter-Ording), 36 km/h = 10,0 m/s, Böe 15,0 m/s, 0,3 mm je 10 min = 1,8 mm/h, Sicht 4,0 km
  ok     Bright Sky Stunden: 53 Stunden (eine doppelte fällt weg), Sicht im Schnee 1,5 km, Zustand snow
  ok     Bright Sky: Zeiten der Abfrage in UTC, das + kodiert
  ok     Messung jetzt, Modell danach (WF14 A): Wind 5 min nach der Messung 9,96 m/s (gemessen 10), nach 30 min 9,00, nach 2 h 8,00 (Modell 8)
  ok     Einheiten und Lagen: Regen 2,0 mm/h (Code 63, Front), Schnee 0,70 cm/h ohne Regen (Code 73, 15 m/s: Schneesturm), Schauer (Code 80: abklingend), klar
  ok     Sicht aus den Stundenwerten von Bright Sky: 1,5 km im Schnee, kein Nebel
  ok     Schauerzellen (WF13 A): Regenschauer im Mittel 1,00 mm/h (Modell 1,0), Spitze 3,0 mm/h; Mittel der Zellen über 48 h 0,999
  ok     Messung 30 min alt beim Abruf: 5 min nach dem Abruf 9,96 m/s (gemessen 10), 2 h danach 8,00 (Modell)
  ok     Tendenz des Luftdrucks aus dem Modell: +0,6 hPa in 3 h
  ok     Nebel jetzt: gemessen 354 m, in der Regie 376 m (Soll 376 m, Sicht 1 km mit Nebel 0,64), Lage Seenebel
  ok     Regie live (WF13 A): Start 10,00 m/s, nach 30 min 9,21 (Ziel 9,00, Glättung 300 s), „Live · Testort“, „Open-Meteo 01:00 · Bright Sky Hallig Hooge 21:00“
  ok     Regie live nach 8 h: Schneesturm, Schnee 0,70 cm/h, Regen 0,00 mm/h
  ok     hinter dem Ende der Daten (52 h): „Live · Testort – freie Regie“, alle Größen endlich, größter Sprung des Winds je 5 min 1,9 m/s
  ok     stopLive: freie Regie ohne Quelle
  ok     Ablage (WF16 A): ohne Netz liest die Quelle die abgelegten Antworten des Orts („Open-Meteo 22:05 · Bright Sky Hallig Hooge 21:00 · wartet auf den ersten Abruf“), Datei testort_54p50_8p50_openmeteo.json
  ok     Orte (WF15 A): 8 Orte als Textdatei, Vorgabe Hooge, Komma oder Punkt, Fehler mit Zeile („orte.txt, Zeile 3: keine Zahl: „Nord““)
  ok     Ortssuche: Antwort gelesen („Kreis Nordfriesland, Schleswig-Holstein, Deutschland, 2 m“); ohne Treffer leer
Teil 2: mit Netz (Hooge, 2026-11-30T22:05:21)
  ok     Open-Meteo: 208 Werte je 15 min, 55 Stundenwerte, Gitterpunkt 54,575° N 8,543° O in 1 m, 1036 ms; jetzt Wind 8,0 m/s, Code 51 (Niesel)
  ok     Open-Meteo: alle Größen der Abfrage in der Antwort
  ok     Bright Sky jetzt: Hallig Hooge (2,3 km, Nachbarn Wrixum/Foehr, Sankt Peter-Ording), Messung von 21:40 (vor 25 min): Wind 8,1 m/s aus 190°, Böe 9,2, fog, Sicht 0,4 km, 4,8 °C, 100 %, 1025,5 hPa, 0,0 mm/h
  ok     Bright Sky Stunden: 53 Stunden bis 23:00, Sicht in 24 h 22,3 km
  ok     Ortssuche „Hooge“: 10 Treffer, Hooge 54,570° N, 8,548° O (Schleswig-Holstein, Deutschland)
  ok     LiveQuelle online, Ablage 3 Dateien; Regie nach 30 min: Live · Hallig Hooge · 22:35 · Open-Meteo 22:05 · Bright Sky Hallig Hooge 21:40 · Bft 5 (8,0 m/s, Böen bis 10) aus 191° · 8,0/8 Stratus, hohe Schicht 98 % · kein Niederschlag · Sicht 1 km · 1025,0 hPa langsam fallend (-0,5/3 h), Feld „Schön“ · 5,2 °C, Taupunkt 5,0 °C · Dünung 0,5 m · Gewitter 0 · nächste Lage: aufklarend in 13,5 h
Alles in Ordnung.
```
