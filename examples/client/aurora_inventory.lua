-- Load as a client script and press E in survival. Drag with left (all) or
-- right (half), or click to pick up and click again to place. Esc closes.
-- Hover a slot and press 1-9 to swap with that hotbar slot (respects bindings).
-- Shift + left click moves stacks quickly. With a stack on the cursor,
-- sweep across several slots: left splits evenly, right places one per slot.
-- Q drops one, Ctrl+Q drops the stack. With items on the cursor, click
-- outside the panel to drop all (left) or one (right).
local inv = require("player").inventory
local active, drag, slots, hovered, left, top
local panelWidth, panelHeight = 236, 198
local warned = false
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

-- Minecraft uses menu index -999 for a click outside the window.
local function dropCursor(all)
    if all then inv.leftClick(-999) else inv.rightClick(-999) end
end

local function dropItem(id, all)
    if carried() then
        drag = nil
        dropCursor(all)
    elseif id and inv.getStackFromContainer(id) then
        if all then inv.dropAll(id) else inv.drop(id) end
    end
end

-- Route hotbar shortcuts to the Lua grid, even when the vanilla slot underneath differs.
local function swapHotbar(id, index)
    if id and id ~= 36+index and not drag and not carried() and inv.swapHotbar then
        inv.swapHotbar(id, index)
    end
end

-- Respect the player's bindings, including mouse buttons.
if onKeybindPress then
    onKeybindPress(function(e)
        if not active or not active() then return end
        local number = e.name:match("^key%.hotbar%.([1-9])$")
        if number then
            swapHotbar(hit(e.mouseX, e.mouseY), tonumber(number)-1)
        elseif e.name == "key.drop" then
            dropItem(hit(e.mouseX, e.mouseY), e.ctrl)
        else
            return
        end
        return false
    end)
end

local shifts, controls = {}, {}
registerKeyEvent(function(key, action)
    if key == 340 or key == 344 then shifts[key] = action ~= "Release" end
    if key == 341 or key == 345 then controls[key] = action ~= "Release" end
    -- Older builds only expose physical key events.
    if onKeybindPress or key ~= 81 or not active or not active() then return end
    if action == "Press" then dropItem(hovered, controls[341] or controls[345]) end
    return false
end)

