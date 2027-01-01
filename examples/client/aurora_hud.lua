-- Load as a client script in a world. Remove names to restore vanilla elements.
-- The server supplies boss bars and sidebar scores. Hold the player-list key
-- (normally Tab) to switch to the roster with skin heads and ping indicators.
local player = require("player")
local textures = require("textures")
local hidden = {"health", "hunger", "armor", "xpbar", "jumpbar", "locator", "mount", "air"}

local floor, ceil, min, max = math.floor, math.ceil, math.min, math.max
local colors = {
    PINK={255,123,185}, BLUE={104,177,255}, RED={255,104,121},
    GREEN={98,235,174}, YELLOW={255,212,105}, PURPLE={190,146,255}, WHITE={230,240,255}
}

-- Scale long names instead of cutting through formatting codes or UTF-8.
local function label(r, text, x, y, limit, red, green, blue, right)
    if text == "" or limit < 1 then return end
    local width = max(1,r.getTextWidth(text))
    local scale = min(1,limit/width)
    if right then x = x - ceil(width*scale) end
    r.renderText(x,y+floor(4*(1-scale)),text,red,green,blue,255,true,scale)
end

local function bosses(r, bars)
    local w = min(204,floor(r.screenWidth*0.62))
    local x, y = floor((r.screenWidth-w)/2), 6
    for _, bar in ipairs(bars) do
        if y+19 > r.screenHeight/3 then break end
        local c = colors[bar.color] or colors.PURPLE
        local progress = max(0,min(1,bar.percent))
        r.renderRect(x,y,w,19,10,17,32,220)
        r.renderRect(x,y,2,19,c[1],c[2],c[3],255)
        label(r,bar.name,x+6,y+3,w-46,241,247,255)
        label(r,floor(progress*100+0.5).."%",x+w-5,y+3,31,c[1],c[2],c[3],true)
        r.renderRect(x+6,y+14,w-11,3,47,57,79,255)
        local fill = floor((w-11)*progress)
        if fill>0 then r.renderRect(x+6,y+14,fill,3,c[1],c[2],c[3],255) end
        local segments = tonumber(bar.overlay:match("(%d+)$")) or 0
        for i=1,segments-1 do
            r.renderRect(x+6+floor((w-11)*i/segments),y+14,1,3,10,17,32,225)
        end
        y = y+22
    end
    return y
end

