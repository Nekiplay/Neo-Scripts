-- Load as a client script in a world. Remove names to restore vanilla elements.
-- Add "scoreboard", "tab", "bossbar" or use {"all"} for a clean canvas.
local hidden = {"health", "hunger", "armor", "xpbar", "jumpbar", "locator", "mount", "air"}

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
    for _, name in ipairs(hidden) do e.hide(name) end
end)
