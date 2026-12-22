package com.nekiplay.neoscripts.client.features.lua.objects.player

import com.nekiplay.neoscripts.ClientMain.mcSafe as mc
import com.nekiplay.neoscripts.client.utils.MathUtil
import com.nekiplay.neoscripts.client.utils.aiming.RotationManager
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.TwoArgFunction
import org.luaj.vm2.lib.ZeroArgFunction

internal data class RotationTarget(val yaw: Float, val pitch: Float) {
    companion object {
        fun server(yaw: Double, pitch: Double): RotationTarget {
            var wrapped = yaw % 360.0
            if (wrapped > 180.0) wrapped -= 360.0
            if (wrapped < -180.0) wrapped += 360.0
            return RotationTarget(wrapped.toFloat(), pitch.coerceIn(-90.0, 90.0).toFloat())
        }

        fun camera(yaw: Float, pitch: Float): RotationTarget {
            var wrapped = yaw % 360f
            if (wrapped > 180f) wrapped -= 360f
            if (wrapped < -180f) wrapped += 360f
            return RotationTarget(wrapped, pitch.coerceIn(-90f, 90f))
        }
    }
}

class GdcObject : LuaTable() {
    init {
        set("getSensitivity", object : ZeroArgFunction() {
            override fun call(): LuaValue = valueOf(mc.options.sensitivity().get())
        })
        set("getGCD", object : ZeroArgFunction() {
            override fun call(): LuaValue = valueOf(MathUtil.getGCD())
        })
        set("getRotation", Preview(server = true))
        set("getCameraRotation", Preview(server = false))
    }

    private class Preview(private val server: Boolean) : TwoArgFunction() {
        override fun call(yaw: LuaValue, pitch: LuaValue): LuaValue {
            val y = yaw.checkdouble()
            val p = pitch.checkdouble()
            if (mc.player == null || !y.isFinite() || !p.isFinite()) return NIL
            val target = if (server) {
                val input = RotationTarget.server(y, p)
                RotationTarget(RotationManager.fixedYaw(input.yaw), RotationManager.fixedPitch(input.pitch))
            } else {
                if (!y.toFloat().isFinite() || !p.toFloat().isFinite()) return NIL
                RotationTarget.camera(y.toFloat(), p.toFloat())
            }
            return LuaTable().apply {
                set("yaw", LuaValue.valueOf(target.yaw.toDouble()))
                set("pitch", LuaValue.valueOf(target.pitch.toDouble()))
            }
        }
    }
}
