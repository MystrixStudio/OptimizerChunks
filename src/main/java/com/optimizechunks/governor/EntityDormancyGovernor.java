package com.optimizechunks.governor;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.config.OptimizeChunksConfig;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

/**
 * Adaptive distant-mob full-tick governor inspired by ClearLag's untracked-entity tick reduction.
 *
 * <p>This is intentionally a clean Fabric 1.21.1 implementation. It does not alter the server's
 * entity tracking data structures and never scans chunks/entities. Each mob caches whether a
 * non-spectator player was within range, refreshing that decision only at a configured cadence.</p>
 */
public final class EntityDormancyGovernor {
    private EntityDormancyGovernor() {
    }

    public static boolean shouldSuspend(MobEntity mob, ServerWorld world) {
        if (!(mob instanceof DormancyStateAccess access)) return false;
        return access.optimizechunks$shouldSuspendFullTick(world);
    }

    public static boolean isProtected(MobEntity mob) {
        OptimizeChunksConfig config = ConfigManager.get();
        OptimizeChunksConfig.Dormancy d = config.dormancy;

        if (d.protectCombat && (mob.getTarget() != null || mob.isAttacking() || mob.getAttacker() != null)) {
            return true;
        }
        if (d.protectPersistent && mob.isPersistent()) return true;
        if (d.protectNamed && mob.hasCustomName()) return true;
        if (d.protectVehiclesAndPassengers && (mob.hasVehicle() || mob.hasPassengers())) return true;
        if (d.protectLeashed && mob.isLeashed()) return true;
        if (d.protectTamed && mob instanceof TameableEntity tameable && tameable.isTamed()) return true;
        if (d.protectVillagers && mob instanceof VillagerEntity) return true;
        if (d.protectBosses && (mob instanceof EnderDragonEntity || mob instanceof WitherEntity || mob instanceof WardenEntity)) {
            return true;
        }

        // Parasite Outbreak and any other delegated owner already run their own AI/LOD scheduler.
        // Do not stack a full-tick dormancy layer on top of that by default.
        if (EntityPolicy.delegatesAiToOwner(mob)) return true;

        Identifier id = Registries.ENTITY_TYPE.getId(mob.getType());
        if (id == null) return false;
        if (!d.applyToModdedMobs && !"minecraft".equals(id.getNamespace())) return true;

        return config.compatibility.alwaysActiveNamespaces.contains(id.getNamespace())
                || config.compatibility.alwaysActiveEntities.contains(id.toString());
    }

    public static boolean hasNearbyPlayer(MobEntity mob, ServerWorld world, double range) {
        return PlayerSpatialIndex.hasNearbyPlayer(world, mob, range);
    }

    public static int intervalForCurrentState() {
        OptimizeChunksConfig.Dormancy d = ConfigManager.get().dormancy;
        return switch (PerformanceGovernor.getState()) {
            case NORMAL -> d.normalInterval;
            case PRESSURE -> d.pressureInterval;
            case CRITICAL -> d.criticalInterval;
            case EMERGENCY -> d.emergencyInterval;
        };
    }

    public static String describe() {
        OptimizeChunksConfig.Dormancy d = ConfigManager.get().dormancy;
        return "enabled=" + d.enabled
                + " range=" + Math.round(d.playerRange)
                + " check=" + d.distanceCheckIntervalTicks + "t"
                + " currentInterval=" + intervalForCurrentState()
                + " state=" + PerformanceGovernor.getState();
    }
}
