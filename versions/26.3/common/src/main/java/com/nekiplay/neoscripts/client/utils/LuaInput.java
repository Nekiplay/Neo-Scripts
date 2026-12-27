package com.nekiplay.neoscripts.client.utils;

import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLKeyboard;

import static com.mojang.blaze3d.platform.InputConstants.*;
import static org.lwjgl.sdl.SDLScancode.*;

public final class LuaInput {
    private LuaInput() {}

    // SDL only emits committed text while text input is active. Never take
    // ownership from a vanilla text field or stop another owner's session.
    public static void updateTextInput(boolean listening) {
        var client = Minecraft.getInstance();
        var manager = client.textInputManager();
        if (!listening) {
            manager.stopTextInput(LuaInput.class);
        } else if (!SDLKeyboard.SDL_TextInputActive(client.getWindow().handle())) {
            manager.startTextInput(LuaInput.class);
        }
    }

    // Only translate at the Lua boundary. Minecraft key bindings use SDL scancodes.
    public static int key(int code) {
        if (code >= KEY_A && code <= KEY_Z) return 'A' + code - KEY_A;
        if (code >= KEY_1 && code <= KEY_9) return '1' + code - KEY_1;
        if (code >= KEY_F1 && code <= KEY_F12) return 290 + code - KEY_F1;
        if (code >= KEY_F13 && code <= KEY_F24) return 302 + code - KEY_F13;
        if (code >= KEY_NUMPAD1 && code <= KEY_NUMPAD9) return 321 + code - KEY_NUMPAD1;
        return switch (code) {
            case KEY_0 -> '0';
            case KEY_SPACE -> ' ';
            case KEY_APOSTROPHE -> 39;
            case KEY_COMMA -> ',';
            case KEY_MINUS -> '-';
            case KEY_PERIOD -> '.';
            case KEY_SLASH -> '/';
            case KEY_SEMICOLON -> ';';
            case KEY_EQUALS -> '=';
            case KEY_LBRACKET -> '[';
            case KEY_BACKSLASH -> 92;
            case KEY_RBRACKET -> ']';
            case KEY_GRAVE -> 96;
            case KEY_ESCAPE -> 256;
            case KEY_RETURN -> 257;
            case KEY_TAB -> 258;
            case KEY_BACKSPACE -> 259;
            case KEY_INSERT -> 260;
            case KEY_DELETE -> 261;
            case KEY_RIGHT -> 262;
            case KEY_LEFT -> 263;
            case KEY_DOWN -> 264;
            case KEY_UP -> 265;
            case KEY_PAGEUP -> 266;
            case KEY_PAGEDOWN -> 267;
            case KEY_HOME -> 268;
            case KEY_END -> 269;
            case KEY_CAPSLOCK -> 280;
            case KEY_SCROLLLOCK -> 281;
            case KEY_NUMLOCK -> 282;
            case KEY_PRINTSCREEN -> 283;
            case KEY_PAUSE -> 284;
            case KEY_NUMPAD0 -> 320;
            case SDL_SCANCODE_KP_PERIOD -> 330;
            case SDL_SCANCODE_KP_DIVIDE -> 331;
            case KEY_MULTIPLY -> 332;
            case SDL_SCANCODE_KP_MINUS -> 333;
            case KEY_ADD -> 334;
            case KEY_NUMPADENTER -> 335;
            case KEY_NUMPADEQUALS -> 336;
            case KEY_LSHIFT -> 340;
            case KEY_LCONTROL -> 341;
            case KEY_LALT -> 342;
            case KEY_LGUI -> 343;
            case KEY_RSHIFT -> 344;
            case KEY_RCONTROL -> 345;
            case KEY_RALT -> 346;
            case KEY_RGUI -> 347;
            case SDL_SCANCODE_APPLICATION -> 348;
            default -> -1;
        };
    }
}
