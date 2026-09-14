package com.optimizechunks.governor;

import com.optimizechunks.config.ConfigManager;
import com.optimizechunks.config.OptimizeChunksConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.Entity;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

/**
 * Cross-mod classification policy.
 *
 * <p>Some mods intentionally register gameplay groups using a vanilla spawn category that does
 * not describe their ecological role. Parasite Outbreak, for example, registers every parasite
 * mob as MONSTER while its own ecology marks chicken/cow/pig/sheep/horse variants as ANIMAL.
 * Keeping this mapping configurable prevents those important ecology entities from being starved
 * by the monster cap.</p>
 */
public final class EntityPolicy {
    private static final boolean PARASITE_OUTBREAK_LOADED =
            FabricLoader.getInstance().isModLoaded("mythicus_pa");

    private EntityPolicy() {
    }

    public static Identifier id(Entity entity) {
        return Registries.ENTITY_TYPE.getId(entity.getType());
    }

    public static boolean isLogicalAnimal(Entity entity) {
        Identifier id = id(entity);
        if (id == null) return false;
        return ConfigManager.get().compatibility.logicalAnimalEntities.contains(id.toString());
    }

    /**
     * Returns true only for a replacement spawn explicitly marked by a trusted owner mod as
     * population-neutral. The source entity is still represented in the cached density snapshot,
     * so counting this target as an additional spawn would transiently double-count a 1:1
     * conversion until the next snapshot rebuild.
     */
    public static boolean isNetZeroReplacement(Entity entity) {
        Identifier id = id(entity);
        if (id == null) return false;

        OptimizeChunksConfig.Compatibility compatibility = ConfigManager.get().compatibility;
        if (!compatibility.netZeroReplacementNamespaces.contains(id.getNamespace())
                || compatibility.netZeroReplacementProvenanceTags.isEmpty()) {
            return false;
        }

        for (String tag : compatibility.netZeroReplacementProvenanceTags) {
            if (tag != null && !tag.isBlank() && entity.getCommandTags().contains(tag)) {
                return true;
            }
        }
        return false;
    }

    public static boolean parasiteOutbreakLoaded() {
        return PARASITE_OUTBREAK_LOADED;
    }

    public static boolean isParasiteReplacementSource(Entity entity) {
        Identifier id = id(entity);
        if (id == null) return false;
        OptimizeChunksConfig.Compatibility compatibility = ConfigManager.get().compatibility;
        return compatibility.preserveParasiteReplacementSourceEntityCaps
                && PARASITE_OUTBREAK_LOADED
                && compatibility.parasiteReplacementSourceEntities.contains(id.toString());
    }

    public static boolean delegatesPopulationAdmissionToOwner(Entity entity) {
        Identifier id = id(entity);
        if (id == null) return false;
        OptimizeChunksConfig.Compatibility compatibility = ConfigManager.get().compatibility;
        return PARASITE_OUTBREAK_LOADED
                && compatibility.delegateParasitePopulationAdmission
                && "mythicus_pa".equals(id.getNamespace());
    }

    public static boolean delegatesAiToOwner(Entity entity) {
        Identifier id = id(entity);
        if (id == null) return false;
        OptimizeChunksConfig.Compatibility compatibility = ConfigManager.get().compatibility;
        return compatibility.delegateAiNamespaces.contains(id.getNamespace())
                || compatibility.delegateAiEntities.contains(id.toString());
    }

    public static boolean isImportantEntity(Entity entity) {
        Identifier id = id(entity);
        if (id == null) return false;
        OptimizeChunksConfig.Compatibility compatibility = ConfigManager.get().compatibility;
        return compatibility.importantNamespaces.contains(id.getNamespace())
                || compatibility.importantEntities.contains(id.toString());
    }
}
