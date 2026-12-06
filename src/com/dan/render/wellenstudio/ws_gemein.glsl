// ws_gemein.glsl – render.wellenstudio (Wellenstudio WS1–WS3): gemeinsamer Teil der Bildteile des Studios.
//
// Räume: „lokal“ ist das Gitter des Lösers (ξ längs +x zum Strand, ζ längs der Küste, m, Ursprung in der Ecke des
// Gitters); „Welt relativ“ ist der Raum der Bildmodule (relativ zum Auge, x Ost, y oben, z Süd, mit Erdkrümmung).
// Die Drehung: +ξ zeigt zum Azimut A (Grad von Nord), ex = (sin A, cos A), ey = (−cos A, sin A) in (Ost, Nord).
//
// Bindungen (gleich in allen Shadern des Moduls): 0 Kopf, 1 Feld (je Zelle vier vec4, ws_feld.comp), 2 Einzelwellen
// (je zwei vec4: (a, kx, ky, cos α), (sin α, 0, 0, 0) mit α = φ − ω t, lokal), 3 Himmel/Werte, 4 Himmel/Durchlaessigkeit,
// 5 Himmelslicht (9 Glieder), 6 Himmel/Ansicht.
#extension GL_GOOGLE_include_directive : require
#include "/com/dan/core/gpu/luft.glsl"

layout(std430, set = 0, binding = 0) readonly buffer Kopf {
    mat4 vp;             // Projektion mal Ansicht (nur Drehung)
    vec4 auge;           // ξ, ζ des Auges, Augenhöhe (m NHN), 1/(2R') für die Erdkrümmung
    vec4 achse;          // sin A, cos A, Ruhewasserspiegel s (m NHN), Modellzeit (s)
    vec4 gitter;         // nx, ny, dx, dy
    vec4 rand;           // Lx, Ly, periodisch in y (0/1), Zahl der Einzelwellen
    vec4 windV;          // Wind lokal (ξ, ζ) (m/s), U10, Faktor der kurzen Wellen
    vec4 optik;          // K des Wassers (1/m), Rrs-Faktor, Albedo des Schaums, Schwebstoff 0..1
    vec4 bildV;          // Breite, Höhe, Winkel eines Bildpunkts (rad), Zahl der Stufen
    vec4 rechtsV;        // Bild rechts (Welt)
    vec4 obenV;          // Bild oben (Welt)
    vec4 vornV;          // Blickachse (Welt); w nah
    vec4 clip;           // feinster Abstand h0 (m), Zellen je Seite einer Stufe, Tiefe des Gebiets draußen (m), Anlauf (0..1)
    vec4 sandV;          // Albedo des trockenen Sands (rgb), Stärke der Rippel
    vec4 schaumV;        // Schaum: Körnung (m), Deckung, Glanz, Durchscheinen der Kämme
    vec4 fenster;        // seit WH1: eingebettet in eine Anwendung (1/0); seit WH4 Breite des Übergangs seeseitig, an den Seiten, landwärts (m, 0: keiner)
    vec4 rinfV;          // seit WH1b: Reflexion der Säule je Kanal wie das Wasser der Anwendung, w 1 = gesetzt
    vec4 brandungV;      // seit WS4f: x Trübe der Brandung im Bild (1 an, 0 aus; WSF69 A); seit WS4g y Walze aus, z Schaumdecke aus (1; WSF72 A);
                         // seit WS4h w Lichtanteil des Schaums (0 alle; 1 Sonne vorn, 2 Sonne hinten/nach vorn, 3 Himmel vorn, 4 Himmel hinten; WSF76 A)
};
layout(std430, set = 0, binding = 1) readonly buffer Feld { vec4 FE[]; };
layout(std430, set = 0, binding = 2) readonly buffer Wellen { vec4 WE[]; };
layout(std430, set = 0, binding = 3) readonly buffer Werte { Himmelswerte hw; };
layout(set = 0, binding = 4) uniform sampler2D durch;
layout(std430, set = 0, binding = 5) readonly buffer Licht { vec4 sh[9]; };
layout(set = 0, binding = 6) uniform sampler2D ansichtT;

int NX() { return int(gitter.x); }
int NY() { return int(gitter.y); }

