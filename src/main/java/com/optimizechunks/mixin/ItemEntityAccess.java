package com.optimizechunks.mixin;

import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.UUID;

@Mixin(ItemEntity.class)
public interface ItemEntityAccess {
    @Accessor("owner")
    UUID optimizechunks$getOwnerUuid();

    @Accessor("throwerUuid")
    UUID optimizechunks$getThrowerUuid();
}
