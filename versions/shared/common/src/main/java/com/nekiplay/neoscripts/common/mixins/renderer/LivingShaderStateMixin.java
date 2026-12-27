package com.nekiplay.neoscripts.common.mixins.renderer;

import com.nekiplay.neoscripts.client.utils.render.ShaderTarget;
import org.spongepowered.asm.mixin.*;

@Mixin(net.minecraft.client.renderer.entity.state.LivingEntityRenderState.class)
abstract class LivingShaderStateMixin implements ShaderTarget {
    @Unique private int neo$id;
    public void neo$setEntityId(int id) { neo$id = id; }
    public int neo$entityId() { return neo$id; }
}
