package com.optimizechunks.governor;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.config.OptimizeChunksConfig;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.boss.WitherEntity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ChunkPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cached density governor with four independent safety lanes:
 * global/world, chunk, player-radius, and namespace. Existing entities are never removed.
 */
public final class EntityLimitGovernor {
    private static final IdentityHashMap<ServerWorld, WorldSnapshot> SNAPSHOTS = new IdentityHashMap<>();
    private static long serverTicks;

    private EntityLimitGovernor() { }

    public static void onEndServerTick(MinecraftServer server) {
        OptimizeChunksConfig config = ConfigManager.get();
        boolean snapshotsNeeded = config.entityLimits.enabled
                || config.performance.entityPressureEnabled
                || config.entityMerging.enabled;
        if (!config.enabled || !snapshotsNeeded) {
            SNAPSHOTS.clear();
            return;
        }

        serverTicks++;
        if (SNAPSHOTS.isEmpty() || serverTicks % config.entityLimits.snapshotIntervalTicks == 0) {
            rebuild(server);
        }
    }

    public static String describeChunk(ServerWorld world, ChunkPos pos) {
        WorldSnapshot snapshot = SNAPSHOTS.get(world);
        Counts counts = snapshot == null ? null : snapshot.chunks.get(pos.toLong());
        if (counts == null) counts = new Counts(pos.x, pos.z);
        return formatCounts("chunk=" + pos.x + "," + pos.z, counts);
    }

    public static String describePlayer(ServerPlayerEntity player) {
        WorldSnapshot snapshot = SNAPSHOTS.get(player.getServerWorld());
        Counts counts = snapshot == null ? null : snapshot.players.get(player.getUuid());
        if (counts == null) counts = new Counts();
        return formatCounts("player=" + player.getName().getString(), counts);
    }

    public static List<String> describeHotChunks(ServerWorld world, int limit) {
        WorldSnapshot snapshot = SNAPSHOTS.get(world);
        if (snapshot == null || snapshot.chunks.isEmpty()) return List.of("sin snapshot todavía");

        List<Counts> sorted = new ArrayList<>(snapshot.chunks.values());
        sorted.sort(Comparator.comparingLong(EntityLimitGovernor::hotScore).reversed());

        List<String> result = new ArrayList<>();
        int size = Math.min(Math.max(1, limit), sorted.size());
        for (int i = 0; i < size; i++) {
            Counts c = sorted.get(i);
            result.add("#" + (i + 1) + " " + formatCounts("chunk=" + c.chunkX + "," + c.chunkZ, c)
                    + " score=" + hotScore(c));
        }
        return result;
    }

    public static String describeLimits() {
        OptimizeChunksConfig.EntityLimits limits = ConfigManager.get().entityLimits;
        OptimizeChunksConfig.EntityCaps c = limits.chunk;
        return "enabled=" + limits.enabled
                + " radius=" + Math.round(limits.playerRadius)
                + " chunk[mobs=" + c.mobs
                + ", monsters=" + c.monsters
                + ", animals=" + c.animals
                + ", ambient=" + c.ambient
                + ", water=" + c.water + "]"
                + " namespaces=" + limits.namespaceLimits.keySet();
    }

    /** Cached global counts used by the preventive pressure fuse and adaptive merger. */
    public static boolean hasSnapshot() {
        return !SNAPSHOTS.isEmpty();
    }

    public static int getTotalEntities() {
        int total = 0;
        for (WorldSnapshot snapshot : SNAPSHOTS.values()) total += snapshot.total.total;
        return total;
    }

    public static int getTotalItems() {
        int total = 0;
        for (WorldSnapshot snapshot : SNAPSHOTS.values()) total += snapshot.total.items;
        return total;
    }

    public static int getTotalExperienceOrbs() {
        int total = 0;
        for (WorldSnapshot snapshot : SNAPSHOTS.values()) total += snapshot.total.experienceOrbs;
        return total;
    }

    public static int getTotalMobs() {
        int total = 0;
        for (WorldSnapshot snapshot : SNAPSHOTS.values()) total += snapshot.total.mobs;
        return total;
    }

    public static String describePressure() {
        if (!hasSnapshot()) return "snapshot=pendiente";
        return "entities=" + getTotalEntities()
                + " mobs=" + getTotalMobs()
                + " items=" + getTotalItems()
                + " xp=" + getTotalExperienceOrbs();
    }

    private static String formatCounts(String prefix, Counts counts) {
        return prefix
                + " total=" + counts.total
                + " mobs=" + counts.mobs
                + " monsters=" + counts.monsters
                + " animals=" + counts.animals
                + " ambient=" + counts.ambient
                + " water=" + counts.water
                + " items=" + counts.items
                + " xp=" + counts.experienceOrbs
                + " projectiles=" + counts.projectiles
                + " misc=" + counts.misc;
    }

