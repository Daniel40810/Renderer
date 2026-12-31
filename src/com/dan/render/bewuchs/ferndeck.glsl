// ferndeck.glsl – render.bewuchs (seit Amrum H1): Deckung und Farbe eines fernen Gehölzes aus bis zu vier gebackenen Ansichten.
layout(set = 0, binding = 14) uniform sampler2DArray fernF;
layout(set = 0, binding = 15) uniform sampler2DArray fernN;
vec4 misch(sampler2DArray b, vec4 uv, uvec4 s, vec4 g) {
    vec2 u0 = uv.xy, u1 = uv.xz, x0 = dFdx(u0), y0 = dFdy(u0), x1 = dFdx(u1), y1 = dFdy(u1);
    vec4 f = vec4(0.0);
    if (g.x > 0.01) f += g.x * textureGrad(b, vec3(u0, float(s.x)), x0, y0);
    if (g.y > 0.01) f += g.y * textureGrad(b, vec3(u0, float(s.y)), x0, y0);
    if (g.z > 0.01) f += g.z * textureGrad(b, vec3(u1, float(s.z)), x1, y1);
    if (g.w > 0.01) f += g.w * textureGrad(b, vec3(u1, float(s.w)), x1, y1);
    return f;
}
