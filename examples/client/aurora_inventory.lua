-- Load as a client script and press E in survival. Drag with left (all) or
-- right (half), or click to pick up and click again to place. Esc closes.
local inv = require("player").inventory
local active, drag, slots
local function carried()
    local s = inv.carriedItem
    if s and s.count then return s end
end

local function hit(x, y)
    for _, s in ipairs(slots) do
        if x >= s.x and x < s.x + 20 and y >= s.y and y < s.y + 20 then return s.id end
    end
end

-- Block actions from the hidden vanilla grid, including keyboard shortcuts.
-- The Lua grid sends its own clicks through inventory.leftClick/rightClick.
registerSlotClick(function()
    if active and active() then return false end
end)

registerMouseButtonEvent(function(button, action, x, y)
    if not active or not active() then drag = nil return end
    -- Consume both edges so no click reaches an invisible vanilla slot.
    if button ~= 0 and button ~= 1 then return false end
    local id = hit(x, y)
    if action == "Press" and not drag and id then
        local holding = carried()
        if button == 1 then inv.rightClick(id) else inv.leftClick(id) end
        if not holding and carried() then drag = {source = id, button = button} end
    elseif action == "Release" and drag and drag.button == button then
        local source = drag.source
        drag = nil
        -- A click keeps the stack on the cursor. Dropping outside returns it.
        if carried() and id ~= source then
            if id then inv.leftClick(id)
            elseif source ~= 0 then inv.leftClick(source) end
        end
    end
    return false
end)

local function layout(x, y)
    slots = {}
    local function slot(id, dx, dy, hint)
        slots[#slots+1] = {id=id, x=x+dx, y=y+dy, hint=hint}
    end
    for i=0,3 do
        slot(5+i, 12+i*22, 32, ({"H","C","L","B"})[i+1])
        slot(1+i, 138+i%2*22, 18+math.floor(i/2)*22)
    end
    slot(45, 104, 32, "+")
    slot(0, 204, 29)
    for i=0,26 do slot(9+i, 12+i%9*24, 80+math.floor(i/9)*22) end
    for i=0,8 do slot(36+i, 12+i*24, 158) end
end

registerScreenRender(function(e)
    if e.screen ~= "InventoryScreen" then active, drag = nil, nil return end
    if not active or not active() then drag = nil end
    local r, mx, my = e.renderer, e.mouseX, e.mouseY
    local x, y = math.floor((r.screenWidth-236)/2), math.floor((r.screenHeight-198)/2)
    if x < 0 or y < 0 then active, drag = nil, nil return end
    layout(x,y)
    local hover, hand = hit(mx,my), carried()
    local function box(dx,dy,w,h,a,b,c,alpha)
        r.renderRect(x+dx,y+dy,w,h,a,b,c,alpha or 255)
    end
    local function label(dx,dy,text)
        r.renderText(x+dx,y+dy,text,152,214,220,255,false)
    end
    r.renderRect(0,0,r.screenWidth,r.screenHeight,4,8,19,165)
    box(-2,3,240,198,2,6,16,115)
    box(0,0,236,198,63,86,109)
    box(1,1,234,196,14,22,38)
    box(1,1,234,62,22,34,53)
    for i=0,11 do box(2+i*19,0,19,2,80+i*9,228-i*9,213+i*3) end
    label(12,10,"AURORA")
    label(12,21,"GEAR")
    label(138,7,"CRAFT")
    label(190,35,">")
    label(12,68,"BACKPACK")
    label(12,147,"HOTBAR")
    local used, tip = 0, nil
    for _,s in ipairs(slots) do
        local stack = inv.getStackFromContainer(s.id)
        if stack and s.id >= 9 and s.id <= 35 then used = used+1 end
        local dx,dy = s.x-x,s.y-y
        if s.id == hover then box(dx,dy,20,20,100,238,214)
        elseif drag and s.id == drag.source then box(dx,dy,20,20,177,142,255)
        else box(dx,dy,20,20,49,67,89) end
        box(dx+1,dy+1,18,18,24,38,59)
        if stack then
            r.renderItemStack(s.x+2,s.y+2,stack,1,nil,true)
            if s.id == hover then tip = stack.display_name end
        elseif s.hint then label(dx+7,dy+6,s.hint) end
    end
    label(185,68,used.." / 27")
    box(12,189,212,2,43,59,80)
    if used > 0 then box(12,189,math.floor(212*used/27),2,85,224,202) end
    if hand then
        r.renderItemStack(mx-8,my-8,hand,1,nil,true)
    elseif tip then
        local w = r.getTextWidth(tip)+10
        local tx,ty = math.max(0,math.min(mx+10,r.screenWidth-w)),math.max(0,my-17)
        r.renderRect(tx,ty,w,14,6,12,24,248)
        r.renderText(tx+5,ty+3,tip,225,249,250,255,false)
    end
    active = e.isCurrent
    return false
end)
