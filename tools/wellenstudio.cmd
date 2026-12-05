@echo off
rem Wellenstudio (Werkbuch Wellenstudio 1, WS1): startet das Studio aus dist\Renderer.jar. Referenzfotos aus
rem ..\HalligHooge\docs\img\referenz (die Fotos aus docs\img als echtes PNG; dort sind es WebP-Dateien), Standbilder und Videos nach ..\HalligHooge\docs\status\wellenstudio.
rem Gitter: -Dstudio.nx, -Dstudio.ny (Zellen, Vorgabe 512) und -Dstudio.dx (m, Vorgabe 1).
setlocal
cd /d "%~dp0.."
start "Wellenstudio" javaw -Dstdout.encoding=UTF-8 --enable-native-access=ALL-UNNAMED -Xmx6g -cp dist\Renderer.jar com.dan.lauf.demo.WellenstudioApp "%~dp0..\..\HalligHooge\docs\img\referenz" "%~dp0..\..\HalligHooge\docs\status\wellenstudio"
