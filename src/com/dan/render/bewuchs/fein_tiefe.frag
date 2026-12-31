#version 460
// fein_tiefe.frag – render.bewuchs (seit Amrum H1): nur Tiefe, mit den Lücken der Zweige. Das Bild zeichnet danach nur, was vorn liegt.
#include "/com/dan/render/bewuchs/fein.glsl"
layout(set = 0, binding = 11) uniform sampler2DArray zweige;
layout(location = 3) in vec2 vUv;
layout(location = 4) flat in uvec2 vFlach;
void main() {
    if ((vFlach.x & 256u) != 0u) {
        float lod = textureQueryLod(zweige, vUv).y - 0.4, s = clamp(lod - 0.8, 0.0, 1.0);
        if (texture(zweige, vec3(vUv, float(vFlach.x & 255u)), -0.4).a < 0.5 + 0.86 * s * (korn(vUv, vec2(512.0), lod, 0.0) - 0.5)) discard;
    }
    if (!bleibt(vFlach.y, gl_FragCoord.xy)) discard;
}
