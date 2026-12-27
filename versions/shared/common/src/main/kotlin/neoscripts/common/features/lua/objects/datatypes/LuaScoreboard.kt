package com.nekiplay.neoscripts.common.features.lua.objects.datatypes

import com.nekiplay.neoscripts.client.sugar.toComponent
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponent
import com.nekiplay.neoscripts.common.features.lua.objects.datatypes.text.LuaComponentBuilder
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.numbers.BlankFormat
import org.luaj.vm2.LuaError
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.Objective
import net.minecraft.world.scores.ScoreHolder
import net.minecraft.world.scores.Scoreboard
import net.minecraft.world.scores.criteria.ObjectiveCriteria
import org.luaj.vm2.LuaUserdata
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.lib.OneArgFunction
import org.luaj.vm2.lib.TwoArgFunction
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.ZeroArgFunction
import org.luaj.vm2.lib.jse.JavaInstance

internal fun Scoreboard.findObjective(arg: LuaValue?): Objective? = when {
    arg is LuaObjective -> arg.objective.takeIf { getObjective(it.name) === it }
    arg != null && arg.isstring() -> getObjective(arg.tojstring())
    else -> null
}

private fun LuaValue?.holder() = scoreName()?.let { ScoreHolder.forNameOnly(it) }

/**
 * Обёртка над Scoreboard (табло). Работает одинаково на клиенте и на сервере:
 *  - клиент: изменения локальны (видны только этому игроку);
 *  - сервер: изменения через ServerScoreboard автоматически синхронизируются клиентам.
 */
class LuaScoreboard(val scoreboard: Scoreboard) : LuaUserdata(scoreboard) {

    override fun get(key: LuaValue): LuaValue {
        scoreboard.checkThread()
        val result = when (key.tojstring()) {
            "javaClass", "class" -> JavaInstance(scoreboard)

            // Список всех обьективов
            "teams" -> LuaValue.listOf(scoreboard.playerTeams.map { LuaTeam(it) }.toTypedArray())
            "getTeam", "get_team" -> return boardMethod(scoreboard) { args ->
                scoreboard.findTeam(args.arg1())?.let { LuaTeam(it) } ?: NIL
            }
            "getPlayerTeam", "get_player_team" -> return boardMethod(scoreboard) { args ->
                val name = args.arg1().scoreName() ?: return@boardMethod NIL
                scoreboard.getPlayersTeam(name)?.let { LuaTeam(it) } ?: NIL
            }
            "createTeam", "create_team", "addTeam" -> return boardMethod(scoreboard) { args ->
                val name = args.checkjstring(1)
                if (name.isBlank() || scoreboard.getPlayerTeam(name) != null) return@boardMethod NIL
                val title = if (args.isnil(2)) null else args.arg(2).toComponent() ?: return@boardMethod NIL
                val team = scoreboard.addPlayerTeam(name)
                if (title != null) team.displayName = title
                LuaTeam(team)
            }
            "removeTeam", "remove_team" -> return boardMethod(scoreboard) { args ->
                val team = scoreboard.findTeam(args.arg1()) ?: return@boardMethod FALSE
                scoreboard.removePlayerTeam(team)
                TRUE
            }
            "addPlayerToTeam", "add_player_to_team" -> return boardMethod(scoreboard) { args ->
                val name = args.arg1().scoreName() ?: return@boardMethod FALSE
                val team = scoreboard.findTeam(args.arg(2)) ?: return@boardMethod FALSE
                valueOf(scoreboard.joinTeam(name, team))
            }
            "removePlayerFromTeam", "remove_player_from_team" -> return boardMethod(scoreboard) { args ->
                val name = args.arg1().scoreName() ?: return@boardMethod FALSE
                valueOf(scoreboard.removePlayerFromTeam(name))
            }
            "objectives" -> {
                val table = tableOf()
                scoreboard.getObjectives().forEachIndexed { index, objective ->
                    table.set(index + 1, LuaObjective(scoreboard, objective))
                }
                table
            }

            // Доступные имена слотов отображения ("list", "sidebar", "below_name", "sidebar.team.gold", ...)
            "display_slots", "displaySlots" -> {
                val table = tableOf()
                DisplaySlot.values().forEachIndexed { index, slot ->
                    table.set(index + 1, valueOf(slot.getSerializedName()))
                }
                table
            }

            "get_objective", "getObjective" -> GetObjectiveFunction()
            "create_objective", "add_objective", "createObjective", "addObjective" -> CreateObjectiveFunction()
            "remove_objective", "delete_objective", "removeObjective", "deleteObjective" -> RemoveObjectiveFunction()

            "get_score", "getScore" -> GetScoreFunction()
            "set_score", "setScore" -> SetScoreFunction()
            "add_score", "addScore" -> AddScoreFunction()
            "reset_score", "remove_score", "resetScore", "removeScore" -> ResetScoreFunction()
            "list_scores", "listScores" -> ListScoresFunction()

            "get_display", "getDisplay" -> GetDisplayFunction()
            "set_display", "setDisplay" -> SetDisplayFunction()

            else -> super.get(key)
        }
        return if (result.isfunction()) boardMethod(scoreboard) { result.invoke(it) } else result
    }

