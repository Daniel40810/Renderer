// naesse.glsl – core.gpu (seit S10c, Seegang Werkbuch 120, SF202 A): Nässe mit Gedächtnis für das Gelände. lauf.Naessefeld
// legt unter „Ufer/Naesse“ einen Puffer ab (std430, Aufbau unten): einen Kopf je Bild und je Zelle eines Felds um das Auge
// vier vec4 – das Ruhewasser η₀ zu dreizehn Zeiten zurück (−1e30: kein Wasser), die Überlaufhöhe der Senke, tan β und ein
// Gewicht (0 am Rand des Felds und wo nie Wasser war). Die Formeln stehen gleich in
// core.szene.Naesse (Java); die Prüfung (lauf.demo.NaesseCheck) vergleicht beide über lauf/demo/naesseprobe.comp.
// Vor dem Einbinden setzen: NAESSE_BINDUNG (Bindung in Satz 0); wer UFER_BINDUNG hat, bekommt den Auflauf des Uferbands
// dazu. Ohne Feld (naZeit.y = 0) liefert jede Funktion false.
//
// Ohne Zustand: Ein Ort der Höhe z ist trocken seit der jüngsten Zeit, zu der η₀ + R ≥ z war (zwischen zwei Zeiten
// linear in η₀). Der Austrittspunkt des Grundwassers fällt höchstens mit v_e = K sin β tan β / n_e (Dracos; Turner
// 1993): z_aus = max_k (η₀,k − v_e τ_k). Zwischen Ruhewasser und z_aus Sickerfläche (Glanz), darüber Kapillarsaum
// (gesättigt), darüber Trocknen mit exp(−t / T) (T nach Penman, je Bild aus dem Wetter). Schlick bleibt gesättigt und
// glänzt. In Senken eine Pfütze, deren Spiegel mit dem Versickern sinkt.

layout(set = 0, binding = NAESSE_BINDUNG, std430) readonly buffer NaessePuffer {
    vec4 naLage;      // Südwestecke der Zelle (0, 0) relativ zum Auge (Ost, Nord in m), 1 / Zelle, Zellen je Seite
    vec4 naZeit;      // Alter des Felds (s), an (1), Trocknungszeit Sand, Gras (s)
    vec4 naBoden;     // Durchlässigkeit K (m/s), nutzbare Porosität n_e, Kapillarsaum Sand, Schlick (m)
    vec4 naPfuetze;   // Pfütze hält Sand, Schlick (s); Versickern Sand, Schlick (m/s)
    vec4 naLag[4];    // die dreizehn Zeiten zurück (s); < 0: ohne Stand
    vec4 naMehr;      // frischer Film (s), Glanz auf Gras (s), 0, 0
    uvec4 naZ[];      // seit A48 (Werkbuch 123) je Zelle drei uvec4 mit 24 halben Zahlen (packHalf2x16, die erste unten):
                      // η₀ der Zeiten 0–12, Überlaufhöhe, tan β, Gewicht, Höchststand, Höchststand der letzten Tide,
                      // Auflauf R₂ am Ort, frei; ohne Wert −60000 (core.szene.Naesse.packen)
};

const float NA_NIE = -1.0e30;
const int NA_K = 13;
const float NA_FILM_UNTER = 0.05;   // m: Film auf dem Grund knapp unter dem Ruhewasser [G]
const int NA_JE = 3;                // uvec4 je Zelle (seit A48: halbe Genauigkeit; S10d: 5 vec4, S10c: 4)
const float NA_LEER = -3.0e4;       // darunter: kein Wert (Naesse.NIE_HALB)
// Seit S10d (Seegang Werkbuch 122, SF203 A): Teek-Linie und Schlickfilm wie core.szene.Naesse (TEEK_*, SCHLICKFILM*) [G]
const float NA_TEEK_BREITE = 0.7, NA_TEEK_UNRUHE = 0.6, NA_TEEK_UEBER = 0.1, NA_SCHLICKFILM = 0.55, NA_SCHLICKFILM_TIEFE = 0.25;
const float NA_TEEK_STAFFEL = 0.15;   // seit A55: zweite Linie, wo die letzte Tide so weit (m) unter dem Höchststand blieb [G]

float naLagK(int k) { return naLag[k >> 2][k & 3]; }
bool naAn() {
#ifdef OHNE_S10
    return false;                       // seit K6 (Kosten): ohne S10 übersetzt – wie ohne Feld
#endif
    return naZeit.y > 0.5;
}

