package com.nekiplay.neoscripts.client.utils.render;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.luaj.vm2.LuaValue;

import java.util.Locale;

public enum OutlineDepth {
    ALWAYS(CompareOp.ALWAYS_PASS), NEVER(CompareOp.NEVER_PASS),
    LESS(CompareOp.LESS_THAN), LEQUAL(CompareOp.LESS_THAN_OR_EQUAL),
    EQUAL(CompareOp.EQUAL), NOTEQUAL(CompareOp.NOT_EQUAL),
    GREATER(CompareOp.GREATER_THAN), GEQUAL(CompareOp.GREATER_THAN_OR_EQUAL);

    private final CompareOp comparison;
    private RenderPipeline cull, noCull, block;

    OutlineDepth(CompareOp comparison) {
        this.comparison = comparison;
    }

    public static OutlineDepth parse(LuaValue value) {
        if (value.isfunction()) value = value.call();
        if (value.isnil()) return ALWAYS;
        if (value.isboolean()) return value.toboolean() ? GEQUAL : ALWAYS;
        return switch (value.checkjstring().toLowerCase(Locale.ROOT)) {
            case "visible", "gequal" -> GEQUAL;
            case "greater" -> GREATER;
            case "equal" -> EQUAL;
            case "notequal" -> NOTEQUAL;
            case "less" -> LESS;
            case "lequal" -> LEQUAL;
            case "always" -> ALWAYS;
            case "never" -> NEVER;
            default -> throw new IllegalArgumentException("Invalid outline depth function: " + value);
        };
    }

    public RenderPipeline apply(RenderPipeline original) {
        if (this == ALWAYS) return original;
        if (original == RenderPipelines.OUTLINE_CULL) {
            if (cull == null) cull = create(true, false);
            return cull;
        }
        if (original == RenderPipelines.OUTLINE_NO_CULL) {
            if (noCull == null) noCull = create(false, false);
            return noCull;
        }
        return original;
    }

    RenderPipeline blockPipeline() {
        if (this != GEQUAL) return apply(RenderPipelines.OUTLINE_NO_CULL);
        if (block == null) block = create(false, true);
        return block;
    }

    private RenderPipeline create(boolean culling, boolean blockOverlay) {
        // Coplanar block faces need the same reverse-Z bias as vanilla breaking cracks.
        var depth = blockOverlay ? RenderPipelines.CRUMBLING.getDepthStencilState()
                : new DepthStencilState(comparison, false);
        String suffix = blockOverlay ? "_block" : culling ? "_cull" : "_no_cull";
        return RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("neoscripts",
                        "outline/" + name().toLowerCase(Locale.ROOT) + suffix))
                .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                // #if MC_26_2
                .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                // #else
                //| .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS).withBindGroupLayout(BindGroupLayouts.PROJECTION)
                // #endif
                .withVertexShader("core/rendertype_outline")
                .withFragmentShader("core/rendertype_outline")
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(depth)
                .withCull(culling)
                .build();
    }
}
