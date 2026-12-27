package com.nekiplay.neoscripts.common.mixins;

import com.mojang.brigadier.CommandDispatcher;
import com.nekiplay.neoscripts.common.CommandTree;
import net.minecraft.commands.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Commands.class)
abstract class CommandsMixin implements CommandTree {
    @Shadow @Final @Mutable private ParseBox parseBox;
    @Shadow @Final @Mutable private SuggestionBox suggestionBox;
    @Unique private CommandDispatcher<CommandSourceStack> neo$tree;

    // 26.4 stores separate parsing and suggestion trees after registration.
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/SuggestionBox;fromFullTree(Lcom/mojang/brigadier/CommandDispatcher;)Lnet/minecraft/commands/SuggestionBox;"), index = 0)
    private CommandDispatcher<CommandSourceStack> neo$capture(CommandDispatcher<CommandSourceStack> tree) {
        return neo$tree = tree;
    }

    public CommandDispatcher<CommandSourceStack> neo$dispatcher() { return neo$tree; }

    public void neo$refresh() {
        parseBox = ParseBox.fromFullTree(neo$tree);
        suggestionBox = SuggestionBox.fromFullTree(neo$tree);
    }
}
