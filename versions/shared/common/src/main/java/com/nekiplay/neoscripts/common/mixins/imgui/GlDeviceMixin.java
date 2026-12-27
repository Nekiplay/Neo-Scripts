/*
 * Copyright 2026 Enaium
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.nekiplay.neoscripts.common.mixins.imgui;

import com.mojang.blaze3d.opengl.DirectStateAccess;
import com.mojang.blaze3d.opengl.FrameBufferCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * @author Enaium
 */
@Mixin(targets = "com.mojang.blaze3d.opengl.GlDevice")
public interface GlDeviceMixin {
    @Accessor
    DirectStateAccess getDirectStateAccess();
    @Accessor
    FrameBufferCache getFrameBufferCache();
    // #if MC_26_4
    //| @Accessor
    //| com.mojang.renderpearl.backend.opengl.GlStateManager getStateManager();
    // #endif
}
