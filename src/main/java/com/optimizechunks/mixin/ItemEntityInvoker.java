package com.optimizechunks.mixin;

import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ItemEntity.class)
public interface ItemEntityInvoker {
    @Invoker("tryMerge")
    void optimizechunks$invokeTryMerge(ItemEntity other);
}
