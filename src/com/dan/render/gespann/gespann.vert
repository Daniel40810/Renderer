#version 460
// gespann.vert – render.gespann (K1): ein Dreieck je drei Scheitel aus dem Puffer, mit Knochen; Push: Figur.
#include "/com/dan/render/gespann/gespann.glsl"
layout(push_constant) uniform Push { int figur; };
layout(location = 0) out vec3 vRel;
layout(location = 1) out vec3 vN;
layout(location = 2) out vec3 vRuhe;
layout(location = 3) flat out int vMat;
layout(location = 4) out float vHaar;
void main() {
    int i = gl_VertexIndex;
    vec3 n;
    vec3 r = gespannHaut(i, figur, n);
    vec4 a = sch[4 * i];
    float h = sch[4 * i + 1].w;
    r = gespannWehen(r, h, figur, a.xyz);
    vRel = gespannKruemmung(r);
    vN = n;
    vRuhe = a.xyz;
    vMat = int(a.w + 0.5);
    vHaar = h;
    gl_Position = vp * vec4(vRel, 1.0);
}
