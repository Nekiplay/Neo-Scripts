-- Вместо строки fragment можно передать путь к файлу .fsh с тем же кодом.
local fragment = [[#version 330
uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    vec4 scene = texture(InSampler, texCoord);
    float depth = texture(DepthSampler, texCoord).r;
    // Обратная глубина Minecraft. Приближённое расстояние вдоль оси камеры.
    float z = 0.05 / max(depth, 0.000001);
    float opticalDepth = max(z - 8.0, 0.0) * 0.045;
    float density = 1.0 - exp(-opticalDepth * opticalDepth);
    vec3 mist = mix(vec3(0.58, 0.76, 0.90), vec3(0.84, 0.92, 1.0), texCoord.y);
    fragColor = vec4(mix(scene.rgb, mist, density * 0.9), scene.a);
}
]]

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("world", {source = fragment})
    if not ok then error(err) end
end)
