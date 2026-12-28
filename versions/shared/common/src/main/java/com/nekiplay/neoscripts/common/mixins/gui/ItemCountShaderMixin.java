package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

@Mixin(GuiGraphicsExtractor.class)
abstract class ItemCountShaderMixin {
    @Inject(method = "itemCount", at = @At("HEAD"))
    private void neo$count(Font font, ItemStack stack, int x, int y, String label, CallbackInfo ci) {
        if (label == null && stack.getCount() == 1) return;
        int width = font.width(label == null ? Integer.toString(stack.getCount()) : label);
        if (width <= 0) return;
        var pose = ((GuiGraphicsExtractor) (Object) this).pose();
        // Vanilla right-aligns the label at x + 17 and adds a one-pixel shadow.
        LuaPostEffects.itemCount((x + 17 - width) * pose.m00() + pose.m20(), (y + 9) * pose.m11() + pose.m21(),
                (width + 1) * pose.m00(), font.lineHeight * pose.m11());
    }
}
