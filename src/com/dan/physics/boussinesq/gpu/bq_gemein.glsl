// bq_gemein.glsl – physics.boussinesq (Wellenstudio WS2): gemeinsamer Teil der Kernels des Boussinesq-Lösers. Dieselbe
// Rechnung wie com.dan.physics.boussinesq.Referenz (dort die Herleitung), in float.
//
// Felder im Puffer S (je Feld n = nx · ny Werte, Zelle c = j · nx + i): siehe die Konstanten F_*.
// Flächen in x: Puffer FX, je Feld (nx + 1) · ny Werte, Fläche (i, j) = Westrand der Zelle i; in y: Puffer FY, je Feld
// nx · (ny + 1), Fläche (i, j) = Südrand der Zelle j. Je Fläche: Masse, Normalimpuls für die Zelle davor, für die Zelle
// dahinter, Tangentialimpuls.
#extension GL_GOOGLE_include_directive : require

layout(std430, binding = 0) buffer Zustand { float S[]; };
layout(std430, binding = 1) buffer FlaechenX { float FX[]; };
layout(std430, binding = 2) buffer FlaechenY { float FY[]; };
layout(std430, binding = 3) readonly buffer Wellen { vec4 WK[]; };

layout(push_constant) uniform Kopf {
    int nx, ny, n, flags;              // flags: 1 periodisch in y, 2 Dispersion an; 4/8 Kreuzglieder (Suche B22); 16/32 Brechen, 64 MC
                                       // (WSF58, nur Messung); 128 alte Rekonstruktion (WSF60)
    float dx, dy, dt, s;               // Gitter, Schritt, Ruhewasserspiegel (m NHN)
    float a0, a1, a2, b0;              // Adams-Bashforth: E, F, G; b0/b1 für die verzögerten Kreuzglieder
    float b1, manning, zone, dispTiefe; // Reibung, Breite der Erzeugungszone (m), größte Tiefe in der Dispersion (0: ohne; WS3o)
    int e0, e1, e2, modus;             // Fächer des Verlaufs (0..2): jetzt, n−1, n−2; Art des Durchgangs
    int fs0, fs1, ncomp, wbasis;       // Fächer der Kreuzglieder (0..1); Einzelwellen und ihr Anfang in WK
    float schwammY, schwammOst, zeit, dGen;
    float x0, y0, relaxArt, mittelfrei; // Lage des Gitters (für Ziel und Schwamm), Art der Relaxation (Suche B22, seit WS3k),
                                       // nur den schwingenden Teil relaxieren (seit WS3m)
} K;

const int F_Z = 0, F_D = 1, F_DX = 2, F_DY = 3, F_W = 4, F_P = 5, F_Q = 6, F_U = 7, F_V = 8, F_ET = 9, F_BRA = 10, F_ST = 11,
          F_DISP = 12, F_CC = 13, F_DD = 14, F_E = 15, F_F = 18, F_G = 21, F_FS = 24, F_GS = 26, F_MW = 28, F_MU = 29, F_MV = 30,
          NF = 31;

const float G = 9.81, B = 1.0 / 15.0, THETA = 1.3;
const float H_TROCKEN = 1e-3, D_DISP = 0.15, EPS = 1e-8;
const float BR_AN = 0.65, BR_AUS = 0.15, BR_HALT = 1.0, BR_ETA = 0.5;     // BR_ETA: Kamm gegen die Ruhewassertiefe d (seit WS2b)

float sf(int f, int c) { return S[f * K.n + c]; }
// Tiefe und ihr Gefälle in der Dispersion (seit WS3o): höchstens K.dispTiefe (0: ohne Grenze), darüber flach (Gefälle 0)
float dDisp(int c) { float d = S[F_D * K.n + c]; return K.dispTiefe > 0.0 ? min(d, K.dispTiefe) : d; }
float gDisp(int c, int fg) { float d = S[F_D * K.n + c]; return K.dispTiefe > 0.0 && d > K.dispTiefe ? 0.0 : S[fg * K.n + c]; }
void ss(int f, int c, float v) { S[f * K.n + c] = v; }

bool periodisch() { return (K.flags & 1) != 0; }

// Index mit Rand: x geklemmt, y periodisch oder geklemmt
int id(int i, int j) {
    i = clamp(i, 0, K.nx - 1);
    if (periodisch()) j = (j % K.ny + K.ny) % K.ny;
    else j = clamp(j, 0, K.ny - 1);
    return j * K.nx + i;
}

float minmod3(float a, float b, float c) {
    if (a > 0.0 && b > 0.0 && c > 0.0) return min(a, min(b, c));
    if (a < 0.0 && b < 0.0 && c < 0.0) return max(a, max(b, c));
    return 0.0;
}
// seit WSF58c (nur zur Messung): flags 64 = Begrenzer MC (θ = 2) statt θ = THETA – ist die Dämpfung der Wellen die des Begrenzers?
float steigung(float l, float m, float r) {
    float th = (K.flags & 64) != 0 ? 2.0 : THETA;
    return minmod3(th * (m - l), 0.5 * (r - l), th * (r - m));
}

