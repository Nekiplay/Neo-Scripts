-- Выберите режим. При смене режима перезапустите Lua-скрипт.
-- Каждый режим меняет видимый результат на маске выбранной руды.
local mode = "geometry" -- "vertex", "geometry" или "tessellation"

local selection = {
    blocks = {"minecraft:diamond_ore", "minecraft:deepslate_diamond_ore"},
    radius = 64
}

local vertexShader = [[#version 410
layout(location=0) out vec2 texCoord;
void main() {
    vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    texCoord = p;
    // Сдвигаем треугольник. Узор заметно смещается относительно экрана.
    p = p * 0.88 + 0.06;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
]]

local fragmentShader = [[#version 410
uniform sampler2D InSampler;
layout(location=0) in vec2 texCoord;
out vec4 fragColor;
void main() {
    float mask = texture(InSampler, texCoord).a;
    float stripe = 0.5 + 0.5 * cos(0.32 * (gl_FragCoord.x + gl_FragCoord.y));
    vec3 cyan = mix(vec3(0.10,0.28,0.85), vec3(0.32,1.0,0.95), stripe);
    fragColor = vec4(cyan, 0.88 * mask);
}
]]

local stages = {
    vert = vertexShader,
    frag = fragmentShader
}

if mode == "geometry" then
    stages.vert = [[#version 410
layout(location=0) out vec2 texCoord;
void main() {
    vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    texCoord = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
]]
    stages.geom = [[#version 410
layout(triangles) in;
layout(triangle_strip, max_vertices=3) out;
layout(location=0) out vec2 texCoord;
void main() {
    // Geometry-stage режим выводит двойной веер.
    for (int i = 0; i < 3; i++) {
        vec4 p = gl_in[i].gl_Position;
        gl_Position = p * 0.42;
        texCoord = gl_in[i].gl_Position.xy * 0.5 + 0.5;
        EmitVertex();
    }
    EndPrimitive();
    for (int i = 0; i < 3; i++) {
        vec4 p = gl_in[i].gl_Position;
        gl_Position = p * 0.42 + vec4(0.55, -0.45, 0.0, 0.0);
        texCoord = gl_in[i].gl_Position.xy * 0.5 + 0.5;
        EmitVertex();
    }
    EndPrimitive();
}
]]
elseif mode == "tessellation" then
    stages.vert = [[#version 410
void main() {
    vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
]]
    stages.tesc = [[#version 410
layout(vertices=3) out;
void main() {
    gl_out[gl_InvocationID].gl_Position = gl_in[gl_InvocationID].gl_Position;
    if (gl_InvocationID == 0) {
        gl_TessLevelInner[0] = 8.0;
        gl_TessLevelOuter[0] = 8.0;
        gl_TessLevelOuter[1] = 8.0;
        gl_TessLevelOuter[2] = 8.0;
    }
}
]]
    stages.tese = [[#version 410
layout(triangles, equal_spacing, ccw) in;
layout(location=0) out vec2 texCoord;
void main() {
    vec3 bary = gl_TessCoord;
    vec4 p = gl_in[0].gl_Position * bary.x
           + gl_in[1].gl_Position * bary.y
           + gl_in[2].gl_Position * bary.z;
    // Wave vertex heights and ripple the triangle boundaries.
    p.xy += 0.055 * sin(vec2(12.0 * p.y, 12.0 * p.x) + 1.5 * p.xy);
    texCoord = p.xy * 0.5 + 0.5;
    gl_Position = p;
}
]]
end

if mode ~= "vertex" and mode ~= "geometry" and mode ~= "tessellation" then
    error("Unknown mode: " .. tostring(mode))
end

selection.source = stages
registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("block", selection)
    if not ok then error(err) end
end)
