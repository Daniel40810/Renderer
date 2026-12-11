// wasser.glsl – render.water (P6d, Werkbuch HalligHooge Teil A, 12.7): der Spiegel aus water.eta und die Optik der
// Grundstufe. Raum relativ zum Auge: x Ost, y oben, z Süd (Gitter UTM 32); Erdkrümmung mit Refraktion wie das Gelände
// (y − k r², k = 1 / 2R', R' = R / (1 − 0,13)).
//
// Bindungen (gleich in allen Shadern des Moduls): 0 Kopf, 1 Stände, 2 Art (je Zelle Art und die Schwellen der West- und
// Südkante als float-Bits), 3 Himmel/Werte, 4 Himmel/Durchlaessigkeit,
// 5 Himmel/Ansicht; wasser.frag dazu 6 HDR unter dem Wasser, 7 Tiefe unter dem Wasser.
//
// η_Bild (die Regel, die WaterCheck auf dem Prozessor nachrechnet): im feinsten gesetzten Gitter, das den Ort hat.
// Ist die eigene Zelle zur Zeit t nicht nass, gibt es dort kein Wasser. Sonst bilinear zwischen den vier Zellmitten
// um den Ort; ein Nachbar zählt mit seinem Wert, wenn er nass ist, im Gitter liegt und kein Bauwerk ihn von der eigenen
// Zelle trennt (über Eck: einer der beiden Wege über eine Seitenzelle ohne Bauwerk), sonst mit dem Wert der eigenen
// Zelle; eine Kante ohne Bauwerk trennt ebenso, wenn das Wasser über sie fällt (F47 A, ueberfall). Je Zelle ist η linear in der Zeit zwischen den Ständen A und B: a + s (b − a), s in float wie Bus.lies.
// Nass zur Zeit t: (s < 1 und nass in A) oder (s > 0 und nass in B). Gerechnet in float mit „precise“ (ohne
// zusammengefasste Multiplikation und Addition) und ohne Division, damit Karte und Prozessor gleich rechnen.
// Saum (seit C1b, Werkbuch HalligHooge 137, A52; Netz.z.y = 1): Eine trockene Zelle zeigt den Spiegel ihres nächsten
// Seitennachbarn nach Ost/West und nach Nord/Süd (von zweien den höheren), wenn er nass ist und die Kante weder ein
// Bauwerk trägt noch über seinem Spiegel liegt; das Gelände schneidet dann die Wasserlinie wie in einer nassen Zelle.
// Front (seit L8f, Seegang Werkbuch 124; Netz.z.z = 1): wo im Block der vier Zellmitten nasse und trockene Zellen liegen,
// entscheidet der Anteil nass bilinear plus ein Rauschen am Ort gegen FRONT_SCHWELLE (darunter kein Wasser, auch in einer
// nassen Zelle; darüber in einer trockenen der Saum) – wie core.szene.Spiegelbild.front, bitgleich.
// Loch (seit L8h; Netz.z.w = 1, nur mit UFER_BINDUNG): eine trockene Zelle neben einer nassen zeigt den Spiegel, wo die
// Flut des Uferbands sie unter dem Spiegel erreicht (Uferband.loch); Java (Spiegelbild) kennt das Uferband nicht.
#include "/com/dan/core/gpu/luft.glsl"

const int NETZE = 8, WELLEN = 48;
// Seegang (P8b, F76 A; core.szene.Seegangsoptik): Netze, lange Wellen, Bänder, Stellen der Tafel des JONSWAP
const int SEENETZE = 4, LANG = 72, BAENDER = 6, JE_BAND = 12, CDF_N = 64;
const float KEIN = -1.0e30;

struct Netz {
    ivec4 n;        // Zelle des Auges i, j (kann außerhalb liegen), nx, ny
    ivec4 lage;     // erste Zelle in Art (Stände ab 2 · lage.x), Platz von A (0 oder 1), 1 = gesetzt, Bauwerke
    vec4 f;         // Lage des Auges in seiner Zelle (0 … 1) nach Ost und Nord, Zelle (m), 1 / Zelle
    vec4 z;         // Gewicht s von B, Saum (1/0; seit C1b), Front (1/0; seit L8f), Loch (1/0; seit L8h)
};

