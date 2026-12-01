@echo off
rem Wetter W3b (Wetter Werkbuch 6): Nachbesserung nach Lauf W3 - WETTER_API ohne private Funktion in SQL (PLS-00231),
rem Einrichten legt die oeffentlichen Synonyme vor den Startdaten an und prueft weiter, wenn die Startdaten scheitern.
rem Schritte: 0 die Wetterbuehne aus Lauf W3 schliessen (sie haelt dist\Renderer.jar); 1 Renderer clean jar;
rem 2 AblageCheck ohne Datenbank; 3 Einrichten (WETTER_API neu, Synonyme, Startdaten, Pruefung, als HalligHooge);
rem 4 AblageCheck mit Datenbank; 6 WetterBuehne live ueber Hooge mit Aufzeichnung (Fenster bleibt offen).
rem Ausgaben: HalligHooge\docs\status\Status_W3b.txt, W3_AblageCheck.md, W3_AblageCheck_DB.md. Erwartete Dauer: rund 5 min.
rem Einrichten loescht nie etwas (Tabellen von Lauf W3 bleiben, das Paket wird ersetzt). Kein Passwort in den Ausgaben.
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
set "L=%ST%\Status_W3b.txt"
>"%L%" echo Lauf W3b (Ablage, Schema WETTER, Nachbesserung), gestartet %DATE% %TIME%

echo [%TIME%] 0 Wetterbuehne aus Lauf W3 schliessen
>>"%L%" echo [%DATE% %TIME%] Start 0 Wetterbuehne schliessen
powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | Where-Object { $_.CommandLine -like '*com.dan.lauf.demo.WetterBuehne*' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force; 'geschlossen: ' + $_.ProcessId }" >>"%L%" 2>&1
timeout /t 3 >nul
pushd "%RE%"
echo [%TIME%] 1 Renderer bauen
>>"%L%" echo [%DATE% %TIME%] Start 1 Renderer bauen
call "%ANT%" -f build.xml clean jar >>"%L%" 2>&1 || goto :abbruch
>>"%L%" echo [%DATE% %TIME%] Ende 1 Renderer bauen - Exit 0

echo [%TIME%] 2 AblageCheck ohne Datenbank
>>"%L%" echo [%DATE% %TIME%] Start 2 AblageCheck
%R% com.dan.weather.demo.AblageCheck --attest "%ST%\W3_AblageCheck.md" >>"%L%" 2>&1
set "E2=%ERRORLEVEL%"
set "E2b=-"
set "E2c=%E2%"
>>"%L%" echo [%DATE% %TIME%] Ende 2 - AblageCheck Exit %E2%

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