    private static long hotScore(Counts c) {
        return (long) c.monsters * 5L
                + (long) c.animals * 3L
                + (long) c.water * 4L
                + (long) c.ambient * 2L
                + (long) c.items * 2L
                + (long) c.experienceOrbs * 2L
                + c.projectiles;
    }

    private static void rebuild(MinecraftServer server) {
        SNAPSHOTS.clear();
        OptimizeChunksConfig config = ConfigManager.get();
        double radiusSq = config.entityLimits.playerRadius * config.entityLimits.playerRadius;

        for (ServerWorld world : server.getWorlds()) {
            WorldSnapshot snapshot = new WorldSnapshot();
            List<ServerPlayerEntity> players = PlayerSpatialIndex.activePlayers(world);
            List<ServerPlayerEntity> nearbyPlayers = new ArrayList<>(16);
            for (ServerPlayerEntity player : players) {
                snapshot.players.put(player.getUuid(), new Counts());
            }

            for (Entity entity : world.iterateEntities()) {
                if (entity instanceof PlayerEntity || entity.isRemoved()) continue;

                ChunkPos pos = entity.getChunkPos();
                Counts chunk = snapshot.chunks.computeIfAbsent(pos.toLong(), ignored -> new Counts(pos.x, pos.z));
                Bucket bucket = classify(entity);
                increment(chunk, entity, bucket);
                increment(snapshot.total, entity, bucket);

                PlayerSpatialIndex.collectNearbyPlayers(
                        world, entity, config.entityLimits.playerRadius, nearbyPlayers);
                for (ServerPlayerEntity player : nearbyPlayers) {
                    Counts playerCounts = snapshot.players.get(player.getUuid());
                    increment(playerCounts, entity, bucket);
                }
            }
            SNAPSHOTS.put(world, snapshot);
        }
    }

    private static boolean isExempt(Entity entity, OptimizeChunksConfig config) {
        OptimizeChunksConfig.EntityLimits limits = config.entityLimits;
        if (limits.protectBosses && (entity instanceof EnderDragonEntity || entity instanceof WitherEntity || entity instanceof WardenEntity)) {
            return true;
        }
        if (limits.protectNamed && entity.hasCustomName()) return true;
        if (entity instanceof MobEntity mob) {
            if (limits.protectPersistent && mob.isPersistent()) return true;
            if (limits.protectTamed && mob instanceof TameableEntity tameable && tameable.isTamed()) return true;
        }

        Identifier id = Registries.ENTITY_TYPE.getId(entity.getType());
        if (id == null) return false;
        if (EntityPolicy.isImportantEntity(entity)) return true;
        return limits.exemptNamespaces.contains(id.getNamespace()) || limits.exemptEntities.contains(id.toString());
    }

    private static boolean isModded(Entity entity) {
        Identifier id = Registries.ENTITY_TYPE.getId(entity.getType());
        return id != null && !"minecraft".equals(id.getNamespace());
    }

    private static Bucket classify(Entity entity) {
        if (entity instanceof MobEntity) return Bucket.MOB;
        if (entity instanceof ItemEntity) return Bucket.ITEM;
        if (entity instanceof ExperienceOrbEntity) return Bucket.EXPERIENCE_ORB;
        if (entity instanceof ProjectileEntity) return Bucket.PROJECTILE;
        return Bucket.MISC;
    }

    private static SpawnSubBucket mobSubBucket(Entity entity) {
        if (EntityPolicy.isLogicalAnimal(entity)) return SpawnSubBucket.ANIMAL;

        SpawnGroup group = entity.getType().getSpawnGroup();
        if (group == SpawnGroup.MONSTER) return SpawnSubBucket.MONSTER;
        if (group == SpawnGroup.CREATURE) return SpawnSubBucket.ANIMAL;
        if (group == SpawnGroup.AMBIENT) return SpawnSubBucket.AMBIENT;
        if (group == SpawnGroup.AXOLOTLS
                || group == SpawnGroup.UNDERGROUND_WATER_CREATURE
                || group == SpawnGroup.WATER_CREATURE
                || group == SpawnGroup.WATER_AMBIENT) {
            return SpawnSubBucket.WATER;
        }
        return SpawnSubBucket.NONE;
    }

    private static double multiplierFor(OptimizeChunksConfig config) {
        if (!config.entityLimits.dynamic) return 1.0;
        return switch (PerformanceGovernor.getState()) {
            case NORMAL -> config.entityLimits.normalMultiplier;
            case PRESSURE -> config.entityLimits.pressureMultiplier;
            case CRITICAL -> config.entityLimits.criticalMultiplier;
            case EMERGENCY -> config.entityLimits.emergencyMultiplier;
        };
    }

