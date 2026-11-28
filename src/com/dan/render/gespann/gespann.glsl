// gespann.glsl – render.gespann (K1, HalligHooge Werkbuch 179): Pferde und Wagen mit Knochen. Raum wie render.bau: relativ
// zum Auge, x Ost, y oben, z Süd, mit Erdkrümmung (Senkung r²/2R'). Die Netze liegen in Ruhe im Raum ihres Körpers
// (physics.gespann.Gespannbau); je Figur eine Folge von Knochen, je Knochen eine Matrix von der Ruhe in den Raum relativ
// zum Auge, je Bild auf dem Prozessor in double gerechnet (Lage des Körpers mal Haltung des Knochens). Ein Scheitel liegt
// bei Σ w_j M_{b_j} p (lineares Mischen, wie Skelett.haut in Java).
//
// Bindungen (Bild, Schatten, Probe): 0 Scheitel, 1 Material, 2 Kopf, 3 Knochen, 4 Figuren; im Bild und Schatten 5
// Bau/Schattenwerte; nur im Bild: 6 Himmel/Werte, 7 Himmel/Durchlaessigkeit, 8 Himmelslicht, 9 Himmel/Ansicht,
// 10 Bau/Schatten.
#include "/com/dan/core/gpu/luft.glsl"

struct Material {
    vec4 a;     // Albedo R G B (linear), Art (0 Fell, 1 Haar, 2 Leder, 3 Metall, 4 Lack, 5 Glas, 6 Gummi, 7 Holz, 8 Stoff, 9 Boden, 10 Fensterband)
    vec4 b;     // Glanz 0 … 1, drei Werte je Art (Fell: Höhe bis zum Huf, Höhe bis zum Ende des Behangs, x des Mauls; Fensterband: Abstand der Pfosten, Unter- und Oberkante)
};
struct Figur {
    vec4 a;     // erster Knochen, Teil, Wehen (0 … 1), Startwert
    vec4 fell;  // Fell R G B (linear), Anteil weißer Haare (Schimmel)
    vec4 haar;  // Haar R G B, Behang weiß 0 … 1
    vec4 frei;
};

layout(set = 0, binding = 0, std430) readonly buffer Scheitel { vec4 sch[]; };   // je Scheitel 5 vec4: Lage + Material, Normale + Haar, Knochen, Gewichte, Haarkarte (seit A31: quer, Startwert, Tiefe, 1 = Karte)
#define GESPANN_VEC4 5
layout(set = 0, binding = 1, std430) readonly buffer Materialien { Material mat[]; };
layout(set = 0, binding = 2, std430) readonly buffer Kopf {
    mat4 vp;            // Projektion mal Ansicht (nur Drehung)
    vec4 augeHi;        // w 1/(2R')
    vec4 augeLo;        // w Augenhöhe (m NHN)
    vec4 wind;          // Wind in 10 m (x Ost, y 0, z Süd; m/s), w Zeit (s)
};
layout(set = 0, binding = 3, std430) readonly buffer Knochen { mat4 kn[]; };
layout(set = 0, binding = 4, std430) readonly buffer Figuren { Figur fig[]; };

float gespannHash(vec3 p) {
    vec3 q = fract(p * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

// Lage des Scheitels i der Figur f relativ zum Auge (ohne Erdkrümmung); n: Normale im Raum.
vec3 gespannHaut(int i, int f, out vec3 n) {
    vec4 a = sch[GESPANN_VEC4 * i], b = sch[GESPANN_VEC4 * i + 1], c = sch[GESPANN_VEC4 * i + 2], w = sch[GESPANN_VEC4 * i + 3];
    int o = int(fig[f].a.x + 0.5);
    mat4 m = w.x * kn[o + int(c.x + 0.5)] + w.y * kn[o + int(c.y + 0.5)] + w.z * kn[o + int(c.z + 0.5)] + w.w * kn[o + int(c.w + 0.5)];
    n = mat3(m) * b.xyz;
    return (m * vec4(a.xyz, 1.0)).xyz;
}

// Haar weht im Wind [G]: Auslenkung wächst zur Spitze (h²), in Windrichtung, mit Böen aus zwei Frequenzen je Strang.
// Seit A31 hat eine Haarkarte einen Startwert (karte > 0): Sie bewegt sich als Ganzes, nicht je Scheitel.
vec3 gespannWehen(vec3 r, float h, int f, vec3 ruhe, float karte) {
    if (h <= 0.0) return r;
    float s = length(wind.xz);
    float wehen = fig[f].a.z;
    float phase = 6.2831853 * (karte > 0.0 ? fract(karte * 7.31 + fig[f].a.w * 0.618) : gespannHash(floor(ruhe * 40.0) + fig[f].a.w));
    float t = wind.w;
    float b = 0.6 + 0.25 * sin(t * (5.0 + 0.3 * s) + phase) + 0.15 * sin(t * 11.0 + 2.0 * phase);
    vec3 d = s > 0.1 ? vec3(wind.x, 0.0, wind.z) / s : vec3(0.0);
    float a = h * h * (0.012 * min(s, 20.0) * b + 0.01 * wehen * sin(t * 3.1 + phase));
    return r + d * a * min(s, 15.0) / 10.0 + vec3(0.0, -0.3 * a, 0.0);
}

// mit Erdkrümmung
vec3 gespannKruemmung(vec3 r) {
    r.y -= dot(r.xz, r.xz) * augeHi.w;
    return r;
}

// Seit A31: Deckung einer Haarkarte aus einzelnen Strängen [G]. q: quer (−1 … 1), h: vom Ansatz (0) zur Spitze (1),
// karte: Startwert. Ergebnis: x Deckung (0 … 1), y Nummer des Strangs (für die Farbe), z mittlere Deckung (ohne Stränge).
// Die Stränge werden zur Spitze dünner und enden einzeln; zum Rand der Karte hin werden es weniger. Sind die Stränge
// feiner als ein Bildpunkt (dx: Breite eines Bildpunkts in Strängen), gilt ihr Mittel: kein Flimmern in der Ferne.
const float HAAR_STRAENGE = 12.0;
vec3 haarDeckung(float q, float h, float karte, float dx) {
    float x = (q * 0.5 + 0.5) * HAAR_STRAENGE + 0.35 * sin(h * 7.0 + karte * 40.0);
    float id = floor(x), f = fract(x);
    float r1 = gespannHash(vec3(id, karte * 131.0, 7.0)), r2 = gespannHash(vec3(id, karte * 131.0, 3.0));
    float ende = 0.72 + 0.28 * r1;
    float dicke = mix(0.6, 0.25, smoothstep(0.0, ende, h)) * (0.7 + 0.6 * r2);
    float strang = (1.0 - smoothstep(0.5 * dicke - dx, 0.5 * dicke + dx, abs(f - 0.5))) * (1.0 - smoothstep(ende - 0.04, ende, h));
    float rand = 1.0 - smoothstep(0.7, 1.0, abs(q));
    float mittel = 0.66 * rand * (1.0 - smoothstep(0.6, 1.0, h));
    float aufgeloest = clamp(1.8 - 2.2 * dx, 0.0, 1.0);
    return vec3(mix(mittel, strang * rand, aufgeloest), id, mittel);
}
