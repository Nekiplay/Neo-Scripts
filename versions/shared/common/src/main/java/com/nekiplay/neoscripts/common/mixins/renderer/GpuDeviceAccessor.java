package com.nekiplay.neoscripts.common.mixins.renderer;

import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.GpuDeviceBackend;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// #if MC_26_2
@Mixin(GpuDevice.class)
// #else
//| @Mixin(com.mojang.renderpearl.frontend.FrontendGpuDevice.class)
// #endif
public interface GpuDeviceAccessor {
    @Accessor
    GpuDeviceBackend getBackend();
}