layout(set = 0, binding = 0, std430) readonly buffer Kopf {
    vec4 auge;      // Augenhöhe (m NHN), k = 1 / 2R', Zahl der Netze, Pegel als Anfang der Suche (m NHN)
    vec4 rechts;    // rechts · a / t
    vec4 oben;      // oben / t
    vec4 vorn;      // Blickachse; w nah (m)
    vec4 bild;      // Breite, Höhe, Neigungsvarianz σ², kleinste Restvarianz
    vec4 aW;        // Absorption reines Wasser (1/m) R G B; Brechzahl
    vec4 aP;        // Absorption Schwebstoff (1/m) R G B; Schwebstoff (g/m³)
    vec4 bb;        // Rückstreuung (1/m) R G B; Zahl der Wellen
    vec4 licht;     // Winkel eines Bildpunkts (rad), 1 = Spiegelung des Geländes, Teil (P7f, 0 = alles), 1 = wirksame Fläche (P7g)
    Netz netz[NETZE];
    vec4 welle[WELLEN];   // Wellenzahl Ost, Nord (rad/m), Phase am Auge zur Zeit des Bilds, Neigungsamplitude
    // seit P8b (Stufe 2, F76 A); ohne Seegang ist see.x = 0 und alles bleibt wie in Stufe 1
    vec4 see;             // Zahl der Netze des Seegangs, Zahl der langen Wellen, diss für volle Schaumdecke (W/m²), Albedo des Schaums
    vec4 seeAuge;         // Ost, Nord des Auges modulo 4096 m (Muster des Schaums), Zeit modulo 4096 s, s der Richtungsverteilung
    ivec4 seeN[SEENETZE]; // erster Wert im Puffer des Seegangs, nx, ny, 1 = gesetzt
    vec4 seeF[SEENETZE];  // Südwestecke relativ zum Auge (Ost, Nord in m), Zelle (m), 1 / Zelle
    vec4 seeZ[SEENETZE];  // Gewicht s von B, Platz von A, Art des Übergangs am Rand (seit S3c-7, nur [0] gelesen), 0
    vec4 lang[LANG];      // Wellenzahl Ost, Nord (rad/m), Phase am Auge zur Zeit des Bilds, Band
    vec4 band[BAENDER];   // ln f unten, ln f oben (Hz), längste Welle des Bands (m), 0
    vec4 cdf[CDF_N / 4];  // Anteil des JONSWAP unter ln(f/f_p) von −1 bis 3
    vec4 cdq[CDF_N / 4];  // derselbe Anteil darüber (1 − cdf, für die Bänder über der Spitze ohne Auslöschung in float)
    // seit P9b (Trübung am Ort, 12.10); ohne Netz ist bodN.x = 0 und die Säule rechnet mit aP und bb des Kopfs
    ivec4 bodN;           // 1 = gesetzt, nx, ny, Platz von A
    vec4 bodF;            // Südwestecke relativ zum Auge (Ost, Nord in m), Zelle (m), 1 / Zelle
    vec4 bodZ;            // Gewicht s von B, C der ersten Stufe der Tafeln (g/m³), 1 / ln(Faktor der Stufen), Breite der Überblendung am Rand (Zellen)
    // seit P13c (Brandung, 12.14): Wind U₁₀ Ost, Nord (m/s), 1 = lange Wellen mit Höhe, Weißwasser und Schaumköpfe (Schalter brandung);
    // w seit S3c-5 (B48): 1 = netz.frag bricht ab, wenn das Gelände davor liegt
    vec4 seeMehr;
    // seit S6c-2 (Seegang Werkbuch 82, SF93 A): das Rechteck des Auflaufs (physics.swash über lauf.Auflauf); swN.z = 0: keins
    vec4 swLage;          // Ecke der Zelle (0, 0) relativ zum Auge (Ost, Nord), Richtung x (quer, landwärts) Ost, Nord
    vec4 swAchse;         // Richtung y (längs) Ost, Nord, Zelle (m), Ruhewasser (m NHN)
    ivec4 swN;            // nx, ny, Bit 0 = gesetzt (seit WH4 weitere Bits, swGewicht), Zeit der Karte (s, Bits von float; seit S6c-2b)
    // seit S8b (Seegang Werkbuch 104, SF156 A): Katzenpfoten (katzen.glsl); boe.w = 0: aus
    vec4 boe;             // Gitterkoordinaten des Böenfelds am Auge qx, qy, τ (mod 256), Streuung σ (ln)
    vec4 boeMehr;         // Wind der Szene U (m/s), 1 / Fleckgröße (1/m), Gewicht des Felds; w seit S9a: Messschalter (Bits, 0 = alles an)
    // seit Wetter W4 (WF33 A): Ringe der Regentropfen; regen.x = 0: keine
    vec4 regen;           // Regen (mm/h), Uhr des Bilds (s, modulo 1024), Ost und Nord des Auges modulo 64 m
};
// Seit S9a (Seegang Werkbuch 106, SF168 A): Messschalter je Teil der Schattierung (Wasserbild.mess); ein gesetztes Bit lässt
// den Teil weg (nur für die Messung; das Bild ändert sich dann). 0: alles wie bisher.
const int MESS_CLIPMAP = 1, MESS_WEISS = 2, MESS_KOEPFE = 4, MESS_FELD = 8, MESS_MUSTER = 16, MESS_AUFLAUF = 32,
          MESS_SEEWERTE = 64, MESS_B47 = 128, MESS_SAEULE = 256, MESS_SCHATTEN = 512,
          // seit S9b (Seegang Werkbuch 107, SF171/SF172 A): die alten Wege zum Vergleich
          MESS_SPIEGEL_ALT = 1024, MESS_KRAEUSEL_ALT = 2048,
          // seit S10c-0 (Seegang Werkbuch 120): der Film im Tal (netz_fuss.glsl, wasser.frag); gesetzt wie vor S10c
          MESS_FILM = 4096,
          // seit S10d (Seegang Werkbuch 122): die Höhe der Wellen im Netz nach der Tiefe (netz.comp, A46), Windschatten,
          // Trübungssaum, Schaumstreifen; gesetzt wie vor S10d
          MESS_TIEFE = 8192, MESS_SCHUTZ = 16384, MESS_SAUM = 32768, MESS_STREIFEN = 65536,
          // seit WSF50 (Werkbuch Wellenstudio 17, B60): der Bildpunkt am Rand des Auflaufs fällt weg, wenn seine Suche das
          // Rechteck verlässt (netz_fuss.glsl); gesetzt wie bis WSF26c
          MESS_RAND_ALT = 131072,
          // seit WSF52 (Werkbuch Wellenstudio 18, B61): der Schaum der App endet im Fenster 8 m nach dem seeseitigen Rand; gesetzt
          // wie bis WSF26e
          MESS_ZONE_ALT = 262144,
          // seit Sylt 2 U5b-3 (F71 A): im Netz Spiegelung und Durchlass je aufgelöster Flanke (wasser_optik.glsl, optikNetz);
          // gesetzt wie bis U5b-2 (gegen die Senkrechte)
          MESS_FLANKE_ALT = 524288;
bool messAus(int bit) { return (int(boeMehr.w + 0.5) & bit) != 0; }
// Seit S10c-0 (Seegang Werkbuch 120): Film im Tal (netz_fuss.glsl, wasser.frag) zwischen FILM_MIN und FILM_MAX unter dem
// Spiegel (m) [G]; im Film zählt die Neigung der Welle zu FILM_NEIGUNG [G].
const float FILM_MIN = 0.002, FILM_MAX = 1.5, FILM_NEIGUNG = 0.3;
layout(set = 0, binding = 1, std430) readonly buffer Staende { float st[]; };
layout(set = 0, binding = 2, std430) readonly buffer Arten { uint art[]; };
layout(set = 0, binding = 3, std430) readonly buffer Werte { Himmelswerte hw; };
layout(set = 0, binding = 4) uniform sampler2D durch;
layout(set = 0, binding = 5) uniform sampler2D ansichtT;
#include "/com/dan/render/water/katzen.glsl"

