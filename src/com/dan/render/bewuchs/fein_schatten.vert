#version 460
// fein_schatten.vert – render.bewuchs (seit Amrum H1): nahe Gehölze (feines Netz) in die Karte k des Schattens von render.bau.
#include "/com/dan/render/bewuchs/fein.glsl"
layout(set = 0, binding = 4, std430) readonly buffer BauW { mat4 bauM[3]; vec4 bauInfo; };
layout(push_constant) uniform Push { int k; };
layout(location = 3) out vec2 vUv;
layout(location = 4) flat out uvec2 vFlach;
void main() {
    uint l = liste[gl_InstanceIndex];
    Pflanze q = pfl[l & 0xFFFFFFu];
    Scheitel s = sch[gl_VertexIndex];
    bool laub = unpackSnorm4x8(s.c.x).w > 0.5;
    vUv = unpackHalf2x16(s.c.z);
    vFlach = uvec2(s.c.w | (laub ? 256u : 0u), l);
    gl_Position = bauM[k] * vec4(rel(stelle(q, s.a.xyz, s.b.xyz, s.a.w, s.b.w, laub)), 1.0);
}
