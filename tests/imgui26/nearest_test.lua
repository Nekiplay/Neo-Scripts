-- Run from the repository root, outside Minecraft.
local tick, render, selected, width, clipped, clears = nil, nil, nil, 900, 0, 0
local drawn, messages, ready = {}, {}, {}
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
    item = function(stack) return handle(stack.id) end,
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
function registerImGuiRenderEvent(fn) render = fn end
dofile("tests/imgui26/nearest.lua")

local function frame()
    messages, drawn = {}, {}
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
ready = {face=true, other=true, sword=true, cape=true, wings=true,
    ["minecraft:textures/mob_effect/speed.png"]=true}
frame()
assert(drawn.face and drawn.other and drawn.sword and drawn.cape and drawn.wings)
assert(drawn["minecraft:textures/mob_effect/speed.png"])
width = 320
frame()
ready.cape = false
frame()
assert(not drawn.cape)
selected = {uuid="mob", identifier="minecraft:cow", isAlive=true, name="Cow",
    health=10, maxHealth=10, x=1, y=2, z=3, activeEffects={}}
ready.mob = true
tick()
frame()
assert(drawn.mob and not drawn.face and not drawn.sword and clears == 1)
player.entity = nil
frame()
assert(not next(drawn) and clears == 2)
print("Nearest HUD callback tests passed")
