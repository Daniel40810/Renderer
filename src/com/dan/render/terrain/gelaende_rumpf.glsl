// gelaende_rumpf.glsl – render.terrain: der Rumpf von gelaende.frag (seit K6 der Kosten, Seegang Werkbuch 129, eingebunden von
// gelaende.frag und, mit OHNE_S10, von gelaende_ohne10.frag – nur zum Messen, was der Code von S10 kostet, auch wo er nicht läuft).
// gelaende.frag – render.terrain (P6b): Licht auf dem Gelände. Albedo der Klasse mit Struktur, auf Watt und Sand
// dunkler mit der Nässe aus water.wetAge (Halbwertszeit 2 h [G] über der Restnässe, wie mudflat) oder, seit P10b, mit der
// Sättigung surf.wet aus physics.atmos (nass.w = 1); Sonne und Mond mit der
// Durchlässigkeit der Luft und dem Schatten aus der Sicht je Scheitel, Himmelslicht aus der Himmelsansicht. Lambert.
// Seit P9b (12.10) dazu der Boden aus dem Sediment: Rippel als Relief der Normalen, solange ein Bildpunkt sie auflöst, und
// dunkleres Watt mit dem Schlickanteil [G].
// Seit P10c (F96 A) dazu das Sandfegen: ein Schleier aus Körnern des trockenen Sands, wo aeol.q einen Fluss trägt.
// Ausgabe: Leuchtdichte (cd/m²) mal Vorbelichtung; die Luftperspektive legt der Himmel darüber.
#include "/com/dan/render/terrain/gelaende.glsl"
layout(set = 0, binding = 5, std430) readonly buffer Licht { vec4 himmel; vec4 boden; };
layout(set = 0, binding = 6) uniform sampler2D naesse;
layout(set = 0, binding = 7) uniform sampler2D bodenT;   // je Zelle: Rippelhöhe (m), Rippellänge (m), Richtung (rad; 0 = Ost, gegen den Uhrzeigersinn), Schlickanteil; seit S6d-1 2 · ny Zeilen, oben die Wellenrippel (Höhe, Länge, Richtung, 0)
layout(set = 0, binding = 9) uniform sampler2D flugT;    // seit P10c: je Zelle der Fluss des Flugsands nach Ost und nach Nord (kg/(m s)); 1 × 1: keiner
// seit P12a: der Schatten der Häuser (render.bau legt ihn ab; ohne Häuser ist der Faktor genau 1)
#define BAU_SCHATTEN_BILD 10
#define BAU_SCHATTEN_WERTE 11
#include "/com/dan/core/gpu/bauschatten.glsl"
// seit P12b (F132–F134 A): die Gestaltkarte (Atlas der Kacheln: Art, Wasserstand), ihr Kopf mit der Tafel der Kacheln und
// die Himmelsansicht für die Spiegelung im Wasser der Gräben und Fethinge
layout(set = 0, binding = 12) uniform sampler2D gestaltT;
layout(set = 0, binding = 13, std430) readonly buffer GestaltKopf {
    vec4 gLage;     // Südwestecke des Gitters der Kacheln relativ zum Auge (Ost, Nord), Zelle (m), 1 = an
    ivec4 gN;       // Kacheln nach Ost und Nord, Kacheln je Zeile im Atlas, Bildpunkte je Kachel
    vec4 gInfo;     // Zeit (s, für die Kräuselung), Fuß für das Wasser, Fuß für Belag und Gras (m), Zonen der Salzwiese an (1, seit P13b)
    vec4 gProbe;    // für die Prüfung: Stärke der Kräuselung (1), Stärke der Muster (1); sonst 1, 1
    int gSlot[];    // je Kachel des Gitters ihr Platz im Atlas, −1: keine
};
layout(set = 0, binding = 14) uniform sampler2D gestaltAnsicht;
// seit S6c-2 (Seegang Werkbuch 82, SF93 A): das Bild des Auflaufs (physics.swash, swash_bild.comp) – je Zelle (h, Stand
// relativ zum Ruhewasser, Sekunden seit nass oder −1, versickert oberhalb der Front), danach je Zeile der Spülsaum (m quer)
layout(set = 0, binding = 15, std430) readonly buffer SwashBild { vec4 swb[]; };
// seit Wetter W2 (Wetter-Werkbuch 5): das Wetter aus render.wetter – Schatten der Wolken, Nässe, Schnee; ohne Wetter neutral
#define WETTER_WERTE 16
#define WETTER_WOLKEN 17
#include "/com/dan/core/gpu/wetter.glsl"
// seit S10b (Seegang Werkbuch 119): das Uferband aus lauf.Uferfeld (core/gpu/uferband.glsl) – Zunge, Schaum, Glanz,
// Nässe und Spülsaum am Ufer, wo der Löser kein Rechteck hat
#define UFER_BINDUNG 18
#include "/com/dan/core/gpu/uferband.glsl"
// seit S10c (Seegang Werkbuch 120): die Nässe mit Gedächtnis aus lauf.Naessefeld – seit wann trocken, Sickerfläche,
// Kapillarsaum, Trocknen nach dem Wetter, Pfützen in Senken, Albedo nass nach Lekner und Dorf
#define NAESSE_BINDUNG 19
#include "/com/dan/core/gpu/naesse.glsl"
#ifdef MIT_WALD
layout(set = 0, binding = 20) uniform sampler2D waldT;                       // seit Amrum H1: Deckung, Licht am Boden, Anteil Nadelbäume
layout(set = 0, binding = 21, std430) readonly buffer WaldLage { vec4 waldLage; };   // Nordwestecke relativ zum Auge (Ost, Süd), Zelle (m), 1
#endif
layout(push_constant) uniform Push { ivec4 p; };
layout(location = 0) in vec3 vRel;
layout(location = 1) in vec3 vN;
layout(location = 2) in vec3 vAlb;
layout(location = 3) in float vWatt;
layout(location = 4) in float vSicht;
layout(location = 0) out vec4 farbe;

// Nässe einer Zelle (0 … 1); außerhalb des Gitters und NaN: 0
float nasseZelle(ivec2 c) {
    if (c.x < 0 || c.y < 0 || c.x >= nassN.x || c.y >= nassN.y) return 0.0;
    float t = texelFetch(naesse, c, 0).r;
    if (isnan(t)) return 0.0;
    if (nass.w > 0.5) return clamp(t, 0.0, 1.0);          // seit P10b: surf.wet, die Sättigung selbst
    return nass.x + (1.0 - nass.x) * exp2(-max(t, 0.0) / nass.z);
}

// Seit C2b (Werkbuch HalligHooge 138, A52): bilinear zwischen den vier Zellmitten um den Ort; vorher galt die Zelle am Ort,
// und die Nässe stand in Kacheln auf dem Watt (unter flachem Wasser sichtbar). Außerhalb des Gitters wie bisher 0.
float nasse() {
    if (nassN.z == 0) return 0.0;
    vec2 u = vec2((vRel.x - nassLage.x) / nassLage.z, (-vRel.z - nassLage.y) / nassLage.w);
    ivec2 c = ivec2(floor(u));
    if (c.x < 0 || c.y < 0 || c.x >= nassN.x || c.y >= nassN.y) return 0.0;
    vec2 b = u - 0.5, f = b - floor(b);
    ivec2 o = ivec2(floor(b));
    float a00 = nasseZelle(o), a10 = nasseZelle(o + ivec2(1, 0)), a01 = nasseZelle(o + ivec2(0, 1)), a11 = nasseZelle(o + ivec2(1, 1));
    return mix(mix(a00, a10, f.x), mix(a01, a11, f.x), f.y);
}

