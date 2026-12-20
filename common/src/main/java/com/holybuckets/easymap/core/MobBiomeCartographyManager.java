package com.holybuckets.easymap.core;

import com.holybuckets.easymap.Constants;
import com.holybuckets.easymap.LoggerProject;
import com.holybuckets.easymap.config.ModConfig;
import com.holybuckets.foundation.GeneralConfig;
import com.holybuckets.foundation.biome.BiomeInfo;
import com.holybuckets.foundation.biome.BiomeManager;
import com.holybuckets.foundation.event.EventRegistrar;
import com.holybuckets.foundation.event.custom.ServerTickEvent;
import com.holybuckets.foundation.event.custom.TickType;
import com.holybuckets.foundation.player.ManagedPlayer;
import com.holybuckets.foundation.structure.StructureAPI;
import com.holybuckets.foundation.structure.StructureInfo;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.blay09.mods.balm.api.event.EventPriority;
import net.blay09.mods.balm.api.event.server.ServerStartingEvent;
import net.blay09.mods.balm.api.event.server.ServerStoppedEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class MobBiomeCartographyManager {

    public static final int MOB_CHUNK_RADIUS = 8;
    public static final int BIOME_CHUNK_RADIUS = 16;
    public static final String MOB_SUFFIX = "_chunk";

    private static final Map<ResourceLocation, ResourceLocation> mobTypes = new HashMap<>();
    private static final Map<ResourceLocation, ResourceLocation> biomeTypes = new HashMap<>();
    private static final Map<ResourceLocation, Integer> pseudoIcons = new HashMap<>();
    private static final Map<ResourceKey<Level>, LongSet> processedBiomeSamples = new HashMap<>();
    private static final Map<ResourceKey<Level>, Map<ResourceLocation, LongSet>> processedMobChunks = new HashMap<>();

    private MobBiomeCartographyManager() {
    }

    public static void init(EventRegistrar reg) {
        reg.registerOnBeforeServerStarted(MobBiomeCartographyManager::onServerStarting, EventPriority.Low);
        reg.registerOnServerTick(TickType.ON_20_TICKS, MobBiomeCartographyManager::on20Ticks);
        reg.registerOnServerTick(TickType.ON_6000_TICKS, MobBiomeCartographyManager::on6000Ticks);
        reg.registerOnServerStopped(MobBiomeCartographyManager::onServerStopped);
    }

    public static boolean isPseudoType(ResourceLocation loc) {
        return loc != null && pseudoIcons.containsKey(loc);
    }

    @Nullable
    public static Integer getIcon(ResourceLocation loc) {
        return loc == null ? null : pseudoIcons.get(loc);
    }

    public static Set<ResourceLocation> getPseudoTypes() {
        return Collections.unmodifiableSet(pseudoIcons.keySet());
    }

    public static ResourceLocation toMobPseudoId(ResourceLocation mob) {
        return toPseudoId(mob, MOB_SUFFIX);
    }

    public static ResourceLocation toBiomePseudoId(ResourceLocation biome) {
        return toPseudoId(biome, "");
    }

    private static ResourceLocation toPseudoId(ResourceLocation source, String suffix) {
        String path = source.getPath().replace('/', '_');
        if (!"minecraft".equals(source.getNamespace())) path = source.getNamespace() + "_" + path;
        return new ResourceLocation(Constants.MOD_ID, path + suffix);
    }

    private static void onServerStarting(ServerStartingEvent event) {
        clear();
        ModConfig config = ModConfig.getInstance();
        config.getMobIcons().forEach((mob, icon) -> registerType(mobTypes, mob, toMobPseudoId(mob), icon));
        config.getBiomeIcons().forEach((biome, icon) -> registerType(biomeTypes, biome, toBiomePseudoId(biome), icon));
        if (ModConfig.isDevMode()) {
            LoggerProject.logDebug("016035", "Mob and biome map types: " + pseudoIcons);
        }
    }

    private static void registerType(Map<ResourceLocation, ResourceLocation> types, ResourceLocation source,
                                     ResourceLocation pseudoId, @Nullable Integer icon) {
        types.put(source, pseudoId);
        pseudoIcons.put(pseudoId, icon);
    }

    private static void on20Ticks(ServerTickEvent event) {
        if (mobTypes.isEmpty()) return;
        for (ManagedPlayer managed : ManagedPlayer.PLAYERS.values()) {
            ServerPlayer player = managed.getServerPlayer();
            if (player == null || !(player.level() instanceof ServerLevel level)) continue;
            for (Entity entity : managed.getNearbyLivingEntities()) {
                scanMob(level, entity);
            }
        }
    }

    private static void on6000Ticks(ServerTickEvent event) {
        if (biomeTypes.isEmpty()) return;
        MinecraftServer server = GeneralConfig.getInstance().getServer();
        if (server == null) return;
        for (ServerLevel level : server.getAllLevels()) {
            scanBiomes(level);
        }
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        clear();
    }

    private static void scanMob(ServerLevel level, Entity entity) {
        if (entity == null || entity.isRemoved() || entity.level() != level) return;
        ResourceLocation pseudoId = mobTypes.get(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
        if (pseudoId == null) return;

        ChunkPos chunk = entity.chunkPosition();
        LongSet processed = processedMobChunks
            .computeIfAbsent(level.dimension(), k -> new HashMap<>())
            .computeIfAbsent(pseudoId, k -> new LongOpenHashSet());
        if (!processed.add(chunk.toLong())) return;

        tryAddPseudoStructure(level, pseudoId, chunk.getMiddleBlockPosition(entity.getBlockY()), MOB_CHUNK_RADIUS);
    }

    private static void scanBiomes(ServerLevel level) {
        BiomeManager biomes = BiomeManager.get(level);
        if (biomes == null) return;

        LongSet processed = processedBiomeSamples.computeIfAbsent(level.dimension(), k -> new LongOpenHashSet());
        for (Map.Entry<ResourceLocation, ResourceLocation> entry : biomeTypes.entrySet()) {
            for (BiomeInfo info : biomes.getBiomesByType(entry.getKey())) {
                BlockPos sample = info.getSamplePos();
                if (sample == null || !processed.add(sample.asLong())) continue;
                BlockPos pos = new ChunkPos(sample).getMiddleBlockPosition(sample.getY());
                tryAddPseudoStructure(level, entry.getValue(), pos, BIOME_CHUNK_RADIUS);
            }
        }
    }

    private static boolean tryAddPseudoStructure(ServerLevel level, ResourceLocation pseudoId, BlockPos pos, int chunkRadius) {
        StructureAPI api = StructureAPI.get(level);
        if (api == null) return false;

        ChunkPos chunk = new ChunkPos(pos);
        for (StructureInfo existing : api.structuresOfType(pseudoId)) {
            if (existing.getOrigin() == null) continue;
            ChunkPos other = new ChunkPos(existing.getOrigin());
            if (Math.abs(other.x - chunk.x) <= chunkRadius && Math.abs(other.z - chunk.z) <= chunkRadius) return false;
        }

        api.addPseudoStructure(pseudoId, pos);
        if (ModConfig.isDevMode()) {
            LoggerProject.logDebug("016036", "Added " + pseudoId + " at " + pos + " in " + level.dimension().location());
        }
        return true;
    }

    private static void clear() {
        mobTypes.clear();
        biomeTypes.clear();
        pseudoIcons.clear();
        processedBiomeSamples.clear();
        processedMobChunks.clear();
    }
}