    override fun typename(): String = "scoreboard"
    override fun tojstring(): String = "LuaScoreboard"


    private fun parseDisplaySlot(arg: LuaValue?): DisplaySlot? {
        if (arg == null) return null
        if (arg.isnumber() && arg.isint()) {
            val id = arg.toint()
            if (id >= 0 && id < DisplaySlot.values().size) {
                return DisplaySlot.entries[id]
            }
            return null
        }
        if (!arg.isstring()) return null
        val name = arg.tojstring()
        for (slot in DisplaySlot.entries) {
            if (slot.serializedName.equals(name, ignoreCase = true) ||
                slot.name.equals(name, ignoreCase = true)
            ) {
                return slot
            }
        }
        return null
    }

    private fun parseCriteria(name: String): ObjectiveCriteria {
        return ObjectiveCriteria.byName(name).orElse(ObjectiveCriteria.DUMMY)
    }

    /**
     * sb:get_objective("имя") -> objective | nil
     */
    private inner class GetObjectiveFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val objective = scoreboard.findObjective(arg) ?: return NIL
            return LuaObjective(scoreboard, objective)
        }
    }

    /**
     * sb:create_objective("имя"[, criteria][, displayName][, renderType]) -> objective | false
     * criteria по умолчанию "dummy", renderType — "integer".
     */
    private inner class CreateObjectiveFunction : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            if (!args.isstring(1)) return NIL
            val name = args.arg1().tojstring()
            val criteriaName = args.optjstring(2, "dummy")
            val displayName = if (args.isnil(3)) Component.literal(name) else args.arg(3).toComponent() ?: return NIL
            val renderTypeName = args.optjstring(4, "integer")

            val criteria = parseCriteria(criteriaName)
            val renderType = ObjectiveCriteria.RenderType.byId(renderTypeName)

            return try {
                val objective = scoreboard.addObjective(
                    name,
                    criteria,
                    displayName,
                    renderType,
                    true,
                    null
                )
                LuaObjective(scoreboard, objective)
            } catch (_: Exception) {
                FALSE
            }
        }
    }

    /**
     * sb:remove_objective("имя") -> boolean
     */
    private inner class RemoveObjectiveFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val objective = scoreboard.findObjective(arg) ?: return FALSE
            return try {
                scoreboard.removeObjective(objective)
                TRUE
            } catch (_: Exception) {
                FALSE
            }
        }
    }

    /**
     * sb:get_score("обьектив", "держатель") -> number | nil
     */
    private inner class GetScoreFunction : TwoArgFunction() {
        override fun call(arg1: LuaValue?, arg2: LuaValue?): LuaValue {
            val objective = scoreboard.findObjective(arg1) ?: return NIL
            val holder = arg2.holder() ?: return NIL
            val info = scoreboard.getPlayerScoreInfo(holder, objective) ?: return NIL
            return valueOf(info.value())
        }
    }

    /**
     * sb:set_score("обьектив", "держатель", значение) -> boolean
     */
    private inner class SetScoreFunction : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            val objective = scoreboard.findObjective(args.arg1()) ?: return NIL
            val holder = args.arg(2).holder() ?: return NIL
            if (!args.isnumber(3)) return NIL
            return try {
                scoreboard.getOrCreatePlayerScore(holder, objective)
                    .set(args.arg(3).toint())
                TRUE
            } catch (_: Exception) {
                FALSE
            }
        }
    }

    /**
     * sb:add_score("обьектив", "держатель", дельта) -> boolean
     */
    private inner class AddScoreFunction : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            val objective = scoreboard.findObjective(args.arg1()) ?: return NIL
            val holder = args.arg(2).holder() ?: return NIL
            if (!args.isnumber(3)) return NIL
            return try {
                scoreboard.getOrCreatePlayerScore(holder, objective)
                    .add(args.arg(3).toint())
                TRUE
            } catch (_: Exception) {
                FALSE
            }
        }
    }

    /**
     * sb:reset_score("обьектив", "держатель") -> boolean
     */
    private inner class ResetScoreFunction : TwoArgFunction() {
        override fun call(arg1: LuaValue?, arg2: LuaValue?): LuaValue {
            val objective = scoreboard.findObjective(arg1) ?: return NIL
            val holder = arg2.holder() ?: return NIL
            return try {
                scoreboard.resetSinglePlayerScore(holder, objective)
                TRUE
            } catch (_: Exception) {
                FALSE
            }
        }
    }

    /**
     * sb:list_scores("обьектив") -> { { owner = "...", value = n, display = "..." }, ... }
     */
    private inner class ListScoresFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val objective = scoreboard.findObjective(arg) ?: return NIL
            val table = tableOf()
            var index = 1
            for (entry in scoreboard.listPlayerScores(objective)) {
                table.set(index++, scoreEntryToTable(entry))
            }
            return table
        }
    }

    /**
     * sb:get_display("sidebar") -> objective | nil
     */
    private inner class GetDisplayFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val slot = parseDisplaySlot(arg) ?: return NIL
            val objective = scoreboard.getDisplayObjective(slot) ?: return NIL
            return LuaObjective(scoreboard, objective)
        }
    }

    /**
     * sb:set_display("sidebar", "обьектив") / sb:set_display("sidebar", nil) -> boolean
     */
    private inner class SetDisplayFunction : VarArgFunction() {
        override fun invoke(args: Varargs): LuaValue {
            val slot = parseDisplaySlot(args.arg1()) ?: return NIL
            return try {
                val objective = if (args.isnil(2)) null else scoreboard.findObjective(args.arg(2)) ?: return FALSE
                scoreboard.setDisplayObjective(slot, objective)
                TRUE
            } catch (_: Exception) {
                FALSE
            }
        }
    }

    companion object {
        internal fun scoreEntryToTable(entry: net.minecraft.world.scores.PlayerScoreEntry): LuaValue {
            val entryTable = tableOf()
            entryTable.set("owner", valueOf(entry.owner()))
            entryTable.set("value", valueOf(entry.value()))
            entryTable.set(
                "display",
                entry.display()?.let { valueOf(it.string) } ?: NIL
            )
            return entryTable
        }
    }
}

