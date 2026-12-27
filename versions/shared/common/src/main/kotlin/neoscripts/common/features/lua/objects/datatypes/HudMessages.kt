package com.nekiplay.neoscripts.common.features.lua.objects.datatypes

import com.nekiplay.neoscripts.client.sugar.toComponent
import net.minecraft.network.chat.Component
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.TwoArgFunction

private fun LuaValue.messageText() = toComponent() ?: throw LuaError("Expected a string or text component")

internal class PlayerMessageFunction(private val show: (Component) -> Unit) : OneArgFunction() {
    override fun call(text: LuaValue): LuaValue {
        show(text.messageText())
        return NIL
    }
}

internal class TitleFunction(private val show: (Component, Component) -> Unit) : TwoArgFunction() {
    override fun call(title: LuaValue, subtitle: LuaValue): LuaValue {
        show(title.messageText(), if (subtitle.isnil()) Component.empty() else subtitle.messageText())
        return NIL
    }
}
