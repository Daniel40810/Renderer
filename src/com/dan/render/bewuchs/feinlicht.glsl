// feinlicht.glsl – render.bewuchs (seit Amrum H1): Licht auf den feinen Gehölzen. Sonne und Mond mit der Durchlässigkeit der Luft, dem
// Schatten aus render.bau und den Wolken; Himmel und Boden aus den Kugelflächenfunktionen, gedämpft mit dem Anteil des Himmels, den die
// Stelle in der Krone sieht, und dem Licht unter dem Bestand. Nadeln und Blätter streuen das Licht um die Krone und lassen es durch [G].
#include "/com/dan/render/bewuchs/kugel.glsl"
layout(set = 0, binding = 5, std430) readonly buffer Werte { Himmelswerte hw; };
layout(set = 0, binding = 6) uniform sampler2D durch;
layout(set = 0, binding = 7, std430) readonly buffer Licht { vec4 sh[9]; };
#define BAU_SCHATTEN_BILD 9
#define BAU_SCHATTEN_WERTE 4
#include "/com/dan/core/gpu/bauschatten.glsl"
#define WETTER_WERTE 12
#define WETTER_WOLKEN 13
#include "/com/dan/core/gpu/wetter.glsl"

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

float quelle(vec3 n, vec3 l, vec3 v, bool laub, float frei) {
    float c = dot(n, l);
    if (!laub) return max(0.0, c);
    // Laub: über die Kante hinaus gestreut, dazu Durchlicht, am stärksten gegen die Sonne
    float rund = clamp((c + 0.4) / 1.4, 0.0, 1.0), gegen = max(0.0, -dot(v, l));
    return (0.80 * rund + 0.10 + 0.45 * gegen * gegen * gegen) * mix(0.35, 1.0, frei);
}

// alb Albedo, n Normale, frei Himmelsanteil in der Krone (0 … 1), wald Licht unter dem Bestand, relS Ort für den Schatten, v zum Auge
vec3 feinlicht(vec3 alb, vec3 n, vec3 vN, bool laub, float frei, float wald, vec3 rel, vec3 relS, vec3 v) {
    float h = max(0.5, rel.y + augeLo.w);
    float bs = bauSchatten(relS, laub ? bauLicht.xyz : n);
    float bsM = (bauInfo.y > 0.5 ? bs : 1.0) * wetterSonne(rel, hw.mond.xyz);
    vec3 Es0 = sonne(hw.sonne.xyz, hw.sonneE.rgb * hw.farbe.rgb, h) * wetterSonne(rel, hw.sonne.xyz);
    vec3 Es = Es0 * (bauInfo.y < 0.5 ? bs : 1.0), Em = sonne(hw.mond.xyz, hw.mondE.rgb * hw.farbeM.rgb, h) * bsM;
    float offen = mix(0.10, 1.0, frei) * wald;
    vec3 himmel = laub ? 0.75 * himmelE(n) + 0.35 * himmelE(-n) : himmelE(n);
    // Sonne, die im Laub gestreut wird: ein paar Prozent kommen auch im Schatten der Kronen an, grünlich [G]
    himmel += Es0 * vec3(0.045, 0.055, 0.030) * max(0.2, hw.sonne.y) / max(0.25, wald);
    vec3 E = Es * quelle(n, hw.sonne.xyz, v, laub, frei) + Em * quelle(n, hw.mond.xyz, v, laub, frei) + himmel * offen * mix(vec3(0.82, 1.0, 0.74), vec3(1.0), wald);      // unter dem Laub ist das Licht grünlich
    alb = mix(alb, vec3(0.86), wetterSchneeHalm(rel, vN, laub) * smoothstep(0.1, 0.6, offen));
    return min(alb / L_PI * E * hw.sonneE.w, vec3(60000.0));
}
