-- Load this client script and put an item in hotbar slot 1.
-- The card in the upper left is drawn entirely by the callback.
local inventory = require("player").inventory
register2DRenderer(function(r)
    local stack = inventory.getStack(0)
    if not stack then return end
    r.renderTooltip(10, 10, stack, {
        maxWidth = 144,
        draw = function(t)
            local x, y = t.x, t.y
            local n = math.min(#t.lines, 5)
            local h = math.max(44, 14 + n*t.lineHeight)
            r.renderRect(x, y, 196, h, 12, 21, 37, 245)
            r.renderRect(x, y, 2, h, 90, 237, 199, 255)
            r.renderItemStack(x+7, y+6, stack, 2, nil, false)
            for i=1,n do
                t.lines[i].draw(x+44, y+7+(i-1)*t.lineHeight, i == 1)
            end
        end
    })
end)
