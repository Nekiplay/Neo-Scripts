-- Run from the repository root with lua integration-tests/orbit/check.lua or Check.java.
package.path = "examples/client/?.lua;" .. package.path
local key, mouse, tick, render, hud, unload
function registerKeyEvent(fn) key = fn end
function registerMouseButtonEvent(fn) mouse = fn end
function registerClientTick(fn) tick = fn end
function registerImGuiRenderEvent(fn) render = fn end
function register2DRenderer(fn) hud = fn end
function registerUnloadCallback(fn) unload = fn end

local width, height, mx, my, now = 1920, 1080, 10, 10, 0
local model, screen, cursor, fail
local position = {x = 0, y = 55, z = 0}
package.loaded.player = {
    entity = {},
    getPos = function() return position end,
    getRotation = function() return {yaw = -180} end,
    inventory = {isAnyScreenOpened = function() return screen end},
    input = {
        grabMouse = function() assert(not screen) cursor = true return true end,
        ungrabMouse = function() assert(not screen) cursor = false end
    }
}
local shaders, glyphs, quads = 0, 0, 0
local function noOp() end
package.loaded.imgui = {
    calcTextSize = function(text, _, _, size) return #text * size * 0.5, size end,
    dl = {
        renderCircle = noOp, renderFilledCircle = noOp, renderLine = noOp, renderFilledRect = noOp,
        renderFilledQuad = function() quads = quads + 1 end,
        renderPolyline = function(points) assert(points[1].x and points[1].y) end,
        renderShader = function(source, x, y, w, h, options)
            assert(source:find("#version") and w > 0 and h > 0 and options.under)
            shaders = shaders + 1
            return true
        end,
        renderText = function(x, y, text, r, g, b, a, effect, size)
            assert(x >= 0 and x < width and y >= 0 and y < height and size > 0)
            if effect then
                assert(effect.source:find("InSampler"))
                glyphs = glyphs + 1
            end
        end
    },
    getTime = function() return now end,
    getDisplaySize = function() return width, height end,
    getMousePos = function() return mx, my end
}
local view = require("orbit_view")
package.loaded.orbit_view = {draw = function(m)
    shaders, glyphs, quads = 0, 0, 0
    view.draw(m)
    if fail then error("test failure") end
    model = m
end}

local function frame()
    now, model = now + 0.1, nil
    hud({screenWidth = width / 3, screenHeight = height / 3})
    render()
    assert(model, "expected open menu")
    assert(model.cx == width/2 and model.cy == height/2)
    assert(model.rings[#model.rings].outer < math.min(width, height) / 2)
end

local function click(button, level, index)
    if level then
        frame()
        frame()
        local ring = model.rings[level]
        local angle = ring.start + (index - 1) * ring.step
        local distance = (ring.inner + ring.outer) / 2
        mx, my = model.cx + distance * math.cos(angle), model.cy + distance * math.sin(angle)
        frame()
        assert(model.hovered == ring.items[index])
    else
        mx, my = model.cx, model.cy
    end
    assert(mouse(button, "Press", math.floor(mx / 3), math.floor(my / 3)) == false)
    assert(mouse(button, "Release", 0, 0) == false)
    tick()
    frame()
end

local Orbit = require("orbit")
local function rejected(opts)
    local ok = pcall(Orbit.new, opts)
    assert(not ok, "accepted invalid configuration")
end
local cycle = {{label = "Cycle"}}
cycle[1].children = cycle
rejected({items = cycle})
rejected({items = {}})
rejected({items = {{label = "Empty"}}})
rejected({items = {{label = "Duplicate", choices = {"a", "a"}}}})
rejected({items = {{label = "x", value = false}}, theme = {blue = {1, 2, 256}}})
rejected({items = {{label = "x", value = false}}, scale = 0/0})

dofile("examples/client/orbit_demo.lua")
screen = true
assert(key(79, "Press") == nil and not cursor)
screen = false
assert(key(79, "Press") == false and cursor)
assert(key(79, "Repeat") == false and cursor)
assert(key(79, "Release") == false and cursor)
assert(key(87, "Release") == nil) -- Held before opening, so Minecraft needs this release.
frame()
assert(#model.rings == 1 and #model.rings[1].items == 6)
assert(shaders == 2 and glyphs >= 7 and quads == 0)
click(0, 1, 1)
assert(not model.theme.stars)
click(0, 1, 2)
local stopped = model.time
frame()
assert(model.time == stopped)
click(0, 1, 2)
assert(model.time > stopped)
click(1, 1, 2)
click(0, 2, 1)
assert(model.theme.speed == 2)
click(1, 1, 2)
assert(#model.rings == 1)
click(0, 1, 3)
assert(model.note:find("Saved"))
position.x = 5
click(1, 1, 3)
click(0, 2, 2)
assert(model.note:find("5.0 blocks"))
click(0, 1, 4)
assert(model.note:find("000   /   N"))
click(1, 1, 6)
local root, fan = model.rings[1], model.rings[2]
assert(root.active == 6 and math.abs(root.start + root.step * 5 - (fan.start + fan.step)) < 0.0001)
click(0, 2, 1)
assert(not model.theme.shaders)
assert(shaders == 0 and glyphs == 0 and quads > 0)
click(1, 2, 2)
assert(#model.rings == 3)
width, height = 600, 800
frame()
click(0, 3, 3)
assert(model.theme.cyan[1] == 83)
click(0)
assert(#model.rings == 2)
click(0)
assert(#model.rings == 1)
local radius = model.rings[1].outer
click(0, 1, 5)
assert(model.rings[1].outer > radius)
assert(key(256, "Press") == false and not cursor)
assert(key(256, "Repeat") == false and key(256, "Release") == false)
assert(mouse(0, "Press", 0, 0) == nil)

local report, errors = print, {}
print = function(message) errors[#errors + 1] = message end
local items = {{label = "Leaf", value = false}}
for i = 1, 5 do items = {{label = "Level " .. i, children = items}} end
items[2] = {label = "Off", value = false, disabled = true}
items[3] = {label = "Error", value = false, onChange = function() error("expected error") end}
local menu = Orbit.new({key = 80, items = items})
rejected({key = 80, items = items})
local custom = 0
menu:setTheme({titleEffect = function(time, accent)
    assert(type(time) == "number" and #accent == 3)
    custom = custom + 1
end, sliceEffect = function() return nil end})
assert(menu:open() and menu:isOpen())
frame()
assert(custom == 1 and glyphs == 0)
click(0, 1, 2)
assert(not items[2].value)
click(0, 1, 3)
assert(not items[3].value and model.note:find("Could not run"))
for i = 1, 5 do
    click(1, #model.rings, 1)
    assert(#model.rings == math.min(i + 1, 3))
end
click(0, 3, 1)
assert(model.rings[3].items[1].value)
for i = 1, 5 do click(0) end
assert(#model.rings == 1 and menu:back() and not cursor)
assert(menu:open())
screen = true
tick()
assert(not menu:isOpen() and cursor)
screen, cursor = false, false
assert(menu:open())
fail = true
render()
assert(not menu:isOpen() and not cursor)
assert(menu:open())
unload()
assert(not cursor)
print = report
assert(#errors == 2 and errors[1]:find("Error failed") and errors[2]:find("drawing error"))
print("Orbit controls passed")
