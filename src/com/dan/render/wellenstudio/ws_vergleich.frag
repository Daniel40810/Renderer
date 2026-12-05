#version 460
// ws_vergleich.frag – render.wellenstudio (WS1): das Referenzfoto über dem Bild des Studios. Art 1: Schieber (links der
// Linie das Foto), Art 2: Überblenden (Deckung). Das Foto füllt die Höhe, mittig, mit seinem Seitenverhältnis.
layout(set = 0, binding = 0) uniform sampler2D foto;
layout(push_constant) uniform P { int art; float teilung, deckung, seiteFoto; float breite, hoehe, f0, f1; } K;
layout(location = 0) out vec4 farbe;
void main() {
    vec2 px = gl_FragCoord.xy;
    float wFoto = K.hoehe * K.seiteFoto, x0 = 0.5 * (K.breite - wFoto);
    vec2 uv = vec2((px.x - x0) / wFoto, px.y / K.hoehe);
    bool drin = uv.x >= 0.0 && uv.x <= 1.0;
    float xs = K.teilung * K.breite;
    if (K.art == 1) {
        if (abs(px.x - xs) < 1.5) { farbe = vec4(0.95, 0.85, 0.3, 1.0); return; }
        if (px.x > xs || !drin) discard;
        farbe = vec4(texture(foto, uv).rgb, 1.0);
    } else if (K.art == 2) {
        if (!drin) discard;
        float a = K.deckung;
        farbe = vec4(texture(foto, uv).rgb * a, a);
    } else discard;
}
