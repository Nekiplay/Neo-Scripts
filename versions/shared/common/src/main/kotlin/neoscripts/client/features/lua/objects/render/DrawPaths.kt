package com.nekiplay.neoscripts.client.features.lua.objects.render

import com.nekiplay.neoscripts.client.sugar.isVector
import com.nekiplay.neoscripts.client.sugar.toVector
import net.minecraft.world.phys.Vec3
import org.joml.Quaterniond
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import kotlin.math.*

internal data class DrawPath(
    val points: List<Vec3>, val filled: Boolean, val color: Int,
    val width: Float, val throughWalls: Boolean
)

private enum class Shape(val count: Int, val closed: Boolean = true) {
    Line(2, false), Polyline(0, false), Triangle(3), Quad(4), ConvexPoly(0),
    BezierQuadratic(3, false), BezierCubic(4, false), Ellipse(1), Ngon(1)
}

internal fun drawFunctions(world: Boolean, draw: (DrawPath) -> Boolean): Map<LuaValue, LuaValue> =
    buildMap {
        for (shape in Shape.entries) {
            val name = "render" + shape.name
            if (shape != Shape.ConvexPoly && (world || shape != Shape.Line)) {
                val key = if (world && shape == Shape.Quad) "renderOutlineQuad" else name
                put(LuaValue.valueOf(key), PathFunction(shape, world, false, draw))
            }
            if (shape.closed) {
                put(LuaValue.valueOf(name + "Filled"), PathFunction(shape, world, true, draw))
            }
        }
    }

private class PathFunction(
    val shape: Shape, val world: Boolean, val filled: Boolean, val draw: (DrawPath) -> Boolean
) : VarArgFunction() {
    private fun point(p: LuaValue): Vec3? {
        if (p.isVector()) return p.toVector()
        if (!p.istable()) return null
        fun coord(key: String, index: Int) = p.get(key).let { if (it.isnil()) p.get(index) else it }.checkdouble()
        return Vec3(coord("x", 1), coord("y", 2), if (world) coord("z", 3) else 0.0)
    }

    override fun invoke(args: Varargs): Varargs {
        var i = 1
        fun number() = args.checkdouble(i++)
        fun nextPoint(): Vec3? = if (args.arg(i).isnumber()) {
            Vec3(number(), number(), if (world) number() else 0.0)
        } else point(args.arg(i++))

        val points = when (shape) {
            Shape.Polyline, Shape.ConvexPoly -> {
                val table = args.checktable(i++)
                val size = table.length()
                if (size !in (if (filled) 3 else 2)..1024) return NIL
                List(size) { point(table.get(it + 1)) ?: return NIL }
            }
            Shape.Ellipse, Shape.Ngon -> {
                val center = nextPoint() ?: return NIL
                val rx = number()
                val ry = if (shape == Shape.Ellipse) number() else rx
                if (rx <= 0 || ry <= 0) return NIL
                val count = if (shape == Shape.Ngon) args.checkint(i++).coerceIn(3, 512) else 64
                fun angle() = Math.toRadians(args.optdouble(i++, 0.0))
                val rotation = if (world) Quaterniond().rotationYXZ(-angle(), angle(), angle())
                    else Quaterniond().rotationZ(angle())
                List(count) {
                    val a = 2 * PI * it / count
                    val v = rotation.transform(org.joml.Vector3d(rx * cos(a), ry * sin(a), 0.0))
                    center.add(v.x, v.y, v.z)
                }
            }
            Shape.BezierQuadratic, Shape.BezierCubic -> {
                val p = List(shape.count) { nextPoint() ?: return NIL }
                List(33) {
                    val t = it / 32.0
                    val a = p[0].lerp(p[1], t)
                    val b = p[1].lerp(p[2], t)
                    val ab = a.lerp(b, t)
                    if (p.size == 3) ab else ab.lerp(b.lerp(p[2].lerp(p[3], t), t), t)
                }
            }
            else -> List(shape.count) { nextPoint() ?: return NIL }
        }
        if (points.any { !it.x.isFinite() || !it.y.isFinite() || !it.z.isFinite() }) return NIL
        if (!world && points.maxOf { it.y } - points.minOf { it.y } > 16384) return NIL
        fun channel() = args.optint(i++, 255).coerceIn(0, 255)
        val rgb = (channel() shl 16) or (channel() shl 8) or channel()
        val color = (channel() shl 24) or rgb
        val width = if (filled) 1f else args.optdouble(i++, 1.0).toFloat().coerceIn(1f, 256f)
        if (!width.isFinite()) return NIL
        val walls = world && args.optboolean(i++, true)
        val closed = shape.closed || (shape == Shape.Polyline && args.optboolean(i, false))
        val path = if (!filled && closed && points.first() != points.last()) points + points.first() else points
        return if (draw(DrawPath(path, filled, color, width, walls))) TRUE else NIL
    }
}
