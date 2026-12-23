-- Right-click the air with a compass. Only the player holding it hears the chime.
registerUseItemCallback(function(event)
    if event.hand ~= "MAIN_HAND" or not event.item then return end
    if event.item.identifier ~= "minecraft:compass" then return end

    event.world.playSoundFor(event.player, "minecraft:block.note_block.chime", 80, 1.2)
end)
