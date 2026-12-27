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

-- Stand about 10 blocks south (+Z) of the anchor and look north.
local creator = require("creator")
local x, y, z = 0.5, 65, 0.5
local throughWalls = false
local imagePath = nil -- e.g. "screenshots/test.png", relative to the game directory
local testShader = false -- tint the entire world blue

-- Named coordinates also work with the older renderQuad and renderLinesFromPoints.
local function p(dx, dy, dz)
    return {x = x + dx, y = y + dy, z = z + (dz or 0)}
end

local box = creator.createBox(x-5.5, y, z-0.5, x-4.5, y+1, z+0.5)
local triangle = {p(-5.8, 2.5), p(-4.2, 2.5), p(-5, 3.9)}
local diamond = {p(-3.3, 3.2), p(-2.5, 2.5), p(-1.7, 3.2), p(-2.5, 3.9)}
local pentagon = {p(-0.5, 2.5), p(0.5, 2.5), p(0.8, 3.4), p(0, 3.9), p(-0.8, 3.4)}
local panel = {p(1.7, 2.5), p(3.3, 2.5), p(3.1, 3.9), p(1.9, 3.9)}
local zigzag = {p(4.2, 2.6), p(4.7, 3.8), p(5.3, 2.6), p(5.8, 3.8)}
local a, b, c = p(-1, 0), p(0, 3), p(1, 0)
local d, e, f, g = p(-3.4, 5), p(-2.8, 7), p(-2.2, 4), p(-1.6, 6)
local labels = {
    {"Box", "Cylinder", "Quadratic", "Sphere", "Circle"},
    {"Triangle", "Diamond", "Polygon", "Quad", "Lines"},
    {"Ellipse", "Cubic", "Item", "Block", imagePath and "Image" or "PNG disabled"}
}
local tint = [[#version 330
uniform sampler2D InSampler;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec4 scene = texture(InSampler, texCoord);
    fragColor = vec4(scene.rgb * vec3(0.65, 0.85, 1.0), scene.a);
}
]]

registerWorldRenderer(function(r)
    local walls = throughWalls
    for row, names in ipairs(labels) do
        for col, name in ipairs(names) do
            r.renderText(x + (col-3)*2.5, y + 1.9 + (row-1)*2.5, z, name, 0.8, 225, 240, 255, walls)
        end
    end

    -- Solids and horizontal shapes. Pitch 90 lays the hexagon flat.
    r.renderFilled(box, 94, 206, 255, 90, walls)
    r.renderOutline(box, 94, 206, 255, 255, 2, walls)
    r.renderCylinder(x-2.5, y, z, 0.55, 1.3, 32, 255, 170, 80, 190, walls)
    r.renderNgonFilled(x, y, z, 1, 6, 0, 90, 0, 94, 206, 255, 95, walls)
    r.renderNgon(x, y, z, 1, 6, 0, 90, 0, 94, 206, 255, 255, 3, walls)
    r.renderBezierQuadratic(a, b, c, 255, 190, 90, 255, 3, walls)
    r.renderLine(a, c, 255, 190, 90, 255, 2, walls)
    r.renderSphere(x+2.5, y+0.75, z, 0.7, 32, 16, 166, 120, 255, 180, walls)
    r.renderFilledCircle(x+5, y+0.5, z, 0.82, 48, 70, 235, 180, 125, walls)
    r.renderOutlineCircle(x+5, y+0.5, z, 0.85, 48, 0.05, 70, 235, 180, 255, walls)

    -- Vertical faces, closed paths and open lines.
    r.renderTriangleFilled(triangle[1], triangle[2], triangle[3], 255, 170, 80, 125, walls)
    r.renderTriangle(triangle[1], triangle[2], triangle[3], 255, 170, 80, 255, 3, walls)
    r.renderQuadFilled(diamond[1], diamond[2], diamond[3], diamond[4], 94, 206, 255, 125, walls)
    r.renderOutlineQuad(diamond[1], diamond[2], diamond[3], diamond[4], 94, 206, 255, 255, 3, walls)
    r.renderConvexPolyFilled(pentagon, 70, 235, 180, 125, walls)
    r.renderPolyline(pentagon, 70, 235, 180, 255, 3, walls, true)
    r.renderQuad(panel, 166, 120, 255, 210, walls)
    r.renderLinesFromPoints(zigzag, 255, 190, 90, 255, 3, walls)
    r.renderLineFromCursor(x+5.8, y+3.8, z, 255, 190, 90, 140, 1)

    -- Tilted ellipse, cubic curve and holograms.
    r.renderEllipseFilled(x-5, y+5.6, z, 0.9, 0.5, 0, 0, 25, 94, 206, 255, 110, walls)
    r.renderEllipse(x-5, y+5.6, z, 0.9, 0.5, 0, 0, 25, 94, 206, 255, 255, 3, walls)
    r.renderBezierCubic(d, e, f, g, 70, 235, 180, 255, 3, walls)
    r.renderItemStack(x, y+5.6, z, "minecraft:diamond", 1, 45, 0.1)
    -- Block state ID 1 is stone. Hologram alpha is a multiplier (0..1).
    r.renderHologramBlock(math.floor(x+2.5), math.floor(y+5), math.floor(z), 1, 0.65)
    if imagePath then
        r.renderImage(imagePath, x+5, y+5.6, z, 1.4, 1.4, 1, 1, 0, 0, 0, 255, 255, 255, 255, walls)
    end
    if testShader then
        local ok, reason = r.renderShader("world", {source = tint})
        if not ok then
            print("World shader failed: " .. tostring(reason))
            testShader = false
        end
    end
end)
