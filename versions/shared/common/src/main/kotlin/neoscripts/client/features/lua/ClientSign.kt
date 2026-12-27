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
// #if MC_26_3
//| import net.minecraft.world.level.block.entity.SignTextSlot
// #endif
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue

/** A detached sign. Vanilla setText would notify a level on every keystroke. */
private class PromptSign(private var contents: SignText) :
    SignBlockEntity(BlockPos.ZERO, Blocks.OAK_SIGN.defaultBlockState()) {
    // #if MC_26_2
    override fun getText(isFrontText: Boolean) = contents
    // #else
    //| override fun getText(slot: SignTextSlot) = contents
    // #endif

    // #if MC_26_2
    override fun setText(text: SignText, isFrontText: Boolean): Boolean {
    // #else
    //| override fun setText(text: SignText, slot: SignTextSlot) {
    // #endif
        contents = text
        // #if MC_26_2
        return true
        // #endif
    }
}

internal class ClientSign private constructor(
    val owner: LuaClientScript,
    private val viewer: LocalPlayer,
    private val promptId: Int,
    private val tag: LuaValue,
    text: SignText
// #if MC_26_2
) : SignEditScreen(PromptSign(text), true, false) {
// #else
//| ) : SignEditScreen(PromptSign(text), SignTextSlot.FRONT, false) {
// #endif
    private var closed = false

    override fun tick() {
        // A local prompt has no block position or editing distance.
        if (minecraft.player !== viewer || !viewer.isAlive || viewer.isRemoved) cancel()
    }

    override fun onClose() {
        if (ClientClose.beforeSign(AbstractSignEditScreenAccessor::class.java.cast(this).messages, owner)) cancel()
    }

    fun cancel() {
        if (minecraft.gui.screen() === this) minecraft.gui.setScreen(null)
    }

    fun submit(): Boolean {
        if (closed || minecraft.gui.screen() !== this || minecraft.player !== viewer ||
            !viewer.isAlive || viewer.isRemoved) return false
        val lines = AbstractSignEditScreenAccessor::class.java.cast(this).messages.copyOf()
        minecraft.gui.setScreen(null)
        if (!closed || minecraft.player !== viewer) return false
        owner.signUpdate(viewer, promptId, tag, lines)
        return true
    }

    override fun removed() {
        // The superclass sends ServerboundSignUpdatePacket even when closing with Escape.
        closed = true
        ClientClose.sign(AbstractSignEditScreenAccessor::class.java.cast(this).messages, owner, promptId, tag)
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
            // #if MC_26_2
            var text = SignText()
            // #else
            //| var text = SignText.EMPTY
            // #endif
            for (i in 0..3) {
                val line = if (lines.isnil()) "" else lines.get(i + 1).optjstring("")
                if (line.length > 384) throw LuaError("Sign line exceeds 384 characters")
                // #if MC_26_2
                text = text.setMessage(i, Component.literal(line))
                // #else
                //| text = text.asMutable().setLine(i, Component.literal(line)).asImmutable()
                // #endif
            }
            val screen = ClientSign(owner, player, ++nextId, tag, text)
            mc.gui.setScreen(screen)
            return if (mc.gui.screen() === screen) LuaValue.valueOf(screen.promptId) else LuaValue.NIL
        }
    }
}
