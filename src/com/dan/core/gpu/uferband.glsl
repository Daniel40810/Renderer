// uferband.glsl – core.gpu (seit S10b, Seegang Werkbuch 119): das Uferband für Gelände und Wasser. lauf.Uferfeld legt
// unter „Ufer/Band“ einen Puffer ab (std430, Aufbau unten): einen Kopf je Bild und je Zelle eines Felds um das Auge zwei
// vec4 – Ruhewasser η₀ (landwärts gefüllt), Sperrhöhe (die niedrigste Höhe, über die das Wasser den Ort erreicht),
// Neigung tan β und Normale n̂ (seewärts) des geglätteten Geländes, Hs und Tp am Ufer. Die Formeln stehen gleich in
// core.szene.Uferband (Java); die Prüfung (lauf.demo.UferbandCheck) vergleicht beide über lauf/demo/uferprobe.comp.
// Vor dem Einbinden setzen: UFER_BINDUNG (Bindung in Satz 0). Ohne Feld (ufN.z = 0) liefert jede Funktion false oder 0.
// Seit K3 der Kosten (Seegang Werkbuch 129, SF213 A): ufFeld merkt sich je Bildpunkt den letzten Ort und seine Werte
// (Schalter ufN.w Bit 0, Uferband.K3); Wasser und Gelände fragen denselben Ort bis zu dreimal (Walzen, Trübungssaum,
// Gewicht; Zunge, Flocken). Seit K6: mit OHNE_S10 (nur zum Messen übersetzt) liefern ufFeld, ufSchutz und ufLoch, was sie
// ohne Feld liefern – der Code dahinter fällt beim Übersetzen weg.
//
// Ereignismodell (zustandslos, je Ort und Zeit geschlossen gerechnet):
//  - Perioden in Klassen T_c = T₀ Q^c; ein Ort mischt die zwei Klassen um sein Tp, je Ereignis gewürfelt (die Rate
//    der Ereignisse geht stetig über). Phase am Ufer φ = ω t − k₀ d̂·P_L mit der Wellenzahl im tiefen Wasser k₀ = ω²/g
//    und der Laufrichtung d̂ draußen: längs eines geraden Ufers ist k sin θ nach Snellius erhalten, also gilt die
//    Phase längs der Linie ohne Brechung zu rechnen. P_L: der Ort, quer zur Linie auf sie geschoben.
//  - Höhe je Ereignis und Glied längs des Ufers (1,5 L₀) nach Rayleigh: H = Hs/2 · |g| mit zwei Normalverteilten, die
//    zwischen den Gliedern normiert gemischt werden (bleiben normalverteilt; die Kämme sind kurz).
//  - Auflauf R = c_R R₂ √(H/Hs) mit R₂ nach Stockdon u. a. (2006) auf flachen Ufern und EurOtop (2018) auf steilen
//    (gemischt zwischen tan β 0,08 und 0,2 [G]); c_R = (ln 50 / 2)^(−1/4), damit 2 % der Ereignisse R₂ überschreiten.
//  - Zunge (Shen und Meyer 1963): die Front steigt ballistisch, u₀ = √(2 g R), Dauer 2 u₀ / (g sin β), höchstens
//    κ T [G]; aufwärts der Anteil p [G], als Parabel. Dicke hinter der Front die Spitze nach Ritter im mitbeschleunigten
//    System (h = s² / (9 g cos β t²), s längs der Böschung), höchstens die Walze, die abklingt [G].
//  - Brandung: die Walze läuft vom Brechpunkt (h_b = H / γ_b) als Bore mit √(g h) ein und erreicht die Tiefe h₀ um
//    2 √h₀ / (√g tan β) vor der Linie; dahinter frischer Schaum, der abklingt [G]. γ_b mit dem auflandigen Wind
//    kleiner, mit ablandigem größer [G].
// Raum: Orte relativ zum Auge als (Ost, Nord) in m; Höhen in m NHN.