// ------------------------------------------------------------------ Spiegel

uint artBei(int g, int i, int j) { return art[3 * (netz[g].lage.x + i + netz[g].n.z * j)]; }

// Schwelle der West- (k = 1) bzw. Südkante (k = 2) der Zelle (m NHN; F47 A)
float schwelle(int g, int i, int j, int k) { return uintBitsToFloat(art[3 * (netz[g].lage.x + i + netz[g].n.z * j) + k]); }

bool nassJetzt(int g, uint a) {
    float s = netz[g].z.x;
    uint pa = uint(netz[g].lage.y), pb = 1u - pa;
    return (s < 1.0 && (a & (1u << pa)) != 0u) || (s > 0.0 && (a & (1u << pb)) != 0u);
}

float etaZelle(int g, int i, int j) {
    Netz q = netz[g];
    int n = q.n.z * q.n.w, c = i + q.n.z * j, b = 2 * q.lage.x;
    float a = st[b + q.lage.y * n + c], e = st[b + (1 - q.lage.y) * n + c];
    precise float w = a + q.z.x * (e - a);
    return w;
}

// Fällt das Wasser zur Zeit t über die Kante mit der Schwelle s zwischen (i, j) und (i2, j2)? (F47 A, vollkommener
// Überfall: beide nass, das Unterwasser steht weniger als 2/3 so hoch über der Schwelle wie das Oberwasser.)
bool ueberfall(int g, int i, int j, int i2, int j2, float s) {
    if (!nassJetzt(g, artBei(g, i, j)) || !nassJetzt(g, artBei(g, i2, j2))) return false;
    float a = etaZelle(g, i, j), b = etaZelle(g, i2, j2);
    precise float unten = min(a, b) - s;
    precise float oben = max(a, b) - s;
    precise float l = 3.0 * unten;
    precise float r = 2.0 * oben;
    return l < r;
}

// Ist die Kante zwischen den Nachbarn (i, j) und (i2, j2) offen: kein Bauwerk und kein Überfall?
bool offen(int g, int i, int j, int i2, int j2) {
    int ci = i, cj = j, k = 1;
    uint bit = 4u;
    if (i2 == i + 1) ci = i2;
    else if (j2 == j + 1) { cj = j2; k = 2; bit = 8u; }
    else if (j2 == j - 1) { k = 2; bit = 8u; }
    if ((artBei(g, ci, cj) & bit) != 0u) return false;
    return !ueberfall(g, i, j, i2, j2, schwelle(g, ci, cj, k));
}

// Saum (C1b, A52): Spiegel des Seitennachbarn (ni, nj) einer trockenen Zelle (ci, cj); KEIN, wenn er trocken ist, ein
// Bauwerk ihn trennt oder die Kante über seinem Spiegel liegt.
float saumNachbar(int g, int ci, int cj, int ni, int nj) {
    Netz q = netz[g];
    if (ni < 0 || nj < 0 || ni >= q.n.z || nj >= q.n.w) return KEIN;
    if (!nassJetzt(g, artBei(g, ni, nj))) return KEIN;
    int ki = ci, kj = cj, k = 1;
    uint bit = 4u;
    if (ni == ci + 1) ki = ni;
    else if (nj == cj + 1) { kj = nj; k = 2; bit = 8u; }
    else if (nj == cj - 1) { k = 2; bit = 8u; }
    if ((artBei(g, ki, kj) & bit) != 0u) return KEIN;
    float e = etaZelle(g, ni, nj);
    return e > schwelle(g, ki, kj, k) ? e : KEIN;
}

float saum(int g, int ci, int cj, int ni, int nj) {
    return max(saumNachbar(g, ci, cj, ni, cj), saumNachbar(g, ci, cj, ci, nj));
}

float nachbar(int g, int ci, int cj, int ni, int nj, float eo) {
    Netz q = netz[g];
    if (ni < 0 || nj < 0 || ni >= q.n.z || nj >= q.n.w || (ni == ci && nj == cj)) return eo;
    bool frei;
    if (ni != ci && nj != cj) frei = (offen(g, ci, cj, ni, cj) && offen(g, ni, cj, ni, nj)) || (offen(g, ci, cj, ci, nj) && offen(g, ci, nj, ni, nj));
    else frei = offen(g, ci, cj, ni, nj);
    if (!frei || !nassJetzt(g, artBei(g, ni, nj))) return eo;
    return etaZelle(g, ni, nj);
}

// ------------------------------------------------------------------ Auflauf (seit S6c-2)
// Shader, die den Löser im Rechteck zeigen, setzen SWASH_BINDUNG vor dem Einbinden (die Bindung des Bilds, swash_bild.comp:
// je Zelle h, Stand relativ zum Ruhewasser, Sekunden seit nass, versickert). Im Rechteck gilt dort der Stand des Lösers, wo
// die Zelle mindestens SW_NETZ Wasser trägt (darunter zeichnet das Gelände den Film); über SW_BAND an W, S und N geht er
// in η_Bild und die Welle der Clipmap über (swGewicht). Ohne SWASH_BINDUNG wie bisher (WaterCheck, Spiegelbild).
float etaBildSpiegel(vec2 p, out int gitter);
#ifdef SWASH_BINDUNG
layout(set = 0, binding = SWASH_BINDUNG, std430) readonly buffer SwashBildW { vec4 swW[]; };
const float SW_NETZ = 0.03, SW_BAND = 8.0;   // m [G]; SW_NETZ wie gelaende.frag

// Lage im Rechteck (x quer, y längs, m) zum Ort p (x Ost, z Süd relativ zum Auge); false außerhalb
bool swLokal(vec2 p, out vec2 q) {
    q = vec2(0.0);
    if ((swN.z & 1) == 0) return false;
    vec2 d = vec2(p.x, -p.y) - swLage.xy;
    q = vec2(dot(d, swLage.zw), dot(d, swAchse.xy));
    return q.x >= 0.0 && q.y >= 0.0 && q.x < float(swN.x) * swAchse.z && q.y < float(swN.y) * swAchse.z;
}

