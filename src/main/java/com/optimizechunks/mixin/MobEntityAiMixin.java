package com.optimizechunks.mixin;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.governor.AiGovernor;
import com.optimizechunks.governor.DormancyStateAccess;
import com.optimizechunks.governor.EntityDormancyGovernor;
import com.optimizechunks.governor.OptimizationStats;
import com.optimizechunks.governor.TickWorkGovernor;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MobEntity.class)
public abstract class MobEntityAiMixin implements DormancyStateAccess {
    @Unique
    private int optimizechunks$distanceBand = AiGovernor.BAND_NEAR;

    @Unique
    private long optimizechunks$nextDistanceCheck = Long.MIN_VALUE;

    @Unique
    private long optimizechunks$firstSeenTick = Long.MIN_VALUE;

    @Unique
    private int optimizechunks$consecutiveBudgetSkips = 0;

    @Unique
    private int optimizechunks$centralBudgetSkips = 0;

    @Unique
    private long optimizechunks$dormancyFirstSeenTick = Long.MIN_VALUE;

    @Unique
    private long optimizechunks$nextDormancyCheck = Long.MIN_VALUE;

    @Unique
    private boolean optimizechunks$hasNearbyPlayer = true;

    @Override
    public boolean optimizechunks$shouldSuspendFullTick(ServerWorld world) {
        if (!ConfigManager.get().enabled || !ConfigManager.get().dormancy.enabled) return false;

        MobEntity mob = (MobEntity) (Object) this;
        if (mob.isRemoved() || EntityDormancyGovernor.isProtected(mob)) {
            optimizechunks$hasNearbyPlayer = true;
            return false;
        }

        int fullTickInterval = EntityDormancyGovernor.intervalForCurrentState();
        if (fullTickInterval <= 1) {
            // NORMAL is intentionally zero-impact by default. Delay distance work until pressure.
            return false;
        }

        long time = world.getTime();
        int checkInterval = ConfigManager.get().dormancy.distanceCheckIntervalTicks;
        int graceTicks = ConfigManager.get().dormancy.newMobGraceTicks;

        if (optimizechunks$dormancyFirstSeenTick == Long.MIN_VALUE) {
            optimizechunks$dormancyFirstSeenTick = time;
            // Spread the first expensive proximity refresh across the check window.
            optimizechunks$nextDormancyCheck = time + graceTicks + Math.floorMod(mob.getId(), checkInterval);
            return false;
        }

        if (time - optimizechunks$dormancyFirstSeenTick < graceTicks) return false;

        if (time >= optimizechunks$nextDormancyCheck) {
            optimizechunks$hasNearbyPlayer = EntityDormancyGovernor.hasNearbyPlayer(
                    mob, world, ConfigManager.get().dormancy.playerRange);
            optimizechunks$nextDormancyCheck = time + checkInterval;
        }

        if (optimizechunks$hasNearbyPlayer) return false;

        // Sparse complete ticks instead of permanent freezing: this preserves periodic base state,
        // despawn opportunities and mod bookkeeping while removing most distant entity work.
        return Math.floorMod(time + mob.getId(), fullTickInterval) != 0L;
    }

    @Inject(method = "tickNewAi", at = @At("HEAD"), cancellable = true)
    private void optimizechunks$throttleHeavyAi(CallbackInfo ci) {
        if (!ConfigManager.get().enabled || !ConfigManager.get().ai.enabled) return;

        MobEntity mob = (MobEntity) (Object) this;
        if (!(mob.getWorld() instanceof ServerWorld world)) return;
        if (mob.isAiDisabled() || AiGovernor.isAlwaysActive(mob)) {
            optimizechunks$consecutiveBudgetSkips = 0;
            optimizechunks$centralBudgetSkips = 0;
            return;
        }

        long time = world.getTime();
        if (optimizechunks$firstSeenTick == Long.MIN_VALUE) {
            optimizechunks$firstSeenTick = time;
        }

        // Grace period protects custom spawn initialization and newly loaded mobs.
        if (time - optimizechunks$firstSeenTick < ConfigManager.get().ai.newMobGraceTicks) {
            optimizechunks$consecutiveBudgetSkips = 0;
            optimizechunks$centralBudgetSkips = 0;
            return;
        }

        if (time >= optimizechunks$nextDistanceCheck) {
            optimizechunks$distanceBand = AiGovernor.computeDistanceBand(mob, world);
            optimizechunks$nextDistanceCheck = time + ConfigManager.get().ai.distanceCheckIntervalTicks;
        }

        // Same-tick safety valve. It reacts immediately to a spike rather than waiting for
        // the averaged performance state to update. Near mobs are never affected.
        if (AiGovernor.shouldSkipForBudget(optimizechunks$distanceBand)) {
            if (optimizechunks$consecutiveBudgetSkips < ConfigManager.get().ai.maxConsecutiveBudgetSkips) {
                optimizechunks$consecutiveBudgetSkips++;
                OptimizationStats.aiSkipped(true);
                ci.cancel();
                return;
            }
            // Forced wake prevents starvation when the server is continuously overloaded.
            optimizechunks$consecutiveBudgetSkips = 0;
            return;
        }

        optimizechunks$consecutiveBudgetSkips = 0;

        int interval = AiGovernor.intervalFor(optimizechunks$distanceBand);
        if (interval > 1
                && Math.floorMod(time + mob.getId(), interval) != 0L) {
            // Spread mobs across different ticks instead of producing one large AI burst.
            OptimizationStats.aiSkipped(false);
            ci.cancel();
            return;
        }

        // A second global guard prevents hundreds of medium/far mobs whose stagger happens to line
        // up from all performing heavy goal work in the same server tick. Near gameplay is exempt.
        if (!TickWorkGovernor.tryAcquireAiPass(world, optimizechunks$distanceBand)) {
            if (optimizechunks$centralBudgetSkips < ConfigManager.get().ai.maxConsecutiveBudgetSkips) {
                optimizechunks$centralBudgetSkips++;
                OptimizationStats.aiSkipped(true);
                ci.cancel();
                return;
            }
            // Bounded starvation escape. One pass is allowed, then the entity re-enters the budget.
            optimizechunks$centralBudgetSkips = 0;
        } else {
            optimizechunks$centralBudgetSkips = 0;
        }
    }
}
