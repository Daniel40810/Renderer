#version 460
// gespann.frag – render.gespann (K1): Licht wie auf den Häusern und Schwimmern (Sonne und Mond mit der Durchlässigkeit der
// Luft und dem Schatten aus render.bau, Himmel und Boden aus den Kugelflächenfunktionen). Farben [G, nach den Fotos in
// HalligHooge\docs\img\Kutsche1–6]:
//   Fell: Ton der Figur; Rotschimmel als weiße Haare im Fell (feines Muster, Kopf und Beine dunkler); unten an den Beinen
//         der Behang (heller), darunter der Huf (Horn); am Maul dunkler.
//   Haar: Ton der Figur, je Strang etwas heller oder dunkler, mit schwachem Glanz. Seit A31 Haarkarten: einzelne Stränge
//         mit Durchsicht (verworfen, wo die Karte nicht deckt), innen dunkler (Eigenschatten), Glanz längs der Stränge
//         nach Kajiya und Kay (eine weiße und eine gefärbte, versetzte Spitze).
//   Leder, Metall, Lack, Glas, Gummi, Holz, Stoff: Albedo des Materials, Glanz nach Schlick.
//   Fensterband (seit K2): Pfosten und Rahmen in der Farbe des Materials, dazwischen Scheiben (Glas).
// Ausgabe: Leuchtdichte (cd/m²) mal Vorbelichtung; die Luftperspektive legt der Himmel darüber.
#include "/com/dan/render/gespann/gespann.glsl"
#include "/com/dan/render/gespann/kugel.glsl"
layout(set = 0, binding = 6, std430) readonly buffer Werte { Himmelswerte hw; };
layout(set = 0, binding = 7) uniform sampler2D durch;
layout(set = 0, binding = 8, std430) readonly buffer Licht { vec4 sh[9]; };
layout(set = 0, binding = 9) uniform sampler2D ansichtT;
#define BAU_SCHATTEN_BILD 10
#define BAU_SCHATTEN_WERTE 5
#include "/com/dan/core/gpu/bauschatten.glsl"
layout(push_constant) uniform Push { int figur; };
layout(location = 0) in vec3 vRel;
layout(location = 1) in vec3 vN;
layout(location = 2) in vec3 vRuhe;
layout(location = 3) flat in int vMat;
layout(location = 4) in float vHaar;
layout(location = 5) in vec4 vKarte;
layout(location = 0) out vec4 farbe;

vec3 sonne(vec3 l, vec3 e, float h) {
    float r = R_BOTTOM + h, q = qAus(h);
    if (trifftBoden(r, q, l.y)) return vec3(0.0);
    return e * durchlaessigkeit(durch, r, q, l.y);
}

vec3 himmelE(vec3 n) {
    float y[9];
    kugelY(n, y);
    const float A[9] = float[](3.14159265, 2.0943951, 2.0943951, 2.0943951, 0.78539816, 0.78539816, 0.78539816, 0.78539816, 0.78539816);
    vec3 e = vec3(0.0);
    for (int k = 0; k < 9; k++) e += A[k] * sh[k].rgb * y[k];
    return max(e, vec3(0.0));
}

float rauschen(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = gespannHash(i), b = gespannHash(i + vec3(1, 0, 0)), c = gespannHash(i + vec3(0, 1, 0)), d = gespannHash(i + vec3(1, 1, 0));
    float e = gespannHash(i + vec3(0, 0, 1)), g = gespannHash(i + vec3(1, 0, 1)), h = gespannHash(i + vec3(0, 1, 1)), k = gespannHash(i + vec3(1, 1, 1));
    return mix(mix(mix(a, b, f.x), mix(c, d, f.x), f.y), mix(mix(e, g, f.x), mix(h, k, f.x), f.y), f.z);
}

