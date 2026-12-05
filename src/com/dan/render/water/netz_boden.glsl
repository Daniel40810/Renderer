// netz_boden.glsl – render.water, seit S10d-0 (Seegang Werkbuch 122, A46): die Höhe des Grunds für netz.comp aus der
// Clipmap des Geländes (render.terrain.Gelaendebild legt sie unter „Gelaende/Daten“ und „Gelaende/Stufen“ ab). Aufbau wie
// render/terrain/gelaende.glsl: Daten je Ebene und Stufe ein Ring T × T (Ebene 0: Höhe m NHN), Stufen hinter einem Kopf
// von Gelaendebild.KOPF = 320 Bytes (mat4 und 16 vec4) je 48 Bytes (Index des Scheitels (0, 0), Lage relativ zum Auge und
// Zelle, Rechteck der feineren). Ohne Gelände (ghKopf.z = 0 Stufen) gibt ghHoehe KEIN_GRUND.
layout(set = 0, binding = NETZ_BODEN_DATEN, std430) readonly buffer GhDaten { float ghD[]; };
struct GhStufe { ivec4 idx; vec4 geo; vec4 innen; };
layout(set = 0, binding = NETZ_BODEN_STUFEN, std430) readonly buffer GhStufen {
    mat4 ghVp;
    vec4 ghAuge;        // Augenhöhe, 1/(2 R'), T, M
    vec4 ghLc;          // Zahl der Stufen, …
    vec4 ghRest[14];
    GhStufe ghSt[];
};
const float KEIN_GRUND = -1.0e9;

int ghRing(int i, int t) { return i - t * int(floor(float(i) / float(t))); }

float ghWert(int L, int i, int j) {
    int t = int(ghAuge.z);
    return ghD[(L * t + ghRing(j, t)) * t + ghRing(i, t)];
}

// Höhe (m NHN) an einem Ort relativ zum Auge (x Ost, z Süd) aus der feinsten Stufe, die ihn innen hat (bilinear, wie
// gelaende.glsl hoeheBei ab Stufe 0); KEIN_GRUND außerhalb oder ohne Gelände.
float ghHoehe(vec2 xz) {
    int m = int(ghAuge.w), lc = int(ghLc.x);
    if (lc <= 0 || int(ghAuge.z) <= 0) return KEIN_GRUND;
    for (int L = 0; L < lc; L++) {
        GhStufe s = ghSt[L];
        vec2 u = (xz - s.geo.xy) / s.geo.z;
        if (u.x < 1.0 || u.y < 1.0 || u.x > float(m - 3) || u.y > float(m - 3)) continue;
        ivec2 p = ivec2(floor(u));
        vec2 f = u - vec2(p);
        int i = s.idx.x + p.x, j = s.idx.y + p.y;
        float a = ghWert(L, i, j), b = ghWert(L, i + 1, j), c = ghWert(L, i, j + 1), e = ghWert(L, i + 1, j + 1);
        return mix(mix(a, b, f.x), mix(c, e, f.x), f.y);
    }
    return KEIN_GRUND;
}
