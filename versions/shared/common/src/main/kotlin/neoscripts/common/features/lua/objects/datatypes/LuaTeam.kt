package com.nekiplay.neoscripts.common.features.lua.objects.datatypes

import com.nekiplay.neoscripts.ServerMain
import com.nekiplay.neoscripts.client.sugar.toComponent
import net.minecraft.server.ServerScoreboard
import net.minecraft.world.scores.PlayerTeam
import net.minecraft.world.scores.Scoreboard
import net.minecraft.world.scores.Team
import net.minecraft.world.scores.TeamColor
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaUserdata
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.VarArgFunction
import java.util.Optional

internal fun Scoreboard.checkThread() {
    if (this is ServerScoreboard && ServerMain.SERVER?.isSameThread != true)
        throw LuaError("Use server.runTask for scoreboard access")
}

internal fun LuaValue?.scoreName(): String? = when {
    this is LuaEntity -> entity.scoreboardName
    this != null && isstring() -> tojstring().takeIf { it.isNotBlank() }
    else -> null
}

internal fun Scoreboard.findTeam(value: LuaValue): PlayerTeam? = when {
    value is LuaTeam -> value.team.takeIf { getPlayerTeam(it.name) === it }
    value.isstring() -> getPlayerTeam(value.tojstring())
    else -> null
}

internal fun Scoreboard.joinTeam(name: String, team: PlayerTeam): Boolean =
    getPlayersTeam(name) === team || addPlayerToTeam(name, team)

internal fun LuaUserdata.boardMethod(board: Scoreboard, action: (Varargs) -> Varargs) =
    object : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs {
            board.checkThread()
            return action(if (args.arg1() === this@boardMethod) args.subargs(2) else args)
        }
    }

class LuaTeam(val team: PlayerTeam) : LuaUserdata(team) {
    private val board get() = team.scoreboard
    private fun active() = board.getPlayerTeam(team.name) === team

    private fun method(action: (Varargs) -> LuaValue) = boardMethod(board) {
        if (active()) action(it) else FALSE
    }

    override fun typename() = "team"
    override fun tojstring() = "LuaTeam(${team.name})"

    override fun get(key: LuaValue): LuaValue {
        board.checkThread()
        return when (key.tojstring()) {
            "name" -> valueOf(team.name)
            "exists" -> valueOf(active())
            "displayName", "display_name" -> valueOf(team.displayName.string)
            "prefix" -> valueOf(team.playerPrefix.string)
            "suffix" -> valueOf(team.playerSuffix.string)
            "color" -> team.color.orElse(null)?.let { valueOf(it.serializedName) } ?: NIL
            "friendlyFire", "friendly_fire" -> valueOf(team.isAllowFriendlyFire)
            "seeFriendlyInvisibles", "see_friendly_invisibles" -> valueOf(team.canSeeFriendlyInvisibles())
            "nameTagVisibility", "name_tag_visibility" -> valueOf(team.nameTagVisibility.serializedName)
            "deathMessageVisibility", "death_message_visibility" -> valueOf(team.deathMessageVisibility.serializedName)
            "collisionRule", "collision_rule" -> valueOf(team.collisionRule.serializedName)
            "members", "players" -> LuaValue.listOf(team.players.sorted().map { valueOf(it) }.toTypedArray())
            "size" -> valueOf(team.players.size)
            "addPlayer", "add_player", "addMember" -> method { args ->
                val name = args.arg1().scoreName() ?: return@method FALSE
                valueOf(board.joinTeam(name, team))
            }
            "hasPlayer", "has_player", "hasMember" -> method { args ->
                valueOf(args.arg1().scoreName()?.let { board.getPlayersTeam(it) === team } == true)
            }
            "removePlayer", "remove_player", "removeMember" -> method { args ->
                val name = args.arg1().scoreName() ?: return@method FALSE
                valueOf(board.getPlayersTeam(name) === team && board.removePlayerFromTeam(name))
            }
            "clear" -> method {
                for (member in team.players.toList()) board.removePlayerFromTeam(member, team)
                TRUE
            }
            "setSidebar", "set_sidebar" -> method { args ->
                val slot = team.color.orElse(null)?.displaySlot() ?: return@method FALSE
                val objective = if (args.arg1().isnil()) null else board.findObjective(args.arg1()) ?: return@method FALSE
                board.setDisplayObjective(slot, objective)
                TRUE
            }
            "remove" -> method {
                board.removePlayerTeam(team)
                TRUE
            }
            else -> super.get(key)
        }
    }

    override fun set(key: LuaValue, value: LuaValue) {
        board.checkThread()
        if (!active()) throw LuaError("Team has been removed")
        fun text() = value.toComponent() ?: throw LuaError("Expected a string or component")
        fun visibility() = Team.Visibility.entries.firstOrNull {
            it.serializedName.equals(value.checkjstring(), true)
        } ?: throw LuaError("Unknown team visibility")
        when (key.tojstring()) {
            "displayName", "display_name" -> team.displayName = text()
            "prefix" -> team.setPlayerPrefix(text())
            "suffix" -> team.setPlayerSuffix(text())
            "color" -> team.color = if (value.isnil()) Optional.empty() else Optional.of(
                TeamColor.byName(value.checkjstring().lowercase()) ?: throw LuaError("Unknown team color")
            )
            "friendlyFire", "friendly_fire" -> team.setAllowFriendlyFire(value.checkboolean())
            "seeFriendlyInvisibles", "see_friendly_invisibles" -> team.setSeeFriendlyInvisibles(value.checkboolean())
            "nameTagVisibility", "name_tag_visibility" -> team.nameTagVisibility = visibility()
            "deathMessageVisibility", "death_message_visibility" -> team.deathMessageVisibility = visibility()
            "collisionRule", "collision_rule" -> team.collisionRule = Team.CollisionRule.entries.firstOrNull {
                it.serializedName.equals(value.checkjstring(), true)
            } ?: throw LuaError("Unknown team collision rule")
            else -> throw LuaError("Unknown or read-only team field: $key")
        }
    }
}