const int UF_KLASSEN = 12;
layout(set = 0, binding = UFER_BINDUNG, std430) readonly buffer UferbandPuffer {
    ivec4 ufN;                // nx, ny, 1 = gesetzt, 0
    vec4 ufLage;              // Südwestecke der Zelle (0, 0) relativ zum Auge (Ost, Nord in m), Zelle (m), 1 / Zelle
    vec4 ufRicht;             // Laufrichtung der Wellen draußen d̂ (Ost, Nord), Wind U₁₀ (Ost, Nord in m/s, wohin)
    vec4 ufMehr;              // Zeit (s, modulo 4096, für die Muster), Ost und Nord des Auges modulo 4096 m, 0
    ivec4 ufK[UF_KLASSEN];    // je Klasse: Ereignis n₀ und Glied j₀ am Auge (ganz), 0, 0
    vec4 ufP[UF_KLASSEN];     // je Klasse: Phase am Auge (rad, 0 … 2π), Rest der Längslage in Gliedern (0 … 1), 0, 0
    vec4 ufZ[];               // je Zelle zwei: (η₀, Sperre, tan β (≤ 0: ungültig), Hs), (n̂ Ost, n̂ Nord, Tp, Hs ohne Richtung)
};

const float UF_G = 9.81, UF_PI2 = 6.28318530718;
const float UF_T0 = 1.0, UF_Q = 1.25;            // Perioden der Klassen (s) [G]
const float UF_SEG = 1.5;                        // Länge eines Glieds längs des Ufers in L₀ [G]
const float UF_C_R = 0.845649;                   // (ln 50 / 2)^(−1/4)
const float UF_P = 0.4;                          // Anteil des Auflaufs an der Dauer [G]
const float UF_KAPPA = 5.0;                      // längste Dauer in Perioden [G]
const float UF_X_MAX = 30.0;                     // weitester Lauf waagerecht (m) [G]
const float UF_H_BORE = 0.4;                     // Walze an der Linie in H [G]
const float UF_TAU_ZUNGE = 1.5, UF_TAU_SPITZE = 4.0, UF_TAU_GLANZ = 4.0, UF_TAU_SURF = 3.0;   // s [G]; Brandung: min(T, 3 s)
const float UF_TANB_MIN = 0.003, UF_TANB_MAX = 1.5;
const float UF_X_SURF = 400.0;                   // weitester Versatz seewärts auf die Linie (m)
const int UF_LAND = 6, UF_HUELLE = 8, UF_VOR = 5;   // Ereignisse an Land, für die Hülle, voraus in der Brandung

// Seit L8p (Seegang Werkbuch 131, SF216 A): Reichweite von S10 im Bild (ufMehr.w, m vom Auge; 0: das ganze Feld). Gewicht
// 1 bis 0,8 R, darüber weich bis 0 bei R [G]. Das Loch (ufLoch) gilt weiter überall.
float ufReich(vec2 q) {
    float R = ufMehr.w;
    return R <= 0.0 ? 1.0 : 1.0 - smoothstep(0.8 * R, R, length(q));
}

// Seit S10d (Seegang Werkbuch 122, SF204 A): der Windschatten U/U₀ am Ort (hinter den Zellen des Felds, vier je vec4;
// lauf.Uferfeld.schutz), bilinear zwischen den Zellmitten; 1 außerhalb oder ohne Feld.
float ufSchutz(vec2 q) {
#ifdef OHNE_S10
    return 1.0;
#endif
    if (ufN.z == 0) return 1.0;
    float wR = ufReich(q);                                              // seit L8p: Reichweite
    if (wR <= 0.0) return 1.0;
    vec2 u = (q - ufLage.xy) * ufLage.w - 0.5;
    int nx = ufN.x, ny = ufN.y;
    if (u.x < 0.0 || u.y < 0.0 || u.x >= float(nx - 1) || u.y >= float(ny - 1)) return 1.0;
    ivec2 c = ivec2(floor(u));
    vec2 f = u - vec2(c);
    int b = 2 * nx * ny;
    float s = 0.0;
    for (int k = 0; k < 4; k++) {
        int id = (c.y + (k >> 1)) * nx + c.x + (k & 1);
        float w = ((k & 1) == 0 ? 1.0 - f.x : f.x) * ((k >> 1) == 0 ? 1.0 - f.y : f.y);
        s += w * ufZ[b + (id >> 2)][id & 3];
    }
    return wR >= 1.0 ? s : mix(1.0, s, wR);
}

