package com.optimizechunks.governor;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.config.OptimizeChunksConfig;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

public final class AiGovernor {
    public static final int BAND_NEAR = 0;
    public static final int BAND_MEDIUM = 1;
    public static final int BAND_FAR = 2;
    public static final int BAND_VERY_FAR = 3;

    private AiGovernor() {
    }

    public static boolean isAlwaysActive(MobEntity mob) {
        OptimizeChunksConfig config = ConfigManager.get();
        OptimizeChunksConfig.Ai ai = config.ai;

        if (ai.protectCombat && (mob.getTarget() != null || mob.isAttacking() || mob.getAttacker() != null)) {
            return true;
        }
        if (ai.protectPersistent && mob.isPersistent()) return true;
        if (ai.protectNamed && mob.hasCustomName()) return true;
        if (ai.protectVehiclesAndPassengers && (mob.hasVehicle() || mob.hasPassengers())) return true;
        if (ai.protectLeashed && mob.isLeashed()) return true;
        if (ai.protectTamed && mob instanceof TameableEntity tameable && tameable.isTamed()) return true;
        if (ai.protectVillagers && mob instanceof VillagerEntity) return true;

        if (mob instanceof EnderDragonEntity || mob instanceof WitherEntity || mob instanceof WardenEntity) {
            return true;
        }

        EntityType<?> type = mob.getType();
        Identifier id = Registries.ENTITY_TYPE.getId(type);
        if (id == null) return false;

        String namespace = id.getNamespace();
        String fullId = id.toString();

        // If another mod already owns adaptive AI/LOD for its entities, do not stack a second
        // scheduler on top. Parasite Outbreak is delegated by default because it already has
        // FULL/COMBAT_LITE/BACKGROUND/DORMANT AI LOD and work budgets.
        if (EntityPolicy.delegatesAiToOwner(mob)) {
            return true;
        }

        if (!config.compatibility.optimizeModdedMobAi && !"minecraft".equals(namespace)) {
            return true;
        }
        if (config.compatibility.alwaysActiveNamespaces.contains(namespace)) {
            return true;
        }
        return config.compatibility.alwaysActiveEntities.contains(fullId);
    }

    /** Computes a distance band from the shared once-per-tick player spatial index. */
    public static int computeDistanceBand(MobEntity mob, ServerWorld world) {
        OptimizeChunksConfig.Ai ai = ConfigManager.get().ai;
        return PlayerSpatialIndex.distanceBand(
                world, mob, ai.nearDistance, ai.mediumDistance, ai.farDistance);
    }

    public static int intervalFor(int band) {
        OptimizeChunksConfig config = ConfigManager.get();
        OptimizeChunksConfig.AiIntervals intervals = switch (PerformanceGovernor.getState()) {
            case NORMAL -> config.ai.normal;
            case PRESSURE -> config.ai.pressure;
            case CRITICAL -> config.ai.critical;
            case EMERGENCY -> config.ai.emergency;
        };

        return switch (band) {
            case BAND_NEAR -> intervals.near;
            case BAND_MEDIUM -> intervals.medium;
            case BAND_FAR -> intervals.far;
            default -> intervals.veryFar;
        };
    }

    public static boolean shouldSkipForBudget(int band) {
        // Nearby gameplay is never sacrificed by the same-tick budget guard.
        return band != BAND_NEAR && PerformanceGovernor.isSoftBudgetExceeded();
    }
}
