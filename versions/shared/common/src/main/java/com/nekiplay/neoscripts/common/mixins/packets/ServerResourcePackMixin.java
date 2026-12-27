package com.nekiplay.neoscripts.common.mixins.packets;

import com.nekiplay.neoscripts.server.features.lua.ServerResourcePacks;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerResourcePackMixin {
    // At RETURN the packet has already been moved onto the server thread.
    @Inject(method = "handleResourcePackResponse", at = @At("RETURN"))
    private void neoScripts$packStatus(ServerboundResourcePackPacket packet, CallbackInfo ci) {
        if ((Object) this instanceof ServerGamePacketListenerImpl connection) {
            ServerResourcePacks.response(connection, packet);
        }
    }

    @Inject(method = "onDisconnect", at = @At("HEAD"))
    private void neoScripts$packDisconnect(CallbackInfo ci) {
        if ((Object) this instanceof ServerGamePacketListenerImpl connection) {
            ServerResourcePacks.disconnect(connection);
        }
    }
}
