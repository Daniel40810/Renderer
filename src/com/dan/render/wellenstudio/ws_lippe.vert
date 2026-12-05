#version 460
// ws_lippe.vert – render.wellenstudio (WS3c): die überhängende Lippe als Band längs der Kammlinie. Je Instanz ein Stück
// zwischen Zeile j und j + 1 (Kamm m der Zeile j, in Zeile j + 1 der nächste gültige Kamm, höchstens 1,5 m daneben), je
// Stück S = 10 Abschnitte vom Kamm bis zur Spitze. Die Lippe verlässt den Kamm waagerecht nach vorn und fällt: vorwärts
// u(s) = L (s − 0,15 s³), oben v(s) = 0,12 H sin(π s) − D s³, mit L = 1,15 · Breite der Front · Überschlag und
// D = 0,85 H · Überschlag; so landet die Spitze knapp vor dem Fuß der Front, darunter bleibt die Röhre [G]. Die Fläche des
// Lösers (die Front) liegt darunter; die Lippe ist eine dünne Haut (ws_lippe.frag).
#include "/com/dan/render/wellenstudio/ws_gemein.glsl"
layout(std430, set = 0, binding = 7) readonly buffer Kamm { vec4 KA[]; };
layout(location = 0) out vec3 vRel;
layout(location = 1) out vec2 vLok;
layout(location = 2) out float vS;
layout(location = 3) out float vUeber;
layout(location = 4) out float vH;
const int M = 4, S = 10;

// seit WS4d (B32): Hat die Zeile davor (bzw. danach) keinen Kamm, endet die Lippe dort und läuft auf null aus. Vorher endete
// das Band mit gerader Kante; im Tele von Wellen 4 (Lippe auf 2 m Kamm) eine flache Platte
float hatKamm(int jj, float x) {
    if (jj < 0 || jj >= NY()) return 0.0;
    for (int k = 0; k < M; k++) {
        vec4 bk = KA[2 * (jj * M + k) + 1];
        if (bk.w > 0.5 && abs(KA[2 * (jj * M + k)].x - x) < 1.5) return 1.0;
    }
    return 0.0;
}

vec3 punkt(vec4 a, vec4 b, float zeta, float s) {
    float u = min(1.15 * a.w, 1.2 * a.z) * b.z * (s - 0.15 * s * s * s);      // seit WS3d höchstens 1,2 H weit
    float v = 0.12 * a.z * sin(3.14159265 * s) * b.z - 0.85 * a.z * b.z * s * s * s;
    vec2 l = vec2(a.x, zeta) + b.xy * u;
    return vec3(l, a.y + v);
}

void main() {
    int inst = gl_InstanceIndex, j = inst / M, m = inst % M;
    int q = gl_VertexIndex / 6, e = gl_VertexIndex % 6;
    const ivec2 E[6] = ivec2[](ivec2(0, 0), ivec2(1, 0), ivec2(1, 1), ivec2(0, 0), ivec2(1, 1), ivec2(0, 1));
    vec4 a0 = KA[2 * (j * M + m)], b0 = KA[2 * (j * M + m) + 1];
    // Partner in der nächsten Zeile
    int j1 = j + 1;
    float best = 1.5;
    int mb = -1;
    for (int k = 0; k < M; k++) {
        vec4 bk = KA[2 * (j1 * M + k) + 1];
        if (bk.w < 0.5) continue;
        float dd = abs(KA[2 * (j1 * M + k)].x - a0.x);
        if (dd < best) { best = dd; mb = k; }
    }
    if (b0.w < 0.5 || mb < 0 || j1 >= NY()) {
        gl_Position = vec4(-10.0, -10.0, -10.0, 1.0);
        vRel = vec3(0.0); vLok = vec2(0.0); vS = 0.0; vUeber = 0.0; vH = 0.0;
        return;
    }
    vec4 a1 = KA[2 * (j1 * M + mb)], b1 = KA[2 * (j1 * M + mb) + 1];
    ivec2 g = ivec2(q, 0) + E[e];
    float s = float(g.x) / float(S);
    bool zwei = g.y == 1;
    vec4 a = zwei ? a1 : a0, b = zwei ? b1 : b0;
    b.z *= zwei ? hatKamm(j1 + 1, a1.x) : hatKamm(j - 1, a0.x);
    float zeta = (float(zwei ? j1 : j) + 0.5) * gitter.w;
    vec3 p = punkt(a, b, zeta, s);
    vS = s;
    vUeber = b.z;
    vH = a.z;
    vLok = p.xy;
    vRel = weltRel(p.xy, p.z);
    gl_Position = vp * vec4(vRel, 1.0);
}
