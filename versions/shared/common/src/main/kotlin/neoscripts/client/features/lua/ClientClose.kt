package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import net.minecraft.world.inventory.AbstractContainerMenu
import org.luaj.vm2.*

// NeoForge initializes the client later than Fabric.
internal val currentClient: net.minecraft.client.Minecraft? get() = ClientMain.mc

object ClientClose {
    private fun scripts() = ClientMain.LUA_MANAGER?.scripts?.values?.filterIsInstance<LuaClientScript>().orEmpty()

    @JvmStatic fun damage(entity: net.minecraft.world.entity.LivingEntity, source: net.minecraft.world.damagesource.DamageSource): Boolean {
        val data = com.nekiplay.neoscripts.common.features.lua.damageData(entity, source)
        for (script in scripts()) {
            if (!script.tools.fire("EntityDamage", data)) return false
            if (entity is net.minecraft.world.entity.player.Player && !script.tools.fire("PlayerDamage", data)) return false
        }
        return true
    }

    @JvmStatic fun message(event: String, message: String, overlay: Boolean): String? {
        val player = currentClient?.player ?: return message
        val data = LuaTable()
        data.set("player", LuaEntity(player))
        data.set("message", message)
        data.set("overlay", LuaValue.valueOf(overlay))
        for (script in scripts()) if (!script.tools.fire(event, data)) return null
        return data.get("message").takeIf { it.isstring() }?.tojstring() ?: message
    }

    @JvmStatic fun beforeMenu(menu: AbstractContainerMenu): Boolean {
        val player = currentClient?.player ?: return true
        return scripts().all { it.tools.close(player, menu, true) }
    }

    @JvmStatic fun beforeSign(lines: Array<String>, owner: LuaClientScript?): Boolean {
        val player = currentClient?.player ?: return true
        val data = LuaTable()
        data.set("player", LuaEntity(player))
        data.set("lines", LuaValue.listOf(lines.map { LuaValue.valueOf(it) }.toTypedArray()))
        for (script in owner?.let { listOf(it) } ?: scripts()) {
            if (!script.tools.fire("BeforeSignClose", data)) return false
        }
        val text = data.get("lines")
        if (text.istable()) for (i in lines.indices) {
            val value = text.get(i + 1)
            if (value.isstring()) lines[i] = value.tojstring().take(384)
        }
        return true
    }

    @JvmStatic fun menu(menu: AbstractContainerMenu) {
        val player = currentClient?.player ?: return
        scripts().forEach { it.tools.close(player, menu) }
    }

    @JvmStatic fun sign(lines: Array<String>, owner: LuaClientScript? = null, id: Int = 0, tag: LuaValue = LuaValue.NIL) {
        val player = currentClient?.player ?: return
        val data = LuaTable()
        data.set("player", LuaEntity(player))
        data.set("lines", LuaValue.listOf(lines.map { LuaValue.valueOf(it) }.toTypedArray()))
        if (owner != null) {
            data.set("id", LuaValue.valueOf(id))
            data.set("tag", tag)
            owner.tools.fire("SignClose", data)
        } else scripts().forEach { it.tools.fire("SignClose", data) }
    }

    @JvmStatic fun vanillaSign(lines: Array<String>) = sign(lines)
}
