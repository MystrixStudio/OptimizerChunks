package com.optimizechunks.governor;

import com.optimizechunks.config.ConfigManager;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-world player spatial snapshot. Rebuilt once per server tick, then shared by all mob AI,
 * dormancy and density checks. This replaces O(mobs * players) repeated scans with bounded bucket
 * lookups. Server-thread only by design.
 */
public final class PlayerSpatialIndex {
    private static final IdentityHashMap<ServerWorld, Snapshot> SNAPSHOTS = new IdentityHashMap<>();

    private PlayerSpatialIndex() { }

    public static void beginWorldTick(ServerWorld world) {
        if (!ConfigManager.get().enabled
                || !ConfigManager.get().tickOptimization.enabled
                || !ConfigManager.get().tickOptimization.primePlayerIndexAtTickStart) {
            return;
        }
        refresh(world);
    }

    public static int distanceBand(ServerWorld world, Entity entity, double near, double medium, double far) {
        Snapshot snapshot = snapshot(world);
        double nearSq = near * near;
        double mediumSq = medium * medium;
        double farSq = far * far;
        double best = Double.POSITIVE_INFINITY;

        int bucketSize = snapshot.bucketSize;
        int radiusBuckets = Math.max(1, (int) Math.ceil(far / bucketSize));
        int centerX = Math.floorDiv(entity.getBlockX(), bucketSize);
        int centerZ = Math.floorDiv(entity.getBlockZ(), bucketSize);
        double x = entity.getX();
        double y = entity.getY();
        double z = entity.getZ();

        for (int bx = centerX - radiusBuckets; bx <= centerX + radiusBuckets; bx++) {
            for (int bz = centerZ - radiusBuckets; bz <= centerZ + radiusBuckets; bz++) {
                List<ServerPlayerEntity> players = snapshot.buckets.get(pack(bx, bz));
                if (players == null) continue;
                for (ServerPlayerEntity player : players) {
                    double dx = player.getX() - x;
                    double dy = player.getY() - y;
                    double dz = player.getZ() - z;
                    double distanceSq = dx * dx + dy * dy + dz * dz;
                    if (distanceSq <= nearSq) return AiGovernor.BAND_NEAR;
                    if (distanceSq < best) best = distanceSq;
                }
            }
        }

        if (best <= mediumSq) return AiGovernor.BAND_MEDIUM;
        if (best <= farSq) return AiGovernor.BAND_FAR;
        return AiGovernor.BAND_VERY_FAR;
    }

    public static boolean hasNearbyPlayer(ServerWorld world, Entity entity, double range) {
        Snapshot snapshot = snapshot(world);
        double rangeSq = range * range;
        int bucketSize = snapshot.bucketSize;
        int radiusBuckets = Math.max(1, (int) Math.ceil(range / bucketSize));
        int centerX = Math.floorDiv(entity.getBlockX(), bucketSize);
        int centerZ = Math.floorDiv(entity.getBlockZ(), bucketSize);
        double x = entity.getX();
        double y = entity.getY();
        double z = entity.getZ();

        for (int bx = centerX - radiusBuckets; bx <= centerX + radiusBuckets; bx++) {
            for (int bz = centerZ - radiusBuckets; bz <= centerZ + radiusBuckets; bz++) {
                List<ServerPlayerEntity> players = snapshot.buckets.get(pack(bx, bz));
                if (players == null) continue;
                for (ServerPlayerEntity player : players) {
                    double dx = player.getX() - x;
                    double dy = player.getY() - y;
                    double dz = player.getZ() - z;
                    if (dx * dx + dy * dy + dz * dz <= rangeSq) return true;
                }
            }
        }
        return false;
    }

    /** Fills a caller-owned list to avoid allocating one list for every entity during snapshots. */
    public static void collectNearbyPlayers(ServerWorld world, Entity entity, double range, List<ServerPlayerEntity> output) {
        output.clear();
        Snapshot snapshot = snapshot(world);
        double rangeSq = range * range;
        int bucketSize = snapshot.bucketSize;
        int radiusBuckets = Math.max(1, (int) Math.ceil(range / bucketSize));
        int centerX = Math.floorDiv(entity.getBlockX(), bucketSize);
        int centerZ = Math.floorDiv(entity.getBlockZ(), bucketSize);
        double x = entity.getX();
        double y = entity.getY();
        double z = entity.getZ();

        for (int bx = centerX - radiusBuckets; bx <= centerX + radiusBuckets; bx++) {
            for (int bz = centerZ - radiusBuckets; bz <= centerZ + radiusBuckets; bz++) {
                List<ServerPlayerEntity> players = snapshot.buckets.get(pack(bx, bz));
                if (players == null) continue;
                for (ServerPlayerEntity player : players) {
                    double dx = player.getX() - x;
                    double dy = player.getY() - y;
                    double dz = player.getZ() - z;
                    if (dx * dx + dy * dy + dz * dz <= rangeSq) output.add(player);
                }
            }
        }
    }

    public static List<ServerPlayerEntity> activePlayers(ServerWorld world) {
        return snapshot(world).players;
    }

    public static int playerCount(ServerWorld world) {
        return snapshot(world).players.size();
    }

    public static int bucketCount(ServerWorld world) {
        return snapshot(world).buckets.size();
    }

    public static void clear() {
        SNAPSHOTS.clear();
    }

    private static Snapshot snapshot(ServerWorld world) {
        Snapshot snapshot = SNAPSHOTS.get(world);
        int bucketSize = ConfigManager.get().tickOptimization.playerIndexBucketSize;
        long tick = world.getServer().getTicks();
        if (snapshot == null || snapshot.tick != tick || snapshot.bucketSize != bucketSize) {
            snapshot = refresh(world);
        }
        return snapshot;
    }

    private static Snapshot refresh(ServerWorld world) {
        long tick = world.getServer().getTicks();
        int bucketSize = ConfigManager.get().tickOptimization.playerIndexBucketSize;
        List<ServerPlayerEntity> players = new ArrayList<>(world.getPlayers().size());
        Map<Long, List<ServerPlayerEntity>> buckets = new HashMap<>();
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (player.isSpectator() || !player.isAlive()) continue;
            players.add(player);
            int bx = Math.floorDiv(player.getBlockX(), bucketSize);
            int bz = Math.floorDiv(player.getBlockZ(), bucketSize);
            buckets.computeIfAbsent(pack(bx, bz), ignored -> new ArrayList<>(4)).add(player);
        }
        Snapshot snapshot = new Snapshot(tick, bucketSize, players, buckets);
        SNAPSHOTS.put(world, snapshot);
        return snapshot;
    }

    private static long pack(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private record Snapshot(long tick, int bucketSize, List<ServerPlayerEntity> players,
                            Map<Long, List<ServerPlayerEntity>> buckets) { }
}
