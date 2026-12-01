@echo off
rem Wetter W2c (Wetter Werkbuch 5): Nachbesserung nach W2b - Wolken in 3D zerfranst, Tropfen und Flocken kraeftiger, Sonne im Nebel, Wetterbuehne in voller Groesse.
rem Schritte: 1 Renderer clean jar (mit SPIR-V und Paketpruefung); 2 WeatherCheck und LiveCheck (ohne Netz);
rem 3 WetterBildCheck: ohne Karte, Bilder W2_*.png ueber Hooge, Bildrate 1920 x 1080; 4 Ausgaben nach HalligHooge\docs\status;
rem 5 WetterBuehne mit Live-Wetter ueber Hooge (Fenster bleibt offen, zum Ansehen).
rem Ausgaben: HalligHooge\docs\status\Status_W2c.txt, W2_Wetterbild.md, W2_*.png. Erwartete Dauer: rund 5 min.
rem Die App HalligHooge darf laufen (der Lauf baut nur den Renderer). Netz: fuer Schritt 5 (Live-Wetter). Datenbank: nicht noetig.
setlocal EnableExtensions
chcp 65001 >nul
set "P=C:\Users\Dan40810\Documents\NetBeansProjects"
set "RE=%P%\Renderer"
set "HH=%P%\HalligHooge"
set "ST=%HH%\docs\status"
set "U=-Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8"
set "R=java %U% --enable-native-access=ALL-UNNAMED -Xmx8g -cp dist\Renderer.jar"
set "ANT=ant"
where ant >nul 2>nul || set "ANT=C:\Program Files\Apache NetBeans\extide\ant\bin\ant.bat"
if not exist "%ST%" mkdir "%ST%"
set "L=%ST%\Status_W2c.txt"
>"%L%" echo Lauf W2c (Wetter im Bild, Nachbesserung), gestartet %DATE% %TIME%

pushd "%RE%"
echo [%TIME%] 1 Renderer bauen
>>"%L%" echo [%DATE% %TIME%] Start 1 Renderer bauen
call "%ANT%" -f build.xml clean jar >>"%L%" 2>&1 || goto :abbruch
>>"%L%" echo [%DATE% %TIME%] Ende 1 Renderer bauen - Exit 0

echo [%TIME%] 2 WeatherCheck, LiveCheck
>>"%L%" echo [%DATE% %TIME%] Start 2 WeatherCheck
%R% com.dan.weather.demo.WeatherCheck >>"%L%" 2>&1
set "E2=%ERRORLEVEL%"
%R% com.dan.weather.demo.LiveCheck >>"%L%" 2>&1
set "E2b=%ERRORLEVEL%"
>>"%L%" echo [%DATE% %TIME%] Ende 2 WeatherCheck - Exit %E2%, LiveCheck - Exit %E2b%

echo [%TIME%] 3 WetterBildCheck (Bilder und Bildrate, einige Minuten)
>>"%L%" echo [%DATE% %TIME%] Start 3 WetterBildCheck
%R% -Djava.awt.headless=true com.dan.lauf.demo.WetterBildCheck >>"%L%" 2>&1
set "E3=%ERRORLEVEL%"
>>"%L%" echo [%DATE% %TIME%] Ende 3 WetterBildCheck - Exit %E3%

echo [%TIME%] 4 Ausgaben
if exist "%RE%\docs\status\W2_Wetterbild.md" copy /y "%RE%\docs\status\W2_Wetterbild.md" "%ST%\W2_Wetterbild.md" >nul
copy /y "%RE%\docs\status\W2_*.png" "%ST%\" >nul 2>nul
>>"%L%" echo [%DATE% %TIME%] Ende 4 Ausgaben

echo [%TIME%] 5 WetterBuehne live
>>"%L%" echo [%DATE% %TIME%] Start 5 WetterBuehne --wetter live (Fenster)
start "WetterBuehne" java %U% --enable-native-access=ALL-UNNAMED -Xmx8g -cp dist\Renderer.jar com.dan.lauf.demo.WetterBuehne --wetter live
popd
>>"%L%" echo FERTIG %DATE% %TIME% (Pruefungen Exit %E2% / %E2b% / %E3%)
echo Fertig. Uebersicht: %L%
timeout /t 5 >nul
goto :eof
:abbruch
>>"%L%" echo ABBRUCH %DATE% %TIME%
echo Abbruch - siehe %L%
popd
