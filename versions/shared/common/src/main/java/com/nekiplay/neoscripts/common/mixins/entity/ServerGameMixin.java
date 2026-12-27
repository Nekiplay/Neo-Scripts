package com.nekiplay.neoscripts.common.mixins.entity;

import com.nekiplay.neoscripts.server.features.lua.ServerHooks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.GameType;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(ServerPlayer.class)
public abstract class ServerGameMixin {
    @Unique private AbstractContainerMenu neoScripts$closing;
    @Unique private ServerPlayer neoScripts$self() { return (ServerPlayer)(Object)this; }

    @Inject(method = "openItemGui", at = @At("HEAD"), cancellable = true)
    private void neoScripts$book(net.minecraft.world.item.ItemStack stack, net.minecraft.world.InteractionHand hand, CallbackInfo ci) {
        if (!com.nekiplay.neoscripts.server.features.lua.ServerBooks.opening(neoScripts$self(), stack)) ci.cancel();
    }

    @Inject(method = "openMenu", at = @At("RETURN"))
    private void neoScripts$title(net.minecraft.world.MenuProvider provider, CallbackInfoReturnable<java.util.OptionalInt> ci) {
        if (provider != null && ci.getReturnValue().isPresent()) {
            ServerHooks.opened(neoScripts$self().containerMenu, provider.getDisplayName());
        }
    }

    @Inject(method = "doCloseContainer", at = @At("HEAD"))
    private void neoScripts$remember(CallbackInfo ci) {
        neoScripts$closing = neoScripts$self().containerMenu;
    }

    @Inject(method = "doCloseContainer", at = @At("RETURN"))
    private void neoScripts$closed(CallbackInfo ci) {
        var menu = neoScripts$closing;
        neoScripts$closing = null;
        if (menu != null) ServerHooks.close(neoScripts$self(), menu);
    }

    @Inject(method = "die", at = @At("HEAD"), cancellable = true)
    private void neoScripts$death(DamageSource source, CallbackInfo ci) {
        if (!ServerHooks.death(neoScripts$self(), source)) ci.cancel();
    }

    @Inject(method = "restoreFrom", at = @At("RETURN"))
    private void neoScripts$restore(ServerPlayer old, boolean alive, CallbackInfo ci) {
        if (!alive) ServerHooks.restoreDeath(old, neoScripts$self());
    }

    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "die",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;", ordinal = 0))
    private Object neoScripts$deathVisibility(Object original) {
        return ServerHooks.hideDeath(neoScripts$self()) ? Boolean.FALSE : original;
    }

    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "die",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/damagesource/CombatTracker;getDeathMessage()Lnet/minecraft/network/chat/Component;"))
    private net.minecraft.network.chat.Component neoScripts$deathText(net.minecraft.network.chat.Component original) {
        return ServerHooks.deathMessage(neoScripts$self(), original);
    }

    @Inject(method = "getTabListDisplayName", at = @At("HEAD"), cancellable = true)
    private void neoScripts$tab(CallbackInfoReturnable<net.minecraft.network.chat.Component> ci) {
        var name = com.nekiplay.neoscripts.server.features.lua.PlayerViews.tabName(neoScripts$self());
        if (name != null) ci.setReturnValue(name);
    }

    @Unique private int neoScripts$food = -1;
    @Unique private boolean neoScripts$sneaking;
    @Unique private boolean neoScripts$sprinting;

    @Inject(method = "tick", at = @At("RETURN"))
    private void neoScripts$changes(CallbackInfo ci) {
        var p = neoScripts$self();
        int food = p.getFoodData().getFoodLevel();
        if (neoScripts$food >= 0 && food != neoScripts$food) {
            var data = ServerHooks.event(p);
            data.set("old", org.luaj.vm2.LuaValue.valueOf(neoScripts$food));
            data.set("value", org.luaj.vm2.LuaValue.valueOf(food));
            int adjusted = ServerHooks.fire("PlayerHungerChange", data) && data.get("value").isnumber()
                ? Math.clamp(data.get("value").toint(), 0, 20) : neoScripts$food;
            if (adjusted != food) p.getFoodData().setFoodLevel(adjusted);
            food = adjusted;
        }
        neoScripts$food = food;
        if (neoScripts$sneaking != p.isShiftKeyDown()) {
            neoScripts$sneaking = p.isShiftKeyDown();
            var data = ServerHooks.event(p);
            data.set("active", org.luaj.vm2.LuaValue.valueOf(neoScripts$sneaking));
            if (!ServerHooks.fire("PlayerSneak", data)) neoScripts$sneaking = !neoScripts$sneaking;
            else if (data.get("active").isboolean()) neoScripts$sneaking = data.get("active").toboolean();
            if (p.isShiftKeyDown() != neoScripts$sneaking) p.setShiftKeyDown(neoScripts$sneaking);
        }
        if (neoScripts$sprinting != p.isSprinting()) {
            neoScripts$sprinting = p.isSprinting();
            var data = ServerHooks.event(p);
            data.set("active", org.luaj.vm2.LuaValue.valueOf(neoScripts$sprinting));
            if (!ServerHooks.fire("PlayerSprint", data)) neoScripts$sprinting = !neoScripts$sprinting;
            else if (data.get("active").isboolean()) neoScripts$sprinting = data.get("active").toboolean();
            if (p.isSprinting() != neoScripts$sprinting) p.setSprinting(neoScripts$sprinting);
        }
    }

    @Inject(method = "completeUsingItem", at = @At("HEAD"), cancellable = true)
    private void neoScripts$consume(CallbackInfo ci) {
        var p = neoScripts$self();
        var data = ServerHooks.event(p);
        data.set("item", new com.nekiplay.neoscripts.common.features.lua.objects.datatypes.LuaItemStack(p.getUseItem().copy()));
        if (!ServerHooks.fire("PlayerConsumeItem", data)) {
            p.stopUsingItem();
            ci.cancel();
        }
    }

    @WrapMethod(method = "teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/server/level/ServerPlayer;")
    private ServerPlayer neoScripts$teleport(net.minecraft.world.level.portal.TeleportTransition transition, Operation<ServerPlayer> original) {
        var p = neoScripts$self();
        var data = ServerHooks.event(p);
        data.set("from", new com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d(p.position()));
        data.set("to", new com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d(transition.position()));
        data.set("world", new com.nekiplay.neoscripts.server.features.lua.objects.ServerWorldObject(transition.newLevel()));
        if (!ServerHooks.fire("PlayerTeleport", data) ||
            (p.level() != transition.newLevel() && !ServerHooks.fire("PlayerChangeWorld", data))) return null;
        if (data.get("to") instanceof com.nekiplay.neoscripts.common.features.lua.objects.datatypes.core.LuaVector3d target &&
                !target.getLocation().equals(transition.position())) transition = transition.withPosition(target.getLocation());
        return original.call(transition);
    }

    @Inject(method = "jumpFromGround", at = @At("RETURN"))
    private void neoScripts$jump(CallbackInfo ci) {
        ServerHooks.fire("PlayerJump", ServerHooks.event(neoScripts$self()));
    }

    @WrapMethod(method = "setGameMode")
    private boolean neoScripts$mode(GameType mode, Operation<Boolean> original) {
        var data = ServerHooks.event(neoScripts$self());
        data.set("gamemode", mode.getName());
        if (!ServerHooks.fire("PlayerGameModeChange", data)) return false;
        for (GameType type : GameType.values()) {
            if (type.getName().equalsIgnoreCase(data.get("gamemode").tojstring())) return original.call(type);
        }
        return false;
    }
}