// ---------------------------------------------------------------- Räume
vec3 weltRel(vec2 lok, float hNHN) {
    vec2 d = lok - auge.xy;
    float ost = d.x * achse.x - d.y * achse.y, nord = d.x * achse.y + d.y * achse.x;
    vec3 r = vec3(ost, hNHN - auge.z, -nord);
    r.y -= dot(r.xz, r.xz) * auge.w;
    return r;
}
// Richtung lokal (ξ, ζ, oben) nach Welt
vec3 richtungWelt(vec3 l) {
    float ost = l.x * achse.x - l.y * achse.y, nord = l.x * achse.y + l.y * achse.x;
    return vec3(ost, l.z, -nord);
}
vec2 lokalAus(vec3 rel) {
    float ost = rel.x, nord = -rel.z;
    return auge.xy + vec2(ost * achse.x + nord * achse.y, -ost * achse.y + nord * achse.x);
}

// ---------------------------------------------------------------- Feld des Lösers
// je Zelle: A (w, z, ∂w/∂ξ, ∂w/∂ζ), B (Schaum frisch, Schaum alt, Nässe, Brechen), C (u, v, h, η_t), D (Lippe ξ, ζ, Kamm, Tal)
vec4 fe(int k, int i, int j) {
    i = clamp(i, 0, NX() - 1);
    if (rand.z > 0.5) j = (j % NY() + NY()) % NY();
    else j = clamp(j, 0, NY() - 1);
    return FE[4 * (j * NX() + i) + k];
}
vec4 bilinear(int k, vec2 lok) {
    vec2 f = vec2(lok.x / gitter.z - 0.5, lok.y / gitter.w - 0.5);
    vec2 i0 = floor(f);
    vec2 t = f - i0;
    int i = int(i0.x), j = int(i0.y);
    return mix(mix(fe(k, i, j), fe(k, i + 1, j), t.x), mix(fe(k, i, j + 1), fe(k, i + 1, j + 1), t.x), t.y);
}
vec4 catmull(vec4 a, vec4 b, vec4 c, vec4 d, float t) {
    return b + 0.5 * t * (c - a + t * (2.0 * a - 5.0 * b + 4.0 * c - d + t * (3.0 * (b - c) + d - a)));
}
vec4 bikubisch(int k, vec2 lok) {
    vec2 f = vec2(lok.x / gitter.z - 0.5, lok.y / gitter.w - 0.5);
    vec2 i0 = floor(f);
    vec2 t = f - i0;
    int i = int(i0.x), j = int(i0.y);
    vec4 r[4];
    for (int b = 0; b < 4; b++)
        r[b] = catmull(fe(k, i - 1, j + b - 1), fe(k, i, j + b - 1), fe(k, i + 1, j + b - 1), fe(k, i + 2, j + b - 1), t.x);
    return catmull(r[0], r[1], r[2], r[3], t.y);
}

bool imGebiet(vec2 lok) { return lok.x >= 0.0 && lok.x <= rand.x && (rand.z > 0.5 || (lok.y >= 0.0 && lok.y <= rand.y)); }

// Seit WH4 (Werkbuch Wellenstudio 13, WSF34 A, WSF35 A): eingebettet zeichnet die Anwendung die Fläche des Lösers mit ihrer
// Optik (render.water, Bild des Auflaufs), das Studio legt im Gitter nur darüber, was die Fläche nicht kennt. Am Rand geht die
// Fläche dort über fenster.y (seeseitig), fenster.z (an den Seiten, wo die Schwämme die Wellen auslaufen lassen) und fenster.w
// (landwärts im offenen Wasser) Meter in das Wasser der Anwendung über (swGewicht in render.water); dieselbe Gewichtung
// blendet die Auflage aus. Bis WH4 (seit WH1) zeichnete das Studio sein Wasser selbst und fiel im Band je Bildpunkt gewürfelt weg.
float randGewicht(vec2 lok) {
    float w = lok.x / max(fenster.y, 0.5);
    if (rand.z < 0.5) w = min(w, min(lok.y, rand.y - lok.y) / max(fenster.z, 0.5));
    if (fenster.w > 0.0) w = min(w, (rand.x - lok.x) / fenster.w);
    return clamp(w, 0.0, 1.0);
}

