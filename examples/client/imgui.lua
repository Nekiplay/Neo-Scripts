local imgui = require("imgui")

registerImGuiRenderEvent(function()
    if imgui.begin("My Window") then
        imgui.text("Hello!")
    end
    imgui.endBegin()
end)