#version 460
// fern_tiefe.frag – render.bewuchs (seit Amrum H1): nur Tiefe eines fernen Gehölzes (Bild und Schatten).
#include "/com/dan/render/bewuchs/fein.glsl"
#include "/com/dan/render/bewuchs/ferndeck.glsl"
layout(location = 1) in vec4 vUv;
layout(location = 2) flat in uvec4 vSchicht;
layout(location = 3) flat in vec4 vGewicht;
layout(location = 4) flat in uint vListe;
void main() {
    float lod = textureQueryLod(fernF, vUv.xy).y;
    if (misch(fernF, vUv, vSchicht, vGewicht).a < 0.5 + 0.6 * (korn(vUv.xy, vec2(128.0, 192.0), lod, 0.0) - 0.5)) discard;
    if (!bleibt(vListe, gl_FragCoord.xy)) discard;
}
