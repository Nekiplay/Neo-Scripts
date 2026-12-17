-- Run from the repository root, outside Minecraft.
local tick, render, selected, width, clipped, clears = nil, nil, nil, 900, 0, 0
local drawn, messages, ready = {}, {}, {}
local extract, equipment
local scale = 3
local gui = {
    getWindowScale = function()
        return {width=math.ceil(width/scale), height=math.ceil(480/scale), screenWidth=width, screenHeight=480}
    end,
    renderRect = function() end,
    renderItemStack = function(x, y, stack, factor, owner, decorations)
        assert(owner == selected and decorations and factor > 0)
        assert(x >= 0 and x + 16*factor <= math.ceil(width/scale))
        assert(y >= 0 and y + 16*factor <= math.ceil(240/scale))
        equipment[#equipment+1] = {stack=stack, x=x}
    end
}
local player = {entity = {uuid = "local"}}
local function handle(kind)
    return {
        kind = kind,
        isReady = function() return ready[kind] end,
        getWidth = function() return 64 end,
        getHeight = function() return 64 end,
        release = function() end
    }
end
local world = {getNearestPlayerOrMob = function() return selected, 3.125 end}
local textures = {
    entity = function(e) return handle(e.uuid) end,
    head = function() return handle("face") end,
    cape = function() return handle("cape") end,
    elytra = function() return handle("wings") end,
    resource = function(path) return handle(path) end,
    item = function() error("equipment must use the native item renderer") end,
    clear = function() clears = clears + 1 end
}
local imgui = {
    getDisplaySize = function() return width, 480 end,
    calcTextSize = function(s) return #s * 7, 14 end,
    dl = {
        renderFilledRect = function() end,
        renderText = function(x, y, text) messages[text] = true end,
        pushClipRect = function() clipped = clipped + 1 end,
        popClipRect = function() clipped = clipped - 1 end,
        renderImage = function(icon, x, y, w, h)
            assert(icon.isReady() and x >= 0 and x+w <= width and y >= 0 and y+h <= 240)
            drawn[icon.kind] = true
            return true
        end
    }
}
package.loaded.player, package.loaded.world = player, world
package.loaded.imgui, package.loaded.textures = imgui, textures
function registerClientTick(fn) tick = fn end
function register2DRenderer(fn) extract = fn end
function registerImGuiRenderEvent(fn) render = fn end
dofile("tests/imgui26/nearest.lua")

local function frame()
    messages, drawn, equipment = {}, {}, {}
    extract(gui)
    render()
    assert(clipped == 0)
end

frame()
assert(messages["No other player or mob"])
selected = {uuid="other", identifier="minecraft:player", isAlive=true, name="Alex",
    health=15, maxHealth=20, x=1, y=2, z=3, mainHand={id="sword",count=1},
    activeEffects={{type="minecraft:speed"}}}
tick()
frame()
assert(messages.Alex and not drawn.face)
assert(#equipment == 1 and equipment[1].stack == selected.mainHand)
local slots = {"head", "chest", "legs", "feet", "mainHand", "offHand"}
for i, key in ipairs(slots) do
    selected[key] = {id="same_base_item", components={custom_model_data=i}}
end
local function checkEquipment()
    assert(#equipment == 6)
    for i, key in ipairs(slots) do
        assert(equipment[i].stack == selected[key])
        if i > 1 then assert(equipment[i].x > equipment[i-1].x) end
    end
end
ready = {face=true, other=true, cape=true, wings=true,
    ["minecraft:textures/mob_effect/speed.png"]=true}
frame()
checkEquipment()
assert(drawn.face and drawn.other and drawn.cape and drawn.wings)
assert(drawn["minecraft:textures/mob_effect/speed.png"])
for _, guiScale in ipairs({1, 2, 3, 4}) do
    scale = guiScale
    width = 941
    frame()
    checkEquipment()
end
width = 320
scale = 1
frame()
checkEquipment()
selected.head = nil
selected.mainHand = {id="same_base_item", components={custom_model_data=99}}
frame()
assert(#equipment == 5 and equipment[4].stack == selected.mainHand)
ready.cape = false
frame()
assert(not drawn.cape)
selected = {uuid="mob", identifier="minecraft:cow", isAlive=true, name="Cow",
    health=10, maxHealth=10, x=1, y=2, z=3, activeEffects={}}
ready.mob = true
tick()
frame()
assert(drawn.mob and not drawn.face and #equipment == 0 and clears == 1)
player.entity = nil
frame()
assert(not next(drawn) and clears == 2)
print("Nearest HUD callback tests passed")
