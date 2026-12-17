-- Only run with the validation build. Older versions can abort on bad native calls.
local imgui = require("imgui")
local passed, failures = 0, {}
local function expectError(label, fn, reason)
    local ok, err = pcall(fn)
    if not ok and tostring(err):find(reason, 1, true) then
        passed = passed + 1
    else
        failures[#failures + 1] = label .. " - " .. (ok and "accepted" or tostring(err))
    end
end

expectError("outside render", function() imgui.text("outside") end, "registerImGuiRenderEvent")
registerImGuiInitEvent(function()
    expectError("missing font", function()
        imgui.createFontObject("config/neoscripts/scripts/fonts/__missing_validation__.ttf", false, true, 16)
    end, "Cannot read file")
    expectError("font size", function()
        imgui.createFontObject("unused.ttf", false, true, -1)
    end, "Font size")
end)

local checked = false
registerImGuiRenderEvent(function()
    if not checked then
        checked = true
        expectError("frame", imgui.newFrame, "controls the frame")
        expectError("font stack", imgui.popFont, "unmatched")
        expectError("window stack", imgui.endBegin, "unmatched")
        expectError("clip stack", imgui.dl.popClipRect, "unmatched")
        expectError("columns", function() imgui.beginTable("bad", 0) end, "column count")
        expectError("style", function() imgui.pushStyleVar(-1, 1) end, "style index")
        expectError("format", function() imgui.sliderInt("bad", 1, 0, 5, "%s") end, "numeric format")
    end
    if imgui.begin("Neo-Scripts validation") then
        imgui.text((passed == 10 and "PASS" or "FAIL") .. "  " .. passed .. "/10")
        for _, failure in ipairs(failures) do imgui.text(failure) end
    end
    imgui.endBegin()
end)
