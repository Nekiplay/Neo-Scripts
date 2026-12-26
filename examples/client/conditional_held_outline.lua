-- Контур только у алмаза в основной руке.
local fragment = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec2 pixel = 1.0 / vec2(textureSize(InSampler, 0));
    float center = texture(InSampler, texCoord).a;
    float nearby = 0.0;
    for (int y = -3; y <= 3; ++y) {
        for (int x = -3; x <= 3; ++x) {
            nearby = max(nearby, texture(InSampler, texCoord + vec2(x, y) * pixel).a);
        }
    }
    fragColor = vec4(0.25, 0.85, 1.0, nearby * (1.0 - center));
}
]]

local function color(stack, hand)
    return 0x40D9FF
end

local function isDiamondInMainHand(stack, hand)
    return stack.identifier == "minecraft:diamond" and hand == "main"
end

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("held_outline", {source = fragment, select = color, condition = isDiamondInMainHand})
    if not ok then error(err) end
end)
