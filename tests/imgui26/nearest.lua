local imgui = require("imgui")
local player = require("player")
local textures = require("textures")
local world = require("world")
local dl = imgui.dl

local slots = {"head", "chest", "legs", "feet", "mainHand", "offHand"}
local labels = {"Head", "Chest", "Legs", "Feet", "Main", "Off"}
local target, range, body, face, cape, wings
local effects = {}
local layout
local dirty = true

local function reset()
    textures.clear()
    target, body, face, cape, wings = nil, nil, nil, nil, nil
    effects = {}
end

registerClientTick(function()
    dirty = true
end)

local function update()
    local nextTarget, distance = world.getNearestPlayerOrMob()
    if target and (not nextTarget or target.uuid ~= nextTarget.uuid) then reset() end
    if not nextTarget then return end
    if not target then
        body = textures.entity(nextTarget)
        if nextTarget.identifier == "minecraft:player" then
            face = textures.head(nextTarget)
            cape = textures.cape(nextTarget)
            wings = textures.elytra(nextTarget)
        end
    end
    target, range = nextTarget, distance

    effects = {}
    for _, effect in ipairs(target.activeEffects) do
        local namespace, name = effect.type:match("^([^:]+):(.+)$")
        if namespace then
            local path = namespace .. ":textures/mob_effect/" .. name .. ".png"
            effects[#effects + 1] = textures.resource(path)
        end
    end
end

local function panel(x, y, w, h, r, g, b, a)
    dl.renderFilledRect(x, y, x + w, y + h, r, g, b, a or 245, 5)
end

local function label(x, y, text)
    dl.renderText(x, y, text, 166, 192, 212, 255)
end

local function picture(handle, x, y, size)
    if not handle or not handle.isReady() then return false end
    local w, h = handle.getWidth(), handle.getHeight()
    if w <= 0 or h <= 0 then return false end
    local scale = size / math.max(w, h)
    w, h = w * scale, h * scale
    return dl.renderImage(handle, x + (size-w)/2, y + (size-h)/2, w, h)
end

-- Minecraft resolves the actual item models while extracting the HUD.
-- ImGui draws the text and skin previews later, without covering the slots.
register2DRenderer(function(ctx)
    layout = nil
    if not player.entity then
        if target then reset() end
        dirty = true
        return
    end
    if dirty or (target and not target.isAlive) then
        update()
        dirty = false
    end
    if not target then return end
    local window = ctx.getWindowScale()
    local sw, sh = window.screenWidth, window.screenHeight
    if sw < 180 or sh < 100 then return end
    local sx, sy = window.width/sw, window.height/sh

    local previews = {}
    if face then previews[#previews+1] = {"Face", face} end
    previews[#previews+1] = {face and "Skin" or "Texture", body}
    if cape and cape.isReady() then previews[#previews+1] = {"Cape", cape} end
    if wings and wings.isReady() then previews[#previews+1] = {"Elytra", wings} end

    local width = math.min(sw-16, 330 + #previews*90)
    local x, y = math.floor((sw-width)/2), 10
    local compact = width < 260 + #previews*54
    local size = math.min(84, math.floor(((compact and width-16 or width-252) / #previews)-6))
    local left = compact and x+10 or x+10 + #previews*(size+6)
    local top = compact and y+size+32 or y+10
    local span = x+width-10-left
    local step = (span+4)/6
    local function background(px, py, w, h, r, g, b, alpha)
        local x1, y1 = math.floor(px*sx), math.floor(py*sy)
        ctx.renderRect(x1, y1, math.ceil((px+w)*sx)-x1, math.ceil((py+h)*sy)-y1, r, g, b, alpha)
    end
    background(x, y, width, top-y+126, 14, 22, 34, 226)
    local side = math.min((step-6)*sx, 32*sy)
    for i, key in ipairs(slots) do
        local px = left + (i-1)*step
        background(px, top+48, step-4, 36, 31, 45, 62, 245)
        local stack = target[key]
        if stack then
            local ix = (px+(step-4)/2)*sx-side/2
            local iy = (top+66)*sy-side/2
            ctx.renderItemStack(ix, iy, stack, side/16, target, true)
        end
    end
    layout = {previews=previews, x=x, y=y, size=size, left=left, top=top, span=span, step=step}
end)

registerImGuiRenderEvent(function()
    if not player.entity then return end
    if not target then
        local sw = imgui.getDisplaySize()
        panel(sw/2-82, 10, 164, 28, 16, 25, 38)
        label(sw/2-71, 17, "No other player or mob")
        return
    end
    local hud = layout
    layout = nil
    if not hud then return end
    local previews, x, y, size = hud.previews, hud.x, hud.y, hud.size
    local left, top, span, step = hud.left, hud.top, hud.span, hud.step

    for i, preview in ipairs(previews) do
        local px = x+10+(i-1)*(size+6)
        panel(px, y+10, size, size, 36, 50, 67)
        if not picture(preview[2], px+3, y+13, size-6) then
            label(px+size/2-4, y+size/2+4, "?")
        end
        label(px, y+size+13, preview[1])
    end

    local meters = string.format("%.1f m", range)
    local mx = left + span - imgui.calcTextSize(meters)
    dl.pushClipRect(left, top, mx-4, top+15, true)
    dl.renderText(left, top, target.name, 240, 247, 255, 255)
    dl.popClipRect()
    dl.renderText(mx, top, meters, 99, 222, 196, 255)

    local hp, max = target.health, target.maxHealth
    local ratio = math.max(0, math.min(1, hp / math.max(1, max)))
    panel(left, top+19, span, 5, 50, 65, 81)
    if ratio > 0 then panel(left, top+19, span*ratio, 5, 68, 208, 164) end
    label(left, top+29, string.format("%.1f / %.1f HP", hp, max))
    local ex = left + span - 16
    for _, icon in ipairs(effects) do
        if ex < left+116 then break end
        if picture(icon, ex, top+27, 16) then ex = ex-18 end
    end

    for i = 1, 6 do
        local px = left + (i-1)*step
        label(px, top+86, step < 39 and labels[i]:sub(1, 1) or labels[i])
    end
    dl.pushClipRect(left, top+102, left+span, top+120, true)
    label(left, top+104, string.format("XYZ  %.1f  %.1f  %.1f", target.x, target.y, target.z))
    dl.popClipRect()
end)
