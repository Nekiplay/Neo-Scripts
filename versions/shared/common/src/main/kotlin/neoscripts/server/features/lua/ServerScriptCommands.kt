package com.nekiplay.neoscripts.server.features.lua

import com.mojang.brigadier.CommandDispatcher
// #if MC_26_4
//| import net.minecraft.commands.arguments.StringArgument as StringArgumentType
//| import net.minecraft.commands.suggestions.SuggestionProviders
// #else
import com.mojang.brigadier.arguments.StringArgumentType
// #endif
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import com.mojang.brigadier.tree.CommandNode
import com.nekiplay.neoscripts.ServerMain
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.permissions.Permissions
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.VarArgFunction

/** Only the server thread mutates the dispatcher or runs command callbacks. */
internal object ServerScriptCommands {
    private val validName = Regex("[a-z0-9_][a-z0-9_.-]*")
    private val entries = linkedMapOf<String, Entry>()
    private var dispatcher: CommandDispatcher<CommandSourceStack>? = null
    private var dirty = false

    // Brigadier 1.3 has no removeChild. A root literal is indexed in both maps.
    private val indexes by lazy {
        listOf("children", "literals").map {
            CommandNode::class.java.getDeclaredField(it).apply { isAccessible = true }
        }
    }

    fun install(owner: LuaServerScript) {
        owner.scriptGlobals.set("registerCommand", object : VarArgFunction() {
            override fun invoke(args: Varargs): LuaValue {
                val server = owner.server ?: return FALSE
                val name = args.checkjstring(1)
                val callback = args.arg(2)
                val suggestions = args.arg(3)
                val adminOnly = args.arg(4).optboolean(false)
                if (!validName.matches(name) || !callback.isfunction() ||
                    !(suggestions.isnil() || suggestions.isfunction())) return FALSE
                val tree = activeDispatcher(server)
                if (name in entries || tree.root.getChild(name) != null) return FALSE
                val entry = Entry(owner, name, callback, suggestions, adminOnly)
                entry.bind(tree)
                entries[name] = entry
                dirty = true
                return TRUE
            }
        })
        owner.scriptGlobals.set("unregisterCommand", object : OneArgFunction() {
            override fun call(arg: LuaValue): LuaValue {
                val server = owner.server ?: return FALSE
                val name = arg.checkjstring()
                activeDispatcher(server)
                val entry = entries[name] ?: return FALSE
                if (entry.owner !== owner) return FALSE
                remove(entry)
                return TRUE
            }
        })
    }

    private fun activeDispatcher(server: MinecraftServer): CommandDispatcher<CommandSourceStack> {
        if (!server.isSameThread) throw LuaError("Use server.runTask for command registration")
        // #if MC_26_4
        //| val current = com.nekiplay.neoscripts.common.CommandTree.dispatcher(server.commands)
        // #else
        val current = server.commands.dispatcher
        // #endif
        if (dispatcher !== current) {
            dispatcher = current
            // A data pack reload builds a fresh dispatcher before it becomes active.
            for (entry in entries.values) {
                entry.node = null
                if (current.root.getChild(entry.name) == null) {
                    entry.bind(current)
                    dirty = true
                } else {
                    ServerMain.LOGGER?.warn("Skipping conflicting Lua command /${entry.name} after reload")
                }
            }
        }
        return current
    }

    fun tick(server: MinecraftServer) {
        if (entries.isNotEmpty()) activeDispatcher(server)
        if (!dirty) return
        // #if MC_26_4
        //| com.nekiplay.neoscripts.common.CommandTree.refresh(server.commands)
        // #endif
        dirty = false
        for (player in server.playerList.players) server.commands.sendCommands(player)
    }

    fun clear(owner: LuaServerScript) {
        entries.values.filter { it.owner === owner }.forEach { remove(it) }
    }

    fun stop() {
        entries.clear()
        dispatcher = null
        dirty = false
    }

    private fun remove(entry: Entry) {
        entries.remove(entry.name)
        val root = dispatcher?.root ?: return
        val node = entry.node ?: return
        if (root.getChild(entry.name) !== node) return
        for (field in indexes) {
            val map = field.get(root) as MutableMap<*, *>
            if (map[entry.name] === node) map.remove(entry.name)
        }
        dirty = true
    }

