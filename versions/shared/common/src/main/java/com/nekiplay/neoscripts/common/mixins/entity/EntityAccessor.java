package com.nekiplay.neoscripts.common.mixins.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Entity.class)
public interface EntityAccessor {
    @Accessor("DATA_SHARED_FLAGS_ID")
    static net.minecraft.network.syncher.EntityDataAccessor<Byte> neoScriptsFlags() { throw new AssertionError(); }
    @Accessor("DATA_CUSTOM_NAME")
    static net.minecraft.network.syncher.EntityDataAccessor<java.util.Optional<net.minecraft.network.chat.Component>> neoScriptsName() { throw new AssertionError(); }
    @Accessor("DATA_CUSTOM_NAME_VISIBLE")
    static net.minecraft.network.syncher.EntityDataAccessor<Boolean> neoScriptsNameVisible() { throw new AssertionError(); }

    @Accessor("level")
    Level getLevelField();
}
