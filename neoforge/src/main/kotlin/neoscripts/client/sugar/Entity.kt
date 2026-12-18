package com.nekiplay.neoscripts.client.sugar

import com.nekiplay.neoscripts.ClientMain.mcSafe as mc
import com.nekiplay.neoscripts.client.utils.aiming.SentRotation
import net.minecraft.world.entity.Entity

fun Entity.getRotation(): Pair<Float, Float> {
    val player = mc.player
    if (player != null && this === player) {
        val rotation = SentRotation.current(player)
        return Pair(rotation.yaw, rotation.pitch)
    }
    return Pair(this.yRot, this.xRotO)
}
