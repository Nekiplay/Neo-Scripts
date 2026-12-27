package com.nekiplay.neoscripts.common.mixins.gui;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.nekiplay.neoscripts.client.features.lua.ClientClose;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ClientPacketListener.class)
public abstract class ClientMessagesMixin {
    @WrapMethod(method = "sendChat")
    private void neoScripts$chat(String text, Operation<Void> original) {
        String result = ClientClose.message("PlayerChat", text, false);
        if (result != null) original.call(result);
    }

    @WrapMethod(method = "sendCommand")
    private void neoScripts$command(String text, Operation<Void> original) {
        String result = ClientClose.message("PlayerCommand", text, false);
        if (result != null) original.call(result);
    }

    @WrapMethod(method = "handleOpenBook")
    private void neoScripts$book(net.minecraft.network.protocol.game.ClientboundOpenBookPacket packet, Operation<Void> original) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (!mc.isSameThread() || mc.player == null ||
                // #if MC_26_2
                com.nekiplay.neoscripts.client.features.lua.ClientBooks.opening(mc.player.getItemInHand(packet.getHand()))) original.call(packet);
                // #else
                //| com.nekiplay.neoscripts.client.features.lua.ClientBooks.opening(mc.player.getItemInHand(packet.hand()))) original.call(packet);
                // #endif
    }

    @WrapMethod(method = "handleSystemChat")
    private void neoScripts$system(ClientboundSystemChatPacket packet, Operation<Void> original) {
        if (!net.minecraft.client.Minecraft.getInstance().isSameThread()) {
            original.call(packet);
            return;
        }
        String text = packet.content().getString();
        String result = ClientClose.message("SystemMessage", text, packet.overlay());
        if (result != null) original.call(result.equals(text) ? packet :
                new ClientboundSystemChatPacket(Component.literal(result), packet.overlay()));
    }
}
