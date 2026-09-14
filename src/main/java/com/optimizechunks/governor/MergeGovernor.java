package com.optimizechunks.governor;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.config.OptimizeChunksConfig;
import com.optimizechunks.mixin.ExperienceOrbEntityInvoker;
import com.optimizechunks.mixin.ItemEntityAccess;
import com.optimizechunks.mixin.ItemEntityInvoker;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Dense-chunk item/XP merger.
 *
 * <p>The item path never intercepts entity spawning. Freshly dropped items exist normally and are
 * protected by an age grace period before this governor may consider them. Once eligible,
 * Minecraft's own private ItemEntity.tryMerge routine remains the authority for transfer/discard
 * semantics. 1.5.2 adds pressure-adaptive cleanup and a hard housekeeping time budget so cleanup
 * cannot become its own long tick.</p>
 */
public final class MergeGovernor {
    private static long ticks;

    private MergeGovernor() { }

    public static void onEndServerTick(MinecraftServer server) {
        OptimizeChunksConfig root = ConfigManager.get();
        OptimizeChunksConfig.EntityMerging config = root.entityMerging;
        if (!root.enabled || !config.enabled) return;

        ticks++;

        int knownItems = EntityLimitGovernor.hasSnapshot() ? EntityLimitGovernor.getTotalItems() : -1;
        int knownXp = EntityLimitGovernor.hasSnapshot() ? EntityLimitGovernor.getTotalExperienceOrbs() : -1;
        PerformanceState effectiveState = effectiveState(root.performance);
        MergeProfile profile = profileFor(config, effectiveState);

        if (ticks % profile.intervalTicks != 0) return;

        boolean scanItems = knownItems < 0 || config.minimumItemsPerWorld <= 0
                || knownItems >= config.minimumItemsPerWorld;
        boolean scanXp = knownXp < 0 || config.minimumExperienceOrbsPerWorld <= 0
                || knownXp >= config.minimumExperienceOrbsPerWorld;
        if (!scanItems && !scanXp) return;

        long budgetNanos = Math.max(250_000L, (long) (config.maxWorkMsPerPass * 1_000_000.0));
        long deadline = System.nanoTime() + budgetNanos;

        for (ServerWorld world : server.getWorlds()) {
            if (System.nanoTime() >= deadline) break;
            mergeWorld(world, config, profile, scanItems, scanXp, deadline);
        }
    }

    public static String describe() {
        OptimizeChunksConfig root = ConfigManager.get();
        OptimizeChunksConfig.EntityMerging m = root.entityMerging;
        MergeProfile p = profileFor(m, effectiveState(root.performance));
        return "enabled=" + m.enabled
                + " adaptive=" + m.adaptive
                + " interval=" + p.intervalTicks + "t"
                + " itemRadius=" + round(p.itemRadius)
                + " minChunk=" + p.minimumItemsPerChunk
                + " grace=" + m.itemGraceTicks + "t"
                + " ownedGrace=" + m.ownedItemGraceTicks + "t"
                + " budget=" + round(m.maxWorkMsPerPass) + "ms";
    }

    private static PerformanceState effectiveState(OptimizeChunksConfig.Performance performance) {
        PerformanceState state = PerformanceGovernor.getState();
        PerformanceState population = PerformanceGovernor.classifyPopulation(performance);
        return population.ordinal() > state.ordinal() ? population : state;
    }

    private static MergeProfile profileFor(OptimizeChunksConfig.EntityMerging c, PerformanceState state) {
        if (!c.adaptive || state == PerformanceState.NORMAL) {
            return new MergeProfile(c.intervalTicks, c.itemRadius, c.experienceRadius,
                    c.minimumItemsPerChunk, c.minimumExperienceOrbsPerChunk,
                    c.maxItemMergesPerWorld, c.maxExperienceMergesPerWorld);
        }

        int interval;
        double radiusMultiplier;
        double thresholdMultiplier;
        double mergeBudgetMultiplier;
        switch (state) {
            case PRESSURE -> {
                interval = c.pressureIntervalTicks;
                radiusMultiplier = c.pressureRadiusMultiplier;
                thresholdMultiplier = c.pressureThresholdMultiplier;
                mergeBudgetMultiplier = c.pressureMergeBudgetMultiplier;
            }
            case CRITICAL -> {
                interval = c.criticalIntervalTicks;
                radiusMultiplier = c.criticalRadiusMultiplier;
                thresholdMultiplier = c.criticalThresholdMultiplier;
                mergeBudgetMultiplier = c.criticalMergeBudgetMultiplier;
            }
            case EMERGENCY -> {
                interval = c.emergencyIntervalTicks;
                radiusMultiplier = c.emergencyRadiusMultiplier;
                thresholdMultiplier = c.emergencyThresholdMultiplier;
                mergeBudgetMultiplier = c.emergencyMergeBudgetMultiplier;
            }
            default -> throw new IllegalStateException("Unexpected state: " + state);
        }

        return new MergeProfile(
                interval,
                Math.min(8.0, c.itemRadius * radiusMultiplier),
                Math.min(8.0, c.experienceRadius * radiusMultiplier),
                scaleThreshold(c.minimumItemsPerChunk, thresholdMultiplier),
                scaleThreshold(c.minimumExperienceOrbsPerChunk, thresholdMultiplier),
                scaleBudget(c.maxItemMergesPerWorld, mergeBudgetMultiplier),
                scaleBudget(c.maxExperienceMergesPerWorld, mergeBudgetMultiplier)
        );
    }

