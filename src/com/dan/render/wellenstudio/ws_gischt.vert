#version 460
// ws_gischt.vert – render.wellenstudio (WS3): je Teilchen ein Viereck zum Auge (zwei Dreiecke), mindestens ein Bildpunkt
// groß (dafür weniger deckend). Teilchen aus ws_gischt.comp.
#include "/com/dan/render/wellenstudio/ws_gemein.glsl"
layout(std430, set = 0, binding = 7) readonly buffer Teilchen { vec4 T[]; };
layout(location = 0) out vec2 vUv;
layout(location = 1) out float vAlpha;
layout(location = 2) out vec3 vRel;
layout(location = 3) out float vNebel;
void main() {
    int q = gl_VertexIndex / 6, e = gl_VertexIndex % 6;
    vec4 a = T[2 * q], b = T[2 * q + 1];
    if (a.w < 0.0) { gl_Position = vec4(-10.0, -10.0, -10.0, 1.0); vAlpha = 0.0; vUv = vec2(0.0); vRel = vec3(0.0); vNebel = 0.0; return; }
    bool nebel = b.w < 0.0;
    float groesse = abs(b.w) * (nebel ? 1.0 + 0.8 * a.w : 1.0);
    vec3 rel = weltRel(a.xy, a.z);
    float px = bildV.z * length(rel), g = max(groesse, 1.2 * px);
    float leben = nebel ? 3.0 : 1.6;
    vAlpha = (groesse / g) * (groesse / g) * (1.0 - smoothstep(0.5 * leben, leben, a.w)) * smoothstep(0.0, 0.08, a.w) * (nebel ? 0.05 : 0.85);                  // Nebel seit WS1e dünner (0,05 statt 0,12)
    vAlpha *= smoothstep(1.5, 4.0, length(rel));                         // nicht direkt vor dem Auge (seit WS1c)
    const vec2 E[6] = vec2[](vec2(-1, -1), vec2(1, -1), vec2(1, 1), vec2(-1, -1), vec2(1, 1), vec2(-1, 1));
    vUv = E[e];
    vRel = rel;
    vNebel = nebel ? 1.0 : 0.0;
    gl_Position = vp * vec4(rel + (rechtsV.xyz * E[e].x + obenV.xyz * E[e].y) * g, 1.0);
}
