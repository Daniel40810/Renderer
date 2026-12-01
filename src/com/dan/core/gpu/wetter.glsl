// wetter.glsl – core.gpu (seit Wetter W2, Wetter-Werkbuch 5): das Wetter für alle Bildmodule, die es empfangen. render.wetter
// legt die Werte unter „Wetter/Werte“ ab (std430, Aufbau unten) und die Wolkenkarte unter „Wetter/Wolken“ (RGBA, kachelbar,
// linear und wiederholt gelesen); die Module kennen einander nicht, darum stehen der Aufbau und das Lesen hier, wie beim
// Schatten der Häuser (bauschatten.glsl). Vor dem Einbinden setzen: WETTER_WERTE und WETTER_WOLKEN (Bindungen in Satz 0).
// Ohne Wetter (an.x = 0) ist jede Funktion hier neutral: Faktor 1, Albedo und Licht unverändert.
//
// Raum: relativ zum Auge, x Ost, y oben, z Süd (wie das Bild); Höhen in m NHN. Die Wolkenkarte liegt fest in der Welt:
// Kartenstelle = (x, −z) + karte.xy (m), die Anwendung rechnet den Versatz in double (Lage des Auges und Zug der Wolken,
// modulo der Kachel). Die Kanäle der Karte sind auf 0 … 1 gleich verteilt (render.wetter.Wolkenkarte): r Schicht (fBm),
// g Haufen (Zellen mit Rand), b Feines, a große Zellen (Schauer). Bei gleich verteilten Formen deckt „Form > 1 − b“
// genau den Anteil b der Karte [G].

#define WETTER_PI 3.14159265359
struct Wetterwerte {
    vec4 an;       // x an (1) oder aus (0), y Zeit (s, modulo 600), z Augenhöhe (m NHN), w Boden unter dem Auge (m NHN)
    vec4 wolken;   // x Bedeckung der tiefen Wolken (0 … 1), y Basis (m NHN), z Obergrenze (m NHN), w Haufen (0 Schicht … 1 Haufen)
    vec4 dichte;   // x Auslöschung in der Wolke β (1/m), y Turm (0 … 1, Cumulonimbus), z mittlere Durchlässigkeit der Sonne T̄, w Kachel der Karte (m)
    vec4 karte;    // xy Versatz der tiefen Karte (m; Ost, Nord), zw der hohen (m)
    vec4 hoch;     // x Bedeckung der hohen Wolken (0 … 1), y Höhe (m NHN), z optische Dicke, w Kachel der hohen Karte (m)
    vec4 nieder;   // x Regen (mm/h), y Schnee (cm/h), z Hagel (0 … 1), w Schauerzellen in der Ferne (0 … 1)
    vec4 luft;     // x Sicht der Luft, wie der Himmel sie rechnet (m), y Dunst und Nebel darüber hinaus β am Boden (1/m), z ihre Höhe H (m), w Temperatur (°C)
    vec4 boden;    // x Nässe (0 … 1), y Schneedecke (m), z Zug der hohen Wolken (rad, wohin), w Stufe (0 niedrig … 2 hoch)
    vec4 wind;     // x Ost, y Nord (m/s in 10 m, wohin), z Böe (Faktor ≥ 1), w Gewitter (0 … 4)
    vec4 blitz;    // xyz Fußpunkt des Blitzes relativ zum Auge (m), w Lichtstärke jetzt (cd; 0 keiner)
    vec4 blitzB;   // x Art (0 zur Erde, 1 in der Wolke), y Höhe des Lichts relativ zum Auge (m), z, w
    vec4 frei;
};
layout(set = 0, binding = WETTER_WERTE, std430) readonly buffer WetterPuffer { Wetterwerte ww; };
layout(set = 0, binding = WETTER_WOLKEN) uniform sampler2D wetterKarteT;

bool wetterAn() { return ww.an.x > 0.5; }

/** Kartenstelle (m) der tiefen Wolken über dem Ort rel (relativ zum Auge). */
vec2 wetterKarte(vec3 rel) { return vec2(rel.x, -rel.z) + ww.karte.xy; }

/**
 * Die Säule der tiefen Wolken an der Kartenstelle m: x Anteil der Dicke (0 frei … 1 bis zur Obergrenze), y Rand (0 … 1,
 * wie weit über der Schwelle; für Dichte und Schauer). Haufen: Kuppeln aus Zellen, in der Mitte am dicksten; Schicht: die
 * volle Dicke mit leichtem Wellen. Ohne Wetter 0.
 */
