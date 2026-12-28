local imgui = require("imgui")
local player = require("player")
local view = require("orbit_view")

--- @class OrbitTheme
--- @field cyan? number[] Highlight RGB in 0–255.
--- @field blue? number[] Glass RGB in 0–255.
--- @field lime? number[] Accent RGB in 0–255.
--- @field stars? boolean
--- @field motion? boolean
--- @field shaders? boolean
--- @field titleEffect? fun(time:number, accent:number[]):table|nil Center text shader factory.
--- @field sliceEffect? fun(time:number, accent:number[]):table|nil Slice text shader factory.
--- @field speed? number Animation multiplier in 0.25–2.
--- @field intensity? number Light strength in 0–1.

--- @class OrbitSlice
--- @field label string
--- @field icon? string|fun(x:number, y:number, size:number, rgb:number[], item:OrbitSlice)
--- @field disabled? boolean
--- @field children? OrbitSlice[] Right-click fan.
--- @field action? fun(menu:Orbit, item:OrbitSlice)
--- @field value? boolean|string Toggle state or active choice.
--- @field choices? string[] Cycles on left-click.
--- @field onChange? fun(nextValue:boolean|string, menu:Orbit, item:OrbitSlice)

--- @class OrbitOptions
--- @field items OrbitSlice[]
--- @field key? integer GLFW keyboard code. Defaults to O.
--- @field title? string
--- @field scale? number Radius multiplier in 0.7–1.3.
--- @field theme? OrbitTheme

--- @class Orbit
local Orbit = {}
Orbit.__index = Orbit

local tau, atan2 = math.pi * 2, math.atan2 or math.atan
local menus, captured = {}, {}
local active, guiWidth, guiHeight

local function numberIn(value, lo, hi, name)
    assert(type(value) == "number" and value >= lo and value <= hi,
        name .. " must be a number in [" .. lo .. ", " .. hi .. "]")
    return value
end

local function label(value, name)
    assert(type(value) == "string" and value:find("%S"), name .. " needs non-empty text")
    return value
end