// Werte des Felds am Ort: η₀ der Zeiten 0–3, 4–7, 8–11 und 12; (Überlaufhöhe, tan β, 0, Gewicht). Ohne Felder (lokale
// Reihungen kämen in den Speicher des Rechenwerks), damit es auf der Karte schnell bleibt.
struct NaOrt { vec4 e0; vec4 e1; vec4 e2; float e12; vec4 rest; float hoch; float hoch2; float r; };

// η₀ der Zeit k (0 … 12) am Ort
float naEta(NaOrt o, int k) { return k < 4 ? o.e0[k] : k < 8 ? o.e1[k - 4] : k < 12 ? o.e2[k - 8] : o.e12; }

// Feld am Ort q (Ost, Nord relativ zum Auge): η₀ der Zeiten bilinear über die Zellen, die die Zeit kennen (neu
// gewichtet); dazu (Überlaufhöhe, tan β, 0, Gewicht) über die Zellen mit Gewicht > 0. false außerhalb.
bool naFeld(vec2 q, out NaOrt o) {
    o = NaOrt(vec4(NA_NIE), vec4(NA_NIE), vec4(NA_NIE), NA_NIE, vec4(0.0), NA_NIE, NA_NIE, 0.0);
    if (!naAn()) return false;
    int n = int(naLage.w + 0.5);
    vec2 u = (q - naLage.xy) * naLage.z - 0.5;
    if (u.x < 0.0 || u.y < 0.0 || u.x >= float(n - 1) || u.y >= float(n - 1)) return false;
    ivec2 c = ivec2(floor(u));
    vec2 f = u - vec2(c);
    vec4 s0 = vec4(0.0), s1 = vec4(0.0), s2 = vec4(0.0), w0 = vec4(0.0), w1 = vec4(0.0), w2 = vec4(0.0), rs = vec4(0.0);
    float s12 = 0.0, w12 = 0.0, rw = 0.0, sh = 0.0, wh = 0.0, sh2 = 0.0, wh2 = 0.0, sr = 0.0;
    const vec4 GRENZE = vec4(NA_LEER);
    for (int m = 0; m < 4; m++) {
        ivec2 cc = c + ivec2(m & 1, m >> 1);
        int i = NA_JE * (cc.y * n + cc.x);
        uvec4 u1 = naZ[i + 1];
        vec2 tw = unpackHalf2x16(u1.w);                                  // tan β, Gewicht
        if (tw.y <= 0.0) continue;
        uvec4 u0 = naZ[i];
        uvec2 u2 = naZ[i + 2].xy;
        vec2 l12 = unpackHalf2x16(u1.z), hh = unpackHalf2x16(u2.x), rr = unpackHalf2x16(u2.y);
        vec4 a0 = vec4(unpackHalf2x16(u0.x), unpackHalf2x16(u0.y)), a1 = vec4(unpackHalf2x16(u0.z), unpackHalf2x16(u0.w));
        vec4 a2 = vec4(unpackHalf2x16(u1.x), unpackHalf2x16(u1.y)), a3 = vec4(l12, tw);
        float w = ((m & 1) == 0 ? 1.0 - f.x : f.x) * ((m >> 1) == 0 ? 1.0 - f.y : f.y);
        vec4 m0 = w * step(GRENZE, a0), m1 = w * step(GRENZE, a1), m2 = w * step(GRENZE, a2);
        s0 += m0 * max(a0, GRENZE); w0 += m0;
        s1 += m1 * max(a1, GRENZE); w1 += m1;
        s2 += m2 * max(a2, GRENZE); w2 += m2;
        float m12 = a3.x > GRENZE.x ? w : 0.0;
        s12 += m12 * max(a3.x, GRENZE.x); w12 += m12;
        rs += w * vec4(a3.y > NA_LEER ? a3.y : NA_NIE, a3.z, 0.0, a3.w);
        rw += w;
        float m4 = hh.x > NA_LEER ? w : 0.0, m5 = hh.y > NA_LEER ? w : 0.0;
        sh += m4 * max(hh.x, NA_LEER); wh += m4;
        sh2 += m5 * max(hh.y, NA_LEER); wh2 += m5;
        sr += w * rr.x;
    }
    if (rw <= 1e-6) return false;
    o.hoch = wh > 1e-6 ? sh / wh : NA_NIE;
    o.hoch2 = wh2 > 1e-6 ? sh2 / wh2 : NA_NIE;
    o.r = sr / rw;
    const vec4 EPS = vec4(1e-6);
    o.e0 = mix(vec4(NA_NIE), s0 / max(w0, EPS), greaterThan(w0, EPS));
    o.e1 = mix(vec4(NA_NIE), s1 / max(w1, EPS), greaterThan(w1, EPS));
    o.e2 = mix(vec4(NA_NIE), s2 / max(w2, EPS), greaterThan(w2, EPS));
    o.e12 = w12 > 1e-6 ? s12 / w12 : NA_NIE;
    o.rest = rs / rw;
    return true;
}

