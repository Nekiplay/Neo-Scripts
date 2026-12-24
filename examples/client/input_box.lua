local player = require("player")

local value = ""
local focused = false
local submitted = ""
local shiftDown = false
local box = { x = 20, y = 20, width = 220, height = 24 }

local function hit(x, y)
    return x >= box.x and x < box.x + box.width
        and y >= box.y and y < box.y + box.height
end

registerMouseButtonEvent(function(button, action, mouseX, mouseY)
    if button ~= 0 or action ~= "Press" then return end
    local inside = hit(mouseX, mouseY)
    focused = inside
    if inside then return false end
end)

registerKeyEvent(function(key, action)
    if key == 340 or key == 344 then
        shiftDown = action ~= "Release"
        return
    end
    if not focused or action ~= "Press" then return end

    if key == 257 or key == 335 then -- Enter / keypad Enter
        submitted = value
        focused = false
        print("Input:", submitted)
        return false
    elseif key == 259 then -- Backspace
        value = value:sub(1, math.max(0, #value - 1))
        return false
    elseif key == 256 then -- Escape
        focused = false
        return false
    elseif key == 32 then
        value = value .. " "
        return false
    elseif key >= 65 and key <= 90 then
        local char = string.char(key)
        value = value .. (shiftDown and char or char:lower())
        return false
    elseif key >= 48 and key <= 57 then
        value = value .. string.char(key)
        return false
    end
end)

register2DRenderer(function(ctx)
    local border = focused and 90 or 115
    ctx.renderRect(box.x - 1, box.y - 1, box.width + 2, box.height + 2,
        border, border + 65, 255, 255)
    ctx.renderRect(box.x, box.y, box.width, box.height, 18, 22, 30, 240)

    local shown = value
    if focused then shown = shown .. "_" end
    ctx.renderText(box.x + 7, box.y + 7, shown, 240, 245, 255, 255, true)

    if submitted ~= "" then
        ctx.renderText(box.x, box.y + box.height + 7,
            "Submitted: " .. submitted, 190, 220, 255, 255, true)
    end
end)