    private fun words(text: String): LuaValue =
        LuaValue.listOf(text.split(' ').filter { it.isNotBlank() }.map { LuaValue.valueOf(it) }.toTypedArray())

    private class Entry(
        val owner: LuaServerScript,
        val name: String,
        val callback: LuaValue,
        val suggestions: LuaValue,
        val adminOnly: Boolean
    ) {
        var node: CommandNode<CommandSourceStack>? = null

        private fun allowed(source: CommandSourceStack) =
            entries[name] === this && source.server === owner.server &&
                (!adminOnly || source.permissions().hasPermission(Permissions.COMMANDS_ADMIN))

        fun bind(tree: CommandDispatcher<CommandSourceStack>) {
            val args = Commands.argument("args", StringArgumentType.greedyString())
                .executes { execute(it.source, StringArgumentType.getString(it, "args")) }
            // #if MC_26_4
            //| if (!suggestions.isnil()) args.suggests(SuggestionProviders.serverOnly { _, context, builder ->
            //|     val player = context.source.entity() as? net.minecraft.server.level.ServerPlayer
            //|     if (player == null) builder.buildFuture()
            //|     else suggest(player.createCommandSourceStack(), builder).buildFuture()
            //| })
            // #else
            if (!suggestions.isnil()) args.suggests { context, builder ->
                suggest(context.source, builder).buildFuture()
            }
            // #endif
            // #if MC_26_4
            //| node = tree.register(Commands.literal(name).requires(com.nekiplay.neoscripts.common.CommandTree.requirement(adminOnly))
            // #else
            node = tree.register(Commands.literal(name).requires { allowed(it) }
            // #endif
                .executes { execute(it.source, "") }.then(args))
        }

        private fun execute(source: CommandSourceStack, raw: String): Int {
            if (!allowed(source) || !source.server.isSameThread) return 0
            return try {
                val info = LuaValue.tableOf()
                info.set("rawArgs", raw)
                info.set("sender", source.textName)
                source.player?.let { info.set("player", LuaEntity(it)) }
                info.set("reply", object : OneArgFunction() {
                    override fun call(message: LuaValue): LuaValue {
                        val text = Component.literal(message.checkjstring())
                        source.sendSuccess({ text }, false)
                        return NIL
                    }
                })
                val result = callback.invoke(LuaValue.varargsOf(arrayOf(
                    LuaValue.valueOf(name), words(raw), LuaValue.valueOf(source.textName), info
                ))).arg1()
                when {
                    result == LuaValue.FALSE -> 0
                    result.type() == LuaValue.TNUMBER -> result.toint()
                    else -> 1
                }
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("Error executing /$name in ${owner.scriptName}", e)
                source.sendFailure(Component.literal("Lua command /$name failed. See the server log."))
                0
            }
        }

        private fun suggest(source: CommandSourceStack, builder: SuggestionsBuilder): SuggestionsBuilder {
            if (!allowed(source) || !source.server.isSameThread) return builder
            val remaining = builder.remaining
            val offset = remaining.lastIndexOf(' ') + 1
            val current = remaining.substring(offset)
            val out = builder.createOffset(builder.start + offset)
            try {
                val completed = words(remaining.substring(0, offset))
                val info = LuaValue.tableOf()
                info.set("args", completed)
                info.set("argIndex", LuaValue.valueOf(completed.length() + 1))
                info.set("currentArg", current)
                info.set("input", current)
                info.set("fullInput", builder.input)
                info.set("sender", source.textName)
                source.player?.let { info.set("player", LuaEntity(it)) }
                val result = suggestions.call(info)
                fun add(value: LuaValue) {
                    val text = if (value.istable()) value.get("text") else value
                    if (!text.isstring() || !text.tojstring().startsWith(current, ignoreCase = true)) return
                    val tip = if (value.istable()) value.get("tooltip") else LuaValue.NIL
                    if (tip.isnil()) out.suggest(text.tojstring())
                    else out.suggest(text.tojstring(), Component.literal(tip.tojstring()))
                }
                if (result.istable()) {
                    for (i in 1..result.length()) add(result.get(i))
                } else add(result)
            } catch (e: Exception) {
                ServerMain.LOGGER?.error("Error suggesting /$name in ${owner.scriptName}", e)
            }
            return out
        }
    }
}