// Liegt q im Feld (ohne es zu lesen)?
// Seit L8p (Seegang Werkbuch 131, SF216 A): Reichweite von S10 im Bild (naMehr.z, m vom Auge; 0: das ganze Feld), Gewicht wie
// ufReich (uferband.glsl).
float naReich(vec2 q) {
    float R = naMehr.z;
    return R <= 0.0 ? 1.0 : 1.0 - smoothstep(0.8 * R, R, length(q));
}

bool naInnen(vec2 q) {
    if (!naAn()) return false;
    if (naMehr.z > 0.0 && dot(q, q) >= naMehr.z * naMehr.z) return false;   // seit L8p: jenseits der Reichweite
    vec2 u = (q - naLage.xy) * naLage.z - 0.5;
    float m = naLage.w - 1.5;
    return u.x >= 0.0 && u.y >= 0.0 && u.x < m && u.y < m;
}

// Seit L8e3 (A48): liegt die Höhe z am Ort q über allem, was das Feld dort nass machen oder mit Teek und Schlickfilm
// belegen kann? Ein Blick in eine Zelle (Naesse.oben, über die vier Zellen der Masche gerechnet). q muss innen liegen.
bool naDrueber(vec2 q, float z) {
    int n = int(naLage.w + 0.5);
    ivec2 c = ivec2(floor((q - naLage.xy) * naLage.z - 0.5));
    return z > unpackHalf2x16(naZ[NA_JE * (c.y * n + c.x) + 2].y).y;
}

// Auflauf R₂ des Uferbands am Ort (m), 0 ohne
float naAuflauf(vec2 q) {
#ifdef UFER_BINDUNG
    UfOrt o;
    if (!ufFeld(q, o) || o.hs < 0.005) return 0.0;
    return ufR2(o.hs, UF_G * o.tp * o.tp / UF_PI2, o.tanb);
#else
    return 0.0;
#endif
}

// Der Ort q in der Höhe z (m NHN) mit dem Anteil Watt (Sand oder Schlick, sonst Gras) und Schlick und dem Auflauf r:
// o = (Sättigung, Glanz, Pfütze 0 … 1, Gewicht des Felds); td: seit wann trocken (s). false: das Feld sagt nichts (außer
// dem Feld, oder der Ort war in den Zeiten des Felds nie nass).
bool naesseAus(NaOrt e, float z, float watt, float schlick, float r, out vec4 o, out float td);
bool naesseWerte(vec2 q, float z, float watt, float schlick, float r, out vec4 o, out float td) {
    o = vec4(0.0);
    td = 1e30;
    NaOrt e;
    if (!naFeld(q, e)) return false;
    return naesseAus(e, z, watt, schlick, r, o, td);
}

