-- Красная обводка общего силуэта рук и предметов. Внутреннего шва нет.
local fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 pixel = 1.0 / vec2(textureSize(InSampler, 0));
    const vec3 red = vec3(1.0, 0.06, 0.06);
    const float radius = 2.5;
    // В маске рука и предмет уже объединены. Сравниваем только прозрачность.
    float inside = texture(InSampler, texCoord).a;
    if (inside > 0.5) {
        fragColor = vec4(0.0);
        return;
    }
    float edge = 0.0;
    for (int y = -3; y <= 3; ++y) {
        for (int x = -3; x <= 3; ++x) {
            vec2 delta = vec2(x, y);
            float weight = clamp(radius + 0.5 - length(delta), 0.0, 1.0);
            if (weight <= edge) continue;
            float alpha = texture(InSampler, texCoord + delta * pixel).a;
            edge = max(edge, weight * alpha);
        }
    }
    fragColor = vec4(red, edge);
}
]]

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("hand_item_outline", {source = fragment})
    if not ok then error(err) end
end)