// Seit L8h (Seegang Werkbuch 124): der Spiegel im Loch am Ort (hinter dem Windschatten, vier je vec4; Uferband.loch):
// bilinear über die Zellen, die die Flut unter dem Spiegel erreicht, wenn sie mindestens die Hälfte tragen; sonst KEIN_LOCH.
const float UF_KEIN_LOCH = -1.0e30;
float ufLoch(vec2 q) {
#ifdef OHNE_S10
    return UF_KEIN_LOCH;
#endif
    if (ufN.z == 0) return UF_KEIN_LOCH;
    vec2 u = (q - ufLage.xy) * ufLage.w - 0.5;
    int nx = ufN.x, ny = ufN.y;
    if (u.x < 0.0 || u.y < 0.0 || u.x >= float(nx - 1) || u.y >= float(ny - 1)) return UF_KEIN_LOCH;
    ivec2 c = ivec2(floor(u));
    vec2 f = u - vec2(c);
    int b = 2 * nx * ny + (nx * ny) / 4;
    float s = 0.0, w = 0.0;
    for (int k = 0; k < 4; k++) {
        int id = (c.y + (k >> 1)) * nx + c.x + (k & 1);
        float v = ufZ[b + (id >> 2)][id & 3];
        if (v <= 0.5 * UF_KEIN_LOCH) continue;
        float g = ((k & 1) == 0 ? 1.0 - f.x : f.x) * ((k >> 1) == 0 ? 1.0 - f.y : f.y);
        s += g * v;
        w += g;
    }
    return w >= 0.5 ? s / w : UF_KEIN_LOCH;
}

// Seit S10d: Faktor der Varianz der Kräusel im Windschatten (Wind der Szene U): Cox und Munk beim Wind s·U gegen U, unter
// 1,5 m/s keine Kräusel (wie die Katzenpfoten, katzen.glsl) [G]
float ufSchutzKr(vec2 q, float U) {
    float s = ufSchutz(q);
    if (s >= 0.999) return 1.0;
    float us = U * s, fU = smoothstep(1.5, 4.0, U) * (0.003 + 5.12e-3 * U);
    return fU > 1e-6 ? smoothstep(1.5, 4.0, us) * (0.003 + 5.12e-3 * us) / fU : 1.0;
}

// Werte des Felds am Ort
struct UfOrt { float eta0; float sperre; float tanb; float hs; vec2 n; float tp; float hsRoh; };

uint ufHash(uint a, uint b, uint c) {
    uint h = a * 0x8da6b343u ^ b * 0xd8163841u ^ c * 0xcb1ab31fu;
    h ^= h >> 16; h *= 0x7feb352du; h ^= h >> 15; h *= 0x846ca68bu; h ^= h >> 16;
    return h;
}
float ufU(uint h) { return (float(h >> 8u) + 0.5) / 16777216.0; }

