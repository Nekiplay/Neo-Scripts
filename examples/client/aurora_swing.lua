-- Load this client script in first person. Swing a sword, then try an empty slot.
-- Timings are visual game ticks (20 per second). Change either independently.
local slashTicks, punchTicks = 9, 6

local function ease(t, start, finish)
    local x = math.max(0, math.min(1, (t-start)/(finish-start)))
    return x*x*(3-2*x)
end

-- Turn around the grip, keeping the wrist near the lower corner of the screen.
local function wrist(e, side, pitch, yaw, roll, size)
    local x = 0.53*side
    e.translate(x, -0.5, -0.72)
    e.rotate(pitch, side*yaw, side*roll)
    e.scale(size)
    e.translate(-x, 0.5, 0.72)
end

local function slash(e, side, t)
    -- Raise the blade, cut across the center, then settle back into guard.
    local lift = ease(t,0,0.22) - ease(t,0.22,0.50)
    local cut = ease(t,0.22,0.52) - ease(t,0.56,1)
    local reach = ease(t,0.17,0.40) - ease(t,0.43,0.90)
    local arc = math.sin(math.pi*ease(t,0.22,0.52))
    e.translate(side*(-0.055 + 0.10*lift - 0.51*cut),
                0.025 + 0.12*lift + 0.11*arc - 0.10*cut,
                0.04*lift - 0.26*reach)
    wrist(e,side, 14*lift-46*cut, -14*lift+26*reach,
          6-28*lift+59*cut, 0.95+0.07*reach)
end

local function punch(e, side, t)
    local windup = ease(t,0,0.18) - ease(t,0.18,0.36)
    local jab = ease(t,0.16,0.39) - ease(t,0.44,0.86)
    local recoil = ease(t,0.60,0.84) - ease(t,0.84,1)
    e.translate(side*(-0.025 - 0.27*jab + 0.035*recoil),
                -0.045*windup + 0.13*jab - 0.025*recoil,
                0.06*windup - 0.43*jab + 0.035*recoil)
    wrist(e,side, 8*windup-18*jab, 12*jab, 23*jab-4*recoil, 1)
end

onHandRender(function(e)
    -- Leave eating, blocking, drawing a bow and other use animations alone.
    if e.using then return end
    local side = e.side == "right" and 1 or -1
    local t = e.setSwingDuration(e.empty and punchTicks or slashTicks)
    e.swing = 0 -- Replace the vanilla swing while retaining the equip animation.
    if e.empty then punch(e,side,t) else slash(e,side,t) end
end)
