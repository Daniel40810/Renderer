// niederschlag.glsl – render.wetter (seit Wetter W2): Tropfen, Flocken, Hagelkörner und Spritzer nah am Auge. Keine Teilchen im
// Speicher: Jedes ist eine Formel aus Nummer, Saat und Zeit (wie die Gischt, render.schwimmer), in Kisten um das Auge, die fest
// in der Welt liegen (der Versatz des Auges modulo der Kante kommt in double aus Java), damit die Tropfen beim Gehen stehen
// bleiben und nicht mitlaufen. Raum relativ zum Auge: x Ost, y oben, z Süd; die Erdkrümmung erst beim Zeichnen.
#include "/com/dan/core/gpu/luft.glsl"

layout(set = 0, binding = 0, std430) readonly buffer Kopf {
    mat4 vp;            // Projektion mal Ansicht (nur Drehung)
    vec4 ka;            // x 1/(2R'), y Verschluss (s), z Zeit (s, modulo 600), w Auslöschung der Luft β (1/m)
    vec4 kb;            // x Boden relativ zum Auge (m), y Winkel eines Bildpunkts (rad), z Augenhöhe über dem Boden (m), w Deckkraft
    vec4 wind;          // x Ost, y Süd (m/s), z Böe (Faktor), w Wirbel (m/s)
    vec4 menge;         // x Regen (mm/h), y Schnee (cm/h), z Hagel (0 … 1), w Λ der Tropfen (1/mm, Marshall–Palmer)
    ivec4 n;            // Grenzen der Nummern: Regen nah, + Regen mittel, + Schnee nah, + Schnee mittel
    ivec4 n2;           // + Hagel, + Spritzer, 0, 0
    vec4 kiste;         // x Kante nah (m), y Kante mittel (m), z Höhe nah (m), w Höhe mittel (m)
    vec4 versatz;       // xy Auge in der Kiste nah (Ost, Süd; m modulo Kante), zw in der Kiste mittel
    vec4 versatz2;      // xy Auge in der Kiste des Hagels (Kante 1,5 · nah), zw in der Kiste der Spritzer (Kante nah)
    vec4 licht;         // seit Wetter W4b: x Anteil der Sonne (und des Monds) unter der Wolke, aus der es fällt (e^−τ / T̄, ≤ 1)
};
layout(set = 0, binding = 1, std430) readonly buffer Werte { Himmelswerte hw; };
layout(set = 0, binding = 2) uniform sampler2D durch;
layout(set = 0, binding = 3) uniform sampler2D ansichtT;

const float N_G = 9.81;

uint nHash(uint x) {
    x ^= x >> 16u;
    x *= 0x7feb352du;
    x ^= x >> 15u;
    x *= 0x846ca68bu;
    x ^= x >> 16u;
    return x;
}
float nRnd(int i, int j) { return float(nHash(nHash(uint(i) * 16u + uint(j)) ^ 0x9e3779b9u) >> 8u) * (1.0 / 16777216.0); }
float nRndC(int i, int j, int c) { return float(nHash(nHash(uint(i) * 16u + uint(j)) ^ nHash(uint(c) + 0x51ed27u)) >> 8u) * (1.0 / 16777216.0); }

float nHg(float c, float g) { return (1.0 - g * g) / (4.0 * L_PI * pow(max(1e-4, 1.0 + g * g - 2.0 * g * c), 1.5)); }

vec3 nQuelle(vec3 l, vec3 e, float h) {
    float r = R_BOTTOM + h, q = qAus(h);
    if (trifftBoden(r, q, l.y)) return vec3(0.0);
    return e * durchlaessigkeit(durch, r, q, l.y);
}

/** Licht eines Teilchens in Blickrichtung V (cd/m², vor der Vorbelichtung): Sonne und Mond gestreut, Himmel aus fünf Richtungen. */
vec3 nLicht(vec3 V, float g, float albedo) {
    float h = max(0.5, kb.z);
    vec3 Es = nQuelle(hw.sonne.xyz, hw.sonneE.rgb * hw.farbe.rgb, h), Em = nQuelle(hw.mond.xyz, hw.mondE.rgb * hw.farbeM.rgb, h);
    vec3 Lh = (ansicht(ansichtT, vec3(0.0, 1.0, 0.0), hw.sonne.w) + ansicht(ansichtT, vec3(1.0, 0.05, 0.0), hw.sonne.w) + ansicht(ansichtT, vec3(-1.0, 0.05, 0.0), hw.sonne.w)
            + ansicht(ansichtT, vec3(0.0, 0.05, 1.0), hw.sonne.w) + ansicht(ansichtT, vec3(0.0, 0.05, -1.0), hw.sonne.w)) * 0.2;
    return albedo * (licht.x * (Es * nHg(dot(V, hw.sonne.xyz), g) + Em * nHg(dot(V, hw.mond.xyz), g)) + Lh);
}

/** Lage in einer Kiste der Kante B um das Auge (o: Auge in der Kiste), fest in der Welt: −B/2 … B/2. */
float nKiste(float x, float o, float B) { return mod(x - o, B) - 0.5 * B; }
