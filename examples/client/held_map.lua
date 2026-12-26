-- Replaces the paper plane of a held map. Its map contents render over this texture.
local texture = "shaders/map_frame.png"

registerWorldRenderer(function(ctx)
    local ok, err = ctx.renderShader("map", {source = texture})
    if not ok then error(err) end
end)
