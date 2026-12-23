-- Standalone Neo Scripts client script. Requires Baritone.
-- Press F8 to inspect the current state without starting or stopping a task.
local API = luajava.bindClass("baritone.api.BaritoneAPI")
local SettingsUtil = luajava.bindClass("baritone.api.utils.SettingsUtil")
local primary = API:getProvider():getPrimaryBaritone()
local settings = API:getSettings()
local Map = luajava.bindClass("java.util.Map")
local mine = primary:getMineProcess()
local path = primary:getPathingBehavior()

-- LuaJ Java methods need a receiver. Accept both obj.method() and obj:method().
local function proxy(target, properties, read, write)
    return setmetatable(properties, {
        __index = function(self, key)
            if read then
                local value = read(key)
                if value ~= nil then return value end
            end
            local member = target[key]
            if type(member) ~= "function" then return member end
            return function(...)
                if select(1, ...) == self then
                    return member(target, select(2, ...))
                end
                return member(target, ...)
            end
        end,
        __newindex = write
    })
end

local options = proxy(settings, {}, function(key)
    local setting = Map.get(settings.byLowerName, string.lower(key))
    if setting then return setting.value end
end, function(_, key, value)
    local name = string.lower(key)
    local setting = Map.get(settings.byLowerName, name)
    if not setting then
        settings[key] = value
    elseif type(value) == "number" then
        -- Setting<T>.value is erased to Object. Let Baritone box the correct number type.
        SettingsUtil:parseAndApply(settings, name, tostring(value))
    else
        setting.value = value
    end
end)

local mining = proxy(mine, {}, function(key)
    if key == "isActive" then return mine:isActive() end
    if key == "isTemporary" then return mine:isTemporary() end
end)

local pathing = proxy(path, {}, function(key)
    if key == "isPathing" then return path:isPathing() end
    if key == "inProgress" then return path:getInProgress():isPresent() end
end)

local baritone = proxy(primary, {
    settings = options,
    miningbehavior = mining,
    mining_behavior = mining,
    pathingbehavior = pathing,
    pathing_behavior = pathing
})

function baritone.execute(command, argument)
    if command == baritone then command = argument end
    if command == nil then command = "stop" end
    primary:getCommandManager():execute(command)
    return true
end
baritone.executeCommand = baritone.execute

-- Add your own logic here, for example:
-- baritone.settings.allowBreak = false
-- baritone.execute("goto 100 64 200")
-- baritone.executeCommand("stop")
registerKeyEvent(function(key, action)
    if key ~= 297 or action ~= "Press" then return end
    print(("Baritone: mining=%s, pathing=%s, calculating=%s"):format(
        tostring(baritone.mining_behavior.isActive),
        tostring(baritone.pathing_behavior.isPathing),
        tostring(baritone.pathing_behavior.inProgress)))
end)
