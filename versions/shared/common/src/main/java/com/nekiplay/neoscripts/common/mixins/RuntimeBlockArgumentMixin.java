package com.nekiplay.neoscripts.common.mixins;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.nekiplay.neoscripts.common.features.lua.RuntimeItems;
import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks;
import net.minecraft.commands.arguments.blocks.BlockStateArgument;
import net.minecraft.commands.arguments.blocks.BlockInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

@Mixin(BlockStateArgument.class)
abstract class RuntimeBlockArgumentMixin {
    // Only resolve exact custom IDs. Vanilla still parses positions and modes and checks permissions.
    // #if MC_26_4
    //| @Inject(method = "parse(Lcom/mojang/brigadier/StringReader;Lnet/minecraft/commands/ParseContext;)Lnet/minecraft/commands/arguments/blocks/BlockInput;",
    // #else
    @Inject(method = "parse(Lcom/mojang/brigadier/StringReader;)Lnet/minecraft/commands/arguments/blocks/BlockInput;",
    // #endif
            at = @At("HEAD"), cancellable = true)
    // #if MC_26_4
    //| private void neo$parseBlock(StringReader reader, net.minecraft.commands.ParseContext parseContext, CallbackInfoReturnable<BlockInput> ci) {
    // #else
    private void neo$parseBlock(StringReader reader, CallbackInfoReturnable<BlockInput> ci) {
    // #endif
        if (RuntimeItems.blockIds().isEmpty()) return;
        String token = reader.getRemaining();
        int end = token.indexOf(' ');
        if (end >= 0) token = token.substring(0, end);
        var state = RuntimeBlocks.state(token);
        if (state == null) return;
        reader.setCursor(reader.getCursor() + token.length());
        ci.setReturnValue(new BlockInput(state, java.util.Set.of(), null));
    }

    @Inject(method = "listSuggestions", at = @At("RETURN"), cancellable = true)
    private void neo$suggestBlocks(CommandContext<?> context, SuggestionsBuilder builder,
            CallbackInfoReturnable<CompletableFuture<Suggestions>> ci) {
        if (RuntimeItems.blockIds().isEmpty()) return;
        var extra = builder.createOffset(builder.getStart());
        for (String id : RuntimeItems.blockIds()) {
            if (id.startsWith(builder.getRemainingLowerCase())) extra.suggest(id);
        }
        var suggestions = extra.build();
        if (!suggestions.isEmpty()) ci.setReturnValue(ci.getReturnValue().thenApply(original ->
                Suggestions.merge(builder.getInput(), List.of(original, suggestions))));
    }
}
