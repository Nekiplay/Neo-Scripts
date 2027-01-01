-- Load in a world, select an item and trigger an action bar message.
-- Works alongside aurora_hud.lua. Neither label uses the vanilla renderer.
onHudRender(function(e)
    local r = e.renderer
    local center = math.floor(r.screenWidth / 2)
    local y = r.screenHeight - 76
    local function label(text, icon, alpha)
        local width = r.getTextWidth(text) + (icon and 30 or 12)
        local scale = math.min(1, (r.screenWidth - 40) / math.max(1, width))
        local left = center - math.floor(width / 2)
        if scale < 1 then
            width = math.floor(r.getTextWidth(text)*scale) + (icon and 30 or 12)
            left = center - math.floor(width / 2)
        end
        r.renderRect(left,y,width,18,11,19,34,math.floor(alpha*0.85))
        r.renderRect(left,y,2,18,92,232,206,alpha)
        if icon then r.renderItemStack(left+4,y+1,icon,1,nil,false) end
        r.renderText(left+(icon and 24 or 6),y+9-math.floor(4*scale),text,235,246,255,alpha,true,scale)
        y = y - 21
    end
    if e.heldItem then label(e.heldItem.display_name,e.heldItem,255) end
    if e.actionBar then label(e.actionBar,nil,math.min(255,e.actionBarTicks*13)) end
    e.hide("itemname")
    e.hide("actionbar")
end)
