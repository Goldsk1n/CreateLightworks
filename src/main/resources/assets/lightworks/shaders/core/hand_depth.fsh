#version 150

// The shader pack's final depth; where it holds the first-person hand, that depth is written, elsewhere nothing
uniform sampler2D Sampler0;
// Packs draw the hand into depths below this, and the world, past a tenth of a block from the eye, above it
uniform float HandLimit;

in vec2 texCoord;

void main() {
    float depth = texture(Sampler0, texCoord).r;
    if (depth >= HandLimit) {
        discard;
    }
    gl_FragDepth = depth;
}
