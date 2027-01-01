package com.nekiplay.neoscripts.common.mixins;

import com.nekiplay.neoscripts.client.features.lua.GuiButtons;
import com.nekiplay.neoscripts.client.events.MouseButtonEvent;
import com.nekiplay.neoscripts.client.utils.misc.input.Input;
import com.nekiplay.neoscripts.client.utils.misc.input.KeyAction;
import com.nekiplay.neoscripts.client.features.lua.ClientKeybinds;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.InteractionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// #if MC_26_2
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
// #else
//| import com.mojang.blaze3d.platform.InputConstants;
// #endif

@Mixin(MouseHandler.class)
public abstract class MouseMixin {
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void onMouseButton(long window, MouseButtonInfo input, int action, CallbackInfo info) {
        // #if MC_26_2
        int button = input.input();
        Input.setButtonState(button, action != GLFW_RELEASE);
        // #else
        //| // SDL numbers buttons from one and puts middle before right. Keep Lua's GLFW numbering.
        //| int button = switch (input.input()) {
        //|     case InputConstants.MOUSE_BUTTON_LEFT -> 0;
        //|     case InputConstants.MOUSE_BUTTON_RIGHT -> 1;
        //|     case InputConstants.MOUSE_BUTTON_MIDDLE -> 2;
        //|     default -> input.input() - 1;
        //| };
        //| Input.setButtonState(button, action != InputConstants.RELEASE);
        // #endif
        if (ClientKeybinds.cancel(window, input, KeyAction.get(action)) || GuiButtons.mouse(window, button, action)) {
            info.cancel();
            return;
        }

        InteractionResult result = MouseButtonEvent.EVENT.invoker().onKeyEvent(new MouseButtonEvent(button, KeyAction.get(action)));

        if (result == InteractionResult.FAIL) {
            info.cancel();
        }
    }
}
