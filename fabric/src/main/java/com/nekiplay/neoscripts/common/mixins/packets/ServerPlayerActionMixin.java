package com.nekiplay.neoscripts.common.mixins.packets;

import com.nekiplay.neoscripts.server.features.lua.ServerSigns;
import com.nekiplay.neoscripts.server.features.modules.misc.LuaEvents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.FilteredText;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerPlayerActionMixin {
    @Shadow public ServerPlayer player;
    @Shadow private static double clampHorizontal(double value) { throw new AssertionError(); }
    @Shadow private static double clampVertical(double value) { throw new AssertionError(); }

    @Inject(method = "updateSignText", at = @At("HEAD"), cancellable = true)
    private void neoScriptsSubmitSign(ServerboundSignUpdatePacket packet, List<FilteredText> lines, CallbackInfo ci) {
        if (ServerSigns.submit(player, packet, lines)) ci.cancel();
    }

    // After vanilla's thread, teleport and speed checks, before jump and collision handling.
    @Inject(method = "handleMovePlayer", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private void neoScriptsMove(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (!packet.hasPosition()) return;
        Vec3 from = player.position();
        Vec3 to = new Vec3(clampHorizontal(packet.getX(from.x)), clampVertical(packet.getY(from.y)),
                           clampHorizontal(packet.getZ(from.z)));
        if (from.equals(to)) return;
        boolean allowed = LuaEvents.allowPlayerMove(player, from, to);
        if (!player.position().equals(from) || player.isRemoved()) {
            ci.cancel();
        } else if (!allowed) {
            player.connection.teleport(from.x, from.y, from.z, packet.getYRot(player.getYRot()), packet.getXRot(player.getXRot()));
            ci.cancel();
        }
    }
}
