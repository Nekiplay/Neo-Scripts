-- Каменные стены скрывают подсветку, полупрозрачное стекло её пропускает.
-- Поменяйте режим на "always", чтобы видеть контуры и за стенами.
local mode = "visible"
local function depth()
    return mode
end

local fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 stepUV = 1.0 / vec2(textureSize(InSampler, 0));
    vec4 center = texture(InSampler, texCoord);
    vec4 edge = vec4(0.0);
    for (int y = -1; y <= 1; ++y) {
        for (int x = -1; x <= 1; ++x) {
            vec4 nearby = texture(InSampler, texCoord + vec2(x, y) * stepUV);
            if (nearby.a > edge.a) edge = nearby;
        }
    }
    fragColor = center.a > 0.0 ? vec4(0.0) : edge;
}
]]

-- У мобов и выпавших предметов общая маска, у блоков отдельная.
local mobs = {
    source = fragment, depth = depth,
    select = function(mob) return 0xFF9955 end
}
local drops = {
    source = fragment, depth = depth,
    select = function(stack) return 0x55DDFF end
}
local blocks = {
    source = fragment, depth = depth,
    blocks = {"minecraft:diamond_ore", "minecraft:deepslate_diamond_ore"},
    radius = 16
}

registerWorldRenderer(function(ctx)
    assert(ctx.renderShader("mob_outline", mobs))
    assert(ctx.renderShader("outline", drops))
    assert(ctx.renderShader("block_outline", blocks))
end)
