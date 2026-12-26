-- InSampler содержит маску моделей до обработки контура.
-- Розовый маркер выбирает алмазы. Остальные контуры сохраняют свой цвет.
local fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 pixel = 1.0 / vec2(textureSize(InSampler, 0));
    vec4 center = texture(InSampler, texCoord);
    vec4 edge = vec4(0.0);
    for (int y = -2; y <= 2; ++y) {
        for (int x = -2; x <= 2; ++x) {
            if (x*x + y*y > 4) continue;
            vec4 sampleColor = texture(InSampler, texCoord + vec2(x,y) * pixel);
            if (sampleColor.a <= 0.0) continue;
            bool diamond = distance(sampleColor.rgb, vec3(1,0,1)) < 0.01;
            if (diamond) edge = vec4(0.26, 0.85, 1.0, 1.0);
            else if (edge.a == 0.0) edge = sampleColor;
        }
    }
    fragColor = edge * (1.0 - center.a);
}
]]

local function mask(stack)
    if stack.identifier == "minecraft:diamond" and stack.count > 0 then
        return 0xFF00FF
    end
end

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("outline", {source = fragment, select = mask})
    if not ok then error(err) end
end)
