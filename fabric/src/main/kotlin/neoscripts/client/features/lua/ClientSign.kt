package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.common.mixins.gui.AbstractSignEditScreenAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen
import net.minecraft.client.gui.screens.inventory.SignEditScreen
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.SignBlockEntity
import net.minecraft.world.level.block.entity.SignText
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue

/** A detached sign. Vanilla setText would notify a level on every keystroke. */
private class PromptSign(private var contents: SignText) :
    SignBlockEntity(BlockPos.ZERO, Blocks.OAK_SIGN.defaultBlockState()) {
    override fun getText(isFrontText: Boolean) = contents

    override fun setText(text: SignText, isFrontText: Boolean): Boolean {
        contents = text
        return true
    }
}

internal class ClientSign private constructor(
    val owner: LuaClientScript,
    private val viewer: LocalPlayer,
    private val promptId: Int,
    private val tag: LuaValue,
    text: SignText
) : SignEditScreen(PromptSign(text), true, false) {
    private var closed = false

    override fun tick() {
        // A local prompt has no block position or editing distance.
        if (minecraft.player !== viewer || !viewer.isAlive || viewer.isRemoved) cancel()
    }

    override fun onClose() {
        if (ClientClose.beforeSign((this as AbstractSignEditScreenAccessor).messages, owner)) cancel()
    }

    fun cancel() {
        if (minecraft.gui.screen() === this) minecraft.gui.setScreen(null)
    }

    fun submit(): Boolean {
        if (closed || minecraft.gui.screen() !== this || minecraft.player !== viewer ||
            !viewer.isAlive || viewer.isRemoved) return false
        val lines = (this as AbstractSignEditScreenAccessor).messages.copyOf()
        minecraft.gui.setScreen(null)
        if (!closed || minecraft.player !== viewer) return false
        owner.signUpdate(viewer, promptId, tag, lines)
        return true
    }

    override fun removed() {
        // The superclass sends ServerboundSignUpdatePacket even when closing with Escape.
        closed = true
        ClientClose.sign((this as AbstractSignEditScreenAccessor).messages, owner, promptId, tag)
        minecraft.textInputManager().stopTextInput()
    }

    companion object {
        private var nextId = 0

        fun open(owner: LuaClientScript, lines: LuaValue, tag: LuaValue): LuaValue {
            val mc = Minecraft.getInstance()
            if (!mc.isSameThread) throw LuaError("Open signs from a client thread callback")
            val player = mc.player ?: return LuaValue.NIL
            if (mc.level == null || !player.isAlive || player.isRemoved ||
                mc.gui.screen() is AbstractSignEditScreen || player.containerMenu !== player.inventoryMenu ||
                !player.inventoryMenu.carried.isEmpty) return LuaValue.NIL

            if (!lines.isnil()) lines.checktable()
            var text = SignText()
            for (i in 0..3) {
                val line = if (lines.isnil()) "" else lines.get(i + 1).optjstring("")
                if (line.length > 384) throw LuaError("Sign line exceeds 384 characters")
                text = text.setMessage(i, Component.literal(line))
            }
            val screen = ClientSign(owner, player, ++nextId, tag, text)
            mc.gui.setScreen(screen)
            return if (mc.gui.screen() === screen) LuaValue.valueOf(screen.promptId) else LuaValue.NIL
        }
    }
}
