local imgui = require("imgui")
local dl = imgui.dl
local directory = "config/neoscripts/item-repo/mobs/"
local first = imgui.createImageObject()
local second = imgui.createImageObject()
local status = "Waiting for ImGui"
local reload = false

local function loadImages()
    local a = first.loadImage(directory .. "alligator.png")
    local b = second.loadImage(directory .. "angry_archeologist.png")
    if not a or not b then
        status = "Failed to load " .. (not a and "alligator.png" or "angry_archeologist.png")
    elseif first.getId() == second.getId() then
        status = "FAIL: image IDs match"
    else
        status = "Texture IDs: " .. first.getId() .. " / " .. second.getId()
    end
end

registerImGuiInitEvent(loadImages)

registerImGuiRenderEvent(function()
    if reload then
        reload = false
        first.release()
        second.release()
        if first.getId() ~= 0 or second.getId() ~= 0 then
            status = "FAIL: released image still has an ID"
        else
            loadImages()
        end
    end

    local ready = first.getId() > 0 and second.getId() > 0
    if ready then
        for row = 0, 7 do
            for col = 0, 15 do
                local x, y = 24 + col * 16, 60 + row * 16
                local shade = (row + col) % 2 == 0 and 80 or 180
                dl.renderFilledRect(x, y, x + 16, y + 16, shade, shade, shade, 255)
            end
        end
        dl.renderImage(first, 24, 60, 128, 128)
        dl.renderImageQuad(second.getId(), {x=152, y=60}, {x=280, y=60},
                           {x=280, y=188}, {x=152, y=188})
        dl.renderText(24, 196, "Checkerboard visible through both?")
    end

    if imgui.begin("Mob images") then
        imgui.text(status)
        if ready then
            imgui.image(first, 96, 96)
            imgui.sameLine()
            imgui.image(second.getId(), 96, 96)
            imgui.sameLine()
            imgui.image(first, 96, 96, 0.25, 0.25, 0.75, 0.75)
            imgui.text("Alligator / Archeologist / Alligator center")
        end
        if imgui.button("Release and reload") then reload = true end
    end
    imgui.endBegin()
end)
