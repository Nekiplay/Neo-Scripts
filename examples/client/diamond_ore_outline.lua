-- Оба вида руды образуют одну маску, даже за стенами.
local selection = {
    blocks = { "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore" },
    radius = 24
}

-- true включает отбор по виду руды и высоте, false показывает всю руду.
local filterByHeight = false

local function shouldDraw(state, pos)
    if not filterByHeight then return true end
    if state.identifier == "minecraft:deepslate_diamond_ore" then
        return pos.y <= -32
    end
    return state.identifier == "minecraft:diamond_ore" and pos.y <= 12
end

local fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 pixel = 1.0 / vec2(textureSize(InSampler, 0));
    float center = texture(InSampler, texCoord).a;
    float nearby = 0.0;
    for (int y = -2; y <= 2; ++y) {
        for (int x = -2; x <= 2; ++x) {
            if (x*x + y*y > 4) continue;
            nearby = max(nearby, texture(InSampler, texCoord + vec2(x,y) * pixel).a);
        }
    }
    fragColor = vec4(0.25, 0.85, 1.0, nearby * (1.0 - center));
}
]]

selection.source = fragment
selection.condition = shouldDraw
registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("block_outline", selection)
    if not ok then error(err) end
end)