// Feld am Ort q (Ost, Nord relativ zum Auge): bilinear zwischen den Zellmitten über die gültigen Zellen (neu gewichtet);
// Hs und Hs ohne Richtung ungewichtet (fallen so zum Ungültigen hin weich ab); false außerhalb oder ohne gültige Zelle.
// Hs (für die Ereignisse) trägt die Richtung der Wellen zur Normale; Hs ohne Richtung sagt, wie weit das Band die
// Statistik ersetzt (auch an Ufern, von denen die Wellen weglaufen).
bool ufFeldRoh(vec2 q, out UfOrt o) {
    o = UfOrt(0.0, 0.0, 0.0, 0.0, vec2(0.0), 0.0, 0.0);
    if (ufN.z == 0) return false;
    float wR = ufReich(q);                                              // seit L8p: Reichweite – darüber nichts zu lesen
    if (wR <= 0.0) return false;
    vec2 u = (q - ufLage.xy) * ufLage.w - 0.5;
    if (u.x < 0.0 || u.y < 0.0 || u.x >= float(ufN.x - 1) || u.y >= float(ufN.y - 1)) return false;
    ivec2 c = ivec2(floor(u));
    vec2 f = u - vec2(c);
    vec4 sa = vec4(0.0), sb = vec4(0.0);
    float sw = 0.0;
    for (int k = 0; k < 4; k++) {
        ivec2 cc = c + ivec2(k & 1, k >> 1);
        int i = 2 * (cc.y * ufN.x + cc.x);
        vec4 a = ufZ[i], b = ufZ[i + 1];
        if (a.z <= 0.0) continue;
        float w = ((k & 1) == 0 ? 1.0 - f.x : f.x) * ((k >> 1) == 0 ? 1.0 - f.y : f.y);
        sa += w * a;
        sb += w * b;
        sw += w;
    }
    if (sw <= 1e-6) return false;
    float hs = sa.w, hr = sb.w;
    sa /= sw;
    sb /= sw;
    float ln = length(sb.xy);
    o = UfOrt(sa.x, sa.y, clamp(sa.z, UF_TANB_MIN, UF_TANB_MAX), hs, ln > 1e-6 ? sb.xy / ln : vec2(0.0), sb.z, hr);
    if (wR < 1.0) { o.hs *= wR; o.hsRoh *= wR; }                         // seit L8p: im Band vor der Reichweite blenden die Wellen aus
    return true;
}
// Seit K3: der letzte Ort dieses Bildpunkts und seine Werte
vec2 ufMerkQ = vec2(3.0e38);
bool ufMerkOk = false;
UfOrt ufMerkO;
bool ufFeld(vec2 q, out UfOrt o) {
#ifdef OHNE_S10
    o = UfOrt(0.0, 0.0, 0.0, 0.0, vec2(0.0), 0.0, 0.0);
    return false;
#endif
    if ((ufN.w & 1) != 0 && q == ufMerkQ) { o = ufMerkO; return ufMerkOk; }
    bool ok = ufFeldRoh(q, o);
    ufMerkQ = q;
    ufMerkOk = ok;
    ufMerkO = o;
    return ok;
}

float ufPeriode(int c) { return UF_T0 * pow(UF_Q, float(c)); }

// Klassen um Tp: erste Klasse c0 und das Gewicht der zweiten (c0 + 1)
int ufKlassen(float tp, out float w1) {
    float u = log(max(tp, UF_T0) / UF_T0) / log(UF_Q);
    int c0 = clamp(int(floor(u)), 0, UF_KLASSEN - 2);
    w1 = clamp(u - float(c0), 0.0, 1.0);
    return c0;
}

// R₂ (m) für Hs (m), L₀ (m), tan β: Stockdon u. a. (2006), auf steilen Böschungen EurOtop (2018, glatt, γ_f = 1; L_{m−1,0}
// aus T_{m−1,0} = T / 1,1)
float ufR2(float hs, float l0, float tanb) {
    float hl = hs * l0;
    float st = 1.1 * (0.35 * tanb * sqrt(hl) + 0.5 * sqrt(hl * (0.563 * tanb * tanb + 0.004)));
    float xi = tanb / sqrt(max(hs, 1e-4) * 1.21 / l0);
    float eu = 1.65 * xi;
    if (xi > 1.0) eu = min(eu, 4.0 - 1.5 / sqrt(xi));
    return mix(st, hs * eu, smoothstep(0.08, 0.2, tanb));
}