/**
 * Обёртка над отдельным обьективом табло.
 */
class LuaObjective(val scoreboard: Scoreboard, val objective: Objective) : LuaUserdata(objective) {

    override fun get(key: LuaValue): LuaValue {
        scoreboard.checkThread()
        val result = when (key.tojstring()) {
            "javaClass", "class" -> JavaInstance(objective)

            "name" -> valueOf(objective.name)
            "display_name", "displayName" -> valueOf(objective.displayName.string)
            "hideNumbers", "hide_numbers" -> valueOf(objective.numberFormat() is BlankFormat)
            "setLine", "set_line" -> object : VarArgFunction() {
                override fun invoke(args: Varargs): LuaValue {
                    val holder = args.arg1().holder() ?: return FALSE
                    val text = args.arg(2).toComponent() ?: return FALSE
                    if (objective.criteria.isReadOnly) return FALSE
                    val score = args.checkint(3)
                    val entry = scoreboard.getOrCreatePlayerScore(holder, objective)
                    entry.set(score)
                    entry.display(text)
                    return TRUE
                }
            }
            "clear" -> object : ZeroArgFunction() {
                override fun call(): LuaValue {
                    for (entry in scoreboard.listPlayerScores(objective).toList()) {
                        scoreboard.resetSinglePlayerScore(ScoreHolder.forNameOnly(entry.owner()), objective)
                    }
                    return TRUE
                }
            }
            "criteria" -> valueOf(objective.criteria.getName())
            "render_type", "renderType" -> valueOf(objective.renderType.getId())

            "get_score", "getScore" -> GetScoreFunction()
            "set_score", "setScore" -> SetScoreFunction()
            "add_score", "addScore" -> AddScoreFunction()
            "increment_score", "incrementScore" -> IncrementScoreFunction()
            "reset_score", "remove_score", "resetScore", "removeScore" -> ResetScoreFunction()
            "list_scores", "listScores" -> ListScoresFunction()

            else -> super.get(key)
        }
        if (!result.isfunction()) return result
        return boardMethod(scoreboard) {
            if (scoreboard.getObjective(objective.name) !== objective) return@boardMethod NIL
            result.invoke(it)
        }
    }

