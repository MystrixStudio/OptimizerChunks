package com.optimizechunks;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.governor.EntityLimitGovernor;
import com.optimizechunks.governor.MergeGovernor;
import com.optimizechunks.governor.PerformanceGovernor;
import com.optimizechunks.governor.PlayerSpatialIndex;
import com.optimizechunks.governor.TickWorkGovernor;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class OptimizeChunks implements ModInitializer {
    public static final String MOD_ID = "optimizechunks";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ConfigManager.load();
        OptimizeChunksCommands.register();

        ServerTickEvents.START_SERVER_TICK.register(server -> PerformanceGovernor.beginTick());
        ServerTickEvents.START_WORLD_TICK.register(world -> {
            TickWorkGovernor.beginWorldTick(world);
            PlayerSpatialIndex.beginWorldTick(world);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            // Include our housekeeping in measured MSPT instead of hiding its cost from the governor.
            MergeGovernor.onEndServerTick(server);
            EntityLimitGovernor.onEndServerTick(server);
            PerformanceGovernor.endTick(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TickWorkGovernor.clear();
            PlayerSpatialIndex.clear();
        });

        LOGGER.info("OptimizeChunks Entity Governor loaded (Fabric 1.21.1, server-side). State={}",
                PerformanceGovernor.getState());
        LOGGER.info("AI governor, central tick-work budget, shared player spatial index, entity-pressure fuse, natural spawn governor, density budgets and safe adaptive item/XP merging are active. Full-tick dormancy remains opt-in.");
    }
}
