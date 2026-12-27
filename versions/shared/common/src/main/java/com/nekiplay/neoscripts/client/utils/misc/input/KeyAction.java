package com.nekiplay.neoscripts.client.utils.misc.input;

// #if MC_26_2
import org.lwjgl.glfw.GLFW;
// #else
//| import com.mojang.blaze3d.platform.InputConstants;
// #endif

public enum KeyAction {
    Press,
    Repeat,
    Release;

    public static KeyAction get(int action) {
        return switch (action) {
            // #if MC_26_2
            case GLFW.GLFW_PRESS -> Press;
            case GLFW.GLFW_RELEASE -> Release;
            // #else
            //| case InputConstants.PRESS -> Press;
            //| case InputConstants.RELEASE -> Release;
            // #endif
            default -> Repeat;
        };
    }
}
