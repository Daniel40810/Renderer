#version 460
// ws_wasser.frag – render.wellenstudio (WS1, WS3): die Wasserfläche aus dem Löser (eingebettet seit WH4 nur die Auflage darüber,
// siehe randGewicht in ws_gemein.glsl). Spiegelung (Fresnel, n = 1,34) des
// Himmels, Glanz der Sonne (GGX mit der Rauheit der kurzen Wellen), Licht aus dem trüben Wasser und vom Grund (Beer, K aus
// dem Schwebstoff), Durchscheinen dünner Kämme, Schaum (frisch dicht, alt als Netz) und Weißwasser, wo eine Welle bricht.
#include "/com/dan/render/wellenstudio/ws_gemein.glsl"
layout(location = 0) in vec3 vRel;
layout(location = 1) in vec2 vLok;
layout(location = 2) in float vAbstand;
layout(location = 3) in float vTiefe;
layout(location = 4) in float vLippe;
layout(location = 0) out vec4 farbe;

void main() {
    if (vTiefe < 2e-3) discard;
    // seit WH1: eingebettet nur im Gitter; seit WH4 dort nur als Auflage über der Fläche der Anwendung, am Rand ausgeblendet
    bool auflage = fenster.x > 0.5;
    float wRand = 1.0;
    if (auflage) {
        if (!imGebiet(vLok)) discard;
        wRand = randGewicht(vLok);
        if (wRand <= 0.0) discard;
    }
    vec2 lok = vLok;
    float abst = length(vRel), fuss = max(abst * bildV.z, 0.01);
    bool innen = lok.x >= 0.0 && lok.x <= rand.x;
    vec4 wa = wasser(lok, vAbstand, false);
    if (innen && wa.w < 2e-3) discard;
    vec4 B = innen ? bilinear(1, lok) : vec4(0.0);
    vec4 C = innen ? bilinear(2, lok) : vec4(0.0, 0.0, clip.z, 0.0);
    float h = innen ? C.z : clip.z;
    float frisch = clamp(B.x, 0.0, 1.0), alt = clamp(B.y, 0.0, 1.0), brechen = clamp(B.w, 0.0, 1.0);
    vec3 wz = innen ? walze(B, lok) : vec3(0.0);                      // seit WS1d: Walze (Hebung, Deckung, Mulde)
    float roll = wz.y;
    // ---- Normale: Fläche des Lösers + kurze Wellen (gedämpft in Walze und Schaum und im ganz Flachen)
    float daempf = (1.0 - clamp(roll + frisch + 0.5 * alt, 0.0, 1.0)) * smoothstep(0.0, 0.3, h);
    float rest;
    vec2 blickL = lok - auge.xy;
    blickL = length(blickL) > 1e-3 ? normalize(blickL) : vec2(1.0, 0.0);
    float sinG = clamp(abs(vRel.y) / max(abst, 1e-3), 0.02, 1.0);
    vec3 k = kurzA(lok, fuss, blickL, sinG, daempf, rest);
    float fussL = fuss / sinG;                                          // Fuß längs des Blicks (seit WS1h)
    vec2 grad = wa.yz + k.yz;
    // Weißwasser: aufgewühlte Oberfläche, wo es bricht
    float wild = roll;
    if (wild > 0.01) {
        float s = 0.6;
        vec2 p = lok * 1.7 + vec2(achse.w * 0.8, 0.0);
        grad += wild * s * (vec2(fbmF(p, 4, fussL * 1.7), fbmF(p + 5.2, 4, fussL * 1.7)) - 0.5);
    }
    vec3 n = normalize(richtungWelt(normalize(vec3(-grad, 1.0))));
    vec3 v = normalize(-vRel);
    // seit WS3: in der Lippe die Normale aus dem verschobenen Netz (die Fläche hängt über, ihre Unterseite zeigt nach unten)
    float lippe = smoothstep(0.03, 0.25, vLippe);
    vec3 ng = normalize(cross(dFdx(vRel), dFdy(vRel)));
    if (dot(ng, v) < 0.0) ng = -ng;
    if (lippe > 0.0) n = normalize(mix(n, ng, lippe));
    if (dot(n, v) < 0.02) n = normalize(n + v * (0.02 - dot(n, v)));
    float hgt = max(0.5, vRel.y + auge.z);
    vec3 l = hw.sonne.xyz;
    vec3 Es = sonneAm(l, hw.sonneE.rgb * hw.farbe.rgb, hgt);
    vec3 Ed = Es * max(0.0, l.y) + himmelE(vec3(0.0, 1.0, 0.0));
    // ---- Spiegelung und Glanz
    // seit WS1d: was weder Netz noch Bildpunkt zeigen (Restvarianz σ² der kurzen Wellen), kippt die Facetten, die man sieht,
    // zum Auge hin; so spiegelt das ferne Meer den Himmel über der Kimm (dunkler, blauer) statt des hellen Dunsts an der
    // Kimm, wie eine glatte Fläche es täte [G]
    // seit WS4d (WSF23 A, B33): nicht mehr eine Normale, um 1,1 σ zum Auge gekippt, sondern das Mittel über fünf Neigungen
    // längs des Blicks (Gauß-Hermite, σ je Achse aus der Restvarianz), Fresnel und Himmel je Neigung, gewichtet nach der
    // Fläche, die das Auge von der Facette sieht (∝ max(0, nᵢ·v) / nᵢ·n). Im streifenden Blick sind Fresnel und Himmel stark
    // nichtlinear: Die vom Auge weg geneigten Facetten spiegeln den hellen Himmel über der Kimm mit hohem Fresnel. Mit einer
    // Normale war bei Wellen 5 das Wasser neben der Glitzerbahn 2–3 Blenden zu dunkel (WS4c). Die Gewichte kippen das Mittel
    // weiter zum Auge, wie es die eine Normale tat
    vec3 vh = normalize(vec3(v.x, 0.0, v.z) + 1e-5);
    float sig = sqrt(rest);
    const float GH_X[5] = float[](0.0, 1.3556262, -1.3556262, 2.8569700, -2.8569700);
    const float GH_W[5] = float[](0.5333333, 0.2220759, 0.2220759, 0.0112574, 0.0112574);
    float F = 0.0, sw = 0.0;
    vec3 FLr = vec3(0.0);
    for (int iq = 0; iq < 5; iq++) {
        vec3 ni = normalize(n + GH_X[iq] * sig * vh);
        float nv = dot(ni, v);
        if (nv <= 0.0) continue;
        float wq = GH_W[iq] * nv / max(dot(ni, n), 0.05);
        float Fq = fresnelW(nv);
        vec3 rq = reflect(-v, ni);
        rq.y = max(rq.y, 0.005);
        F += wq * Fq;
        FLr += wq * Fq * ansicht(ansichtT, normalize(rq), hw.sonne.w);
        sw += wq;
    }
    if (sw > 0.0) {
        F /= sw;
        FLr /= sw;
    } else {
        F = fresnelW(0.02);
        vec3 r0 = reflect(-v, n);
        r0.y = max(r0.y, 0.005);
        FLr = F * ansicht(ansichtT, normalize(r0), hw.sonne.w);
    }
    vec3 hv = normalize(v + l);
    float al = clamp(sqrt(2.0 * rest) + 0.02, 0.02, 0.5) + wild * 0.3;
    float nh = max(dot(n, hv), 0.0), D = al * al / (L_PI * pow(nh * nh * (al * al - 1.0) + 1.0, 2.0));
    float Fh = fresnelW(dot(v, hv));
    vec3 glanz = Es * Fh * D * 0.25 / max(dot(n, v), 0.05) * step(0.0, dot(n, l));
    // ---- Licht aus dem Wasser: Säule (trüb) und Grund
    float sb = optik.w;
    float K = optik.x;
    vec3 rinf = mix(vec3(0.010, 0.022, 0.024), vec3(0.040, 0.050, 0.030), sb) * optik.y;   // R∞ je Kanal [G]
    if (rinfV.w > 0.5) rinf = rinfV.rgb;                                // seit WH1b: wie das Wasser der Anwendung
    // seit WS4f (Werkbuch Wellenstudio 25, WSF69 A): Trübe der Brandung (aufgewirbelter Sand, ws_feld.comp): die Säule löscht
    // schneller aus (K bis × 10) und ihr R∞ geht zum trüben Ende (wie Schwebstoff 1). Befund WS4e: vor der Welle von Wellen 3
    // schien der Sand durch, das Feld war zweimal zu hell und warm statt blaugrau [G]
    float trueb = innen ? clamp(C.w, 0.0, 1.0) * brandungV.x : 0.0;
    K *= 1.0 + 9.0 * trueb;
    rinf = mix(rinf, vec3(0.040, 0.050, 0.030) * optik.y, 0.8 * trueb);
    float cw = sqrt(max(0.0, 1.0 - (1.0 - dot(n, v) * dot(n, v)) / (1.34 * 1.34)));
    float T = exp(-K * h * (1.0 + 1.0 / max(cw, 0.2)));
    vec3 grund = sandV.rgb * vec3(0.5, 0.48, 0.45);
    vec3 Lk = (rinf / L_PI * (1.0 - T) + grund / L_PI * T) * Ed;
    // Durchscheinen: dünne, steile Kämme, die zum Auge stehen; Licht von Sonne und hellem Himmel dahinter [G]
    float ueber = wa.x - achse.z;
    float kamm = max(smoothstep(0.05, 0.6, ueber) * smoothstep(0.08, 0.35, length(wa.yz)), lippe) * (1.0 - 0.7 * wild);
    // seit WS4a3: die ganze steile Front scheint durch, nicht nur der dünne Kamm (Wellen 4: olivgrüne Front im Gegenlicht, WS4a2
    // maß grau, b* 0 statt 31). Je steiler, desto dünner das Wasser zwischen Front und Licht dahinter; über dem Ruhewasser mehr,
    // im Tal nichts; gedämpft mit K über rund 0,8 m [G]
    float frontS = smoothstep(0.15, 0.5, length(wa.yz)) * smoothstep(-0.3, 0.4, ueber) * exp(-optik.x * 0.8);
    kamm = max(kamm, 0.7 * frontS * (1.0 - 0.7 * wild));
    vec3 nh2 = normalize(vec3(n.x, 0.0, n.z) + 1e-4);
    float zuMir = clamp(dot(normalize(vec3(v.x, 0.0, v.z) + 1e-4), nh2), 0.0, 1.0);
    // seit WS4a3 trüb früher oliv (Nordsee: Wellen 2–4 grünlich bis oliv, nicht türkis) [G]
    vec3 tint = mix(vec3(0.20, 0.62, 0.46), vec3(0.46, 0.50, 0.20), smoothstep(0.1, 0.6, sb));
    float vorwaerts = pow(clamp(dot(-v, l) * 0.5 + 0.5, 0.0, 1.0), 3.0);
    // seit WS4e (WSF67 B, Befund WS4e): das Licht fällt durch die Rückseite des Kamms ein, nicht auf eine waagerechte Fläche.
    // Bis WS4b stand hier max(0,05, l.y): bei tiefer Sonne (Wellen 5, 4,5°) war der Kamm im Gegenlicht zwölfmal zu dunkel.
    // Die Rückseite ist die Front waagerecht gespiegelt (für flaches Wasser oben, wie bisher); es zählt die größere Einstrahlung
    // von oben (wie bisher) oder durch die Rückseite – bei hoher Sonne bleibt es wie bis WS4b [G]
    vec3 nHinten = normalize(vec3(-n.x, max(n.y, 0.05), -n.z));
    vec3 Lsss = schaumV.w * kamm * zuMir * tint * (0.08 * Es * (0.25 + 2.0 * vorwaerts) * max(max(0.05, l.y), dot(nHinten, l)) + 0.12 * himmelE(normalize(vec3(-n.x, 0.6, -n.z))));
    vec3 Lw = FLr + glanz + (1.0 - F) * (Lk + Lsss);
    // seit WH4 (WSF34 A): die Auflage, vormultipliziert (Farbe auflC, Deckung auflA). Die Fläche selbst zeichnet die Anwendung
    // mit ihrer Optik; das Studio legt darüber die überhängende Lippe als Wasser (die kennt die Fläche der Anwendung nicht),
    // dann Schaum und Walze. Das Durchscheinen dünner Kämme nicht: Als Licht dazu lag es auf der Fläche der Anwendung als
    // Gitter heller Linien längs der Kämme (Lauf WH4, von oben)
    vec3 auflC = Lw * lippe;
    float auflA = lippe;
    // ---- Schaum: frisch als dichte, blasige Decke, alt als Netz und Schlieren längs der Strömung (Zellrauschen in einem Raum,
    // der mit der Strömung gestreckt ist), weich nach der Größe eines Bildpunkts (seit WS2b)
    vec2 fl = C.xy;
    float sp = length(fl);
    vec2 fd = sp > 0.05 ? fl / sp : normalize(windV.xy + vec2(1e-3, 0.0));
    vec2 q = vec2(dot(lok, fd), dot(lok, vec2(-fd.y, fd.x)));
    q.x *= 0.8;                                                         // längs der Strömung wenig gestreckt (seit WS1g; 0,45 gab parallele Striche)
    vec2 pw = q / max(schaumV.x, 0.05);
    // alter Schaum als Fäden und Flecken: verwirbeltes Rauschen (Kämme des Rauschens als Fäden, seine Höhen als Flecken),
    // statt der Zellränder von WS1b, die wie gesprungenes Eis aussahen [G]
    float fpw = fussL / max(schaumV.x, 0.05);                            // Fuß in Einheiten von pw (seit WS1h)
    vec2 wv = vec2(fbmF(pw * 0.35, 3, fpw * 0.35), fbmF(pw * 0.35 + 3.1, 3, fpw * 0.35));
    vec2 p2 = pw * 0.6 + 2.2 * wv;
    float rn = fbmF(p2, 4, fpw * 0.6);
    // seit WS1g: Fäden dünner und nur in Flecken (Maske auf rund 6 m); vorher lagen sie gleichmäßig über der ganzen Brandungs-
    // zone und sahen nah wie Höhenlinien aus [G]
    float maske = smoothstep(0.35, 0.65, fbm(lok * 0.17 + vec2(3.3, 1.1), 3) / 0.875);
    // seit WS1j: der Faden ist ein Grat (1 − |2 rn − 1|); geht das Rauschen im Filter auf seinen Mittelwert 0,5, steht der
    // Grat überall auf 1 – nah am Auge gab das Sprenkel und Ringe (WS1i: mit schwarzem Schaum verschwinden sie). Darum: Grat
    // nach der Ableitung im Bild geglättet, und wo die Fäden schmaler sind als zwei Bildpunkte, ihre mittlere Deckung
    float rr = 1.0 - abs(2.0 * rn - 1.0), wr = fwidth(rr);
    float sichtF = clamp(1.0 / (2.0 * fpw * 0.6 * 4.0) - 1.0, 0.0, 1.0);
    float faden = mix(0.08, smoothstep(0.86 - wr, 0.97 + wr, rr) * 0.11 / (0.11 + wr), sichtF) * maske;
    float flecken = smoothstep(0.62, 0.82, fbmF(p2 * 0.45 + 9.3, 4, fpw * 0.27));
    float mu = clamp(schaumV.x / (2.0 * fuss / sqrt(sinG)) - 1.0, 0.0, 1.0);   // Muster sichtbar? (seit WS1e mit dem Blickwinkel)
    float loch = fbmF(pw * 0.7, 4, fpw * 0.7);
    // seit WS1d: frischer Schaum hinter der Walze dicht, aber löchrig; alter Schaum nur als Spitze (Fäden, wenig Flecken),
    // nie als ganze Decke, und dunkler als frischer (Blasen zerfallen, Wasser dazwischen) [G]
    float dicht = smoothstep(0.35, 0.8, frisch + 0.6 * (loch - 0.5)) * (0.8 + 0.2 * fbmF(pw * 3.0, 3, fpw * 3.0));
    float spitze = max(faden * smoothstep(0.05, 0.5, alt), 0.8 * flecken * smoothstep(0.3, 0.8, alt));   // Flecken seit WS3b früher
    spitze = mix(0.25 * alt, spitze, mu);
    // seit WS5b: Schaumteppich. Wo viel alter Schaum liegt, deckt er die Fläche als löchrige Decke, nicht nur als Spitze.
    // Das Gedächtnis gibt es her (Profil WS5a): Wellen 2 als Sturmflut alt 0,35–0,58 über 170 m, Wellen 1 auf den Bänken
    // 0,32–0,38, in den Rinnen 0,12–0,18. So wird die Brandung im Sturm weiß, bei Wellen 1 entstehen Bänder über den Bänken [G]
    // WS5d–f: nie ganz zu (WS5b: Wellen 2 alt 0,8–0,94, die Brandung wurde ein Schneefeld) und nicht im Schwall: Auf dem
    // Strand und im Schwall (unter rund 0,3 m) liegt der Schaum als dünne Spitze, nicht als Decke (WS5b: steiler Strand, die
    // letzten 15 m ganz weiß; im Foto nasser Sand mit Spitze). In der inneren Brandung (0,5–1 m, Wellen 2) bleibt die Decke
    // (WS5e mit 0,3–1,2 m: dort dunkel, im Foto ganz weiß). Schwellen zwischen WS5b (0,2–0,55: Schneefeld) und WS5d
    // (0,3–0,85: kaum Decke) [G]
    float tepD = smoothstep(0.25, 0.7, alt) * smoothstep(0.1, 0.4, h);
    float tl = fbmF(pw * 0.22 + vec2(4.7, 1.3), 4, fpw * 0.22);              // Löcher rund 4,5 Körner groß
    float tep = smoothstep(0.4, 0.7, tl + 0.8 * (tepD - 0.5)) * tepD * 0.85;
    float deck = clamp(max(max(dicht, 0.6 * spitze * schaumV.y), 0.9 * tep * schaumV.y), 0.0, 1.0);
    deck = mix(deck, max(max(0.8 * frisch, 0.2 * alt), 0.6 * tepD * tepD) * schaumV.y, 1.0 - mu);   // weit weg: im Mittel
    if (brandungV.z > 0.5) deck = 0.0;                                  // seit WS4g: Schaumdecke aus (Versuch, WSF72 A)
    vec3 nS = normalize(n + 0.5 * vec3(fbmF(pw * 2.0, 3, fpw * 2.0) - 0.5, 0.0, fbmF(pw * 2.0 + 3.0, 3, fpw * 2.0) - 0.5));
    vec3 Ef = Es * (max(0.0, dot(nS, l)) * wsAnteil(1) + 0.25 * max(0.0, dot(-nS, l)) * wsAnteil(2)) + himmelE(nS) * wsAnteil(3);   // durchscheinend seit WS4a3; Anteile seit WS4h
    // seit WS4e4 (WSF67 B, Befund WS4e3): auch das Licht des Himmels hinter dem Schaum scheint durch, nicht nur die Sonne. Im
    // Abendlicht ist der Himmel über der Sonnenseite viel heller als die Sonne auf die Fläche (Wellen 5: Schaum auf der Front
    // rund 800 cd/m², grau vom Osthimmel, das Wasser daneben 4 000 … 6 000); gleicher Anteil wie die Sonne (0,25) [G]
    Ef += 0.25 * himmelE(-nS) * wsAnteil(4);
    float alb = mix(0.75, 1.0, smoothstep(0.1, 0.6, frisch));
    vec3 Lf = alb * optik.z / L_PI * Ef * (0.9 + 0.2 * fbmF(pw * 3.0, 2, fpw * 3.0));
    // seit WS4e (WSF67 B): Schaum im Gegenlicht leuchtet – nach vorn gestreut, halb gewichtet zum diffusen Teil [G]
    Lf += alb * optik.z * Es * 0.5 * wsVorne(nS, v, l, 0.8) * wsAnteil(2);
    vec3 L = mix(Lw, Lf, deck);
    auflC = mix(auflC, Lf, deck);
    auflA = mix(auflA, 1.0, deck);
    // seit WS1d: die Walze, ein Körper aus Blasen: Normale aus dem gehobenen Netz (Klumpen), fein aufgeraut; Schatten in
    // den Mulden zwischen den Klumpen; am ausgefransten Rand scheint sie grünlich wie dünnes Wasser [G]
    if (roll > 0.0) {
        // seit WS1e: Normale der Klumpen aus dem Gefälle der Hebung (Differenzen über 0,12 m), nicht aus den Dreiecken des
        // Netzes (die gaben Facetten wie zerknülltes Papier)
        const float e = 0.12;
        vec2 ex = vec2(e, 0.0), ey = vec2(0.0, e);
        vec2 gw = vec2(walze(bilinear(1, lok + ex), lok + ex).x - walze(bilinear(1, lok - ex), lok - ex).x,
                       walze(bilinear(1, lok + ey), lok + ey).x - walze(bilinear(1, lok - ey), lok - ey).x) / (2.0 * e);
        vec3 nK = normalize(richtungWelt(normalize(vec3(-(grad + gw), 1.0))));
        if (lippe > 0.0) nK = normalize(mix(nK, ng, lippe));
        // seit WS3e: Weißwasser als Schaum statt Schnee. Schlieren laufen die Front hinab (Laufrichtung −∇w): fein quer zum
        // Kamm (rund 0,25 m), lang längs (rund 2 m), sie wandern mit der Zeit. Dazu Fasern (0,15 m), blasige Normale, tiefe
        // Mulden, Schatten von der Sonne weg; am Rand ausgefranst mit Löchern, dünne Stellen grünlich [G]
        // Laufrichtung fest zum Strand (+ξ) seit WS3f2: aus −∇w drehte sie um jeden Klumpen, die Schlieren wurden Marmor. Auf der
        // steilen Front ändert sich ξ kaum mit der Höhe – so stehen die Schlieren im Bild senkrecht [G]
        vec2 lauf = vec2(1.0, 0.0);
        vec2 kammR = vec2(-lauf.y, lauf.x);
        vec2 qs = vec2(dot(lok, kammR) * 4.0, dot(lok, lauf) * 0.5 - achse.w * 0.3);
        // Fuß auf der Walze nach ihrer eigenen Neigung zum Auge (seit WS3f): die Front steht steil, der Blick trifft sie fast
        // senkrecht; mit dem Fuß der flachen Fläche (fussL) war alles Rauschen weggefiltert, die Walze glatt wie Schnee
        float fussW = fuss / clamp(abs(dot(v, nK)), 0.05, 1.0);
        float schl = fbmF(qs, 3, fussW * 4.0) / 0.875;
        float faser = fbmF(lok * 7.0 + vec2(achse.w * 0.8, 0.0), 3, fussW * 7.0) / 0.875;
        vec3 nW = normalize(nK + 0.45 * vec3(fbmF(lok * 6.5, 3, fussW * 6.5) - 0.44, 0.0, fbmF(lok * 6.5 + 7.7, 3, fussW * 6.5) - 0.44));
        float mulde = wz.z;
        float ao = mix(1.0, 0.35, smoothstep(0.3, 0.85, mulde)) * mix(0.7, 1.05, schl);
        // seit WS4a3: Schaum lässt Licht durch (Blasen, Gischt); steht die Sonne hinter der Walze, leuchtet ihre dem Auge
        // zugewandte Seite (WS4a2: Schaum im Gegenlicht L 45 statt 79). Rund ein Drittel, durch Mulden weniger [G]
        // seit WS4h (WSF76 A, Befund WS4h1a): durch den Körper der Walze nach ihrer Dicke (Zweistrom wie der Schaum der Lippe,
        // wsDurchSchaum), nicht fest 0,35. Dicke: Hebung plus rund 0,2 m Schwall darunter [G]. Bei Wellen 5 kam ein Viertel des Lichts
        // im Brecher als Sonne von hinten (243 von 935 cd/m², R/G 1,86); mit dem Weißabgleich wurde der Schaum rosa statt blaugrau
        float tW = wsDurchSchaum(0.2 + wz.x);
        float durch = tW * max(0.0, dot(-nW, l)) * (1.0 - 0.6 * mulde);
        durch *= 0.6 + 1.2 * vorwaerts;                                 // seit WS4e: nach vorn mehr (Blasen streuen nach vorn) [G]
        vec3 Ew = Es * (max(0.0, dot(nW, l)) * mix(1.0, 0.55, mulde) * wsAnteil(1) + durch * wsAnteil(2)) + himmelE(nW) * ao * wsAnteil(3);
        Ew += himmelE(-nW) * tW * (1.0 - 0.6 * mulde) * wsAnteil(4);    // seit WS4e4: Himmel hinter der Walze scheint durch (seit WS4h nach der Dicke) [G]
        vec3 Lwalze = optik.z / L_PI * Ew * mix(0.62, 1.08, schl) * (0.9 + 0.2 * faser);
        Lwalze += optik.z * Es * 0.5 * wsVorne(nW, v, l, 0.8) * ao * wsAnteil(2);   // seit WS4e: der beschienene Rand im Gegenlicht [G]
        float deckW = smoothstep(0.0, 0.85, roll) * smoothstep(0.15, 0.55, roll + 0.5 * (schl - 0.5) + 0.3 * (faser - 0.5));
        float duenn = 1.0 - smoothstep(0.25, 0.75, deckW);
        Lwalze = mix(Lwalze, Lwalze * vec3(0.72, 0.92, 0.84), 0.6 * duenn);
        L = mix(L, Lwalze, deckW);
        auflC = mix(auflC, Lwalze, deckW);
        auflA = mix(auflA, 1.0, deckW);
    }
    if (auflage) {
        auflC *= wRand * hw.sonneE.w;
        auflA *= wRand;
        if (auflA < 2e-3 && max(auflC.r, max(auflC.g, auflC.b)) < 1e-3) discard;
        farbe = vec4(min(auflC, vec3(60000.0)), auflA);
        return;
    }
    // dünner Film am Rand: der Grund scheint durch, Wasser blendet weich aus
    float film = smoothstep(2e-3, 0.03, h);
    if (innen && film < 1.0) {
        vec3 nN = normalize(richtungWelt(vec3(0.0, 0.0, 1.0)));
        vec3 Lg = grund / L_PI * (Es * max(0.0, l.y) + himmelE(nN));
        L = mix(Lg * (1.0 - F) + FLr, L, film);
    }
    farbe = vec4(min(L * hw.sonneE.w, vec3(60000.0)), 1.0);
}
