// fein.glsl – render.bewuchs (seit Amrum H1): die feinen Gehölze (Feinbewuchs). Raum wie bewuchs.glsl: Lage im Raum der
// Bauten, relativ zum Auge mit Erdkrümmung. Bindungen: 0 Scheitel, 1 Pflanzen, 2 Kopf, 3 Liste, 4 Bau/Schattenwerte,
// 5 Himmel/Werte, 6 Himmel/Durchlaessigkeit, 7 Himmelslicht, 8 Himmel/Ansicht, 9 Bau/Schatten, 10 Zusatz je Pflanze,
// 11 Bilder der Zweige, 12 Wetter/Werte, 13 Wetter/Wolken, 14 und 15 gebackene Ansichten (Farbe, Normale), 16 Maße der Klassen.
#include "/com/dan/core/gpu/luft.glsl"

struct Pflanze {
    vec4 p;     // x, Boden (m NHN), z, Drehung (rad)
    vec4 s;     // Streckung x, y, z, Phase des Winds
    vec4 o;     // Versatz der Krone nach x und z (m, oben voll), Höhe des Netzes (m), Halbmesser der Krone (m)
};
struct Scheitel {
    vec4 a;     // Anker auf dem Gerüst (m), Biegung 0 Fuß … 1 Spitze
    vec4 b;     // Versatz vom Anker (m), Phase
    uvec4 c;    // Normale und Teil (snorm8), Farbe (Wurzel) und Himmelsanteil (unorm8), u v (half), Schicht
};
struct Zusatz {
    vec4 e;     // Licht am Boden unter dem Bestand (0 … 1), Höhe des Bestands (m), Ton der Pflanze, Klasse
};
struct Klasse {
    vec4 m;     // halbe Breite der Ansichten (m), Höhe des Netzes (m), erste Schicht, halbe Höhe samt Zweigen (m)
    vec4 h;     // halbe Höhe der Ansichten je Winkel (m)
};

layout(set = 0, binding = 0, std430) readonly buffer SchPuffer { Scheitel sch[]; };
layout(set = 0, binding = 1, std430) readonly buffer Pflanzen { Pflanze pfl[]; };
layout(set = 0, binding = 2, std430) readonly buffer Kopf {
    mat4 vp;            // Projektion mal Ansicht (nur Drehung)
    vec4 augeHi;        // Auge im Raum der Bauten (float), w 1/(2R')
    vec4 augeLo;        // Rest des Auges, w Augenhöhe (m NHN)
    vec4 wind;          // Wind 10 m (m/s) nach x und z, Zeit (s), Böigkeit
};
layout(set = 0, binding = 3, std430) readonly buffer Liste { uint liste[]; };    // Bit 0–23 Pflanze, 24–30 Anteil, 31 Muster umgekehrt
layout(set = 0, binding = 10, std430) readonly buffer ZusatzP { Zusatz zus[]; };
layout(set = 0, binding = 16, std430) readonly buffer Klassen { Klasse kla[]; };

vec3 rel(vec3 p) {
    vec3 r = (p - augeHi.xyz) - augeLo.xyz;
    r.y -= dot(r.xz, r.xz) * augeHi.w;
    return r;
}

vec2 dreh(vec2 v, float a) { float c = cos(a), s = sin(a); return vec2(c * v.x - s * v.y, s * v.x + c * v.y); }

// Ein Punkt der Pflanze q: Anker (ungestreckt) und Versatz (behält seine Größe bis auf das Mittel der Streckung), mit Versatz
// der Krone, Drehung und Wind wie welt() in bewuchs.glsl; das Laub schwankt dazu um seinen Anker.
vec3 stelle(Pflanze q, vec3 anker, vec3 ab, float bieg, float phase, bool laub) {
    vec3 v = anker * q.s.xyz;
    float k = pow(q.s.x * q.s.y * q.s.z, 1.0 / 3.0);
    float hf = clamp(anker.y / max(q.o.z, 0.1), 0.0, 1.0);
    v += ab * clamp(k, 0.7, 1.4);
    v.xz += q.o.xy * smoothstep(0.1, 1.0, hf);
    v.xz = dreh(v.xz, q.p.w);
    vec2 w = wind.xy;
    float U = length(w);
    if (U > 0.1) {
        vec2 d = w / U;
        float t = wind.z, hoehe = anker.y * q.s.y;
        float mitte = min(0.0009 * U * U, 0.08), boe = 1.0 + wind.w * sin(0.31 * t + q.s.w * 6.283 + 0.013 * dot(q.p.xz, d));
        float schwank = 0.25 * mitte * sin(t * (1.1 + 0.4 * fract(q.s.w * 7.0)) + q.s.w * 6.283);
        v.xz += d * (mitte * boe + schwank) * hoehe * bieg;
        if (laub) {
            float r = length(ab), a = min(U, 18.0);
            float s1 = sin(t * (1.9 + phase) + phase * 40.0 + q.s.w * 20.0), s2 = sin(t * (5.3 + 2.0 * phase) + phase * 70.0);
            v += (vec3(d.x, -0.35, d.y) * (0.006 * a * (1.0 + 0.6 * s1)) + vec3(-d.y, 0.6, d.x) * 0.0022 * a * s2) * r;
        }
    }
    return q.p.xyz + v;
}

// Zufall 0 … 1 fest am Bild eines Zweigs, je Zelle rund ein Bildpunkt (lod: Stufe, seite: Texel des Bilds). Aus der Nähe ist jede Nadel
// gemalt; weiter weg franst damit der Rand aus, statt dass Zweige zu glatten Flecken zusammenlaufen.
float korn(vec2 uv, vec2 seite, float lod, float wer) {
    vec2 z = floor(uv * seite / exp2(floor(max(lod, 0.0) + 0.5)));
    vec3 q = fract(vec3(z.xyx) * 0.1031 + wer);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

// Muster gegen harte Wechsel der Stufen: bleibt der Bildpunkt? a Anteil 0 … 1, um: das Gegenstück
bool bleibt(uint l, vec2 px) {
    float a = float((l >> 24) & 127u) / 127.0;
    if (a >= 1.0) return true;
    float m = fract(52.9829189 * fract(0.06711056 * floor(px.x) + 0.00583715 * floor(px.y)));
    return (l >> 31) == 0u ? m < a : m >= 1.0 - a;
}
