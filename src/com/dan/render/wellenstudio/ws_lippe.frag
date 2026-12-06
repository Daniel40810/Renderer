#version 460
// ws_lippe.frag – render.wellenstudio (WS3c, seit WSF26 neu): die Lippe als dünne, gekrümmte Haut aus Wasser.
//
// Seit WSF26 (Werkbuch Wellenstudio 15/16, WSF41 A): eine Optik mit dem Wasser der Anwendung (R∞ je Kanal wie dort, rinfV;
// K des Wassers aus dem Kopf). Spiegelung nach Fresnel; nach unten gespiegelt (Decke der Röhre) sieht man Wasser, nicht den
// Himmel. Licht durch die Haut nach Beer–Lambert über ihre Dicke (am Ansatz 0,25 H, zur Spitze 0,03 H, aus „dünn“ der Form)
// [G]: dick der Körper des Wassers (R∞ · E / π), dünn das Licht von hinten, grün nach dem Schwebstoff; innen in der Röhre nur
// das, was durch die Lippe kommt. Weiß nach dem Schaum der Form, zur Spitze mit dem Fortschritt aufgerissen; Löcher und ein
// ausgefranster Rand zur Spitze (seit WS4d), beim Vergehen nach dem Aufschlag mehr Löcher, bis nichts bleibt (Stärke).
// Seit WS4e (Werkbuch Wellenstudio 24, WSF67 B): im Gegenlicht fällt das Licht durch die Rückseite der Haut ein (bis WS4b
// gerechnet wie auf eine waagerechte Fläche, max(0,05, l.y): bei tiefer Sonne zwölfmal zu dunkel); der Schaum der Haut lässt
// Licht durch (Dicke wie das Wasser, Streuung 150 je m) und streut nach vorn.
#include "/com/dan/render/wellenstudio/ws_gemein.glsl"
layout(location = 0) in vec3 vRel;
layout(location = 1) in vec2 vLok;
layout(location = 2) in float vS;
layout(location = 3) in float vStaerke;
layout(location = 4) in float vH;
layout(location = 5) in vec3 vN;
layout(location = 6) in vec4 vForm;       // Schaum, dünn, p, Typ
layout(location = 0) out vec4 farbe;