    private static boolean exceeds(Counts counts, OptimizeChunksConfig.EntityCaps caps, Entity entity,
                                   Bucket bucket, double multiplier, OptimizeChunksConfig config) {
        return exceedsValues(counts, caps, entity, bucket, multiplier, config);
    }

    private static boolean exceedsValues(CategoryCounts counts, OptimizeChunksConfig.EntityCaps caps, Entity entity,
                                         Bucket bucket, double multiplier, OptimizeChunksConfig config) {
        if (caps == null) return false;
        if (atLimit(counts.total, caps.total, multiplier)) return true;

        if (bucket == Bucket.ITEM) return atLimit(counts.items, caps.items, multiplier);
        if (bucket == Bucket.EXPERIENCE_ORB) return atLimit(counts.experienceOrbs, caps.experienceOrbs, multiplier);
        if (bucket == Bucket.PROJECTILE) return atLimit(counts.projectiles, caps.projectiles, multiplier);
        if (bucket == Bucket.MISC) return atLimit(counts.misc, caps.misc, multiplier);
        if (bucket != Bucket.MOB) return false;

        SpawnSubBucket sub = mobSubBucket(entity);
        double subMultiplier = sub == SpawnSubBucket.ANIMAL
                ? Math.max(multiplier, config.entityLimits.animalMultiplierFloor)
                : multiplier;

        if (!(sub == SpawnSubBucket.ANIMAL && config.entityLimits.animalsIgnoreGeneralMobCap)
                && atLimit(counts.mobs, caps.mobs, multiplier)) {
            return true;
        }

        return switch (sub) {
            case MONSTER -> atLimit(counts.monsters, caps.monsters, subMultiplier);
            case ANIMAL -> atLimit(counts.animals, caps.animals, subMultiplier);
            case AMBIENT -> atLimit(counts.ambient, caps.ambient, subMultiplier);
            case WATER -> atLimit(counts.water, caps.water, subMultiplier);
            case NONE -> false;
        };
    }

    private static boolean exceedsNamespace(Counts counts, Entity entity, Bucket bucket, double multiplier,
                                            OptimizeChunksConfig config, boolean playerLane) {
        Identifier id = EntityPolicy.id(entity);
        if (id == null) return false;
        // A vanilla source that Parasite Outbreak intends to replace must first be admitted into
        // the world so ENTITY_LOAD can convert it. Keep the generic chunk/world safety caps, but
        // do not let the tighter minecraft namespace lane starve the replacement pipeline.
        if (EntityPolicy.isParasiteReplacementSource(entity)) return false;
        OptimizeChunksConfig.NamespaceLimits nsLimits = config.entityLimits.namespaceLimits.get(id.getNamespace());
        if (nsLimits == null) return false;

        CategoryCounts nsCounts = counts.byNamespace.get(id.getNamespace());
        if (nsCounts == null) nsCounts = CategoryCounts.EMPTY;
        OptimizeChunksConfig.EntityCaps caps = playerLane ? nsLimits.perPlayer : nsLimits.chunk;
        return exceedsValues(nsCounts, caps, entity, bucket, multiplier, config);
    }

    private static double namespacePlayerCrowdMultiplier(
            Entity entity, int nearbyPlayers, OptimizeChunksConfig config) {
        Identifier id = EntityPolicy.id(entity);
        if (id == null
                || !"mythicus_pa".equals(id.getNamespace())
                || !config.compatibility.crowdScaleParasitePlayerCap
                || nearbyPlayers <= 1) {
            return 1.0;
        }
        int stepSize = Math.max(1, config.compatibility.parasiteCrowdPlayersPerStep);
        int steps = Math.max(0, (nearbyPlayers - 1) / stepSize);
        double scaled = 1.0 + steps * config.compatibility.parasiteCrowdMultiplierPerStep;
        return Math.max(1.0, Math.min(config.compatibility.parasiteCrowdMaxMultiplier, scaled));
    }

    private static boolean atLimit(int count, int baseLimit, double multiplier) {
        if (baseLimit <= 0) return false;
        int effective = Math.max(1, (int) Math.floor(baseLimit * multiplier));
        return count >= effective;
    }

    private static void increment(Counts counts, Entity entity, Bucket bucket) {
        incrementValues(counts, entity, bucket);
        Identifier id = EntityPolicy.id(entity);
        if (id != null) {
            CategoryCounts ns = counts.byNamespace.computeIfAbsent(id.getNamespace(), ignored -> new CategoryCounts());
            incrementValues(ns, entity, bucket);
        }
    }

    private static void incrementValues(CategoryCounts counts, Entity entity, Bucket bucket) {
        counts.total++;
        switch (bucket) {
            case MOB -> {
                counts.mobs++;
                switch (mobSubBucket(entity)) {
                    case MONSTER -> counts.monsters++;
                    case ANIMAL -> counts.animals++;
                    case AMBIENT -> counts.ambient++;
                    case WATER -> counts.water++;
                    case NONE -> { }
                }
            }
            case ITEM -> counts.items++;
            case EXPERIENCE_ORB -> counts.experienceOrbs++;
            case PROJECTILE -> counts.projectiles++;
            case MISC -> counts.misc++;
        }
    }

