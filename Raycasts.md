# Client raycasts (Fabric and NeoForge)

```lua
for _, row in ipairs(player.getVisibleEntities(2.99)) do
    for _, hit in ipairs(row.angles) do
        print(row.entity, hit.location, hit.distance, hit.yaw, hit.pitch)
    end
end

local nearby = player.getReachableEntities()
if nearby[1] then
    local points = {}
    for i, hit in ipairs(nearby[1].angles) do
        points[i] = hit.location
    end
    local query = {points = points, range = 6}
    local indices = world.raycastVisiblePoints(query)
    local first = world.raycastFirstVisiblePoint(query)
    if first then print(points[first]) end
end
```

Entity queries default to the smaller of 2.99 and the player entity interaction range. Block queries default to the player block interaction range. All five accept an optional final distance in blocks, capped at 128. This only changes the scan range. Long scans can be expensive. Each row contains a LuaEntity and a nonempty angles array. getReachableEntities stops at the first successful direction per entity. getVisibleEntities tests the closest point and a 3 x 3 x 3 grid using mouse sensitivity rounding. Narrow openings may be missed. Both entity lists are sorted nearest first by distance from the player's eyes to the closest point on each bounding box.

World queries accept a dense array of vectors or {x=..., y=..., z=...} tables. Optional start defaults to the player's eyes. Range defaults to 128 blocks and is capped at 128. Only block outlines obstruct rays. Fluids and entities are ignored. A hit at the endpoint counts as visible. Results are original one-based indices in input order. The first-match call returns nil if no point qualifies.
```lua
player.getVisibleEntities(6)
player.getReachableEntities(5)
player.getVisibleBlocks(7)
player.getVisibleBlocksFromIdentifier("minecraft:stone", 8)
player.getVisibleBlocksFromIdentifiers({"minecraft:stone", "minecraft:dirt"}, 9)
```