local function array(list, name)
    assert(type(list) == "table" and #list > 0, name .. " needs at least one entry")
    local count = 0
    for key in pairs(list) do
        assert(type(key) == "number" and key >= 1 and key % 1 == 0, name .. " must be a list")
        count = count + 1
    end
    assert(count == #list, name .. " cannot have gaps")
    return count
end

local function validate(items, path, parents)
    assert(array(items, path) <= 10, path .. " supports up to 10 slices. Group extras in children.")
    assert(not parents[items], path .. " points back to an ancestor")
    parents[items] = true
    for i, item in ipairs(items) do
        local name = path .. "[" .. i .. "]"
        assert(type(item) == "table", name .. " must be a table")
        label(item.label, name .. ".label")
        assert(item.icon == nil or type(item.icon) == "string" or type(item.icon) == "function",
            name .. ".icon must be a name or drawing function")
        assert(item.disabled == nil or type(item.disabled) == "boolean", name .. ".disabled must be boolean")
        if item.children ~= nil then validate(item.children, name .. ".children", parents) end
        if item.choices ~= nil then
            local choices = name .. ".choices"
            array(item.choices, choices)
            if item.value == nil then item.value = item.choices[1] end
            local seen = {}
            for _, value in ipairs(item.choices) do
                label(value, choices)
                assert(not seen[value], choices .. " contains a duplicate")
                seen[value] = true
            end
            assert(seen[item.value], name .. ".value must match a choice")
        elseif item.value ~= nil then
            assert(type(item.value) == "boolean", name .. ".value needs a boolean or a choices list")
        end
        if item.value ~= nil then
            assert(item.action == nil, name .. " is a setting. Use onChange instead of action.")
            assert(item.onChange == nil or type(item.onChange) == "function", name .. ".onChange must be a function")
        else
            assert(item.onChange == nil, name .. ".onChange requires a setting")
            assert(type(item.action) == "function" or (item.action == nil and (item.children or item.disabled)),
                name .. " needs an action, value, choices or children")
        end
    end
    parents[items] = nil
end

--- Apply a partial theme. RGB triplets use the 0–255 range.
--- @param patch OrbitTheme Fields to update.
--- @return Orbit menu The updated menu.
function Orbit:setTheme(patch)
    assert(type(patch) == "table", "theme must be a table")
    local theme = {}
    for key, value in pairs(self.theme) do theme[key] = value end
    for key, value in pairs(patch) do
        if key == "cyan" or key == "blue" or key == "lime" then
            assert(array(value, key) == 3, key .. " needs {red, green, blue}")
            for _, channel in ipairs(value) do numberIn(channel, 0, 255, key) end
            theme[key] = {value[1], value[2], value[3]}
        elseif key == "stars" or key == "motion" or key == "shaders" then
            assert(type(value) == "boolean", key .. " must be boolean")
            theme[key] = value
        elseif key == "titleEffect" or key == "sliceEffect" then
            assert(type(value) == "function", key .. " must be a shader function")
            theme[key] = value
        elseif key == "intensity" then
            theme[key] = numberIn(value, 0, 1, key)
        elseif key == "speed" then
            theme[key] = numberIn(value, 0.25, 2, key)
        else
            error("Unknown Orbit theme option " .. tostring(key))
        end
    end
    self.theme = theme
    return self
end

--- Change the preferred radius. Fans shrink as needed to fit the display.
--- @param scale number Multiplier from 0.7 to 1.3.
--- @return Orbit menu The updated menu.
function Orbit:setScale(scale)
    self.scale = numberIn(scale, 0.7, 1.3, "scale")
    return self
end

--- Show a short message above the wheel for two seconds.
--- @param text string Message to display.
--- @return Orbit menu The updated menu.
function Orbit:notify(text)
    self.note, self.noteUntil = label(text, "note"), nil
    return self
end

--- Check whether this menu currently owns the cursor.
--- @return boolean open True while the menu is displayed.
function Orbit:isOpen()
    return active == self
end

local function inGame()
    return not player.inventory.isAnyScreenOpened() and player.entity ~= nil
end

--- Close the wheel. An open Minecraft screen retains its cursor.
--- @return boolean closed True if this wheel was open.
function Orbit:close()
    if not self:isOpen() then return false end
    active, self.model, self.pending, self.note = nil, nil, nil, nil
    if inGame() then player.input.ungrabMouse() end
    return true
end

--- Open at the root while in a world, leaving Minecraft screens alone.
--- @return boolean open True if the wheel is open.
function Orbit:open()
    if self:isOpen() then return true end
    if active or not inGame() or not player.input.grabMouse() then return false end
    active, self.lastTime, self.pending = self, nil, {}
    self.levels, self.radius = {{items = self.items}}, nil
    return true
end

local function truncate(menu, depth)
    for i = #menu.levels, depth + 1, -1 do menu.levels[i] = nil end
    menu.levels[depth].active = nil
    menu.model = nil
end

--- Collapse the last submenu or close the root.
--- @return boolean changed True when a level was removed.
function Orbit:back()
    if not self:isOpen() then return false end
    if #self.levels == 1 then return self:close() end
    truncate(self, #self.levels - 1)
    return true
end

local function selectSlice(menu, depth, index, button)
    local level = menu.levels[depth]
    local item = level.items[index]
    if item.disabled then return end
    if button == 1 or (not item.action and item.value == nil) then
        if not item.children then return end
        local expanded = level.active == index
        truncate(menu, depth)
        if not expanded then
            level.active = index
            menu.levels[depth + 1] = {items = item.children}
        end
    elseif button == 0 then
        table.insert(menu.pending, item)
    end
end

local function activate(menu, item)
    if item.disabled then return end
    if item.action then return item.action(menu, item) end
    local nextValue = not item.value
    if item.choices then
        for index, value in ipairs(item.choices) do
            if value == item.value then
                nextValue = item.choices[index % #item.choices + 1]
                break
            end
        end
    end
    if item.onChange then item.onChange(nextValue, menu, item) end
    item.value = nextValue
end

local function hit(model, x, y)
    local dx, dy = x - model.cx, y - model.cy
    local distance = math.sqrt(dx * dx + dy * dy)
    if distance < model.rings[1].inner then return nil, nil, true end
    for _, ring in ipairs(model.rings) do
        if distance >= ring.inner and distance < ring.outer then
            local angle = (atan2(dy, dx) - ring.start + ring.step / 2) % tau
            local index = math.floor(angle / ring.step) + 1
            local fraction = angle % ring.step
            if index <= #ring.items and fraction >= ring.gap / 2 and fraction < ring.step - ring.gap / 2 then
                return ring, index
            end
        end
    end
end

local function layout(menu, now, width, height)
    local dt = math.max(0, now - (menu.lastTime or now))
    menu.lastTime = now
    if menu.theme.motion then menu.time = menu.time + dt * menu.theme.speed end
    if menu.note then
        menu.noteUntil = menu.noteUntil or now + 2
        if now >= menu.noteUntil then menu.note = nil end
    end
    local model = {
        width = width, height = height, cx = width / 2, cy = height / 2, time = menu.time,
        title = menu.title, theme = menu.theme, rings = {}, note = menu.note
    }
    -- Keep at most three rings visible. Older levels remain reachable via the hub.
    local first = math.max(1, #menu.levels - 2)
    local span, extent = math.min(width, height), 1
    for depth = first, #menu.levels do
        local level = menu.levels[depth]
        level.opened = level.opened or now
        local elapsed = menu.theme.motion and math.min(1, (now - level.opened) / 0.18) or 1
        level.progress = 1 - (1 - elapsed)^3
        level.inner = depth == first and 0.36 or extent + 0.05
        if depth > first then extent = level.inner + 0.45 * math.max(0.01, level.progress) end
        level.outer = extent
    end
    local target = math.min(math.min(span * 0.28, 350) * menu.scale, span * 0.43 / extent)
    -- Fan and hit areas share the same animated boundaries, even during a resize.
    local previous = menu.radius or target * 0.87
    local radius = menu.theme.motion and math.min(target, target + (previous - target) * math.exp(-20 * dt)) or target
    menu.radius = radius
    local center = -math.pi / 2
    for depth = first, #menu.levels do
        local level = menu.levels[depth]
        local count = #level.items
        local outer, inner = level.outer * radius, level.inner * radius
        local step = depth == first and tau / count or 0.56 / (level.inner + 0.225)
        local start = depth == first and center or center - (count - 1) * step / 2
        local ring = {
            depth = depth, items = level.items, active = level.active, start = start, step = step,
            gap = math.min(step * 0.12, math.max(2, 0.018 * radius) / inner),
            outer = outer, inner = inner, progress = level.progress
        }
        table.insert(model.rings, ring)
        if level.active then center = start + (level.active - 1) * step end
    end
    model.progress = model.rings[1].progress
    local ring, index, hub = hit(model, imgui.getMousePos())
    model.hoverRing, model.hoverIndex, model.hub = ring, index, hub
    if ring then ring.hovered, model.hovered = index, ring.items[index] end
    return model
end

local function draw(menu)
    local width, height = imgui.getDisplaySize()
    if width <= 0 or height <= 0 then return end
    menu.model = layout(menu, imgui.getTime(), width, height)
    view.draw(menu.model)
end

local function bind()
    registerKeyEvent(function(key, action)
        if key < 32 then return end -- Mouse buttons also arrive through this event.
        if action ~= "Press" then
            if captured[key] then
                if action == "Release" then captured[key] = nil end
                return false
            end
            return
        end
        if active and not inGame() then
            active:close()
            return
        end
        if active then
            if key == 256 or key == active.key then active:close() end
        elseif not menus[key] or not menus[key]:open() then
            return
        end
        captured[key] = true
        return false
    end)

    -- Mouse events use GUI units. Hit testing and drawing both use ImGui display units.
    register2DRenderer(function(ctx)
        guiWidth, guiHeight = ctx.screenWidth, ctx.screenHeight
    end)

    registerMouseButtonEvent(function(button, action, x, y)
        if action == "Release" then
            if captured[button] then
                captured[button] = nil
                return false
            end
            return
        end
        if not active or not inGame() then return end
        captured[button] = true
        local model = active.model
        if model and action == "Press" and (button == 0 or button == 1) then
            local ring, index, hub
            if guiWidth and guiWidth > 0 and guiHeight > 0 then
                ring, index, hub = hit(model, x * model.width / guiWidth, y * model.height / guiHeight)
            else
                ring, index, hub = model.hoverRing, model.hoverIndex, model.hub
            end
            if hub then active:back()
            elseif ring then selectSlice(active, ring.depth, index, button) end
        end
        return false
    end)

    registerClientTick(function()
        local menu = active
        if not menu then return end
        if not inGame() then menu:close() return end
        if #menu.pending == 0 then return end
        for _, item in ipairs(menu.pending) do
            local ok, err = pcall(activate, menu, item)
            if not ok then
                print("Orbit " .. item.label .. " failed", err)
                menu:notify("Could not run " .. item.label)
            end
            if active ~= menu then return end
        end
        menu.pending = {}
    end)

    registerImGuiRenderEvent(function()
        if not active then return end
        if not inGame() then active:close() return end
        local menu = active
        local ok, err = pcall(draw, menu)
        if not ok then
            menu:close()
            print("Orbit closed after a drawing error", err)
        end
    end)

    registerUnloadCallback(function()
        if active then active:close() end
    end)
end

--- Create a wheel and bind it to a unique GLFW key. Slice values persist across opens.
--- @param options OrbitOptions Required items list and optional key, title, scale and theme.
--- @return Orbit menu New menu with open, close, back, isOpen, notify, setScale and setTheme.
function Orbit.new(options)
    assert(type(options) == "table", "Orbit.new expects a table")
    local key = numberIn(options.key or 79, 32, 348, "key")
    assert(key % 1 == 0 and key ~= 256 and not menus[key], "Use a free keyboard key other than Escape")
    validate(options.items, "items", {})
    local menu = setmetatable({
        title = label(options.title or "ORBIT", "title"), key = key, items = options.items, time = 0,
        theme = {
            cyan = {85, 222, 255}, blue = {7, 25, 66}, lime = {191, 247, 90},
            stars = true, motion = true, shaders = true, speed = 1, intensity = 1
        }
    }, Orbit)
    menu:setScale(options.scale or 1)
    menu:setTheme(options.theme or {})
    if not next(menus) then bind() end
    menus[key] = menu
    return menu
end

return Orbit
