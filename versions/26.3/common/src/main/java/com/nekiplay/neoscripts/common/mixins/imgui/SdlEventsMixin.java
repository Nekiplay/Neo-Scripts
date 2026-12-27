package com.nekiplay.neoscripts.common.mixins.imgui;

import com.mojang.blaze3d.platform.SDLEventHandler;
import com.nekiplay.neoscripts.client.imgui.ScriptRenderer;
import org.lwjgl.sdl.SDL_Event;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

@Mixin(SDLEventHandler.class)
abstract class SdlEventsMixin {
    @WrapOperation(method = "pollEvents", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/sdl/SDLEvents;SDL_PollEvent(Lorg/lwjgl/sdl/SDL_Event;)Z"))
    private boolean neo$input(SDL_Event event, Operation<Boolean> poll) {
        boolean available = poll.call(event);
        if (available) ScriptRenderer.processEvent(event.address());
        return available;
    }
}