float geschw(float h, float q) {
    float h4 = h * h * h * h;
    return h < H_TROCKEN ? 0.0 : 1.41421356 * h * q / sqrt(h4 + max(h4, EPS));
}

// Wert am Rand der Zelle aus fünf Werten längs der Achse (seit WSF60, Werkbuch Wellenstudio 21, WSF62 A; wie Referenz.rek5): wo die
// Dispersion gilt (glatt), MUSCL 4. Ordnung nach Yamamoto und Daiguji (κ = 1/3) ohne Begrenzer, sonst θ = 1,3 wie bisher
float rek5(float m2, float m1, float c0, float p1, float p2, float sg, bool glatt) {
    if (!glatt) return c0 + 0.5 * sg * steigung(m1, c0, p1);
    float dmm = m1 - m2, dm = c0 - m1, dp = p1 - c0, dpp = p2 - p1;
    float sm = dm - (dp - 2.0 * dm + dmm) / 6.0, sp = dp - (dpp - 2.0 * dp + dm) / 6.0;
    return sg > 0.0 ? c0 + (sm + 2.0 * sp) / 6.0 : c0 - (2.0 * sm + sp) / 6.0;
}

// Rekonstruktion von (w, h, Normalfluss, Tangentialfluss) am Rand der Zelle (i, j); ax = Achse (0 x, 1 y), sg = +1 / −1.
// Seit WSF60 aus fünf Zellen; flags 128 = alt (überall θ = 1,3, wie bis WSF59; Loeser.rekAlt)
vec4 rek(int i, int j, int ax, float sg) {
    int di = ax == 0 ? 1 : 0, dj = ax == 0 ? 0 : 1;
    int c[5];
    for (int k = 0; k < 5; k++) c[k] = id(i + (k - 2) * di, j + (k - 2) * dj);
    int fn = ax == 0 ? F_P : F_Q, ft = ax == 0 ? F_Q : F_P;
    float wv[5], hv[5], nv[5], tv[5];
    for (int k = 0; k < 5; k++) {
        wv[k] = sf(F_W, c[k]);
        hv[k] = wv[k] - sf(F_Z, c[k]);
        nv[k] = sf(fn, c[k]);
        tv[k] = sf(ft, c[k]);
    }
    bool glatt = (K.flags & 128) == 0 && sf(F_DISP, c[2]) > 0.5;
    return vec4(rek5(wv[0], wv[1], wv[2], wv[3], wv[4], sg, glatt), max(0.0, rek5(hv[0], hv[1], hv[2], hv[3], hv[4], sg, glatt)),
                rek5(nv[0], nv[1], nv[2], nv[3], nv[4], sg, glatt), rek5(tv[0], tv[1], tv[2], tv[3], tv[4], sg, glatt));
}

// Fluss über eine Fläche (Kurganov-Petrova, hydrostatische Rekonstruktion): Masse, Normalimpuls links, rechts, tangential
vec4 flaeche(vec4 L, vec4 R) {
    float zL = L.x - L.y, zR = R.x - R.y, zs = max(zL, zR);
    float hl = max(0.0, L.x - zs), hr = max(0.0, R.x - zs);
    float uL = geschw(L.y, L.z), vL = geschw(L.y, L.w), uR = geschw(R.y, R.z), vR = geschw(R.y, R.w);
    float cL = sqrt(G * hl), cR = sqrt(G * hr);
    float ap = max(max(uL + cL, uR + cR), 0.0), am = min(min(uL - cL, uR - cR), 0.0);
    float pl = hl * uL, pr = hr * uR, ql = hl * vL, qr = hr * vR;
    float m, p, t;
    if (ap - am < 1e-10) { m = 0.0; p = 0.5 * G * hl * hl; t = 0.0; }
    else {
        float ab = ap * am, nn = ap - am;
        m = (ap * pl - am * pr + ab * (hr - hl)) / nn;
        p = (ap * (pl * uL + 0.5 * G * hl * hl) - am * (pr * uR + 0.5 * G * hr * hr) + ab * (pr - pl)) / nn;
        t = (ap * pl * vL - am * pr * vR + ab * (qr - ql)) / nn;
    }
    return vec4(m, p + 0.5 * G * (L.y * L.y - hl * hl), p + 0.5 * G * (R.y * R.y - hr * hr), t);
}

int nxf() { return K.nx + 1; }
int nyf() { return K.ny + 1; }
float fx(int f, int i, int j) { return FX[f * (K.nx + 1) * K.ny + j * (K.nx + 1) + i]; }
float fy(int f, int i, int j) { return FY[f * K.nx * (K.ny + 1) + j * K.nx + i]; }
