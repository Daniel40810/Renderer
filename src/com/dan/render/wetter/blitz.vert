#version 460
// blitz.vert – render.wetter (seit Wetter W2): die Bahn eines Blitzes als Bänder zum Auge gewandt, je Strecke zweimal: der
// Kanal (mindestens anderthalb Bildpunkte breit) und sein Schein (zwölffach breiter, schwach) [G]. Lagen relativ zum Auge,
// die Erdkrümmung beim Zeichnen.
layout(set = 0, binding = 0, std430) readonly buffer Kopf {
    mat4 vp;
    vec4 k;         // x 1/(2R'), y Leuchtdichte des Kanals mal Vorbelichtung, z Winkel eines Bildpunkts (rad), w Auslöschung β (1/m)
    vec4 k2;        // x Zahl der Strecken, yzw 0
};
struct Strecke { vec4 a, b; };      // a: Anfang (m), Breite (m); b: Ende (m), Anteil des Lichts
layout(set = 0, binding = 1, std430) readonly buffer Strecken { Strecke st[]; };
layout(location = 0) out vec2 vUv;
layout(location = 1) flat out vec3 vL;
layout(location = 2) flat out int vSchein;

void main() {
    int s = gl_InstanceIndex / 2, schein = gl_InstanceIndex % 2;
    if (s >= int(k2.x)) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); return; }
    Strecke S = st[s];
    int c = gl_VertexIndex % 6;
    const vec2 E[6] = vec2[](vec2(-1, 0), vec2(1, 0), vec2(1, 1), vec2(-1, 0), vec2(1, 1), vec2(-1, 1));
    vec2 q = E[c];
    vec3 a = S.a.xyz, b = S.b.xyz, m = 0.5 * (a + b);
    float d = max(length(m), 1.0);
    vec3 achse = b - a, zumAuge = -m / d;
    vec3 quer = normalize(cross(achse, zumAuge) + vec3(1e-6, 0.0, 0.0));
    float breite = max(S.a.w, k.z * d * 1.5) * (schein == 1 ? 12.0 : 1.0);
    vec3 w = mix(a, b, q.y) + quer * q.x * breite * 0.5;
    vUv = q;
    vSchein = schein;
    float licht = S.b.w * (schein == 1 ? 0.02 : 1.0) * exp(-k.w * d);
    vL = vec3(0.85, 0.88, 1.0) * k.y * licht;
    float r2 = dot(w.xz, w.xz);
    gl_Position = vp * vec4(w.x, w.y - r2 * k.x, w.z, 1.0);
}
