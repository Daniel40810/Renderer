#version 460
// schatten.vert – render.gespann (K1): die Figuren in die Karte des Schattens von render.bau (nur Tiefe). Push: Karte k, Figur.
#include "/com/dan/render/gespann/gespann.glsl"
layout(set = 0, binding = 5, std430) readonly buffer BauW { mat4 bauM[3]; vec4 bauInfo; };
layout(push_constant) uniform Push { int k; int figur; };
layout(location = 0) out vec3 vHaar;       // seit A31: Haar, quer, 1 = Haarkarte
void main() {
    int i = gl_VertexIndex;
    vec3 n;
    vec4 hk = sch[GESPANN_VEC4 * i + 4];
    float h = sch[GESPANN_VEC4 * i + 1].w;
    vec3 r = gespannWehen(gespannHaut(i, figur, n), h, figur, sch[GESPANN_VEC4 * i].xyz, hk.w > 0.5 ? max(hk.y, 1e-4) : 0.0);
    vHaar = vec3(h, hk.x, hk.w);
    gl_Position = bauM[k] * vec4(gespannKruemmung(r), 1.0);
}
