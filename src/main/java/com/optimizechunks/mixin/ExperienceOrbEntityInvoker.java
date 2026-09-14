package com.optimizechunks.mixin;

import net.minecraft.entity.ExperienceOrbEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ExperienceOrbEntity.class)
public interface ExperienceOrbEntityInvoker {
    @Invoker("isMergeable")
    boolean optimizechunks$invokeIsMergeable(ExperienceOrbEntity other);

    @Invoker("merge")
    void optimizechunks$invokeMerge(ExperienceOrbEntity other);
}