-- Add IDs here to hide individual effects, e.g. ["minecraft:night_vision"] = true.
local mutedEffects = {}
local function effects(r, top)
    local list = {}
    for _, effect in ipairs(player.entity.active_effects or {}) do
        if effect.showIcon and not mutedEffects[effect.type] then
            list[#list+1] = effect
        end
    end
    if #list == 0 then return end
    table.sort(list, function(a,b)
        if a.category ~= b.category then return a.category == "HARMFUL" or b.category == "NEUTRAL" end
        return a.type < b.type
    end)

    local width = min(126, floor(r.screenWidth*0.36))
    if width+12 <= (r.screenWidth-204)/2 then top = 6 end
    local space = r.screenHeight-top-62
    local compact = #list*24 > space
    local cols = compact and floor(width/36) or 1
    local step = compact and 30 or 24
    local cell = floor(width/cols)
    local capacity = max(1,floor(space/step))*cols
    for i, effect in ipairs(list) do
        local x = 6 + ((i-1)%cols)*cell
        local y = top + floor((i-1)/cols)*step
        local w = cell-2
        r.renderRect(x,y,w,step-2,11,18,33,224)
        if i == capacity and #list > capacity then
            label(r,"+"..(#list-i+1),x+6,y+9,w-12,180,205,225)
            break
        end
        local c = colors.BLUE
        if effect.category == "BENEFICIAL" then c = colors.GREEN end
        if effect.category == "HARMFUL" then c = colors.RED end
        r.renderRect(x,y,2,step-2,c[1],c[2],c[3],255)
        local sprite = effect.type:gsub(":",":mob_effect/",1)
        local size = compact and 14 or 16
        r.renderSprite(sprite,x+5,y+3,size,size)
        local level = tostring(effect.amplifier+1)
        local time = "∞"
        if not effect.infinite then
            local seconds = ceil(max(0,effect.duration)/20)
            time = string.format("%d:%02d",floor(seconds/60),seconds%60)
            if seconds <= 5 then c = colors.YELLOW end
        end
        if compact then
            label(r,level,x+w-2,y+5,w-22,235,243,255,true)
            label(r,time,x+4,y+18,w-6,c[1],c[2],c[3])
        else
            label(r,effect.name.." "..level,x+25,y+2,w-29,235,243,255)
            label(r,time,x+25,y+12,w-29,c[1],c[2],c[3])
        end
    end
end

local function sidebar(r, board, top)
    local width = max(92,r.getTextWidth(board.title)+16)
    for _, row in ipairs(board.rows) do
        width = max(width,r.getTextWidth(row.name)+r.getTextWidth(row.score)+22)
    end
    width = min(width,floor(r.screenWidth*0.38))
    local x = r.screenWidth-width-6
    if x > r.screenWidth/2+104 then top = 6 end
    local bottom = r.screenHeight-59
    if x > r.screenWidth/2+94 then bottom = r.screenHeight-6 end
    local step = min(12,floor((bottom-top-20)/max(1,#board.rows)))
    local h = 20 + #board.rows*step
    local y = max(top,min(bottom-h,floor((r.screenHeight-h)/2)))
    r.renderRect(x,y,width,h,11,18,33,216)
    r.renderRect(x,y,width,16,24,44,59,245)
    r.renderRect(x,y,2,16,95,235,202,255)
    label(r,board.title,x+7,y+4,width-13,109,245,219)
    for i, row in ipairs(board.rows) do
        local py = y+18+(i-1)*step
        if i%2==0 then r.renderRect(x,py,width,step,59,79,107,56) end
        local score = min(floor(width/3),r.getTextWidth(row.score))
        local limit = width-12
        if score>0 then limit = limit-score-6 end
        local scale = min(1,(step-1)/9)
        local function cell(text, left, available, red, green, blue, right)
            label(r,text,left,py+floor((step-9)/2),min(available,ceil(r.getTextWidth(text)*scale)),red,green,blue,right)
        end
        cell(row.name,x+6,limit,218,231,247)
        cell(row.score,x+width-6,score,255,204,120,true)
    end
end

-- Skin UVs use the 64x64 Minecraft layout, independent of the GUI scale.
local function portrait(r, entry, x, y, size)
    local skin = textures.skin(entry.profileName)
    if not skin or not r.renderTexture(skin,x,y,size,size,8/64,8/64,16/64,16/64) then
        r.renderRect(x,y,size,size,42,70,88,255)
        label(r,entry.profileName:sub(1,1),x+1,y+1,size-2,115,242,217)
        return
    end
    if entry.showHat then
        r.renderTexture(skin,x,y,size,size,40/64,8/64,48/64,16/64)
    end
end

local function roster(r, players)
    local count = #players
    local available = r.screenHeight-84
    local columns = ceil(count/max(1,min(20,floor(available/11))))
    local rows = ceil(count/columns)
    local step = min(15,floor(available/rows))
    local cell = min(160,floor((r.screenWidth-20)/columns))
    local width, height = columns*cell+8, rows*step+24
    local x = floor((r.screenWidth-width)/2)
    local y = max(4,floor((r.screenHeight-height-54)/2))
    r.renderRect(x,y,width,height,9,16,30,244)
    r.renderRect(x,y,width,18,22,44,58,255)
    r.renderRect(x,y,width,2,96,235,202,255)
    label(r,"ONLINE",x+7,y+6,width-34,115,242,217)
    label(r,tostring(count),x+width-7,y+6,20,242,248,255,true)
    local size = min(11,step-2)
    for i, entry in ipairs(players) do
        local col, row = floor((i-1)/rows), (i-1)%rows
        local px, py = x+4+col*cell, y+20+row*step
        if row%2==0 then r.renderRect(px,py,cell-1,step,45,65,90,100) end
        portrait(r,entry,px+2,py+floor((step-size)/2),size)
        local ping = entry.latency
        local c = ping<0 and colors.WHITE or ping<100 and colors.GREEN or ping<200 and colors.YELLOW or colors.RED
        local reserve = cell>=110 and 43 or 12
        local ty = py+floor((step-8)/2)
        label(r,entry.name,px+size+5,ty,cell-size-5-reserve,235,243,255)
        if cell>=110 then
            label(r,ping<0 and "--" or ping.." ms",px+cell-12,ty,30,c[1],c[2],c[3],true)
        end
        for j=1,3 do
            local lit = ping>=0 and (j==1 or (j==2 and ping<200) or ping<100)
            r.renderRect(px+cell-9+j*2,ty+7-j*2,1,j*2,c[1],c[2],c[3],lit and 255 or 55)
        end
    end
end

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
    local players = e.getTabPlayers()
    if players and #players>0 then
        roster(r,players)
        e.hide("tab")
        e.hide("itemname")
        e.hide("actionbar")
    else
        e.pinItemName(70)
        local top = bosses(r,player.getBossBar())
        effects(r,top)
        local board = e.getSidebar()
        if board then sidebar(r,board,top) end
    end
    e.hide("effects")
    e.hide("bossbar")
    e.hide("scoreboard")
    if e.firstPerson and not (players and #players>0) then
        crosshair(r,x+91,math.floor(r.screenHeight/2),player.input.getAttackProgress())
    end
    if e.firstPerson then e.hide("crosshair") end
    for _, name in ipairs(hidden) do e.hide(name) end
end)