// Rippel am Ort (P9b): Neigung der Oberfläche nach Ost und Nord; schlick: der Schlickanteil dort. Jede der vier Zellen um
// den Ort trägt ihr eigenes Muster (Kämme quer zur Richtung, Länge und Höhe der Zelle, Phase an ihrer Mitte verankert,
// leicht geschwungen [G]); dazwischen wird die Neigung bilinear gemischt. fuss: Größe eines Bildpunkts am Boden (m) –
// Rippel, die er nicht auflöst, bleiben weg.
vec2 rippel(float fuss, out float schlick) {
    schlick = 0.0;
    if (bodLage.w < 0.5) return vec2(0.0);
    vec2 u = vec2(vRel.x - bodLage.x, -vRel.z - bodLage.y) / bodLage.z, b = u - 0.5;
    ivec2 c0 = ivec2(floor(b));
    vec2 f = b - vec2(c0), g = vec2(0.0);
    float gew = 0.0, sl = 0.0;
    for (int k = 0; k < 4; k++) {
        ivec2 c = c0 + ivec2(k & 1, k >> 1);
        if (c.x < 0 || c.y < 0 || c.x >= bodN.x || c.y >= bodN.y) continue;
        float w = ((k & 1) == 0 ? 1.0 - f.x : f.x) * ((k >> 1) == 0 ? 1.0 - f.y : f.y);
        vec4 t = texelFetch(bodenT, c, 0);
        gew += w;
        sl += w * t.a;
        // seit S6d-1: wo die Welle die Rippel zuletzt geformt hat (obere Hälfte des Bilds), gelten ihre statt der des Stroms.
        // Wellenrippel: symmetrisch, lange gerade Kämme mit spitzem Kamm (zweite Harmonische 0,2 [G]): z = η/2 (cos φ + 0,2 cos 2φ).
        if (bod.w > 0.5) {
            vec4 wt = texelFetch(bodenT, c + ivec2(0, bodN.y), 0);
            if (wt.x > 0.0 && wt.y > 0.0) {
                float aw = clamp(wt.y / (2.0 * fuss) - 1.0, 0.0, 1.0);
                if (aw <= 0.0) continue;
                vec2 dw = vec2(cos(wt.z), sin(wt.z)), rw = (u - (vec2(c) + 0.5)) * bodLage.z;
                float sw = dot(rw, dw), qw = dot(rw, vec2(-dw.y, dw.x));
                // Kämme leicht gebogen und längs ungleich hoch (L4u: ganz gerade sahen sie wie Kord aus) [G]
                float pw = 6.2831853 * sw / wt.y + 0.8 * sin(6.2831853 * qw / (11.0 * wt.y)) + 0.45 * sin(6.2831853 * (qw + 0.6 * sw) / (31.0 * wt.y) + 1.3)
                         + float(c.x * 7 + c.y * 13);
                float aq = 0.8 + 0.2 * sin(6.2831853 * qw / (17.0 * wt.y) + 0.7);
                g += dw * (-w * aw * aq * 3.14159265 * wt.x / wt.y * (sin(pw) + 0.4 * sin(2.0 * pw)));
                continue;
            }
        }
        float auf = clamp(t.y / (2.0 * fuss) - 1.0, 0.0, 1.0);
        if (t.x <= 0.0 || t.y <= 0.0 || auf <= 0.0) continue;
        vec2 dir = vec2(cos(t.z), sin(t.z)), r = (u - (vec2(c) + 0.5)) * bodLage.z;
        float s = dot(r, dir), q = dot(r, vec2(-dir.y, dir.x));
        float ph = 6.2831853 * s / t.y + 1.3 * sin(6.2831853 * q / (7.0 * t.y)) + float(c.x * 7 + c.y * 13);
        g += dir * (-w * auf * 3.14159265 * t.x / t.y * sin(ph));
    }
    if (gew > 0.0) schlick = sl / gew;
    return g * bod.z;
}

