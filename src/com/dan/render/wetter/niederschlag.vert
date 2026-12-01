#version 460
// niederschlag.vert – render.wetter (seit Wetter W2): je Teilchen eine Tafel aus sechs Ecken, ohne Eckpuffer (Instanz =
// Teilchen). Regen: Tropfen nach Marshall–Palmer (N(D) ~ e^(−Λ D), Λ = 4,1 R^(−0,21) je mm), Fallgeschwindigkeit
// 9,65 − 10,3 e^(−0,6 D) m/s (Atlas 1973), als Streifen längs der Bewegung über die Belichtungszeit, mindestens einen
// Bildpunkt breit, die Deckkraft nach dem Anteil der Fläche (wie die Gischt). Schnee: Flocken 2 … 8 mm, 0,5 … 1,2 m/s,
// mit dem Wind und einem Taumeln (Ausschlag 8 … 23 cm) [G]. Hagel: fällt, springt zweimal (Stoßzahl 0,45, Graupel 0,25)
// und bleibt liegen, bis er vergeht [G]. Spritzer: wo ein Tropfen den Boden trifft, eine Krone für 0,12 s [G].
#include "/com/dan/render/wetter/niederschlag.glsl"
layout(location = 0) out vec2 vUv;
layout(location = 1) out float vAlpha;
layout(location = 2) out vec3 vRel;
layout(location = 3) flat out int vArt;      // 0 Streifen, 1 Kugel, 2 Krone
layout(location = 4) flat out vec3 vL;

void aus() { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); vUv = vec2(0.0); vAlpha = 0.0; vRel = vec3(0.0); vArt = 0; vL = vec3(0.0); }

