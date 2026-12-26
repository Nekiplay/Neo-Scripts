-- Скопируйте папку shaders из примера в каталог игры.
local sky = {
    layout = "repeat",
    textures = {
        Aurora = "shaders/aurora.gif",
        Stars = "shaders/stars.png"
    },
    source = [[#version 330
uniform sampler2D Aurora;
uniform sampler2D Stars;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec3 sky = texture(Aurora, texCoord).rgb;
    vec4 stars = texture(Stars, texCoord);
    fragColor = vec4(mix(sky, stars.rgb, stars.a), 1.0);
}
]]
}

registerWorldRenderer(function(ctx)
    assert(ctx.renderShader("sky", sky))
end)
