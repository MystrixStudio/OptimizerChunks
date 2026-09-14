package com.optimizechunks.governor;

import com.optimizechunks.OptimizeChunks;
import com.optimizechunks.config.ConfigManager;

public final class OptimizationStats {
    private static long aiSkipped;
    private static long budgetSkipped;
    private static long centralAiBudgetDenied;
    private static long spawnAttemptsSkipped;
    private static long entitySpawnsBlocked;
    private static long entityTicksSuspended;
    private static long itemMerges;
    private static long xpMerges;
    private static long ticks;

    private OptimizationStats() { }

    public static void aiSkipped(boolean budget) {
        aiSkipped++;
        if (budget) budgetSkipped++;
    }

    public static void centralAiBudgetDenied() { centralAiBudgetDenied++; }
    public static void spawnSkipped() { spawnAttemptsSkipped++; }
    public static void entitySpawnBlocked(String bucket) { entitySpawnsBlocked++; }
    public static void entityTickSuspended() { entityTicksSuspended++; }
    public static void itemMerge() { itemMerges++; }
    public static void xpMerge() { xpMerges++; }

    public static void endTick() {
        ticks++;
        if (!ConfigManager.get().diagnostics.periodicSummary) return;
        int interval = ConfigManager.get().diagnostics.summaryIntervalTicks;
        if (ticks % interval != 0) return;

        OptimizeChunks.LOGGER.info(
                "Governor summary: state={}, EWMA={} ms, AI skipped={} (budget={}, centralDenied={}), full ticks suspended={}, natural spawn attempts skipped={}, spawns blocked={}, item merges={}, xp merges={}",
                PerformanceGovernor.getState(),
                Math.round(PerformanceGovernor.getSmoothedMspt() * 10.0) / 10.0,
                aiSkipped, budgetSkipped, centralAiBudgetDenied, entityTicksSuspended, spawnAttemptsSkipped,
                entitySpawnsBlocked, itemMerges, xpMerges
        );

        aiSkipped = 0;
        budgetSkipped = 0;
        centralAiBudgetDenied = 0;
        spawnAttemptsSkipped = 0;
        entitySpawnsBlocked = 0;
        entityTicksSuspended = 0;
        itemMerges = 0;
        xpMerges = 0;
    }
}
