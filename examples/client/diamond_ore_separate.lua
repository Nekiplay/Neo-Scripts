-- Одна голубая рамка на каждый блок. Запускайте только один пример block_outline.
local selection = {
    blocks = { "minecraft:diamond_ore", "minecraft:deepslate_diamond_ore" },
    radius = 96,
    separate = true
}

local fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 center = texture(InSampler, texCoord);
    fragColor = vec4(0.0);
    if (center.a < 0.5) return;

    // У каждого блока своя RGB-метка. Рисуем границу с внутренней стороны.
    vec2 px = 1.0 / vec2(textureSize(InSampler, 0));
    for (int y = -1; y <= 1; ++y) {
        for (int x = -1; x <= 1; ++x) {
            if (abs(x) + abs(y) != 1) continue;
            vec4 other = texture(InSampler, texCoord + vec2(x,y) * px);
            if (any(notEqual(center, other))) {
                fragColor = vec4(0.20, 0.90, 1.0, 1.0);
                return;
            }
        }
    }
}
]]

selection.source = fragment
registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("block_outline", selection)
    if not ok then error(err) end
end)
