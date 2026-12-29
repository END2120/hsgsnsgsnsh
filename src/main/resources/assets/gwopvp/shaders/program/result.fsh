#version 150

// Background of the result screen: gaussian blur; the last pass also greys the picture out, keeps the top light,
// lets the bottom fall into a dark teal, and lays a fine pixel grid over it.

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform vec2 BlurDir;
uniform float Sigma;     // blur radius as a fraction of the screen height
uniform float Strength;  // 0 = untouched colours, 1 = full look
uniform float Grade;     // 1 in the last pass

in vec2 texCoord;

out vec4 fragColor;

void main() {
    float s = Sigma * InSize.y;
    vec3 c;
    if (s < 0.3) {
        c = texture(DiffuseSampler, texCoord).rgb;
    } else {
        vec2 px = BlurDir / InSize;
        float stride = max(1.0, s * 2.6 / 10.0);
        vec3 sum = vec3(0.0);
        float total = 0.0;
        for (int i = -10; i <= 10; i++) {
            float o = float(i) * stride;
            float w = exp(-0.5 * o * o / (s * s));
            sum += texture(DiffuseSampler, texCoord + px * o).rgb * w;
            total += w;
        }
        c = sum / total;
    }
    if (Grade > 0.5) {
        float y = 1.0 - texCoord.y; // 0 = top of the screen
        float luma = dot(c, vec3(0.299, 0.587, 0.114));
        vec3 g = mix(vec3(luma), c, 0.30);
        float dark = smoothstep(0.02, 0.80, y);
        g *= mix(1.02, 0.52, dark);
        g += vec3(0.070) * (1.0 - smoothstep(0.0, 0.45, y));
        g += vec3(0.004, 0.018, 0.026) * dark;
        vec2 e = abs(texCoord - 0.5) * 2.0;
        g *= 1.0 - 0.30 * smoothstep(0.75, 1.35, length(e)) * dark;
        // grid of about 360 cells per screen height
        float pitch = max(2.0, floor(InSize.y / 360.0 + 0.5));
        vec2 cell = mod(floor(gl_FragCoord.xy), pitch);
        float line = (cell.x < 1.0 || cell.y < 1.0) ? 1.0 : 0.0;
        g *= 1.0 - line * (pitch > 2.5 ? 0.17 : 0.09);
        c = mix(c, g, Strength);
    }
    fragColor = vec4(c, 1.0);
}
