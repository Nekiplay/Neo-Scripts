package com.nekiplay.neoscripts.server.features.lua.objects

import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaEntity
import net.luckperms.api.LuckPermsProvider
import net.luckperms.api.model.group.Group
import net.luckperms.api.model.user.User
import net.luckperms.api.node.Node
import net.luckperms.api.node.types.InheritanceNode
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction

internal class LuaLuckPerms(
    private val server: MinecraftServer?,
    private val onlinePlayer: (LuaValue) -> ServerPlayer?
) : LuaTable() {
    init {
        for (method in listOf("isAvailable", "hasPermission", "groupHasPermission", "getPrimaryGroup", "getGroups", "getPlayersInGroup", "addToGroup", "createGroup", "addPermission", "addGroupPermission", "getPrefix", "getSuffix")) {
            set(method, object : VarArgFunction() {
                override fun invoke(args: Varargs): Varargs {
                    val fallback = when (method) {
                        "getPrimaryGroup" -> LuaValue.NIL
                        "getGroups", "getPlayersInGroup" -> LuaTable()
                        "getPrefix", "getSuffix" -> LuaValue.NIL
                        else -> FALSE
                    }
                    val srv = server ?: return fallback
                    if (!srv.isSameThread) throw LuaError("Use server.runTask for LuckPerms queries")
                    return try {
                        LuckPermsQueries.query(method, args, srv, onlinePlayer, fallback)
                    } catch (_: NoClassDefFoundError) {
                        fallback
                    }
                }
            })
        }
    }
}

// A regular class keeps Kotlin reflection from treating this API adapter as an event singleton.
private class LuckPermsQueries {
    companion object {
        private fun groups(user: User): Collection<Group> = user.getInheritedGroups(user.queryOptions)

        fun query(method: String, args: Varargs, server: MinecraftServer, onlinePlayer: (LuaValue) -> ServerPlayer?, fallback: LuaValue): LuaValue {
            val api = try {
                LuckPermsProvider.get()
            } catch (_: IllegalStateException) {
                return fallback
            }
            val users = api.userManager
            when (method) {
                "isAvailable" -> return LuaValue.TRUE
                "groupHasPermission" -> {
                    val group = api.groupManager.getGroup(args.checkjstring(1)) ?: return fallback
                    return LuaValue.valueOf(group.cachedData.permissionData.checkPermission(args.checkjstring(2)).asBoolean())
                }
                "getPlayersInGroup" -> {
                    val group = api.groupManager.getGroup(args.checkjstring(1)) ?: return fallback
                    val result = LuaTable()
                    var index = 1
                    for (player in server.playerList.players) {
                        val user = users.getUser(player.uuid) ?: continue
                        if (groups(user).any { it.name == group.name }) result.set(index++, LuaEntity(player))
                    }
                    return result
                }
                "createGroup" -> {
                    val name = args.checkjstring(1)
                    if (api.groupManager.getGroup(name) != null) return LuaValue.FALSE
                    val group = api.groupManager.createAndLoadGroup(name).join()
                    api.groupManager.saveGroup(group).join()
                    return LuaValue.TRUE
                }
                "addGroupPermission" -> {
                    val group = api.groupManager.getGroup(args.checkjstring(1)) ?: return LuaValue.FALSE
                    val permission = args.checkjstring(2)
                    val value = if (args.narg() >= 3 && !args.arg(3).isnil()) args.arg(3).toboolean() else true
                    group.data().add(Node.builder(permission).value(value).build())
                    api.groupManager.saveGroup(group).join()
                    return LuaValue.TRUE
                }
            }
            val player = onlinePlayer(args.arg1()) ?: return fallback
            val user = users.getUser(player.uuid) ?: return fallback
            return when (method) {
                "hasPermission" -> LuaValue.valueOf(user.cachedData.permissionData.checkPermission(args.checkjstring(2)).asBoolean())
                "getPrimaryGroup" -> LuaValue.valueOf(user.primaryGroup)
                "getGroups" -> LuaTable().apply {
                    groups(user).forEachIndexed { index, group -> set(index + 1, LuaValue.valueOf(group.name)) }
                }
                "addToGroup" -> {
                    val group = api.groupManager.getGroup(args.checkjstring(2)) ?: return LuaValue.FALSE
                    val node = InheritanceNode.builder(group).build()
                    user.data().add(node)
                    users.saveUser(user).join()
                    LuaValue.TRUE
                }
                "addPermission" -> {
                    val permission = args.checkjstring(2)
                    val value = if (args.narg() >= 3 && !args.arg(3).isnil()) args.arg(3).toboolean() else true
                    user.data().add(Node.builder(permission).value(value).build())
                    users.saveUser(user).join()
                    LuaValue.TRUE
                }
                "getPrefix" -> user.cachedData.metaData.prefix?.let(LuaValue::valueOf) ?: LuaValue.NIL
                "getSuffix" -> user.cachedData.metaData.suffix?.let(LuaValue::valueOf) ?: LuaValue.NIL
                else -> fallback
            }
        }
    }
}
