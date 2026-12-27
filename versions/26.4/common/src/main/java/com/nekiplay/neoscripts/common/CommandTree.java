package com.nekiplay.neoscripts.common;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionProviderCheck;
import net.minecraft.server.permissions.Permissions;

public interface CommandTree {
    // CommandBox converts the requirement into a serializable permission check.
    static PermissionProviderCheck<CommandSourceStack> requirement(boolean adminOnly) {
        return adminOnly ? Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN))
                : PermissionProviderCheck.ALWAYS_PASS.cast();
    }

    CommandDispatcher<CommandSourceStack> neo$dispatcher();
    void neo$refresh();

    static CommandDispatcher<CommandSourceStack> dispatcher(Commands commands) {
        return ((CommandTree) commands).neo$dispatcher();
    }

    static void refresh(Commands commands) {
        ((CommandTree) commands).neo$refresh();
    }
}
