@echo off
rem Wetter W3 (Wetter Werkbuch 6): Ablage - Schema WETTER wie MDSYS, Aufzeichnung, Wiedergabe, Dateien als Ersatz.
rem Schritte: 1 Renderer clean jar (mit SPIR-V und Paketpruefung); 2 WeatherCheck, LiveCheck, AblageCheck ohne Datenbank;
rem 3 Einrichten: Zugang aus HalligHooge\db\WETTER.sql nach %%USERPROFILE%%\.wetter\wetter.properties, Skripte 01-04 als WETTER,
rem   Startdaten, Pruefung; dazu als Schema aus db.properties: lesen ueber die Synonyme, schreiben ueber WETTER_API;
rem 4 AblageCheck mit Datenbank (dasselbe wie in Dateien, dazu aus dem anderen Schema); 5 Ausgaben nach HalligHooge\docs\status;
rem 6 WetterBuehne live ueber Hooge mit Aufzeichnung (Fenster bleibt offen, zeichnet alle 5 min auf, solange es offen ist).
rem Ausgaben: HalligHooge\docs\status\Status_W3.txt, W3_AblageCheck.md, W3_AblageCheck_DB.md. Erwartete Dauer: rund 6 min.
rem Voraussetzung: der Admin hat WETTER.sql und WETTER_RECHTE.sql ausgefuehrt. Sonst meldet Schritt 3 den Grund, die Ablage
rem arbeitet dann in Dateien. Einrichten loescht nie etwas. Kein Passwort in den Ausgaben.
setlocal EnableExtensions
chcp 65001 >nul
set "P=C:\Users\Dan40810\Documents\NetBeansProjects"
set "RE=%P%\Renderer"
set "HH=%P%\HalligHooge"
set "ST=%HH%\docs\status"
set "U=-Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8"
set "CP=dist\Renderer.jar;%HH%\lib\ojdbc11.jar"
set "R=java %U% --enable-native-access=ALL-UNNAMED -Xmx8g -cp %CP%"
set "ANT=ant"
where ant >nul 2>nul || set "ANT=C:\Program Files\Apache NetBeans\extide\ant\bin\ant.bat"
if not exist "%ST%" mkdir "%ST%"
set "L=%ST%\Status_W3.txt"
>"%L%" echo Lauf W3 (Ablage, Schema WETTER), gestartet %DATE% %TIME%

pushd "%RE%"
echo [%TIME%] 1 Renderer bauen
>>"%L%" echo [%DATE% %TIME%] Start 1 Renderer bauen
call "%ANT%" -f build.xml clean jar >>"%L%" 2>&1 || goto :abbruch
>>"%L%" echo [%DATE% %TIME%] Ende 1 Renderer bauen - Exit 0

echo [%TIME%] 2 WeatherCheck, LiveCheck, AblageCheck ohne Datenbank
>>"%L%" echo [%DATE% %TIME%] Start 2 WeatherCheck
%R% com.dan.weather.demo.WeatherCheck >>"%L%" 2>&1
set "E2=%ERRORLEVEL%"
%R% com.dan.weather.demo.LiveCheck >>"%L%" 2>&1
set "E2b=%ERRORLEVEL%"
%R% com.dan.weather.demo.AblageCheck --attest "%ST%\W3_AblageCheck.md" >>"%L%" 2>&1
set "E2c=%ERRORLEVEL%"
>>"%L%" echo [%DATE% %TIME%] Ende 2 - WeatherCheck Exit %E2%, LiveCheck Exit %E2b%, AblageCheck Exit %E2c%

echo [%TIME%] 3 Schema WETTER einrichten und pruefen
>>"%L%" echo [%DATE% %TIME%] Start 3 Einrichten
%R% com.dan.weather.db.Einrichten --zugang-aus "%HH%\db\WETTER.sql" --pruefen-als "%HH%\db\db.properties" >>"%L%" 2>&1
set "E3=%ERRORLEVEL%"
>>"%L%" echo [%DATE% %TIME%] Ende 3 Einrichten - Exit %E3%

echo [%TIME%] 4 AblageCheck mit Datenbank
>>"%L%" echo [%DATE% %TIME%] Start 4 AblageCheck --db
%R% com.dan.weather.demo.AblageCheck --db --als "%HH%\db\db.properties" --attest "%ST%\W3_AblageCheck_DB.md" >>"%L%" 2>&1
set "E4=%ERRORLEVEL%"
>>"%L%" echo [%DATE% %TIME%] Ende 4 AblageCheck --db - Exit %E4%

echo [%TIME%] 5 Ausgaben
>>"%L%" echo [%DATE% %TIME%] Ende 5 Ausgaben

echo [%TIME%] 6 WetterBuehne live mit Aufzeichnung
>>"%L%" echo [%DATE% %TIME%] Start 6 WetterBuehne --wetter live --aufzeichnen ja (Fenster)
start "WetterBuehne" java %U% --enable-native-access=ALL-UNNAMED -Xmx8g -cp %CP% com.dan.lauf.demo.WetterBuehne --wetter live --aufzeichnen ja
popd
>>"%L%" echo FERTIG %DATE% %TIME% (Pruefungen Exit %E2% / %E2b% / %E2c% / %E3% / %E4%)
echo Fertig. Uebersicht: %L%
timeout /t 5 >nul
goto :eof
:abbruch
>>"%L%" echo ABBRUCH %DATE% %TIME%
echo Abbruch - siehe %L%
popd
