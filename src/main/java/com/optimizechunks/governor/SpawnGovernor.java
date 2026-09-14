package com.optimizechunks.governor;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.config.OptimizeChunksConfig;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.chunk.WorldChunk;

public final class SpawnGovernor {
    private SpawnGovernor() {
    }

    public static boolean shouldSkip(SpawnGroup group, ServerWorld world, WorldChunk chunk) {
        OptimizeChunksConfig config = ConfigManager.get();
        if (!config.enabled || !config.spawning.enabled) return false;

        boolean parasiteSourceLane =
                (group == SpawnGroup.MONSTER || group == SpawnGroup.CREATURE)
                        && config.compatibility.preserveParasiteReplacementSourceSpawning
                        && EntityPolicy.parasiteOutbreakLoaded();

        // Parasite Outbreak owns the composition of its replacement species. In compatibility
        // mode, broad OptimizeChunks natural-spawn blockers are not allowed to starve the vanilla
        // MONSTER/CREATURE source lanes before ENTITY_LOAD. Unrelated natural categories remain
        // subject to the operator's blockers.
        if (parasiteSourceLane && config.compatibility.parasiteSourcesBypassNaturalSpawnBlockers) {
            return false;
        }

        // Explicit event/PvP switches.
        if (config.spawning.blockAllNaturalSpawning) {
            OptimizationStats.spawnSkipped();
            return true;
        }
        if (config.spawning.blockNaturalMonsters && group == SpawnGroup.MONSTER) {
            OptimizationStats.spawnSkipped();
            return true;
        }
        if (config.spawning.blockNaturalPeaceful && group.isPeaceful()) {
            OptimizationStats.spawnSkipped();
            return true;
        }

        // Even when the hard-bypass option is disabled, ordinary cadence throttling still does not
        // touch MONSTER/CREATURE source lanes used by Parasite Outbreak replacement.
        if (parasiteSourceLane) {
            return false;
        }

        int interval = intervalFor(group, config);
        if (interval <= 1) return false;

        // Deterministic phase spreading prevents every chunk from spawning on the same tick.
        long time = world.getTime();
        long phase = (chunk.getPos().x * 31L) + (chunk.getPos().z * 17L) + (group.ordinal() * 13L);
        boolean skip = Math.floorMod(time + phase, interval) != 0L;
        if (skip) OptimizationStats.spawnSkipped();
        return skip;
    }

    private static int intervalFor(SpawnGroup group, OptimizeChunksConfig config) {
        // All configured categories are honored. Keep CREATURE=1 in production if passive
        // animals are needed as replacement/ecology source entities; raising it is now possible
        // for PvP/event presets and emergency profiles.

        OptimizeChunksConfig.SpawnIntervals intervals = switch (PerformanceGovernor.getState()) {
            case NORMAL -> config.spawning.normal;
            case PRESSURE -> config.spawning.pressure;
            case CRITICAL -> config.spawning.critical;
            case EMERGENCY -> config.spawning.emergency;
        };

        if (group == SpawnGroup.MONSTER) return intervals.monster;
        if (group == SpawnGroup.CREATURE) return intervals.creature;
        if (group == SpawnGroup.AMBIENT) return intervals.ambient;
        if (group == SpawnGroup.AXOLOTLS) return intervals.axolotls;
        if (group == SpawnGroup.UNDERGROUND_WATER_CREATURE) return intervals.undergroundWaterCreature;
        if (group == SpawnGroup.WATER_CREATURE) return intervals.waterCreature;
        if (group == SpawnGroup.WATER_AMBIENT) return intervals.waterAmbient;
        return 1;
    }
}
