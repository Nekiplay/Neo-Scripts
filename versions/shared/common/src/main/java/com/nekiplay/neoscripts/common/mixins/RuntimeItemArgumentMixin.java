package com.nekiplay.neoscripts.common.mixins;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.nekiplay.neoscripts.common.features.lua.RuntimeItems;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.commands.arguments.item.ItemInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

@Mixin(ItemArgument.class)
abstract class RuntimeItemArgumentMixin {
    // Only resolve exact custom IDs. Vanilla still parses selectors and counts and checks permissions.
    // #if MC_26_4
    //| @Inject(method = "parse(Lcom/mojang/brigadier/StringReader;Lnet/minecraft/commands/ParseContext;)Lnet/minecraft/commands/arguments/item/ItemInput;",
    // #else
    @Inject(method = "parse(Lcom/mojang/brigadier/StringReader;)Lnet/minecraft/commands/arguments/item/ItemInput;",
    // #endif
            at = @At("HEAD"), cancellable = true)
    // #if MC_26_4
    //| private void neo$parseItem(StringReader reader, net.minecraft.commands.ParseContext parseContext, CallbackInfoReturnable<ItemInput> ci) {
    // #else
    private void neo$parseItem(StringReader reader, CallbackInfoReturnable<ItemInput> ci) {
    // #endif
        if (RuntimeItems.ids().isEmpty()) return;
        String token = reader.getRemaining();
        int end = token.indexOf(' ');
        if (end >= 0) token = token.substring(0, end);
        var stack = RuntimeItems.stack(token);
        if (stack == null) return;
        reader.setCursor(reader.getCursor() + token.length());
        ci.setReturnValue(new ItemInput(stack.typeHolder(), stack.getComponentsPatch()));
    }

    @Inject(method = "listSuggestions", at = @At("RETURN"), cancellable = true)
    private void neo$suggestItems(CommandContext<?> context, SuggestionsBuilder builder,
            CallbackInfoReturnable<CompletableFuture<Suggestions>> ci) {
        if (RuntimeItems.ids().isEmpty()) return;
        var extra = builder.createOffset(builder.getStart());
        for (String id : RuntimeItems.ids()) {
            if (id.startsWith(builder.getRemainingLowerCase())) extra.suggest(id);
        }
        var suggestions = extra.build();
        if (!suggestions.isEmpty()) ci.setReturnValue(ci.getReturnValue().thenApply(original ->
                Suggestions.merge(builder.getInput(), List.of(original, suggestions))));
    }
}
