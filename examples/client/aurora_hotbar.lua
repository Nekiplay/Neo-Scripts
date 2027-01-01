-- Load this client script in a world. Scroll to move the mint selection.
-- Hold V to preview the 27 backpack slots above the health bars.
local inv = require("player").inventory
local preview = false
registerKeyEvent(function(key, action)
    if key == 86 then
        if action == "Press" then preview = not inv.isAnyScreenOpened()
        elseif action == "Release" then preview = false end
    end
end)

registerHotbarRender(function(e)
    local r = e.renderer
    local x,y = math.floor(r.screenWidth/2)-90,r.screenHeight-21
    if inv.isAnyScreenOpened() then preview = false end
    local function panel(px,py,w,h)
        r.renderRect(px+1,py-1,w-2,h+2,61,83,106,245)
        r.renderRect(px,py,w,h,11,19,34,245)
    end
    local function item(id,px,py)
        local stack = inv.getStack(id)
        if stack then r.renderItemStack(px,py,stack,1,nil,true) end
        return stack
    end
    panel(x-2,y-1,184,21)
    for i=0,8 do
        local px = x+i*20
        if i == e.selected then
            r.renderRect(px,y-2,20,22,96,235,208,255)
            r.renderRect(px+1,y-1,18,19,28,76,80,255)
        else
            r.renderRect(px+1,y,18,18,30,44,66,235)
        end
        if not item(i,px+2,y+1) then
            r.renderText(px+7,y+6,tostring(i+1),119,147,172,255,false)
        end
    end
    if inv.getStack(40) then
        panel(x-28,y-1,22,21)
        item(40,x-25,y+1)
    end
    if preview then
        local top = y-110
        panel(x-2,top,184,76)
        r.renderText(x+4,top+4,"BACKPACK",111,233,211,255,false)
        local used = 0
        for i=0,26 do
            local px,py = x+i%9*20,top+15+math.floor(i/9)*20
            r.renderRect(px+1,py,18,18,32,46,68,240)
            if item(i+9,px+2,py+1) then used = used+1 end
        end
        local count = used.." / 27"
        r.renderText(x+176-r.getTextWidth(count),top+4,count,192,170,255,255,false)
    end
    return false
end)