// Einzelwellen draußen (seewärts): Höhe und Gefälle, Wellen kürzer als 4 Abstände des Netzes ausgeblendet
vec3 draussen(vec2 lok, float abstand) {
    float e = 0.0;
    vec2 gr = vec2(0.0);
    int n = int(rand.w);
    for (int q = 0; q < n; q++) {
        vec4 A = WE[2 * q], Bq = WE[2 * q + 1];
        float k = length(A.yz), lam = 6.2831853 / max(k, 1e-4);
        float g = clamp(lam / (4.0 * abstand) - 1.0, 0.0, 1.0);
        if (g <= 0.0) continue;
        float ph = A.y * lok.x + A.z * lok.y;
        float c = cos(ph) * A.w - sin(ph) * Bq.x, s = sin(ph) * A.w + cos(ph) * Bq.x;
        e += g * A.x * c * clip.w;
        gr -= g * A.x * s * A.yz * clip.w;
    }
    return vec3(e, gr);
}

// Wasserspiegel (m NHN), Gefälle (lokal), Wassertiefe h; abstand = Abstand des Netzes (für die Filterung draußen)
vec4 wasser(vec2 lok, float abstand, bool fein) {
    if (lok.x < 0.0) {
        vec3 d = draussen(lok, abstand);
        // weicher Übergang in die Erzeugungszone hinein
        return vec4(achse.z + d.x, d.yz, clip.z + d.x);
    }
    if (lok.x > rand.x) return vec4(-1e4, 0.0, 0.0, 0.0);
    vec4 a = fein ? bikubisch(0, lok) : bilinear(0, lok);
    vec4 al = bilinear(0, lok);
    float h = bilinear(2, lok).z;
    return vec4(a.x, al.zw, h);
}
float boden(vec2 lok) {
    if (lok.x < 0.0) return achse.z - clip.z;
    vec2 l = vec2(min(lok.x, rand.x), lok.y);
    return bilinear(0, l).y;
}

// ---------------------------------------------------------------- Licht
vec3 sonneAm(vec3 l, vec3 e, float h) {
    float r = R_BOTTOM + h, q = qAus(h);
    if (trifftBoden(r, q, l.y)) return vec3(0.0);
    return e * durchlaessigkeit(durch, r, q, l.y);
}
void kugelY(vec3 d, out float y[9]) {
    y[0] = 0.282095;
    y[1] = 0.488603 * d.y;
    y[2] = 0.488603 * d.z;
    y[3] = 0.488603 * d.x;
    y[4] = 1.092548 * d.x * d.y;
    y[5] = 1.092548 * d.y * d.z;
    y[6] = 0.315392 * (3.0 * d.z * d.z - 1.0);
    y[7] = 1.092548 * d.x * d.z;
    y[8] = 0.546274 * (d.x * d.x - d.y * d.y);
}
vec3 himmelE(vec3 n) {
    float y[9];
    kugelY(n, y);
    const float A[9] = float[](3.14159265, 2.0943951, 2.0943951, 2.0943951, 0.78539816, 0.78539816, 0.78539816, 0.78539816, 0.78539816);
    vec3 e = vec3(0.0);
    for (int k = 0; k < 9; k++) e += A[k] * sh[k].rgb * y[k];
    return max(e, vec3(0.0));
}
float fresnelW(float ci) {
    ci = clamp(ci, 0.0, 1.0);
    float n = 1.34, st2 = (1.0 - ci * ci) / (n * n), ct = sqrt(max(0.0, 1.0 - st2));
    float rs = (ci - n * ct) / (ci + n * ct), rp = (n * ci - ct) / (n * ci + ct);
    return 0.5 * (rs * rs + rp * rp);
}

// seit WS4e (Werkbuch Wellenstudio 24, WSF67 B): Licht im Gegenlicht. Schaum und Gischt streuen stark nach vorn (Blasen,
// Henyey–Greenstein g um 0,8). wsHG: Phasenfunktion je Raumwinkel (Integral 1).
float wsHG(float c, float g) { return (1.0 - g * g) / (4.0 * L_PI * pow(max(1e-4, 1.0 + g * g - 2.0 * g * c), 1.5)); }
// Einfach gestreutes Sonnenlicht aus einer Schaumschicht, die das Licht durch die beschienene Seite n trifft und zum Auge v
// verlässt (Chandrasekhar: p(θ) μ0 / (μ0 + μ), Streuwinkel zwischen dem Weg des Lichts −l und v), je Beleuchtungsstärke der
// Sonne senkrecht zum Strahl. Hinten (Sonne hinter der Schicht vom Auge aus) ist es groß, vorn klein [G].
float wsVorne(vec3 n, vec3 v, vec3 l, float g) {
    float mu0 = max(0.0, dot(n, l)), mu = max(0.05, dot(n, v));
    return wsHG(-dot(l, v), g) * mu0 / (mu0 + mu);
}
// Durchgang durch eine Schaumschicht der Dicke d (m), diffus (Zweistrom, g 0,85: 1 / (1 + 0,1125 τ)), Streuung 150 je m
// (Blasen um 1 mm, Luftanteil rund 0,1) [G]
float wsDurchSchaum(float d) { return 1.0 / (1.0 + 0.1125 * 150.0 * max(d, 0.0)); }