// Zwei Normalverteilte und die Teilnahme (0 … 1) des Ereignisses m der Klasse c am Glied j; w: Gewicht der Klasse am Ort
vec3 ufGlied(int m, int j, int c, float w) {
    uint um = uint(m), uj = uint(j), uc = uint(4 * c);
    float r = sqrt(-2.0 * log(ufU(ufHash(um, uj, uc)))), th = UF_PI2 * ufU(ufHash(um, uj, uc + 1u));
    // Teilnahme stetig in w: 0 bei w = 0, 1 bei w = 1 für jeden Würfel (seit L8b4: Kanten längs der Linien gleichen Tp)
    float u3 = 0.025 + 0.95 * ufU(ufHash(um, uj, uc + 2u));
    float a = smoothstep(u3 - 0.025, u3 + 0.025, w);
    return vec3(r * cos(th), r * sin(th), a);
}

// Höhe H (m) des Ereignisses m an der Längslage (Glied j, Anteil fs)
float ufHoehe(int m, int j, float fs, int c, float w, float hs) {
    vec3 a = ufGlied(m, j, c, w), b = ufGlied(m, j + 1, c, w);
    float s = fs * fs * (3.0 - 2.0 * fs);
    float nrm = inversesqrt((1.0 - s) * (1.0 - s) + s * s);
    vec2 g = (a.xy * (1.0 - s) + b.xy * s) * nrm;
    return 0.5 * hs * length(g) * mix(a.z, b.z, s);
}

// Phase und Längslage der Klasse c an der Linie P_L: Ereignis n, Zeit seit seiner Ankunft τ (s), Glied j und Anteil fs
void ufPhase(int c, vec2 pl, out int n, out float tau, out int j, out float fs) {
    float T = ufPeriode(c), om = UF_PI2 / T, k0 = om * om / UF_G, ls = UF_SEG * UF_G * T * T / UF_PI2;
    float ph = ufP[c].x - k0 * dot(ufRicht.xy, pl);
    float fl = floor(ph / UF_PI2);
    n = ufK[c].x + int(fl);
    tau = (ph - fl * UF_PI2) / om;
    float us = ufP[c].y + dot(vec2(-ufRicht.y, ufRicht.x), pl) / ls;
    float fj = floor(us);
    j = ufK[c].y + int(fj);
    fs = us - fj;
}

