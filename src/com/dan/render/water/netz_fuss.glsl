// netz_fuss.glsl – render.water, seit S3c-6 (Seegang Werkbuch 22, N6): der Fuß eines Bildpunkts auf dem Netz der Clipmap,
// aus netz.frag herausgelöst, damit der Vorlauf der Tiefe (netz_vorlauf.frag) und die Schattierung (netz.frag) dieselbe
// Regel rechnen. Wo am Ort kein Wasser ist (η_Bild) und kein Wasser nah (vNah aus netz.comp), fällt der Bildpunkt weg.
// B47 (S3c-5): weicht der Fuß des Netzes (η_Bild der Scheitel, gemischt) am Bildpunkt um mehr als FUSS_TOL von η_Bild ab
// (an Kanten zwischen zwei Spiegeln, an trockenen Scheiteln), sucht der Bildpunkt die Fläche η_Bild + η der Welle längs
// seines Strahls wie wasser.glsl (suche) und nimmt deren Tiefe. Braucht wasser.glsl (etaBild, treffen, netz, vorn).

const float FUSS_TOL = 0.02;   // Abweichung des Fußes, ab der der Bildpunkt die Fläche selbst sucht (m) [G]

// B47: feste Stelle t = treffen(d, η_Bild(d t) + w) ab dem Spiegel e0, höchstens 8 Schritte (wie suche in wasser.glsl);
// false ohne Treffer oder wo der Strahl ins Trockene führt
bool festeStelle(vec3 d, float e0, float w, out float t, out float e) {
    int g;
    e = e0;
    t = -1.0;
    for (int k = 0; k < 8; k++) {
        float tt = treffen(d, e + w);
        if (tt <= 0.0) return false;
        float en = etaBild(d.xz * tt, g);
        if (en == KEIN) return false;
        bool fest = abs(en - e) < 1e-4;
        e = en;
        if (fest) break;
    }
    t = treffen(d, e + w);
    return t > 0.0;
}

#ifdef SWASH_BINDUNG
// Seit WSF50 (Werkbuch Wellenstudio 17, B60): die Fläche für die Suche im Rechteck des Auflaufs. Verlässt der Strahl beim
// Suchen das Rechteck, gilt dort η_Bild – am Rand ist swGewicht 0, swNetz also schon η_Bild, die Fläche bleibt stetig. Bis
// WSF26c fiel der Bildpunkt dann weg (swNetz KEIN): Vom Land her blickt ein Strahl über einen Kamm am seeseitigen Rand
// hinaus, und hinter dem Wasser zeigte sich der nasse Grund als dunkle Linie gleich außerhalb des Fensters.
float swNetzSuche(vec2 p, out bool zeigen) {
    float f = swNetz(p, zeigen);
    if (f != KEIN || messAus(MESS_RAND_ALT)) return f;
    int g;
    f = etaBild(p, g);
    zeigen = f != KEIN;
    return f;
}
#endif

