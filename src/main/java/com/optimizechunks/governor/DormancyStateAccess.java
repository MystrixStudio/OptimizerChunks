package com.optimizechunks.governor;

import net.minecraft.server.world.ServerWorld;

/**
 * Per-mob cache injected into MobEntity. Keeping the cache on the entity avoids global maps,
 * cleanup work and repeated player-distance scans on every tick.
 */
public interface DormancyStateAccess {
    boolean optimizechunks$shouldSuspendFullTick(ServerWorld world);
}