void main() {
    float schaumF = vForm.x, duenn = vForm.y, p = vForm.z;
    bool krause = vForm.w > 0.5;
    float abst = length(vRel), fuss = max(abst * bildV.z, 0.01);
    // Löcher: zur Spitze (dünn) mit dem Fortschritt, und beim Vergehen (Stärke) überall
    float loch = fbmF(vLok * 6.0 + vec2(vS * 5.0, 3.3), 3, fuss * 6.0);
    if (loch < 0.75 * duenn * smoothstep(0.2, 1.0, p) || loch < 1.0 - clamp(vStaerke, 0.0, 1.0)) discard;
    // seit WSF49 A: der Rand der Spitze ausgefranst, schon im Wachsen (Rauschen auf rund 1 m längs und quer) [G]
    if (fbmF(vLok * 1.1 + vec2(7.7, 2.9), 3, fuss * 1.1) < 0.5 * smoothstep(0.7, 1.0, duenn)) discard;
    vec3 v = normalize(-vRel);
    vec3 n = normalize(vN);
    if (dot(n, v) < 0.0) n = -n;                                     // die Haut von innen: durch das Wasser der Lippe
    vec3 n0 = n;                                                      // seit WS4e: ohne Rauheit, zum Auge (die Rückseite ist −n0)
    // aufgeraut (seit WS4d): glatt spiegelte sie den Himmel als Fläche aus Glas
    vec3 nr = vec3(fbmF(vLok * 3.0 + vec2(vS * 2.0, 0.0), 3, fuss * 3.0) - 0.44, 0.0, fbmF(vLok * 3.0 + vec2(5.1, vS * 2.0), 3, fuss * 3.0) - 0.44);
    n = normalize(n + 0.45 * nr);
    float hgt = max(0.5, vRel.y + auge.z);
    vec3 l = hw.sonne.xyz;
    vec3 Es = sonneAm(l, hw.sonneE.rgb * hw.farbe.rgb, hgt);
    vec3 Ed = Es * max(0.0, l.y) + himmelE(vec3(0.0, 1.0, 0.0));
    float sb = optik.w;
    vec3 tint = mix(vec3(0.20, 0.62, 0.46), vec3(0.46, 0.50, 0.20), smoothstep(0.1, 0.6, sb));   // wie ws_wasser.frag (WS4a3)
    // Körper des Wassers: Reflexion der Säule wie die Anwendung (WH1b), sonst aus dem Schwebstoff wie die Fotos
    vec3 rinf = rinfV.w > 0.5 ? rinfV.rgb : tint * 0.06;
    vec3 Lkoerper = rinf * Ed / 3.14159265;
    // Licht von hinten durch die Haut (Sonne vorwärts gestreut, Himmel), Dicke nach Beer–Lambert
    float vorwaerts = pow(clamp(dot(-v, l) * 0.5 + 0.5, 0.0, 1.0), 3.0);
    float hinten = max(0.0, dot(-n0, l));                             // seit WS4e: Sonne auf der Rückseite der Haut (mindestens wie
                                                                      // bisher von oben: bei hoher Sonne bleibt es wie bis WS4b) [G]
    vec3 Lhinten = tint * (0.10 * Es * (0.25 + 2.0 * vorwaerts) * max(max(0.05, l.y), hinten) + 0.16 * himmelE(normalize(vec3(-n.x, 0.6, -n.z))));
    float dicke = mix(0.25, 0.03, clamp(duenn, 0.0, 1.0)) * vH + 0.01;
    float T = exp(-max(optik.x, 0.1) * dicke);
    vec3 Lt = mix(Lkoerper, max(Lhinten, Lkoerper), T);
    float F = fresnelW(max(dot(n, v), 0.02));
    vec3 r = reflect(-v, n);
    vec3 Lr = r.y > 0.0 ? ansicht(ansichtT, normalize(vec3(r.x, max(r.y, 0.005), r.z)), hw.sonne.w) : Lkoerper;
    vec3 L = F * Lr + (1.0 - F) * Lt;
    // weiß: Schaum der Form, zur Spitze mit dem Fortschritt aufgerissen; die Krause ist Schaum
    float rn = fbmF(vLok * 2.5 + vec2(vS * 3.0, 0.0), 3, fuss * 2.5);
    float weiss = clamp(1.3 * schaumF + 0.6 * duenn * p + 0.5 * (rn - 0.45), 0.0, 1.0);
    if (krause) weiss = max(weiss, smoothstep(0.1, 0.5, schaumF + 0.3 * (rn - 0.45)));
    vec3 Ef = Es * max(0.0, dot(n, l)) * 0.8 * wsAnteil(1) + himmelE(n) * wsAnteil(3);   // Anteile seit WS4h (WSF76 A)
    vec3 Lf = optik.z / 3.14159265 * Ef * (0.9 + 0.2 * rn);
    // seit WS4e: durch den Schaum der Haut von hinten (diffus, nach vorn betont) und einfach nach vorn gestreut [G]
    // seit WS4f mit der Albedo des Schaums (0,75 Vorgabe): ohne Streuung auch kein Durchgang; schwarzer Schaum (Messung) bleibt schwarz
    float aS = optik.z / 0.75;
    Lf += (aS * wsDurchSchaum(dicke) / 3.14159265 * Es * hinten * (0.6 + 1.2 * vorwaerts) + optik.z * Es * 0.5 * wsVorne(n, v, l, 0.8)) * wsAnteil(2);
    Lf += aS * wsDurchSchaum(dicke) / 3.14159265 * himmelE(-n0) * wsAnteil(4);   // seit WS4e4: auch der Himmel hinter der Haut [G]
    L = mix(L, Lf, weiss);
    farbe = vec4(min(L * hw.sonneE.w, vec3(60000.0)), 1.0);
}