    override fun set(key: LuaValue, value: LuaValue) {
        scoreboard.checkThread()
        if (scoreboard.getObjective(objective.name) !== objective) throw LuaError("Objective has been removed")
        when (key.tojstring()) {
            "hideNumbers", "hide_numbers" -> objective.setNumberFormat(if (value.checkboolean()) BlankFormat.INSTANCE else null)
            "display_name", "displayName" -> when {
                value.isstring() -> objective.displayName = Component.literal(value.tojstring())
                value is LuaComponent -> objective.displayName = value.component.copy()
                value is LuaComponentBuilder -> objective.displayName = value.buildComponent()
            }
            "render_type", "renderType" -> {
                if (value.isstring()) {
                    objective.renderType = ObjectiveCriteria.RenderType.byId(value.tojstring())
                }
            }
        }
    }

    override fun typename(): String = "objective"
    override fun tojstring(): String = "LuaObjective(${objective.name})"


    private inner class GetScoreFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val holder = arg.holder() ?: return NIL
            val info = scoreboard.getPlayerScoreInfo(holder, objective) ?: return NIL
            return valueOf(info.value())
        }
    }

    private inner class SetScoreFunction : TwoArgFunction() {
        override fun call(arg1: LuaValue?, arg2: LuaValue?): LuaValue {
            val holder = arg1.holder() ?: return NIL
            if (arg2 == null || !arg2.isnumber()) return NIL
            return try {
                scoreboard.getOrCreatePlayerScore(holder, objective).set(arg2.toint())
                TRUE
            } catch (_: Exception) {
                FALSE
            }
        }
    }

    private inner class AddScoreFunction : TwoArgFunction() {
        override fun call(arg1: LuaValue?, arg2: LuaValue?): LuaValue {
            val holder = arg1.holder() ?: return NIL
            if (arg2 == null || !arg2.isnumber()) return NIL
            return try {
                scoreboard.getOrCreatePlayerScore(holder, objective).add(arg2.toint())
                TRUE
            } catch (_: Exception) {
                FALSE
            }
        }
    }

    private inner class IncrementScoreFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val holder = arg.holder() ?: return NIL
            return try {
                valueOf(scoreboard.getOrCreatePlayerScore(holder, objective).increment())
            } catch (_: Exception) {
                NIL
            }
        }
    }

    private inner class ResetScoreFunction : OneArgFunction() {
        override fun call(arg: LuaValue?): LuaValue {
            val holder = arg.holder() ?: return FALSE
            return try {
                scoreboard.resetSinglePlayerScore(holder, objective)
                TRUE
            } catch (_: Exception) {
                FALSE
            }
        }
    }

    private inner class ListScoresFunction : ZeroArgFunction() {
        override fun call(): LuaValue {
            val table = tableOf()
            var index = 1
            for (entry in scoreboard.listPlayerScores(objective)) {
                table.set(index++, LuaScoreboard.scoreEntryToTable(entry))
            }
            return table
        }
    }
}
