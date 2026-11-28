@echo off
rem Kutschen Lauf K12 (HalligHooge Werkbuch 179): K1 Pferd und K2 Gespann - Bau des Renderers und beide Pruefungen.
rem Schritte: 1 Renderer clean jar (mit SPIR-V und Paketpruefung); 2 GespannCheck (ohne Grafikkarte, 61 Pruefsteine);
rem 3 GespannBildCheck (Java gleich Bild, Bilder K2_*.png zur Sichtpruefung).
rem Ausgaben: HalligHooge\docs\status\Status_K12.txt, K1_Pferd.md, K2_Bild.md, K2_*.png. Erwartete Dauer: rund 4 min.
rem Die App darf laufen (der Lauf baut nur den Renderer). Netz: keins. Datenbank: nicht noetig.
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
set "L=%ST%\Status_K12.txt"
>"%L%" echo Lauf K12 (K1 Pferd, K2 Gespann), gestartet %DATE% %TIME%

pushd "%RE%"
echo [%TIME%] 1 Renderer bauen
>>"%L%" echo [%DATE% %TIME%] Start 1 Renderer bauen
call "%ANT%" -f build.xml clean jar >>"%L%" 2>&1 || goto :abbruch
>>"%L%" echo [%DATE% %TIME%] Ende 1 Renderer bauen - Exit 0

echo [%TIME%] 2 GespannCheck
>>"%L%" echo [%DATE% %TIME%] Start 2 GespannCheck
%R% com.dan.physics.gespann.demo.GespannCheck >>"%L%" 2>&1
set "E2=%ERRORLEVEL%"
>>"%L%" echo [%DATE% %TIME%] Ende 2 GespannCheck - Exit %E2%
if exist "%RE%\docs\status\K1_Pferd.md" copy /y "%RE%\docs\status\K1_Pferd.md" "%ST%\K1_Pferd.md" >nul

echo [%TIME%] 3 GespannBildCheck
>>"%L%" echo [%DATE% %TIME%] Start 3 GespannBildCheck
%R% com.dan.lauf.demo.GespannBildCheck --breite 1280 --hoehe 720 >>"%L%" 2>&1
set "E3=%ERRORLEVEL%"
>>"%L%" echo [%DATE% %TIME%] Ende 3 GespannBildCheck - Exit %E3%
if exist "%RE%\docs\status\K2_Bild.md" copy /y "%RE%\docs\status\K2_Bild.md" "%ST%\K2_Bild.md" >nul
for %%F in ("%RE%\docs\status\K2_*.png") do copy /y "%%F" "%ST%\" >nul
popd
>>"%L%" echo FERTIG %DATE% %TIME% (Pruefungen Exit %E2% / %E3%)
echo Fertig. Uebersicht: %L%
timeout /t 5 >nul
goto :eof
:abbruch
>>"%L%" echo ABBRUCH %DATE% %TIME%
echo Abbruch - siehe %L%
popd
