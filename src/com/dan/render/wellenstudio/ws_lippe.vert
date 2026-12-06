#version 460
// ws_lippe.vert – render.wellenstudio (WS3c, seit WSF26 neu): die Lippe als gekrümmte Haut längs der Kammlinie. Je Instanz ein
// Stück zwischen Zeile j und j + 1 (Kamm m der Zeile j, in Zeile j + 1 der nächste gültige Kamm desselben Typs, höchstens
// 1,5 m daneben), je Stück F_S − 1 Abschnitte der Form.
//
// Seit WSF26 (Werkbuch Wellenstudio 15/16, WSF41 A): Die Form ist der Querschnitt aus core.szene.Brecherform (Lippenform.java,
// ws_form.glsl) im Fortschritt p des Kamms: beim Sturzbrecher vom Kamm über die Lippe zur Spitze, an der Unterseite zurück
// und das Dach der Röhre hinab bis zum Ansatz der Wand; beim Schwallbrecher (WSF43 A) nur die Krause vom Kamm ein Stück die
// Front hinab, auf die Breite der Front des Lösers gestreckt. Größen in H über dem Trog. Die Normale kommt aus der Form
// (Tangente längs der Haut × Richtung längs des Kamms), nicht mehr aus dFdx/dFdy (WS3c–WS4d: kantige, teils schwarze Flächen).
// An den Enden einer Kammlinie läuft die Form auf den Kamm zusammen. Bis WSF26: ein Band mit Polynom, ohne Krümmung (B32).
#include "/com/dan/render/wellenstudio/ws_gemein.glsl"
layout(std430, set = 0, binding = 7) readonly buffer Kamm { vec4 KA[]; };
layout(std430, set = 0, binding = 8) readonly buffer Tafel { vec4 TF[]; };
#include "/com/dan/render/wellenstudio/ws_form.glsl"
layout(location = 0) out vec3 vRel;
layout(location = 1) out vec2 vLok;
layout(location = 2) out float vS;
layout(location = 3) out float vStaerke;
layout(location = 4) out float vH;
layout(location = 5) out vec3 vN;
layout(location = 6) out vec4 vForm;      // Schaum, dünn, p, Typ

// Fuß der Front des Schwallbrechers in der Tafel (in H): 0,3 · LAENGE + 0,3 (Lippenform, Brecherform.spilling)
const float KRAUSE_FUSS = 1.8;

float hatKamm(int jj, float x, float typ) {
    if (jj < 0 || jj >= NY()) return 0.0;
    for (int k = 0; k < FM; k++) {
        vec4 bk = kammB(jj, k);
        if (bk.w > 0.5 && abs(bk.z - typ) < 0.5 && kammC(jj, k).w > 0.02 && abs(kammA(jj, k).x - x) < 1.5) return 1.0;
    }
    return 0.0;
}

void main() {
    int inst = gl_InstanceIndex, j = inst / FM, m = inst % FM;
    int q = gl_VertexIndex / 6, e = gl_VertexIndex % 6;
    const ivec2 E[6] = ivec2[](ivec2(0, 0), ivec2(1, 0), ivec2(1, 1), ivec2(0, 0), ivec2(1, 1), ivec2(0, 1));
    vec4 a0 = kammA(j, m), b0 = kammB(j, m), c0 = kammC(j, m);
    int j1 = j + 1, mb = -1;
    float best = 1.5;
    if (j1 < NY() && b0.w > 0.5 && c0.w > 0.02)
        for (int k = 0; k < FM; k++) {
            vec4 bk = kammB(j1, k);
            if (bk.w < 0.5 || abs(bk.z - b0.z) > 0.5 || kammC(j1, k).w < 0.02) continue;
            float dd = abs(kammA(j1, k).x - a0.x);
            if (dd < best) { best = dd; mb = k; }
        }
    if (mb < 0) {
        gl_Position = vec4(-10.0, -10.0, -10.0, 1.0);
        vRel = vec3(0.0); vLok = vec2(0.0); vS = 0.0; vStaerke = 0.0; vH = 0.0; vN = vec3(0.0, 1.0, 0.0); vForm = vec4(0.0);
        return;
    }
    ivec2 g = ivec2(q, 0) + E[e];
    bool zwei = g.y == 1;
    vec4 a = zwei ? kammA(j1, mb) : a0, b = zwei ? kammB(j1, mb) : b0, c = zwei ? kammC(j1, mb) : c0;
    float ende = zwei ? hatKamm(j1 + 1, a.x, b.z) : hatKamm(j - 1, a.x, b.z);
    int typ = b.z > 0.5 ? 1 : 0;
    float H = max(a.z, 0.05), tal = a.y - H;
    float sx = typ == 1 ? max(1.0, a.w / (H * KRAUSE_FUSS)) : 1.0;
    int s = g.x;
    vec4 P0 = formHaut(typ, c.y, 0), Pq = formHaut(typ, c.y, s);
    vec4 Pm = formHaut(typ, c.y, s - 1), Pp = formHaut(typ, c.y, s + 1);
    // an den Enden der Kammlinie auf den Kamm zusammen (seit WS4d mit gerader Kante: Platte)
    float sh = 0.25 + 0.75 * ende;
    vec2 xz = P0.xy + (Pq.xy - P0.xy) * sh;
    xz.x *= sx * (typ == 0 ? b.w : 1.0);                                // seit WSF49: Reichweite je Ort (ws_kamm.comp)
    float zeta = (float(zwei ? j1 : j) + 0.5) * gitter.w;
    vec2 lok = vec2(a.x, zeta) + b.xy * xz.x * H;
    float hz = tal + xz.y * H;
    // Normale aus der Form: Tangente längs der Haut (vorwärts f, oben) × Richtung längs des Kamms
    vec2 T = (Pp.xy - Pm.xy) * vec2(sx, 1.0);
    T = length(T) > 1e-6 ? normalize(T) : vec2(1.0, 0.0);
    vec3 T3 = vec3(b.xy * T.x, T.y), L3 = vec3(-b.y, b.x, 0.0);
    vN = normalize(richtungWelt(normalize(cross(T3, L3))));
    vS = float(s) / float(F_S - 1);
    vStaerke = c.w * (0.3 + 0.7 * ende);
    vH = H;
    vForm = vec4(Pq.z, Pq.w, c.y, float(typ));
    vLok = lok;
    vRel = weltRel(lok, hz);
    // wie die Auflage (WH4): ein Stück zum Auge hin, damit die Haut am Kamm nicht mit der Fläche um die Tiefe ringt [G]
    float ab = length(vRel);
    vRel *= 1.0 - min(0.5, (0.03 + 0.0015 * ab) / max(ab, 1e-3));
    gl_Position = vp * vec4(vRel, 1.0);
}
