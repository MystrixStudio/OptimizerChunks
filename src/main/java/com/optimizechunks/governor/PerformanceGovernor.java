package com.optimizechunks.governor;

import com.optimizechunks.OptimizeChunks;
import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.config.OptimizeChunksConfig;
import net.minecraft.server.MinecraftServer;

/**
 * Main adaptive governor. MSPT is the primary signal; cached entity/item pressure is a preventive
 * secondary signal so the server can react before a large drop pile or entity surge becomes a
 * sustained 10-15 TPS collapse.
 */
public final class PerformanceGovernor {
    private static volatile long tickStartNanos;
    private static volatile double smoothedMspt = 35.0;
    private static volatile double lastTickMspt = 0.0;
    private static volatile PerformanceState state = PerformanceState.NORMAL;
    private static volatile String stateReason = "startup";
    private static int recoveryCounter = 0;

    private PerformanceGovernor() {
    }

    public static void beginTick() {
        tickStartNanos = System.nanoTime();
    }

    public static void endTick(MinecraftServer server) {
        OptimizeChunksConfig config = ConfigManager.get();
        if (!config.enabled) {
            state = PerformanceState.NORMAL;
            stateReason = "disabled";
            smoothedMspt = 0.0;
            recoveryCounter = 0;
            OptimizationStats.endTick();
            return;
        }

        long elapsed = System.nanoTime() - tickStartNanos;
        lastTickMspt = elapsed / 1_000_000.0;

        double alpha = config.performance.ewmaAlpha;
        smoothedMspt = (smoothedMspt * (1.0 - alpha)) + (lastTickMspt * alpha);

        PerformanceState msptState = classifyMspt(smoothedMspt, config.performance);
        PerformanceState populationState = classifyPopulation(config.performance);
        PerformanceState desired = max(msptState, populationState);
        String desiredReason = reasonFor(msptState, populationState);
        PerformanceState previous = state;

        if (desired.isMoreSevereThan(state)) {
            state = desired;
            stateReason = desiredReason;
            recoveryCounter = 0;
        } else if (desired.ordinal() < state.ordinal()) {
            // Recovery requires both the population signal to have fallen and MSPT to sit below
            // the hysteresis boundary for a sustained period.
            if (canRecoverFrom(state, smoothedMspt, config.performance)) {
                recoveryCounter++;
                if (recoveryCounter >= config.performance.recoveryTicks) {
                    state = PerformanceState.values()[state.ordinal() - 1];
                    stateReason = desiredReason;
                    recoveryCounter = 0;
                }
            } else {
                recoveryCounter = 0;
            }
        } else {
            stateReason = desiredReason;
            recoveryCounter = 0;
        }

        if (state != previous && config.diagnostics.logStateChanges) {
            OptimizeChunks.LOGGER.info(
                    "Performance state {} -> {} (reason={}, EWMA={} ms, last={} ms, {})",
                    previous, state, stateReason, round(smoothedMspt), round(lastTickMspt),
                    EntityLimitGovernor.describePressure());
        }

        OptimizationStats.endTick();
    }

    private static PerformanceState classifyMspt(double mspt, OptimizeChunksConfig.Performance p) {
        if (mspt >= p.emergencyMspt) return PerformanceState.EMERGENCY;
        if (mspt >= p.criticalMspt) return PerformanceState.CRITICAL;
        if (mspt >= p.pressureMspt) return PerformanceState.PRESSURE;
        return PerformanceState.NORMAL;
    }

    public static PerformanceState classifyPopulation(OptimizeChunksConfig.Performance p) {
        if (!p.entityPressureEnabled || !EntityLimitGovernor.hasSnapshot()) {
            return PerformanceState.NORMAL;
        }

        int entities = EntityLimitGovernor.getTotalEntities();
        int items = EntityLimitGovernor.getTotalItems();

        PerformanceState entityState;
        if (entities >= p.emergencyEntityCount) entityState = PerformanceState.EMERGENCY;
        else if (entities >= p.criticalEntityCount) entityState = PerformanceState.CRITICAL;
        else if (entities >= p.pressureEntityCount) entityState = PerformanceState.PRESSURE;
        else entityState = PerformanceState.NORMAL;

        PerformanceState itemState;
        if (items >= p.emergencyItemCount) itemState = PerformanceState.EMERGENCY;
        else if (items >= p.criticalItemCount) itemState = PerformanceState.CRITICAL;
        else if (items >= p.pressureItemCount) itemState = PerformanceState.PRESSURE;
        else itemState = PerformanceState.NORMAL;

        return max(entityState, itemState);
    }

    private static String reasonFor(PerformanceState msptState, PerformanceState populationState) {
        if (populationState.ordinal() > msptState.ordinal()) return "entity-pressure";
        if (msptState.ordinal() > populationState.ordinal()) return "mspt";
        if (msptState != PerformanceState.NORMAL) return "mspt+entity-pressure";
        return "healthy";
    }

    private static PerformanceState max(PerformanceState a, PerformanceState b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }

    private static boolean canRecoverFrom(PerformanceState current, double mspt, OptimizeChunksConfig.Performance p) {
        double margin = p.recoveryMarginMspt;
        return switch (current) {
            case EMERGENCY -> mspt < p.emergencyMspt - margin;
            case CRITICAL -> mspt < p.criticalMspt - margin;
            case PRESSURE -> mspt < p.pressureMspt - margin;
            case NORMAL -> false;
        };
    }

    private static double round(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    public static PerformanceState getState() {
        return state;
    }

    public static String getStateReason() {
        return stateReason;
    }

    public static double getSmoothedMspt() {
        return smoothedMspt;
    }

    public static double getLastTickMspt() {
        return lastTickMspt;
    }

    public static double getCurrentTickElapsedMs() {
        long start = tickStartNanos;
        if (start == 0L) return 0.0;
        return (System.nanoTime() - start) / 1_000_000.0;
    }

    public static boolean isSoftBudgetExceeded() {
        OptimizeChunksConfig config = ConfigManager.get();
        return config.performance.softTickBudgetEnabled
                && getCurrentTickElapsedMs() >= config.performance.softTickBudgetMs;
    }
}
