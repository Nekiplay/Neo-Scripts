-- Переключите режим на "vertex", "geometry" или "tessellation".
local mode = "geometry"
local selection = {
    blocks = {"minecraft:diamond_ore", "minecraft:deepslate_diamond_ore"},
    radius = 64
}

local stages = {
    vert = [[#version 410
layout(location=0) out vec2 texCoord;
void main() {
    texCoord = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
    gl_Position = vec4(texCoord * 2.0 - 1.0, 0.0, 1.0);
}
]],
    frag = [[#version 410
uniform sampler2D InSampler;
layout(location=0) in vec2 texCoord;
out vec4 fragColor;
void main() {
    float mask = texture(InSampler, texCoord).a;
    float stripe = 0.5 + 0.5 * cos(0.32 * (gl_FragCoord.x + gl_FragCoord.y));
    vec3 cyan = mix(vec3(0.10,0.28,0.85), vec3(0.32,1.0,0.95), stripe);
    fragColor = vec4(cyan, 0.85 * mask);
}
]]
}

if mode == "geometry" then
    stages.geom = [[#version 410
layout(triangles) in;
layout(triangle_strip, max_vertices=3) out;
layout(location=0) out vec2 texCoord;
void main() {
    for (int i = 0; i < 3; i++) {
        gl_Position = gl_in[i].gl_Position;
        texCoord = gl_Position.xy * 0.5 + 0.5;
        EmitVertex();
    }
    EndPrimitive();
}
]]
elseif mode == "tessellation" then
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
    gl_Position = gl_in[0].gl_Position * gl_TessCoord.x
                + gl_in[1].gl_Position * gl_TessCoord.y
                + gl_in[2].gl_Position * gl_TessCoord.z;
    texCoord = gl_Position.xy * 0.5 + 0.5;
}
]]
end

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("block", stages, selection)
    if not ok then error(err) end
end)
