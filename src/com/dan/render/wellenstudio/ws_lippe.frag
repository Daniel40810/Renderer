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
    // seit WS4d (B32): Die Haut ist aufgeraut. Glatt spiegelte sie den Himmel als ebene Fläche; im Tele von Wellen 4 sah die
    // Lippe aus wie eine Platte aus Glas, nach der Walze nur oben (WSF25 A) auch blau über der Front [G]
    float abst = length(vRel), fuss = max(abst * bildV.z, 0.01);
    vec3 nr = vec3(fbmF(vLok * 3.0 + vec2(vS * 2.0, 0.0), 3, fuss * 3.0) - 0.44, 0.0, fbmF(vLok * 3.0 + vec2(5.1, vS * 2.0), 3, fuss * 3.0) - 0.44);
    n = normalize(n + 0.6 * nr);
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
    float rn = fbmF(vLok * 2.5 + vec2(vS * 3.0, 0.0), 3, fuss * 2.5);
    // seit WS4d (B32): weiß schon ab einem Fünftel der Länge und bei wenig Überschlag (vorher ab der Hälfte, Überschlag 0,1–0,6):
    // Im Foto ist die fallende Lippe bis auf den Ansatz am Kamm aufgerissen und weiß [G]
    float weiss = smoothstep(0.2, 0.8, vS + 0.6 * (rn - 0.45)) * smoothstep(0.05, 0.4, vUeber);
    // seit WS4d (B32): zur Spitze hin Löcher und ein ausgefranster Rand (die Lippe reißt in Gischt auf) statt einer
    // geschlossenen Haut mit gerader Kante; WS4d2 zeigte die weiße Lippe noch als Platte [G]
    float loch = fbmF(vLok * 6.0 + vec2(vS * 5.0, 3.3), 3, fuss * 6.0);
    if (loch < 0.75 * smoothstep(0.3, 1.0, vS)) discard;
    vec3 Ef = Es * max(0.0, dot(n, l)) * 0.8 + himmelE(n);
    vec3 Lf = optik.z / L_PI * Ef * (0.9 + 0.2 * rn);
    L = mix(L, Lf, weiss);
    farbe = vec4(min(L * hw.sonneE.w, vec3(60000.0)), 1.0);
}