// Das Uferband an Land am Ort q (Ost, Nord relativ zum Auge) mit der Höhe z (m NHN). Aus:
//   uf.x Wasser der Zunge (m; 0 trocken), uf.y Schaum der Zunge (0 … 1), uf.z Glanz (eben trocken gefallen, 0 … 1),
//   uf.w Spitzen (Frische des Schaums, den der Rücklauf liegen ließ, 0 … 1);
//   ufB.x Nässe unter der Hülle der letzten Ereignisse (0 … 1), ufB.y Lage zur Hülle (m waagerecht, < 0 darunter),
//   ufB.z Hülle (m waagerecht über der Linie), ufB.w Lage zur Linie x (m waagerecht, landwärts > 0).
// false: kein Uferband hier (dann alle 0).
bool ufLand(vec2 q, float z, out vec4 uf, out vec4 ufB) {
    uf = vec4(0.0);
    ufB = vec4(0.0);
    UfOrt o;
    if (!ufFeld(q, o)) return false;
    float hs = o.hs;
    if (hs < 0.005) return false;
    float tb = o.tanb, zr = z - o.eta0, zc = max(zr, o.sperre - o.eta0), x = zc / tb;
    float w1;
    int c0 = ufKlassen(o.tp, w1);
    // höchster möglicher Auflauf (|g| ≤ 5,77): früh hinaus
    float l1 = UF_G * ufPeriode(c0 + 1) * ufPeriode(c0 + 1) / UF_PI2;
    float rmax = min(1.44 * ufR2(hs, l1, tb), UF_X_MAX * tb);
    if (zc > rmax + 0.02) return false;
    float cosb = inversesqrt(1.0 + tb * tb), sinb = tb * cosb;
    vec2 pl = q + clamp(zr / tb, -UF_X_MAX, UF_X_MAX) * o.n;
    if (zr < 0.0) return false;                                          // unter dem Ruhewasser: dort zeichnet das Wasser (seit L8b2, L8b5, L8b6)
    float glanz = 0.0, spitze = 0.0, huelle = 0.0;
    for (int k = 0; k < 2; k++) {
        int c = c0 + k;
        float w = k == 0 ? 1.0 - w1 : w1;
        if (w < 0.001) continue;
        float T = ufPeriode(c), l0 = UF_G * T * T / UF_PI2, r2 = ufR2(hs, l0, tb);
        int n, j;
        float tau, fs;
        ufPhase(c, pl, n, tau, j, fs);
        float aus = 1.0 - tau / T;                                       // das älteste Ereignis verlässt das Fenster
        for (int e = 0; e < UF_HUELLE; e++) {
            int m = n - e;
            float H = ufHoehe(m, j, fs, c, w, hs);
            float X = min(UF_C_R * r2 * sqrt(H / hs) / tb, UF_X_MAX);
            if (X <= 1e-3) continue;
            if (e >= UF_LAND) {
                huelle = max(huelle, X * (e == UF_HUELLE - 1 ? aus : 1.0));
                continue;
            }
            float te = tau + float(e) * T;
            float u0 = sqrt(2.0 * UF_G * X * tb);
            float D = min(2.0 * u0 / (UF_G * sinb), UF_KAPPA * T);
            float uu = te / D;
            float xf = uu >= 1.0 ? 0.0 : uu < UF_P ? X * (1.0 - ((UF_P - uu) / UF_P) * ((UF_P - uu) / UF_P))
                                                   : X * (1.0 - ((uu - UF_P) / (1.0 - UF_P)) * ((uu - UF_P) / (1.0 - UF_P)));
            huelle = max(huelle, uu < UF_P ? xf : X);                       // die Hülle wächst mit der Front
            if (uu < 1.0) {
                if (x < xf) {
                    float d = xf - x, tt = max(te, 0.05);
                    float hcap = UF_H_BORE * H / (1.0 + te / (0.25 * D));
                    uf.x = max(uf.x, min(hcap, d * d / (9.0 * UF_G * cosb * cosb * cosb * tt * tt)));
                    float front = (1.0 - smoothstep(0.0, 0.6, d)) * (uu < UF_P ? 1.0 : 0.35);
                    float koerper = x >= 0.0 ? 0.7 * exp(-te / UF_TAU_ZUNGE) * exp(-d / 3.0) : 0.0;   // nur auf der Zunge, nach hinten dünner [G]
                    uf.y = max(uf.y, max(front, koerper));
                    continue;
                }
                if (uu <= UF_P || x >= X) continue;
            } else if (x >= X) continue;
            // trocken gefallen: seit wann (der Rücklauf gab x frei)
            float tl = D * (UF_P + (1.0 - UF_P) * sqrt(max(0.0, 1.0 - x / X)));
            float alter = max(0.0, te - tl), f = e == UF_LAND - 1 ? aus : 1.0;
            glanz = max(glanz, f * exp(-alter / UF_TAU_GLANZ));
            spitze = max(spitze, f * exp(-alter / UF_TAU_SPITZE));
        }
    }
    uf.z = uf.x > 0.0 ? 1.0 : glanz;
    uf.w = uf.x > 0.0 ? 0.0 : spitze;
    ufB = vec4(1.0 - smoothstep(-0.3, 0.3, x - huelle), x - huelle, huelle, x);
    return true;
}