// Wie naesseWerte mit dem schon gelesenen Feld am Ort (das Gelände liest erst das Feld und den Auflauf nur, wo er zählt).
bool naesseAus(NaOrt e, float z, float watt, float schlick, float r, out vec4 o, out float td) {
    o = vec4(0.0);
    td = 1e30;
    vec4 rest = e.rest;
    float alter = naZeit.x;
    int vor = -1;
    for (int k = 0; k < NA_K; k++) {
        float lk = naLagK(k);
        if (lk < 0.0) continue;
        float lag = lk + alter, ek = naEta(e, k);
        if (ek > 0.5 * NA_NIE && ek + r >= z) {
            if (vor < 0) td = lag;
            else {
                float ev = naEta(e, vor), a = ev + r, b = ek + r, lv = naLagK(vor) + alter;
                td = ev <= 0.5 * NA_NIE || b <= a ? lag : lv + clamp((z - a) / (b - a), 0.0, 1.0) * (lag - lv);
            }
            break;
        }
        vor = k;
    }
    if (td > 1e29) return false;
    float eta0 = e.e0.x > 0.5 * NA_NIE ? e.e0.x : NA_NIE;
    // unter dem Ruhewasser: nass, ohne Glanz (dort zeichnet das Wasser; ein Glanz des Grunds ginge als Albedo in die Säule,
    // Befund L4p). Seit L8c5 (B20): bis NA_FILM_UNTER darunter ein Film, nach unten schwächer – dort zeigt das Netz in den
    // Tälern der Wellen oder an trockenen Zellen der Strömung den Grund, und er soll wie dünnes Wasser aussehen
    if (z < eta0) { o = vec4(1.0, 0.0, clamp(1.0 - (eta0 - z) / NA_FILM_UNTER, 0.0, 1.0), clamp(rest.w, 0.0, 1.0)); return true; }
    // Austrittspunkt des Grundwassers ohne Zustand
    float tb = rest.y, sb = tb * inversesqrt(1.0 + tb * tb), ve = naBoden.x * sb * tb / naBoden.y;
    float zAus = NA_NIE;
    for (int k = 0; k < NA_K; k++) {
        float lk = naLagK(k), ek = naEta(e, k);
        if (lk < 0.0 || ek <= 0.5 * NA_NIE) continue;
        zAus = max(zAus, ek - ve * (lk + alter));
    }
    float hk = mix(naBoden.z, naBoden.w, schlick);
    float kap = z < zAus + hk ? 1.0 : 0.0;
    float sick = 0.0;
    if (z < zAus && zAus > eta0) sick = 1.0 - smoothstep(0.5, 1.0, (z - eta0) / (zAus - eta0));
    float sat = max(max(kap, exp(-td / naZeit.z)), schlick);
    float gl = max(max(sick, exp(-td / naMehr.x)), 0.7 * schlick);
    float satG = exp(-td / naZeit.w), glG = exp(-td / naMehr.y);
    float pf = 0.0;
    float tp = mix(naPfuetze.x, naPfuetze.y, schlick), vv = mix(naPfuetze.z, naPfuetze.w, schlick), s = rest.x;
    if (s > z + 0.003 && s > eta0 && td < tp) pf = smoothstep(0.0, 0.01, s - vv * td - z);
    o = vec4(mix(satG, sat, watt), mix(glG, gl, watt), pf, clamp(rest.w, 0.0, 1.0));
    return true;
}

// Seit S10d (SF203 A): die Teek-Linie (Treibsel: Reet, Seegras, Tang am Höchststand) am Ort der Höhe z: Dichte 0 … 1. Die
// Linie liegt bei z_T = hT + R (hT: Höchststand der letzten 25 h, R: Auflauf jetzt), waagerecht um ± NA_TEEK_UNRUHE
// versetzt (u ∈ [0, 1): ein Rauschen längs, vom Aufrufer); Band der Breite NA_TEEK_BREITE, seewärts eine dünne Streu. Wie
// core.szene.Naesse.teek.
float naTeek(float z, float hT, float r, float tanb, float eta0, float u) {
    if (hT <= 0.5 * NA_NIE || hT < eta0 + NA_TEEK_UEBER) return 0.0;
    float tb = max(0.01, tanb), d = (z - hT - r) / tb + NA_TEEK_UNRUHE * (2.0 * u - 1.0);
    float hb = 0.5 * NA_TEEK_BREITE;
    float band = smoothstep(-hb - 0.25, -hb, d) * (1.0 - smoothstep(hb, hb + 0.25, d));
    float streu = 0.15 * smoothstep(-3.0, -hb, d) * (1.0 - smoothstep(-hb, 0.0, d));
    return max(band, streu);
}

// Seit S10d: Anteil des Schlickfilms auf Gras, das bis hT überflutet war (wie core.szene.Naesse.schlickfilm)
float naSchlickfilm(float z, float hT, float eta0, float watt) {
    if (hT <= 0.5 * NA_NIE || z <= eta0) return 0.0;
    return NA_SCHLICKFILM * (1.0 - watt) * smoothstep(0.02, NA_SCHLICKFILM_TIEFE, hT - z);
}

// Albedo nass nach Lekner und Dorf (1988) je Kanal zur Albedo trocken ρ (p = 0,475, R₁ = 0,020, n_r = 2)
vec3 naAlbedo(vec3 rho) {
    vec3 ad = 1.0 - clamp(rho, 0.0, 1.0);
    vec3 aw0 = min(vec3(1.0), 1.08 * ad), aw = (1.0 - ad) * aw0 + ad * ad;
    return 0.9796 * (1.0 - aw) * 0.525 / (1.0 - 0.475 * (1.0 - aw));
}
