#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 scene = texture(InSampler, texCoord);
    float brightness = dot(scene.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 tint = mix(vec3(0.045, 0.025, 0.15), vec3(0.40, 1.0, 0.92), sqrt(brightness));
    float vignette = smoothstep(0.20, 0.71, length(texCoord - 0.5));
    fragColor = vec4(mix(scene.rgb, tint, 0.74) * (1.0 - 0.4 * vignette), scene.a);
}