// ---------------------------------------------------------------- Rauschen
float hash12(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
vec2 hash22(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * vec3(0.1031, 0.1030, 0.0973));
    q += dot(q, q.yzx + 33.33);
    return fract((q.xx + q.yz) * q.zy);
}
float wert(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1, 0)), f.x), mix(hash12(i + vec2(0, 1)), hash12(i + vec2(1, 1)), f.x), f.y);
}
float fbm(vec2 p, int o) {
    float s = 0.0, a = 0.5;
    for (int i = 0; i < o; i++) { s += a * wert(p); p = p * 2.03 + vec2(17.1, 9.7); a *= 0.5; }
    return s;
}
// seit WS1h: fbm mit Filter. Oktaven, deren Periode unter zwei Bildpunkten liegt (fp = Fuß des Bildpunkts in Einheiten
// von p), gehen weich in ihren Mittelwert über. Ohne Filter flimmerte der Schaum flach angesehen als Sprenkel und Ringe [G]
float fbmF(vec2 p, int o, float fp) {
    float s = 0.0, a = 0.5, f = 1.0;
    for (int i = 0; i < o; i++) {
        float sicht = clamp(1.0 / (2.0 * fp * f) - 1.0, 0.0, 1.0);
        s += a * mix(0.5, wert(p), sicht);
        p = p * 2.03 + vec2(17.1, 9.7); a *= 0.5; f *= 2.03;
    }
    return s;
}
// Zellrauschen (Worley): Abstand zum nächsten und zweitnächsten Punkt
vec2 worley(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    float d1 = 9.0, d2 = 9.0;
    for (int b = -1; b <= 1; b++)
        for (int a = -1; a <= 1; a++) {
            vec2 o = vec2(a, b), r = o + hash22(i + o) - f;
            float d = dot(r, r);
            if (d < d1) { d2 = d1; d1 = d; } else if (d < d2) d2 = d;
        }
    return sqrt(vec2(d1, d2));
}

// ---------------------------------------------------------------- kurze Windwellen (unter dem Gitter des Lösers)
// 40 Wellen von 5 m bis 0,12 m, Länge und Richtung je Welle gestreut (kürzere breiter um den Wind, bis ±80°), Steilheit
// a k je Welle aus dem Wind [G], tiefes Wasser mit Kapillarität. Fleckig: die Stärke wandert mit Böen (Rauschen auf 50 m).
// Ausgeblendet, was kürzer ist als 4 Bildpunkte (fuss = Größe eines Bildpunkts am Ort, m); was fehlt, geht in die
// Rauheit (Varianz der Neigung) für das Glitzern. Gibt (Höhe, Gefälle ξ, Gefälle ζ) und die Restvarianz.
// seit WS1e: der Bildpunkt ist auf dem Wasser in Blickrichtung um 1/sin(Neigung des Blicks) länger als quer dazu; je Welle
// zählt der Fuß in ihrer Richtung (blick = Blickrichtung lokal, sinG = Sinus des Winkels zwischen Blick und Fläche).
// Vorher galt der Fuß quer auch längs: kurze Wellen flach angesehen wurden unterabgetastet, Moiré in Ringen [G]
vec3 kurzA(vec2 lok, float fuss, vec2 blick, float sinG, float daempfung, out float rest) {
    float u = windV.z;
    vec2 wr = length(windV.xy) > 0.1 ? normalize(windV.xy) : vec2(1.0, 0.0);
    float boe = 0.55 + 0.9 * wert(lok * 0.02 + wr * achse.w * 0.15);
    float f = windV.w * daempfung * boe;
    float s0 = 0.018 + 0.0022 * clamp(u, 0.0, 25.0);                    // Steilheit a k je Welle [G]
    vec3 r = vec3(0.0);
    rest = 0.0;
    for (int q = 0; q < 40; q++) {
        float h1 = hash12(vec2(float(q), 3.7)), h2 = hash12(vec2(float(q), 9.1)), h3 = hash12(vec2(float(q), 1.3)), h4 = hash12(vec2(float(q), 5.9));
        float lam = 5.0 * exp2(-(float(q) + h1) / 40.0 * 5.4);
        float k = 6.2831853 / lam;
        float breite = 0.8 + 0.6 * float(q) / 39.0;
        float an = (h2 - 0.5) * 2.0 * breite;
        vec2 d = vec2(wr.x * cos(an) - wr.y * sin(an), wr.x * sin(an) + wr.y * cos(an));
        float a = f * s0 / k * (0.4 + 1.2 * h3) * max(0.15, cos(0.9 * an));
        float om = sqrt(9.81 * k + 7.4e-5 * k * k * k);
        float ph = k * dot(d, lok) - om * achse.w + 6.2831853 * h4;
        float cb = dot(d, blick);
        float fd = fuss * sqrt(max(0.0, 1.0 - cb * cb) + cb * cb / (sinG * sinG));
        float g = clamp(lam / (4.0 * fd) - 1.0, 0.0, 1.0);
        float sl = a * k;
        rest += (1.0 - g) * 0.5 * sl * sl;
        if (g <= 0.0) continue;
        r.x += g * a * sin(ph);
        r.yz += g * a * k * cos(ph) * d;
    }
    // Rauheit unter allen Wellen (Kapillaren) nach Cox und Munk, ohne den Teil, den die Wellen oben zeichnen [G]
    rest += 0.5 * (0.003 + 0.00512 * u) * 0.35 * daempfung;
    return r;
}
vec3 kurz(vec2 lok, float fuss, float daempfung, out float rest) { return kurzA(lok, fuss, vec2(1.0, 0.0), 1.0, daempfung, rest); }

