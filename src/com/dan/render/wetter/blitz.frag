#version 460
// blitz.frag – render.wetter (seit Wetter W2): Kanal und Schein, quer nach Gauß; additiv (Alpha 0 beim vormultiplizierten Mischen).
layout(location = 0) in vec2 vUv;
layout(location = 1) flat in vec3 vL;
layout(location = 2) flat in int vSchein;
layout(location = 0) out vec4 farbe;

void main() {
    float f = vSchein == 1 ? exp(-vUv.x * vUv.x * 2.5) : exp(-vUv.x * vUv.x * 4.0);
    farbe = vec4(min(vL * f, vec3(60000.0)), 0.0);
}
