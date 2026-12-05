#version 460
// ws_lippe.frag – render.wellenstudio (WS3c): die Lippe als dünne Haut aus Wasser. Spiegelung des Himmels (Fresnel),
// durchscheinend grün, wo Sonne oder heller Himmel dahinter steht (Vorwärtsstreuung), zur Spitze hin weiß aufgerissen
// (Deckung mit Rauschen, ab der halben Länge, stärker je weiter sie überschlägt) [G]. Beide Seiten sichtbar.
#include "/com/dan/render/wellenstudio/ws_gemein.glsl"
layout(location = 0) in vec3 vRel;
layout(location = 1) in vec2 vLok;
layout(location = 2) in float vS;
layout(location = 3) in float vUeber;
layout(location = 4) in float vH;
layout(location = 0) out vec4 farbe;

void main() {
    vec3 v = normalize(-vRel);
    vec3 n = normalize(cross(dFdx(vRel), dFdy(vRel)));
    if (dot(n, v) < 0.0) n = -n;
    float hgt = max(0.5, vRel.y + auge.z);
    vec3 l = hw.sonne.xyz;
    vec3 Es = sonneAm(l, hw.sonneE.rgb * hw.farbe.rgb, hgt);
    float F = fresnelW(max(dot(n, v), 0.02));
    vec3 r = reflect(-v, n);
    r.y = max(r.y, 0.005);
    vec3 Lr = ansicht(ansichtT, normalize(r), hw.sonne.w);
    // durch die Haut: Licht von hinten (Sonne vorwärts gestreut, Himmel), grün nach dem Schwebstoff
    float sb = optik.w;
    vec3 tint = mix(vec3(0.20, 0.62, 0.46), vec3(0.46, 0.50, 0.20), smoothstep(0.1, 0.6, sb));   // wie ws_wasser.frag (WS4a3)
    float vorwaerts = pow(clamp(dot(-v, l) * 0.5 + 0.5, 0.0, 1.0), 3.0);
    vec3 Lt = tint * (0.10 * Es * (0.25 + 2.0 * vorwaerts) * max(0.05, l.y) + 0.16 * himmelE(normalize(vec3(-n.x, 0.6, -n.z))));
    vec3 L = F * Lr + (1.0 - F) * Lt;
    // weiß zur Spitze: aufgerissen, mit Rauschen längs und quer
    float abst = length(vRel), fuss = max(abst * bildV.z, 0.01);
    float rn = fbmF(vLok * 2.5 + vec2(vS * 3.0, 0.0), 3, fuss * 2.5);
    float weiss = smoothstep(0.35, 0.9, vS + 0.6 * (rn - 0.45)) * smoothstep(0.1, 0.6, vUeber);
    vec3 Ef = Es * max(0.0, dot(n, l)) * 0.8 + himmelE(n);
    vec3 Lf = optik.z / L_PI * Ef * (0.9 + 0.2 * rn);
    L = mix(L, Lf, weiss);
    farbe = vec4(min(L * hw.sonneE.w, vec3(60000.0)), 1.0);
}
