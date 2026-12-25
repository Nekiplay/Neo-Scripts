-- Angles in radians, clockwise from the right. Colors are RGBA (0..255).
-- renderRing(x, y, outerRadius, innerRadius, r, g, b, a)
-- renderArc(x, y, outerRadius, innerRadius, start, finish, r, g, b, a)
-- renderArcStroke(x, y, outerRadius, thickness, start, finish, r, g, b, a)
-- renderSector(x, y, radius, start, finish, r, g, b, a)
register2DRenderer(function(r)
    local x, y = math.floor(r.screenWidth / 2), math.floor(r.screenHeight / 2)
    local step = math.pi / 4
    local dx, dy = r.mouseX - x, r.mouseY - y
    local distance = math.sqrt(dx * dx + dy * dy)
    local selected
    if distance >= 39 and distance <= 94 then
        selected = math.floor((math.atan2(dy, dx) + math.pi / 2) / step + 0.5) % 8 + 1
    end
    r.renderRing(x, y, 35, 33, 130, 200, 255, 180)
    for i = 1, 8 do
        local angle = -math.pi / 2 + (i - 1) * step
        local first, last = angle - step / 2 + 0.025, angle + step / 2 - 0.025
        if i == selected then
            r.renderArc(x, y, 89, 39, first, last, 37, 104, 162, 235)
            r.renderArcStroke(x, y, 94, 3, first, last, 116, 225, 255, 255)
            r.renderSector(x, y, 29, first, last, 116, 225, 255, 150)
        else
            r.renderArc(x, y, 85, 39, first, last, 19, 28, 44, 220)
        end
        r.renderCircle(math.floor(x + 62 * math.cos(angle) + 0.5),
            math.floor(y + 62 * math.sin(angle) + 0.5), 3, 230, 245, 255, 255)
    end
end)
