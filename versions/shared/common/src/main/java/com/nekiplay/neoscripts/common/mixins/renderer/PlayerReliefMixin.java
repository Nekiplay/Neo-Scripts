package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.SkinRelief;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
abstract class PlayerReliefMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void neo$setupRelief(AvatarRenderState state, CallbackInfo ci) {
        var model = (PlayerModel)(Object)this;
        var relief = SkinRelief.find(state);
        ((SkinRelief.Layer)(Object)model.hat).neo$relief(relief, 0.5f);
        ((SkinRelief.Layer)(Object)model.jacket).neo$relief(relief, 0.25f);
        ((SkinRelief.Layer)(Object)model.leftPants).neo$relief(relief, 0.25f);
        ((SkinRelief.Layer)(Object)model.rightPants).neo$relief(relief, 0.25f);
        ((SkinRelief.Layer)(Object)model.leftSleeve).neo$relief(relief, 0.25f);
        ((SkinRelief.Layer)(Object)model.rightSleeve).neo$relief(relief, 0.25f);
    }
}