vec2 wetterSaeule(vec2 m) {
    float cov = ww.wolken.x;
    if (!wetterAn() || cov <= 0.002) return vec2(0.0);
    float s = ww.dichte.w;
    vec4 a = texture(wetterKarteT, m / s);
    float hauf = ww.wolken.w;
    // seit W2b ohne Feines in der Säule (es stellte senkrechte Fransen auf, Befund Lauf W2b); das zerfranst wolken.comp in 3D
    float f = mix(a.r, a.g, hauf);
    float schwelle = 1.0 - cov;
    float ueber = f - schwelle;
    if (ueber <= 0.0) return vec2(0.0, 0.0);
    float rand = clamp(ueber / max(0.08, cov), 0.0, 1.0);
    // Haufen: Kuppel (der Rand steigt wie √ zur Mitte), Türme höher; Schicht: nach 0,06 voll, oben gewellt
    float kuppel = pow(clamp(ueber / max(0.12, 0.55 * cov), 0.0, 1.0), 0.6) * mix(0.55, 1.0, ww.dichte.y);
    float schicht = smoothstep(0.0, 0.06, ueber) * (0.82 + 0.18 * a.b);
    // seit Wetter W4d (Befund Lauf WetterW4c: Funkeln um die Sonne unter einer geschlossenen Decke): ab 7/8 ist eine Schicht
    // überall voll dick, ohne dünne Stellen, durch die die Sonne vorwärts gestreut blitzt [G]
    schicht = max(schicht, smoothstep(0.85, 0.97, cov) * (0.82 + 0.18 * a.b));
    return vec2(mix(schicht, kuppel, hauf), rand);
}

/**
 * Durchlässigkeit der tiefen Wolken für die Sonne (oder den Mond) über dem Ort rel, in Richtung l zur Quelle, geteilt durch
 * die mittlere T̄, die das Licht des Himmels schon trägt (Himmel/Werte, farbe): Mittel über die Fläche ≈ 1, im Schatten
 * einer Wolke < 1, in der Lücke 1 / T̄. Ohne Wetter genau 1.
 */
float wetterSonne(vec3 rel, vec3 l) {
    if (!wetterAn() || ww.wolken.x <= 0.002) return 1.0;
    float hOrt = rel.y + ww.an.z;
    float mitte = 0.5 * (ww.wolken.y + ww.wolken.z);
    if (l.y <= 0.02 || hOrt >= mitte) return 1.0;
    vec3 p = rel + l * ((mitte - hOrt) / l.y);
    vec2 s = wetterSaeule(wetterKarte(p));
    float dicke = s.x * (ww.wolken.z - ww.wolken.y);
    float tau = ww.dichte.x * dicke * 0.6 / max(l.y, 0.15);
    float t = exp(-min(tau, 30.0));
    float tm = max(ww.dichte.z, 0.02);
    return clamp(t / tm, 0.0, 1.0 / tm);
}

/** Hash 0 … 1 für Flecken des Schnees (fest in der Welt über die Kartenstelle). */
float wetterFleck(vec2 m) {
    vec4 a = texture(wetterKarteT, m / 37.0);
    vec4 b = texture(wetterKarteT, m / 4.1 + vec2(0.13, 0.57));
    return 0.6 * a.b + 0.4 * b.r;
}

/**
 * Anteil der Schneedecke an einem Ort (0 … 1) mit Normale n: dünner Schnee fleckig (erst die Mulden, dann alles), auf
 * steilen Flächen keiner, auf Watt und Wasser keiner (offen: der Anteil, der nass oder Wasser ist, 0 … 1).
 */
float wetterSchnee(vec3 rel, vec3 n, float offen) {
    if (!wetterAn() || ww.boden.y <= 0.0005) return 0.0;
    float tiefe = ww.boden.y;
    float fl = wetterFleck(wetterKarte(rel));
    float deck = smoothstep(0.0, 1.0, tiefe / 0.04 + (fl - 0.5) * 1.2);     // 4 cm: geschlossen [G]
    deck *= smoothstep(0.45, 0.8, n.y);
    return clamp(deck * (1.0 - offen), 0.0, 1.0);
}

/** Nässe des Bodens (0 … 1) aus dem Wetter: dunkler und mit Glanz; unter Schnee keine. */
float wetterNass() { return wetterAn() ? clamp(ww.boden.x, 0.0, 1.0) : 0.0; }

/**
 * Seit Wetter W4 (WF33 A): Schnee auf einem Dach (0 … 1). Reet und Ziegel halten Schnee bis rund 55° Neigung; die Decke
 * schließt bei 3 cm, dünner fleckig nach der Karte; an Graten und am First weht er ab [G].
 */
float wetterSchneeDach(vec3 rel, vec3 n) {
    if (!wetterAn() || ww.boden.y <= 0.0005) return 0.0;
    float fl = wetterFleck(wetterKarte(rel) * 1.7);
    float deck = smoothstep(0.0, 1.0, ww.boden.y / 0.03 + (fl - 0.5) * 1.0);
    return clamp(deck * smoothstep(0.42, 0.62, n.y), 0.0, 1.0);
}

/**
 * Seit W4: Schnee auf Halmen und Laub (0 … 1): liegt oben auf (nach n.y), auf Halmen erst ab 2 cm Decke sichtbar, auf
 * Laub höchstens zur Hälfte [G].
 */
float wetterSchneeHalm(vec3 rel, vec3 n, bool laub) {
    if (!wetterAn() || ww.boden.y <= 0.001) return 0.0;
    float fl = wetterFleck(wetterKarte(rel) * 3.1);
    float tief = smoothstep(0.0, 1.0, ww.boden.y / 0.05 + (fl - 0.5) * 0.8);
    // Halme stecken im Schnee (unabhängig von ihrer Richtung); auf Laub liegt er oben auf
    float auf = laub ? 0.5 * tief * smoothstep(-0.1, 0.7, n.y) : 0.85 * tief;
    return clamp(auf, 0.0, 1.0);
}
