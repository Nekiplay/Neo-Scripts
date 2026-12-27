package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.LuaNativeStages;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import com.mojang.blaze3d.opengl.GlProgram;

@Mixin(GlProgram.class)
abstract class LuaGlProgramMixin {
    // #if MC_26_4
    //| @ModifyArg(method = "link", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL33C;glLinkProgram(I)V"), index = 0)
    // #else
    @ModifyArg(method = "link", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/opengl/GlStateManager;glLinkProgram(I)V"), index = 0)
    // #endif
    private static int neo$attach(int program) {
        LuaNativeStages.attach(program);
        return program;
    }
}
