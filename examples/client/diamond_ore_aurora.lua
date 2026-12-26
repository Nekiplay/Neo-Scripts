-- Северное сияние внутри силуэта руды. Запускайте отдельно от других block_outline.
local selection = {
    blocks = { "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore" },
    radius = 96
}

local fragment = [[#version 330
uniform sampler2D InSampler;
layout(std140) uniform Globals {
    ivec3 CameraBlockPos;
    vec3 CameraOffset;
    vec2 ScreenSize;
    float GlintAlpha;
    float GameTime;
    int MenuBlurRadius;
    int UseRgss;
};
in vec2 texCoord;
out vec4 fragColor;

void main() {
    fragColor = vec4(0.0);
    if (texture(InSampler, texCoord).a < 0.5) return;
    vec2 px = 1.0 / vec2(textureSize(InSampler, 0));
    vec2 p = gl_FragCoord.xy / 36.0;
    // GameTime проходит от 0 до 1 за 24000 тиков. Один цикл длится 8 секунд.
    float t = 6.2831853 * fract(GameTime * 150.0);
    float wave = p.y + 0.52*sin(p.x*1.7 + t) + 0.16*sin(p.x*4.2 - t);
    float band = 0.5 + 0.5*cos(wave*4.0 - t);
    float shimmer = 0.5 + 0.5*sin(9.0*p.x + wave*2.0 + 2.0*t);
    vec3 color = mix(vec3(0.10,0.04,0.38), vec3(0.53,0.19,1.0), shimmer);
    color = mix(color, vec3(0.04,0.94,0.87), band);
    color += vec3(0.58,0.80,0.90)*pow(band, 14.0)*(0.4 + 0.6*shimmer);

    float inside = min(texture(InSampler, texCoord + vec2(px.x,0)).a,
                       texture(InSampler, texCoord - vec2(px.x,0)).a);
    inside = min(inside, min(texture(InSampler, texCoord + vec2(0,px.y)).a,
                             texture(InSampler, texCoord - vec2(0,px.y)).a));
    fragColor = mix(vec4(0.73,1.0,1.0,1.0), vec4(color,0.88), inside);
}
]]

selection.source = fragment
registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("block_outline", selection)
    if not ok then error(err) end
end)
