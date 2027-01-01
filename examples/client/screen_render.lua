-- Load as a client script. Rename a chest to Hidden Shop in an anvil,
-- place it and open it. Its screen stays invisible until you close it with Esc.
-- Other chests remain visible. Input still works, so avoid clicking hidden slots.
-- Enable individual rules below to hide other interfaces.
local hideInventory = false
local hideAllContainers = false
local hiddenScreens = { CraftingScreen = false, FurnaceScreen = false, AnvilScreen = false }

local function beforeScreen(event)
    if hideInventory and event.inventory then return false end
    if hideAllContainers and event.container then return false end
    if hiddenScreens[event.screen] then return false end
    if event.chest and event.title == "Hidden Shop" then
        return false
    end
end

registerScreenRender(beforeScreen)
