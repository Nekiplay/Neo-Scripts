package com.nekiplay.neoscripts.common.mixins.packets;

import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks;
import com.nekiplay.neoscripts.common.network.CarrierView;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientboundLevelChunkPacketData.class)
public abstract class CarrierChunkMixin {
    @Unique private byte[] neoScripts$vanilla;

    // Chunks are serialized before a recipient is known. Rebuild only affected palettes,
    // including unused palette entries that a vanilla client could not decode.
    @Inject(method = "<init>(Lnet/minecraft/world/level/chunk/LevelChunk;)V", at = @At("RETURN"))
    private void neoScripts$prepare(LevelChunk chunk, CallbackInfo ci) {
        LevelChunkSection[] sections = chunk.getSections();
        FriendlyByteBuf out = null;
        try {
            for (int i = 0; i < sections.length; i++) {
                var section = sections[i];
                if (section.maybeHas(state -> RuntimeBlocks.INSTANCE.isCarrier(state.getBlock()))) {
                    if (out == null) {
                        out = new FriendlyByteBuf(Unpooled.buffer());
                        for (int j = 0; j < i; j++) sections[j].write(out);
                    }
                    var states = new PalettedContainer<>(Blocks.AIR.defaultBlockState(), CarrierView.projectedStrategy());
                    for (int y = 0; y < 16; y++)
                        for (int z = 0; z < 16; z++)
                            for (int x = 0; x < 16; x++)
                                states.set(x, y, z, CarrierView.project(section.getBlockState(x, y, z)));
                    section = new LevelChunkSection(states, section.getBiomes());
                }
                if (out != null) section.write(out);
            }
            if (out != null) {
                neoScripts$vanilla = new byte[out.readableBytes()];
                out.readBytes(neoScripts$vanilla);
            }
        } finally {
            if (out != null) out.release();
        }
    }

    // #if MC_26_2
    @Redirect(method = "write", at = @At(value = "FIELD", target = "Lnet/minecraft/network/protocol/game/ClientboundLevelChunkPacketData;buffer:[B"))
    private byte[] neoScripts$buffer(ClientboundLevelChunkPacketData data) {
        return neoScripts$vanilla != null && CarrierView.VANILLA.isBound() ? neoScripts$vanilla : buffer;
    }

    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private byte[] buffer;
    // #else
    //| // 26.3+ encodes heightmaps, section bytes and block entities via a composite codec.
    //| // Wrap only the section getter so the codec writes the matching length and bytes.
    //| @org.spongepowered.asm.mixin.injection.ModifyArg(method = "<clinit>", index = 3,
    //|     at = @At(value = "INVOKE", target = "Lnet/minecraft/network/codec/StreamCodec;composite("
    //|         + "Lnet/minecraft/network/codec/StreamCodec;Ljava/util/function/Function;"
    //|         + "Lnet/minecraft/network/codec/StreamCodec;Ljava/util/function/Function;"
    //|         + "Lnet/minecraft/network/codec/StreamCodec;Ljava/util/function/Function;"
    //|         + "Lcom/mojang/datafixers/util/Function3;)Lnet/minecraft/network/codec/StreamCodec;"))
    //| private static java.util.function.Function<ClientboundLevelChunkPacketData, byte[]> neoScripts$sectionGetter(
    //|         java.util.function.Function<ClientboundLevelChunkPacketData, byte[]> original) {
    //|     return data -> {
    //|         byte[] vanilla = ((CarrierChunkMixin) (Object) data).neoScripts$vanilla;
    //|         return vanilla != null && CarrierView.VANILLA.isBound() ? vanilla : original.apply(data);
    //|     };
    //| }
    // #endif
}
