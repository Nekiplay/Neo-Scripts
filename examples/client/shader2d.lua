local shader = [[
#version 330

layout(std140) uniform Shader2D {
    vec4 rect;
    vec4 params;
    vec4 color;
    vec4 shape;
};

out vec4 fragColor;

vec2 bezier(vec2 a, vec2 b, vec2 c, vec2 d, float t) {
    float u = 1.0 - t;
    return u*u*u*a
         + 3.0*u*u*t*b
         + 3.0*u*t*t*c
         + t*t*t*d;
}

vec3 gradient(float t, float time) {
    return 0.5 + 0.5 * cos(
        6.28318 * (t + vec3(0.0, 0.33, 0.67))
        + time
    );
}

void main() {
    vec2 uv = (gl_FragCoord.xy - rect.xy) / rect.zw;
    uv.y = 1.0 - uv.y;

    float aspect = rect.z / rect.w;
    vec2 scale = vec2(aspect, 1.0);
    vec2 p = uv * scale;

    float time = params.x;
    float thickness = params.y;
    float glowSize = params.z;

    // Контрольные точки кривой Безье
    vec2 a = vec2(0.05, 0.75) * scale;
    vec2 b = vec2(0.30, 0.00) * scale;
    vec2 c = vec2(0.70, 1.00) * scale;
    vec2 d = vec2(0.95, 0.25) * scale;

    float minDist = 100.0;
    float curveT = 0.0;

    vec2 prev = a;

    const int STEPS = 48;

    for (int i = 1; i <= STEPS; i++) {
        float t = float(i) / float(STEPS);

        vec2 current = bezier(a, b, c, d, t);

        vec2 pa = p - prev;
        vec2 ba = current - prev;

        float h = clamp(
            dot(pa, ba) / max(dot(ba, ba), 0.000001),
            0.0, 1.0
        );

        float dist = length(pa - ba * h);

        if (dist < minDist) {
            minDist = dist;
            curveT = (float(i - 1) + h) / float(STEPS);
        }

        prev = current;
    }

    // Градиент вдоль линии
    vec3 col = gradient(curveT, time);

    // Сглаживание
    float aa = 1.5 / rect.w;

    float line = 1.0 - smoothstep(
        thickness - aa,
        thickness + aa,
        minDist
    );

    // Неоновое свечение
    float glow = exp(-minDist / max(glowSize, 0.0001));

    // Яркая сердцевина
    float core = 1.0 - smoothstep(
        0.0, thickness, minDist
    );

    vec3 result = mix(col, vec3(1.0), core * 0.45);
    result += col * glow * 0.35;

    float alpha = max(line, glow * 0.65);

    fragColor = vec4(result * color.rgb, alpha * color.a);
}
]]

local time = 0

register2DRenderer(function(context)
    time = time + 0.025

    local width = 300
    local height = 150

    local x = (context.screenWidth - width) / 2
    local y = (context.screenHeight - height) / 2

    context.renderShader(shader, x, y, width, height, {
        margin = 20,
        params = {
            time,   -- Анимация градиента
            0.012,  -- Толщина линии
            0.035,  -- Размер свечения
            0
        },
        color = {1, 1, 1, 1}
    })
end)