// Gewicht des Lösers am Ort: 1 innen, über SW_BAND an W, S und N auf 0; außerhalb 0.
// Seit WH4 (Werkbuch Wellenstudio 13, WSF35 A) für das Fenster des Wellenstudios (lauf.Studiofenster) Bits in swN.z: Bit 3 (8)
// Bänder so breit wie seine Schwämme (S und N SW_BAND_SEITE, dort laufen seine Wellen aus); Bit 1 (2) auch landwärts (E) über
// SW_BAND_OST (offenes Wasser, kein Ufer im Rechteck); Bit 2 (4): kein Weißwasser an der Front (netz_rumpf.glsl; das Studio
// legt seinen Schaum selbst darüber).
const float SW_BAND_SEITE = 30.0, SW_BAND_OST = 40.0;   // m, wie Loeser.schwammY und Studiofenster (schwammOst) [G]
float swGewicht(vec2 p) {
    vec2 q;
    if (!swLokal(p, q)) return 0.0;
    float ly = float(swN.y) * swAchse.z;
    if ((swN.z & 8) == 0) return clamp(min(q.x, min(q.y, ly - q.y)) / SW_BAND, 0.0, 1.0);
    float w = min(q.x / SW_BAND, min(q.y, ly - q.y) / SW_BAND_SEITE);
    if ((swN.z & 2) != 0) w = min(w, (float(swN.x) * swAchse.z - q.x) / SW_BAND_OST);
    return clamp(w, 0.0, 1.0);
}

// Seit WSF52 (Werkbuch Wellenstudio 18, B61): die Breite der Erzeugungszone des Lösers (m) steht in swN.z ab Bit 8
// (lauf.Studiofenster). Dort relaxiert der Löser auf die vorgegebenen Wellen und bricht nicht; ws_feld.comp legt bis zur Zone
// keine Schaumkronen und blendet sie über SW_ZONE_UEBERGANG ein. Im Fenster des Wellenstudios (Bit 2) bleibt der Schaum der App
// (Schaumkronen, Feld des Schaums, Weißwasser) bis zur Zone stehen und geht über dieselben 10 m in den des Lösers über. Bis
// WSF26e endete er 8 m nach dem Rand (1 − swGewicht), und innen blieb die Erzeugungszone ohne Schaum.
const float SW_ZONE_UEBERGANG = 10.0;   // m, wie ws_feld.comp (zoneG) [G]
bool swZoneSchaum() { return (swN.z & 4) != 0 && (swN.z >> 8) > 0 && !messAus(MESS_ZONE_ALT); }
// Anteil des Schaums der App am Ort p bei dem Gewicht swg des Lösers (bis WSF26e 1 − swg)
float swSchaumBleibt(vec2 p, float swg) {
    float a = 1.0 - swg;
    if (swg <= 0.0 || !swZoneSchaum()) return a;
    vec2 q;
    if (!swLokal(p, q)) return a;
    float z = float((swN.z >> 8) & 0xffff);
    return max(a, 1.0 - smoothstep(z, z + SW_ZONE_UEBERGANG, q.x));
}

vec4 swZelleW(int i, int j) { return swW[clamp(j, 0, swN.y - 1) * swN.x + clamp(i, 0, swN.x - 1)]; }

// Stand des Lösers (m NHN) am Ort p; KEIN, wo die eigene Zelle weniger als SW_NETZ trägt. Bilinear zwischen den
// Zellmitten, ein Nachbar mit weniger Wasser zählt mit dem Wert der eigenen Zelle. grad: Neigung (∂η/∂Ost, ∂η/∂Nord).
// Seit S6c-2b nur noch für die Neigung (Schattierung); η_Bild und das Netz nehmen swFlaeche.
float swEta(vec2 p, out vec2 grad) {
    grad = vec2(0.0);
    vec2 q;
    if (!swLokal(p, q)) return KEIN;
    float dx = swAchse.z;
    ivec2 ci = ivec2(floor(q / dx));
    vec4 eig = swZelleW(ci.x, ci.y);
    if (eig.y >= 1e28 || eig.x < SW_NETZ) return KEIN;
    vec2 u = q / dx - 0.5;
    ivec2 c0 = ivec2(floor(u));
    vec2 f = u - vec2(c0);
    float v[4];
    for (int k = 0; k < 4; k++) {
        vec4 c = swZelleW(c0.x + (k & 1), c0.y + (k >> 1));
        v[k] = c.y < 1e28 && c.x >= SW_NETZ ? c.y : eig.y;
    }
    float gx = (mix(v[1], v[3], f.y) - mix(v[0], v[2], f.y)) / dx, gy = (mix(v[2], v[3], f.x) - mix(v[0], v[1], f.x)) / dx;
    grad = gx * swLage.zw + gy * swAchse.xy;
    return mix(mix(v[0], v[1], f.x), mix(v[2], v[3], f.x), f.y) + swAchse.w;
}

