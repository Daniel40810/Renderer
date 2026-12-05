#version 460
// ws_gelaende.frag – render.wellenstudio (WS1, WS3): Sand und Watt. Trocken hell mit Windrippeln, nass dunkler und
// glänzend (Fresnel mal Himmel, Glanz der Sonne), wie lange nass aus dem Gedächtnis (ws_feld.comp). Licht von Sonne und
// Himmel (Kugelflächenfunktionen). Ausgabe: Leuchtdichte mal Vorbelichtung.
#include "/com/dan/render/wellenstudio/ws_gemein.glsl"
layout(location = 0) in vec3 vRel;
layout(location = 1) in vec2 vLok;
layout(location = 2) in float vAbstand;
layout(location = 3) in float vTiefe;
layout(location = 4) in float vLippe;
layout(location = 0) out vec4 farbe;
void main() {
    vec2 lok = vLok;
    float fuss = max(length(dFdx(vRel)), length(dFdy(vRel)));
    // Gefälle des Bodens
    float e = max(0.25, 0.5 * vAbstand);
    float zx = (boden(lok + vec2(e, 0.0)) - boden(lok - vec2(e, 0.0))) / (2.0 * e);
    float zy = (boden(lok + vec2(0.0, e)) - boden(lok - vec2(0.0, e))) / (2.0 * e);
    // Rippel (Wellenrippel quer zum Strand, Windrippel), nur wo ein Bildpunkt kleiner ist als ein Rippel
    float rg = clamp(0.25 / (4.0 * fuss) - 1.0, 0.0, 1.0) * sandV.w;
    vec2 rp = lok * vec2(1.0, 0.35);
    float rip = sin(rp.x * 6.2831853 / 0.12 + 3.0 * fbm(lok * 0.7, 3)) ;
    zx += rg * 0.06 * rip;
    zy += rg * 0.02 * (fbm(lok * 3.0, 3) - 0.5);
    vec3 nL = normalize(vec3(-zx, -zy, 1.0));
    vec3 n = normalize(richtungWelt(nL));
    vec3 v = normalize(-vRel);
    // Nässe
    float nass = lok.x < 0.0 ? 1.0 : min(1.0, bilinear(1, vec2(min(lok.x, rand.x), lok.y)).z);   // seit WH4 ≤ 1 (z trägt im Wasser mehr)
    float zb = boden(lok);
    if (zb < achse.z) nass = 1.0;
    // Farbe: Sand mit Flecken, nass dunkler und satter
    float fl = fbm(lok * 0.15, 4), fk = fbm(lok * 2.5, 3);
    vec3 alb = sandV.rgb * (0.82 + 0.3 * fl) * (0.92 + 0.16 * fk);
    alb = mix(alb, alb * alb * 1.35, 0.35 * smoothstep(0.55, 0.75, fbm(lok * 0.05 + 3.0, 3)));    // Schlick, Muschelgrus
    vec3 albN = alb * vec3(0.52, 0.5, 0.48);
    vec3 a = mix(alb, albN, nass);
    float hgt = max(0.5, vRel.y + auge.z);
    vec3 Es = sonneAm(hw.sonne.xyz, hw.sonneE.rgb * hw.farbe.rgb, hgt);
    vec3 E = Es * max(0.0, dot(n, hw.sonne.xyz)) + himmelE(n);
    vec3 L = a / L_PI * E;
    if (nass > 0.02) {
        // nasser Sand: dünner Wasserfilm, spiegelt den Himmel (Fresnel), Glanz der Sonne (GGX, rau)
        vec3 nf = normalize(mix(n, normalize(richtungWelt(normalize(vec3(-zx * 0.3, -zy * 0.3, 1.0)))), 0.7));
        float F = fresnelW(dot(nf, v));
        vec3 r = reflect(-v, nf);
        r.y = max(r.y, 0.01);
        vec3 hv = normalize(v + hw.sonne.xyz);
        float al = 0.08, nh = max(dot(nf, hv), 0.0), d = al * al / (L_PI * pow(nh * nh * (al * al - 1.0) + 1.0, 2.0));
        float spec = F * d * 0.25 / max(dot(nf, v), 0.05);
        L = mix(L, L * (1.0 - F) + F * ansicht(ansichtT, normalize(r), hw.sonne.w) + Es * spec * max(0.0, dot(nf, hw.sonne.xyz)), nass * 0.85);
    }
    farbe = vec4(min(L * hw.sonneE.w, vec3(60000.0)), 1.0);
}
