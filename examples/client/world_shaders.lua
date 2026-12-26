-- Replace these paths with your own files. Relative paths start in the game directory.
local bindings = {
    hands   = "shaders/fire.gif",
    players = "shaders/photo.jpg",
    mobs    = "shaders/photo.jpg",
    items   = "shaders/metal.png",
    held    = "shaders/fire.gif", -- first-person held items
    third_person_held = "shaders/third-person.png",
    map     = "shaders/map.png",
    ground  = "shaders/metal.png",
    sky     = "shaders/sky.png",
}

-- Each binding lasts one world frame. Remove a row to stop requesting that effect.
-- A living Lua entity overrides players/mobs. first-person held, third-person held,
-- map and ground targets have their own image bindings.
-- For sky, "cross" expects a horizontal cube net with four columns and three rows.
--         up
--   left  front  right  back
--         down
-- "repeat" puts the same picture on all six faces. "auto" uses cross for 4:3.
local failed = {}
registerWorldRenderer(function(ctx)
    for target, path in pairs(bindings) do
        if not failed[target] then
            local ok, reason = ctx.renderShader(target, {source = path})
            if not ok then
                print(target .. " shader failed for " .. path .. " (" .. reason .. ")")
                failed[target] = true
            end
        end
    end
    -- With a living entity from your script you can also call
    -- ctx.renderShader(entity, {source = "shaders/special.gif"})
end)
