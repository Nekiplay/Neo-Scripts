package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.ClientMain
import com.nekiplay.neoscripts.common.features.lua.EntityStateTracker
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d
import net.minecraft.client.Minecraft
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.EntityHitResult

object ClientEntityEvents {
    private fun scripts() = ClientMain.LUA_MANAGER?.scripts?.values?.mapNotNull {
        (it as? LuaClientScript)?.entityCallbacks
    }.orEmpty()

    @JvmStatic
    fun allowClick(target: Entity, hand: InteractionHand, hit: EntityHitResult?, attack: Boolean): Boolean {
        var allow = true
        for (script in scripts()) {
            val accepted = script.fire(script.click, target) { data ->
                data.set("action", if (attack) "attack" else "use")
                data.set("hand", hand.name)
                if (hit != null && hit.entity === target) data.set("hit_pos", LuaVector3d(hit.location))
            }
            if (!accepted) allow = false
        }
        return allow
    }

    private val tracker = EntityStateTracker()

    fun tick() {
        val level = Minecraft.getInstance().level ?: return tracker.clear()
        tracker.tick(scripts()) { level.entitiesForRendering().toList() }
    }
}
