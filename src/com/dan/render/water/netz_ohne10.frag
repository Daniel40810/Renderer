#version 460
// netz_ohne10.frag – render.water, seit K6 der Kosten (Seegang Werkbuch 129): netz.frag ohne den Code von S10 (Uferband,
// Windschatten, Trübungssaum, Front, Loch). Nur zum Messen (Wasserbild.OHNE10_LADEN, -Dkosten.ohne10=an).
#define OHNE_S10
#include "/com/dan/render/water/netz_rumpf.glsl"
