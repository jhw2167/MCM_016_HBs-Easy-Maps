package com.holybuckets.easymap.config;

import com.holybuckets.foundation.GeneralConfig;
import com.holybuckets.foundation.HBUtil;
import com.holybuckets.foundation.event.EventRegistrar;
import com.holybuckets.easymap.LoggerProject;
import com.holybuckets.easymap.api.EasyMapsAPI;
import net.blay09.mods.balm.api.Balm;
import net.blay09.mods.balm.api.event.EventPriority;
import net.blay09.mods.balm.api.event.server.ServerStartingEvent;
import net.blay09.mods.balm.api.event.server.ServerStoppedEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.structure.Structure;

import javax.annotation.Nullable;
import java.util.*;

public class ModConfig {

    private static final String CLASS_ID = "016";
    public static final int VANILLA_MAX_SCALE = 4;

    private static ModConfig INSTANCE;

    private final Set<ResourceLocation> cartographyStructures = new HashSet<>();
    private final Map<ResourceLocation, Integer> revealableStructures = new HashMap<>();
    private final Map<ResourceLocation, Structure> structureLocationMap = new HashMap<>();
    private final Map<ResourceLocation, Structure> largeStructures = new HashMap<>();
    private final Set<ResourceLocation> largeStructureIds = new HashSet<>();
    private final Map<ResourceLocation, Integer> mobIcons = new HashMap<>();
    private final Map<ResourceLocation, Integer> biomeIcons = new HashMap<>();
    private boolean largeStructuresLoaded = false;

    private Registry<Structure> structureRegistry;
    private boolean hydrated = false;

