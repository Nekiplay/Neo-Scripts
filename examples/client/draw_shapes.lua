-- Points can be passed as x,y (world: x,y,z), vectors or coordinate tables.
-- Polyline and ConvexPolyFilled take a list of points.
-- After geometry: R,G,B,A (0..255), width (outlines only), throughWalls (world only).
-- Polyline accepts one more boolean to close the path.
register2DRenderer(function(r)
    local x, y = 70, 65
    -- Ellipse: center, radii, rotation in degrees.
    r.renderEllipseFilled(x, y, 46, 26, -20, 15, 32, 60, 220)
    r.renderEllipse(x, y, 46, 26, -20, 94, 206, 255, 255, 2)
    -- Ngon: center, radius, sides, rotation in degrees.
    r.renderNgonFilled(x, y, 19, 6, 30, 94, 206, 255, 255)
    r.renderTriangle(64, 56, 79, 65, 64, 74, 15, 32, 60, 255, 2)
    r.renderBezierCubic(22, 107, 55, 75, 85, 139, 118, 107, 94, 206, 255, 255, 2)
    r.renderPolyline({{22, 120}, {70, 130}, {118, 120}}, 190, 220, 255, 255, 2, false)
end)

-- Move this anchor to a visible spot in your world.
local x, y, z = 0.5, 65, 0.5
registerWorldRenderer(function(r)
    -- World ellipses and ngons use yaw, pitch, roll in degrees. Pitch 90 lays them flat.
    r.renderNgon(x, y, z, 1, 6, 0, 90, 0, 94, 206, 255, 255, 3, false)
    r.renderEllipseFilled(x, y, z, 0.8, 0.5, 0, 90, 0, 94, 206, 255, 110, false)
    local a, b, c = {x-1, y, z}, {x, y+3, z}, {x+1, y, z}
    r.renderBezierQuadratic(a, b, c, 255, 190, 90, 255, 3, false)
    r.renderLine(a, c, 255, 190, 90, 255, 2, false)
end)
