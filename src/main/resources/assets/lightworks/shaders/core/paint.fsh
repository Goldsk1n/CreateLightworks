#version 150

// Leaves out what the block's texture leaves out (a flower's gaps, leaves, glass); a face painted whole has u below 0.
// A thin face lit both ways (a plant) has 2 added to u: its paint keeps only the constant part of the layers' polygon
// offset. The part that grows with the slant pulled the paint of a plant's farther plane in front of the nearer one
// where the two cross, so seen at a slant the far blades' pattern showed over the near blades.
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    float slope = max(abs(dFdx(gl_FragCoord.z)), abs(dFdy(gl_FragCoord.z)));
    vec2 uv = texCoord0;
    bool thin = uv.x >= 1.5;
    if (thin) {
        uv.x -= 2.0;
    }
    if (uv.x >= 0.0 && texture(Sampler0, uv).a < 0.1) {
        discard;
    }
    gl_FragDepth = thin ? gl_FragCoord.z + slope : gl_FragCoord.z;
    fragColor = vertexColor * ColorModulator;
}