    private static int scaleThreshold(int base, double multiplier) {
        return Math.max(2, (int) Math.floor(base * multiplier));
    }

    private static int scaleBudget(int base, double multiplier) {
        return Math.max(1, (int) Math.min(100_000L, Math.round(base * multiplier)));
    }

    private static void mergeWorld(ServerWorld world, OptimizeChunksConfig.EntityMerging config,
                                   MergeProfile profile, boolean scanItems, boolean scanXp,
                                   long deadline) {
        Map<Long, List<ItemEntity>> items = scanItems ? new HashMap<>() : null;
        Map<Long, List<ExperienceOrbEntity>> xp = scanXp ? new HashMap<>() : null;
        int scanned = 0;

        for (Entity entity : world.iterateEntities()) {
            if (++scanned > config.maxEntitiesScannedPerWorld) break;
            if ((scanned & 127) == 0 && System.nanoTime() >= deadline) return;
            if (entity.isRemoved()) continue;

            ChunkPos pos = entity.getChunkPos();
            long key = pos.toLong();
            if (scanItems && entity instanceof ItemEntity item) {
                // Count all drops in the chunk so the density threshold reflects actual load.
                items.computeIfAbsent(key, ignored -> new ArrayList<>()).add(item);
            } else if (scanXp && entity instanceof ExperienceOrbEntity orb) {
                xp.computeIfAbsent(key, ignored -> new ArrayList<>()).add(orb);
            }
        }

        if (System.nanoTime() >= deadline) return;

        if (scanItems) {
            double itemRadiusSq = profile.itemRadius * profile.itemRadius;
            int itemMergesRemaining = profile.maxItemMergesPerWorld;
            for (List<ItemEntity> list : items.values()) {
                if (itemMergesRemaining <= 0 || System.nanoTime() >= deadline) break;
                if (list.size() < profile.minimumItemsPerChunk) continue;
                itemMergesRemaining -= mergeItems(
                        list, itemRadiusSq, config, itemMergesRemaining, deadline);
            }
        }

        if (scanXp && System.nanoTime() < deadline) {
            double xpRadiusSq = profile.experienceRadius * profile.experienceRadius;
            int xpMergesRemaining = profile.maxExperienceMergesPerWorld;
            for (List<ExperienceOrbEntity> list : xp.values()) {
                if (xpMergesRemaining <= 0 || System.nanoTime() >= deadline) break;
                if (list.size() < profile.minimumExperienceOrbsPerChunk) continue;
                xpMergesRemaining -= mergeXp(
                        list, xpRadiusSq, config.maxPairChecksPerChunk, xpMergesRemaining, deadline);
            }
        }
    }

    private static int mergeItems(List<ItemEntity> list, double radiusSq,
                                  OptimizeChunksConfig.EntityMerging config, int maxMerges,
                                  long deadline) {
        int checks = 0;
        int merges = 0;

        for (int i = 0; i < list.size(); i++) {
            if (System.nanoTime() >= deadline) return merges;
            ItemEntity a = list.get(i);
            if (!eligibleItem(a, config)) continue;

            for (int j = i + 1; j < list.size(); j++) {
                if (merges >= maxMerges) return merges;
                if (a.isRemoved()) break;

                ItemEntity b = list.get(j);
                if (b.isRemoved()) continue;

                // Cheap filters do not consume the expensive pair-check budget. Horde drops are
                // usually a mixture of many item types, so counting obvious mismatches against
                // maxPairChecksPerChunk would prevent useful compaction.
                ItemStack aStack = a.getStack();
                ItemStack bStack = b.getStack();
                if (aStack.getItem() != bStack.getItem()) continue;
                if (distanceSquared(a, b) > radiusSq) continue;
                if (!eligibleItem(b, config)) continue;
                if (!compatibleOwner(a, b, config)) continue;

                if (++checks > config.maxPairChecksPerChunk) return merges;
                if ((checks & 63) == 0 && System.nanoTime() >= deadline) return merges;
                if (!ItemStack.areItemsAndComponentsEqual(aStack, bStack)) continue;
                if (!ItemEntity.canMerge(aStack, bStack)) continue;

                boolean aRemovedBefore = a.isRemoved();
                boolean bRemovedBefore = b.isRemoved();
                int aCountBefore = aStack.getCount();
                int bCountBefore = bStack.getCount();

                // Both entities already passed the Q-drop grace checks. Vanilla performs the
                // actual stack transfer, pickup-delay/age handling and source discard.
                ((ItemEntityInvoker) (Object) a).optimizechunks$invokeTryMerge(b);

                boolean changed = (!aRemovedBefore && a.isRemoved())
                        || (!bRemovedBefore && b.isRemoved())
                        || (!a.isRemoved() && a.getStack().getCount() != aCountBefore)
                        || (!b.isRemoved() && b.getStack().getCount() != bCountBefore);

                if (changed) {
                    merges++;
                    OptimizationStats.itemMerge();
                    // Once the current survivor is full (or was consumed), move to the next
                    // source instead of wasting the remaining pair-check budget on impossible
                    // merges. This matters for 500-1000+ single-item horde drops.
                    if (a.isRemoved() || a.getStack().getCount() >= a.getStack().getMaxCount()) {
                        break;
                    }
                }
            }
        }
        return merges;
    }

