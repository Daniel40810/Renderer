#version 460
// ws_netz.vert – render.wellenstudio (WS1): Netz für Gelände (art 0) und Wasser (art 1) als Clipmap um das Auge. Je
// Instanz eine Stufe L (Abstand h0 · 2^L, n × n Vierecke, Mitte auf 2 h_L gerastet); was die feinere Stufe deckt,
// fällt weg; am Rand jeder Stufe gleiten die ungeraden Scheitel auf die geraden (CDLOD), damit keine Risse bleiben.
#include "/com/dan/render/wellenstudio/ws_gemein.glsl"
// seit WSF26: Kämme und Form der Lippe, für die Röhre unter der Lippe (ws_form.glsl)
layout(std430, set = 0, binding = 7) readonly buffer Kamm { vec4 KA[]; };
layout(std430, set = 0, binding = 8) readonly buffer Tafel { vec4 TF[]; };
#include "/com/dan/render/wellenstudio/ws_form.glsl"
layout(push_constant) uniform PZ { int art; int frei0, frei1, frei2; } Z;
layout(location = 0) out vec3 vRel;
layout(location = 1) out vec2 vLok;
layout(location = 2) out float vAbstand;
layout(location = 3) out float vTiefe;
layout(location = 4) out float vLippe;
void main() {
    int L = gl_InstanceIndex, n = int(clip.y), halb = n / 2;
    int q = gl_VertexIndex / 6, e = gl_VertexIndex % 6;
    int qx = q % n, qz = q / n;
    const ivec2 E[6] = ivec2[](ivec2(0, 0), ivec2(1, 0), ivec2(1, 1), ivec2(0, 0), ivec2(1, 1), ivec2(0, 1));
    float hL = clip.x * exp2(float(L));
    vec2 mitte = floor(auge.xy / (2.0 * hL)) * 2.0 * hL;
    vAbstand = hL;
    if (L > 0) {
        float hI = 0.5 * hL;
        vec2 mI = floor(auge.xy / (2.0 * hI)) * 2.0 * hI;
        vec2 qmin = mitte + (vec2(qx, qz) - float(halb)) * hL, qmax = qmin + hL;
        vec2 iMin = mI - float(halb) * hI, iMax = mI + float(halb) * hI;
        if (all(greaterThanEqual(qmin, iMin - 1e-3)) && all(lessThanEqual(qmax, iMax + 1e-3))) {
            gl_Position = vec4(-10.0, -10.0, -10.0, 1.0);
            vRel = vec3(0.0); vLok = vec2(0.0); vTiefe = -1.0; vLippe = 0.0;
            return;
        }
    }
    ivec2 gp = ivec2(qx, qz) + E[e];
    vec2 g = vec2(gp) - float(halb);
    float r = max(abs(g.x), abs(g.y)) / float(halb);
    float m = L < int(bildV.w) - 1 ? clamp((r - 0.8) / 0.15, 0.0, 1.0) : 0.0;
    g -= mod(vec2(gp), 2.0) * m;
    vec2 lok = mitte + g * hL;
    float y;
    vLippe = 0.0;
    vec2 ver = vec2(0.0);
    if (Z.art == 0) {
        y = boden(lok);
        vTiefe = 0.0;
    } else if (fenster.x > 0.5 && max(max(-lok.x, lok.x - rand.x), rand.z > 0.5 ? -1.0 : max(-lok.y, lok.y - rand.y)) > 2.0 * hL) {
        // seit WH1: eingebettet weit außerhalb des Gitters nichts rechnen (das Wasser der Anwendung zeichnet dort)
        y = achse.z;
        vTiefe = -1.0;
    } else {
        vec4 wa = wasser(lok, hL, L <= 3);
        float zb = boden(lok);
        if (wa.x < -1000.0 || wa.w < 2e-3) {
            y = zb - 0.04;                                               // trocken: knapp unter den Boden
            vTiefe = -1.0;
        } else {
            y = wa.x;
            vTiefe = wa.w;
            // seit WSF26 (WSF42 A): unter der Lippe eines Sturzbrechers die Wand der Röhre statt der breiten Front des Lösers,
            // wie das Bild der Anwendung (ws_swash.comp). Die Lippe selbst ist die Haut (ws_lippe.*); bis WSF26 rückten hier die
            // Scheitel am Kamm waagerecht vor (D.xy aus ws_feld.comp), eine Platte ohne Röhre (B20, B32)
            if (lok.x >= 0.0 && lok.x <= rand.x && L <= 5) {
                int jr = int(floor(lok.y / gitter.w));
                if (rand.z > 0.5) jr = (jr % NY() + NY()) % NY();
                float ya = formAbsenken(jr, NY(), lok.x, y, zb);
                vTiefe = max(0.0, vTiefe - (y - ya));
                y = ya;
            }
            vec4 b = lok.x >= 0.0 && lok.x <= rand.x && L <= 4 ? bilinear(1, lok) : vec4(0.0);
            // kurze Wellen als Höhe nur nah am Auge (feinste Stufen), gedämpft im Schaum und im ganz Flachen
            if (L <= 2) {
                float rest;
                float d = (1.0 - clamp(b.x + b.w, 0.0, 1.0)) * smoothstep(0.0, 0.4, wa.w);
                y += kurz(lok, max(hL, 0.05), d, rest).x;
            }
            // seit WS1d: die Walze als Körper (ws_gemein.glsl), feiner als ein Meter nur nah am Auge
            if (L <= 4) y += walze(b, lok).x * (L <= 2 ? 1.0 : 0.6);
        }
    }
    vLok = lok;
    vRel = weltRel(lok + ver, y);
    // seit WH4: eingebettet ist das Wasser nur Auflage über der Fläche, die die Anwendung aus demselben Löser zeichnet (render.water);
    // ein Stück zum Auge hin (3 cm + 1,5 ‰ des Abstands), damit es nicht mit ihr um die Tiefe ringt [G]
    if (fenster.x > 0.5 && Z.art == 1) {
        float ab = length(vRel);
        vRel *= 1.0 - min(0.5, (0.03 + 0.0015 * ab) / max(ab, 1e-3));
    }
    gl_Position = vp * vec4(vRel, 1.0);
}
