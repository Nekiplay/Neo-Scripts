-- Звёзды на алмазной броне. Для просмотра собственной брони нажмите F5.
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

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

void main() {
    vec4 base = texture(InSampler, texCoord);
    vec2 grid = texCoord * vec2(26.0, 13.0);
    vec2 id = floor(grid);
    float seed = hash(id);
    vec2 offset = vec2(hash(id + 17.0), hash(id + 43.0)) - 0.5;
    vec2 p = abs(fract(grid) - 0.5 - offset * 0.25);
    float glow = 0.5 + 0.5 * sin(GameTime * 3769.9112 + seed * 6.2831853);
    float radius = mix(0.13, 0.37, glow);
    float d = p.x + p.y + 12.0 * p.x * p.y;
    float rays = 1.0 - smoothstep(radius * 0.5, radius, d);
    float halo = exp(-40.0 * dot(p, p));
    vec3 light = mix(vec3(0.35, 0.75, 1.0), vec3(1.0), rays);
    float strength = step(0.30, seed) * (rays + halo * 0.45) * (0.5 + 0.5 * glow);
    fragColor = vec4(mix(base.rgb, light, min(strength, 1.0)), base.a);
}
]]

local function diamondArmor(stack, owner)
    return stack.identifier == "minecraft:diamond_chestplate"
        or stack.identifier == "minecraft:diamond_leggings"
        or stack.identifier == "minecraft:diamond_helmet"
        or stack.identifier == "minecraft:diamond_boots"
end

local stages = {frag = fragment}
registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("player_armor", {source = stages, condition = diamondArmor})
    if not ok then error(err) end
    -- Для конской брони и седла можно включить эти строки.
    -- assert(ctx.renderShader("horse_armor", {source = stages}))
    -- assert(ctx.renderShader("saddle", {source = stages}))
end)
