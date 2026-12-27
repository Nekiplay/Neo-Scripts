package com.nekiplay.neoscripts.client.features.lua.objects

import com.nekiplay.neoscripts.client.features.lua.currentClient
import com.nekiplay.neoscripts.client.utils.RaycastUtils
import com.nekiplay.neoscripts.client.utils.aiming.RotationManager
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.*
import org.luaj.vm2.*
import org.luaj.vm2.lib.OneArgFunction
import kotlin.math.atan2

internal class VisibleEntities(private val firstOnly: Boolean) : OneArgFunction() {
    override fun call(arg: LuaValue): LuaValue {
        val result = LuaTable()
        val player = currentClient?.player ?: return result
        val level = currentClient?.level ?: return result
        val eye = player.eyePosition
        val reach = arg.optdouble(minOf(2.99, player.entityInteractionRange())).coerceAtMost(128.0)
        if (!reach.isFinite() || reach <= 0) return result
        val baseYaw = RotationManager.getCurrentYaw()
        val basePitch = RotationManager.getCurrentPitch()
        val fractions = doubleArrayOf(0.5, 0.05, 0.95)
        val nearby = level.getEntities(player, AABB(eye, eye).inflate(reach)) {
            !it.isSpectator && it.isPickable && it.isAlive
        }
        val rows = mutableListOf<Pair<Double, LuaTable>>()
        for (entity in nearby) {
            val box = entity.boundingBox
            val nearest = Vec3(eye.x.coerceIn(box.minX, box.maxX),
                eye.y.coerceIn(box.minY, box.maxY), eye.z.coerceIn(box.minZ, box.maxZ))
            if (eye.distanceToSqr(nearest) > reach * reach) continue
            val angles = LuaTable()
            val seen = HashSet<Pair<Float, Float>>()
            var hits = 0
            fun sample(target: Vec3): Boolean {
                val d = target.subtract(eye)
                val yaw = RotationManager.fixedYaw(Math.toDegrees(atan2(-d.x, d.z)).toFloat(), baseYaw)
                val pitch = RotationManager.fixedPitch(Math.toDegrees(atan2(-d.y, d.horizontalDistance())).toFloat(), basePitch)
                if (!seen.add(yaw to pitch)) return false
                val hit = RaycastUtils.findCrosshairTarget(player, eye, yaw, pitch, reach, reach)
                if (hit !is EntityHitResult || hit.entity !== entity || eye.distanceToSqr(hit.location) > reach * reach) return false
                val point = LuaTable()
                point.set("yaw", valueOf(yaw.toDouble()))
                point.set("pitch", valueOf(pitch.toDouble()))
                point.set("location", LuaVector3d(hit.location))
                point.set("distance", valueOf(eye.distanceTo(hit.location)))
                angles.set(++hits, point)
                return true
            }
            if (!sample(nearest) || !firstOnly) {
                grid@ for (y in fractions) for (x in fractions) for (z in fractions) {
                    val target = Vec3(box.minX + x * box.xsize, box.minY + y * box.ysize, box.minZ + z * box.zsize)
                    if (sample(target) && firstOnly) break@grid
                }
            }
            if (hits == 0) continue
            val row = LuaTable()
            row.set("entity", LuaEntity(entity))
            row.set("angles", angles)
            rows.add(eye.distanceToSqr(nearest) to row)
        }
        rows.sortBy { it.first }
        rows.forEachIndexed { index, row -> result.set(index + 1, row.second) }
        return result
    }
}

internal class VisiblePoints(private val firstOnly: Boolean) : OneArgFunction() {
    private fun vector(v: LuaValue): Vec3 = (v as? LuaVector3d)?.location ?:
        Vec3(v.get("x").checkdouble(), v.get("y").checkdouble(), v.get("z").checkdouble())

    override fun call(arg: LuaValue): LuaValue {
        val result = LuaTable()
        val empty = if (firstOnly) NIL else result
        val player = currentClient?.player ?: return empty
        val level = currentClient?.level ?: return empty
        val start = arg.get("start").let { if (it.isnil()) player.eyePosition else vector(it) }
        val points = arg.get("points").checktable()
        val range = arg.get("range").optdouble(128.0).coerceIn(0.0, 128.0)
        if (!start.lengthSqr().isFinite() || !range.isFinite()) return empty
        var count = 0
        for (i in 1..points.length()) {
            val end = vector(points.get(i))
            val distance = start.distanceToSqr(end)
            if (!distance.isFinite() || distance > range * range) continue
            val hit = level.clip(ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player))
            if (hit.type != HitResult.Type.MISS && hit.location.distanceToSqr(end) > 1e-10) continue
            if (firstOnly) return valueOf(i)
            result.set(++count, valueOf(i))
        }
        return empty
    }
}
