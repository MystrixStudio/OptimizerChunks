package com.optimizechunks.mixin;

import com.optimizechunks.governor.EntityLimitGovernor;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerWorld.class)
public abstract class ServerWorldSpawnMixin {
    @Inject(
            method = "spawnEntity(Lnet/minecraft/entity/Entity;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void optimizechunks$limitEntityDensity(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        ServerWorld world = (ServerWorld) (Object) this;
        if (!EntityLimitGovernor.shouldAllowSpawnWithSubtype(world, entity)) {
            cir.setReturnValue(false);
        }
    }
}
