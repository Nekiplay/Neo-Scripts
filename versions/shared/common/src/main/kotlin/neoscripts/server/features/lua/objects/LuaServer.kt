package com.nekiplay.neoscripts.server.features.lua.objects

import com.nekiplay.neoscripts.common.network.hasNeoScripts
import com.nekiplay.neoscripts.common.features.lua.bossBar
import com.nekiplay.neoscripts.common.features.lua.textArg

import com.nekiplay.neoscripts.server.features.lua.ServerResourcePacks
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaScoreboard
import com.nekiplay.neoscripts.server.features.lua.LuaServerScript
import com.nekiplay.neoscripts.server.features.lua.ScriptMenu
import com.nekiplay.neoscripts.server.features.lua.ScriptWindow
import com.nekiplay.neoscripts.server.features.lua.ServerSigns
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.players.UserBanListEntry
import net.minecraft.network.chat.Component
import java.util.Date
import org.luaj.vm2.LuaError
import com.nekiplay.neoscripts.client.sugar.toComponent
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.MinecraftServer
import net.minecraft.server.permissions.PermissionSet
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.Difficulty
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.gamerules.GameRule
import net.minecraft.world.level.storage.LevelResource
import net.minecraft.world.phys.Vec3
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.TwoArgFunction
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class LuaServer(val server: MinecraftServer?, private val owner: LuaServerScript? = null) : LuaValue() {

    companion object {
        // Отдельный поток только для задержек; сам колбэк всегда выполняется на главном потоке сервера
        private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "NeoScripts-Scheduler").apply { isDaemon = true }
        }
    }

    private val luckPerms by lazy { LuaLuckPerms(server, ::onlinePlayer) }

    override fun typename(): String = "luaserver"
    override fun tojstring(): String = "LuaServer"
    override fun isnil(): Boolean = false
    override fun type(): Int {
        return TUSERDATA
    }

    override fun call(): LuaValue {
        return this
    }

    override fun get(key: LuaValue): LuaValue {
        return when (key.tojstring()) {
            "getLevel", "getWorld" -> GetLevel()
            "getLevels", "getWorlds" -> GetLevels()
            "scoreboard" -> server?.let { LuaScoreboard(it.scoreboard) } ?: NIL
            "getScoreboard" -> object : ZeroArgFunction() {
                override fun call(): LuaValue = server?.let { LuaScoreboard(it.scoreboard) } ?: NIL
            }
            "getOnlinePlayers" -> GetOnlinePlayers()
            "getPlayer" -> GetPlayer()
            "kickPlayer", "kick" -> PlayerAction("kick")
            "opPlayer", "op" -> PlayerAction("op")
            "deopPlayer", "deop" -> PlayerAction("deop")
            "isOp" -> PlayerAction("isOp")
            "banPlayer", "ban" -> PlayerAction("ban")
            "unbanPlayer", "unban" -> PlayerAction("unban")
            "isBanned" -> PlayerAction("isBanned")
            "hasNeoScripts" -> com.nekiplay.neoscripts.common.features.lua.luaFn { args ->
                valueOf(onlinePlayer(args.arg1())?.let(::hasNeoScripts) == true)
            }
            "requestClientScript", "requestClientScripts" -> com.nekiplay.neoscripts.common.features.lua.luaFn { args ->
                val player = onlinePlayer(args.arg1()) ?: return@luaFn NIL
                com.nekiplay.neoscripts.server.features.lua.ScriptRequests.send(
                    owner ?: return@luaFn NIL, player, args.checkjstring(2), args.arg(3), args.arg(4))
            }
            "sendResourcePack", "pushResourcePack" -> SendResourcePack()
            "removeResourcePack", "popResourcePack" -> RemoveResourcePack()
            "openBook", "readBook" -> com.nekiplay.neoscripts.common.features.lua.luaFn { args ->
                val player = onlinePlayer(args.arg1()) ?: return@luaFn NIL
                LuaEntity(player).get(key).call(args.arg(2))
            }
            "openBookEditor" -> com.nekiplay.neoscripts.common.features.lua.luaFn { args ->
                val player = onlinePlayer(args.arg1()) ?: return@luaFn NIL
                com.nekiplay.neoscripts.server.features.lua.ServerBooks.prompt(owner ?: return@luaFn NIL, player, args.arg(2), args.arg(3), args.optboolean(4, false))
            }
            "openSign", "openSignEditor" -> OpenSign()
            "openContainer", "openMenu" -> OpenContainer()
            "getOpenContainer" -> GetOpenContainer()
            "executePlayerCommand", "executeCommandAsPlayer" -> ExecutePlayerCommand()
            "runLater", "runRepeating" -> owner?.tools?.timer(key.tojstring() == "runRepeating") ?: NIL
            "getOfflinePlayer" -> com.nekiplay.neoscripts.common.features.lua.luaFn { args ->
                val uuid = UUID.fromString(args.checkjstring(1))
                val profile = server?.services()?.nameToIdCache()?.get(uuid)?.orElse(null) ?: return@luaFn NIL
                tableOf().apply {
                    set("name", profile.name())
                    set("uuid", uuid.toString())
                    set("online", valueOf(server.playerList.getPlayer(uuid) != null))
                }
            }
            "whitelist" -> tableOf().apply {
                for (op in listOf("add", "remove", "contains")) {
                    set(op, com.nekiplay.neoscripts.common.features.lua.luaFn { args ->
                        val profile = server?.services()?.nameToIdCache()?.get(args.checkjstring(1))?.orElse(null) ?: return@luaFn FALSE
                        val list = server.playerList.whiteList
                        when (op) {
                            "add" -> list.add(net.minecraft.server.players.UserWhiteListEntry(profile))
                            "remove" -> list.remove(profile)
                        }
                        valueOf(list.isWhiteListed(profile) == (op != "remove"))
                    })
                }
            }
            "createBossBar" -> owner?.tools?.bossBar() ?: NIL
            "broadcastTitle", "broadcastActionBar" -> com.nekiplay.neoscripts.common.features.lua.luaFn { args ->
                val message = args.arg1().textArg()
                val subtitle = if (args.arg(2).isnil()) Component.empty() else args.arg(2).textArg()
                for (p in server?.playerList?.players.orEmpty()) {
                    if (key.tojstring() == "broadcastTitle") {
                        p.connection.send(net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(subtitle))
                        p.connection.send(net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(message))
                    } else p.connection.send(net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket(message))
                }
                TRUE
            }
            "broadcast" -> Broadcast()
            "executeCommand", "runCommand" -> ExecuteConsoleCommand()
            "schedule" -> Schedule()
            "runAsync" -> owner?.tools?.async ?: NIL
            "runTask", "runSync" -> RunTask()
            "getTps", "getTPS" -> GetTps()
            "getMspt", "getMSPT" -> GetMspt()
            "gameRule", "gamerule", "getGameRule", "setGameRule" -> GameRuleFunction()
            "difficulty", "getDifficulty", "setDifficulty" -> DifficultyFunction()
            "luckPerms", "luckperms" -> luckPerms
            "getWorldFolder" -> object : ZeroArgFunction() {
                override fun call(): LuaValue = server?.getWorldPath(LevelResource.ROOT)
                    ?.let { valueOf(it.toAbsolutePath().normalize().toString()) } ?: NIL
            }
            "getRootLevelPath" -> GetRootLevelPath()
            "saveAll" -> SaveAll()
            "stop" -> Stop()
            else -> super.get(key)
        }
    }

    inner class GetRootLevelPath : ZeroArgFunction() {
        override fun call(): LuaValue {
            val worldRoot = server?.getWorldPath(LevelResource.ROOT)
            return valueOf(worldRoot.toString())
        }
    }

    private fun onlinePlayer(value: LuaValue): ServerPlayer? {
        val srv = server ?: return null
        if (!srv.isSameThread) throw LuaError("Use server.runTask for player actions off the server thread")
        val joining = owner?.joiningPlayer
        if (joining != null && ((value as? LuaEntity)?.entity === joining ||
            (value.type() == TSTRING && (value.tojstring() == joining.stringUUID ||
                value.tojstring().equals(joining.gameProfile.name, ignoreCase = true))))) return joining
        val player = (value as? LuaEntity)?.entity as? ServerPlayer
            ?: return if (value.type() == TSTRING) {
                val query = value.tojstring()
                val id = runCatching { UUID.fromString(query) }.getOrNull()
                if (id == null) srv.playerList.getPlayer(query) else srv.playerList.getPlayer(id)
            } else null
        return player.takeIf { srv.playerList.getPlayer(it.uuid) === it }
    }

    private inner class PlayerAction(private val action: String) : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            val srv = server ?: return FALSE
            val target = args.arg1()
            val player = onlinePlayer(target)
            val list = srv.playerList
            if (action == "kick") {
                if (player == null || !srv.isPublished || srv.isSingleplayerOwner(player.nameAndId()) ||
                    !player.connection.isAcceptingMessages) return FALSE
                player.connection.disconnect(reason(args) ?: Component.translatable("multiplayer.disconnect.kicked"))
                return TRUE
            }

            val profile = player?.nameAndId() ?: run {
                if (target.type() != TSTRING) return FALSE
                val query = target.checkjstring()
                val uuid = runCatching { UUID.fromString(query) }.getOrNull()
                val cache = srv.services().nameToIdCache()
                when {
                    uuid != null -> cache.get(uuid).orElse(null)
                    query.matches(Regex("[A-Za-z0-9_]{1,16}")) -> cache.get(query).orElse(null)
                    else -> null
                } ?: return FALSE
            }
            return when (action) {
                "isOp" -> valueOf(list.isOp(profile))
                "op" -> {
                    if (list.isOp(profile)) return FALSE
                    list.op(profile)
                    valueOf(list.isOp(profile))
                }
                "deop" -> {
                    if (list.ops.get(profile) == null) return FALSE
                    list.deop(profile)
                    valueOf(list.ops.get(profile) == null)
                }
                "isBanned" -> valueOf(list.bans.get(profile) != null)
                "unban" -> valueOf(list.bans.remove(profile))
                "ban" -> {
                    if (srv.isSingleplayerOwner(profile) || list.bans.get(profile) != null) return FALSE
                    val message = reason(args)
                    val expires = if (args.isnil(3)) null else {
                        val seconds = args.checkdouble(3)
                        if (!seconds.isFinite() || seconds < 1 || seconds % 1.0 != 0.0 ||
                            seconds > (Long.MAX_VALUE - System.currentTimeMillis()) / 1000L)
                            throw LuaError("Ban duration must be a positive whole number of seconds")
                        Date(System.currentTimeMillis() + seconds.toLong() * 1000L)
                    }
                    val entry = UserBanListEntry(profile, null, owner?.scriptName ?: "Neo Scripts", expires, message?.string)
                    if (!list.bans.add(entry)) return FALSE
                    player?.connection?.disconnect(message ?: Component.translatable("multiplayer.disconnect.banned"))
                    TRUE
                }
                else -> FALSE
            }
        }

        private fun reason(args: Varargs): Component? {
            if (args.isnil(2)) return null
            return args.arg(2).toComponent() ?: throw LuaError("Expected a text reason")
        }
    }

    private inner class SendResourcePack : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            val player = onlinePlayer(args.arg1()) ?: return NIL
            return ServerResourcePacks.send(owner ?: return NIL, player, args.checkjstring(2), args.arg(3))
        }
    }

    private inner class RemoveResourcePack : TwoArgFunction() {
        override fun call(target: LuaValue, id: LuaValue): LuaValue {
            val player = onlinePlayer(target) ?: return FALSE
            return valueOf(ServerResourcePacks.remove(player, id.checkjstring()))
        }
    }

    private inner class OpenSign : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val player = onlinePlayer(args.arg1()) ?: return NIL
            return ServerSigns.open(owner ?: return NIL, player, args.arg(2), args.arg(3))
        }
    }

    private inner class OpenContainer : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val player = onlinePlayer(args.arg1()) ?: return NIL
            val options = if (args.arg(2).istable()) args.arg(2) else tableOf().apply {
                set("type", args.arg(2))
                set("title", args.arg(3))
                set("rows", args.arg(4))
            }
            return ScriptMenu.open(owner ?: return NIL, player, options)
        }
    }

    private inner class GetOpenContainer : OneArgFunction() {
        override fun call(target: LuaValue): LuaValue =
            (onlinePlayer(target)?.containerMenu as? ScriptWindow)?.handle ?: NIL
    }

    private inner class ExecutePlayerCommand : TwoArgFunction() {
        override fun call(target: LuaValue, text: LuaValue): LuaValue {
            val player = onlinePlayer(target) ?: return FALSE
            val command = text.checkjstring().trim().removePrefix("/")
            if (command.isBlank()) return FALSE
            server!!.commands.performPrefixedCommand(player.createCommandSourceStack(), command)
            return TRUE
        }
    }

    inner class GetOnlinePlayers : ZeroArgFunction() {
        override fun call(): LuaValue {
            val table = tableOf()
            server?.playerList?.players?.forEachIndexed { index, player ->
                table.set(index + 1, LuaEntity(player))
            }
            return table
        }
    }

    /**
     * server.getPlayer(nameOrUuid) — ищет игрока по нику (без учёта регистра) или UUID.
     */
    inner class GetPlayer : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val list = server?.playerList ?: return NIL
            if (arg == null || !arg.isstring()) return NIL
            val query = arg.tojstring()

            val player = runCatching { list.getPlayer(UUID.fromString(query)) }.getOrNull()
                ?: list.getPlayer(query)
                ?: list.players.firstOrNull { it.gameProfile.name.equals(query, ignoreCase = true) }

            return player?.let { LuaEntity(it) } ?: NIL
        }
    }

    inner class GetLevel : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val world = arg?.optjstring("minecraft:overworld") ?: return NIL
            val dim = ResourceKey.create(Registries.DIMENSION, Identifier.parse(world));

            return ServerWorldObject(server?.getLevel(dim), owner)
        }
    }

    // Все загруженные измерения сервера
    inner class GetLevels : ZeroArgFunction() {
        override fun call(): LuaValue {
            val table = tableOf()
            server?.allLevels?.forEachIndexed { index, level ->
                table.set(index + 1, ServerWorldObject(level, owner))
            }
            return table
        }
    }

    /**
     * server.broadcast(message) — отправляет сообщение всем игрокам.
     * Принимает строку или текстовый компонент (LuaComponent / LuaComponentBuilder).
     */
    inner class Broadcast : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val list = server?.playerList ?: return NIL
            val component = arg?.toComponent() ?: return FALSE

            list.broadcastSystemMessage(component, false)
            return TRUE
        }
    }

    /**
     * server.executeCommand(command [, x, y, z]) — выполняет команду от имени консоли
     * с полными правами (PermissionSet.ALL_PERMISSIONS). Вывод подавлен.
     * Необязательная позиция задаёт точку для относительных координат (~).
     *
     * Возвращает несколько значений:
     *   1) результат команды: LuaEntity (одна заспавненная сущность), таблица LuaEntity
     *      (несколько), TRUE (без новых сущностей) или FALSE при ошибке;
     *   2) числовой результат команды или NIL;
     *   3) сообщение об ошибке или NIL.
     */
    inner class ExecuteConsoleCommand : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val srv = server ?: return NIL

            if (args.narg() < 1 || !args.arg1().isstring()) {
                return error("Invalid arguments: expected command string")
            }

            val command = args.arg1().tojstring().removePrefix("/")

            var position: Vec3? = null
            if (args.narg() >= 4 && args.arg(2).isnumber() && args.arg(3).isnumber() && args.arg(4).isnumber()) {
                position = Vec3(args.arg(2).todouble(), args.arg(3).todouble(), args.arg(4).todouble())
            }

            // Снимок сущностей во всех измерениях до выполнения
            val entitiesBefore = HashSet<Entity>()
            srv.allLevels.forEach { lvl -> lvl.allEntities.forEach { entitiesBefore.add(it) } }

            // #if MC_26_4
            //| var source = (srv.createCommandSourceStack() ?: return NIL)
            // #else
            var source = srv.createCommandSourceStack()
            // #endif
                .withPermission(PermissionSet.ALL_PERMISSIONS)
                .withSuppressedOutput()
            if (position != null) {
                source = source.withPosition(position)
            }

            // #if MC_26_4
            //| val dispatcher = com.nekiplay.neoscripts.common.CommandTree.dispatcher(srv.commands)
            // #else
            val dispatcher = srv.commands.dispatcher
            // #endif
            return try {
                val parseResults = dispatcher.parse(command, source)
                val result = dispatcher.execute(parseResults)

                val spawned = ArrayList<Entity>()
                srv.allLevels.forEach { lvl ->
                    lvl.allEntities.forEach { if (it !in entitiesBefore) spawned.add(it) }
                }

                when {
                    spawned.size == 1 ->
                        LuaValue.varargsOf(LuaEntity(spawned[0]), valueOf(result))

                    spawned.isNotEmpty() -> {
                        val entitiesTable = tableOf()
                        spawned.forEachIndexed { index, entity ->
                            entitiesTable.set(index + 1, LuaEntity(entity))
                        }
                        LuaValue.varargsOf(entitiesTable, valueOf(result))
                    }

                    else ->
                        LuaValue.varargsOf(TRUE, valueOf(result))
                }
            } catch (e: CommandSyntaxExceptionAlias) {
                LuaValue.varargsOf(FALSE, NIL, valueOf(e.message ?: "Unknown command error"))
            }
        }
    }

    /**
     * server.schedule(ticks, fn) — вызывает функцию через указанное количество тиков
     * (1 тик = 50 мс). Колбэк выполняется на главном потоке сервера.
     */
    inner class Schedule : TwoArgFunction() {
        override fun call(arg1: LuaValue?, arg2: LuaValue?): LuaValue {
            val srv = server ?: return NIL
            val fn = arg2?.checkfunction() ?: return error("Invalid arguments: expected (ticks, function)")
            val delayTicks = arg1?.optlong(0)?.coerceAtLeast(0L) ?: 0L

            scheduler.schedule({
                srv.executeIfPossible { fn.call() }
            }, delayTicks * 50L, TimeUnit.MILLISECONDS)

            return TRUE
        }
    }

    /**
     * server.runTask(fn) — выполняет функцию на главном потоке сервера
     * (полезно из других потоков).
     */
    inner class RunTask : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val srv = server ?: return NIL
            val fn = arg?.checkfunction() ?: return error("Invalid arguments: expected function")
            srv.executeIfPossible { fn.call() }
            return TRUE
        }
    }

    /**
     * server.getTps() — текущий TPS сервера (не выше 20).
     */
    inner class GetTps : ZeroArgFunction() {
        override fun call(): LuaValue {
            val mspt = server?.averageTickTimeNanos?.div(1_000_000.0) ?: 0.0
            val tps = if (mspt <= 0.0) 20.0 else minOf(20.0, 1000.0 / mspt)
            return valueOf(tps)
        }
    }

    /**
     * server.getMspt() — среднее время тика в миллисекундах.
     */
    inner class GetMspt : ZeroArgFunction() {
        override fun call(): LuaValue {
            return valueOf(server?.averageTickTimeNanos?.div(1_000_000.0) ?: 0.0)
        }
    }

    /**
     * server.gameRule(name) — читает значение правила (boolean/number).
     * server.gameRule(name, value) — устанавливает значение правила.
     */
    inner class GameRuleFunction : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            val srv = server ?: return NIL
            if (args.narg() < 1 || !args.arg1().isstring()) {
                return error("Invalid arguments: expected gamerule name")
            }

            @Suppress("DEPRECATION")
            val rules = srv.globalGameRules
            val rule = rules.availableRules().toList().firstOrNull {
                it.id().equals(args.arg1().tojstring(), ignoreCase = true)
            } ?: return error("Unknown gamerule: ${args.arg1().tojstring()}")

            // Чтение
            if (args.narg() < 2 || args.arg(2).isnil()) {
                return when (val value = rules.get(rule)) {
                    is Boolean -> valueOf(value)
                    is Int -> valueOf(value)
                    is String -> valueOf(value)
                    else -> NIL
                }
            }

            // Запись
            val parsed: Any = when (rule.valueClass()) {
                Boolean::class.javaPrimitiveType, Boolean::class.javaObjectType -> args.arg(2).toboolean()
                Int::class.javaPrimitiveType, Int::class.javaObjectType -> args.arg(2).toint()
                String::class.java -> args.arg(2).tojstring()
                else -> return FALSE
            }
            @Suppress("UNCHECKED_CAST")
            rules.set(rule as GameRule<Any>, parsed, srv)
            return valueOf(parsed.toString())
        }
    }

    /**
     * server.difficulty() — возвращает сложность ("peaceful", "easy", "normal", "hard").
     * server.difficulty(value) — устанавливает сложность по строке или числу (0-3).
     */
    inner class DifficultyFunction : OneArgFunction() {
        @Suppress("DEPRECATION")
        override fun call(arg: LuaValue?): LuaValue {
            val srv = server ?: return NIL
            if (arg == null || arg.isnil()) {
                return valueOf(srv.worldData.difficulty.getSerializedName())
            }

            val difficulty: Difficulty = when {
                arg.isnumber() -> Difficulty.byId(arg.toint())
                arg.isstring() -> runCatching {
                    Difficulty.valueOf(arg.tojstring().uppercase(Locale.ROOT))
                }.getOrElse { return error("Unknown difficulty: ${arg.tojstring()}") }

                else -> return error("Invalid arguments: expected \"peaceful\"|\"easy\"|\"normal\"|\"hard\" or 0-3")
            }

            srv.setDifficulty(difficulty, true)
            return valueOf(difficulty.getSerializedName())
        }
    }

    /**
     * server.saveAll() — сохраняет мир и данные игроков. Возвращает boolean успеха.
     */
    inner class SaveAll : ZeroArgFunction() {
        override fun call(): LuaValue {
            val srv = server ?: return NIL
            return valueOf(srv.saveEverything(true, false, true))
        }
    }

    /**
     * server.stop() — останавливает сервер (предварительно сохранив мир штатным путём).
     */
    inner class Stop : ZeroArgFunction() {
        override fun call(): LuaValue {
            val srv = server ?: return NIL
            srv.halt(false)
            return TRUE
        }
    }
}

// Псевдоним, чтобы не тащить полный импорт brigadier в сигнатуру catch выше
private typealias CommandSyntaxExceptionAlias = com.mojang.brigadier.exceptions.CommandSyntaxException
