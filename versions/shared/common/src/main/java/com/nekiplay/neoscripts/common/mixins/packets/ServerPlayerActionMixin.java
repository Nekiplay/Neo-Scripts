package com.nekiplay.neoscripts.common.mixins.packets;

import com.nekiplay.neoscripts.server.features.lua.ServerSigns;
import com.nekiplay.neoscripts.server.features.modules.misc.LuaEvents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.FilteredText;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerPlayerActionMixin {
    @org.spongepowered.asm.mixin.Unique
    private boolean neoScripts$message(String name, String message) {
        var data = com.nekiplay.neoscripts.server.features.lua.ServerHooks.event(player);
        data.set("message", message);
        return com.nekiplay.neoscripts.server.features.lua.ServerHooks.fire(name, data);
    }

    @WrapMethod(method = "broadcastChatMessage")
    private void neoScripts$chat(net.minecraft.network.chat.PlayerChatMessage message, Operation<Void> original) {
        var data = com.nekiplay.neoscripts.server.features.lua.ServerHooks.event(player);
        data.set("message", message.signedContent());
        if (!com.nekiplay.neoscripts.server.features.lua.ServerHooks.fire("PlayerChat", data)) return;
        String text = data.get("message").tojstring();
        original.call(text.equals(message.signedContent()) ? message :
                message.withUnsignedContent(net.minecraft.network.chat.Component.literal(text)));
    }

    @Inject(method = "performUnsignedChatCommand", at = @At("HEAD"), cancellable = true)
    private void neoScripts$command(String command, CallbackInfo ci) {
        if (!neoScripts$message("PlayerCommand", command)) ci.cancel();
    }

    @Inject(method = "performSignedChatCommand", at = @At("HEAD"), cancellable = true)
    private void neoScripts$signedCommand(net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket packet,
            net.minecraft.network.chat.LastSeenMessages seen, CallbackInfo ci) {
        if (!neoScripts$message("PlayerCommand", packet.command())) ci.cancel();
    }

    @Shadow public ServerPlayer player;
    @Shadow private static double clampHorizontal(double value) { throw new AssertionError(); }
    @Shadow private static double clampVertical(double value) { throw new AssertionError(); }

    @WrapMethod(method = "updateBookContents")
    private void neoScripts$bookEdit(List<FilteredText> pages, int slot, Operation<Void> original) {
        var result = com.nekiplay.neoscripts.server.features.lua.ServerBooks.edit(player, slot, pages, null);
        if (result != null) original.call(result.getPages(), slot);
    }

    @WrapMethod(method = "signBook")
    private void neoScripts$bookSign(FilteredText title, List<FilteredText> pages, int slot, Operation<Void> original) {
        var result = com.nekiplay.neoscripts.server.features.lua.ServerBooks.edit(player, slot, pages, title);
        if (result != null) original.call(result.getTitle(), result.getPages(), slot);
    }

    @WrapMethod(method = "updateSignText")
    private void neoScriptsSubmitSign(ServerboundSignUpdatePacket packet, List<FilteredText> lines, Operation<Void> original) {
        var result = ServerSigns.submit(player, packet, lines);
        if (result != null) original.call(packet, result);
    }

    // After vanilla's thread, teleport and speed checks, before jump and collision handling.
    // #if MC_26_2
    @Inject(method = "handleMovePlayer", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    private void neoScriptsMove(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (!packet.hasPosition()) return;
        Vec3 from = player.position();
        neoScriptsMove(packet.getX(from.x), packet.getY(from.y), packet.getZ(from.z),
                packet.getYRot(player.getYRot()), packet.getXRot(player.getXRot()), ci);
    }

    private void neoScriptsMove(double x, double y, double z, float yaw, float pitch, CallbackInfo ci) {
    // #else
    //| @Inject(method = "handlePlayerPositionChange(DDDFFZZ)V", cancellable = true, at = @At(value = "INVOKE",
    //|     target = "Lnet/minecraft/server/level/ServerPlayer;getBoundingBox()Lnet/minecraft/world/phys/AABB;"))
    //| private void neoScriptsMove(double x, double y, double z, float yaw, float pitch,
    //|                             boolean onGround, boolean horizontalCollision, CallbackInfo ci) {
    // #endif
        Vec3 from = player.position();
        Vec3 to = new Vec3(clampHorizontal(x), clampVertical(y), clampHorizontal(z));
        if (from.equals(to)) return;
        boolean allowed = !com.nekiplay.neoscripts.server.features.lua.ServerHooks.frozen(player) && LuaEvents.allowPlayerMove(player, from, to);
        if (!player.position().equals(from) || player.isRemoved()) {
            ci.cancel();
        } else if (!allowed) {
            player.connection.teleport(from.x, from.y, from.z, yaw, pitch);
            ci.cancel();
        }
    }
}
