package com.holybuckets.easymap.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.holybuckets.easymap.Constants;
import com.holybuckets.foundation.GeneralConfig;
import com.holybuckets.foundation.HBUtil;
import com.holybuckets.foundation.datastore.DataStore;
import com.holybuckets.foundation.event.EventRegistrar;
import com.holybuckets.foundation.event.custom.DatastoreSaveEvent;
import com.holybuckets.foundation.event.custom.ServerTickEvent;
import com.holybuckets.foundation.event.custom.TickType;
import com.holybuckets.foundation.structure.StructureAPI;
import com.holybuckets.foundation.structure.StructureInfo;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.blay09.mods.balm.api.event.server.ServerStartingEvent;
import net.blay09.mods.balm.api.event.server.ServerStoppedEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ProximityMarkerManager {

    public static final int DISCOVERY_RANGE = 32;
    public static final String ORE_CLUSTER_NAMESPACE = "hbs_ore_cluster_and_regen";
    public static final String ORE_CLUSTER_SUFFIX = "_cluster";
    private static final String DATA_KEY = "visitedMarkers";

    private static final Map<String, Map<String, LongSet>> visitedMarkers = new HashMap<>();

    private ProximityMarkerManager() {
    }

    public static void init(EventRegistrar reg) {
        reg.registerOnBeforeServerStarted(ProximityMarkerManager::onBeforeServerStarted);
        reg.registerOnServerTick(TickType.ON_20_TICKS, ProximityMarkerManager::on20Ticks);
        reg.registerOnDataSave(ProximityMarkerManager::onDataSave);
        reg.registerOnServerStopped(ProximityMarkerManager::onServerStopped);
    }

    public static boolean isOreClusterType(ResourceLocation type) {
        return type != null
            && ORE_CLUSTER_NAMESPACE.equals(type.getNamespace())
            && type.getPath().endsWith(ORE_CLUSTER_SUFFIX);
    }

    public static boolean isProximityType(ResourceLocation type) {
        return isOreClusterType(type) || MobBiomeCartographyManager.isBiomeType(type);
    }

    public static boolean isInRange(BlockPos playerPos, StructureInfo info) {
        BlockPos origin = info.getOrigin();
        if (origin == null) return false;
        if (!MobBiomeCartographyManager.isBiomeType(info.getId())) {
            return playerPos.distSqr(origin) <= DISCOVERY_RANGE * DISCOVERY_RANGE;
        }

        if (playerPos.distSqr(origin.atY(playerPos.getY())) > DISCOVERY_RANGE * DISCOVERY_RANGE) return false;
        return MobBiomeCartographyManager.isCaveBiome(info.getId())
            ? playerPos.getY() < origin.getY() + DISCOVERY_RANGE
            : playerPos.getY() > origin.getY() - DISCOVERY_RANGE;
    }

    public static void revealVisited(ServerLevel level, ServerPlayer player, ItemStack map) {
        StructureAPI api = StructureAPI.get(level);
        if (api == null) return;
        for (long packed : visited(player, level)) {
            StructureInfo info = api.structureAt(BlockPos.of(packed));
            if (info == null || !isProximityType(info.getId())) continue;
            MapRevealerManager.revealDiscoveredStructure(level, map, info);
        }
    }

    private static LongSet visited(ServerPlayer player, ServerLevel level) {
        return visitedMarkers
            .computeIfAbsent(HBUtil.PlayerUtil.getId(player), k -> new HashMap<>())
            .computeIfAbsent(level.dimension().location().toString(), k -> new LongOpenHashSet());
    }

    private static void on20Ticks(ServerTickEvent event) {
        for (ServerPlayer player : HBUtil.PlayerUtil.getAllPlayers()) {
            if (!(player.level() instanceof ServerLevel level)) continue;
            List<StructureInfo> nearby = findNearby(level, player.blockPosition());
            if (nearby.isEmpty()) continue;

            LongSet visited = visited(player, level);
            nearby.forEach(info -> visited.add(info.getOrigin().asLong()));
            revealOnCarriedMaps(level, player, nearby);
        }
    }

    private static List<StructureInfo> findNearby(ServerLevel level, BlockPos playerPos) {
        List<StructureInfo> nearby = new ArrayList<>();
        StructureAPI api = StructureAPI.get(level);
        if (api == null) return nearby;
        for (ResourceLocation type : api.getDiscoveredTypes()) {
            if (!isProximityType(type)) continue;
            for (StructureInfo info : api.structuresOfType(type)) {
                if (isInRange(playerPos, info)) nearby.add(info);
            }
        }
        return nearby;
    }

    private static void revealOnCarriedMaps(ServerLevel level, ServerPlayer player, List<StructureInfo> markers) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!MapRevealerManager.isFilledMap(stack)) continue;
            markers.forEach(info -> MapRevealerManager.revealDiscoveredStructure(level, stack, info));
        }
    }

    private static void onBeforeServerStarted(ServerStartingEvent event) {
        visitedMarkers.clear();
        load(GeneralConfig.getInstance().getDataStore());
    }

    private static void onDataSave(DatastoreSaveEvent event) {
        if (!visitedMarkers.isEmpty()) save(event.getDataStore());
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        if (!visitedMarkers.isEmpty()) save(GeneralConfig.getInstance().getDataStore());
        visitedMarkers.clear();
    }

    private static void load(DataStore ds) {
        JsonElement root = ds.getOrCreateWorldSaveData(Constants.MOD_ID).get(DATA_KEY);
        if (root == null || !root.isJsonObject()) return;
        for (Map.Entry<String, JsonElement> player : root.getAsJsonObject().entrySet()) {
            Map<String, LongSet> levels = new HashMap<>();
            for (Map.Entry<String, JsonElement> level : player.getValue().getAsJsonObject().entrySet()) {
                LongSet positions = new LongOpenHashSet();
                for (JsonElement pos : level.getValue().getAsJsonArray()) positions.add(pos.getAsLong());
                levels.put(level.getKey(), positions);
            }
            visitedMarkers.put(player.getKey(), levels);
        }
    }

    private static void save(DataStore ds) {
        JsonObject root = new JsonObject();
        visitedMarkers.forEach((playerId, levels) -> {
            JsonObject player = new JsonObject();
            levels.forEach((levelId, positions) -> {
                JsonArray array = new JsonArray();
                for (long pos : positions) array.add(pos);
                player.add(levelId, array);
            });
            root.add(playerId, player);
        });
        ds.getOrCreateWorldSaveData(Constants.MOD_ID).addProperty(DATA_KEY, root);
    }
}
