# Kosten nach S10 je Teil (L8o)

Attest für `Seegang: Kosten nach S10 je Teil, im Wechsel in einer Bühne (SF212 A)`, Version L8m. Stand 04.12.2026 17:45, OpenJDK 64-Bit Server VM 21.0.11, 16 Kerne.

1 Prüfsteine, 0 Verstöße. Die Grenzwerte standen vor der Messung fest; [G] heißt gesetzt.

| Teil | Größe | Wert | Grenze | Urteil |
|---|---|---|---|---|
|  | Gerät | AMD Radeon(TM) Graphics, 1920 × 1080 |  | – |
|  | Ablauf | je Ansicht Vorlauf wie in der Abnahme, dann 3 Runden; je Runde jede Variante (Reihenfolge je Runde gedreht): 30 Bilder laufen, 60 Bilder messen |  | – |
| ruhigsee, anleger_see | Schalter bei „alles an“ | Uferband an, Nässe an, Spuren an, Trübungssaum an, Höhe im Netz an, Front an, Loch an, Sand 1,00, Windsee im Bild aus |  | – |
| ruhigsee, anleger_see | Vorlauf | Fläche bereit nach 743 Bildern, Körperfläche bereit; Messbeginn fest (40,0 s nach der Zeit des Falls, nach 1200 Bildern), dann 60 Bilder |  | – |
| ruhigsee, anleger_see | Varianten | 4 (Kutschen da, Regen kein Wetter) |  | – |
| ruhigsee, anleger_see | alles an | 36,54 ms je Bild (27,4 Bilder/s); Runden 34,02 / 36,54 / 37,14 |  | – |
| ruhigsee, anleger_see | ohne S10 (Uferband, Nässe, Spuren, Trübungssaum, Höhe im Netz, Front, Loch) | spart 3,96 ms je Bild (Runden 2,41 / 4,05 / 3,96) → 30,7 Bilder/s; Durchgänge: Gelände +1,80; Wasser, Netz +0,91; Wasser, Scheitel des Netzes +0,37; Himmel +0,13; Wasser, Spiegelung halb +0,10; see_schaum fein +0,08 |  | – |
| ruhigsee, anleger_see | K6: ohne S10, auch beim Übersetzen (Shader ohne den Code) | spart 4,49 ms je Bild (Runden 1,70 / 4,49 / 4,75) → 31,2 Bilder/s; Durchgänge: Gelände +1,79; Wasser, Netz +1,23; Wasser, Scheitel des Netzes +0,36; Himmel +0,09 |  | – |
| ruhigsee, anleger_see | K7 alt: Gelände und Netz überall mit dem Code von S10 (seit L8o) | spart 0,99 ms je Bild (Runden -1,56 / 0,99 / 0,99) → 28,1 Bilder/s; Durchgänge: Wasser, Netz +0,09 |  | – |
| ruhigsee, schwimmer | Vorlauf | Fläche bereit nach 61 Bildern, Körperfläche bereit; Messbeginn fest (40,0 s nach der Zeit des Falls, nach 1200 Bildern), dann 60 Bilder, an Bord (Schwimmerblick) |  | – |
| ruhigsee, schwimmer | Varianten | 4 (Kutschen da, Regen kein Wetter) |  | – |
| ruhigsee, schwimmer | alles an | 27,42 ms je Bild (36,5 Bilder/s); Runden 31,06 / 26,62 / 27,42 |  | – |
| ruhigsee, schwimmer | ohne S10 (Uferband, Nässe, Spuren, Trübungssaum, Höhe im Netz, Front, Loch) | spart 1,14 ms je Bild (Runden 2,72 / -0,49 / 1,14) → 38,0 Bilder/s; Durchgänge: Gelände +1,50; Wasser, Netz -0,70; Wasser, Scheitel des Netzes +0,35; Wasser, Spiegelung halb -0,14; Wasser +0,11 |  | – |
| ruhigsee, schwimmer | K6: ohne S10, auch beim Übersetzen (Shader ohne den Code) | spart 3,41 ms je Bild (Runden 3,41 / 1,01 / 3,61) → 41,6 Bilder/s; Durchgänge: Gelände +1,54; Wasser, Netz +0,38; Wasser, Scheitel des Netzes +0,34; Wasser +0,19; Himmel +0,08 |  | – |
| ruhigsee, schwimmer | K7 alt: Gelände und Netz überall mit dem Code von S10 (seit L8o) | spart 0,90 ms je Bild (Runden 1,24 / -0,91 / 0,90) → 37,7 Bilder/s; Durchgänge: Wasser, Netz +0,33; Wasser -0,12; see_stufen +0,09 |  | – |
| ruhigsee, abend | Vorlauf | Fläche bereit nach 61 Bildern, Körperfläche bereit; Messbeginn fest (40,0 s nach der Zeit des Falls, nach 1200 Bildern), dann 60 Bilder |  | – |
| ruhigsee, abend | Varianten | 4 (Kutschen da, Regen kein Wetter) |  | – |
| ruhigsee, abend | alles an | 36,76 ms je Bild (27,2 Bilder/s); Runden 62,54 / 35,96 / 36,76 |  | – |
| ruhigsee, abend | ohne S10 (Uferband, Nässe, Spuren, Trübungssaum, Höhe im Netz, Front, Loch) | spart 3,11 ms je Bild (Runden 28,96 / 2,91 / 3,11) → 29,7 Bilder/s; Durchgänge: Wasser, Netz +3,36; Gelände +2,50; Wasser, Scheitel des Netzes +1,54; see_stufen +1,18; Himmel +0,65; see_schaum fein +0,50; Wasser +0,45; Gelände, Sicht der Sonne +0,22; Wasser, Spiegelung halb +0,21; see_koerper +0,18; Bewuchs, Halme +0,11; see_schaum grob +0,11; Häuser, Himmelslicht +0,11 |  | – |
| ruhigsee, abend | K6: ohne S10, auch beim Übersetzen (Shader ohne den Code) | spart 3,77 ms je Bild (Runden 28,88 / 3,77 / 3,40) → 30,3 Bilder/s; Durchgänge: Wasser, Netz +3,51; Gelände +2,60; Wasser, Scheitel des Netzes +1,51; see_stufen +1,18; Himmel +0,78; see_schaum fein +0,54; Wasser +0,42; Gelände, Sicht der Sonne +0,25; Wasser, Spiegelung halb +0,21; see_koerper +0,17; see_schaum grob +0,12; Bewuchs, Halme +0,11; Häuser, Himmelslicht +0,11 |  | – |
| ruhigsee, abend | K7 alt: Gelände und Netz überall mit dem Code von S10 (seit L8o) | spart 0,70 ms je Bild (Runden 24,40 / 0,10 / 0,70) → 27,7 Bilder/s; Durchgänge: Wasser, Netz +2,68; see_stufen +1,14; Gelände +1,02; Himmel +0,74; Wasser, Scheitel des Netzes +0,59; see_schaum fein +0,52; Wasser +0,29; Gelände, Sicht der Sonne +0,24; Wasser, Spiegelung halb +0,20; see_koerper +0,16; see_schaum grob +0,12; Häuser, Himmelslicht +0,10; Bewuchs, Halme +0,10 |  | – |
| seegang, brandung | Schalter bei „alles an“ | Uferband an, Nässe an, Spuren an, Trübungssaum an, Höhe im Netz an, Front an, Loch an, Sand 1,00, Windsee im Bild aus |  | – |
| seegang, brandung | Vorlauf | Fläche bereit nach 725 Bildern, Körperfläche bereit; Messbeginn fest (40,0 s nach der Zeit des Falls, nach 1200 Bildern), dann 60 Bilder |  | – |
| seegang, brandung | Varianten | 4 (Kutschen da, Regen kein Wetter) |  | – |
| seegang, brandung | alles an | 40,97 ms je Bild (24,4 Bilder/s); Runden 42,15 / 40,97 / 40,91 |  | – |
| seegang, brandung | ohne S10 (Uferband, Nässe, Spuren, Trübungssaum, Höhe im Netz, Front, Loch) | spart 3,83 ms je Bild (Runden 5,41 / 3,28 / 3,83) → 26,9 Bilder/s; Durchgänge: Gelände +2,09; Wasser, Netz +1,38; Wasser, Scheitel des Netzes +0,25; Himmel +0,22 |  | – |
| seegang, brandung | K6: ohne S10, auch beim Übersetzen (Shader ohne den Code) | spart 4,61 ms je Bild (Runden 5,81 / 4,61 / 4,59) → 27,5 Bilder/s; Durchgänge: Gelände +2,17; Wasser, Netz +1,82; Himmel +0,31; Wasser, Scheitel des Netzes +0,25; see_schaum fein +0,13; see_stufen +0,11; Gelände, Sicht der Sonne +0,09 |  | – |
| seegang, brandung | K7 alt: Gelände und Netz überall mit dem Code von S10 (seit L8o) | spart 0,90 ms je Bild (Runden 1,36 / -0,13 / 0,90) → 25,0 Bilder/s; Durchgänge: Wasser, Netz +0,28; Gelände +0,15; Himmel +0,14 |  | – |
| seegang, westspitze | Vorlauf | Fläche bereit nach 61 Bildern, Körperfläche bereit; Messbeginn fest (40,0 s nach der Zeit des Falls, nach 1200 Bildern), dann 60 Bilder |  | – |
| seegang, westspitze | Varianten | 4 (Kutschen da, Regen kein Wetter) |  | – |
| seegang, westspitze | alles an | 43,39 ms je Bild (23,0 Bilder/s); Runden 43,39 / 43,45 / 42,44 |  | – |
| seegang, westspitze | ohne S10 (Uferband, Nässe, Spuren, Trübungssaum, Höhe im Netz, Front, Loch) | spart 5,34 ms je Bild (Runden 5,47 / 5,34 / 4,24) → 26,3 Bilder/s; Durchgänge: Gelände +2,24; Wasser, Netz +1,48; Wasser, Scheitel des Netzes +0,70; Himmel +0,26; see_stufen +0,12; see_schaum fein +0,11; Gelände, Sicht der Sonne +0,08 |  | – |
| seegang, westspitze | K6: ohne S10, auch beim Übersetzen (Shader ohne den Code) | spart 5,71 ms je Bild (Runden 5,71 / 5,96 / 4,86) → 26,5 Bilder/s; Durchgänge: Gelände +2,27; Wasser, Netz +1,97; Wasser, Scheitel des Netzes +0,71; Himmel +0,24; see_stufen +0,13; see_schaum fein +0,12; Gelände, Sicht der Sonne +0,09 |  | – |
| seegang, westspitze | K7 alt: Gelände und Netz überall mit dem Code von S10 (seit L8o) | spart -0,57 ms je Bild (Runden -0,57 / 0,35 / -1,29) → 22,8 Bilder/s; Durchgänge: Wasser, Netz -0,23 |  | – |
| seegang, bord_kutter | Vorlauf | Fläche bereit nach 61 Bildern, Körperfläche bereit; Messbeginn fest (40,0 s nach der Zeit des Falls, nach 1200 Bildern), dann 60 Bilder, an Bord (Bordkamera) |  | – |
| seegang, bord_kutter | Varianten | 4 (Kutschen da, Regen kein Wetter) |  | – |
| seegang, bord_kutter | alles an | 46,32 ms je Bild (21,6 Bilder/s); Runden 46,32 / 46,91 / 45,85 |  | – |
| seegang, bord_kutter | ohne S10 (Uferband, Nässe, Spuren, Trübungssaum, Höhe im Netz, Front, Loch) | spart 2,70 ms je Bild (Runden 2,17 / 2,70 / 3,47) → 22,9 Bilder/s; Durchgänge: Gelände +2,07; Wasser, Scheitel des Netzes +0,37; Wasser, Netz +0,31; Wasser, Spiegelung halb -0,11; see_stufen +0,09; Himmel -0,09 |  | – |
| seegang, bord_kutter | K6: ohne S10, auch beim Übersetzen (Shader ohne den Code) | spart 2,47 ms je Bild (Runden 0,99 / 4,18 / 2,47) → 22,8 Bilder/s; Durchgänge: Gelände +2,10; Wasser, Netz +0,39; Wasser, Scheitel des Netzes +0,36; Himmel -0,13; Wasser, Spiegelung halb -0,11 |  | – |
| seegang, bord_kutter | K7 alt: Gelände und Netz überall mit dem Code von S10 (seit L8o) | spart -1,13 ms je Bild (Runden -1,17 / 0,04 / -1,13) → 21,1 Bilder/s; Durchgänge: Wasser, Netz -0,36; Gelände -0,20 |  | – |
| xaver, brandung_hanswarft | Schalter bei „alles an“ | Uferband an, Nässe an, Spuren an, Trübungssaum an, Höhe im Netz an, Front an, Loch an, Sand 1,00, Windsee im Bild aus |  | – |
| xaver, brandung_hanswarft | Vorlauf | Fläche bereit nach 867 Bildern, Körperfläche bereit; Messbeginn fest (40,0 s nach der Zeit des Falls, nach 1200 Bildern), dann 60 Bilder |  | – |
| xaver, brandung_hanswarft | Varianten | 4 (Kutschen da, Regen kein Wetter) |  | – |
| xaver, brandung_hanswarft | alles an | 48,55 ms je Bild (20,6 Bilder/s); Runden 49,42 / 48,30 / 48,55 |  | – |
| xaver, brandung_hanswarft | ohne S10 (Uferband, Nässe, Spuren, Trübungssaum, Höhe im Netz, Front, Loch) | spart 0,09 ms je Bild (Runden 0,62 / -0,74 / 0,09) → 20,6 Bilder/s; Durchgänge: Gelände +1,16; Himmel -0,58; Wasser, Scheitel des Netzes +0,43; see_schaum fein -0,27; Wasser +0,24; Ausgabe -0,20; Gelände, Sicht der Sonne -0,19; Wasser, Spiegelung halb -0,17; see_stufen -0,14; Histogramm -0,12; swash_stufe -0,10 |  | – |
| xaver, brandung_hanswarft | K6: ohne S10, auch beim Übersetzen (Shader ohne den Code) | spart 0,01 ms je Bild (Runden 1,03 / 0,01 / -0,55) → 20,6 Bilder/s; Durchgänge: Gelände +1,11; Himmel -0,60; Wasser, Scheitel des Netzes +0,44; Wasser, Netz +0,38; see_schaum fein -0,30; Wasser +0,23; Ausgabe -0,20; Gelände, Sicht der Sonne -0,20; Wasser, Spiegelung halb -0,19; see_stufen -0,19; Histogramm -0,12; swash_stufe -0,10 |  | – |
| xaver, brandung_hanswarft | K7 alt: Gelände und Netz überall mit dem Code von S10 (seit L8o) | spart -0,85 ms je Bild (Runden 0,16 / -0,85 / -0,96) → 20,2 Bilder/s; Durchgänge: Wasser, Netz -0,22; Himmel -0,13; Gelände -0,13 |  | – |
| xaver, westspitze | Vorlauf | Fläche bereit nach 61 Bildern, Körperfläche bereit; Messbeginn fest (40,0 s nach der Zeit des Falls, nach 1200 Bildern), dann 60 Bilder |  | – |
| xaver, westspitze | Varianten | 4 (Kutschen da, Regen kein Wetter) |  | – |
| xaver, westspitze | alles an | 50,26 ms je Bild (19,9 Bilder/s); Runden 51,19 / 50,15 / 50,26 |  | – |
| xaver, westspitze | ohne S10 (Uferband, Nässe, Spuren, Trübungssaum, Höhe im Netz, Front, Loch) | spart 6,22 ms je Bild (Runden 6,28 / 3,89 / 6,22) → 22,7 Bilder/s; Durchgänge: Gelände +2,36; Wasser, Netz +1,97; Himmel +0,44; Wasser, Scheitel des Netzes +0,27; see_schaum fein +0,16; Gelände, Sicht der Sonne +0,09; Wasser, Spiegelung halb +0,09 |  | – |
| xaver, westspitze | K6: ohne S10, auch beim Übersetzen (Shader ohne den Code) | spart 6,74 ms je Bild (Runden 6,74 / 6,47 / 6,88) → 23,0 Bilder/s; Durchgänge: Wasser, Netz +3,22; Gelände +2,43; Himmel +0,41; Wasser, Scheitel des Netzes +0,27; see_schaum fein +0,18; Gelände, Sicht der Sonne +0,11 |  | – |
| xaver, westspitze | K7 alt: Gelände und Netz überall mit dem Code von S10 (seit L8o) | spart 0,25 ms je Bild (Runden 0,42 / -0,27 / 0,25) → 20,0 Bilder/s; Durchgänge: Wasser, Netz -0,27; Wasser, Spiegelung halb +0,16; Gelände +0,09 |  | – |
| Zusammen | ruhigsee, anleger_see | alles 36,54 ms (27,4 B/s); S10 3,96; S10 übersetzt 4,49; K7 alt 0,99; Teile von S10 zusammen 0,00 gegen S10 auf einmal 3,96 |  | – |
| Zusammen | ruhigsee, schwimmer | alles 27,42 ms (36,5 B/s); S10 1,14; S10 übersetzt 3,41; K7 alt 0,90; Teile von S10 zusammen 0,00 gegen S10 auf einmal 1,14 |  | – |
| Zusammen | ruhigsee, abend | alles 36,76 ms (27,2 B/s); S10 3,11; S10 übersetzt 3,77; K7 alt 0,70; Teile von S10 zusammen 0,00 gegen S10 auf einmal 3,11 |  | – |
| Zusammen | seegang, brandung | alles 40,97 ms (24,4 B/s); S10 3,83; S10 übersetzt 4,61; K7 alt 0,90; Teile von S10 zusammen 0,00 gegen S10 auf einmal 3,83 |  | – |
| Zusammen | seegang, westspitze | alles 43,39 ms (23,0 B/s); S10 5,34; S10 übersetzt 5,71; K7 alt -0,57; Teile von S10 zusammen 0,00 gegen S10 auf einmal 5,34 |  | – |
| Zusammen | seegang, bord_kutter | alles 46,32 ms (21,6 B/s); S10 2,70; S10 übersetzt 2,47; K7 alt -1,13; Teile von S10 zusammen 0,00 gegen S10 auf einmal 2,70 |  | – |
| Zusammen | xaver, brandung_hanswarft | alles 48,55 ms (20,6 B/s); S10 0,09; S10 übersetzt 0,01; K7 alt -0,85; Teile von S10 zusammen 0,00 gegen S10 auf einmal 0,09 |  | – |
| Zusammen | xaver, westspitze | alles 50,26 ms (19,9 B/s); S10 6,22; S10 übersetzt 6,74; K7 alt 0,25; Teile von S10 zusammen 0,00 gegen S10 auf einmal 6,22 |  | – |
| Zusammen | Kosten je Teil gemessen (Befund, keine Grenze) | 8 Ansichten | Befund | ok |
| Zusammen | Dauer der Prüfung | 1252,9 s |  | – |

Alles in Ordnung.
