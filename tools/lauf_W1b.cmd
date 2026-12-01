@echo off
rem Wetter W1b (Wetter Werkbuch 4): Nachbesserung nach der Sichtpruefung - Bau und Pruefung wie W1.
rem Schritte: 1 Renderer clean jar (mit SPIR-V und Paketpruefung); 2 WeatherCheck (Regie, neue Regiebuecher);
rem 3 LiveCheck --netz (Beispielantworten, dann echter Abruf fuer Hooge: Open-Meteo, Bright Sky, Ortssuche);
rem 4 Bilder Schneesturm und Hagelschauer; 5 WeatherDemo live fuer Hallig Hooge (Fenster bleibt offen).
rem Ausgaben: HalligHooge\docs\status\Status_W1b.txt, W1_Live.md, W1_*.png. Erwartete Dauer: rund 4 min.
rem Die App darf laufen (der Lauf baut nur den Renderer). Netz: ja (api.open-meteo.com, api.brightsky.dev). Datenbank: nicht noetig.
setlocal EnableExtensions
chcp 65001 >nul
set "P=C:\Users\Dan40810\Documents\NetBeansProjects"
set "RE=%P%\Renderer"
set "HH=%P%\HalligHooge"
set "ST=%HH%\docs\status"
set "U=-Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8"
set "R=java %U% -cp dist\Renderer.jar"
set "ANT=ant"
where ant >nul 2>nul || set "ANT=C:\Program Files\Apache NetBeans\extide\ant\bin\ant.bat"
if not exist "%ST%" mkdir "%ST%"
set "L=%ST%\Status_W1b.txt"
>"%L%" echo Lauf W1b (Wetter: Nachbesserung), gestartet %DATE% %TIME%

pushd "%RE%"
echo [%TIME%] 1 Renderer bauen
>>"%L%" echo [%DATE% %TIME%] Start 1 Renderer bauen
call "%ANT%" -f build.xml clean jar >>"%L%" 2>&1 || goto :abbruch
>>"%L%" echo [%DATE% %TIME%] Ende 1 Renderer bauen - Exit 0

echo [%TIME%] 2 WeatherCheck
>>"%L%" echo [%DATE% %TIME%] Start 2 WeatherCheck
%R% com.dan.weather.demo.WeatherCheck >>"%L%" 2>&1
set "E2=%ERRORLEVEL%"
>>"%L%" echo [%DATE% %TIME%] Ende 2 WeatherCheck - Exit %E2%

echo [%TIME%] 3 LiveCheck mit Netz
>>"%L%" echo [%DATE% %TIME%] Start 3 LiveCheck --netz
%R% com.dan.weather.demo.LiveCheck --netz --attest "%RE%\docs\status\W1_Live.md" >>"%L%" 2>&1
set "E3=%ERRORLEVEL%"
>>"%L%" echo [%DATE% %TIME%] Ende 3 LiveCheck - Exit %E3%
if exist "%RE%\docs\status\W1_Live.md" copy /y "%RE%\docs\status\W1_Live.md" "%ST%\W1_Live.md" >nul

echo [%TIME%] 4 Bilder
>>"%L%" echo [%DATE% %TIME%] Start 4 Bilder
%R% -Djava.awt.headless=true com.dan.weather.demo.WeatherDemo --bild "%ST%\W1_Schneesturm.png" --szenario "Ein Schneesturm" >>"%L%" 2>&1
%R% -Djava.awt.headless=true com.dan.weather.demo.WeatherDemo --bild "%ST%\W1_Hagelschauer.png" --szenario "Ein Hagelschauer" >>"%L%" 2>&1
>>"%L%" echo [%DATE% %TIME%] Ende 4 Bilder

echo [%TIME%] 5 WeatherDemo live
>>"%L%" echo [%DATE% %TIME%] Start 5 WeatherDemo --live (Fenster)
start "WeatherDemo" java %U% -cp dist\Renderer.jar com.dan.weather.demo.WeatherDemo --live "Hallig Hooge"
popd
>>"%L%" echo FERTIG %DATE% %TIME% (Pruefungen Exit %E2% / %E3%)
echo Fertig. Uebersicht: %L%
timeout /t 5 >nul
goto :eof
:abbruch
>>"%L%" echo ABBRUCH %DATE% %TIME%
echo Abbruch - siehe %L%
popd
