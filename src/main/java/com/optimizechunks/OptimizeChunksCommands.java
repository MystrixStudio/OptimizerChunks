package com.optimizechunks;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.governor.EntityDormancyGovernor;
import com.optimizechunks.governor.EntityLimitGovernor;
import com.optimizechunks.governor.MergeGovernor;
import com.optimizechunks.governor.PerformanceGovernor;
import com.optimizechunks.governor.TickWorkGovernor;
import com.mojang.brigadier.Command;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.entity.Entity;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.io.IOException;

public final class OptimizeChunksCommands {
    private OptimizeChunksCommands() { }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
                CommandManager.literal("optimizechunks")
                        .requires(source -> source.hasPermissionLevel(2))
                        .executes(context -> status(context.getSource()))
                        .then(CommandManager.literal("status").executes(context -> status(context.getSource())))
                        .then(CommandManager.literal("chunk").executes(context -> chunk(context.getSource())))
                        .then(CommandManager.literal("budget").executes(context -> playerBudget(context.getSource())))
                        .then(CommandManager.literal("hotchunks").executes(context -> hotChunks(context.getSource())))
                        .then(CommandManager.literal("reload").executes(context -> reload(context.getSource())))
                        .then(CommandManager.literal("autosafe")
                                .then(CommandManager.literal("on").executes(context -> setAutoSafe(context.getSource(), true)))
                                .then(CommandManager.literal("off").executes(context -> setAutoSafe(context.getSource(), false))))
                        .then(CommandManager.literal("limits")
                                .then(CommandManager.literal("on").executes(context -> setLimits(context.getSource(), true)))
                                .then(CommandManager.literal("off").executes(context -> setLimits(context.getSource(), false))))
                        .then(CommandManager.literal("merging")
                                .then(CommandManager.literal("on").executes(context -> setMerging(context.getSource(), true)))
                                .then(CommandManager.literal("off").executes(context -> setMerging(context.getSource(), false))))
                        .then(CommandManager.literal("ai")
                                .then(CommandManager.literal("on").executes(context -> setAi(context.getSource(), true)))
                                .then(CommandManager.literal("off").executes(context -> setAi(context.getSource(), false))))
                        .then(CommandManager.literal("spawning")
                                .then(CommandManager.literal("on").executes(context -> setSpawning(context.getSource(), true)))
                                .then(CommandManager.literal("off").executes(context -> setSpawning(context.getSource(), false))))
                        .then(CommandManager.literal("dormancy")
                                .then(CommandManager.literal("on").executes(context -> setDormancy(context.getSource(), true)))
                                .then(CommandManager.literal("off").executes(context -> setDormancy(context.getSource(), false))))
                        .then(CommandManager.literal("tickcore")
                                .then(CommandManager.literal("on").executes(context -> setTickCore(context.getSource(), true)))
                                .then(CommandManager.literal("off").executes(context -> setTickCore(context.getSource(), false))))
        ));
    }

    private static int status(ServerCommandSource source) {
        source.sendFeedback(() -> Text.literal(
                "OptimizeChunks: autoSafe=" + ConfigManager.get().automaticSafeProfile
                        + " state=" + PerformanceGovernor.getState()
                        + " reason=" + PerformanceGovernor.getStateReason()
                        + " EWMA=" + round(PerformanceGovernor.getSmoothedMspt()) + "ms"
                        + " last=" + round(PerformanceGovernor.getLastTickMspt()) + "ms"), false);
        source.sendFeedback(() -> Text.literal("Entity pressure: " + EntityLimitGovernor.describePressure()), false);
        source.sendFeedback(() -> Text.literal("Entity limits: " + EntityLimitGovernor.describeLimits()), false);
        source.sendFeedback(() -> Text.literal("Merging: " + MergeGovernor.describe()), false);
        source.sendFeedback(() -> Text.literal("Full-tick dormancy: " + EntityDormancyGovernor.describe()), false);
        source.sendFeedback(() -> Text.literal("Tick core: " + TickWorkGovernor.describe(source.getWorld())), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int chunk(ServerCommandSource source) {
        Entity entity = source.getEntity();
        if (entity == null) {
            source.sendError(Text.literal("Este comando debe ejecutarlo una entidad dentro del mundo."));
            return 0;
        }
        source.sendFeedback(() -> Text.literal("OptimizeChunks "
                + EntityLimitGovernor.describeChunk(source.getWorld(), entity.getChunkPos())), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int playerBudget(ServerCommandSource source) {
        Entity entity = source.getEntity();
        if (!(entity instanceof ServerPlayerEntity player)) {
            source.sendError(Text.literal("/optimizechunks budget debe ejecutarlo un jugador."));
            return 0;
        }
        source.sendFeedback(() -> Text.literal("OptimizeChunks " + EntityLimitGovernor.describePlayer(player)), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int hotChunks(ServerCommandSource source) {
        source.sendFeedback(() -> Text.literal("OptimizeChunks hot chunks:"), false);
        for (String line : EntityLimitGovernor.describeHotChunks(source.getWorld(), 5)) {
            source.sendFeedback(() -> Text.literal(line), false);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int reload(ServerCommandSource source) {
        ConfigManager.load();
        source.sendFeedback(() -> Text.literal("OptimizeChunks config recargada."), true);
        return Command.SINGLE_SUCCESS;
    }


    private static int setAutoSafe(ServerCommandSource source, boolean enabled) {
        ConfigManager.get().automaticSafeProfile = enabled;
        saveQuietly(source);
        if (enabled) {
            ConfigManager.load();
        }
        source.sendFeedback(() -> Text.literal(
                "Automatic safe profile: " + (enabled ? "ON" : "OFF")), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setLimits(ServerCommandSource source, boolean enabled) {
        ConfigManager.get().automaticSafeProfile = false;
        ConfigManager.get().entityLimits.enabled = enabled;
        saveQuietly(source);
        source.sendFeedback(() -> Text.literal("Entity limits: " + (enabled ? "ON" : "OFF")), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setMerging(ServerCommandSource source, boolean enabled) {
        ConfigManager.get().automaticSafeProfile = false;
        ConfigManager.get().entityMerging.enabled = enabled;
        saveQuietly(source);
        source.sendFeedback(() -> Text.literal("Dense item/XP merging: " + (enabled ? "ON" : "OFF")), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setAi(ServerCommandSource source, boolean enabled) {
        ConfigManager.get().automaticSafeProfile = false;
        ConfigManager.get().ai.enabled = enabled;
        saveQuietly(source);
        source.sendFeedback(() -> Text.literal("Adaptive mob AI: " + (enabled ? "ON" : "OFF")), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setSpawning(ServerCommandSource source, boolean enabled) {
        ConfigManager.get().automaticSafeProfile = false;
        ConfigManager.get().spawning.enabled = enabled;
        saveQuietly(source);
        source.sendFeedback(() -> Text.literal("Natural spawn governor: " + (enabled ? "ON" : "OFF")), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setDormancy(ServerCommandSource source, boolean enabled) {
        ConfigManager.get().automaticSafeProfile = false;
        ConfigManager.get().dormancy.enabled = enabled;
        saveQuietly(source);
        source.sendFeedback(() -> Text.literal("Full-tick dormancy: " + (enabled ? "ON (experimental)" : "OFF")), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int setTickCore(ServerCommandSource source, boolean enabled) {
        ConfigManager.get().automaticSafeProfile = false;
        ConfigManager.get().tickOptimization.enabled = enabled;
        saveQuietly(source);
        source.sendFeedback(() -> Text.literal("Tick core: " + (enabled ? "ON" : "OFF")), true);
        return Command.SINGLE_SUCCESS;
    }

    private static void saveQuietly(ServerCommandSource source) {
        try {
            ConfigManager.save();
        } catch (IOException exception) {
            OptimizeChunks.LOGGER.error("Failed to save config", exception);
            source.sendError(Text.literal("No se pudo guardar optimizechunks.json; revisa el log."));
        }
    }

    private static double round(double value) { return Math.round(value * 10.0) / 10.0; }
}