// Seit S6c-2b (Seegang Werkbuch 83, Befund L4o: Zähne an der Böschung): die Fläche des Lösers ist im Rechteck überall
// bestimmt – wo die Zelle mindestens SW_NETZ trägt ihr Stand, sonst SW_UNTER unter ihrem Grund. Bilinear dazwischen
// taucht das Netz an der Wasserlinie stetig unter das Gelände, statt zwischen dem Stand des Lösers und dem Pegel der
// Hydro zu springen (das gab senkrechte Wände). hq: Wasser bilinear (m), gh: dessen Neigung (Ost, Nord; die Front).
// KEIN außerhalb des Rechtecks und über Fels.
const float SW_UNTER = 0.1;   // m [G]
float swStandZ(vec4 c) { return c.x >= SW_NETZ ? c.y : c.y - c.x - SW_UNTER; }
// Seit S6e (Seegang Werkbuch 85, A21): Gewichte und ihre Ableitungen des quadratischen B-Splines in einer Richtung, d: Abstand
// zur nächsten Zellmitte in Zellen (−0,5 … 0,5). Bilinear lag die Linie, an der das Netz das Gelände schneidet, auf den
// Diagonalen der Zellen – an 1-m-Zellen der Flutkante sichtbar als Treppe (L4y); der B-Spline ist stetig in der Neigung.
void swSpline(float d, out vec3 w, out vec3 dw) {
    w = vec3(0.5 * (0.5 - d) * (0.5 - d), 0.75 - d * d, 0.5 * (0.5 + d) * (0.5 + d));
    dw = vec3(d - 0.5, -2.0 * d, 0.5 + d);
}
float swFlaeche(vec2 p, out float hq, out vec2 gh) {
    hq = 0.0;
    gh = vec2(0.0);
    vec2 q;
    if (!swLokal(p, q)) return KEIN;
    float dx = swAchse.z;
    ivec2 ci = ivec2(floor(q / dx));
    vec4 eig = swZelleW(ci.x, ci.y);
    if (eig.y >= 1e28) return KEIN;
    // seit S6e: Stand und Wasser als quadratischer B-Spline über die 3 × 3 Zellen um die nächste Mitte (bis S6d bilinear)
    vec2 u = q / dx - 0.5;
    ivec2 m = ivec2(floor(u + 0.5));
    vec2 d = u - vec2(m);
    vec3 wx, wy, dwx, dwy;
    swSpline(d.x, wx, dwx);
    swSpline(d.y, wy, dwy);
    float v = 0.0, hx = 0.0, hy = 0.0;
    for (int b = 0; b < 3; b++)
        for (int a = 0; a < 3; a++) {
            vec4 c = swZelleW(m.x + a - 1, m.y + b - 1);
            if (c.y >= 1e28) c = eig;
            float w = wx[a] * wy[b];
            v += w * swStandZ(c);
            hq += w * c.x;
            hx += dwx[a] * wy[b] * c.x;
            hy += wx[a] * dwy[b] * c.x;
        }
    gh = (hx * swLage.zw + hy * swAchse.xy) / dx;
    return v + swAchse.w;
}

// Seit S6c-2b: die Fläche des Netzes am Ort p (Scheitel und Bildpunkte gleich): im Rechteck swFlaeche, im Band an W, S, N
// gemischt mit den Spiegeln der Hydro (wo die trocken sind, allein swFlaeche). zeigen: ob dort Wasser zu zeichnen ist
// (Löser ab SW_NETZ_ZEIGEN, im Band auch, wo die Hydro nass ist). KEIN außerhalb oder über Fels (dann der Weg bis S6c-2).
const float SW_NETZ_ZEIGEN = 0.025;   // m [G]: das Gelände zeichnet den Film bis SW_NETZ, das Netz deckt ab hier
float swNetz(vec2 p, out bool zeigen) {
    zeigen = false;
    float w = swGewicht(p);
    if (w <= 0.0) return KEIN;
    float hq;
    vec2 gh;
    float fl = swFlaeche(p, hq, gh);
    if (fl == KEIN) return KEIN;
    zeigen = hq >= SW_NETZ_ZEIGEN;
    if (w >= 1.0) return fl;
    int g;
    float e = etaBildSpiegel(p, g);
    if (e == KEIN) return fl;
    zeigen = true;
    return mix(e, fl, w);
}
#endif

// η_Bild am Ort p = (x Ost, z Süd) relativ zum Auge; KEIN, wo kein Wasser ist. Gitter g (Ausgabe): das genutzte.
float etaBildSpiegel(vec2 p, out int gitter);

// ------------------------------------------------------------------ Front unter der Zelle (seit L8f)
const float FRONT_SCHWELLE = 0.35, FRONT_RAUSCH = 0.3;   // wie Spiegelbild [G]

// Hash einer ganzen Stelle auf [0, 1) mit 24 Bit (Spiegelbild.hash; uint statt int, gleiche Bits)
float frontHash(int i, int j, uint salz) {
    uint x = uint(i) * 73856093u ^ uint(j) * 19349663u ^ salz;
    x ^= x >> 13;
    x *= 0x5bd1e995u;
    x ^= x >> 15;
    return float(x >> 8) * (1.0 / 16777216.0);
}

float frontWert(int ib, int jb, precise float x, precise float y, uint salz) {
    float x0 = floor(x), y0 = floor(y);
    int i = ib + int(x0), j = jb + int(y0);
    precise float f = x - x0;
    precise float g = y - y0;
    precise float s = f * f * (3.0 - 2.0 * f);
    precise float t = g * g * (3.0 - 2.0 * g);
    float a = frontHash(i, j, salz), b = frontHash(i + 1, j, salz), c = frontHash(i, j + 1, salz), d = frontHash(i + 1, j + 1, salz);
    precise float e0 = a + (b - a) * s;
    precise float e1 = c + (d - c) * s;
    precise float e = e0 + (e1 - e0) * t;
    return e;
}

// Rauschen der Front (± FRONT_RAUSCH) am Ort ux, uy in Zellen ab der Zelle (ia, ja) des Auges (Spiegelbild.rausch)
float frontRausch(int ia, int ja, precise float ux, precise float uy) {
    precise float x2 = 2.0 * ux;
    precise float y2 = 2.0 * uy;
    precise float x5 = 5.0 * ux;
    precise float y5 = 5.0 * uy;
    precise float v = 0.65 * frontWert(2 * ia, 2 * ja, x2, y2, 0x2f6bu) + 0.35 * frontWert(5 * ia, 5 * ja, x5, y5, 0x51c3u);
    precise float r = (v - 0.5) * (2.0 * FRONT_RAUSCH);
    return r;
}

// seit L8h: eine trockene Seitenzelle hinter einer Bauwerkskante zählt für eine nasse Zelle wie nass (dort entscheiden
// das Gelände und das Loch, nicht die Front; sonst bliebe an der Kante ein trockener Streifen) – wie Spiegelbild.nassBlock
float frontNass(int g, bool eigen, int ci, int cj, int i, int j) {
    if (i < 0 || j < 0 || i >= netz[g].n.z || j >= netz[g].n.w) return eigen ? 1.0 : 0.0;
    if (nassJetzt(g, artBei(g, i, j))) return 1.0;
    if (eigen) {
        if (j == cj && i == ci + 1 && (artBei(g, i, j) & 4u) != 0u) return 1.0;
        if (j == cj && i == ci - 1 && (artBei(g, ci, cj) & 4u) != 0u) return 1.0;
        if (i == ci && j == cj + 1 && (artBei(g, i, j) & 8u) != 0u) return 1.0;
        if (i == ci && j == cj - 1 && (artBei(g, ci, cj) & 8u) != 0u) return 1.0;
    }
    return 0.0;
}

