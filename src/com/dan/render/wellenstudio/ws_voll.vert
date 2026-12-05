#version 460
// ws_voll.vert – render.wellenstudio (wie render.frame, Module einer Schicht kennen einander nicht): ein Dreieck über das
// ganze Bild, ohne Scheitel-Eingänge.
void main() {
    vec2 p = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