// Gewicht des Bands gegen die Statistik am Ort q mit der Tiefe h₀ (wie ufSurf, ohne die Ereignisse); 0 ohne Uferband
float ufGewicht(vec2 q, float h0) {
    UfOrt o;
    if (!ufFeld(q, o)) return 0.0;
    float hr = o.hsRoh;
    if (hr < 0.005) return 0.0;
    float uOn = -dot(ufRicht.zw, o.n), gam = 0.78 * (1.0 - 0.15 * clamp(uOn / 15.0, -1.0, 1.0)), w1;
    int c0 = ufKlassen(o.tp, w1);
    float reach = 0.5 * float(UF_VOR - 1) * ufPeriode(c0) * pow(UF_Q, w1) * sqrt(UF_G) * o.tanb, hl = min(1.5 * hr / gam, reach * reach);
    return 1.0 - smoothstep(0.7 * hl, hl, h0);
}

// Brandung im Wasser am Ort q mit der Tiefe h₀ (m) unter dem Spiegel: Schaum der Walzen (0 … 1); gewicht: wie weit das
// Uferband hier das Weißwasser der Statistik ersetzt (0 … 1); 0 ohne Uferband.
float ufSurf(vec2 q, float h0, out float gewicht) {
    gewicht = 0.0;
    UfOrt o;
    if (!ufFeld(q, o)) return 0.0;
    float hs = o.hs, hr = o.hsRoh;
    if (hr < 0.005) return 0.0;
    float tb = o.tanb;
    float uOn = -dot(ufRicht.zw, o.n);                                   // auflandiger Wind (m/s)
    float gam = 0.78 * (1.0 - 0.15 * clamp(uOn / 15.0, -1.0, 1.0));
    float w1;
    int c0 = ufKlassen(o.tp, w1);
    // bis hierher ersetzt das Band die Statistik: wo Ereignisse brechen und die Walze in UF_VOR − 1 Perioden die Linie erreicht
    float T0 = ufPeriode(c0) * pow(UF_Q, w1), reach = 0.5 * float(UF_VOR - 1) * T0 * sqrt(UF_G) * tb;   // T stetig in Tp
    float hl = min(1.5 * hr / gam, reach * reach);
    gewicht = 1.0 - smoothstep(0.7 * hl, hl, h0);
    if (hs < 0.005 || h0 > 2.9 * hs / gam) return 0.0;
    vec2 pl = q - clamp(h0 / tb, 0.0, UF_X_SURF) * o.n;
    float tx = -2.0 * sqrt(max(h0, 0.0)) / (sqrt(UF_G) * tb);           // Walze hier relativ zur Ankunft an der Linie
    float weiss = 0.0;
    for (int k = 0; k < 2; k++) {
        int c = c0 + k;
        float w = k == 0 ? 1.0 - w1 : w1;
        if (w < 0.001) continue;
        float T = ufPeriode(c);
        int n, j;
        float tau, fs;
        ufPhase(c, pl, n, tau, j, fs);
        float ts = clamp(T, 1.0, UF_TAU_SURF);                            // Abklingen, höchstens 3 s, nie über 3 T [G]
        // nur, wo jede Walze, die hier schon war, im Fenster der Ereignisse liegt (sie erreicht die Linie in höchstens
        // 4 Perioden); sonst schnitte der Wechsel des Ereignisses n längs des Ufers scharfe Kanten (Keile, L8b3)
        float reichw = smoothstep(-float(UF_VOR - 1) * T, -float(UF_VOR - 2) * T, tx);
        if (reichw <= 0.0) continue;
        for (int e = -UF_VOR; e <= 2; e++) {
            float te = tau + float(e) * T, dt = te - tx;
            if (dt < 0.0 || dt > 3.0 * ts) continue;
            float H = ufHoehe(n - e, j, fs, c, w, hs), hb = H / gam;
            if (h0 >= hb) continue;
            float ein = 1.0 - smoothstep(0.6 * hb, hb, h0);                // Schaum wächst ab dem Brechpunkt [G]
            float troll = 0.9 * H / sqrt(UF_G * max(h0, 0.01));
            float f = dt < troll ? 1.0 : exp(-(dt - troll) / ts) * (1.0 - smoothstep(2.0 * ts, 3.0 * ts, dt));
            weiss = max(weiss, ein * f * reichw);
        }
    }
    return weiss;
}

