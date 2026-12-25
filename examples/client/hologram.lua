-- Set the anchor to a visible location in your world.
local x, y, z = 0.5, 65, 0.5
local imagePath = nil -- Set to a local PNG file to enable the image.
local yaw, pitch, roll = 45, 0, 0

registerWorldRenderer(function(r)
    -- Scale, spin speed (degrees/sec), bob height (blocks), yaw, pitch, roll (degrees).
    r.renderItemStack(x, y, z, "minecraft:diamond", 1, 0, 0, yaw, pitch, roll)

    -- Omit all three angles to face the camera. Angles are in degrees.
    r.renderText(x, y + 0.8, z, "Diamond", 1, 90, 230, 255, false, yaw, pitch, roll)
    if imagePath then
        r.renderImage(imagePath, x, y + 1.5, z, 1, 1, 1, 1, 0, 0, 0,
            255, 255, 255, 255, false, yaw, pitch, roll)
    end
end)