    public static boolean shouldAllowSpawnWithSubtype(ServerWorld world, Entity entity) {
        OptimizeChunksConfig config = ConfigManager.get();
        if (!config.enabled || !config.entityLimits.enabled) return true;
        if (entity instanceof PlayerEntity) return true;

        // Never reject item/XP creation. Blocking ItemEntity.spawn is indistinguishable from Q
        // eating a player's item. Drops are controlled after creation by the safe merger instead.
        if (entity instanceof ItemEntity || entity instanceof ExperienceOrbEntity) return true;

        // Vanilla source entities must reach ENTITY_LOAD so Parasite Outbreak can perform its
        // 1:1 conversion. Do not let any OptimizeChunks density lane reject them first.
        if (EntityPolicy.isParasiteReplacementSource(entity)) return true;

        // Parasite Outbreak owns the population budget for its own mobs. Applying a second cap here
        // causes crowd-starvation even when the owner mod has explicit recovery capacity.
        if (entity instanceof MobEntity && EntityPolicy.delegatesPopulationAdmissionToOwner(entity)) {
            return true;
        }

        // A trusted 1:1 replacement is population-neutral until the next one-second snapshot.
        if (EntityPolicy.isNetZeroReplacement(entity)) return true;
        if (isExempt(entity, config)) return true;
        if (entity instanceof MobEntity && !config.entityLimits.applyToModdedMobs && isModded(entity)) return true;

        Bucket bucket = classify(entity);
        WorldSnapshot snapshot = SNAPSHOTS.computeIfAbsent(world, ignored -> new WorldSnapshot());
        ChunkPos pos = entity.getChunkPos();
        Counts chunk = snapshot.chunks.computeIfAbsent(pos.toLong(), ignored -> new Counts(pos.x, pos.z));
        double multiplier = multiplierFor(config);

        if (exceeds(chunk, config.entityLimits.chunk, entity, bucket, multiplier, config)
                || exceeds(snapshot.total, config.entityLimits.world, entity, bucket, multiplier, config)
                || exceedsNamespace(chunk, entity, bucket, multiplier, config, false)) {
            OptimizationStats.entitySpawnBlocked("chunk/world");
            return false;
        }

        List<Counts> nearbyPlayerCounts = new ArrayList<>();
        List<ServerPlayerEntity> nearbyPlayers = new ArrayList<>(8);
        PlayerSpatialIndex.collectNearbyPlayers(
                world, entity, config.entityLimits.playerRadius, nearbyPlayers);
        double crowdMultiplier = namespacePlayerCrowdMultiplier(entity, nearbyPlayers.size(), config);
        for (ServerPlayerEntity player : nearbyPlayers) {
            Counts playerCounts = snapshot.players.computeIfAbsent(player.getUuid(), ignored -> new Counts());
            if (exceeds(playerCounts, config.entityLimits.perPlayer, entity, bucket, multiplier, config)
                    || exceedsNamespace(
                            playerCounts, entity, bucket, multiplier * crowdMultiplier, config, true)) {
                OptimizationStats.entitySpawnBlocked("player");
                return false;
            }
            nearbyPlayerCounts.add(playerCounts);
        }

        increment(chunk, entity, bucket);
        increment(snapshot.total, entity, bucket);
        for (Counts playerCounts : nearbyPlayerCounts) increment(playerCounts, entity, bucket);
        return true;
    }

    private static double squaredDistance(Entity a, Entity b) {
        double dx = a.getX() - b.getX();
        double dy = a.getY() - b.getY();
        double dz = a.getZ() - b.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    public enum Bucket { MOB, ITEM, EXPERIENCE_ORB, PROJECTILE, MISC }
    private enum SpawnSubBucket { MONSTER, ANIMAL, AMBIENT, WATER, NONE }

    private static final class WorldSnapshot {
        final Map<Long, Counts> chunks = new HashMap<>();
        final Map<UUID, Counts> players = new HashMap<>();
        final Counts total = new Counts();
    }

    private static class CategoryCounts {
        static final CategoryCounts EMPTY = new CategoryCounts();
        int total;
        int mobs;
        int monsters;
        int animals;
        int ambient;
        int water;
        int items;
        int experienceOrbs;
        int projectiles;
        int misc;
    }

    private static final class Counts extends CategoryCounts {
        final Map<String, CategoryCounts> byNamespace = new HashMap<>();
        final int chunkX;
        final int chunkZ;

        Counts() { this(0, 0); }
        Counts(int chunkX, int chunkZ) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
        }
    }
}