    public static ModConfig getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new ModConfig();
        }
        return INSTANCE;
    }

    private ModConfig() {
    }

    public static void init(EventRegistrar registrar) {
        INSTANCE = ModConfig.getInstance();
        registrar.registerOnBeforeServerStarted(ModConfig::onBeforeServerStarted, EventPriority.High);
        registrar.registerOnServerStopped(ModConfig::onServerStopped, EventPriority.Low);
    }

    public static EasyMapsConfig getBalmConfig() {
        EasyMapsConfig config = Balm.getConfig().getActiveConfig(EasyMapsConfig.class);
        return (config != null) ? config : new EasyMapsConfig();
    }

    public static EasyMapsClientConfig getClientConfig() {
        EasyMapsClientConfig config = Balm.getConfig().getActiveConfig(EasyMapsClientConfig.class);
        return (config != null) ? config : new EasyMapsClientConfig();
    }

    public static boolean isDevMode() {
        return getBalmConfig().devMode;
    }

    public static int getMinBlockHeightCartographyScout() {
        return getBalmConfig().minBlockHeightCartographyScout;
    }

    public static int getMaxIconsPerMap() {
        return Math.max(0, getBalmConfig().maxIconsPerMap);
    }

    public static OverlayAlignment getOverlayAlignment() {
        OverlayAlignment alignment = getClientConfig().overlayAlignment;
        return alignment == null ? OverlayAlignment.RIGHT : alignment;
    }

    public static int getOverlayMapSize() {
        return Math.max(32, Math.min(256, getClientConfig().overlayMapSize));
    }

    public static float getOverlayTextScale() {
        return (float) Math.max(0.5, Math.min(3.0, getClientConfig().overlayTextScale));
    }

    public boolean isHydrated() {
        return hydrated;
    }

    public Set<ResourceLocation> getRevealableStructures() {
        return Collections.unmodifiableSet(revealableStructures.keySet());
    }

    public Collection<Structure> getRevealableStructureObjects() {
        return Collections.unmodifiableCollection(this.structureLocationMap.values());
    }

    public Set<ResourceLocation> getCartographyStructures() {
        return Collections.unmodifiableSet(cartographyStructures);
    }

    @Nullable
    public Integer getStructureIcon(ResourceLocation structureLoc) {
        return structureLoc == null ? null : revealableStructures.get(structureLoc);
    }

    public Map<ResourceLocation, Integer> getMobIcons() {
        return Collections.unmodifiableMap(mobIcons);
    }

    public Map<ResourceLocation, Integer> getBiomeIcons() {
        return Collections.unmodifiableMap(biomeIcons);
    }

    public boolean isCartographyStructure(ResourceLocation structureLoc) {
        return structureLoc != null && cartographyStructures.contains(structureLoc);
    }

    public boolean isRevealable(ResourceLocation structureLoc) {
        return structureLoc != null && revealableStructures.containsKey(structureLoc);
    }

    public boolean isLargeStructure(ResourceLocation structureLoc) {
        if (structureLoc == null) return false;
        if (!largeStructuresLoaded) loadLargeStructureIds(getBalmConfig().largeStructures);
        return largeStructureIds.contains(structureLoc);
    }

    public Collection<Structure> getLargeStructureObjects() {
        return Collections.unmodifiableCollection(largeStructures.values());
    }


    @Nullable
    public Registry<Structure> getStructureRegistry() {
        return structureRegistry;
    }



    private void onBeforeServerStarted() {
        hydrate(getBalmConfig());
    }

    private void hydrate(EasyMapsConfig activeConfig) {
        hydrated = false;
        revealableStructures.clear();
        cartographyStructures.clear();
        structureLocationMap.clear();
        largeStructures.clear();
        largeStructureIds.clear();
        largeStructuresLoaded = false;
        mobIcons.clear();
        biomeIcons.clear();

        MinecraftServer server = GeneralConfig.getInstance().getServer();
        if (server != null) {
            hydrateRegistryIcons(activeConfig.mobIcons, server.registryAccess().registryOrThrow(Registries.ENTITY_TYPE), mobIcons, "mobIcons");
            hydrateRegistryIcons(activeConfig.biomeIcons, server.registryAccess().registryOrThrow(Registries.BIOME), biomeIcons, "biomeIcons");
        }

        Registry<Structure> registry = resolveStructureRegistry();
        this.structureRegistry = registry;
        if (registry == null) {
            LoggerProject.logError("016002",
                "Structure registry unavailable, no structures will be revealable");
            return;
        }

        hydrateCartographyStructures(activeConfig.cartographyStructures, registry);
        hydrateStructureIcons(activeConfig.revealableStructures, registry);
        hydrateLargeStructures(activeConfig.largeStructures, registry);
        hydrated = true;

        if (isDevMode()) {
            LoggerProject.logDebug("016005", "Revealable structures: " + revealableStructures);
        }
    }

    private void hydrateCartographyStructures(@Nullable Set<String> configured, Registry<Structure> registry) {
        if (configured == null) return;
        for (String structId : configured) {
            if (structId == null || structId.isBlank()) continue;

            ResourceLocation loc;
            try {
                loc = HBUtil.LOC(structId.trim());
            } catch (Exception e) {
                LoggerProject.logWarning("016007",
                    "Invalid structure id in cartographyStructures: '" + structId + "'. " + e.getMessage());
                continue;
            }

            if (!registry.containsKey(loc)) {
                LoggerProject.logWarning("016008",
                    "Structure '" + loc + "' in cartographyStructures is not in the structure registry, skipping");
                continue;
            }
            cartographyStructures.add(loc);
        }

        if (isDevMode()) {
            LoggerProject.logDebug("016009", "Cartography structures: " + cartographyStructures);
        }
    }

    private void hydrateStructureIcons(@Nullable List<String> configured, Registry<Structure> registry)
    {
        if (configured == null) return;

        for(String entry : configured)
        {
            if (entry == null || entry.isBlank()) continue;

            ResourceLocation loc;
            Integer index;
            try {
                EasyMapsAPI.StructureIcon parsed = EasyMapsAPI.parseStructureIcon(entry);
                loc = parsed.structure();
                index = parsed.iconId();
            } catch (Exception e) {
                LoggerProject.logWarning("016010", "Invalid entry in revealableStructures: '" + entry + "'. " + e.getMessage());
                continue;
            }

            Structure structure = registry.get(loc);
            if (structure == null) {
                LoggerProject.logWarning("016004",
                    "Structure '" + loc + "' in revealableStructures is not in the structure registry, skipping");
                continue;
            }
            revealableStructures.put(loc, index);
            structureLocationMap.put(loc, structure);
        }
    }

    private void hydrateRegistryIcons(@Nullable List<String> configured, Registry<?> registry,
                                      Map<ResourceLocation, Integer> target, String configName)
    {
        if (configured == null) return;
        for (String entry : configured)
        {
            if (entry == null || entry.isBlank()) continue;

            EasyMapsAPI.StructureIcon parsed;
            try {
                parsed = EasyMapsAPI.parseStructureIcon(entry);
            } catch (Exception e) {
                LoggerProject.logWarning("016032", "Invalid entry in " + configName + ": '" + entry + "'. " + e.getMessage());
                continue;
            }

            if (!registry.containsKey(parsed.structure())) {
                LoggerProject.logWarning("016033",
                    "'" + parsed.structure() + "' in " + configName + " is not in its registry, skipping");
                continue;
            }
            target.put(parsed.structure(), parsed.iconId());
        }

        if (isDevMode()) {
            LoggerProject.logDebug("016034", configName + ": " + target);
        }
    }

    private void hydrateLargeStructures(@Nullable List<String> configured, Registry<Structure> registry)
    {
        loadLargeStructureIds(configured);
        Iterator<ResourceLocation> it = largeStructureIds.iterator();
        while (it.hasNext()) {
            ResourceLocation loc = it.next();
            Structure structure = registry.get(loc);
            if (structure == null) {
                if (isDevMode()) LoggerProject.logDebug("016011", "Structure '" + loc + "' in largeStructures is not in the structure registry, skipping");
                it.remove();
                continue;
            }
            largeStructures.put(loc, structure);
        }
    }

    private void loadLargeStructureIds(@Nullable List<String> configured)
    {
        largeStructureIds.clear();
        largeStructuresLoaded = true;
        if (configured == null) return;
        for (String structId : configured) {
            if (structId == null || structId.isBlank()) continue;
            try {
                largeStructureIds.add(HBUtil.LOC(structId.trim()));
            } catch (Exception e) {
                LoggerProject.logWarning("016012", "Invalid structure id in largeStructures: '" + structId + "'. " + e.getMessage());
            }
        }
    }

    @Nullable
    private Registry<Structure> resolveStructureRegistry() {
        MinecraftServer server = GeneralConfig.getInstance().getServer();
        if (server == null) return null;
        try {
            return server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        } catch (Exception e) {
            LoggerProject.logError("016006", "Failed to access structure registry: " + e.getMessage());
            return null;
        }
    }

    private void onServerStopped() {
        structureRegistry = null;
        cartographyStructures.clear();
        revealableStructures.clear();
        structureLocationMap.clear();
        largeStructures.clear();
        largeStructureIds.clear();
        mobIcons.clear();
        biomeIcons.clear();
        INSTANCE = null;
    }

    private static void onBeforeServerStarted(ServerStartingEvent event) {
        getInstance().onBeforeServerStarted();
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        getInstance().onServerStopped();
    }
}
