package com.nekiplay.neoscripts.client.features.lua

import com.nekiplay.neoscripts.client.sugar.getFormattedString
import com.nekiplay.neoscripts.common.mixins.PlayerListHudAccessor
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.numbers.StyledFormat
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerScoreEntry
import net.minecraft.world.scores.PlayerTeam
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

internal object HudLists {
    fun tabPlayers(): LuaValue {
        val mc = Minecraft.getInstance()
        if (!mc.options.keyPlayerList.isDown || mc.gui.screen() != null) return LuaValue.NIL
        val tab = mc.gui.hud.tabList
        val players = LuaTable()
        (tab as PlayerListHudAccessor).collectPlayerEntries_neoscripts().forEachIndexed { index, info ->
            players.set(index + 1, LuaTable().apply {
                set("name", tab.getNameForDisplay(info).getFormattedString())
                set("profileName", info.profile.name)
                set("showHat", LuaValue.valueOf(info.showHat()))
                set("latency", info.latency)
            })
        }
        return players
    }

    fun sidebar(): LuaValue {
        val player = Minecraft.getInstance().player ?: return LuaValue.NIL
        val board = player.level().scoreboard
        val slot = board.getPlayersTeam(player.scoreboardName)?.color?.orElse(null)?.displaySlot()
        val objective = slot?.let { board.getDisplayObjective(it) }
            ?: board.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return LuaValue.NIL
        val format = objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT)
        val rows = LuaTable()
        board.listPlayerScores(objective).filterNot { it.isHidden }
            .sortedWith(compareByDescending<PlayerScoreEntry> { it.value() }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.owner() })
            .take(15).forEachIndexed { index, entry ->
                val team = board.getPlayersTeam(entry.owner())
                val name = PlayerTeam.formatNameForTeam(team, entry.ownerName())
                rows.set(index + 1, LuaTable().apply {
                    set("name", name.getFormattedString())
                    set("score", entry.formatValue(format).getFormattedString())
                })
            }
        return LuaTable().apply {
            set("title", objective.displayName.getFormattedString())
            set("rows", rows)
        }
    }
}