// ---------------------------------------------------------------- Walze (seit WS1d)
// Das weiße, aufgewühlte Wasser auf der Front eines Brechers als Körper statt als Farbe: wo der Löser bricht (B.w, Kennedy
// mit Nachlauf) oder frischer Schaum liegt (B.x), hebt sich die Fläche um 0,08–0,4 m, klumpig; das Rauschen kocht mit der
// Zeit (zwei Lagen, 1,1 m und 0,45 m) [G]. Der Rand der Walze franst aus (Deckung mit Rauschen). Gibt (Hebung m, Deckung
// 0..1, Mulde 0..1 für den Schatten zwischen den Klumpen). Netz (ws_netz.vert) und Wasser (ws_wasser.frag) rechnen gleich.
// seit WS4h (WSF76 A): Gewicht eines Lichtanteils des Schaums (Schaumdecke, Walze, Schaum der Lippe) – alle bei brandungV.w 0,
// sonst nur der gewählte: 1 Sonne von vorn (diffus), 2 Sonne von hinten (durch den Schaum und nach vorn gestreut), 3 Himmel vorn,
// 4 Himmel hinten (durch den Schaum). Zur Messung, was den Schaum färbt
float wsAnteil(int k) { int a = int(brandungV.w + 0.5); return (a == 0 || a == k) ? 1.0 : 0.0; }

vec3 walze(vec4 B, vec2 lok) {
    // seit WH4: frischer Schaum aus Schaumkronen (B.z − 1, ws_feld.comp) hebt keine Walze; er liegt flach auf dem Wasser
    // (WH1g, WH4: auf flacher Dünung schwebten die Schaumkronen als Klumpen bis 0,45 m hoch) [G]
    float a = clamp(max(B.w, 0.6 * B.x * (1.0 - clamp(B.z - 1.0, 0.0, 1.0))), 0.0, 1.0);
    if (a < 0.02 || brandungV.y > 0.5) return vec3(0.0);                 // seit WS4g: Walze aus (Versuch, WSF72 A)
    float t = achse.w;
    float n1 = fbm(lok * 0.9 + vec2(0.0, t * 0.35), 3) / 0.875;
    float n2 = fbm(lok * 2.2 - vec2(t * 0.6, t * 0.2), 2) / 0.75;
    float k = clamp(0.65 * n1 + 0.35 * n2, 0.0, 1.0);
    float deck = smoothstep(0.12, 0.5, a + 0.55 * (k - 0.5));
    float heb = deck * (0.08 + 0.32 * a) * (0.35 + 1.3 * k);
    return vec3(heb, deck, 1.0 - k);
}
