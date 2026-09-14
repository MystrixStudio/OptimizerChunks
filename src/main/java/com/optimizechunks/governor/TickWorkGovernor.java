package com.optimizechunks.governor;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.config.OptimizeChunksConfig;
import net.minecraft.server.world.ServerWorld;

import java.util.IdentityHashMap;

/**
 * Deterministic per-world budget for optional heavy AI passes. Near-band gameplay is protected;
 * medium/far work is spread across ticks instead of forming synchronized spikes.
 */
public final class TickWorkGovernor {
    private static final IdentityHashMap<ServerWorld, State> STATES = new IdentityHashMap<>();

    private TickWorkGovernor() { }

    public static void beginWorldTick(ServerWorld world) {
        State state = STATES.computeIfAbsent(world, ignored -> new State());
        state.tick = world.getServer().getTicks();
        state.aiGranted = 0;
        state.aiDenied = 0;
    }

    public static boolean tryAcquireAiPass(ServerWorld world, int distanceBand) {
        OptimizeChunksConfig config = ConfigManager.get();
        if (!config.enabled || !config.tickOptimization.enabled) return true;
        if (config.tickOptimization.protectNearBand && distanceBand == AiGovernor.BAND_NEAR) return true;

        State state = state(world);
        int limit = currentAiBudget(config.tickOptimization);
        if (state.aiGranted >= limit) {
            state.aiDenied++;
            OptimizationStats.centralAiBudgetDenied();
            return false;
        }
        state.aiGranted++;
        return true;
    }

    public static String describe(ServerWorld world) {
        State state = state(world);
        return "enabled=" + ConfigManager.get().tickOptimization.enabled
                + " AI=" + state.aiGranted + "/" + currentAiBudget(ConfigManager.get().tickOptimization)
                + " denied=" + state.aiDenied
                + " playerBuckets=" + PlayerSpatialIndex.bucketCount(world)
                + " players=" + PlayerSpatialIndex.playerCount(world);
    }

    public static void clear() {
        STATES.clear();
    }

    private static State state(ServerWorld world) {
        State state = STATES.computeIfAbsent(world, ignored -> new State());
        long tick = world.getServer().getTicks();
        if (state.tick != tick) {
            state.tick = tick;
            state.aiGranted = 0;
            state.aiDenied = 0;
        }
        return state;
    }

    private static int currentAiBudget(OptimizeChunksConfig.TickOptimization config) {
        return switch (PerformanceGovernor.getState()) {
            case NORMAL -> config.normalAiPassBudget;
            case PRESSURE -> config.pressureAiPassBudget;
            case CRITICAL -> config.criticalAiPassBudget;
            case EMERGENCY -> config.emergencyAiPassBudget;
        };
    }

    private static final class State {
        long tick = Long.MIN_VALUE;
        int aiGranted;
        int aiDenied;
    }
}
