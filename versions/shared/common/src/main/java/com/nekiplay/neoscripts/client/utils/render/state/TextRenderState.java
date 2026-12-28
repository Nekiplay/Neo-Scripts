package com.nekiplay.neoscripts.client.utils.render.state;

import net.minecraft.client.gui.Font;
import com.nekiplay.neoscripts.client.utils.render.LuaPostEffects;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

public record TextRenderState(Font.PreparedText glyphs, Vec3 pos, float scale, float yOffset, boolean throughWalls,
                              @Nullable Quaternionf rotation, @Nullable LuaPostEffects.MaskEffect effect) {
}