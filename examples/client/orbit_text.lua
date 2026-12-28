local OrbitText = {}

local header = [[
#version 330
uniform sampler2D InSampler;
layout(std140) uniform Shader2D {
    vec4 rect;
    vec4 params;
    vec4 color;
    vec4 shape;
};
in vec2 texCoord;
out vec4 fragColor;

float glyph(vec2 p) {
    if (any(lessThan(p, rect.xy)) || any(greaterThanEqual(p, rect.xy + rect.zw)))
        return 0.0;
    return texelFetch(InSampler, ivec2(p), 0).a;
}

void main() {
    vec2 p = texCoord * vec2(textureSize(InSampler, 0));
    vec2 uv = (p - rect.xy) / max(rect.zw, vec2(1.0));
    float ink = glyph(p);
    vec3 accent = params.rgb;
    float time = params.w;
]]

local finish = [[
    float halo = 0.0;
    if (ink < 1.0) {
        const float k[5] = float[5](1.0, 4.0, 6.0, 4.0, 1.0);
        for (int y = -2; y <= 2; ++y)
            for (int x = -2; x <= 2; ++x)
                halo += glyph(p + vec2(x, y)) * k[x + 2] * k[y + 2];
        halo *= glow * (1.0 - ink) / 256.0;
    }
    float coverage = ink + halo;
    vec3 rgb = (face * ink + accent * halo) / max(coverage, 0.0001);
    fragColor = vec4(rgb, color.a * coverage);
}
]]

local aurora = header .. [[
    float fold = 0.5 + 0.5 * sin(7.5 * uv.x + 2.4 * uv.y - 1.7 * time
                               + 0.8 * sin(4.0 * uv.x + time));
    vec3 face = mix(color.rgb, accent, 0.1 + 0.64 * fold);
    face = mix(face, vec3(1.0), 0.44 * smoothstep(0.35, 0.85, uv.y));
    float glow = 0.52 + 0.44 * fold;
]] .. finish

local glint = header .. [[
    float sweep = 2.1 * fract(time * 0.35) - 0.55;
    float d = uv.x + 0.16 * (0.5 - uv.y) - sweep;
    float beam = exp(-85.0 * d * d);
    vec3 face = mix(color.rgb, accent, 0.12 + 0.55 * beam);
    face = mix(face, vec3(1.0), 0.98 * exp(-680.0 * d * d));
    float glow = 0.19 + 0.8 * beam;
]] .. finish

local function request(source, time, accent)
    accent = accent or {68, 212, 255}
    return {
        source = source,
        params = {accent[1] / 255, accent[2] / 255, accent[3] / 255, time},
        margin = 3
    }
end

--- Ripple the accent across the letters with a soft colored halo.
--- @param time number Animation time in seconds. Pass zero to freeze.
--- @param accent? number[] Red, green and blue in 0..255. Defaults to sky cyan.
--- @return ImGuiTextShaderRequest shader Use on any ImGui text call that accepts a shader.
function OrbitText.aurora(time, accent)
    return request(aurora, time, accent)
end

--- Sweep a narrow diagonal highlight across the letters.
--- @param time number Animation time in seconds. Pass zero to freeze.
--- @param accent? number[] Red, green and blue in 0..255. Defaults to sky cyan.
--- @return ImGuiTextShaderRequest shader Use on any ImGui text call that accepts a shader.
function OrbitText.glint(time, accent)
    return request(glint, time, accent)
end

return OrbitText
