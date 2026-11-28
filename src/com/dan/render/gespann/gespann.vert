#version 460
// gespann.vert – render.gespann (K1): ein Dreieck je drei Scheitel aus dem Puffer, mit Knochen; Push: Figur.
#include "/com/dan/render/gespann/gespann.glsl"
layout(push_constant) uniform Push { int figur; };
layout(location = 0) out vec3 vRel;
layout(location = 1) out vec3 vN;
layout(location = 2) out vec3 vRuhe;
layout(location = 3) flat out int vMat;
layout(location = 4) out float vHaar;
layout(location = 5) out vec4 vKarte;     // seit A31: quer, Startwert, Tiefe, 1 = Haarkarte
void main() {
    int i = gl_VertexIndex;
    vec3 n;
    vec3 r = gespannHaut(i, figur, n);
    vec4 a = sch[GESPANN_VEC4 * i];
    float h = sch[GESPANN_VEC4 * i + 1].w;
    vec4 k = sch[GESPANN_VEC4 * i + 4];
    r = gespannWehen(r, h, figur, a.xyz, k.w > 0.5 ? max(k.y, 1e-4) : 0.0);
    vRel = gespannKruemmung(r);
    vN = n;
    vRuhe = a.xyz;
    vMat = int(a.w + 0.5);
    vHaar = h;
    vKarte = k;
    gl_Position = vp * vec4(vRel, 1.0);
}
