#version 460
// niederschlag.frag – render.wetter (seit Wetter W2): Form und Deckung (das Licht rechnet niederschlag.vert je Teilchen).
// Streifen: quer weich (Gauß), längs mit weichen Enden; Kugel: Scheibe mit weichem Rand; Krone: ein Bogen nach oben offen.
// Ausgabe vormultipliziert, die Luft löscht nach exp(−β d) wie die Gischt.
#include "/com/dan/render/wetter/niederschlag.glsl"
layout(location = 0) in vec2 vUv;
layout(location = 1) in float vAlpha;
layout(location = 2) in vec3 vRel;
layout(location = 3) flat in int vArt;
layout(location = 4) flat in vec3 vL;
layout(location = 0) out vec4 farbe;

void main() {
    float form;
    if (vArt == 0) form = exp(-vUv.x * vUv.x * 3.0) * smoothstep(1.0, 0.6, abs(vUv.y));
    else if (vArt == 1) form = smoothstep(1.0, 0.55, length(vUv));
    else {
        float r = length(vUv * vec2(1.0, 1.6) + vec2(0.0, 0.5));
        form = exp(-pow((r - 0.75) / 0.18, 2.0)) * smoothstep(-0.7, -0.2, vUv.y);
    }
    float d = length(vRel);
    float a = min(0.97, vAlpha * form) * smoothstep(0.25, 0.8, d);
    if (a < 0.002) discard;
    farbe = vec4(vL * a, a * exp(-ka.w * d));
}
