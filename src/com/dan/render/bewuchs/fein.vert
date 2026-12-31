#version 460
// fein.vert – render.bewuchs (seit Amrum H1): ein Gehölz aus dem feinen Netz. Dieselbe Lage in Tiefe und Bild (invariant).
#include "/com/dan/render/bewuchs/fein.glsl"
layout(location = 0) out vec3 vRel;
layout(location = 1) out vec3 vN;
layout(location = 2) out vec4 vCol;         // Farbe, Himmelsanteil
layout(location = 3) out vec2 vUv;
layout(location = 4) flat out uvec2 vFlach; // Schicht mit Teil (Bit 8), Eintrag der Liste
layout(location = 5) out float vWald;
invariant gl_Position;
void main() {
    uint l = liste[gl_InstanceIndex];
    Pflanze q = pfl[l & 0xFFFFFFu];
    Zusatz z = zus[l & 0xFFFFFFu];
    Scheitel s = sch[gl_VertexIndex];
    vec4 n = unpackSnorm4x8(s.c.x), c = unpackUnorm4x8(s.c.y);
    bool laub = n.w > 0.5;
    vec3 w = stelle(q, s.a.xyz, s.b.xyz, s.a.w, s.b.w, laub);
    vRel = rel(w);
    n.xz = dreh(n.xz, q.p.w);
    vN = n.xyz;
    vCol = vec4(c.rgb * c.rgb * (laub ? vec3(0.88 + 0.24 * z.e.z, 0.90 + 0.18 * z.e.z, 0.94 + 0.10 * fract(z.e.z * 7.0)) : vec3(0.9 + 0.2 * fract(z.e.z * 5.0))), c.a);
    vUv = unpackHalf2x16(s.c.z);
    vFlach = uvec2(s.c.w | (laub ? 256u : 0u), l);
    vWald = mix(z.e.x, 1.0, smoothstep(0.30, 1.0, (w.y - q.p.y) / max(z.e.y, 0.5)));
    gl_Position = vp * vec4(vRel, 1.0);
}
