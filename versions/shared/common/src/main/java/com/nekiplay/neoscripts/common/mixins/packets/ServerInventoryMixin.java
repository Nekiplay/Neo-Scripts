package com.nekiplay.neoscripts.common.mixins.packets;

import com.nekiplay.neoscripts.server.features.lua.ServerInventoryEvents;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerInventoryMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handleContainerClose", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;doCloseContainer()V"))
    private void neoScripts$beforeClose(net.minecraft.network.protocol.game.ServerboundContainerClosePacket packet, CallbackInfo ci) {
        if (!com.nekiplay.neoscripts.server.features.lua.ServerHooks.beforeClose(player, packet.getContainerId())) ci.cancel();
    }

    @Inject(method = "handleRenameItem", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/inventory/AnvilMenu;setItemName(Ljava/lang/String;)Z"))
    private void neoScriptsRename(ServerboundRenameItemPacket packet, CallbackInfo ci) {
        if (!ServerInventoryEvents.rename(player, packet.getName())) {
            player.containerMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }

    // Vanilla has switched to the server thread and checked the menu and slot.
    @Inject(method = "handleContainerClick", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;suppressRemoteUpdates()V"))
    private void neoScriptsClick(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        AbstractContainerMenu menu = player.containerMenu;
        if (!ServerInventoryEvents.click(player, packet)) {
            if (packet.containerInput() == ContainerInput.QUICK_CRAFT) {
                ((QuickCraftInvoker) menu).neoScriptsResetQuickCraft();
            }
            player.containerMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }

    @Inject(method = "handlePlayerAction", cancellable = true, at = @At(value = "INVOKE",
        target = "Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket;getAction()Lnet/minecraft/network/protocol/game/ServerboundPlayerActionPacket$Action;"))
    private void neoScriptsHandAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (!ServerInventoryEvents.handAction(player, packet.getAction())) {
            player.containerMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }

    @Inject(method = "handleSetCreativeModeSlot", cancellable = true, at = {
        @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/Slot;setByPlayer(Lnet/minecraft/world/item/ItemStack;)V"),
        // #if MC_26_2
        @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;drop(Lnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/entity/item/ItemEntity;")
        // #else
        //| @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;")
        // #endif
    })
    private void neoScriptsCreative(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo ci) {
        if (!ServerInventoryEvents.creative(player, packet)) {
            player.inventoryMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }
}
