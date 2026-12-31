#version 460
// fein.frag – render.bewuchs (seit Amrum H1): Zweige und Rinde. Was hier ankommt, liegt vorn (Tiefe gleich, fein_tiefe.frag).
#include "/com/dan/render/bewuchs/fein.glsl"
#include "/com/dan/render/bewuchs/feinlicht.glsl"
layout(set = 0, binding = 11) uniform sampler2DArray zweige;
layout(location = 0) in vec3 vRel;
layout(location = 1) in vec3 vN;
layout(location = 2) in vec4 vCol;
layout(location = 3) in vec2 vUv;
layout(location = 4) flat in uvec2 vFlach;
layout(location = 5) in float vWald;
layout(location = 0) out vec4 farbe;
void main() {
    bool laub = (vFlach.x & 256u) != 0u;
    vec4 t = texture(zweige, vec3(vUv, float(vFlach.x & 255u)), laub ? -0.4 : 0.0);
    vec3 v = -normalize(vRel), n = normalize(vN), n0 = n, alb;
    float ton = 2.0 * t.r;
    if (laub) {
        // was zwischen den Nadeln liegt, zeigt die verkleinerte Stufe nicht mehr: dafür das Korn
        float lod = textureQueryLod(zweige, vUv).y - 0.4;
        ton *= 1.0 + 0.55 * clamp(lod - 0.8, 0.0, 1.0) * (korn(vUv, vec2(512.0), lod, 0.37) - 0.5);
        n = normalize(n + 0.5 * (vec3(korn(floor(vUv * 14.0) / 14.0, vec2(14.0), 0.0, 0.11), korn(floor(vUv * 14.0) / 14.0, vec2(14.0), 0.0, 0.53), korn(floor(vUv * 14.0) / 14.0, vec2(14.0), 0.0, 0.79)) - 0.5));
    }
    if (laub) alb = ton * mix(vCol.rgb * (1.0 + t.b * vec3(0.90, 0.55, 0.20)), vec3(0.120, 0.095, 0.072), t.g);
    else {
        alb = ton * mix(0.72, 1.18, smoothstep(0.45, 1.05, ton)) * vCol.rgb;            // Fugen dunkler, Platten heller
        if (dot(n, v) < 0.0) n = -n;
        vec3 q = normalize(cross(abs(n.y) < 0.95 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0), n)), l = cross(n, q);
        vec2 k = 2.0 * t.gb - 1.0;
        n = normalize(n + 1.1 * (k.x * q + k.y * l));
    }
    farbe = vec4(feinlicht(alb, n, n0, laub, vCol.a, vWald, vRel, vRel, v), 1.0);
}
