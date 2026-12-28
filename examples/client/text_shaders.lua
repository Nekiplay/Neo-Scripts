local player = require("player")

-- Load this client script in a world. Look east (+X) for the floating label.
-- Both "Neo" labels have cyan outlines. "Plain" demonstrates a skipped shader.
local outline = {
    condition = function(text)
        return text:sub(1, 3) == "Neo"
    end,
    color = {0.15, 0.9, 1, 1},
    params = {2, 0, 0, 0}, -- Outline radius in framebuffer pixels.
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
    vec2 pixel = 1.0 / vec2(textureSize(InSampler, 0));
    float center = texture(InSampler, texCoord).a;
    float outer = center;
    int radius = clamp(int(params.x), 1, 4);
    for (int y = -radius; y <= radius; ++y) {
        for (int x = -radius; x <= radius; ++x) {
            outer = max(outer, texture(InSampler, texCoord + vec2(x, y) * pixel).a);
        }
    }
    fragColor = vec4(color.rgb, color.a * (outer - center));
}
]]
}

register2DRenderer(function(ctx)
    ctx.renderText(12, 12, "Neo HUD", 255, 255, 255, 255, false, 2, outline)
    ctx.renderText(12, 36, "Plain", 255, 255, 255, 255, false, 2, outline)
end)

registerWorldRenderer(function(ctx)
    local pos = player.getPos()
    if not pos then return end
    -- Omit all three angles with nil to keep the label facing the camera.
    ctx.renderText(pos.x + 3, pos.y + 1.5, pos.z, "Neo World", 2,
        255, 255, 255, false, nil, nil, nil, outline)
end)
