-- Положите изображения в папку shaders в каталоге игры.
-- Удалите строку из textures, чтобы оставить стандартную текстуру этой категории.
local textures = {
    player_armor = "shaders/player_armor.png",
    horse_armor = "shaders/horse_armor.gif",
    saddle = "shaders/saddle.png"
}

local conditions = {
    -- Раскомментируйте, чтобы менять только алмазный нагрудник живого игрока.
    -- player_armor = function(stack, owner)
    --     return stack.identifier == "minecraft:diamond_chestplate" and owner.health > 0
    -- end
}

local errors = {}
registerWorldRenderer(function(ctx)
    for target, path in pairs(textures) do
        local ok, err = ctx.renderShader(target, {source = path, condition = conditions[target]})
        if not ok and errors[target] ~= err then
            print(target .. " (" .. path .. ") " .. tostring(err))
        end
        errors[target] = err
    end
end)
