package com.nekiplay.neoscripts.common.mixins.packets;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.nekiplay.neoscripts.common.network.CarrierView;
import com.nekiplay.neoscripts.common.network.ClientSupportKt;
import com.nekiplay.neoscripts.common.network.RegistryView;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(PacketEncoder.class)
public abstract class CarrierEncoderMixin {
    @WrapMethod(method = "encode(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;Lio/netty/buffer/ByteBuf;)V")
    private void neoScripts$encode(ChannelHandlerContext ctx, Packet<?> packet, ByteBuf out, Operation<Void> original) {
        Connection connection = ctx.pipeline().get(Connection.class);
        if (connection != null && connection.getPacketListener() instanceof ServerGamePacketListenerImpl game
                && !ClientSupportKt.hasNeoScripts(game.player)) {
            ScopedValue.where(CarrierView.VANILLA, true).run(() -> original.call(ctx, packet, out));
        } else {
            original.call(ctx, RegistryView.forConnection(connection, packet), out);
        }
    }
}