// Muster des Schaums (0 … 1) an der Stelle p (m, fest in der Welt), Frische phi: frisch deckt, alternd bleibt ein Netz
// aus Linien (Höhenlinien eines Wertrauschens auf rund 0,5 m) [G]; fuss: Größe eines Bildpunkts (m)
float ufWert(vec2 v) {
    vec2 i = floor(v), f = v - i;
    f = f * f * (3.0 - 2.0 * f);
    ivec2 c = ivec2(i);
    float a = ufU(ufHash(uint(c.x), uint(c.y), 7u)), b = ufU(ufHash(uint(c.x + 1), uint(c.y), 7u));
    float d = ufU(ufHash(uint(c.x), uint(c.y + 1), 7u)), e = ufU(ufHash(uint(c.x + 1), uint(c.y + 1), 7u));
    return mix(mix(a, b, f.x), mix(d, e, f.x), f.y);
}
float ufMuster(vec2 p, float fuss, float phi) {
    float breite = mix(0.04, 0.5, phi * phi);
    float mittel = clamp(3.0 * breite, 0.0, 1.0);
    float g = clamp(0.5 / (2.0 * fuss) - 1.0, 0.0, 1.0);
    if (g <= 0.0) return mittel;
    float v = ufWert(p * 2.1) * 0.65 + ufWert(p * 5.3 + vec2(3.1, 7.7)) * 0.35;
    float l = 1.0 - smoothstep(0.5 * breite, breite, abs(v - 0.5));
    float fl = smoothstep(0.35 - 0.3 * phi, 0.55 - 0.3 * phi, ufWert(p * 0.37 + vec2(11.3, 2.9)));
    return mix(mittel, max(l * fl, phi > 0.7 ? smoothstep(0.7, 1.0, phi) : 0.0), g);
}

// Seit S10d (Seegang Werkbuch 122, SF204 A): der Trübungssaum – im flachen Wasser wirbeln die Wellen den Grund auf. Am Ort
// q in der Tiefe D (m): Bahngeschwindigkeit am Grund im Flachen u_b = H/2 · √(g/h) mit H = min(Hs ohne Richtung, 0,78 h);
// über rund 0,15 m/s beginnt die Aufwirbelung, ab 0,6 m/s voll [G]; dann bis UF_SAUM_C g/m³ Schwebstoff mehr [G], am
// meisten in der Brandungszone (D unter 0,6 Hs voll, über 1,6 Hs keiner [G]; seit L8d2: vorher über das ganze flache Watt). 0 ohne Feld.
// Seit L8g (Seegang Werkbuch 124, Befund Westspitze): nicht an steilem Ufer (tan β über UF_SAUM_STEIL: Deckwerk, Steinkante,
// Deich – dort liegt kein loses Sediment, die Welle wird zurückgeworfen; vorher wurde das Band dort einen Strich breit und
// zeichnete die Kante orange nach) und an der Wasserlinie selbst weich (erst ab UF_SAUM_LINIE m Tiefe voll) [G].
const float UF_SAUM_C = 120.0;
const vec2 UF_SAUM_STEIL = vec2(0.06, 0.15), UF_SAUM_LINIE = vec2(0.02, 0.2);
float ufTruebSaum(vec2 q, float D) {
    UfOrt o;
    if (!ufFeld(q, o) || o.hsRoh < 0.02) return 0.0;
    float h = max(D, 0.05), H = min(o.hsRoh, 0.78 * h);
    float ub = 0.5 * H * sqrt(UF_G / h);
    float flach = 1.0 - smoothstep(UF_SAUM_STEIL.x, UF_SAUM_STEIL.y, o.tanb), linie = smoothstep(UF_SAUM_LINIE.x, UF_SAUM_LINIE.y, D);
    return UF_SAUM_C * smoothstep(0.15, 0.6, ub) * (1.0 - smoothstep(0.6, 1.6, D / o.hsRoh)) * flach * linie;
}
