@echo off
rem Wetter W3c (Wetter Werkbuch 6): oeffentliche Synonyme. Einrichten zeigt die Rechte von WETTER (direkt, Rollen) und legt die
rem Synonyme an, sobald WETTER CREATE PUBLIC SYNONYM hat (in PDBORCL); sonst meldet es das fehlende Recht.
rem Schritte: 0 laufende Wetterbuehnen schliessen (protokolliert); 1 Renderer jar; 3 Einrichten (Synonyme, Pruefung, als HalligHooge);
rem 4 AblageCheck mit Datenbank; 6 WetterBuehne live ueber Hooge mit Aufzeichnung (Fenster bleibt offen).
rem Ausgaben: HalligHooge\docs\status\Status_W3c.txt, W3_AblageCheck_DB.md. Erwartete Dauer: rund 3 min. Loescht nichts in der Datenbank.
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
set "L=%ST%\Status_W3c.txt"
>"%L%" echo Lauf W3c (Ablage, oeffentliche Synonyme), gestartet %DATE% %TIME%

echo [%TIME%] 0 Wetterbuehne aus Lauf W3 schliessen
>>"%L%" echo [%DATE% %TIME%] Start 0 Wetterbuehne schliessen
powershell -NoProfile -Command "$p = @(Get-CimInstance Win32_Process | Where-Object { $_.Name -like 'java*.exe' -and $_.CommandLine -like '*com.dan.lauf.demo.WetterBuehne*' }); 'Wetterbuehnen offen: ' + $p.Count; foreach ($x in $p) { Stop-Process -Id $x.ProcessId -Force; 'geschlossen: ' + $x.ProcessId }" >>"%L%" 2>&1
timeout /t 3 >nul
pushd "%RE%"
echo [%TIME%] 1 Renderer bauen
>>"%L%" echo [%DATE% %TIME%] Start 1 Renderer bauen
call "%ANT%" -f build.xml jar >>"%L%" 2>&1 || goto :abbruch
>>"%L%" echo [%DATE% %TIME%] Ende 1 Renderer bauen - Exit 0

set "E2=-"
set "E2b=-"
set "E2c=-"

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
