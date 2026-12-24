package com.nekiplay.neoscripts.common.mixins.gui;

import com.nekiplay.neoscripts.client.features.lua.ServerScriptPolicy;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ManageServerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ManageServerScreen.class)
public abstract class ManageServerScreenMixin extends Screen {
    @Shadow private EditBox ipEdit;
    @Unique private String neoAddress;
    @Unique private String neoPolicy;
    @Unique private Button neoButton;

    protected ManageServerScreenMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void neoInit(CallbackInfo ci) {
        neoButton = addRenderableWidget(Button.builder(Component.empty(), button -> {
            neoRefresh();
            neoPolicy = switch (neoPolicy) {
                case "ask" -> "deny";
                case "deny" -> "confirm";
                case "confirm" -> "allow";
                default -> "ask";
            };
            neoLabel();
        }).bounds(width / 2 - 100, height / 4 + 94, 200, 18).build());
        neoButton.setTooltip(Tooltip.create(Component.literal(
            "Allow lets this server run Lua automatically with full access to your files and programs.")));
        neoRefresh();
        neoLabel();
    }

    @Override public void tick() {
        super.tick();
        neoRefresh();
    }

    @Unique private void neoRefresh() {
        String address = ipEdit.getValue();
        if (!address.equals(neoAddress)) {
            neoAddress = address;
            neoPolicy = ServerScriptPolicy.read(address);
            neoLabel();
        }
    }

    @Unique private void neoLabel() {
        neoButton.setMessage(Component.literal(switch (neoPolicy) {
            case "allow" -> "Neo Scripts: Allow";
            case "deny" -> "Neo Scripts: Deny";
            case "confirm" -> "Allow full PC access?";
            default -> "Neo Scripts: Ask";
        }));
    }

    @Inject(method = "onAdd", at = @At("HEAD"))
    private void neoSave(CallbackInfo ci) {
        neoRefresh();
        ServerScriptPolicy.save(neoAddress, "confirm".equals(neoPolicy) ? "deny" : neoPolicy);
    }
}