// Die Front am Ort (Spiegelbild.front): 0 der Block ist einheitlich (die Zelle entscheidet), −1 kein Wasser, 1 Wasser
int frontAm(int g, bool nass, int ci, int cj, int i0, int j0, precise float fx, precise float fy, precise float ux, precise float uy) {
    float w00 = frontNass(g, nass, ci, cj, i0, j0), w10 = frontNass(g, nass, ci, cj, i0 + 1, j0);
    float w01 = frontNass(g, nass, ci, cj, i0, j0 + 1), w11 = frontNass(g, nass, ci, cj, i0 + 1, j0 + 1);
    if (w00 == w10 && w00 == w01 && w00 == w11) return 0;
    precise float e0 = w00 + (w10 - w00) * fx;
    precise float e1 = w01 + (w11 - w01) * fx;
    precise float a = e0 + (e1 - e0) * fy;
    precise float r = frontRausch(netz[g].n.x, netz[g].n.y, ux, uy);
    precise float m = a + r;
    return m >= FRONT_SCHWELLE ? 1 : -1;
}

// seit L8h: hat die Zelle eine nasse Seitenzelle?
bool nassSeite(int g, int ci, int cj) {
    for (int k = 0; k < 4; k++) {
        int i = ci + (k == 0 ? 1 : k == 1 ? -1 : 0), j = cj + (k == 2 ? 1 : k == 3 ? -1 : 0);
        if (i < 0 || j < 0 || i >= netz[g].n.z || j >= netz[g].n.w) continue;
        if (nassJetzt(g, artBei(g, i, j))) return true;
    }
    return false;
}
#ifdef UFER_BINDUNG
float ufLoch(vec2 q);   // seit L8h: core/gpu/uferband.glsl
#endif

float etaBild(vec2 p, out int gitter) {
    float e = etaBildSpiegel(p, gitter);
#ifdef SWASH_BINDUNG
    float w = swGewicht(p);
    if (w > 0.0) {
        // seit S6c-2b: der Stand aus swFlaeche (stetig), wo der Löser bilinear SW_NETZ_ZEIGEN trägt
        float hq;
        vec2 gh;
        float fl = swFlaeche(p, hq, gh);
        float es = fl != KEIN && hq >= SW_NETZ_ZEIGEN ? fl : KEIN;
        if (w >= 1.0 || e == KEIN) return es;
        if (es == KEIN) return fl != KEIN ? mix(e, fl, w) : e;
        return mix(e, es, w);
    }
#endif
    return e;
}

// η_Bild aus den Spiegeln des Wassers (bis S6c-2 einzig etaBild)
float etaBildSpiegel(vec2 p, out int gitter) {
    gitter = -1;
    int N = int(auge.z);
    for (int g = 0; g < N; g++) {
        Netz q = netz[g];
        if (q.lage.z == 0) continue;
        precise float ux = p.x * q.f.w + q.f.x;
        precise float uy = -p.y * q.f.w + q.f.y;
        float fx0 = floor(ux), fy0 = floor(uy);
        int ci = q.n.x + int(fx0), cj = q.n.y + int(fy0);
        if (ci < 0 || cj < 0 || ci >= q.n.z || cj >= q.n.w) continue;
        gitter = g;
        precise float bx = ux - 0.5;
        precise float by = uy - 0.5;
        float gx = floor(bx), gy = floor(by);
        int i0 = q.n.x + int(gx), j0 = q.n.y + int(gy);
        bool nass = nassJetzt(g, artBei(g, ci, cj));
        precise float fx = bx - gx;
        precise float fy = by - gy;
#if defined(UFER_BINDUNG) && !defined(OHNE_S10)
        // seit L8h: eine trockene Zelle neben einer nassen zeigt den Spiegel, wo die Flut des Uferbands (2 m, echtes Gelände)
        // sie unter dem Spiegel erreicht – Löcher hinter Bauwerkskanten des Rasters (Netz.z.w = 1)
        if (!nass && q.z.w > 0.5 && nassSeite(g, ci, cj)) {
            float el = ufLoch(vec2(p.x, -p.y));
            if (el > 0.5 * KEIN) return el;
        }
#endif
        // seit L8f: die Front unter der Zelle (nur, wo im Block nasse und trockene Zellen liegen): davor kein Wasser, dahinter
        // in einer trockenen Zelle der Saum
#ifndef OHNE_S10
        if (q.z.z > 0.5 && frontAm(g, nass, ci, cj, i0, j0, fx, fy, ux, uy) < 0) return KEIN;
#endif
        if (!nass) return q.z.y > 0.5 ? saum(g, ci, cj, i0 == ci ? ci + 1 : i0, j0 == cj ? cj + 1 : j0) : KEIN;
        float eo = etaZelle(g, ci, cj);
        float v00 = nachbar(g, ci, cj, i0, j0, eo), v10 = nachbar(g, ci, cj, i0 + 1, j0, eo);
        float v01 = nachbar(g, ci, cj, i0, j0 + 1, eo), v11 = nachbar(g, ci, cj, i0 + 1, j0 + 1, eo);
        precise float e0 = v00 + (v10 - v00) * fx;
        precise float e1 = v01 + (v11 - v01) * fx;
        precise float e = e0 + (e1 - e0) * fy;
        return e;
    }
    return KEIN;
}

// Abstand längs d bis zur gekrümmten Fläche der Höhe eta (m NHN); < 0: kein Treffer.
float treffen(vec3 d, float eta) {
    float c = eta - auge.x, a = auge.y * dot(d.xz, d.xz), b = d.y;
    float D = b * b + 4.0 * a * c;
    if (c >= 0.0 || D < 0.0) return -1.0;
    float nenner = -b + sqrt(D);
    if (nenner <= 0.0) return -1.0;
    return -2.0 * c / nenner;
}

