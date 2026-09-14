package com.optimizechunks.mixin;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.governor.EntityDormancyGovernor;
import com.optimizechunks.governor.OptimizationStats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Central full-entity tick gate. ServerWorld.tickEntity is used instead of injecting into
 * MobEntity.tick so subclasses that override tick() are covered consistently.
 */
@Mixin(ServerWorld.class)
public abstract class ServerWorldEntityTickMixin {
    @Inject(method = "tickEntity", at = @At("HEAD"), cancellable = true)
    private void optimizechunks$suspendDistantMobTick(Entity entity, CallbackInfo ci) {
        if (!ConfigManager.get().enabled || !ConfigManager.get().dormancy.enabled) return;
        if (!(entity instanceof MobEntity mob)) return;

        ServerWorld world = (ServerWorld) (Object) this;
        if (EntityDormancyGovernor.shouldSuspend(mob, world)) {
            OptimizationStats.entityTickSuspended();
            ci.cancel();
        }
    }
}
