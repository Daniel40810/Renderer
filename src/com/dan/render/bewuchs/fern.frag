#version 460
// fern.frag – render.bewuchs (seit Amrum H1): Licht auf einem fernen Gehölz aus gebackener Farbe, Normale und Himmelsanteil.
#include "/com/dan/render/bewuchs/fein.glsl"
#include "/com/dan/render/bewuchs/feinlicht.glsl"
#include "/com/dan/render/bewuchs/ferndeck.glsl"
layout(location = 0) in vec3 vRel;
layout(location = 1) in vec4 vUv;
layout(location = 2) flat in uvec4 vSchicht;
layout(location = 3) flat in vec4 vGewicht;
layout(location = 5) flat in vec4 vPflanze;
layout(location = 6) in float vWald;
layout(location = 0) out vec4 farbe;
void main() {
    vec4 c = misch(fernF, vUv, vSchicht, vGewicht), m = misch(fernN, vUv, vSchicht, vGewicht);
    vec3 n = normalize(2.0 * m.xyz - 1.0 + vec3(0.0, 1e-3, 0.0)), v = -normalize(vRel);
    n.xz = dreh(n.xz, vPflanze.x);
    float to = vPflanze.y;
    vec3 alb = c.rgb * c.rgb * vec3(0.88 + 0.24 * to, 0.90 + 0.18 * to, 0.94 + 0.10 * fract(to * 7.0));
    // Schatten der anderen: der Ort rückt um den Halbmesser der Krone zum Licht, sonst schattet das Rechteck sich selbst
    farbe = vec4(feinlicht(alb, n, n, true, m.w, vWald, vRel, vRel + bauLicht.xyz * vPflanze.z, v), 1.0);
}
