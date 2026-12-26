-- Ночное небо с процедурными звёздами на шести гранях куба.
local fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec2 p = texCoord * vec2(160.0, 120.0);
    vec2 id = floor(p);
    float seed = fract(sin(dot(id, vec2(27.1, 91.7))) * 43758.5453);
    float star = step(0.91, seed) * (1.0 - smoothstep(0.03, 0.29, length(fract(p) - 0.5)));
    vec3 clouds = texture(InSampler, texCoord).rgb;
    vec3 night = vec3(0.018, 0.025, 0.10) + clouds * vec3(0.25, 0.13, 0.55);
    fragColor = vec4(night + star * vec3(0.7, 0.88, 1.0), 1.0);
}
]]
registerWorldRenderer(function(ctx)
    assert(ctx.renderShader("sky", {source = fragment, layout = "cross"}))
end)
