-- Texture for items held by other players, including shield and head special models.
-- This target is independent from the first-person "held" target.
local texture = "shaders/third_person_items.png"

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("third_person_held", {source = texture})
    if not ok then error(err) end
end)
