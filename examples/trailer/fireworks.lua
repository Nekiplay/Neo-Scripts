-- Press K in a world, looking north (-Z), then look up about 27 degrees.
local player = require("player")
local anchor, ticks
local shots = {
    -- Time, horizontal offset, height, radius, RGB, heart shape
    {0.58, -8, 10, 4.7, 71, 220, 255},
    {0.93,  8, 12, 4.2, 255, 188, 64},
    {1.38, -4, 14, 3.2, 189, 113, 255},
    {1.72,  5,  8, 3.3,  66, 255, 177},
    {2.15,  0, 11, 6.6, 255,  60, 126, true},
    {2.77,-11,  8, 3.3, 255, 196, 74},
    {2.91, 11,  9, 3.7, 121, 178, 255}
}

registerKeyEvent(function(key, action)
    if key == 75 and action == "Press" then
        anchor, ticks = player.getPos(), 0
    end
end)
registerClientTick(function()
    if not anchor then return end
    ticks = ticks + 1
    if ticks > 100 then anchor = nil end
end)

local function burst(ctx, shot, age)
    if age < -0.55 or age > 2 then return end
    local x, y, z = anchor.x + shot[2], anchor.y + shot[3], anchor.z - 17
    local r, g, b = shot[5], shot[6], shot[7]
    if age < 0 then
        local h = y + 15 * age
        ctx.renderLine(x, h-1.6, z, x, h, z, r, g, b, 255, 4, false)
        return
    end
    local heart = shot[8]
    local count = heart and 140 or 72
    for i = 1, count do
        local a = 2 * math.pi * i / count
        local dx, dy, dz = math.sin(a), math.cos(a), math.sin(i*17.4)
        local size = shot[4] * (0.77 + 0.23 * math.cos(i*25.8))
        if heart then
            dx = math.sin(a)^3
            dy = (13*math.cos(a)-5*math.cos(2*a)-2*math.cos(3*a)-math.cos(4*a))/16
            dz = -0.5*dy
            size = shot[4] * (i%2 == 0 and 1 or 0.91)
        end
        local function point(s)
            local length = size * (1-math.exp(-3.3*s))
            return x+dx*length, y+dy*length-0.8*s*s, z+dz*length
        end
        local ax,ay,az = point(math.max(0,age-0.14))
        local bx,by,bz = point(age)
        local fade = math.min(1, (2-age)*1.5) * (0.8+0.2*math.cos(17*age+i))
        ctx.renderLine(ax,ay,az,bx,by,bz,r,g,b,math.floor(255*fade),3,false)
    end
end

registerWorldRenderer(function(ctx)
    if not anchor then return end
    for _,shot in ipairs(shots) do burst(ctx,shot,ticks/20-shot[1]) end
end)
