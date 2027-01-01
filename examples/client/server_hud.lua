-- Load as a client script in a world. Check the script log for fonts and textures.
-- Disable other scripts that hide these HUD layers while identifying the source.
-- Set stripIcons to false for diagnosis only. Replace the sample IDs with logged IDs.
local stripIcons = true
local mutedFonts = { ["example:map"] = true }
local mutedTextures = { ["example:textures/misc/map.png"] = true }
local logged = {}
local function report(key)
    if logged[key] then return end
    logged[key] = true
    print("[HUD] " .. key)
end

onHudText(function(e)
    for _, part in ipairs(e.parts) do
        report(e.source .. " " .. part.font .. (part.privateUse and " [icons]" or ""))
        if mutedFonts[part.font] then
            part.message = ""
        elseif stripIcons and part.privateUse then
            part.message = part.withoutPrivateUse
        end
    end
    -- To replace or hide a whole message instead, return a string or false.
    -- if e.source == "actionbar" then return "My status" end
end)

onHudTexture(function(e)
    report("texture " .. e.id)
    if mutedTextures[e.id] then
        -- Optional custom replacement in the top right:
        -- e.renderer.renderText(e.renderer.screenWidth-55, 8, "MAP OFF", 95, 235, 205, 255, true)
        return false
    end
end)
