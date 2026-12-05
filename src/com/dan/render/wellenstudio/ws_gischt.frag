#version 460
// ws_gischt.frag – render.wellenstudio (WS3): ein Tropfen oder ein Fetzen Nebel; Streulicht der Sonne nach vorn betont
// (Henyey-Greenstein, g = 0,6 [G]) und Himmel, gemischt mit vormultipliziertem Alpha (wie render.brandung).
#include "/com/dan/render/wellenstudio/ws_gemein.glsl"
layout(location = 0) in vec2 vUv;
layout(location = 1) in float vAlpha;
layout(location = 2) in vec3 vRel;
layout(location = 3) in float vNebel;
layout(location = 0) out vec4 farbe;
void main() {
    float r2 = dot(vUv, vUv);
    if (r2 > 1.0 || vAlpha <= 0.0) discard;
    float a = vAlpha * (vNebel > 0.5 ? (1.0 - r2) * (1.0 - r2) : 1.0 - r2 * r2);
    vec3 v = normalize(-vRel);
    float h = max(0.5, vRel.y + auge.z);
    vec3 Es = sonneAm(hw.sonne.xyz, hw.sonneE.rgb * hw.farbe.rgb, h);
    const float g = 0.6;
    float cs = dot(hw.sonne.xyz, -v);
    float ps = (1.0 - g * g) / pow(1.0 + g * g - 2.0 * g * cs, 1.5) / (4.0 * L_PI);
    vec3 L = 0.9 * Es * ps + 0.9 * sh[0].rgb * 0.282095 * 1.2;
    farbe = vec4(min(L * hw.sonneE.w, vec3(60000.0)) * a, a);
}
