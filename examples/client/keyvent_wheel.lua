local opened = false
local player = require("player")
local input = player.input
local selectedIndex
local radius = 72
local innerRadius = 20
local startAngle = -math.pi / 2
local miningOptions = {
    { label = "Crystal Nucleus", command = "/warp cn" },
    { label = "The Forge", command = "/warp forge" },
}

local options = {
    { label = "Mining", children = miningOptions },
    { label = "Bazaar", command = "/bz" },
    { label = "Auction", command = "/ah" },
    { label = "Island", command = "/is" },
    { label = "Skills", command = "/skills" },
    { label = "Profile", command = "/profile" },
}
local currentOptions = options
local menuStack = {}

registerKeyEvent(function(key, action)
    if key == 342 then -- Left Alt
        if action == "Press" then
            opened = true
            input.grabMouse()
        elseif action == "Release" then
            opened = false
            input.ungrabMouse()
            currentOptions = options
            menuStack = {}
        end
    end
end)

registerMouseButtonEvent(function(button, action)
    if not opened then return end
    if button == 0 and action == "Press" and selectedIndex then
        local option = currentOptions[selectedIndex]
        if option.children then
            table.insert(menuStack, currentOptions)
            currentOptions = option.children
        elseif option.command then
            player.sendCommand(option.command)
            opened = false
            currentOptions = options
            menuStack = {}
            input.grabMouse()
        end
    end
    -- Keep menu clicks away from Minecraft's attack/use handlers.
    return false
end)

register2DRenderer(function(r)
    if not opened then
        selectedIndex = nil
        return
    end

    local cx, cy = r.screenWidth / 2, r.screenHeight / 2
    local dx, dy = r.mouseX - cx, r.mouseY - cy
    local distance = math.sqrt(dx * dx + dy * dy)
    local angle = math.atan2(dy, dx)
    local turn = (angle - startAngle) % (2 * math.pi)
    local sectorSize = 2 * math.pi / #currentOptions
    local index = math.floor(turn / sectorSize) + 1
    local selected = distance >= innerRadius and distance <= radius
    if not selected then index = nil end
    selectedIndex = index

    for i, option in ipairs(currentOptions) do
        local from = startAngle + (i - 1) * sectorSize
        local to = startAngle + i * sectorSize
        local hovered = selected and i == index
        local fill = hovered and {red=44, green=145, blue=220, alpha=210}
            or {red=22, green=30, blue=43, alpha=175}
        r.renderArc(cx, cy, radius, innerRadius, from, to, fill.red, fill.green, fill.blue, fill.alpha)
        local middle = startAngle + (i - 0.5) * sectorSize
        local tx = cx + math.cos(middle) * radius * 0.62
        local ty = cy + math.sin(middle) * radius * 0.62
        local active = hovered
        local color = active and {90, 205, 255} or {225, 235, 245}
        r.renderText(tx - 20, ty - 5, option.label, color[1], color[2], color[3], 255, true)
    end

    r.renderCircle(cx, cy, innerRadius, 12, 18, 27, 245)

end)