// Sandfegen (P10c, F96 A): Deckung des Schleiers aus fliegenden Körnern über dem Boden (0 … 1). Der Fluss q am Ort
// (bilinear zwischen den Mitten der Zellen) gibt die senkrechte optische Dicke q · flug.x; der Blick durchquert die
// Schicht schräg (durch sinB geteilt). Streifen längs des Winds ziehen mit ihm (Mittel rund 1), solange ein Bildpunkt
// quer zum Wind schmaler ist als sie.
float streu(vec2 v) {
    vec3 q = fract(vec3(v.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float rausch(vec2 v) {
    vec2 i = floor(v), f = v - i;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(streu(i), streu(i + vec2(1.0, 0.0)), f.x), mix(streu(i + vec2(0.0, 1.0)), streu(i + vec2(1.0, 1.0)), f.x), f.y);
}
float schleier(float sinB) {
    if (flugLage.w < 0.5) return 0.0;
    vec2 ort = vec2(vRel.x - flugLage.x, -vRel.z - flugLage.y), u = ort / flugLage.z - 0.5;
    ivec2 c0 = ivec2(floor(u));
    vec2 f = u - vec2(c0), q = vec2(0.0);
    for (int k = 0; k < 4; k++) {
        ivec2 c = c0 + ivec2(k & 1, k >> 1);
        if (c.x < 0 || c.y < 0 || c.x >= flugN.x || c.y >= flugN.y) continue;
        vec2 t = texelFetch(flugT, c, 0).rg;
        if (isnan(t.x) || isnan(t.y)) continue;
        q += ((k & 1) == 0 ? 1.0 - f.x : f.x) * ((k >> 1) == 0 ? 1.0 - f.y : f.y) * t;
    }
    float betrag = length(q);
    if (betrag <= 0.0) return 0.0;
    vec2 dir = q / betrag, quer = vec2(-dir.y, dir.x);
    float s = dot(ort, dir) - flug.w * flug.y, c = dot(ort, quer);
    // Größe eines Bildpunkts quer zum Wind (m); Streifen von 0,6 m bleiben, solange er sie auflöst
    vec2 dx = vec2(dFdx(vRel.x), -dFdx(vRel.z)), dy = vec2(dFdy(vRel.x), -dFdy(vRel.z));
    float fq = max(abs(dot(dx, quer)), abs(dot(dy, quer)));
    float auf = flug.z * clamp(0.6 / (2.0 * max(fq, 1e-6)) - 1.0, 0.0, 1.0);
    float a = rausch(vec2(c / 0.6 + 0.9 * sin(s / 11.0), s / 9.0)), b = rausch(vec2(c / 4.0 + 17.0, s / 40.0 + 5.0));
    float m = mix(1.0, 3.4 * a * a * (0.4 + 1.2 * b), auf);
    return 1.0 - exp(-betrag * flug.x * m / sinB);
}

// Lambert-Kugel: mittlere Leuchtdichte ihrer Scheibe je Bestrahlungsstärke quer zum Strahl, mal π / Albedo; c = Kosinus des
// Phasenwinkels α (Sonne – Korn – Auge; α = 0: die Sonne im Rücken des Betrachters).
float kugel(float c) {
    float al = acos(clamp(c, -1.0, 1.0));
    return 2.0 / 3.0 * (sin(al) + (L_PI - al) * c) / L_PI;
}

vec3 sonne(vec3 l, vec3 e, float h) {
    float r = R_BOTTOM + h, q = qAus(h);
    if (trifftBoden(r, q, l.y)) return vec3(0.0);
    return e * durchlaessigkeit(durch, r, q, l.y);
}

// ---- Gestalt (P12b) -------------------------------------------------------------------------------------------------
// Art und Wasserstand eines Texels der Karte (i nach Ost, j nach Nord, vom Südwesten des Gitters); (0, 0) außerhalb.
// Die Kachel und ihr Platz im Atlas werden gemerkt: Die vier Texel um einen Ort liegen fast immer in derselben Kachel.
ivec2 gKachel = ivec2(-1);
int gPlatz = -1;
ivec2 gestaltTexel(ivec2 ij) {
    int N = gN.w;
    if (ij.x < 0 || ij.y < 0) return ivec2(0);
    ivec2 t = ij / N;
    if (t.x >= gN.x || t.y >= gN.y) return ivec2(0);
    if (t != gKachel) { gKachel = t; gPlatz = gSlot[t.y * gN.x + t.x]; }
    int s = gPlatz;
    if (s < 0) return ivec2(0);
    ivec2 l = ij - t * N;
    ivec2 a = ivec2((s % gN.z) * N + l.x, (s / gN.z) * N + (N - 1 - l.y));
    return ivec2(round(texelFetch(gestaltT, a, 0).rg * 255.0));
}

float hashG(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float rauschG(vec2 v) {
    vec2 i = floor(v), f = v - i;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hashG(i), hashG(i + vec2(1.0, 0.0)), f.x), mix(hashG(i + vec2(0.0, 1.0)), hashG(i + vec2(1.0, 1.0)), f.x), f.y);
}
// Steine (Deckwerk, Schotter): Zellen nach Voronoi, je Stein eine Helligkeit, dunkle Fugen; Mittel rund 1 [G].
// Muster blenden mit dem Fuß des Bildpunkts zu ihrem Mittel aus: volle Struktur bis zum Fuß s (kleinste Struktur des
// Musters), keine ab 2 s – so flimmern Fugen nicht; das Mittel bleibt (Prüfstein 13). gProbe.y = 0: kein Muster.
float gFuss;
float detail(float s) { return gProbe.y * clamp(2.0 - gFuss / s, 0.0, 1.0); }
float muster(float m, float mittel, float s) { return mix(mittel, m, detail(s)) / mittel; }
float steine(vec2 p, float groesse) {
    vec2 u = p / groesse, i = floor(u);
    float d1 = 9.0, d2 = 9.0, hell = 1.0;
    for (int y = -1; y <= 1; y++)
        for (int x = -1; x <= 1; x++) {
            vec2 c = i + vec2(x, y), m = c + vec2(hashG(c), hashG(c + 17.0));
            float d = length(u - m);
            if (d < d1) { d2 = d1; d1 = d; hell = 0.75 + 0.5 * hashG(c + 3.7); }
            else if (d < d2) d2 = d;
        }
    float fuge = smoothstep(0.02, 0.10, d2 - d1);
    return mix(0.45, hell, fuge) * 1.08;
}
// Albedo eines Wegbelags am Ort p (Ost, Nord) [G]; Muster mit Mittel rund 1.
vec3 belag(int art, vec2 p, vec3 grund) {
    if (art == 20) return vec3(0.075, 0.075, 0.08) * muster(0.9 + 0.2 * rauschG(p * 9.0), 1.0, 0.11);                 // Asphalt
    if (art == 21) {                                                                                                     // Klinker im Läuferverband
        vec2 u = p / vec2(0.2, 0.1);
        float r = floor(u.y), q = fract(u.x + 0.5 * mod(r, 2.0)), fu = fract(u.y);
        float fuge = (q < 0.05 || fu < 0.1) ? 0.55 : 1.0;                                                                // Mittel 1 − 0,145 · 0,45
        float ton = 0.85 + 0.3 * hashG(vec2(floor(u.x + 0.5 * mod(r, 2.0)), r));
        return vec3(0.20, 0.085, 0.06) * muster(fuge, 0.93475, 0.015) * muster(ton, 1.0, 0.1);
    }
    if (art == 22) return vec3(0.24, 0.22, 0.19) * muster(steine(p, 0.04), 1.0, 0.04);                                  // Schotter
    if (art == 23) {                                                                                                     // Betonspur, Platten 2 m
        float fuge = (fract(p.x / 2.0) < 0.01 || fract(p.y / 2.0) < 0.01) ? 0.6 : 1.0;                                 // Mittel 1 − 0,0199 · 0,4
        return vec3(0.30, 0.29, 0.27) * muster(fuge, 0.99204, 0.02) * muster(0.92 + 0.16 * rauschG(p * 3.0), 1.0, 0.33);
    }
    if (art == 24) return grund * vec3(1.15, 1.0, 0.8) * muster(0.8 + 0.4 * rauschG(p * 4.0), 1.0, 0.25);              // Grasweg: ausgetreten
    if (art == 25) return vec3(0.12, 0.10, 0.07) * muster((fract(p.x / 0.15) < 0.08) ? 0.5 : 1.0, 0.96, 0.015);         // Holz, Bohlen 15 cm
    return grund;
}
// Gras auf Fenne, Salzwiese, Deich und Warft: Feinform unter 1 m (Bulten, Halmbüschel), Mittel 1 [G].
float gras(vec2 p, int art) {
    float m = 1.0 + 0.44 * (rauschG(p * 1.7) - 0.5) * detail(0.6) + 0.36 * (rauschG(p * 7.3 + 11.0) - 0.5) * detail(0.14)
            + 0.24 * (rauschG(p * 23.0 + 5.0) - 0.5) * detail(0.043);
    if (art == 2) m *= muster(0.8 + 0.4 * rauschG(p * 0.6 + 40.0), 1.0, 1.7);                                          // Salzwiese fleckiger
    // P13b (F152 A): Zonen der Salzwiese, je Mittel 1 [G]: Pionierzone lückig (Schlick zwischen den Quellerinseln),
    // untere Salzwiese fleckig wie die Salzwiese, obere dicht mit Horsten, Fenne unten feiner
    if (art == 6) m *= muster(0.55 + 0.9 * step(0.45, rauschG(p * 1.3 + 7.0)), 1.06, 2.0);
    if (art == 7) m *= muster(0.8 + 0.4 * rauschG(p * 0.6 + 40.0), 1.0, 1.7);
    if (art == 8) m *= muster(0.85 + 0.3 * rauschG(p * 2.2 + 17.0), 1.0, 0.5);
    if (art == 9) m *= muster(0.9 + 0.2 * rauschG(p * 1.1 + 23.0), 1.0, 0.9);
    return m;
}
// ---- seit Wetter W6b (Wetter-Werkbuch 9, Befund W6a): Nahstruktur des Sands -------------------------------------------
// Trockener Sand und abgetrocknetes Watt hatten außer den Rippeln aus dem Sediment (nur, wo Wasser sie formte) keine
// Struktur: Aus wenigen Metern füllte die Fläche das Bild glatt und einfarbig („der steile Blick zeigt kein Bild“).
// Dazu jetzt die Körnung der Farbe (vier Maßstäbe, Mittel 1) und auf trockenem Sand Windrippel (Länge 10 cm, Höhe rund
// 5 mm, Kämme leicht gebogen und heller, seit W6d quer zum Wind der Szene [G]); beides blendet mit dem Fuß des Bildpunkts aus wie die
// Muster der Gestalt. Stärke in flugFarbe.w (Gelaendebild.sandStruktur, 0: aus).
// Ort fest in der Welt (m; x Ost, y Süd) aus dem Index der feinsten Stufe, periodisch nach 4096 Zellen – alle Frequenzen
// sind so gewählt, dass 4096 · Zelle ein Vielfaches ihrer Periode ist (keine Naht für Zellen von 1/4, 1/2, 1 m).
vec2 sandOrt() {
    float c = st[0].geo.z;
    return vec2(float(st[0].idx.x & 4095), float(st[0].idx.y & 4095)) * c + vec2(vRel.x - st[0].geo.x, vRel.z - st[0].geo.y);
}
float sandDetail(float fuss, float s) { return clamp(2.0 - fuss / s, 0.0, 1.0); }
// seit W6c (Lauf W6b: Streuung 0,009, zu zart) die Körnung kräftiger, die feinen Maßstäbe stärker
// Seit K5 der Kosten (Seegang Werkbuch 129): Bit 1 von sandWind.w – nur die Maßstäbe rechnen, die der Bildpunkt noch
// auflöst (die anderen tragen genau 0 bei; vorher je Bildpunkt alle vier Rauschfelder)
bool kostenK5() { return (int(sandWind.w + 0.5) & 2) != 0; }
bool kostenK2() { return (int(sandWind.w + 0.5) & 1) != 0; }
float sandKorn(vec2 sp, float fuss) {
    if (kostenK5()) {
        float s = 1.0, d;
        d = sandDetail(fuss, 0.5);
        s += d > 0.0 ? 0.14 * (rauschG(sp * 1.0) - 0.5) * d : 0.0;
        d = sandDetail(fuss, 0.12);
        s += d > 0.0 ? 0.16 * (rauschG(sp * 4.0 + 11.0) - 0.5) * d : 0.0;
        d = sandDetail(fuss, 0.03);
        s += d > 0.0 ? 0.16 * (rauschG(sp * 16.0 + 5.0) - 0.5) * d : 0.0;
        d = sandDetail(fuss, 0.008);
        s += d > 0.0 ? 0.14 * (rauschG(sp * 64.0 + 3.0) - 0.5) * d : 0.0;
        return s;
    }
    return 1.0 + 0.14 * (rauschG(sp * 1.0) - 0.5) * sandDetail(fuss, 0.5) + 0.16 * (rauschG(sp * 4.0 + 11.0) - 0.5) * sandDetail(fuss, 0.12)
               + 0.16 * (rauschG(sp * 16.0 + 5.0) - 0.5) * sandDetail(fuss, 0.03) + 0.14 * (rauschG(sp * 64.0 + 3.0) - 0.5) * sandDetail(fuss, 0.008);
}
vec3 rauschGD(vec2 v);    // unten (Auflauf)
// Ein Feld der Windrippel mit fester Richtung d (Bogenmaß, von Ost nach Süd): Kämme quer zu d (Länge 10 cm), gebogen
// durch eine Verzerrung der Phase W(q, s) – Rauschen über rund 8 m längs der Kämme und 32 m quer, Stärke A (rad) [G].
// Seit W6f: Bis W6e drehte ein Rauschen die Richtung selbst; gedreht wird dabei um den Ursprung des Orts, Kilometer
// entfernt, und die Phase änderte sich über den Bildpunkt um ein Vielfaches – die Rippel wurden je nach Ort zwei- bis
// zehnmal zu fein und flimmerten (Lauf W6e, W6_Rippel_Japsand_*.png). Die Verzerrung neigt die Kämme meist um 5°
// (mit Wind; ohne 10°), höchstens um rund 20° (35°), ändert die Länge kaum (± 2 %); kv ist der Verlauf der Phase.
vec2 sandRippelFeld(vec2 sp, float d, float A, float aw, out float hell) {
    const float LAM = 0.1, K = 6.2831853 / LAM, L = 8.0, KM = 6.2831853 / (10.0 * LAM);
    vec2 dw = vec2(cos(d), sin(d)), qw = vec2(-dw.y, dw.x);                       // quer zu den Kämmen, längs (Ost, Süd)
    float s = dot(sp, dw), q = dot(sp, qw);
    vec3 w = rauschGD(vec2(q / L, s / (4.0 * L)) + vec2(17.0 + 31.0 * d, 5.0));
    float mq = KM * q;
    float ph = 6.2831853 * fract(s / LAM + (0.9 * sin(mq) + A * (w.x - 0.5)) / 6.2831853);   // in Umläufen, dann klein
    vec2 kv = K * dw + 0.9 * KM * cos(mq) * qw + A * (w.y / L * qw + w.z / (4.0 * L) * dw);
    float hoch = 0.005 * (0.7 + 0.3 * rauschG(sp * 0.75 + 9.0));
    hell = 1.0 + 0.10 * aw * (cos(ph) + 0.35 * cos(2.0 * ph));
    return kv * (-aw * 0.5 * hoch * (sin(ph) + 0.35 * sin(2.0 * ph)));
}
// Neigung der Windrippel (dz/dOst, dz/dSüd) mit Gewicht aw (0 … 1); hell: Faktor der Albedo, Kämme heller, Täler dunkler
// (feiner Sand, Schwerminerale in den Tälern, Schatten des Himmels; Mittel 1 [G]) – seit W6c, damit die Rippel auch bei
// flacher Sonne von vorn und bei bedecktem Himmel zu sehen sind.
// Seit W6d quer zum Wind der Szene (Gelaendebild.wind: folgt ihm, solange er Sand bewegt); ohne Wind eine feste Richtung.
// Seit W6f in Schritten von 15°: Jede Richtung ist ein festes Feld in der Welt; dreht der Wind, blendet das eine Feld
// über ein Zehntel des Schritts ins nächste (dort liegen kurz zwei Scharen übereinander, wie nach einem Winddreher).
// Eine stetig gedrehte Richtung ließe die Rippel bei jedem Schritt des Winds um den fernen Ursprung wandern [G].
vec2 sandRippel(vec2 sp, float aw, out float hell) {
    const float SEKTOR = 0.26179939;                                             // 15°
    bool wind = sandWind.y > 0.5;
    float d = wind ? sandWind.x : 0.0, A = wind ? 120.0 : 240.0;                 // gebogen: mit Wind schwächer [G]
    float u = d / SEKTOR, j = floor(u), f = smoothstep(0.45, 0.55, u - j);
    float h0 = 1.0, h1 = 1.0;
    vec2 g0 = vec2(0.0), g1 = vec2(0.0);
    if (f < 1.0) g0 = sandRippelFeld(sp, j * SEKTOR, A, aw, h0);
    if (f > 0.0) g1 = sandRippelFeld(sp, (j + 1.0) * SEKTOR, A, aw, h1);
    hell = mix(h0, h1, f);
    return mix(g0, g1, f);
}
// Rauschen mit seiner Ableitung (Wert, d/dx, d/dy), dasselbe Feld wie rauschG.
vec3 rauschGD(vec2 v) {
    vec2 i = floor(v), f = v - i;
    vec2 u = f * f * (3.0 - 2.0 * f), du = 6.0 * f * (1.0 - f);
    float a = hashG(i), b = hashG(i + vec2(1.0, 0.0)), c = hashG(i + vec2(0.0, 1.0)), d = hashG(i + vec2(1.0, 1.0));
    float k = a - b - c + d;
    return vec3(a + (b - a) * u.x + (c - a) * u.y + k * u.x * u.y, du.x * ((b - a) + k * u.y), du.y * ((c - a) + k * u.x));
}
// ---- Auflauf (S6c-2) -------------------------------------------------------------------------------------------------
// Im Rechteck des Lösers: Film (Spiegel), nasser Sand (glänzt, solange er eben abgelaufen ist; dunkel, solange er nass ist;
// trocknet mit der Halbwertszeit der Nässe), Spülsaum an der höchsten Linie. Über SW_NETZ zeichnet das Wasser (netz) den
// Löser; darunter das Gelände den Film [G]. Konstanten [G]:
const float SW_FILM_MIN = 0.0005, SW_FILM_VOLL = 0.003, SW_NETZ = 0.03;   // m: Film sichtbar ab, voll ab; Netz ab
const float SW_GLANZ_TAU = 4.0;       // s: Glanz des eben abgelaufenen Sands
const float SW_F_DUNKEL = 0.005;      // m: versickertes Wasser oberhalb der Front für volle Abdunklung
const float SW_SAUM_BREITE = 0.3;     // m: Breite des Spülsaums
const float SW_GRAS = 0.35;           // Anteil der Abdunklung auf Gras, Klei, Deckwerk (Watt und Sand: 1)
float swF = 0.0, swGlanz = 0.0, swNass = 0.0, swSaum = 0.0;   // Film (0 … 1), Glanz, Nässe, Saum
vec2 swNeig = vec2(0.0);                                        // Neigung des Films nach Ost, Nord
// Werte der Zelle (i, j): (Film, Glanz, Nässe, Stand); außerhalb 0
vec4 swZelle(int i, int j) {
    i = clamp(i, 0, swN.x - 1); j = clamp(j, 0, swN.y - 1);
    vec4 c = swb[j * swN.x + i];
    if (c.y >= 1e28) return vec4(0.0);
    float film = smoothstep(SW_FILM_MIN, SW_FILM_VOLL, c.x);
    float alter = c.z <= -1e29 ? 1e9 : max(0.0, intBitsToFloat(swN.w) - c.z);   // seit S6c-2b: zuletzt nass absolut
    float glanz = max(film, exp(-alter / SW_GLANZ_TAU));
    float nass0 = c.z <= -1e29 ? 0.0 : exp2(-alter / max(nass.z, 1.0));
    float n = max(max(film, glanz), max(clamp(c.w / SW_F_DUNKEL, 0.0, 1.0), nass0));
    return vec4(film, glanz, n, c.y);
}
// Wasser der Zelle (m; Fels 0), seit S6c-2b
float swH(int i, int j) { vec4 c = swb[clamp(j, 0, swN.y - 1) * swN.x + clamp(i, 0, swN.x - 1)]; return c.y >= 1e28 ? 0.0 : c.x; }
// Liest das Bild am Ort (relativ zum Auge); false außerhalb des Rechtecks
bool swashAmOrt() {
    if (swN.z == 0) return false;
    vec2 d = vec2(vRel.x, -vRel.z) - swLage.xy;
    float x = dot(d, swLage.zw), y = dot(d, swAchse.xy), dx = swAchse.z;
    if (x < 0.0 || y < 0.0 || x >= float(swN.x) * dx || y >= float(swN.y) * dx) return false;
    vec2 u = vec2(x, y) / dx - 0.5;
    // seit S6e (Seegang Werkbuch 85, A21): Film, Glanz, Nässe und Wasser als quadratischer B-Spline über die 3 × 3 Zellen um
    // die nächste Mitte wie das Netz (wasser.glsl, swFlaeche); bilinear zeigten die Ränder an 1-m-Zellen Treppen (L4y)
    ivec2 mc = ivec2(floor(u + 0.5));
    vec2 dd = u - vec2(mc);
    vec3 wx = vec3(0.5 * (0.5 - dd.x) * (0.5 - dd.x), 0.75 - dd.x * dd.x, 0.5 * (0.5 + dd.x) * (0.5 + dd.x));
    vec3 wy = vec3(0.5 * (0.5 - dd.y) * (0.5 - dd.y), 0.75 - dd.y * dd.y, 0.5 * (0.5 + dd.y) * (0.5 + dd.y));
    vec3 dwx = vec3(dd.x - 0.5, -2.0 * dd.x, 0.5 + dd.x), dwy = vec3(dd.y - 0.5, -2.0 * dd.y, 0.5 + dd.y);
    vec4 m = vec4(0.0);
    float hb = 0.0, hmin = 1e9, gx = 0.0, gy = 0.0;
    for (int bb = 0; bb < 3; bb++)
        for (int aa = 0; aa < 3; aa++) {
            ivec2 cc = mc + ivec2(aa - 1, bb - 1);
            vec4 z = swZelle(cc.x, cc.y);
            float hz = swH(cc.x, cc.y), w = wx[aa] * wy[bb];
            m += w * z;
            hb += w * hz;
            hmin = min(hmin, hz);
            gx += dwx[aa] * wy[bb] * z.w;
            gy += wx[aa] * dwy[bb] * z.w;
        }
    // seit S6c-2b (Befund L4p: helle Flecken unter tiefem Wasser): Film, Glanz und Saum nur, wo das Netz nicht zeichnet; unter
    // dem Netz spiegelt dessen Fläche, und der Glanz des Grunds ging als Albedo in die Säule (ρ = π L_u / E über 1)
    float ohneNetz = 1.0 - smoothstep(SW_NETZ - 0.01, SW_NETZ, hb);
    swF = m.x * ohneNetz;
    swGlanz = m.y * ohneNetz;
    swNass = m.z;
    // Neigung des Spiegels aus dem Stand der Nachbarn (nur wo alle Wasser tragen), in Ost und Nord; seit S6e aus dem B-Spline
    gx /= dx;
    gy /= dx;
    if (hmin <= 0.0) { gx = 0.0; gy = 0.0; }
    swNeig = clamp(gx, -0.3, 0.3) * swLage.zw + clamp(gy, -0.3, 0.3) * swAchse.xy;
    // Spülsaum: an der höchsten Linie der Zeile, unregelmäßig (Rauschen längs und quer) [G]; seit S6e zwischen den Mitten
    // zweier Zeilen linear (je Zeile fest gab an 1-m-Zellen eine Treppe, L4y)
    int j0 = clamp(int(floor(u.y)), 0, swN.y - 1), j1 = min(j0 + 1, swN.y - 1);
    float fj = clamp(u.y - float(j0), 0.0, 1.0);
    int k0 = floatBitsToInt(swb[swN.x * swN.y + j0].x), k1 = floatBitsToInt(swb[swN.x * swN.y + j1].x);   // seit S6c-2b: Index der Zelle + 1 (0: keine)
    int ks = max(k0, k1);
    float xs = k0 > 0 && k1 > 0 ? (mix(float(k0), float(k1), fj) - 0.5) * dx : (float(ks) - 0.5) * dx;
    if (ks > 0) {
        float wob = 0.12 * (rausch(vec2(y * 0.9, 3.1)) - 0.5) + 0.05 * (rausch(vec2(y * 4.0, 7.7)) - 0.5);
        float d0 = abs(x - xs - wob);
        swSaum = (1.0 - smoothstep(0.25 * SW_SAUM_BREITE, 0.5 * SW_SAUM_BREITE, d0)) * (0.55 + 0.45 * rausch(vec2(x * 6.0, y * 6.0))) * ohneNetz;
    }
    return true;
}

// ---- Uferband (S10b) -------------------------------------------------------------------------------------------------
// Außerhalb des Rechtecks des Lösers dieselben Größen wie dort (Film, Glanz, Nässe, Saum) aus dem Ereignismodell, dazu
// der Schaum der Zunge und die Spitzen, die der Rücklauf liegen lässt (Muster ufMuster, mit dem Wind treibend: 3 % U₁₀ [G]).
float ufSchaum = 0.0;
bool uferAmOrt(float fuss) {
    vec2 q = vec2(vRel.x, -vRel.z);
    float hWelt = vRel.y + auge.x + dot(vRel.xz, vRel.xz) * auge.y;
    vec4 uf, ub;
    if (!ufLand(q, hWelt, uf, ub)) return false;
    swF = smoothstep(SW_FILM_MIN, SW_FILM_VOLL, uf.x);
    swGlanz = max(swF, uf.z);
    swNass = max(ub.x, uf.z);
    vec2 welt = q + ufMehr.yz;
    if (ub.z > 0.5) {
        // seit L8b7: schmaler, unruhiger und mit Lücken (vorher ein gleichmäßiger heller Strich längs des Ufers) [G]
        float wob = 0.35 * (rausch(welt * 0.7) - 0.5) + 0.1 * (rausch(welt * 3.0 + vec2(7.7, 1.3)) - 0.5);
        float luecken = smoothstep(0.35, 0.6, rausch(welt * 0.45 + vec2(3.3, 8.1)));
        swSaum = (1.0 - smoothstep(0.1 * SW_SAUM_BREITE, 0.3 * SW_SAUM_BREITE, abs(ub.y - wob))) * luecken * (0.3 + 0.4 * rausch(welt * 6.0)) * (1.0 - swF);
    }
    vec2 drift = 0.03 * ufRicht.zw * ufMehr.x;
    if (uf.y > 0.01) ufSchaum = uf.y * ufMuster(welt - drift, fuss, uf.y);
    if (uf.w > 0.01) ufSchaum = max(ufSchaum, 0.7 * uf.w * ufMuster(welt - drift + vec2(3.7, 9.1), fuss, 0.25 * uf.w));
    return true;
}

// ---- seit S10d (Seegang Werkbuch 122, SF204 A): Schaumflocken am Luv-Ufer ab Bft 7 --------------------------------------
// Bei auflandigem Sturm treibt Schaum aus der Brandung an Land und bleibt hinter der Grenze des Auflaufs liegen: Flecken
// von 0,5 bis 2 m, die mit dem Wind ziehen (0,08 U₁₀ [G]); Bedeckung ab Bft 7 (13,9 m/s), voll ab Bft 9 (20,8 m/s), das
// Band reicht von 3 m vor der Grenze des Auflaufs R₂ bis 2 + 10 m dahinter [G]. Albedo wie frischer Schaum.
float schaumFlocken(float fuss) {
    if (sandWind.z > 0.5) return 0.0;
    float u = length(ufRicht.zw), w = smoothstep(13.9, 20.8, u);
    if (w <= 0.0) return 0.0;
    vec2 q = vec2(vRel.x, -vRel.z);
    UfOrt o;
    if (!ufFeld(q, o) || o.hsRoh < 0.05) return 0.0;
    float auf = -dot(o.n, ufRicht.zw) / u;                              // n̂ zeigt seewärts, der Wind wohin: auflandig > 0
    if (auf <= 0.1) return 0.0;
    float hWelt = vRel.y + auge.x + dot(vRel.xz, vRel.xz) * auge.y;
    if (hWelt < o.eta0) return 0.0;
    float r = ufR2(max(o.hsRoh, 0.01), UF_G * o.tp * o.tp / UF_PI2, o.tanb);
    float d = (hWelt - o.eta0 - r) / max(o.tanb, 0.01);
    float band = smoothstep(-3.0, -0.5, d) * (1.0 - smoothstep(2.0, 2.0 + 10.0 * w, d));
    if (band <= 0.0) return 0.0;
    vec2 zug = vec2(ufRicht.z, -ufRicht.w) * (0.08 * ufMehr.x);         // im Raum Ost/Süd
    vec2 p = sandOrt() - zug;
    float k = clamp(0.5 / max(fuss, 1e-3) - 1.0, 0.0, 1.0);
    float fleck = mix(0.25 * w, smoothstep(0.72 - 0.17 * w, 0.85, rausch(p * 0.9 + vec2(3.1, 8.4)) * 0.7 + 0.3 * rausch(p * 3.1)), k);
    return 0.85 * w * min(1.0, 1.5 * auf) * band * fleck;
}

// ---- Nässe mit Gedächtnis (S10c) ----------------------------------------------------------------------------------------
// Sättigung, Glanz und Pfütze am Ort aus dem Feld (naesse.glsl); unter dem Ruhewasser nur nass (dort zeichnet das Wasser).
// Pfützen, die ein Bildpunkt nicht mehr auflöst (fuss über 0,3 … 1,5 m), nur noch zu 35 % [G]: sonst stehen sie in der
// Ferne als weiße Striche (Spiegel des Himmels unter streifendem Blick) und flimmern beim Gehen.
float naS = 0.0, naG = 0.0, naP = 0.0;
// seit S10d (Seegang Werkbuch 122, SF203 A): Teek-Linie (Dichte) und Schlickfilm auf Gras (Anteil) aus dem Höchststand
float naTeekD = 0.0, naSchlickF = 0.0;
const vec3 TEEK_DUNKEL = vec3(0.10, 0.085, 0.06), TEEK_HALM = vec3(0.36, 0.30, 0.18), TEEK_SCHALE = vec3(0.55, 0.52, 0.46);   // [G]
const vec3 SCHLICK_FILM = vec3(0.29, 0.26, 0.21);                     // trockener Schlick auf den Halmen [G]
bool naesseAmOrt(float watt, float schlick, float fuss) {
    vec2 q = vec2(vRel.x, -vRel.z);
    if (!naInnen(q)) return false;
    float hWelt = vRel.y + auge.x + dot(vRel.xz, vRel.xz) * auge.y;
    if (naDrueber(q, hWelt)) return false;                              // seit L8e3 (A48): darüber nichts zu lesen
    NaOrt e;
    if (!naFeld(q, e)) return false;
    // der Auflauf zählt nur über dem Ruhewasser (darunter ist der Ort ohnehin nass); seit A48 aus dem Feld (je Zelle aus dem
    // Uferband vorgerechnet) statt je Bildpunkt aus dem Uferband
    float r = hWelt > e.e0.x ? e.r : 0.0;
    // seit S10d: Teek und Schlickfilm, auch wo das Feld die Nässe nicht mehr kennt (der Höchststand reicht sieben Tage zurück)
    if (e.hoch > 0.5 * NA_NIE && hWelt > e.e0.x && sandWind.z < 0.5) {   // sandWind.z = 1: Spuren aus (Gelaendebild.spurenAn)
        vec2 sp = sandOrt();
        // seit K2 der Kosten (Seegang Werkbuch 129): das Rauschen nur, wo das Band der Linie liegen kann – außerhalb von
        // d ∈ (−3, B/2 + 0,25) m gibt naTeek für jedes u genau 0 (Versatz höchstens ± NA_TEEK_UNRUHE)
        bool k2 = kostenK2();
        float tbT = max(0.01, e.rest.y), dRand = NA_TEEK_UNRUHE + 0.01, dHinten = -3.0 - dRand, dVorn = 0.5 * NA_TEEK_BREITE + 0.25 + dRand;
        float d1 = (hWelt - e.hoch - r) / tbT;
        if (!k2 || (d1 > dHinten && d1 < dVorn)) {
            float u = rausch(sp * 0.25 + vec2(1.7, 4.2));
            naTeekD = naTeek(hWelt, e.hoch, r, e.rest.y, e.e0.x, u);
        }
        // seit A55: eine zweite, jüngere Linie der letzten Tide, wo sie deutlich unter dem Höchststand blieb (dünner) [G]
        if (e.hoch2 > 0.5 * NA_NIE && e.hoch2 < e.hoch - NA_TEEK_STAFFEL) {
            float d2 = (hWelt - e.hoch2 - r) / tbT;
            if (!k2 || (d2 > dHinten && d2 < dVorn))
                naTeekD = max(naTeekD, 0.6 * naTeek(hWelt, e.hoch2, r, e.rest.y, e.e0.x, rausch(sp * 0.25 + vec2(6.3, 0.8))));
        }
        naTeekD *= e.rest.w;
        if (naTeekD > 0.0) {
            // Flecken: Lücken auf rund 1 m, in der Ferne ihr Mittel [G]
            float k = clamp(1.0 / max(fuss, 1e-3) - 1.0, 0.0, 1.0);
            naTeekD *= k2 && k <= 0.0 ? 0.6 : mix(0.6, smoothstep(0.2, 0.55, rausch(sp * 1.1 + vec2(9.1, 2.6))), k);
        }
        naSchlickF = naSchlickfilm(hWelt, e.hoch, e.e0.x, watt) * e.rest.w;
    }
    // seit L8p (SF216 A): im Band vor der Reichweite blendet S10 aus (Teek, Schlickfilm, Sättigung, Glanz, Pfütze)
    float wR = naReich(q);
    if (wR < 1.0) { naTeekD *= wR; naSchlickF *= wR; }
    vec4 o;
    float td;
    if (!naesseAus(e, hWelt, watt, schlick, r, o, td)) return naTeekD > 0.0 || naSchlickF > 0.0;
    naS = o.x * o.w;
    naG = o.y * o.w;
    if (naG < 0.03) naG = 0.0;                                          // schwächerer Glanz ist nicht zu sehen [G]
    naP = o.z * o.w * (hWelt < e.e0.x ? 1.0 : mix(1.0, 0.35, smoothstep(0.3, 1.5, fuss)));   // der Film unter dem Ruhewasser bleibt
    if (wR < 1.0) { naS *= wR; naG *= wR; naP *= wR; }
    return true;
}

// Seit K2 der Kosten: ab diesem Fuß (m) blendet die Kräuselung auf Film und Pfütze zu ihrem Mittel (keiner) aus [G]
const vec2 KR_FERN = vec2(0.25, 0.5);
// Kräuselung auf kleinem Wasser [G]: Neigung aus zwei ziehenden Rauschfeldern (Ableitung geschlossen), Stärke rund 0,04.
vec2 kraeusel(vec2 p, float t) {
    vec3 a = rauschGD(p * 1.3 + vec2(t * 0.35, t * 0.2)), b = rauschGD(p * 4.1 - vec2(t * 0.6, -t * 0.4));
    return 0.006 * (1.3 * a.yz + 0.5 * 4.1 * b.yz);
}

void main() {
    float fuss = max(length(vec2(dFdx(vRel.x), dFdx(vRel.z))), length(vec2(dFdy(vRel.x), dFdy(vRel.z))));
    if (verdeckt(p.x, vRel.xz)) discard;
    vec3 n = normalize(vN);
    float h = max(0.5, vRel.y + auge.x), schlick, watt = clamp(vWatt, 0.0, 1.0);
    vec2 gr = rippel(fuss, schlick) * watt;
    n = normalize(n + vec3(-gr.x, 0.0, gr.y));
    // seit S6c-2: im Rechteck des Auflaufs die Nässe aus dem Löser (die stärkere von beiden; auf Gras, Klei, Deckwerk schwächer)
    bool imSwash = swashAmOrt();
    bool imUfer = !imSwash && uferAmOrt(fuss);                          // seit S10b
    float schlickA = clamp(schlick / max(bod.y, 1e-6), 0.0, 1.0) * watt;
    bool imNaesse = naesseAmOrt(watt, schlickA, fuss);                  // seit S10c
    float flocken = schaumFlocken(fuss);                                // seit S10d
    bool imFlocken = flocken > 0.0;
    ufSchaum = max(ufSchaum, flocken);
    float nasseAll = nasse() * watt;
    if (imSwash || imUfer) nasseAll = max(nasseAll, swNass * mix(SW_GRAS, 1.0, watt));
    if (imNaesse) {
        nasseAll = max(nasseAll, naS * mix(SW_GRAS, 1.0, watt));
        swGlanz = max(swGlanz, naG);
        swF = max(swF, naP);
    }
    // seit S10c: mit dem Feld der Nässe die Albedo nass nach Lekner und Dorf (sonst wie bisher die feste Abdunklung nass.y)
    // seit S10d: auf Gras, das bis zum Höchststand überflutet war, ein Film aus Schlick (trocken heller, nass dunkel)
    vec3 aT = naSchlickF > 0.0 ? mix(vAlb, SCHLICK_FILM, naSchlickF) : vAlb;
    vec3 a = (naAn() ? mix(aT, naAlbedo(aT), nasseAll) : aT * (1.0 - nass.y * nasseAll)) * (1.0 - bod.x * clamp(schlick / max(bod.y, 1e-6), 0.0, 1.0) * watt);
    // seit S10d: die Teek-Linie – dunkles Treibsel mit Reet und Schalen (Muster bis rund 0,1 m, fern ihr Mittel), matt [G]
    if (naTeekD > 0.0) {
        vec2 sp = sandOrt();
        float k = clamp(0.15 / max(fuss, 1e-3) - 1.0, 0.0, 1.0);
        bool fern = kostenK2() && k <= 0.0;                                 // seit K2: fern ohne die Rauschfelder (k = 0: ihr Mittel)
        float halm = fern ? 0.3 : mix(0.3, smoothstep(0.5, 0.8, rausch(sp * vec2(9.0, 3.0) + vec2(2.1, 7.7))), k);
        float schale = fern ? 0.04 : mix(0.04, smoothstep(0.86, 0.97, rausch(sp * 14.0 + vec2(5.5, 1.9))), k);
        vec3 aTeek = mix(mix(TEEK_DUNKEL, TEEK_HALM, halm), TEEK_SCHALE, schale);
        aTeek = mix(aTeek, naAlbedo(aTeek), nasseAll);
        a = mix(a, aTeek, clamp(naTeekD, 0.0, 1.0));
        swGlanz *= 1.0 - clamp(naTeekD, 0.0, 1.0);
    }
    // seit Wetter W2: nasser Boden ist dunkler (30 %, auf dem Watt schon gerechnet) [G]; Sonne und Mond durch die Wolken am Ort
    float wn = wetterNass();
    a *= 1.0 - 0.3 * wn * (1.0 - watt);
    // seit Wetter W6b: Nahstruktur des Sands (Körnung überall auf Watt und Sand; Windrippel, wo er trocken ist und das
    // Sediment keine Rippel trägt)
    float sandS = flugFarbe.w * watt;
    if (sandS > 0.0 && fuss < 1.0) {
        vec2 sp = sandOrt();
        a *= mix(1.0, sandKorn(sp, fuss), sandS);
        // trocken ab der Restnässe gezählt (sonst trug knochentrockener Sand höchstens 40 % der Rippel, Befund W6d); die Flut
        // löscht Windrippel, Regen nicht (wn bleibt draußen)
        float nRest = nass.w > 0.5 ? 0.0 : nass.x;
        float trocken = 1.0 - smoothstep(nRest + 0.05, nRest + 0.35, nasseAll);
        float aw = sandS * trocken * clamp(0.1 / (2.0 * fuss) - 1.0, 0.0, 1.0) * (1.0 - clamp(8.0 * length(gr), 0.0, 1.0));
        if (aw > 0.0) {
            float hell;
            vec2 gs = sandRippel(sp, aw, hell);
            n = normalize(n + vec3(-gs.x, 0.0, -gs.y));
            a *= hell;
        }
    }
    float wsS = wetterSonne(vRel, hw.sonne.xyz), wsM = wetterSonne(vRel, hw.mond.xyz);
    // Seit P12a der Schatten der Häuser auf Sonne oder Mond; ohne Häuser (bauInfo.x = 0) genau der Ausdruck wie vorher
    float bs = bauSchatten(vRel, normalize(vN)), bsS = bauInfo.y < 0.5 ? bs : 1.0, bsM = bauInfo.y > 0.5 ? bs : 1.0;
    vec3 sonneHier = sonne(hw.sonne.xyz, hw.sonneE.rgb * hw.farbe.rgb, h);   // seit A48: einmal je Bildpunkt (vorher bis zu viermal)
    vec3 E;
    if (bauInfo.x > 0.5)
        E = sonneHier * max(0.0, dot(n, hw.sonne.xyz)) * (vSicht * bsS * wsS)
          + sonne(hw.mond.xyz, hw.mondE.rgb * hw.farbeM.rgb, h) * max(0.0, dot(n, hw.mond.xyz)) * bsM * wsM
          + himmel.rgb * (0.5 + 0.5 * n.y) + boden.rgb * (0.5 - 0.5 * n.y);
    else
        E = sonneHier * max(0.0, dot(n, hw.sonne.xyz)) * vSicht * wsS
          + sonne(hw.mond.xyz, hw.mondE.rgb * hw.farbeM.rgb, h) * max(0.0, dot(n, hw.mond.xyz)) * wsM
          + himmel.rgb * (0.5 + 0.5 * n.y) + boden.rgb * (0.5 - 0.5 * n.y);
#ifdef MIT_WALD
    // seit Amrum H1: unter den Kronen kommt nur ein Teil des Himmels an, grünlich; ein Boden aus Streu, Moos und Gras [G]
    {
        vec4 w = texture(waldT, (vRel.xz - waldLage.xy) / (waldLage.z * vec2(textureSize(waldT, 0))));
        if (w.r > 0.01) {
            vec3 hi = himmel.rgb * (0.5 + 0.5 * n.y) + boden.rgb * (0.5 - 0.5 * n.y);
            E = max(E - hi, vec3(0.0)) + hi * w.g * mix(vec3(0.82, 1.0, 0.74), vec3(1.0), w.g)
              + sonneHier * wsS * vec3(0.040, 0.050, 0.026) * max(0.2, hw.sonne.y) * w.r;     // im Laub gestreute Sonne
            vec2 sp = sandOrt();
            float d1 = clamp(2.0 - fuss / 0.5, 0.0, 1.0), d2 = clamp(2.0 - fuss / 0.08, 0.0, 1.0), d3 = clamp(2.0 - fuss / 0.02, 0.0, 1.0);
            float g1 = rauschG(sp * 0.25 + 3.0), g2 = rauschG(sp * 1.0 + 19.0), g3 = rauschG(sp * 5.0 + 7.0), g4 = rauschG(sp * vec2(38.0, 21.0) + 2.0), g5 = rauschG(sp * vec2(17.0, 44.0) + 9.0);
            float moos = smoothstep(0.42, 0.62, 0.6 * g1 + 0.4 * mix(0.5, g2, d1) + 0.12 * (g3 - 0.5) * d2);
            vec3 streu = mix(vec3(0.105, 0.082, 0.056), vec3(0.068, 0.051, 0.035), mix(0.5, g3, d2)) * (1.0 + 0.7 * (max(g4, g5) - 0.62) * d3);
            vec3 gruen = mix(vec3(0.050, 0.066, 0.022), vec3(0.082, 0.092, 0.036), mix(0.5, g2, d1)) * (1.0 + 0.5 * (g4 - 0.5) * d3 + 0.4 * (g3 - 0.5) * d2);
            vec3 laub = mix(vec3(0.105, 0.078, 0.046), vec3(0.055, 0.075, 0.028), smoothstep(0.35, 0.6, 0.5 * g1 + 0.5 * mix(0.5, g2, d1)));
            vec3 waldboden = mix(laub * (1.0 + 0.5 * (g3 - 0.5) * d2), mix(streu, gruen, moos), smoothstep(0.2, 0.7, w.b));
            a = mix(a, waldboden * (1.0 - 0.3 * wn), smoothstep(0.15, 0.75, w.r) * (1.0 - watt));
        }
    }
#endif
    vec3 L = a / L_PI * E;
    // ---- seit P12b: Gestalt des Geländes (ohne Karte oder ausgeschaltet bleibt L, wie es ist)
    gFuss = fuss;
    float grundFaktor = 1.0, wasserAnteil = 0.0;
    if (gLage.w > 0.5 && fuss < 2.0 * gInfo.y) {
        vec2 ort = vec2(vRel.x, -vRel.z);                                       // Ost, Nord relativ zum Auge
        vec2 u = (ort - gLage.xy) / gLage.z - 0.5;
        ivec2 i0 = ivec2(floor(u));
        vec2 f = u - vec2(i0);
        float hWelt = vRel.y + auge.x + dot(vRel.xz, vRel.xz) * auge.y;          // Höhe des Geländes (m NHN), ohne die Senkung der Erdkrümmung
        float wW = 0.0, wD = 0.0, wB = 0.0, wG = 0.0, bestB = 0.0;
        int belagArt = 0, grasArt = 0;
        for (int k = 0; k < 4; k++) {
            ivec2 o = ivec2(k & 1, k >> 1);
            ivec2 t = gestaltTexel(i0 + o);
            float w = (o.x == 0 ? 1.0 - f.x : f.x) * (o.y == 0 ? 1.0 - f.y : f.y);
            int art = t.x;
            if (gInfo.w < 0.5 && (art >= 6 && art <= 9 || art == 13)) art = art == 9 ? 1 : 2;      // P13b: Salzwiese aus, die Art ohne Zone
            if (art == 13) art = 0;                                                  // F158 A: Schlick unter der Pionierzone, das Gelände wie es ist
            if (art >= 10 && art <= 12) {
                float stand = float(t.y) / 50.0 - 1.0;
                if (art == 12 || hWelt <= stand + 0.05) wW += w;                    // F134 A: im Graben Wasser, wo das Gelände unter dem Stand liegt
                else wG += w;                                                   // Böschung: Gras
            } else if (art >= 20) { wB += w; if (w > bestB) { bestB = w; belagArt = art; } }
            else if (art == 5) wD += w;
            else if (art >= 1) { wG += w; grasArt = art; }
        }
        vec2 welt = ort - gLage.xy;                                              // Ort im Gitter (m), fest in der Welt
        float fB = clamp(2.0 - fuss / gInfo.z, 0.0, 1.0), fW = clamp(2.0 - fuss / gInfo.y, 0.0, 1.0);
        vec3 aG = a;
        if (fB > 0.0) {
            if (wG > 0.0) aG = mix(aG, a * gras(welt, grasArt), wG * fB);
            if (wD > 0.0) aG = mix(aG, a * muster(steine(welt, 0.35), 1.0, 0.35), wD * fB);
            if (wB > 0.0) aG = mix(aG, belag(belagArt, welt, a), wB * fB);
            if (wG + wD + wB > 0.0) L = aG / L_PI * E;
        }
        if (wW > 0.0) {
            // Wasser: Spiegel mit Kräuselung (Fresnel, n = 1,33), Himmel aus der Ansicht, Glanz der Sonne (Beckmann, m² 0,006 [G]),
            // dunkler, trüber Körper (Albedo 0,03 [G]); Schatten der Häuser auf dem Glanz
            vec2 g = kraeusel(welt, gInfo.x) * gProbe.x;
            vec3 nW = normalize(vec3(-g.x, 1.0, g.y));
            vec3 v = -normalize(vRel), r = reflect(-v, nW);
            float cv = clamp(dot(nW, v), 1e-3, 1.0), F = 0.02 + 0.98 * pow(1.0 - cv, 5.0);
            vec3 Lh = ansicht(gestaltAnsicht, normalize(vec3(r.x, max(r.y, 0.005), r.z)), hw.sonne.w);
            vec3 l = hw.sonne.xyz, hv = normalize(l + v);
            float nh = clamp(dot(nW, hv), 1e-3, 1.0), m2 = 0.006, t2 = (1.0 - nh * nh) / (nh * nh);
            float D = exp(-t2 / m2) / (L_PI * m2 * nh * nh * nh * nh);
            float bsG = bauInfo.y < 0.5 ? bs : 1.0;
            vec3 Es = sonneHier * vSicht * bsG * wsS;                         // seit A48: die Sonne von oben (l ist hw.sonne)
            vec3 glanz = Es * F * D / (4.0 * cv);
            vec3 Ew = himmel.rgb + Es * max(0.0, l.y);
            vec3 Lw = F * Lh + (1.0 - F) * vec3(0.03, 0.035, 0.025) / L_PI * Ew + glanz;
            vec3 Lgrund = L;
            L = mix(L, Lw, wW * fW);
            wasserAnteil = wW * fW;
            // F134 A: Steht hydro höher, gilt hydro. Das Wasserbild schätzt die Albedo des Grunds aus diesem Bild; unter der
            // Flut ist der Grund das Gelände, nicht der Spiegel des Gestaltwassers: Faktor zum Grund im Alpha (sonst 1)
            float yL = dot(L, vec3(0.2126, 0.7152, 0.0722));
            grundFaktor = yL > 0.0 ? clamp(dot(Lgrund, vec3(0.2126, 0.7152, 0.0722)) / yL, 0.0, 1000.0) : 1.0;
        }
    }
    // ---- seit S6c-2: Film, Glanz und Spülsaum im Rechteck des Auflaufs. Film: Spiegel wie das Wasser der Gräben (Fresnel,
    // n = 1,33, Himmel aus der Ansicht, Glanz der Sonne Beckmann m² 0,006) über dem nassen Grund; eben abgelaufener Sand:
    // derselbe Spiegel mit rauerer Fläche (m² 0,03) und dem Anteil swGlanz [G]; Saum: Schaum von gestern, Albedo 0,55 [G].
    if ((imSwash || imUfer || imNaesse || imFlocken) && (swF > 0.0 || swGlanz > 0.0 || swSaum > 0.0 || ufSchaum > 0.0)) {
        // seit S6c-2b (Befund L4p: die nasse Böschung als waagerechter Spiegel, hell wie der Himmel, mit Zähnen): der Film folgt
        // dem Grund – Normale des Geländes, dazu die Kräuselung; vorher waagerecht mit der Neigung des Stands (auf ± 0,3
        // begrenzt und 0 neben trockenen Zellen), auf einer Böschung 1:2,5 also streifend und fast ganz Himmel
        // seit A48: die Kräuselung nur auf Film und Pfütze (nasser Sand glänzt ohne sie; sie kostet zwei Rauschfelder)
        // seit K2 der Kosten: fern (Fuß über 0,25 … 0,5 m, die Kräusel sind 0,2 … 0,8 m lang) ihr Mittel, also keine [G]
        bool k2 = kostenK2();
        float krW = k2 ? 1.0 - smoothstep(KR_FERN.x, KR_FERN.y, fuss) : 1.0;
        vec2 g = (swF > 0.0 || naP > 0.0) && krW > 0.0 ? kraeusel(vec2(vRel.x, -vRel.z), gInfo.x) * (0.3 * krW) : vec2(0.0);
        vec3 nW = normalize(n + vec3(-g.x, 0.0, g.y));
        if (naP > 0.0) nW = normalize(mix(nW, normalize(vec3(-g.x, 1.0, g.y)), naP));   // seit S10c: die Pfütze liegt waagerecht
        vec3 v = -normalize(vRel), r = reflect(-v, nW);
        float cv = clamp(dot(nW, v), 1e-3, 1.0), F = 0.02 + 0.98 * pow(1.0 - cv, 5.0);
        vec3 Lh = ansicht(gestaltAnsicht, normalize(vec3(r.x, max(r.y, 0.005), r.z)), hw.sonne.w);
        vec3 l = hw.sonne.xyz, hv = normalize(l + v);
        float nh = clamp(dot(nW, hv), 1e-3, 1.0), t2 = (1.0 - nh * nh) / (nh * nh);
        float bsG = bauInfo.y < 0.5 ? bs : 1.0;
        vec3 Es = sonneHier * vSicht * bsG * wsS;                         // seit A48: die Sonne von oben (l ist hw.sonne)
        float mF = 0.006, mG = 0.03;
        // seit K2: die Keule des Films nur, wo Film ist (sonst geht sie mit 0 ein)
        bool mitF = !k2 || swF > 0.0;
        float DF = mitF ? exp(-t2 / mF) / (L_PI * mF * nh * nh * nh * nh) : 0.0, DG = exp(-t2 / mG) / (L_PI * mG * nh * nh * nh * nh);
        vec3 spiegelF = mitF ? F * Lh + Es * F * DF / (4.0 * cv) : vec3(0.0), spiegelG = F * Lh + Es * F * DG / (4.0 * cv);
        // Film: Spiegel über dem Grund, der durch das dünne Wasser scheint; Glanz: auf den Grund dazu
        L = L * (1.0 - F * swF) + spiegelF * swF + spiegelG * (swGlanz * (1.0 - swF));
        if (swSaum > 0.0) {
            vec3 Es0 = sonneHier * max(0.0, dot(n, hw.sonne.xyz)) * vSicht + himmel.rgb * (0.5 + 0.5 * n.y);
            L = mix(L, vec3(0.55, 0.54, 0.50) / L_PI * Es0, swSaum * (1.0 - swF));
        }
        // seit S10b: Schaum auf der Zunge und Spitzen (Albedo frisch 0,55 wie das Schaumfeld [G]), über dem Film
        if (ufSchaum > 0.0) {
            vec3 Es1 = sonneHier * max(0.0, dot(n, hw.sonne.xyz)) * vSicht * bsG * wsS + himmel.rgb * (0.5 + 0.5 * n.y);
            L = mix(L, vec3(0.55, 0.55, 0.53) / L_PI * Es1, clamp(ufSchaum, 0.0, 1.0));
        }
    }
    // Sandfegen: Körner in der Luft sind Kugeln im Licht, keine waagerechte Fläche. Eine Lambert-Kugel zeigt im Mittel über
    // ihre Scheibe 2/3 der Leuchtdichte einer zur Sonne gewandten Fläche, mal der Phase (sin α + (π − α) cos α) / π; vom
    // Himmel und vom Boden bekommt sie je die Hälfte. Bei tiefer Sonne leuchtet der Schleier darum heller als der Boden.
    vec3 blick = normalize(vRel);
    float deck = schleier(max(abs(dot(blick, normalize(vN))), 0.01));
    if (deck > 0.0) {
        vec3 Ek = sonneHier * kugel(dot(hw.sonne.xyz, -blick)) * (bauInfo.x > 0.5 ? vSicht * bsS : vSicht)
                + sonne(hw.mond.xyz, hw.mondE.rgb * hw.farbeM.rgb, h) * (bauInfo.x > 0.5 ? kugel(dot(hw.mond.xyz, -blick)) * bsM : kugel(dot(hw.mond.xyz, -blick)))
                + 0.5 * (himmel.rgb + boden.rgb);
        L = mix(L, flugFarbe.rgb / L_PI * Ek, deck);
    }
    // seit Wetter W2: Glanz des nassen Bodens (Spiegel des Himmels, Fresnel, die Hälfte) und die Schneedecke (Albedo 0,86) [G]
    float sn = wetterSchnee(vRel, normalize(vN), max(watt, wasserAnteil));
    if (wn > 0.02 && wasserAnteil < 0.99) {
        vec3 v = -normalize(vRel), r = reflect(-v, n);
        float F = 0.02 + 0.98 * pow(1.0 - clamp(dot(n, v), 0.0, 1.0), 5.0);
        L += wn * 0.5 * F * (1.0 - wasserAnteil) * (1.0 - sn) * ansicht(gestaltAnsicht, normalize(vec3(r.x, max(r.y, 0.01), r.z)), hw.sonne.w);
    }
    if (sn > 0.0) L = mix(L, vec3(0.86, 0.88, 0.92) / L_PI * E, sn);
    farbe = vec4(min(L * hw.sonneE.w, vec3(60000.0)), grundFaktor);
}