// Der Fuß am Bildpunkt: Ort P (relativ zum Auge), Richtung d, Abstand t, Spiegel η und Tiefe (umgekehrt; z ist
// gl_FragCoord.z); b47: der Fuß wich ab, der Bildpunkt suchte selbst (seit S3c-7 für den Zähler). false: der Bildpunkt
// fällt weg.
bool netzFuss(vec3 vP, float vEta, float vWelle, float vNah, float z, out vec3 P, out vec3 d, out float t, out float eta, out float tiefe, out bool b47) {
    b47 = false;
    P = vP;
    t = length(P);
    d = P / t;
    tiefe = z;
#ifdef SWASH_BINDUNG
    // seit S6c-2b (Seegang Werkbuch 83): im Rechteck des Auflaufs allein die stetige Fläche des Lösers (swNetz). Sie ist
    // überall bestimmt; weicht der Fuß ab, sucht der Bildpunkt auf seinem Strahl wie B47, aber ohne Nachbarn. Gezeichnet
    // wird, wo der Löser am Treffpunkt Wasser zeigt; sonst zeichnet das Gelände (Film, nasser Grund).
    bool zeigen;
    float fs = swNetz(P.xz, zeigen);
    if (fs != KEIN) {
        eta = fs;
        if (abs(fs - vEta) > FUSS_TOL) {
            b47 = true;
            float e = fs, tt = -1.0;
            for (int k = 0; k < 8; k++) {
                tt = treffen(d, e + vWelle);
                if (tt <= 0.0) return false;
                float en = swNetzSuche(d.xz * tt, zeigen);
                if (en == KEIN) return false;
                bool fest = abs(en - e) < 1e-4;
                e = en;
                if (fest) break;
            }
            tt = treffen(d, e + vWelle);
            if (tt <= 0.0) return false;
            eta = e;
            t = tt;
            P = d * t;
            tiefe = vorn.w / (t * dot(d, vorn.xyz));
            swNetzSuche(P.xz, zeigen);
        }
        return zeigen;
    }
#endif
    int gi;
    eta = etaBild(P.xz, gi);
    tiefe = z;
    if (eta == KEIN && vNah <= 0.0) return false;                       // trocken, weit vom Wasser
    if (eta == KEIN && messAus(MESS_B47)) return false;               // seit S9a: Messschalter (ohne die Suche)
    if (eta != KEIN && abs(eta - vEta) > FUSS_TOL && messAus(MESS_B47)) return true;
    if (eta == KEIN || abs(eta - vEta) > FUSS_TOL) {
        // B47: Der Fuß des Netzes passt hier nicht zu η_Bild (Kante zwischen zwei Spiegeln, trockener Scheitel). Der
        // Bildpunkt sucht die Fläche auf seinem Strahl selbst: ab η_Bild am Netz, sonst ab den Spiegeln der vier Nachbarn
        // im Abstand einer Zelle, der höchste (also nächste) zuerst.
        float tt = -1.0, e = KEIN;
        bool ok = eta != KEIN && festeStelle(d, eta, vWelle, tt, e);
        if (!ok && gi >= 0) {
            float s = netz[gi].f.z;
            int h;
            float c[4] = float[4](etaBild(P.xz + vec2(s, 0.0), h), etaBild(P.xz - vec2(s, 0.0), h), etaBild(P.xz + vec2(0.0, s), h), etaBild(P.xz - vec2(0.0, s), h));
            for (int a = 1; a < 4; a++)
                for (int b = a; b > 0 && c[b] > c[b - 1]; b--) { float q = c[b]; c[b] = c[b - 1]; c[b - 1] = q; }
            for (int a = 0; a < 4 && !ok; a++)
                if (c[a] != KEIN && c[a] != eta) ok = festeStelle(d, c[a], vWelle, tt, e);
        }
        b47 = true;
        if (!ok) return false;
        eta = e;
        t = tt;
        P = d * t;
        tiefe = vorn.w / (t * dot(d, vorn.xyz));
    }
    return true;
}

// Seit S10c-0 (Seegang Werkbuch 120, A46): Film im Tal. Liegt das Gelände im Bild vor der Fläche der Welle (Tiefe des
// Geländes tg größer als die des Bildpunkts), aber unter dem Ruhewasser an seinem eigenen Ort (η_Bild dort), zeigt ein Tal
// der Welle den Grund. Dort bleibt ein Film stehen: Der Bildpunkt rückt auf den Grund (Ort Pg, Weg wg, Spiegel eg); Vorlauf
// und Schattierung rechnen dieselbe Regel. Bis S10c lag dort der Sand als kurzer brauner Strich im Wasser und sprang mit den
// Wellen von Bild zu Bild (B20). Nur zwischen FILM_MIN und FILM_MAX unter dem Spiegel (wasser.glsl) [G]; tiefer bleibt es
// beim Gelände.
bool filmImTal(vec3 d, float tg, out vec3 Pg, out float wg, out float eg) {
    Pg = vec3(0.0);
    wg = 0.0;
    eg = KEIN;
    float cosA = dot(d, vorn.xyz);
    if (tg <= 0.0 || cosA <= 1e-4 || messAus(MESS_FILM)) return false;
    wg = vorn.w / tg / cosA;
    Pg = d * wg;
    float hg = Pg.y + auge.x + auge.y * dot(Pg.xz, Pg.xz);           // Höhe des Grunds (m NHN), wie gelaende.glsl
    int g;
    eg = etaBild(Pg.xz, g);
    if (eg == KEIN) return false;
    float u = eg - hg;
    return u > FILM_MIN && u < FILM_MAX;
}

#include "/com/dan/render/water/netz_zaehler.glsl"
