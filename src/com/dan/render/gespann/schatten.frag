#version 460
// schatten.frag – render.gespann (K1): nur Tiefe. Seit A31: Haarkarten werfen Schatten nach ihrer mittleren Deckung
// (schmaler zum Rand, dünner zur Spitze); einzelne Stränge löst die Karte des Schattens nicht auf.
layout(location = 0) in vec3 vHaar;
void main() {
    if (vHaar.z > 0.5) {
        float rand = 1.0 - smoothstep(0.7, 1.0, abs(vHaar.y));
        if (0.66 * rand * (1.0 - smoothstep(0.6, 1.0, vHaar.x)) < 0.5) discard;
    }
}
