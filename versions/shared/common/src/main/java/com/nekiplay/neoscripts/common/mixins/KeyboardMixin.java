package com.nekiplay.neoscripts.common.mixins;

import com.nekiplay.neoscripts.client.events.KeyEvent;
import com.nekiplay.neoscripts.client.utils.misc.input.Input;
import com.nekiplay.neoscripts.client.utils.misc.input.KeyAction;
import com.nekiplay.neoscripts.client.features.lua.ClientKeybinds;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.world.InteractionResult;
// #if MC_26_2
import org.lwjgl.glfw.GLFW;
// #else
//| import com.mojang.blaze3d.platform.InputConstants;
// #endif
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardMixin {
    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void neoScriptsCharTyped(long window, net.minecraft.client.input.CharacterEvent input, CallbackInfo ci) {
        if (!com.nekiplay.neoscripts.client.features.modules.impl.misc.LuaEvents.onCharTyped(input.codepointAsString())) {
            ci.cancel();
        }
    }

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    public void onKey(long window, int action, net.minecraft.client.input.KeyEvent input, CallbackInfo ci) {
        // #if MC_26_2
        if (input.input() != GLFW.GLFW_KEY_UNKNOWN) {
        // #else
        //| if (input.input() != InputConstants.UNKNOWN.getValue()) {
        // #endif
            int modifiers = input.modifiers();
            // on Linux/X11 the modifier is not active when the key is pressed and still active when the key is released
            // https://github.com/glfw/glfw/issues/1630
            // #if MC_26_2
            if (action == GLFW.GLFW_PRESS) {
            // #else
            //| if (action == InputConstants.PRESS) {
            // #endif
                modifiers |= Input.getModifier(input.input());
            // #if MC_26_2
            } else if (action == GLFW.GLFW_RELEASE) {
            // #else
            //| } else if (action == InputConstants.RELEASE) {
            // #endif
                modifiers &= ~Input.getModifier(input.input());
            }

            // #if MC_26_2
            Input.setKeyState(input.input(), action != GLFW.GLFW_RELEASE);
            // #else
            //| Input.setKeyState(input.input(), action != InputConstants.RELEASE);
            // #endif

            InteractionResult result = KeyEvent.EVENT.invoker().onKeyEvent(new KeyEvent(input.input(), modifiers, KeyAction.get(action)));

            if (ClientKeybinds.cancel(window, input, KeyAction.get(action)) || result == InteractionResult.FAIL) {
                ci.cancel();
            }
        }
    }
}
