// ws_form.glsl – render.wellenstudio (seit WSF26, Werkbuch Wellenstudio 15/16): die Lippe als gekrümmte Haut. Form aus der Tafel
// (Lippenform.java, aus core.szene.Brecherform) und die Kämme junger Brecher (ws_kamm.comp). Erwartet vor dem Einbinden die
// Puffer KA[] (Kämme) und TF[] (Tafel).
//
// Kamm m der Zeile j, drei vec4: a = (ξ Kamm, w Kamm, H, Breite der Front), b = (Richtung ξ, ζ, Typ der Tafel (0 Sturz,
// 1 Schwall), gültig: 0 oder seit WSF49 die Reichweite 0,8 … 1,2), c = (Alter s, Fortschritt p, Ruhewassertiefe d, Stärke 0..1).
// Tafel: je Typ und Stufe p ein Eintrag aus F_E vec4: Kopf (x Spitze, z Spitze, x Ansatz der Wand, Lippe 0/1), F_S Punkte
// der Haut (x, z, Schaum, dünn), F_C Werte der Absenkung (je vec4 vier); x vom Kamm nach vorn, z über dem Trog, beides in H.
const int FM = 4;
const int F_S = 40, F_C = 32, F_P = 16, F_E = 1 + F_S + F_C / 4;
const float F_UMAX = 2.0, F_OHNE = 99.0;

vec4 kammA(int j, int m) { return KA[3 * (j * FM + m)]; }
vec4 kammB(int j, int m) { return KA[3 * (j * FM + m) + 1]; }
vec4 kammC(int j, int m) { return KA[3 * (j * FM + m) + 2]; }

int formEintrag(int typ, int ip) { return typ * F_P + ip; }
void formStufe(float p, out int i0, out int i1, out float t) {
    float g = clamp(p, 0.0, 1.0) * float(F_P - 1);
    i0 = min(int(floor(g)), F_P - 1);
    i1 = min(i0 + 1, F_P - 1);
    t = g - float(i0);
}
vec4 formKopf(int typ, float p) {
    int i0, i1; float t;
    formStufe(p, i0, i1, t);
    return mix(TF[formEintrag(typ, i0) * F_E], TF[formEintrag(typ, i1) * F_E], t);
}
// Punkt q der Haut (x, z, Schaum, dünn) im Fortschritt p
vec4 formHaut(int typ, float p, int q) {
    int i0, i1; float t;
    formStufe(p, i0, i1, t);
    q = clamp(q, 0, F_S - 1);
    return mix(TF[formEintrag(typ, i0) * F_E + 1 + q], TF[formEintrag(typ, i1) * F_E + 1 + q], t);
}
float formAbsWert(int e, int q) {
    vec4 v = TF[e * F_E + 1 + F_S + q / 4];
    return v[q % 4];
}
float formAbsEintrag(int e, float g) {
    int q = int(floor(g));
    if (q < 0 || q >= F_C - 1) return F_OHNE;
    float a = formAbsWert(e, q), b = formAbsWert(e, q + 1);
    if (a >= F_OHNE - 1.0 && b >= F_OHNE - 1.0) return F_OHNE;
    if (a >= F_OHNE - 1.0 || b >= F_OHNE - 1.0) return min(a, b);
    return mix(a, b, g - float(q));
}
// Absenkung beim Sturzbrecher bei u (in H vor dem Kamm): Höhe der Wand über dem Trog (in H), F_OHNE = nicht absenken
float formAbsenkung(float p, float u) {
    if (u < 0.0 || u > F_UMAX) return F_OHNE;
    int i0, i1; float t;
    formStufe(p, i0, i1, t);
    float g = u / F_UMAX * float(F_C - 1);
    float v0 = formAbsEintrag(formEintrag(0, i0), g), v1 = formAbsEintrag(formEintrag(0, i1), g);
    if (v0 < F_OHNE - 1.0 && v1 < F_OHNE - 1.0) return mix(v0, v1, t);
    return t < 0.5 ? v0 : v1;
}

// Wasserspiegel w (m NHN) an der Stelle ξ der Zeile j, unter der Lippe eines Sturzbrechers zur einwertigen Wand der Röhre
// abgesenkt (WSF42 A): von ihrem Ansatz bis zum Fuß nach der Form, davor bis ans Ende der Front des Lösers der Trog. Nur
// absenken, nie heben, nie unter den Boden; die Stärke wächst mit p (sonst springt die breite Front des Lösers beim ersten
// Bild auf die steile Wand). zb: Boden (m NHN), ny: Zeilen.
float formAbsenken(int j, int ny, float xi, float w, float zb) {
    if (j < 0 || j >= ny) return w;
    for (int m = 0; m < FM; m++) {
        vec4 a = kammA(j, m), b = kammB(j, m), c = kammC(j, m);
        if (b.w < 0.5 || c.w < 0.02 || b.z > 0.5) continue;
        float H = max(a.z, 0.05), u = (xi - a.x) * b.x / (H * b.w);      // seit WSF49 je Ort gestreckt
        if (u < 0.0) continue;
        float bf = a.w / H;
        if (u > max(F_UMAX, bf) + 0.25) continue;
        float zc = formAbsenkung(c.y, u);
        if (zc >= F_OHNE - 1.0) {
            vec4 k = formKopf(0, c.y);
            if (k.w > 0.5 && u > k.z && u <= max(bf, k.x + 0.2) + 0.25) zc = 0.0;
            else continue;
        }
        float st = c.w * smoothstep(0.0, 0.35, c.y);
        float ziel = max(a.y - H + zc * H, zb + 0.02);
        w = min(w, mix(w, ziel, st));
    }
    return w;
}
