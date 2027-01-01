package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.common.features.lua.luaFn
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.HumanoidArm
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import org.joml.Matrix4f
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import java.lang.ref.WeakReference

object ClientHandRender {
    private class Stroke(player: LocalPlayer, hand: InteractionHand, val description: Any?) {
        val owner = WeakReference(player)
        val tick = player.tickCount
        val item: Item = player.getItemInHand(hand).item
    }

    private val strokes = arrayOfNulls<Stroke>(InteractionHand.entries.size)

    @JvmStatic fun start(player: LocalPlayer, hand: InteractionHand, description: Any?) {
        strokes[hand.ordinal] = Stroke(player, hand, description)
    }

    class Edit(var swing: Float, var equip: Float) {
        val matrix = Matrix4f()
        var visible = true
        var description: Any? = null
    }

    @JvmStatic fun prepare(hand: InteractionHand, stack: ItemStack, partial: Float,
                           swing: Float, equip: Float): Edit? {
        val player = Minecraft.getInstance().player ?: return null
        val main = hand == InteractionHand.MAIN_HAND
        if (!main && stack.isEmpty) return null
        val scripts = ClientMain.LUA_MANAGER?.scripts?.values ?: return null
        val stroke = strokes[hand.ordinal]?.takeIf { it.owner.get() === player && it.item === stack.item }
        val age = stroke?.let { player.tickCount - it.tick + partial } ?: -1f
        var result: Edit? = null
        for (script in scripts) {
            if (script !is LuaClientScript || !script.tools.listens("HandRender")) continue
            val edit = result ?: Edit(swing, equip).also { result = it }
            val event = HandFrame(age, edit.swing, edit.equip)
            event.set("hand", if (main) "main" else "off")
            event.set("side", if ((player.mainArm == HumanoidArm.RIGHT) == main) "right" else "left")
            event.set("empty", LuaValue.valueOf(stack.isEmpty))
            if (!stack.isEmpty) event.set("item", LuaItemStack(stack.copy()))
            event.set("partialTick", LuaValue.valueOf(partial.toDouble()))
            event.set("using", LuaValue.valueOf(player.isUsingItem && player.usedItemHand == hand))
            if (!script.tools.fire("HandRender", event)) edit.visible = false
            edit.swing = event.unit("swing", edit.swing)
            edit.equip = event.unit("equip", edit.equip)
            if (event.retimed && edit.swing > 0f) edit.description = stroke?.description
            if (event.transform.isFinite) edit.matrix.mul(event.transform)
        }
        return result
    }
}

// Operate on a detached matrix. Lua never owns the renderer's pose stack.
internal class HandFrame(private val age: Float, swing: Float, equip: Float) : LuaTable() {
    val transform = Matrix4f()
    var retimed = false
        private set

    private fun Varargs.number(index: Int): Float {
        val n = checkdouble(index).toFloat()
        if (!n.isFinite()) LuaValue.error("Expected a finite hand transform")
        return n
    }

    fun unit(key: String, fallback: Float): Float {
        val v = get(key)
        return if (v.isnumber()) v.tofloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: fallback else fallback
    }

    init {
        set("swing", LuaValue.valueOf(swing.toDouble()))
        set("equip", LuaValue.valueOf(equip.toDouble()))
        set("setSwingDuration", luaFn { args ->
            val ticks = args.number(1)
            if (ticks <= 0f) LuaValue.error("Swing duration must be positive")
            val progress = if (age >= 0f && age < ticks) age / ticks else 0f
            retimed = true
            LuaValue.valueOf(progress.toDouble()).also { set("swing", it) }
        })
        set("translate", luaFn { args ->
            transform.translate(args.number(1), args.number(2), args.number(3))
            NIL
        })
        set("rotate", luaFn { args ->
            val rad = (Math.PI / 180.0).toFloat()
            transform.rotateXYZ(args.number(1)*rad, args.number(2)*rad, args.number(3)*rad)
            NIL
        })
        set("scale", luaFn { args ->
            val x = args.number(1)
            val y = if (args.narg() == 1) x else args.number(2)
            val z = if (args.narg() == 1) x else args.number(3)
            if (x == 0f || y == 0f || z == 0f) LuaValue.error("Hand scale cannot be zero")
            transform.scale(x, y, z)
            NIL
        })
    }
}