void main() {
    int i = gl_InstanceIndex, kind, k;
    if (i < n.x) { kind = 0; k = i; }
    else if (i < n.y) { kind = 1; k = i - n.x; }
    else if (i < n.z) { kind = 2; k = i - n.y; }
    else if (i < n.w) { kind = 3; k = i - n.z; }
    else if (i < n2.x) { kind = 4; k = i - n.w; }
    else if (i < n2.y) { kind = 5; k = i - n2.x; }
    else { aus(); return; }
    int id = k * 8 + kind;
    float tt = ka.z, boden = kb.x;
    float u0 = nRnd(id, 0), u1 = nRnd(id, 1), u2 = nRnd(id, 2), u3 = nRnd(id, 3), u4 = nRnd(id, 4), u5 = nRnd(id, 5);
    float boe = 1.0 + (wind.z - 1.0) * 0.5 * (1.0 + sin(tt * 0.7 + u5 * 6.2832));
    vec3 pos, vel;
    float groesse, alpha, g, alb;
    int art;
    if (kind <= 1) {
        // ---- Regen
        float B = kind == 0 ? kiste.x : kiste.y, Hk = kind == 0 ? kiste.z : kiste.w;
        vec2 o = kind == 0 ? versatz.xy : versatz.zw;
        float D = clamp(0.3 - log(max(u0, 1e-4)) / max(0.5, menge.w), 0.3, 5.0);
        float v = 9.65 - 10.3 * exp(-0.6 * D);
        vec2 w = wind.xy * (0.85 + 0.3 * u5) * boe;
        float yLow = max(boden, -0.5 * Hk);
        float x = nKiste(u1 * B + w.x * tt, o.x, B), z = nKiste(u2 * B + w.y * tt, o.y, B);
        float y = yLow + mod(u3 * Hk - v * tt, Hk);
        pos = vec3(x, y, z);
        vel = vec3(w.x, -v, w.y);
        groesse = D * 1e-3;
        float rand = (1.0 - smoothstep(0.38 * B, 0.5 * B, max(abs(x), abs(z)))) * smoothstep(0.0, 0.6, y - yLow) * (1.0 - smoothstep(Hk - 1.0, Hk, y - yLow));
        alpha = (kind == 0 ? 0.7 : 0.45) * rand;
        art = 0;
        g = 0.85;
        alb = 0.9;
    } else if (kind <= 3) {
        // ---- Schnee
        float B = kind == 2 ? kiste.x : kiste.y, Hk = kind == 2 ? kiste.z : kiste.w;
        vec2 o = kind == 2 ? versatz.xy : versatz.zw;
        float klein = clamp(1.0 - length(wind.xy) / 25.0, 0.4, 1.0);              // im Sturm kleinere Flocken [G]
        float D = (2.0 + 6.0 * u0) * klein;
        float v = 0.5 + 0.7 * u0;
        vec2 w = wind.xy * (0.9 + 0.2 * u5) * boe;
        float A = 0.08 + 0.15 * u4, om = 1.5 + 2.5 * u5;
        vec3 tau = vec3(A * sin(om * tt + 6.2832 * u3), 0.3 * A * cos(om * tt * 1.3 + 6.2832 * u2), A * cos(om * tt * 0.8 + 6.2832 * u1));
        tau.xz += wind.w * vec2(sin(0.31 * tt + 6.2832 * u1), cos(0.27 * tt + 6.2832 * u2));
        float yLow = max(boden, -0.5 * Hk);
        float x = nKiste(u1 * B + w.x * tt, o.x, B) + tau.x, z = nKiste(u2 * B + w.y * tt, o.y, B) + tau.z;
        float y = yLow + mod(u3 * Hk - v * tt, Hk) + tau.y;
        pos = vec3(x, y, z);
        vel = vec3(w.x + A * om * cos(om * tt + 6.2832 * u3), -v, w.y);
        groesse = D * 1e-3;
        float rand = (1.0 - smoothstep(0.38 * B, 0.5 * B, max(abs(x), abs(z)))) * smoothstep(0.0, 0.4, y - yLow) * (1.0 - smoothstep(Hk - 1.0, Hk, y - yLow));
        alpha = (kind == 2 ? 0.9 : 0.6) * rand;
        art = 1;
        g = 0.3;
        alb = 0.85;
    } else if (kind == 4) {
        // ---- Hagel: Fall aus 20 m, zwei Sprünge, Liegen
        float B = 1.5 * kiste.x;
        bool graupel = menge.z < 0.35;
        float D = graupel ? 2.0 + 3.0 * u0 : 5.0 + 15.0 * u0 * (0.4 + 0.6 * menge.z);
        float v = graupel ? 2.0 + 2.0 * u0 : 9.0 * pow(D / 10.0, 0.8) + 3.0;
        float e = graupel ? 0.25 : 0.45, hoch = 20.0;
        float tf = hoch / v, vb1 = e * v, t1 = 2.0 * vb1 / N_G, vb2 = e * vb1, t2 = 2.0 * vb2 / N_G, tr = graupel ? 1.0 : 2.5;
        float P = tf + t1 + t2 + tr, ph = tt + u3 * P, c = floor(ph / P), tau = ph - c * P;
        int ci = int(mod(c, 4096.0));
        float x0 = nRndC(id, 6, ci) * B, z0 = nRndC(id, 7, ci) * B, th = 6.2832 * nRndC(id, 8, ci);
        vec2 w = wind.xy * 0.3;
        vec2 hz = vec2(cos(th), sin(th)) * 0.3;
        vec2 xz;
        float y;
        alpha = 0.95;
        if (tau < tf) {
            xz = vec2(x0, z0) + w * (tau - tf);
            y = boden + hoch - v * tau;
            vel = vec3(w.x, -v, w.y);
        } else if (tau < tf + t1) {
            float s = tau - tf;
            xz = vec2(x0, z0) + hz * vb1 * s;
            y = boden + vb1 * s - 0.5 * N_G * s * s;
            vel = vec3(hz.x * vb1, vb1 - N_G * s, hz.y * vb1);
        } else if (tau < tf + t1 + t2) {
            float s = tau - tf - t1;
            xz = vec2(x0, z0) + hz * (vb1 * t1 + vb2 * s);
            y = boden + vb2 * s - 0.5 * N_G * s * s;
            vel = vec3(hz.x * vb2, vb2 - N_G * s, hz.y * vb2);
        } else {
            xz = vec2(x0, z0) + hz * (vb1 * t1 + vb2 * t2);
            y = boden;
            vel = vec3(0.0);
            alpha *= 1.0 - smoothstep(0.3 * tr, tr, tau - tf - t1 - t2);
        }
        groesse = D * 1e-3;
        y += 0.5 * groesse;
        float x = nKiste(xz.x, versatz2.x, B), z = nKiste(xz.y, versatz2.y, B);
        pos = vec3(x, y, z);
        alpha *= 1.0 - smoothstep(0.38 * B, 0.5 * B, max(abs(x), abs(z)));
        art = 1;
        g = 0.4;
        alb = graupel ? 0.8 : 0.7;
    } else {
        // ---- Spritzer: Krone auf dem Boden
        float B = kiste.x;
        float P = 0.3 + 0.3 * u0, ph = tt + u1 * P, c = floor(ph / P), tau = ph - c * P;
        const float DAUER = 0.12;
        if (tau > DAUER) { aus(); return; }
        int ci = int(mod(c, 4096.0));
        float x = nKiste(nRndC(id, 6, ci) * B, versatz2.z, B), z = nKiste(nRndC(id, 7, ci) * B, versatz2.w, B);
        float f = tau / DAUER, D = 1.0 + 2.5 * nRndC(id, 8, ci);
        groesse = (0.006 + 0.045 * sqrt(f)) * D / 2.5;
        pos = vec3(x, boden + 0.6 * groesse * sin(3.1416 * f) + 0.005, z);
        vel = vec3(0.0);
        alpha = 0.55 * (1.0 - f) * (1.0 - smoothstep(0.38 * B, 0.5 * B, max(abs(x), abs(z))));
        art = 2;
        g = 0.6;
        alb = 0.7;
    }
    float d = max(length(pos), 0.05);
    if (alpha < 0.003 || d < 0.25) { aus(); return; }
    int c6 = gl_VertexIndex % 6;
    const vec2 E[6] = vec2[](vec2(-1, -1), vec2(1, -1), vec2(1, 1), vec2(-1, -1), vec2(1, 1), vec2(-1, 1));
    vec2 q = E[c6];
    vec3 zumAuge = -pos / d;
    float pix = kb.y * d;
    vec3 rechts, oben;
    if (art == 0 || (art == 1 && length(vel) * ka.y > groesse * 2.0)) {
        // Streifen längs der Bewegung (Regen; schnelle Flocken und Körner)
        vec3 v = vel * ka.y;
        float len = length(v);
        vec3 achse = len > 1e-5 ? v / len : vec3(0.0, 1.0, 0.0);
        float b = max(groesse, pix);
        rechts = normalize(cross(achse, zumAuge) + vec3(0.0, 1e-5, 0.0)) * b * 0.5;
        oben = achse * (len * 0.5 + b * 0.5);
        pos += v * 0.5;
        // Regen: Tropfen bündeln das Licht (Linsen), der Streifen bleibt sichtbarer, als seine Fläche sagt [G]
        // seit W2b kräftiger (Befund W2b: Streifen im Bild kaum zu sehen): Regen und Flocken im Wind gleich [G]
        if (art == 0) alpha *= clamp(groesse / b, 0.7, 1.0) * clamp(20.0 * groesse / max(len, b), 0.45, 1.0);
        else alpha *= clamp(groesse / b, 0.6, 1.0) * clamp(10.0 * groesse / max(len, b), 0.4, 1.0);
    } else {
        // Kugel oder Krone: zum Auge gewandt, mindestens einen Bildpunkt
        float b = max(groesse, pix);
        rechts = normalize(cross(zumAuge, vec3(0.0, 1.0, 0.0)) + vec3(1e-5, 0.0, 0.0));
        oben = art == 2 ? vec3(0.0, 1.0, 0.0) : cross(rechts, zumAuge);
        rechts *= b * 0.5;
        oben *= b * 0.5;
        alpha *= min(1.0, (groesse / b) * (groesse / b) * 1.5);
    }
    vec3 w = pos + rechts * q.x + oben * q.y;
    vRel = w;
    vUv = q;
    vArt = art;
    vAlpha = alpha * kb.w;
    vL = min(nLicht(pos / d, g, alb) * hw.sonneE.w * exp(-ka.w * d), vec3(60000.0));
    float r2 = dot(w.xz, w.xz);
    gl_Position = vp * vec4(w.x, w.y - r2 * ka.x, w.z, 1.0);
}
