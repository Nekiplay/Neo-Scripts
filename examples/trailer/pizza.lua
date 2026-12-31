-- Common startup script. Install beside pizza.png in neoscripts/autostart/.
local content = require("content")
local pizza = content.createSettings({
    name = "Pizza",
    texture = "neoscripts/autostart/pizza.png",
    maxStackSize = 16
})
assert(content.registerFood("neoscripts:pizza", pizza))
