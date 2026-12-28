package com.nekiplay.neoscripts.common.network;

import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks;
import net.minecraft.resources.Identifier;
import net.minecraft.core.IdMapper;
import net.minecraft.world.level.chunk.Strategy;
import net.minecraft.world.level.block.Block;
import com.nekiplay.neoscripts.common.features.lua.RuntimeBlocks.Kind;
import net.minecraft.world.level.block.state.BlockState;

public final class CarrierView {
    // Packet instances may be shared across players. Scope substitutions to one encode call.
    public static final ScopedValue<Boolean> VANILLA = ScopedValue.newInstance();

    private static final class Slots {
        static final java.util.Set<String> PREFIXES = java.util.Arrays.stream(Kind.values())
            .map(Kind::getPrefix).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private CarrierView() {}

    // A dense section (>256 distinct states) uses global IDs. Its bit width must
    // be computed from the recipient's registry, even for an all-vanilla section.
    private static final class Projected {
        static final Strategy<BlockState> STRATEGY = strategy();

        static Strategy<BlockState> strategy() {
            var states = new IdMapper<BlockState>();
            for (var state : Block.BLOCK_STATE_REGISTRY) {
                if (!RuntimeBlocks.INSTANCE.isCarrier(state.getBlock())) states.add(state);
            }
            return Strategy.createForBlockStates(states);
        }
    }

    public static Strategy<BlockState> projectedStrategy() {
        return Projected.STRATEGY;
    }

    public static boolean isSlot(Identifier id) {
        if (!id.getNamespace().equals("neoscripts")) return false;
        String path = id.getPath();
        int split = path.lastIndexOf('_') + 1;
        if (split == 0 || !Slots.PREFIXES.contains(path.substring(0, split))) return false;
        String index = path.substring(split);
        try {
            int slot = Integer.parseInt(index);
            return slot >= 0 && slot < RuntimeBlocks.COUNT && Integer.toString(slot).equals(index);
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    public static Block fallback(Block block) {
        return RuntimeBlocks.kind(block).getFallback();
    }

    public static BlockState project(BlockState state) {
        return RuntimeBlocks.INSTANCE.isCarrier(state.getBlock())
            ? fallback(state.getBlock()).withPropertiesOf(state) : state;
    }
}