// Der Strahl d trifft den Spiegel: feste Stelle t = treffen(d, η_Bild(d t)), höchstens 8 Schritte. Ausgabe t, η.
bool suche(vec3 d, out float t, out float eta) {
    float e = auge.w;
    int g;
    t = -1.0;
    eta = KEIN;
    for (int k = 0; k < 8; k++) {
        float tt = treffen(d, e);
        if (tt < 0.0) return false;
        float en = etaBild(d.xz * tt, g);
        if (en == KEIN) return false;
        t = tt;
        eta = en;
        if (abs(en - e) < 1e-4) break;
        e = en;
    }
    t = treffen(d, eta);
    return t > 0.0;
}

// ------------------------------------------------------------------ Optik

float fresnel(float ci, float n) {
    ci = clamp(ci, 0.0, 1.0);
    float st2 = (1.0 - ci * ci) / (n * n), ct = sqrt(max(0.0, 1.0 - st2));
    float rs = (ci - n * ct) / (ci + n * ct), rp = (n * ci - ct) / (n * ci + ct);
    return 0.5 * (rs * rs + rp * rp);
}

// cos des gebrochenen Winkels im Wasser zu cos des Einfalls in Luft
float gebrochen(float ci, float n) { return sqrt(max(0.0, 1.0 - (1.0 - ci * ci) / (n * n))); }

// Dämpfung K = a_w + a_p + b_b (1/m)
vec3 daempfung() { return aW.rgb + aP.rgb + bb.rgb; }

// Normale aus den aufgelösten kurzen Wellen am Ort p (x Ost, z Süd) im Rahmen mit der Senkrechten oben; fuss: Größe
// eines Bildpunkts auf dem Wasser (m). rest: Neigungsvarianz, die der Bildpunkt nicht auflöst (für das Glitzern).
// lang (P8b): Neigung der langen Wellen nach Ost und Nord und ihre Restvarianz; null ohne Seegang (dann wie Stufe 1).
// seit P10d (F103 A): aufgK gibt die aufgelöste Varianz der Kräuselung zurück (für die ganze Varianz der Fläche)
// Seit Wetter W4 (WF33 A): die Ringe der Regentropfen am Ort q (Ost, Nord in m, modulo 64 m) [G]. Tropfen fallen in
// Zellen von 0,35 m, je Zelle einer alle 0,8 s mit einer Wahrscheinlichkeit nach der Regenrate (8 mm/h: in fast jeder);
// der Ring läuft mit 0,25 m/s nach außen, Wellenlänge 3 cm, Breite 2 cm, klingt in 0,35 s ab, Neigung bis 0,15.
// Ergebnis: x, y Neigung (∂η/∂Ost, ∂η/∂Nord), soweit der Bildpunkt sie auflöst; z die Restvarianz der übrigen.
float regenHash(vec2 c) { return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453); }
vec3 regenRinge(vec2 q, float fuss) {
    float rate = regen.x;
    float dichte = clamp(rate / 8.0, 0.04, 0.9);
    const float ZELLE = 0.35, T = 0.8, C = 0.25, LAM = 0.03, SIG = 0.02, TAU = 0.35, NEIG = 0.15;
    float g = clamp(LAM / (2.0 * fuss) - 1.0, 0.0, 1.0);
    float restR = (1.0 - g) * 0.5 * NEIG * NEIG * dichte * 0.35;
    if (g <= 0.0) return vec3(0.0, 0.0, restR);
    vec2 zelle = floor(q / ZELLE);
    vec2 s = vec2(0.0);
    for (int j = -1; j <= 1; j++)
        for (int i = -1; i <= 1; i++) {
            vec2 c = zelle + vec2(i, j);
            float ph = regenHash(c + 0.37) * T;
            float lauf = floor((regen.y + ph) / T);
            vec2 k = c + vec2(lauf * 7.13, lauf * 3.71);
            if (regenHash(k + 1.9) > dichte) continue;
            float alter = mod(regen.y + ph, T);
            vec2 m = (c + vec2(0.2 + 0.6 * regenHash(k + 5.3), 0.2 + 0.6 * regenHash(k + 8.1))) * ZELLE;
            vec2 d = q - m;
            float r = length(d);
            float x = r - C * alter;
            float h = exp(-alter / TAU) * exp(-(x * x) / (SIG * SIG));
            if (h < 1e-3 || r < 1e-4) continue;
            float dr = -NEIG * h * sin(2.0 * L_PI * x / LAM);
            s += dr * d / r;
        }
    return vec3(s * g, restR);
}

// Seit S10d (Seegang Werkbuch 122, SF204 A): Schaumstreifen ab Bft 7 – der Sturm zieht den Schaum der Brecher in Streifen
// längs des Winds (Beaufort: „Schaum in Streifen“ ab 7, „dichte Streifen“ ab 9). Am Ort p (x Ost, z Süd relativ zum
// Auge): Streifen 0,3 bis 1,2 m breit, im Abstand von rund 6 m, 20 bis 80 m lang, ziehen mit 3,5 % U₁₀ [G]; Bedeckung
// über U₁₀ 13,9 bis 24,5 m/s bis 0,6 [G]. Größer als ein Streifen wird der Bildpunkt ihr Mittel.
float stHash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float stRausch(vec2 v) {
    vec2 i = floor(v), f = v - i;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(stHash(i), stHash(i + vec2(1.0, 0.0)), f.x), mix(stHash(i + vec2(0.0, 1.0)), stHash(i + vec2(1.0, 1.0)), f.x), f.y);
}
float schaumStreifen(vec2 p, float fuss) {
    float u = length(seeMehr.xy), w = smoothstep(13.9, 24.5, u);
    if (w <= 0.0 || messAus(MESS_STREIFEN)) return 0.0;
    vec2 e = seeMehr.xy / u;                                           // wohin (Ost, Nord)
    vec2 g = seeAuge.xy + vec2(p.x, -p.y);                             // Ost, Nord (modulo 4096 m)
    float a = dot(g, e) - 0.035 * u * seeAuge.z, c = dot(g, vec2(-e.y, e.x));
    float lam = 6.0, ph = c / lam + 0.8 * stRausch(vec2(a / 40.0, c / 25.0));
    float breite = mix(0.05, 0.2, w) * (0.6 + 0.8 * stRausch(vec2(a / 15.0, c / 9.0 + 3.7)));
    float lauf = smoothstep(0.35, 0.65, stRausch(vec2(a / 60.0 + 7.1, c / 11.0)));
    float mittel = 0.6 * w * mix(0.15, 0.3, w);
    float k = clamp(2.0 - fuss / (breite * lam), 0.0, 1.0);
    if (k <= 0.0) return mittel;
    float d = abs(fract(ph) - 0.5);
    float s = (1.0 - smoothstep(0.5 * breite, breite, d)) * lauf * 0.6 * w;
    return mix(mittel, s, k);
}

