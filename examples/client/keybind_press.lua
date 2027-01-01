-- Load in a world. Press the bound Drop key (default Q) with no GUI open.
-- The console shows the binding and the item stays in your hand.
local function preventDrop(e)
    if e.name == "key.drop" and not e.screen then
        print("Blocked " .. e.name .. " (" .. e.key .. ")")
        return false
    end
end
onKeybindPress(preventDrop)
-- unregisterKeybindPress(preventDrop)
