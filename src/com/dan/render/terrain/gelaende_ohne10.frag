#version 460
// gelaende_ohne10.frag – render.terrain, seit K6 der Kosten (Seegang Werkbuch 129): gelaende.frag ohne den Code von S10
// (Uferband, Nässe, Spuren; core/gpu/uferband.glsl und naesse.glsl liefern, was sie ohne Feld liefern). Nur zum Messen
// (Gelaendebild.OHNE10_LADEN, -Dkosten.ohne10=an).
#define OHNE_S10
#include "/com/dan/render/terrain/gelaende_rumpf.glsl"
