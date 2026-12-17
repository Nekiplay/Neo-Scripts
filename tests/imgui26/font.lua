local imgui = require("imgui")
local path = "/usr/share/fonts/TTF/OpenSans-Regular.ttf"
local small, large

registerImGuiInitEvent(function()
    small = imgui.createFontObject(path, false, true, 16)
    large = imgui.createFontObject(path, false, true, 24)
end)

registerImGuiRenderEvent(function()
    if imgui.begin("Neo-Scripts font check") then
        if small and large then
            imgui.pushFont(small)
            local before = imgui.getFontSize()
            imgui.text("Small: " .. before)
            imgui.pushFont(large)
            local during = imgui.getFontSize()
            imgui.text("Large: " .. during)
            imgui.popFont()
            local after = imgui.getFontSize()
            imgui.text("Restored: " .. after)
            imgui.popFont()
            imgui.text(during > before and before == after and "PASS" or "FAIL")
        else
            imgui.text("Font failed to load")
        end
    end
    imgui.endBegin()
end)
