#version 460
// schatten.vert – render.gespann (K1): die Figuren in die Karte des Schattens von render.bau (nur Tiefe). Push: Karte k, Figur.
#include "/com/dan/render/gespann/gespann.glsl"
layout(set = 0, binding = 5, std430) readonly buffer BauW { mat4 bauM[3]; vec4 bauInfo; };
layout(push_constant) uniform Push { int k; int figur; };
void main() {
    int i = gl_VertexIndex;
    vec3 n;
    vec3 r = gespannWehen(gespannHaut(i, figur, n), sch[4 * i + 1].w, figur, sch[4 * i].xyz);
    gl_Position = bauM[k] * vec4(gespannKruemmung(r), 1.0);
}
