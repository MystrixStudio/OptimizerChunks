package com.optimizechunks.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class OptimizeChunksConfig {
    /**
     * Automatic production profile. When true, every SAFE optimizer subsystem is kept enabled
     * at startup. Explicit spawn blockers remain off so the optimizer cannot accidentally remove
     * the vanilla source mobs that Parasite Outbreak converts into parasites.
     */
    public boolean automaticSafeProfile = true;
    public boolean enabled = true;
    public Performance performance = new Performance();
    public TickOptimization tickOptimization = new TickOptimization();
    public Ai ai = new Ai();
    public Dormancy dormancy = new Dormancy();
    public Spawning spawning = new Spawning();
    public EntityLimits entityLimits = new EntityLimits();
    public EntityMerging entityMerging = new EntityMerging();
    public Compatibility compatibility = new Compatibility();
    public Diagnostics diagnostics = new Diagnostics();


    /**
     * Central server-tick work scheduler. It does not cancel vanilla chunk/block ticks. Instead it
     * removes repeated per-mob player scans and caps optional heavy AI passes when the server is
     * already under pressure. Nearby combat remains unthrottled.
     */
    public static final class TickOptimization {
        public boolean enabled = true;
        public int playerIndexBucketSize = 32;
        public int normalAiPassBudget = 512;
        public int pressureAiPassBudget = 320;
        public int criticalAiPassBudget = 192;
        public int emergencyAiPassBudget = 96;
        public boolean protectNearBand = true;
        public boolean primePlayerIndexAtTickStart = true;
    }

    public static final class Performance {
        public double pressureMspt = 46.0;
        public double criticalMspt = 55.0;
        public double emergencyMspt = 68.0;
        public double recoveryMarginMspt = 4.0;
        public int recoveryTicks = 200;
        public double ewmaAlpha = 0.12;

        public boolean softTickBudgetEnabled = true;
        public double softTickBudgetMs = 42.0;

        /**
         * Preventive pressure fuse. MSPT remains the primary signal, but very large entity/item
         * populations can push the governor into a stricter state before the next lag collapse.
         */
        public boolean entityPressureEnabled = true;
        public int pressureEntityCount = 7000;
        public int criticalEntityCount = 11000;
        public int emergencyEntityCount = 15000;
        public int pressureItemCount = 800;
        public int criticalItemCount = 1400;
        public int emergencyItemCount = 2400;
    }

    public static final class Ai {
        public boolean enabled = true;
        public int distanceCheckIntervalTicks = 10;
        public double nearDistance = 48.0;
        public double mediumDistance = 80.0;
        public double farDistance = 112.0;
        public int newMobGraceTicks = 200;
        public int maxConsecutiveBudgetSkips = 16;

        public boolean protectNamed = true;
        public boolean protectPersistent = true;
        public boolean protectTamed = true;
        public boolean protectVillagers = true;
        public boolean protectLeashed = true;
        public boolean protectVehiclesAndPassengers = true;
        public boolean protectCombat = true;

        public AiIntervals normal = new AiIntervals(1, 1, 1, 1);
        public AiIntervals pressure = new AiIntervals(1, 2, 3, 5);
        public AiIntervals critical = new AiIntervals(1, 2, 4, 7);
        public AiIntervals emergency = new AiIntervals(1, 3, 6, 10);
    }

    /**
     * Pressure-only full-entity dormancy. NORMAL keeps interval 1, so healthy-server entity ticks
     * are never suspended. Under pressure only eligible distant mobs are staggered, while combat,
     * persistent entities, bosses, and delegated namespaces such as mythicus_pa stay protected.
     */
    public static final class Dormancy {
        // Enabled by default, but NORMAL interval=1 means there is no full-tick suspension while
        // the server is healthy. It only becomes active under pressure and delegated mod mobs
        // (mythicus_pa by default) are protected from this layer.
        public boolean enabled = true;
        public int distanceCheckIntervalTicks = 20;
        public double playerRange = 64.0;
        public int newMobGraceTicks = 200;
        public int normalInterval = 1;
        public int pressureInterval = 2;
        public int criticalInterval = 4;
        public int emergencyInterval = 8;
        public boolean applyToModdedMobs = true;
        public boolean protectNamed = true;
        public boolean protectPersistent = true;
        public boolean protectTamed = true;
        public boolean protectVillagers = true;
        public boolean protectLeashed = true;
        public boolean protectVehiclesAndPassengers = true;
        public boolean protectCombat = true;
        public boolean protectBosses = true;
    }

    public static final class AiIntervals {
        public int near;
        public int medium;
        public int far;
        public int veryFar;

        public AiIntervals() { this(1, 1, 1, 1); }

        public AiIntervals(int near, int medium, int far, int veryFar) {
            this.near = near;
            this.medium = medium;
            this.far = far;
            this.veryFar = veryFar;
        }
    }

    /**
     * Natural SpawnHelper attempt cadence. Aquatic categories are intentionally much slower than
     * passive land animals because the original production profile showed hundreds of cod/squid/
     * glow-squid entities and ~24-26ms/tick inside natural spawning even after Peaceful.
     */
    public static final class Spawning {
        public boolean enabled = true;
        public boolean blockAllNaturalSpawning = false;
        public boolean blockNaturalMonsters = false;
        public boolean blockNaturalPeaceful = false;

        public SpawnIntervals normal = new SpawnIntervals(1, 1, 4, 4, 4, 3, 5);
        public SpawnIntervals pressure = new SpawnIntervals(1, 1, 8, 8, 8, 6, 10);
        public SpawnIntervals critical = new SpawnIntervals(1, 1, 20, 20, 20, 14, 24);
        public SpawnIntervals emergency = new SpawnIntervals(1, 1, 40, 40, 40, 30, 40);
    }

    public static final class SpawnIntervals {
        public int monster;
        public int creature;
        public int ambient;
        public int axolotls;
        public int undergroundWaterCreature;
        public int waterCreature;
        public int waterAmbient;

        public SpawnIntervals() { this(1, 1, 1, 1, 1, 1, 1); }

        public SpawnIntervals(int monster, int creature, int ambient, int axolotls,
                              int undergroundWaterCreature, int waterCreature, int waterAmbient) {
            this.monster = monster;
            this.creature = creature;
            this.ambient = ambient;
            this.axolotls = axolotls;
            this.undergroundWaterCreature = undergroundWaterCreature;
            this.waterCreature = waterCreature;
            this.waterAmbient = waterAmbient;
        }
    }

    /**
     * Hard spawn safety caps. Existing entities are never deleted. The governor keeps global,
     * per-chunk, per-player-radius, and namespace-specific cached counts. A value of 0 disables a
     * specific cap.
     */
    public static final class EntityLimits {
        public boolean enabled = true;
        public int snapshotIntervalTicks = 20;

        public boolean dynamic = true;
        public double normalMultiplier = 1.00;
        public double pressureMultiplier = 0.90;
        public double criticalMultiplier = 0.78;
        public double emergencyMultiplier = 0.65;
        public double animalMultiplierFloor = 1.00;

        public boolean applyToModdedMobs = true;
        public boolean animalsIgnoreGeneralMobCap = true;
        public boolean protectNamed = true;
        public boolean protectPersistent = true;
        public boolean protectTamed = true;
        public boolean protectBosses = true;

        // Generic per-player budget. Defaults are disabled; namespace budgets below do the useful
        // work without making parasite and vanilla populations compete for the same allowance.
        public double playerRadius = 128.0;
        public EntityCaps perPlayer = new EntityCaps();

        public EntityCaps chunk = new EntityCaps(
                0, 96, 52, 72, 16, 24, 0, 0, 0, 0
        );
        public EntityCaps world = new EntityCaps();

        /**
         * Namespace lanes. Vanilla is intentionally constrained more aggressively than
         * mythicus_pa, while parasite logical animals retain the animal lane.
         */
        public Map<String, NamespaceLimits> namespaceLimits = defaultNamespaceLimits();

        public List<String> exemptNamespaces = new ArrayList<>();
        public List<String> exemptEntities = new ArrayList<>();

        private static Map<String, NamespaceLimits> defaultNamespaceLimits() {
            Map<String, NamespaceLimits> result = new LinkedHashMap<>();
            result.put("minecraft", new NamespaceLimits(
                    new EntityCaps(0, 0, 24, 32, 8, 12, 0, 0, 0, 0),
                    new EntityCaps(0, 0, 30, 36, 10, 16, 0, 0, 0, 0)
            ));
            result.put("mythicus_pa", new NamespaceLimits(
                    // Parasites intentionally get a wider lane than vanilla. The per-player lane
                    // is also crowd-scaled below so a 60-100 player group is not capped as if it
                    // were a single player.
                    new EntityCaps(0, 0, 96, 96, 0, 0, 0, 0, 0, 0),
                    new EntityCaps(0, 0, 96, 96, 0, 0, 0, 0, 0, 0)
            ));
            return result;
        }
    }

    public static final class NamespaceLimits {
        public EntityCaps chunk = new EntityCaps();
        public EntityCaps perPlayer = new EntityCaps();

        public NamespaceLimits() { }

        public NamespaceLimits(EntityCaps chunk, EntityCaps perPlayer) {
            this.chunk = chunk;
            this.perPlayer = perPlayer;
        }
    }

    public static final class EntityCaps {
        public int total;
        public int mobs;
        public int monsters;
        public int animals;
        public int ambient;
        public int water;
        public int items;
        public int experienceOrbs;
        public int projectiles;
        public int misc;

        public EntityCaps() { this(0, 0, 0, 0, 0, 0, 0, 0, 0, 0); }

        public EntityCaps(int total, int mobs, int monsters, int animals, int ambient, int water,
                          int items, int experienceOrbs, int projectiles, int misc) {
            this.total = total;
            this.mobs = mobs;
            this.monsters = monsters;
            this.animals = animals;
            this.ambient = ambient;
            this.water = water;
            this.items = items;
            this.experienceOrbs = experienceOrbs;
            this.projectiles = projectiles;
            this.misc = misc;
        }
    }

    /**
     * Dense item/XP merging. Item merging never intercepts spawn and protects freshly dropped
     * items before delegating the actual transfer to vanilla ItemEntity.tryMerge.
     */
    public static final class EntityMerging {
        // 1.5.2 item path never rejects spawn and includes fresh-drop grace + work budgets.
        public boolean enabled = true;
        public int intervalTicks = 20;
        public double itemRadius = 2.5;
        public double experienceRadius = 3.0;
        public int minimumItemsPerChunk = 12;
        public int minimumExperienceOrbsPerChunk = 8;

        // 60t = 3 seconds. Player/owner-associated drops get a longer 100t = 5 second grace.
        public int itemGraceTicks = 60;
        public int ownedItemGraceTicks = 100;
        public boolean protectPickupDelay = true;
        public boolean protectCustomNamedItems = true;
        public boolean protectCustomDataItems = true;
        public boolean requireSameOwner = true;

        public int maxPairChecksPerChunk = 4096;
        public int maxEntitiesScannedPerWorld = 10000;
        public int maxItemMergesPerWorld = 512;
        public int maxExperienceMergesPerWorld = 512;

        /**
         * Adaptive cleanup. The normal profile is intentionally gentle; pressure profiles run
         * more frequently and widen the merge radius, while a strict time budget prevents the
         * cleanup itself from becoming a lag spike.
         */
        public boolean adaptive = true;
        public int pressureIntervalTicks = 15;
        public int criticalIntervalTicks = 10;
        public int emergencyIntervalTicks = 5;
        public double pressureRadiusMultiplier = 1.10;
        public double criticalRadiusMultiplier = 1.25;
        public double emergencyRadiusMultiplier = 1.40;
        public double pressureThresholdMultiplier = 0.85;
        public double criticalThresholdMultiplier = 0.70;
        public double emergencyThresholdMultiplier = 0.50;
        public double pressureMergeBudgetMultiplier = 1.25;
        public double criticalMergeBudgetMultiplier = 1.75;
        public double emergencyMergeBudgetMultiplier = 2.50;
        public int minimumItemsPerWorld = 64;
        public int minimumExperienceOrbsPerWorld = 32;
        public double maxWorkMsPerPass = 2.5;
    }

    public static final class Compatibility {
        public boolean optimizeModdedMobAi = true;

        /**
         * Parasite Outbreak replacement starts from vanilla natural-spawn source mobs. If those
         * source attempts are throttled before ENTITY_LOAD, replacement has nothing to convert.
         * Keep monster source attempts intact whenever mythicus_pa is installed.
         */
        public boolean preserveParasiteReplacementSourceSpawning = true;
        /**
         * When Parasite Outbreak is installed, its authored vanilla replacement source lanes are
         * kept alive even if an operator turns on OptimizeChunks' broad natural-spawn blockers.
         * This protects the replacement pipeline without exempting unrelated natural categories.
         */
        public boolean parasiteSourcesBypassNaturalSpawnBlockers = true;
        public boolean preserveParasiteReplacementSourceEntityCaps = true;

        /**
         * Parasite Outbreak owns its own local/global population accounting and adaptive spawn
         * recovery. When enabled, OptimizeChunks never applies a second density admission gate to
         * mythicus_pa MobEntity instances. AI/dormancy delegation is handled separately.
         */
        public boolean delegateParasitePopulationAdmission = true;
        public List<String> parasiteReplacementSourceEntities = new ArrayList<>(List.of(
                "minecraft:zombie",
                "minecraft:skeleton",
                "minecraft:creeper",
                "minecraft:spider",
                "minecraft:enderman",
                "minecraft:phantom",
                "minecraft:chicken",
                "minecraft:cow",
                "minecraft:pig",
                "minecraft:sheep",
                "minecraft:horse",
                "minecraft:villager",
                "minecraft:pillager",
                "minecraft:vindicator",
                "minecraft:evoker",
                "minecraft:ravager",
                "minecraft:vex"
        ));

        /**
         * Scale the mythicus_pa per-player density lane when many players are sharing one hotspot.
         * This avoids the old 72-mob-in-128-blocks behavior being shared by an entire 67-player
         * group. The chunk/world safety lanes remain authoritative.
         */
        public boolean crowdScaleParasitePlayerCap = true;
        public int parasiteCrowdPlayersPerStep = 4;
        public double parasiteCrowdMultiplierPerStep = 0.25;
        public double parasiteCrowdMaxMultiplier = 4.0;
        public List<String> delegateAiNamespaces = new ArrayList<>(List.of("mythicus_pa"));
        public List<String> delegateAiEntities = new ArrayList<>();

        public List<String> logicalAnimalEntities = new ArrayList<>(List.of(
                "mythicus_pa:parasite_chicken",
                "mythicus_pa:parasite_cow",
                "mythicus_pa:parasite_pig",
                "mythicus_pa:parasite_sheep",
                "mythicus_pa:parasite_horse"
        ));

        public List<String> netZeroReplacementNamespaces = new ArrayList<>(List.of("mythicus_pa"));
        public List<String> netZeroReplacementProvenanceTags = new ArrayList<>(List.of(
                "mythicus_pa:spawn_provenance=conversion_scan"
        ));

        public List<String> importantNamespaces = new ArrayList<>();
        public List<String> importantEntities = new ArrayList<>();
        public List<String> alwaysActiveNamespaces = new ArrayList<>();
        public List<String> alwaysActiveEntities = new ArrayList<>();
    }

    public static final class Diagnostics {
        public boolean logStateChanges = true;
        public boolean periodicSummary = false;
        public int summaryIntervalTicks = 1200;
    }
}
