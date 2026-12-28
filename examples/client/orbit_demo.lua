local Orbit = require("orbit", true)
local player = require("player")

-- Copy orbit.lua, orbit_view.lua, orbit_text.lua and this demo into the client scripts
-- folder. Load only orbit_demo.lua. Tap O in a world, then right-click Light and
-- Palette to open two fans. Click the hub to go back or press Escape to close.

local signal
local function coordinates(p)
    return string.format("%.0f  /  %.0f  /  %.0f", p.x, p.y, p.z)
end

local function mark(menu)
    local p = player.getPos()
    signal = {x = p.x, y = p.y, z = p.z}
    menu:notify("Saved   " .. coordinates(signal))
end

local function distance(menu)
    if not signal then return menu:notify("Click Signal to mark a position") end
    local p = player.getPos()
    local blocks = math.sqrt((p.x - signal.x)^2 + (p.y - signal.y)^2 + (p.z - signal.z)^2)
    menu:notify(string.format("%.1f blocks from signal", blocks))
end

local function heading(menu)
    local directions = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"}
    local degrees = math.floor(player.getRotation().yaw + 180.5) % 360
    local direction = directions[math.floor((degrees + 22.5) / 45) % 8 + 1]
    menu:notify(string.format("%03d   /   %s", degrees, direction))
end

local function toggle(name)
    return function(enabled, menu) menu:setTheme({[name] = enabled}) end
end

local function setting(name, values)
    return function(choice, menu) menu:setTheme({[name] = values[choice]}) end
end

local palette = {
    label = "Palette", icon = "palette", children = {
        {label = "Ice", icon = "star", action = function(menu) menu:setTheme({cyan = {85, 222, 255}}) end},
        {label = "Polar", icon = "moon", action = function(menu) menu:setTheme({cyan = {132, 174, 255}}) end},
        {label = "Reef", icon = "wave", action = function(menu) menu:setTheme({cyan = {83, 250, 216}}) end}
    }
}

Orbit.new({
    title = "ORBIT",
    key = 79,
    items = {
        {label = "Stars", icon = "star", value = true, onChange = toggle("stars")},
        {label = "Motion", icon = "wave", value = true, onChange = toggle("motion"), children = {
            {label = "Speed", icon = "wave", choices = {"Drift", "Cruise", "Fast"}, value = "Cruise",
                onChange = setting("speed", {Drift = 0.25, Cruise = 1, Fast = 2})}
        }},
        {label = "Signal", icon = "pin", action = mark, children = {
            {label = "Locate", icon = "pin", action = function(menu)
                menu:notify(signal and coordinates(signal) or "No signal saved")
            end},
            {label = "Range", icon = "resize", action = distance},
            {label = "Clear", icon = "reset", action = function(menu)
                signal = nil
                menu:notify("Signal cleared")
            end}
        }},
        {label = "Compass", icon = "compass", action = heading, children = {
            {label = "Position", icon = "pin", action = function(menu)
                menu:notify(coordinates(player.getPos()))
            end},
            {label = "Heading", icon = "compass", action = heading}
        }},
        {label = "Scale", icon = "resize", choices = {"Small", "Medium", "Large"}, value = "Medium",
            onChange = function(choice, menu)
                menu:setScale(({Small = 0.8, Medium = 1, Large = 1.24})[choice])
            end},
        {label = "Light", icon = "sun", choices = {"Soft", "Bright", "Full"}, value = "Full",
            onChange = setting("intensity", {Soft = 0.38, Bright = 0.75, Full = 1}),
            children = {
                {label = "Shaders", icon = "eye", value = true, onChange = toggle("shaders")},
                palette,
                {label = "Sky", icon = "moon", choices = {"Blue", "Dusk", "Dark"},
                    onChange = setting("blue", {Blue = {7, 25, 66}, Dusk = {22, 23, 68}, Dark = {4, 12, 31}})}
            }}
    }
})
