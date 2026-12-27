local chars = {}
local focused = false
local submitted = ""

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

-- Store one committed Unicode character per entry so Backspace never splits UTF-8.
registerCharTypedEvent(function(text)
    if not focused then return end
    chars[#chars + 1] = text
    return false
end)

registerKeyEvent(function(key, action)
    if not focused or action == "Release" then return end
    if key == 257 or key == 335 then -- Enter / keypad Enter
        submitted = table.concat(chars)
        focused = false
        print("Input:", submitted)
    elseif key == 259 then -- Backspace
        if #chars > 0 then chars[#chars] = nil end
    elseif key == 256 then -- Escape
        focused = false
    elseif key < 32 or key > 96 then
        return
    end
    -- Suppress game shortcuts. Text arrives separately via registerCharTypedEvent.
    return false
end)

register2DRenderer(function(ctx)
    local border = focused and 90 or 115
    ctx.renderRect(box.x - 1, box.y - 1, box.width + 2, box.height + 2,
        border, border + 65, 255, 255)
    ctx.renderRect(box.x, box.y, box.width, box.height, 18, 22, 30, 240)

    local shown = table.concat(chars)
    if focused then shown = shown .. "_" end
    ctx.renderText(box.x + 7, box.y + 7, shown, 240, 245, 255, 255, true)

    if submitted ~= "" then
        ctx.renderText(box.x, box.y + box.height + 7,
            "Submitted: " .. submitted, 190, 220, 255, 255, true)
    end
end)
