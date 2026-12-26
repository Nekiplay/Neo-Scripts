-- Укажите свои шесть файлов в папке shaders в каталоге игры.
local sky = {
    source = {
        left  = "shaders/left.png",
        front = "shaders/front.png",
        right = "shaders/right.png",
        back  = "shaders/back.png",
        up    = "shaders/up.png",
        down  = "shaders/down.png"
    }
}

registerWorldRenderer(function(ctx)
    assert(ctx.renderShader("sky", sky))
end)
