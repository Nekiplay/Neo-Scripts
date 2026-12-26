local shader = [[
#version 330

layout(std140) uniform Shader2D {
    vec4 rect;
    vec4 params;
    vec4 color;
    vec4 shape;
};

out vec4 fragColor;

float roundedBox(vec2 p, vec2 size, float radius) {
    vec2 q = abs(p) - size + radius;
    return min(max(q.x, q.y), 0.0)
         + length(max(q, 0.0)) - radius;
}

void main() {
    vec2 uv = (gl_FragCoord.xy - rect.xy) / rect.zw;
    vec2 halfSize = rect.zw * 0.5;
    vec2 pos = gl_FragCoord.xy - rect.xy - halfSize;

    float time = params.x;
    float dist = roundedBox(pos, halfSize, shape.x);

    vec3 gradient = 0.5 + 0.5 * cos(
        time + uv.xyx * 3.0 + vec3(0.0, 2.0, 4.0)
    );

    float alpha = 1.0 - smoothstep(-1.0, 1.0, dist);
    float glow = exp(-abs(dist) * 0.12);

    vec3 result = gradient * (0.6 + glow * 0.4);

    fragColor = vec4(result * color.rgb,
                     max(alpha * 0.9, glow * 0.5) * color.a);
}
]]

local time = 0

register2DRenderer(function(context)
    time = time + 0.02

    local width = 200
    local height = 80
    local x = (context.screenWidth - width) / 2
    local y = (context.screenHeight - height) / 2

    local success, err = context.renderShader(
        shader, x, y, width, height, {
            radius = 12,
            margin = 30,
            params = {time, 0, 0, 0},
            color = {1, 1, 1, 1},
            under = true
        }
    )

    if not success then
        print(err)
        return
    end

    local text = "Neo Scripts"
    local textWidth = context.getTextWidth(text)

    context.renderText(
        x + (width - textWidth) / 2,
        y + height / 2 - 4,
        text, 255, 255, 255, 255, true, 1
    )
end)