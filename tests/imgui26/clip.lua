local imgui = require("imgui")
local dl = imgui.dl

registerImGuiRenderEvent(function()
    dl.pushClipRect(0, 0, 1920, 1080, false)
    dl.renderText(24, 60, "1920 x 1080 clip", 100, 255, 170)
    dl.popClipRect()

    dl.pushClipRect(-200, -100, 4096, 4096, false)
    dl.renderText(24, 84, "Negative origin", 100, 255, 170)
    dl.popClipRect()

    dl.pushClipRect(-150, -150, -10, -10, false)
    dl.renderFilledRect(24, 108, 200, 125, 255, 0, 0, 255, 0)
    dl.popClipRect()

    dl.renderText(24, 132, "Clipping restored", 100, 255, 170)
    dl.pushClipRect(24, 160, 64, 170, false)
    dl.renderFilledRect(0, 0, 300, 240, 100, 255, 170, 255, 0)
    dl.popClipRect()
end)
