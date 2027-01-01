package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.features.lua.LocalMenuScreen;
import com.nekiplay.neoscripts.client.features.lua.LuaClientScript;
import com.nekiplay.neoscripts.common.features.lua.Script;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static com.nekiplay.neoscripts.ClientMain.LUA_MANAGER;

@Mixin(value = AbstractContainerScreen.class, priority = 1002)
public abstract class AbstractContainerScreenMixin<T extends AbstractContainerMenu> extends Screen {
    protected AbstractContainerScreenMixin(Component title) {
        super(title);
    }

    // #if MC_26_4
    //| // 26.4 moved mouse actions to individual slot widgets.
    // #else
    // Bundle hover and scroll handlers send selection packets independently of slotClicked.
    @Inject(method = "addItemSlotMouseAction", at = @At("HEAD"), cancellable = true)
    private void neoscripts$skipNetworkActions(CallbackInfo ci) {
        if (this instanceof LocalMenuScreen) ci.cancel();
    }
    // #endif

    @Inject(method = "removed", at = @At("HEAD"), cancellable = true)
    private void neoscripts$removed(CallbackInfo ci) {
        com.nekiplay.neoscripts.client.features.lua.ClientClose.menu(((AbstractContainerScreen<?>)(Object)this).getMenu());
        if (this instanceof LocalMenuScreen local) {
            local.getLocalWindow().removed();
            ci.cancel();
        }
    }

    @Inject(method = "onClose", at = @At("HEAD"), cancellable = true)
    private void neoscripts$close(CallbackInfo ci) {
        if (!com.nekiplay.neoscripts.client.features.lua.ClientClose.beforeMenu(((AbstractContainerScreen<?>)(Object)this).getMenu())) {
            ci.cancel();
            return;
        }
        if (this instanceof LocalMenuScreen local) {
            local.getLocalWindow().close();
            ci.cancel();
        }
    }

    // The MouseButtonEvent overload delegates here after converting the button code.
    // #if MC_26_4
    //| @Inject(method = "slotClicked(Lnet/minecraft/client/gui/components/inventory/SlotWidget;IILnet/minecraft/world/inventory/ContainerInput;)V",
    // #else
    @Inject(method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ContainerInput;)V",
    // #endif
            at = @At("HEAD"), cancellable = true)
    // #if MC_26_4
    //| private void neoscripts$onSlotClickHead(net.minecraft.client.gui.components.inventory.SlotWidget widget, int slotId, int buttonNum, ContainerInput containerInput, CallbackInfo ci) {
    //|     Slot slot = widget == null ? null : widget.slot();
    // #else
    private void neoscripts$onSlotClickHead(Slot slot, int slotId, int buttonNum, ContainerInput containerInput, CallbackInfo ci) {
    // #endif
        if (this instanceof LocalMenuScreen local) {
            ci.cancel();
            local.getLocalWindow().slotClick(slot == null ? slotId : slot.index, buttonNum, containerInput);
            return;
        }
        if (LUA_MANAGER == null) return;
        for (Script script : LUA_MANAGER.getScripts().values()) {
            if (script instanceof LuaClientScript clientScript
                    && !clientScript.onSlotClick(slotId, buttonNum, containerInput.id())) {
                ci.cancel();
            }
        }
    }
}
