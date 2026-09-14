package com.optimizechunks.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.optimizechunks.OptimizeChunks;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("optimizechunks.json");
    private static volatile OptimizeChunksConfig config = new OptimizeChunksConfig();

    private ConfigManager() {
    }

    public static OptimizeChunksConfig get() {
        return config;
    }

    public static synchronized void load() {
        try {
            Files.createDirectories(CONFIG_PATH.getParent());

            if (Files.notExists(CONFIG_PATH)) {
                config = new OptimizeChunksConfig();
                applyAutomaticSafeProfile(config);
                upgradeStockHighPresenceProfile(config);
                sanitize(config);
                save();
                OptimizeChunks.LOGGER.info("Created default config at {}", CONFIG_PATH);
                return;
            }

            try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
                OptimizeChunksConfig loaded = GSON.fromJson(reader, OptimizeChunksConfig.class);
                config = loaded != null ? loaded : new OptimizeChunksConfig();
            }

            ensureNestedObjects(config);
            applyAutomaticSafeProfile(config);
            upgradeStockHighPresenceProfile(config);
            sanitize(config);
            // Persist newly introduced defaults/canonical fields so upgrades are self-healing.
            save();
            OptimizeChunks.LOGGER.info("Loaded config from {}", CONFIG_PATH);
        } catch (Exception exception) {
            OptimizeChunks.LOGGER.error("Failed to load config. Using safe defaults.", exception);
            config = new OptimizeChunksConfig();
            applyAutomaticSafeProfile(config);
            upgradeStockHighPresenceProfile(config);
            sanitize(config);
        }
    }

    public static synchronized void save() throws IOException {
        try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
            GSON.toJson(config, writer);
        }
    }

    private static void ensureNestedObjects(OptimizeChunksConfig c) {
        if (c.performance == null) c.performance = new OptimizeChunksConfig.Performance();
        if (c.tickOptimization == null) c.tickOptimization = new OptimizeChunksConfig.TickOptimization();
        if (c.ai == null) c.ai = new OptimizeChunksConfig.Ai();
        if (c.dormancy == null) c.dormancy = new OptimizeChunksConfig.Dormancy();
        if (c.spawning == null) c.spawning = new OptimizeChunksConfig.Spawning();
        if (c.entityLimits == null) c.entityLimits = new OptimizeChunksConfig.EntityLimits();
        if (c.entityMerging == null) c.entityMerging = new OptimizeChunksConfig.EntityMerging();
        if (c.compatibility == null) c.compatibility = new OptimizeChunksConfig.Compatibility();
        if (c.diagnostics == null) c.diagnostics = new OptimizeChunksConfig.Diagnostics();

        OptimizeChunksConfig.Ai defaultsAi = new OptimizeChunksConfig.Ai();
        if (c.ai.normal == null) c.ai.normal = defaultsAi.normal;
        if (c.ai.pressure == null) c.ai.pressure = defaultsAi.pressure;
        if (c.ai.critical == null) c.ai.critical = defaultsAi.critical;
        if (c.ai.emergency == null) c.ai.emergency = defaultsAi.emergency;

        OptimizeChunksConfig.Spawning defaultsSpawning = new OptimizeChunksConfig.Spawning();
        if (c.spawning.normal == null) c.spawning.normal = defaultsSpawning.normal;
        if (c.spawning.pressure == null) c.spawning.pressure = defaultsSpawning.pressure;
        if (c.spawning.critical == null) c.spawning.critical = defaultsSpawning.critical;
        if (c.spawning.emergency == null) c.spawning.emergency = defaultsSpawning.emergency;

        OptimizeChunksConfig.EntityLimits defaultLimits = new OptimizeChunksConfig.EntityLimits();
        if (c.entityLimits.chunk == null) c.entityLimits.chunk = defaultLimits.chunk;
        if (c.entityLimits.world == null) c.entityLimits.world = defaultLimits.world;
        if (c.entityLimits.perPlayer == null) c.entityLimits.perPlayer = defaultLimits.perPlayer;
        if (c.entityLimits.namespaceLimits == null) {
            c.entityLimits.namespaceLimits = new java.util.LinkedHashMap<>(defaultLimits.namespaceLimits);
        }
        for (var entry : c.entityLimits.namespaceLimits.entrySet()) {
            if (entry.getValue() == null) entry.setValue(new OptimizeChunksConfig.NamespaceLimits());
            if (entry.getValue().chunk == null) entry.getValue().chunk = new OptimizeChunksConfig.EntityCaps();
            if (entry.getValue().perPlayer == null) entry.getValue().perPlayer = new OptimizeChunksConfig.EntityCaps();
        }
        if (c.entityLimits.exemptNamespaces == null) c.entityLimits.exemptNamespaces = new java.util.ArrayList<>();
        if (c.entityLimits.exemptEntities == null) c.entityLimits.exemptEntities = new java.util.ArrayList<>();

        OptimizeChunksConfig.Compatibility defaultsCompatibility = new OptimizeChunksConfig.Compatibility();
        if (c.compatibility.delegateAiNamespaces == null) {
            c.compatibility.delegateAiNamespaces = new java.util.ArrayList<>(defaultsCompatibility.delegateAiNamespaces);
        }
        if (c.compatibility.delegateAiEntities == null) {
            c.compatibility.delegateAiEntities = new java.util.ArrayList<>();
        }
        if (c.compatibility.logicalAnimalEntities == null) {
            c.compatibility.logicalAnimalEntities = new java.util.ArrayList<>(defaultsCompatibility.logicalAnimalEntities);
        }
        if (c.compatibility.netZeroReplacementNamespaces == null) {
            c.compatibility.netZeroReplacementNamespaces =
                    new java.util.ArrayList<>(defaultsCompatibility.netZeroReplacementNamespaces);
        }
        if (c.compatibility.netZeroReplacementProvenanceTags == null) {
            c.compatibility.netZeroReplacementProvenanceTags =
                    new java.util.ArrayList<>(defaultsCompatibility.netZeroReplacementProvenanceTags);
        }
        if (c.compatibility.parasiteReplacementSourceEntities == null) {
            c.compatibility.parasiteReplacementSourceEntities =
                    new java.util.ArrayList<>(defaultsCompatibility.parasiteReplacementSourceEntities);
        }
        if (c.compatibility.importantNamespaces == null) {
            c.compatibility.importantNamespaces = new java.util.ArrayList<>();
        }
        if (c.compatibility.importantEntities == null) {
            c.compatibility.importantEntities = new java.util.ArrayList<>();
        }
        if (c.compatibility.alwaysActiveNamespaces == null) {
            c.compatibility.alwaysActiveNamespaces = new java.util.ArrayList<>();
        }
        if (c.compatibility.alwaysActiveEntities == null) {
            c.compatibility.alwaysActiveEntities = new java.util.ArrayList<>();
        }
    }

    private static void applyAutomaticSafeProfile(OptimizeChunksConfig c) {
        if (!c.automaticSafeProfile) return;

        // Keep every safe optimization lane alive automatically. These are throttlers/caches, not
        // destructive gameplay switches. Operators can set automaticSafeProfile=false if they want
        // manual per-subsystem control.
        c.enabled = true;
        c.performance.softTickBudgetEnabled = true;
        c.performance.entityPressureEnabled = true;
        c.tickOptimization.enabled = true;
        c.ai.enabled = true;
        c.dormancy.enabled = true;
        c.spawning.enabled = true;
        c.entityLimits.enabled = true;
        c.entityMerging.enabled = true;
        c.entityMerging.adaptive = true;

        // Never auto-enable destructive spawn blockers. They can make a parasite server look empty
        // because replacement depends on vanilla source entities reaching ENTITY_LOAD.
        c.spawning.blockAllNaturalSpawning = false;
        c.spawning.blockNaturalMonsters = false;
        c.spawning.blockNaturalPeaceful = false;

        if (!c.compatibility.delegateAiNamespaces.contains("mythicus_pa")) {
            c.compatibility.delegateAiNamespaces.add("mythicus_pa");
        }
        if (!c.compatibility.netZeroReplacementNamespaces.contains("mythicus_pa")) {
            c.compatibility.netZeroReplacementNamespaces.add("mythicus_pa");
        }
        if (!c.compatibility.netZeroReplacementProvenanceTags
                .contains("mythicus_pa:spawn_provenance=conversion_scan")) {
            c.compatibility.netZeroReplacementProvenanceTags
                    .add("mythicus_pa:spawn_provenance=conversion_scan");
        }
        c.compatibility.preserveParasiteReplacementSourceSpawning = true;
        c.compatibility.parasiteSourcesBypassNaturalSpawnBlockers = true;
        c.compatibility.preserveParasiteReplacementSourceEntityCaps = true;
        c.compatibility.delegateParasitePopulationAdmission = true;

        OptimizeChunksConfig.Compatibility defaults = new OptimizeChunksConfig.Compatibility();
        for (String source : defaults.parasiteReplacementSourceEntities) {
            if (!c.compatibility.parasiteReplacementSourceEntities.contains(source)) {
                c.compatibility.parasiteReplacementSourceEntities.add(source);
            }
        }
        for (String animal : defaults.logicalAnimalEntities) {
            if (!c.compatibility.logicalAnimalEntities.contains(animal)) {
                c.compatibility.logicalAnimalEntities.add(animal);
            }
        }
    }

    private static void upgradeStockHighPresenceProfile(OptimizeChunksConfig c) {
        // Upgrade only the exact stock 1.6.1 thresholds; operator-tuned values are preserved.
        if (c.performance.pressureEntityCount == 3200
                && c.performance.criticalEntityCount == 4200
                && c.performance.emergencyEntityCount == 5200) {
            c.performance.pressureEntityCount = 7000;
            c.performance.criticalEntityCount = 11000;
            c.performance.emergencyEntityCount = 15000;
        }
        if (Double.compare(c.performance.pressureMspt, 38.0) == 0
                && Double.compare(c.performance.criticalMspt, 48.0) == 0
                && Double.compare(c.performance.emergencyMspt, 62.0) == 0) {
            c.performance.pressureMspt = 46.0;
            c.performance.criticalMspt = 55.0;
            c.performance.emergencyMspt = 68.0;
        }
    }

    private static void sanitize(OptimizeChunksConfig c) {
        c.performance.pressureMspt = clamp(c.performance.pressureMspt, 25.0, 100.0);
        c.performance.criticalMspt = Math.max(c.performance.pressureMspt + 1.0,
                clamp(c.performance.criticalMspt, 26.0, 150.0));
        c.performance.emergencyMspt = Math.max(c.performance.criticalMspt + 1.0,
                clamp(c.performance.emergencyMspt, 27.0, 250.0));
        c.performance.recoveryMarginMspt = clamp(c.performance.recoveryMarginMspt, 0.0, 20.0);
        c.performance.recoveryTicks = clamp(c.performance.recoveryTicks, 20, 2400);
        c.performance.ewmaAlpha = clamp(c.performance.ewmaAlpha, 0.01, 1.0);
        c.performance.softTickBudgetMs = clamp(c.performance.softTickBudgetMs, 20.0, 49.0);
        c.performance.pressureEntityCount = clamp(c.performance.pressureEntityCount, 100, 1_000_000);
        c.performance.criticalEntityCount = Math.max(c.performance.pressureEntityCount + 1,
                clamp(c.performance.criticalEntityCount, 101, 1_000_000));
        c.performance.emergencyEntityCount = Math.max(c.performance.criticalEntityCount + 1,
                clamp(c.performance.emergencyEntityCount, 102, 1_000_000));
        c.performance.pressureItemCount = clamp(c.performance.pressureItemCount, 10, 1_000_000);
        c.performance.criticalItemCount = Math.max(c.performance.pressureItemCount + 1,
                clamp(c.performance.criticalItemCount, 11, 1_000_000));
        c.performance.emergencyItemCount = Math.max(c.performance.criticalItemCount + 1,
                clamp(c.performance.emergencyItemCount, 12, 1_000_000));

        c.tickOptimization.playerIndexBucketSize = clamp(c.tickOptimization.playerIndexBucketSize, 16, 128);
        c.tickOptimization.normalAiPassBudget = clamp(c.tickOptimization.normalAiPassBudget, 16, 100_000);
        c.tickOptimization.pressureAiPassBudget = clamp(c.tickOptimization.pressureAiPassBudget, 16, c.tickOptimization.normalAiPassBudget);
        c.tickOptimization.criticalAiPassBudget = clamp(c.tickOptimization.criticalAiPassBudget, 16, c.tickOptimization.pressureAiPassBudget);
        c.tickOptimization.emergencyAiPassBudget = clamp(c.tickOptimization.emergencyAiPassBudget, 16, c.tickOptimization.criticalAiPassBudget);

        c.ai.distanceCheckIntervalTicks = clamp(c.ai.distanceCheckIntervalTicks, 1, 200);
        c.ai.nearDistance = clamp(c.ai.nearDistance, 16.0, 256.0);
        c.ai.mediumDistance = Math.max(c.ai.nearDistance + 1.0, clamp(c.ai.mediumDistance, 17.0, 384.0));
        c.ai.farDistance = Math.max(c.ai.mediumDistance + 1.0, clamp(c.ai.farDistance, 18.0, 512.0));
        c.ai.newMobGraceTicks = clamp(c.ai.newMobGraceTicks, 0, 2400);
        c.ai.maxConsecutiveBudgetSkips = clamp(c.ai.maxConsecutiveBudgetSkips, 1, 200);

        sanitizeIntervals(c.ai.normal);
        sanitizeIntervals(c.ai.pressure);
        sanitizeIntervals(c.ai.critical);
        sanitizeIntervals(c.ai.emergency);

        c.dormancy.distanceCheckIntervalTicks = clamp(c.dormancy.distanceCheckIntervalTicks, 1, 200);
        c.dormancy.playerRange = clamp(c.dormancy.playerRange, 16.0, 512.0);
        c.dormancy.newMobGraceTicks = clamp(c.dormancy.newMobGraceTicks, 0, 2400);
        c.dormancy.normalInterval = clamp(c.dormancy.normalInterval, 1, 100);
        c.dormancy.pressureInterval = clamp(c.dormancy.pressureInterval, 1, 100);
        c.dormancy.criticalInterval = clamp(c.dormancy.criticalInterval, 1, 100);
        c.dormancy.emergencyInterval = clamp(c.dormancy.emergencyInterval, 1, 100);

        sanitizeSpawnIntervals(c.spawning.normal);
        sanitizeSpawnIntervals(c.spawning.pressure);
        sanitizeSpawnIntervals(c.spawning.critical);
        sanitizeSpawnIntervals(c.spawning.emergency);

        c.entityLimits.snapshotIntervalTicks = clamp(c.entityLimits.snapshotIntervalTicks, 1, 1200);
        c.entityLimits.normalMultiplier = clamp(c.entityLimits.normalMultiplier, 0.10, 1.00);
        c.entityLimits.pressureMultiplier = clamp(c.entityLimits.pressureMultiplier, 0.10, 1.00);
        c.entityLimits.criticalMultiplier = clamp(c.entityLimits.criticalMultiplier, 0.10, 1.00);
        c.entityLimits.emergencyMultiplier = clamp(c.entityLimits.emergencyMultiplier, 0.10, 1.00);
        c.entityLimits.animalMultiplierFloor = clamp(c.entityLimits.animalMultiplierFloor, 0.10, 1.00);
        c.entityLimits.playerRadius = clamp(c.entityLimits.playerRadius, 16.0, 512.0);
        c.compatibility.parasiteCrowdPlayersPerStep = clamp(c.compatibility.parasiteCrowdPlayersPerStep, 1, 64);
        c.compatibility.parasiteCrowdMultiplierPerStep = clamp(c.compatibility.parasiteCrowdMultiplierPerStep, 0.0, 2.0);
        c.compatibility.parasiteCrowdMaxMultiplier = clamp(c.compatibility.parasiteCrowdMaxMultiplier, 1.0, 16.0);
        sanitizeEntityCaps(c.entityLimits.chunk);
        sanitizeEntityCaps(c.entityLimits.world);
        sanitizeEntityCaps(c.entityLimits.perPlayer);
        for (OptimizeChunksConfig.NamespaceLimits ns : c.entityLimits.namespaceLimits.values()) {
            sanitizeEntityCaps(ns.chunk);
            sanitizeEntityCaps(ns.perPlayer);
        }

        c.entityMerging.intervalTicks = clamp(c.entityMerging.intervalTicks, 1, 1200);
        c.entityMerging.itemRadius = clamp(c.entityMerging.itemRadius, 0.5, 8.0);
        c.entityMerging.experienceRadius = clamp(c.entityMerging.experienceRadius, 0.5, 8.0);
        c.entityMerging.minimumItemsPerChunk = clamp(c.entityMerging.minimumItemsPerChunk, 2, 10000);
        c.entityMerging.minimumExperienceOrbsPerChunk = clamp(c.entityMerging.minimumExperienceOrbsPerChunk, 2, 10000);
        c.entityMerging.itemGraceTicks = clamp(c.entityMerging.itemGraceTicks, 20, 1200);
        c.entityMerging.ownedItemGraceTicks = Math.max(c.entityMerging.itemGraceTicks,
                clamp(c.entityMerging.ownedItemGraceTicks, 20, 2400));
        c.entityMerging.maxPairChecksPerChunk = clamp(c.entityMerging.maxPairChecksPerChunk, 32, 100000);
        c.entityMerging.maxEntitiesScannedPerWorld = clamp(c.entityMerging.maxEntitiesScannedPerWorld, 100, 1000000);
        c.entityMerging.maxItemMergesPerWorld = clamp(c.entityMerging.maxItemMergesPerWorld, 1, 100000);
        c.entityMerging.maxExperienceMergesPerWorld = clamp(c.entityMerging.maxExperienceMergesPerWorld, 1, 100000);
        c.entityMerging.pressureIntervalTicks = clamp(c.entityMerging.pressureIntervalTicks, 1, c.entityMerging.intervalTicks);
        c.entityMerging.criticalIntervalTicks = clamp(c.entityMerging.criticalIntervalTicks, 1, c.entityMerging.pressureIntervalTicks);
        c.entityMerging.emergencyIntervalTicks = clamp(c.entityMerging.emergencyIntervalTicks, 1, c.entityMerging.criticalIntervalTicks);
        c.entityMerging.pressureRadiusMultiplier = clamp(c.entityMerging.pressureRadiusMultiplier, 1.0, 3.0);
        c.entityMerging.criticalRadiusMultiplier = Math.max(c.entityMerging.pressureRadiusMultiplier,
                clamp(c.entityMerging.criticalRadiusMultiplier, 1.0, 3.0));
        c.entityMerging.emergencyRadiusMultiplier = Math.max(c.entityMerging.criticalRadiusMultiplier,
                clamp(c.entityMerging.emergencyRadiusMultiplier, 1.0, 3.0));
        c.entityMerging.pressureThresholdMultiplier = clamp(c.entityMerging.pressureThresholdMultiplier, 0.10, 1.0);
        c.entityMerging.criticalThresholdMultiplier = clamp(c.entityMerging.criticalThresholdMultiplier, 0.10, c.entityMerging.pressureThresholdMultiplier);
        c.entityMerging.emergencyThresholdMultiplier = clamp(c.entityMerging.emergencyThresholdMultiplier, 0.10, c.entityMerging.criticalThresholdMultiplier);
        c.entityMerging.pressureMergeBudgetMultiplier = clamp(c.entityMerging.pressureMergeBudgetMultiplier, 1.0, 10.0);
        c.entityMerging.criticalMergeBudgetMultiplier = Math.max(c.entityMerging.pressureMergeBudgetMultiplier,
                clamp(c.entityMerging.criticalMergeBudgetMultiplier, 1.0, 10.0));
        c.entityMerging.emergencyMergeBudgetMultiplier = Math.max(c.entityMerging.criticalMergeBudgetMultiplier,
                clamp(c.entityMerging.emergencyMergeBudgetMultiplier, 1.0, 10.0));
        c.entityMerging.minimumItemsPerWorld = clamp(c.entityMerging.minimumItemsPerWorld, 0, 1000000);
        c.entityMerging.minimumExperienceOrbsPerWorld = clamp(c.entityMerging.minimumExperienceOrbsPerWorld, 0, 1000000);
        c.entityMerging.maxWorkMsPerPass = clamp(c.entityMerging.maxWorkMsPerPass, 0.25, 20.0);

        c.diagnostics.summaryIntervalTicks = clamp(c.diagnostics.summaryIntervalTicks, 200, 72_000);
    }

    private static void sanitizeIntervals(OptimizeChunksConfig.AiIntervals i) {
        i.near = clamp(i.near, 1, 20);
        i.medium = clamp(i.medium, 1, 20);
        i.far = clamp(i.far, 1, 40);
        i.veryFar = clamp(i.veryFar, 1, 60);
    }

    private static void sanitizeSpawnIntervals(OptimizeChunksConfig.SpawnIntervals i) {
        i.monster = clamp(i.monster, 1, 20);
        i.creature = clamp(i.creature, 1, 20);
        i.ambient = clamp(i.ambient, 1, 40);
        i.axolotls = clamp(i.axolotls, 1, 40);
        i.undergroundWaterCreature = clamp(i.undergroundWaterCreature, 1, 40);
        i.waterCreature = clamp(i.waterCreature, 1, 40);
        i.waterAmbient = clamp(i.waterAmbient, 1, 40);
    }

    private static void sanitizeEntityCaps(OptimizeChunksConfig.EntityCaps caps) {
        caps.total = clamp(caps.total, 0, 1_000_000);
        caps.mobs = clamp(caps.mobs, 0, 1_000_000);
        caps.monsters = clamp(caps.monsters, 0, 1_000_000);
        caps.animals = clamp(caps.animals, 0, 1_000_000);
        caps.ambient = clamp(caps.ambient, 0, 1_000_000);
        caps.water = clamp(caps.water, 0, 1_000_000);
        caps.items = clamp(caps.items, 0, 1_000_000);
        caps.experienceOrbs = clamp(caps.experienceOrbs, 0, 1_000_000);
        caps.projectiles = clamp(caps.projectiles, 0, 1_000_000);
        caps.misc = clamp(caps.misc, 0, 1_000_000);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
