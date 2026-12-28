local player = require("player")

-- Load this client script and put a diamond in the first hotbar slot.
-- Check the hotbar and offhand, then look east (+X) and turn the camera.
-- Open the inventory and check the HUD hotbar. Pick up a diamond and drag
-- it over another slot. Its outline should follow the cursor.
-- Diamonds get a cyan outline. Swap in another item to see the plain HUD icon.

local outline = {
    condition = function(stack, slot)
        -- Slot is 0..8 on the hotbar, 40 for offhand, -1 on the cursor, a menu index in containers, or nil for manual draws.
        return stack.identifier == "minecraft:diamond"
    end,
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
    ctx.renderInventoryShader(outline)
    local stack = player.inventory.getStack(0)
    if stack then
        -- Draw the first hotbar item at double size in the top left.
        ctx.renderItemStack(12, 12, stack, 2, nil, false, outline)
    end
end)

registerWorldRenderer(function(ctx)
    local pos = player.getPos()
    if not pos then return end
    -- Leave yaw, pitch and roll unset to keep the default orientation.
    ctx.renderItemStack(pos.x + 3, pos.y + 1.5, pos.z, "minecraft:diamond",
        1, 45, 0.08, nil, nil, nil, outline)
end)
