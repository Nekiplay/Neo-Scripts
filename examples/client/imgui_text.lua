local imgui = require("imgui")
local text = require("orbit_text")

-- Put orbit_text.lua beside this client script and load imgui_text.lua.
-- Look for a shimmering title near the top and two different effects in the window.
local stripe = [[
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
void main() {
    vec2 p = texCoord * vec2(textureSize(InSampler, 0)) - rect.xy;
    float wave = 0.5 + 0.5 * cos(p.x * 0.12 + p.y * 0.22 - params.x * 3.0);
    vec3 rgb = mix(color.rgb, vec3(0.74, 1.0, 0.35), wave);
    fragColor = vec4(rgb, color.a * texture(InSampler, texCoord).a);
}
]]

registerImGuiRenderEvent(function()
    local time = imgui.getTime()
    local width = imgui.getDisplaySize()
    local title = "S T A R L I G H T"
    local w = imgui.calcTextSize(title, false, -1, 26)
    local ok, err = imgui.dl.renderText((width - w) / 2, 32, title,
        239, 251, 255, 255, text.aurora(time), 26)

    if imgui.begin("Prism") then
        imgui.text("Reflection", text.glint(time))
        imgui.textColored(0.2, 0.87, 1, 1, "Interference", {source = stripe, params = {time}})
        if not ok and err then imgui.textWrapped(err) end
    end
    imgui.endBegin()
end)