// Seit S10a (Seegang Werkbuch 118): Faktor der Kräusel am Ort aus der Windsee (seegang.glsl, seeWerte; sonst 1): Varianz
// mal seeKr, die Wellen mal √seeKr. Am Lee-Ufer, auf den ersten Metern Fetch, bleibt das Wasser so glatt.
float seeKr = 1.0;

vec3 kraeuselungMit(vec2 p, vec3 oben, float fuss, vec3 lang, out float rest, out float aufgK) {
    float gx = 0.0, gn = 0.0, aufg = 0.0;
    float restRegen = 0.0;
    if (regen.x > 0.0) {
        vec3 rr = regenRinge(vec2(p.x + regen.z, -p.y + regen.w), fuss);    // p: x Ost, y Süd relativ zum Auge
        gx += rr.x;
        gn += rr.y;
        restRegen = rr.z;
    }
    // seit S8b: Katzenpfoten – Varianz der Kräusel am Ort, die Wellen mit √(σ²_Ort / σ²)
    float s2 = bild.z, amp = 1.0;
    if (boe.w > 0.0 && boeMehr.z > 0.0) {
        float uOrt;
        s2 = katzenSigma2(p, uOrt);
        amp = sqrt(s2 / max(bild.z, 1e-6));
    }
    if (seeKr < 1.0) {
        s2 *= seeKr;
        amp *= sqrt(seeKr);
    }
    int nw = int(bb.w);
    for (int k = 0; k < nw; k++) {
        vec4 w = welle[k];
        float kk = length(w.xy), lam = 2.0 * L_PI / kk;
        float g = clamp(lam / (2.0 * fuss) - 1.0, 0.0, 1.0);
        // seit S9b-2 (SF172 A): die Wellen kommen nach der Länge geordnet (Wasseroptik.wellen, Band für Band von lang nach
        // kurz); unter dem Bildpunkt bleibt jede weitere auch darunter, also abbrechen statt weiterzählen
        if (g <= 0.0) { if (messAus(MESS_KRAEUSEL_ALT)) continue; break; }
        float c = cos(w.x * p.x - w.y * p.y + w.z) * w.w * g * amp;
        gx += c * w.x / kk;
        gn += c * w.y / kk;
        aufg += g * g * 0.5 * w.w * w.w * amp * amp;
    }
    rest = max(s2 - aufg, bild.w) + lang.z + restRegen;
    aufgK = aufg;
    gx += lang.x;
    gn += lang.y;
    // Fläche y = η(x, z): Normale (−∂η/∂x, 1, −∂η/∂z) mit ∂η/∂z = −∂η/∂Nord
    vec3 o = oben, ost = normalize(vec3(1.0, 0.0, 0.0) - oben * oben.x), sued = normalize(vec3(0.0, 0.0, 1.0) - oben * oben.z);
    return normalize(o - ost * gx + sued * gn);
}

vec3 kraeuselung(vec2 p, vec3 oben, float fuss, out float rest) { float a; return kraeuselungMit(p, oben, fuss, vec3(0.0), rest, a); }

// Smith G1 für Beckmann (Walter u. a. 2007, Gl. 27) für cos zur Normalen c und α = √σ² (wie core.szene.Flaeche.g1)
float smithG1(float c, float alpha) {
    if (c <= 0.0) return 0.0;
    float t = sqrt(max(0.0, 1.0 - c * c)) / c;
    if (t <= 0.0) return 1.0;
    float a = 1.0 / (max(alpha, 1e-4) * t);
    return a < 1.6 ? (3.535 * a + 2.181 * a * a) / (1.0 + 2.276 * a + 2.577 * a * a) : 1.0;
}

// Glitzern einer Lichtquelle nach Cox und Munk: L = E⊥ F p / (4 μ_v μ_n⁴), p = exp(−tan²β / σ²) / (π σ²) um die Normale n;
// seit P11d (A24, Werkbuch HalligHooge Datei 60) mal Schattung und Verdeckung nach Smith G1(v) · G1(l) um n wie die Referenz
// (render.reference.Facette) – ohne sie war das Glitzern bei flachem Blick und tiefer Sonne 1,4- bis 5-mal zu hell
vec3 glanz(vec3 v, vec3 n, vec3 l, vec3 E, float s2) {
    float ln = dot(l, n);
    if (ln <= 0.0) return vec3(0.0);
    vec3 h = normalize(l + v);
    float mn = dot(h, n), mv = dot(v, n);
    if (mn <= 0.0 || mv <= 1e-3) return vec3(0.0);
    float c2 = mn * mn, t2 = (1.0 - c2) / c2;
    float p = exp(-t2 / s2) / (L_PI * s2);
    float al = sqrt(s2);
    return E * fresnel(dot(l, h), aW.w) * p / (4.0 * mv * c2 * c2) * smithG1(mv, al) * smithG1(ln, al);
}

// Licht einer Quelle außerhalb der Luft (lx) am Ort in der Höhe h über dem Meer, durch die Luft gedämpft
vec3 lichtAm(vec3 l, vec3 e, float h) {
    float r = R_BOTTOM + h, q = qAus(h);
    if (trifftBoden(r, q, l.y)) return vec3(0.0);
    return e * durchlaessigkeit(durch, r, q, l.y);
}
