local player = require("player")
local expanded = false

local function buttons(gui)
    if gui.screen == "PauseScreen" then
        gui.button {
            x = gui.width - 92, y = 8, width = 84,
            text = expanded and "Quick menu +" or "Quick menu -",
            tooltip = "Toggle extra inventory buttons",
            onClick = function(key)
                if key == 0 then expanded = not expanded end
            end
        }
        return
    end

    if gui.screen ~= "InventoryScreen" and gui.screen ~= "ContainerScreen" then return end
    local x, y = gui.left + gui.imageWidth + 4, gui.top
    if x + 64 > gui.width then
        x, y = gui.left, gui.top - 22
    end
    if y < 0 then return end

    gui.button {
        x = x, y = y, width = 64, height = 18,
        text = expanded and "Menu -" or "Menu +",
        background = 0xEE15263B, hoverBackground = 0xFF254361,
        border = 0xFF6ACBFF, textColor = 0xFFFFFFFF,
        tooltip = "Left: toggle | Right: /sbmenu",
        onClick = function(key)
            if key == 0 then expanded = not expanded end
            if key == 1 then player.sendCommand("/sbmenu") end
        end
    }

    if expanded then
        if y < gui.top then x = x + 68 else y = y + 22 end
        gui.button {
            x = x, y = y, width = 64, height = 18,
            draw = function(r, b, hover)
                r.renderRect(b.x, b.y, b.width, b.height, 17, 26, 40, 240)
                r.renderRect(b.x, b.y, hover and 5 or 2, b.height, 77, 226, 164, 255)
                r.renderText(b.x + 10, b.y + 5, "Bazaar", 220, 255, 242, 255, false)
            end,
            tooltip = "/bz",
            onClick = function(key)
                if key == 0 then player.sendCommand("/bz") end
            end
        }
    end
end

registerGuiButtons(buttons)
