package com.nekiplay.neoscripts.common.mixins.entity;

import com.nekiplay.neoscripts.server.features.lua.PlayerViews;
import com.nekiplay.neoscripts.server.features.lua.ViewTracker;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntityMixin implements ViewTracker {
    @Shadow @Final private Entity entity;
    @Shadow public abstract void removePlayer(ServerPlayer viewer);
    @Shadow public abstract void updatePlayer(ServerPlayer viewer);

    @Override public void refreshViewer(ServerPlayer viewer) {
        updatePlayer(viewer);
    }

    @Inject(method = "updatePlayer", at = @At("HEAD"), cancellable = true)
    private void neoScripts$visibility(ServerPlayer viewer, CallbackInfo ci) {
        if (PlayerViews.hidden(viewer, entity)) {
            removePlayer(viewer);
            ci.cancel();
        }
    }
}
