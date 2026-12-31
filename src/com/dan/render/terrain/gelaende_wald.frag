#version 460
// gelaende_wald.frag – render.terrain (seit Amrum H1): wie gelaende.frag, dazu der Waldboden unter den feinen Gehölzen (render.bewuchs legt
// die Karte „Bewuchs/Wald“ ab): Nadelstreu, Moos und Gras statt der Kronen aus dem Luftbild, und nur das Licht, das durch die Kronen kommt.
#define MIT_WALD
#include "/com/dan/render/terrain/gelaende_rumpf.glsl"
