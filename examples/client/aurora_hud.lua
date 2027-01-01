-- Load as a client script in a world. Remove names to restore vanilla elements.
-- Add "scoreboard", "tab", "bossbar" or use {"all"} for a clean canvas.
local player = require("player")
local hidden = {"health", "hunger", "armor", "xpbar", "jumpbar", "locator", "mount", "air"}

-- The reticle closes and changes from amber to mint as the weapon recharges.
local function crosshair(r, cx, cy, charge)
    local gap = 3 + math.floor(4 * (1 - charge) + 0.5)
    local red = math.floor(255 - 160 * charge)
    local function mark(x, y, w, h)
        r.renderRect(x-1,y-1,w+2,h+2,7,14,27,180)
        r.renderRect(x,y,w,h,red,math.floor(164+76*charge),math.floor(95+110*charge),255)
    end
    mark(cx-gap-3,cy,4,1)
    mark(cx+gap,cy,4,1)
    mark(cx,cy-gap-2,1,3)
    mark(cx,cy+gap,1,3)
    r.renderRect(cx-1,cy-1,3,3,7,14,27,185)
    r.renderRect(cx,cy,1,1,255,255,255,255)
    if charge < 1 then
        r.renderRect(cx-8,cy+12,17,2,7,14,27,205)
        local width = math.floor(17*charge)
        if width > 0 then r.renderRect(cx-8,cy+12,width,2,255,192,109,255) end
    end
end

onHudRender(function(e)
    -- Keep the selected name above LV and reserve space for the action bar.
    e.pinItemName(70)
    local r = e.renderer
    local x, y = math.floor(r.screenWidth / 2) - 91, r.screenHeight - 47
    local function meter(offset, label, value, limit, red, green, blue)
        local left = x + offset
        local fill = math.floor(84 * math.max(0, math.min(1, value / math.max(1, limit))))
        r.renderRect(left,y,90,17,12,19,34,235)
        r.renderText(left+3,y+2,label,red,green,blue,255,false)
        local n = tostring(math.ceil(value))
        r.renderText(left+87-r.getTextWidth(n),y+2,n,240,246,255,255,false)
        r.renderRect(left+3,y+12,84,3,44,55,78,255)
        if fill > 0 then r.renderRect(left+3,y+12,fill,3,red,green,blue,255) end
    end
    meter(0,"HP",e.health+e.absorption,e.maxHealth+e.absorption,255,110,142)
    meter(92,"FOOD",e.hunger,20,255,191,107)
    r.renderRect(x,y+18,182,4,12,19,34,235)
    local xp = math.floor(180 * e.xp)
    if xp > 0 then r.renderRect(x+1,y+19,xp,2,96,235,202,255) end
    local level = "LV " .. e.level
    r.renderText(x+91-math.floor(r.getTextWidth(level)/2),y-10,level,96,235,202,255,true)
    local air, capacity = player.getOxygen(), player.getMaxOxygen()
    if air < capacity then
        local width = math.floor(56 * air / capacity)
        r.renderRect(x,y-9,58,6,12,19,34,220)
        if width > 0 then
            local low = air * 4 <= capacity
            r.renderRect(x+1,y-8,width,4,low and 255 or 95,low and 96 or 199,low and 122 or 255,255)
        end
        r.renderText(x+60,y-10,"O2",122,210,255,255,true)
    end
    if e.firstPerson then
        crosshair(r,x+91,math.floor(r.screenHeight/2),player.input.getAttackProgress())
        e.hide("crosshair")
    end
    for _, name in ipairs(hidden) do e.hide(name) end
end)