local function visit(id)
    if not id or drag.seen[id] or #drag.ids >= drag.count then return end
    if inv.canDistribute(id) then
        drag.seen[id] = true
        drag.ids[#drag.ids+1] = id
    end
end

-- Sample between frames so fast strokes also reach intermediate cells.
local function sweep(x, y)
    local dx, dy = x-drag.x, y-drag.y
    local steps = math.max(1, math.ceil(math.max(math.abs(dx),math.abs(dy))/5))
    for i=1,steps do visit(hit(drag.x+dx*i/steps, drag.y+dy*i/steps)) end
    drag.x, drag.y = x, y
end

registerMouseButtonEvent(function(button, action, x, y)
    if not active or not active() then drag = nil return end
    if button ~= 0 and button ~= 1 then return false end
    local id = hit(x, y)
    hovered = id
    if action == "Press" and not drag and not id then
        local outside = x < left or x >= left+panelWidth or y < top or y >= top+panelHeight
        if outside and carried() then dropCursor(button == 0) end
    elseif action == "Press" and not drag and id then
        local hand = carried()
        if not hand and button == 0 and (shifts[340] or shifts[344]) then
            inv.shiftLeftClick(id)
        elseif hand then
            drag = {source=id, button=button, x=x, y=y, count=hand.count, ids={}, seen={}}
            visit(id)
        else
            if button == 1 then inv.rightClick(id) else inv.leftClick(id) end
            if carried() then drag = {source=id, button=button} end
        end
    elseif action == "Release" and drag and drag.button == button then
        if drag.ids then sweep(x,y) end
        local d = drag
        drag = nil
        if carried() then
            if d.ids then
                if #d.ids >= 2 then
                    inv.distribute(d.ids, button)
                elseif id == d.source then
                    if button == 1 then inv.rightClick(id) else inv.leftClick(id) end
                elseif #d.ids == 1 then
                    inv.distribute(d.ids, button)
                end
            elseif id and id ~= d.source then inv.leftClick(id)
            elseif not id and d.source ~= 0 then inv.leftClick(d.source) end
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

-- Custom tooltip. All geometry and content placement are controlled here.
local preview = {}
local function drawPreview(r, stack, cx, cy)
    local now = os.clock()
    if preview.stack ~= stack or now >= preview.refresh then
        preview = {stack=stack, parts=stack.models, refresh=now+0.35}
    end
    local drawn = false
    -- Rock the model so even flat items keep their front face visible.
    local yaw = 34 * math.sin(now * 1.6)
    for _,part in ipairs(preview.parts or {}) do
        if r.renderModel(cx,cy,part,nil,27,yaw,16,0) then drawn = true end
    end
    if not drawn then r.renderItemStack(cx-16,cy-16,stack,2,nil,false) end
end

local function drawTooltip(r, stack, mx, my)
    local sw, sh = r.screenWidth, r.screenHeight
    local wrap = math.min(184, sw-84)
    r.renderTooltip(mx,my,stack,{maxWidth=wrap, draw=function(t)
        local lines, step = t.lines, t.lineHeight
        local titles, column = 0, 94
        for _,line in ipairs(lines) do
            if line.sourceIndex == 1 then titles = titles+1 end
            column = math.max(column,line.width)
        end
        local w = math.min(sw-8, column+70)
        local titleRows = math.min(titles, math.floor((sh-48)/step))
        local head = math.max(58, titleRows*step+31)
        local body = #lines-titles
        local visible = math.min(body, math.max(0,math.floor((sh-head-23)/step)))
        local h = head
        if body > 0 then h = h+14+visible*step end
        local x = mx+13
        if x+w > sw-4 then x = mx-w-13 end
        x = math.max(4,math.min(sw-w-4,x))
        local y = math.max(4,math.min(sh-h-4,my-22))
        local function rect(dx,dy,bw,bh,red,green,blue,a)
            r.renderRect(x+dx,y+dy,bw,bh,red,green,blue,a or 255)
        end
        rect(2,3,w,h,2,6,16,135)
        rect(0,0,w,h,70,95,119)
        rect(1,1,w-2,h-2,12,20,35)
        rect(1,2,w-2,head-3,20,33,53)
        for i=0,15 do
            local a,b = math.floor(w*i/16),math.floor(w*(i+1)/16)
            rect(a,0,b-a,2,82+i*7,232-i*6,211+i*2)
        end
        local tile = math.floor((head-44)/2)
        rect(7,tile,44,44,9,18,33)
        rect(7,tile,9,1,92,233,208)
        rect(7,tile,1,9,92,233,208)
        rect(42,tile+43,9,1,168,141,248)
        rect(50,tile+35,1,9,168,141,248)
        drawPreview(r,stack,x+29,y+tile+22)
        r.renderText(x+59,y+8,"AURORA",103,230,211,255,false)
        local count = "x"..stack.count
        r.renderText(x+w-9-r.getTextWidth(count),y+8,count,191,169,255,255,false)
        for i=1,titleRows do lines[i].draw(x+59,y+22+(i-1)*step,true) end
        local max = stack.max_count or 1
        rect(59,head-9,w-69,2,45,63,86)
        rect(59,head-9,math.max(1,math.floor((w-69)*math.min(1,stack.count/max))),2,96,235,208)
        if body > 0 then
            rect(9,head,w-18,1,52,75,97)
            for i=1,visible do
                local ly = y+head+7+(i-1)*step
                if i == visible and visible < body then
                    r.renderText(x+10,ly,"+"..(body-visible+1).." more",150,173,201,255,false)
                else
                    lines[titles+i].draw(x+10,ly)
                end
            end
        end
    end})
end

registerScreenRender(function(e)
    if e.screen ~= "InventoryScreen" then active, drag = nil, nil return end
    local r, mx, my = e.renderer, e.mouseX, e.mouseY
    if not r or not e.isCurrent or not mx or not my or not r.renderTooltip or not inv.distribute or not inv.canDistribute then
        active, drag = nil, nil
        if not warned then
            warned = true
            print("Aurora requires Neo-Scripts with renderTooltip and inventory.distribute. Using vanilla inventory.")
        end
        return
    end
    if not active or not active() then drag = nil end
    active = nil -- Only capture clicks after a complete draw.
    local x, y = math.floor((r.screenWidth-panelWidth)/2), math.floor((r.screenHeight-panelHeight)/2)
    if x < 0 or y < 0 then active, drag = nil, nil return end
    layout(x,y)
    local hover, hand = hit(mx,my), carried()
    if drag and drag.ids then sweep(mx,my) end
    local function box(dx,dy,w,h,a,b,c,alpha)
        r.renderRect(x+dx,y+dy,w,h,a,b,c,alpha or 255)
    end
    local function label(dx,dy,text)
        r.renderText(x+dx,y+dy,text,152,214,220,255,false)
    end
    r.renderRect(0,0,r.screenWidth,r.screenHeight,4,8,19,165)
    box(-2,3,240,198,2,6,16,115)
    box(0,0,panelWidth,panelHeight,63,86,109)
    box(1,1,234,196,14,22,38)
    box(1,1,234,62,22,34,53)
    for i=0,11 do box(2+i*19,0,19,2,80+i*9,228-i*9,213+i*3) end
    label(12,10,"AURORA")
    label(12,21,"GEAR")
    label(138,7,"CRAFT")
    label(190,35,">")
    if drag and drag.ids and #drag.ids > 0 then
        local each = drag.button == 1 and 1 or math.floor(drag.count/#drag.ids)
        label(12,68,#drag.ids.." SLOTS  /  "..each.." EACH")
    else
        label(12,68,"BACKPACK")
    end
    label(12,147,"HOTBAR")
    local used, tip = 0, nil
    for _,s in ipairs(slots) do
        local stack = inv.getStackFromContainer(s.id)
        if stack and s.id >= 9 and s.id <= 35 then used = used+1 end
        local dx,dy = s.x-x,s.y-y
        if drag and drag.seen and drag.seen[s.id] then box(dx,dy,20,20,190,154,255)
        elseif s.id == hover then box(dx,dy,20,20,100,238,214)
        elseif drag and s.id == drag.source then box(dx,dy,20,20,177,142,255)
        else box(dx,dy,20,20,49,67,89) end
        box(dx+1,dy+1,18,18,24,38,59)
        if stack then
            r.renderItemStack(s.x+2,s.y+2,stack,1,nil,true)
            if s.id == hover then tip = stack end
        elseif s.hint then label(dx+7,dy+6,s.hint) end
    end
    label(185,68,used.." / 27")
    box(12,189,212,2,43,59,80)
    if used > 0 then box(12,189,math.floor(212*used/27),2,85,224,202) end
    if hand then
        r.renderItemStack(mx-8,my-8,hand,1,nil,true)
    elseif tip then
        drawTooltip(r,tip,mx,my)
    end
    hovered, left, top = hover, x, y
    active = e.isCurrent
    return false
end)
