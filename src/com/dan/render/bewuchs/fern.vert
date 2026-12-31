#version 460
// fern.vert – render.bewuchs (seit Amrum H1): ein fernes Gehölz als Rechteck mit gebackenen Ansichten (Fernbild), zum Auge gedreht; im
// Durchgang des Schattens (k ≥ 0) zur Quelle des Lichts. Push: k.
#include "/com/dan/render/bewuchs/fein.glsl"
layout(set = 0, binding = 4, std430) readonly buffer BauW { mat4 bauM[3]; vec4 bauInfo; vec4 bauTexel; vec4 bauTiefe; vec4 bauLicht; };
layout(push_constant) uniform Push { int k; };
layout(location = 0) out vec3 vRel;
layout(location = 1) out vec4 vUv;              // u v für den unteren und den oberen Winkel (u gleich): x u, y v unten, z v oben
layout(location = 2) flat out uvec4 vSchicht;   // vier Ansichten: zwei Azimute mal zwei Winkel
layout(location = 3) flat out vec4 vGewicht;
layout(location = 4) flat out uint vListe;
layout(location = 5) flat out vec4 vPflanze;    // Drehung, Ton, Halbmesser der Krone, 0
layout(location = 6) out float vWald;
invariant gl_Position;
const float WINKEL[3] = float[](0.0, 0.5235988, 1.1344640);
void main() {
    uint l = liste[gl_InstanceIndex];
    Pflanze q = pfl[l & 0xFFFFFFu];
    Zusatz z = zus[l & 0xFFFFFFu];
    Klasse c = kla[int(z.e.w + 0.5)];
    const vec2 ecken[6] = vec2[](vec2(-1.0, -1.0), vec2(1.0, -1.0), vec2(1.0, 1.0), vec2(-1.0, -1.0), vec2(1.0, 1.0), vec2(-1.0, 1.0));
    vec2 e = ecken[gl_VertexIndex];
    float hb = 0.5 * c.m.y;
    vec3 mitte = rel(q.p.xyz + vec3(q.o.x * 0.5, hb * q.s.y, q.o.y * 0.5));
    vec3 D = k >= 0 ? bauLicht.xyz : -normalize(mitte);
    vec3 L = D;
    L.xz = dreh(D.xz, -q.p.w);
    float az = atan(L.x, L.z), el = clamp(asin(clamp(L.y, -1.0, 1.0)), 0.0, 1.25);
    vec3 R = vec3(cos(az), 0.0, -sin(az)), Dl = vec3(cos(el) * sin(az), sin(el), cos(el) * cos(az)), O = cross(Dl, R);
    float hv = (cos(el) * c.m.w + sin(el) * c.m.x) * 1.01;
    vec3 p = vec3(0.0, hb, 0.0) + R * (e.x * c.m.x) + O * (e.y * hv);
    vec3 w = stelle(q, p, vec3(0.0), pow(clamp(p.y / c.m.y, 0.0, 1.0), 1.5), 0.0, false);
    vRel = rel(w);
    // Ansichten: zwei Azimute, zwei Winkel; nahe an einer Ansicht zählt nur sie
    float fa = az / 6.2831853 * 8.0;
    fa -= 8.0 * floor(fa / 8.0);
    int a0 = int(floor(fa)) % 8, a1 = (a0 + 1) % 8, h0 = el < WINKEL[1] ? 0 : 1;
    float ta = smoothstep(0.2, 0.8, fract(fa)), th = smoothstep(0.2, 0.8, (el - WINKEL[h0]) / (WINKEL[h0 + 1] - WINKEL[h0]));
    if (k >= 0) { ta = step(0.5, ta); th = step(0.5, th); }
    uint s0 = uint(c.m.z + 0.5);
    vSchicht = uvec4(s0 + uint(h0 * 8 + a0), s0 + uint(h0 * 8 + a1), s0 + uint(h0 * 8 + 8 + a0), s0 + uint(h0 * 8 + 8 + a1));
    vGewicht = vec4((1.0 - ta) * (1.0 - th), ta * (1.0 - th), (1.0 - ta) * th, ta * th);
    vUv = vec4(0.5 + 0.5 * e.x, 0.5 - 0.5 * e.y * hv / c.h[h0], 0.5 - 0.5 * e.y * hv / c.h[h0 + 1], 0.0);
    vListe = l;
    vPflanze = vec4(q.p.w, z.e.z, q.o.w, 0.0);
    vWald = mix(z.e.x, 1.0, smoothstep(0.30, 1.0, (w.y - q.p.y) / max(z.e.y, 0.5)));
    if (k >= 0) { gl_Position = bauM[k] * vec4(vRel, 1.0); return; }
    gl_Position = vp * vec4(vRel, 1.0);
    // Tiefe: das Rechteck steht im Stamm; vorgezogen, damit der Boden davor die Krone nicht abschneidet
    float d = length(mitte), vor = min(0.5 * d, q.o.w * (0.25 + 0.9 * sin(el)));
    vec4 g = vp * vec4(vRel * (1.0 - vor / d), 1.0);
    gl_Position.z = g.z * gl_Position.w / max(g.w, 1e-3);
}
