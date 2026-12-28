-- Copy only render_player_armor.lua to config/neoscripts/scripts/. No JSON file is needed.
-- Load this client script in a world. Look east (+X) from your starting point.
-- The outlined diamond suit appears in the HUD and three blocks away in the world.
local player = require("player")
local anchor
local model = "minecraft:player_armor" -- Or "minecraft:player_slim_armor".
-- These IDs use the active resource packs. You can also pass a PNG file path.
local textures = {
    armor = "minecraft:entity/equipment/humanoid/diamond",
    leggings = "minecraft:textures/entity/equipment/humanoid_leggings/diamond.png"
}
local outline = {
    color = {0.1, 0.9, 1.0, 1.0},
    params = {2, 0, 0, 0}, -- Outline width in framebuffer pixels.
    margin = 4,
    source = [[
#version 330
uniform sampler2D InSampler;
layout(std140) uniform Shader2D {
    vec4 rect;
    vec4 params;
    vec4 color;
    vec4 shape;
};
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 stepUV = params.x / vec2(textureSize(InSampler, 0));
    float center = texture(InSampler, texCoord).a;
    float outer = center;
    for (int y = -1; y <= 1; ++y) {
        for (int x = -1; x <= 1; ++x) {
            vec2 uv = texCoord + vec2(x, y) * stepUV;
            outer = max(outer, texture(InSampler, uv).a);
        }
    }
    fragColor = vec4(color.rgb, color.a * (outer - center));
}
]]
}

register2DRenderer(function(ctx)
    -- The final argument applies the outline shader to the entire HUD model.
    ctx.renderModel(44, 62, model, textures, 52, -30, 12, 0, outline)
end)

registerWorldRenderer(function(ctx)
    anchor = anchor or player.getPos()
    if not anchor then return end
    ctx.renderModel(anchor.x + 3, anchor.y + 1, anchor.z, model, textures, 1, 75, 0, 0, false, outline)
end)