    private static boolean eligibleItem(ItemEntity item, OptimizeChunksConfig.EntityMerging config) {
        if (item.isRemoved()) return false;

        ItemStack stack = item.getStack();
        if (stack.isEmpty() || stack.getCount() >= stack.getMaxCount()) return false;

        // Essential Q-drop fix: expanded-radius merging never touches fresh drops.
        int age = item.getItemAge();
        if (age < config.itemGraceTicks) return false;

        ItemEntityAccess access = (ItemEntityAccess) (Object) item;
        boolean ownedOrThrown = access.optimizechunks$getOwnerUuid() != null
                || access.optimizechunks$getThrowerUuid() != null;
        if (ownedOrThrown && age < config.ownedItemGraceTicks) return false;

        // Respect plugin/mod pickup semantics, especially infinite or extended pickup delays.
        if (config.protectPickupDelay && item.cannotPickup()) return false;

        if (config.protectCustomNamedItems
                && (item.hasCustomName() || stack.contains(DataComponentTypes.CUSTOM_NAME))) {
            return false;
        }
        if (config.protectCustomDataItems && stack.contains(DataComponentTypes.CUSTOM_DATA)) {
            return false;
        }

        return true;
    }

    private static boolean compatibleOwner(ItemEntity a, ItemEntity b,
                                           OptimizeChunksConfig.EntityMerging config) {
        if (!config.requireSameOwner) return true;

        ItemEntityAccess aa = (ItemEntityAccess) (Object) a;
        ItemEntityAccess bb = (ItemEntityAccess) (Object) b;
        UUID aOwner = aa.optimizechunks$getOwnerUuid();
        UUID bOwner = bb.optimizechunks$getOwnerUuid();

        // Ownership can affect pickup rights. Thrower UUID only extends the grace period; requiring
        // identical throwers forever would prevent horde drops from compacting effectively.
        return Objects.equals(aOwner, bOwner);
    }

    private static int mergeXp(List<ExperienceOrbEntity> list, double radiusSq,
                               int maxChecks, int maxMerges, long deadline) {
        int checks = 0;
        int merges = 0;
        for (int i = 0; i < list.size(); i++) {
            if (System.nanoTime() >= deadline) return merges;
            ExperienceOrbEntity a = list.get(i);
            if (a.isRemoved()) continue;

            for (int j = i + 1; j < list.size(); j++) {
                if (++checks > maxChecks || merges >= maxMerges) return merges;
                if ((checks & 63) == 0 && System.nanoTime() >= deadline) return merges;
                if (a.isRemoved()) break;
                ExperienceOrbEntity b = list.get(j);
                if (b.isRemoved() || distanceSquared(a, b) > radiusSq) continue;

                ExperienceOrbEntityInvoker invoker = (ExperienceOrbEntityInvoker) (Object) a;
                if (!invoker.optimizechunks$invokeIsMergeable(b)) continue;
                invoker.optimizechunks$invokeMerge(b);
                merges++;
                OptimizationStats.xpMerge();
            }
        }
        return merges;
    }

    private static double distanceSquared(Entity a, Entity b) {
        double dx = a.getX() - b.getX();
        double dy = a.getY() - b.getY();
        double dz = a.getZ() - b.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    private static double round(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static final class MergeProfile {
        final int intervalTicks;
        final double itemRadius;
        final double experienceRadius;
        final int minimumItemsPerChunk;
        final int minimumExperienceOrbsPerChunk;
        final int maxItemMergesPerWorld;
        final int maxExperienceMergesPerWorld;

        MergeProfile(int intervalTicks, double itemRadius, double experienceRadius,
                     int minimumItemsPerChunk, int minimumExperienceOrbsPerChunk,
                     int maxItemMergesPerWorld, int maxExperienceMergesPerWorld) {
            this.intervalTicks = intervalTicks;
            this.itemRadius = itemRadius;
            this.experienceRadius = experienceRadius;
            this.minimumItemsPerChunk = minimumItemsPerChunk;
            this.minimumExperienceOrbsPerChunk = minimumExperienceOrbsPerChunk;
            this.maxItemMergesPerWorld = maxItemMergesPerWorld;
            this.maxExperienceMergesPerWorld = maxExperienceMergesPerWorld;
        }
    }
}