void main() {
    Material m = mat[vMat];
    Figur fg = fig[figur];
    vec3 n = normalize(vN), v = -normalize(vRel);
    if (dot(n, v) < 0.0) n = -n;
    float fuss = max(length(dFdx(vRel)), length(dFdy(vRel)));
    float hAuge = max(0.5, vRel.y + augeLo.w);
    int art = int(m.a.w + 0.5);
    vec3 a = m.a.rgb;
    float glanz = m.b.x;
    vec3 p = vRuhe;
    // seit A31: Haarkarte – Deckung aus Strängen, Richtung der Stränge im Raum aus den Ableitungen von (quer, Haar)
    bool karte = art == 1 && vKarte.w > 0.5;
    vec3 strangT = vec3(0.0);
    float strangId = 0.0;
    if (karte) {
        float dx = fwidth(vKarte.x) * 0.5 * HAAR_STRAENGE;
        vec3 d = haarDeckung(vKarte.x, vHaar, vKarte.y, max(dx, 1e-4));
        vec3 dp1 = dFdx(vRel), dp2 = dFdy(vRel);
        vec2 du1 = dFdx(vec2(vKarte.x, vHaar)), du2 = dFdy(vec2(vKarte.x, vHaar));
        vec3 bt = dp2 * du1.x - dp1 * du2.x;                  // Richtung, in der Haar wächst (bis auf den Maßstab)
        strangT = dot(bt, bt) > 1e-20 ? normalize(bt) : vec3(0.0, -1.0, 0.0);
        strangId = d.y;
        if (d.x < 0.5) discard;
    }
    if (art == 0) {
        // Fell
        a = fg.fell.rgb * (0.88 + 0.24 * rauschen(p * 9.0));
        float zh = m.b.y, zb = m.b.z, xm = m.b.w;
        // Rotschimmel: weiße Haare, an Kopf und Beinen weniger [G]
        float sch = fg.fell.w * (1.0 - smoothstep(xm - 0.35, xm - 0.05, p.x)) * smoothstep(0.35, 0.75, p.z);
        float fein = fuss < 0.004 ? gespannHash(floor(p * 260.0)) : 0.5;
        a = mix(a, vec3(0.62, 0.60, 0.57), sch * (fuss < 0.004 ? step(0.45, fein) * 0.9 : 0.55));
        // Maul: dunkler [G]
        a = mix(a, a * 0.45 + vec3(0.012), smoothstep(xm, xm + 0.06, p.x));
        // Behang an den Beinen, Huf
        float beh = fg.haar.w * (1.0 - smoothstep(zh + 0.02, zb, p.z)) * (0.75 + 0.25 * rauschen(p * 30.0));
        a = mix(a, vec3(0.62, 0.58, 0.52), beh);
        if (p.z < zh) a = mix(vec3(0.05, 0.042, 0.035), vec3(0.22, 0.18, 0.13), fg.haar.w * 0.6);
    } else if (art == 1 && karte) {
        // Haarkarte (seit A31) [G]: je Strang heller oder dunkler, am Ansatz und innen dunkler (Eigenschatten im Haar)
        float s = gespannHash(vec3(strangId, vKarte.y * 131.0, 11.0));
        a = fg.haar.rgb * (0.70 + 0.55 * s) * mix(1.0, 0.5, vKarte.z) * (0.8 + 0.2 * smoothstep(0.0, 0.4, vHaar));
    } else if (art == 1) {
        // Haar: je Strang etwas anders [G]
        float s = gespannHash(floor(p * vec3(30.0, 30.0, 6.0)));
        a = fg.haar.rgb * (0.75 + 0.5 * s) * (1.0 - 0.25 * vHaar);
    } else if (art == 10) {
        // Fensterband: Pfosten (8 cm) im Abstand m.b.y längs x, Rahmen oben und unten; dazwischen Scheiben [G]
        float ab = max(m.b.y, 0.3), zu = m.b.z, zo = m.b.w;
        float fx = mod(p.x, ab), pf = 0.08;
        bool pfosten = fx < pf || p.z < zu + 0.06 || p.z > zo - 0.06;
        float auf = clamp(ab / (2.0 * max(fuss, 1e-5)) - 1.0, 0.0, 1.0);
        if (!pfosten) { a = mix(a, vec3(0.02, 0.022, 0.025), auf); art = 5; glanz = 1.0; }
    } else if (art == 9) {
        // Boden (für Proben): Gras mit Flecken
        a *= 0.8 + 0.4 * rauschen(p * 0.7) * (0.8 + 0.4 * rauschen(p * 7.0));
    }
    // Licht: Sonne und Mond (mit dem Schatten der Häuser und Körper), Himmel und Boden
    float bs = bauSchatten(vRel, n);
    float bsS = bauInfo.y < 0.5 ? bs : 1.0, bsM = bauInfo.y > 0.5 ? bs : 1.0;
    vec3 Es = sonne(hw.sonne.xyz, hw.sonneE.rgb * hw.farbe.rgb, hAuge) * bsS, Em = sonne(hw.mond.xyz, hw.mondE.rgb * hw.farbeM.rgb, hAuge) * bsM;
    float ls = dot(n, hw.sonne.xyz), lm = dot(n, hw.mond.xyz);
    // Haar und Fell streuen auch etwas von hinten (Durchscheinen) [G]
    float um = art == 1 ? 0.35 : 0.0;
    vec3 E = Es * max(0.0, ls + um * max(0.0, -ls)) + Em * max(0.0, lm) + himmelE(n);
    if (karte) {
        // Kajiya und Kay: diffus nach dem Sinus zwischen Strang und Licht, halb mit der Fläche gemischt [G]
        float sTL = sqrt(max(0.0, 1.0 - pow(dot(strangT, hw.sonne.xyz), 2.0)));
        E = Es * (0.6 * max(0.0, ls + um * max(0.0, -ls)) + 0.4 * sTL) + Em * max(0.0, lm) + himmelE(n);
    }
    vec3 L = a / L_PI * E;
    if (karte) {
        // Glanz längs der Stränge: weiße Spitze und eine gefärbte, zur Wurzel verschobene [G]
        vec3 hv = normalize(hw.sonne.xyz + v);
        float tH = dot(strangT, hv);
        float s1 = pow(sqrt(max(0.0, 1.0 - (tH - 0.08) * (tH - 0.08))), 80.0), s2 = pow(sqrt(max(0.0, 1.0 - (tH + 0.12) * (tH + 0.12))), 18.0);
        L += Es * (0.06 * s1 + 0.10 * s2 * a / max(0.01, max(a.r, max(a.g, a.b)))) / L_PI * (1.0 - 0.6 * vKarte.z);
    }
    float c = clamp(dot(n, v), 0.0, 1.0);
    float F0 = art == 5 ? 0.043 : 0.04;
    float F = karte ? 0.0 : (F0 + (1.0 - F0) * pow(1.0 - c, 5.0)) * (art == 5 ? 1.0 : glanz);
    if (F > 0.0) {
        vec3 r = reflect(-v, n);
        L += F * ansicht(ansichtT, normalize(vec3(r.x, max(r.y, 0.01), r.z)), hw.sonne.w);
        float sp = pow(max(0.0, dot(r, hw.sonne.xyz)), art == 3 ? 200.0 : 60.0) * (art == 3 ? 30.0 : 6.0);
        L += F * Es * sp / L_PI * (art == 3 ? a / max(0.01, max(a.r, max(a.g, a.b))) : vec3(1.0));
    }
    farbe = vec4(min(L * hw.sonneE.w, vec3(60000.0)), 1.0);
}
