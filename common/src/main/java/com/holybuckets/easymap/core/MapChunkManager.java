package com.holybuckets.easymap.core;

import com.google.common.collect.Iterables;
import com.google.common.collect.LinkedHashMultiset;
import com.google.common.collect.Multiset;
import com.google.common.collect.Multisets;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.holybuckets.easymap.mixin.HoldingPlayerAccessor;
import com.holybuckets.foundation.GeneralConfig;
import com.holybuckets.foundation.HBUtil;
import com.holybuckets.foundation.core.ChunkExplorerManager;
import com.holybuckets.foundation.datastore.DataStore;
import com.holybuckets.foundation.event.EventRegistrar;
import com.holybuckets.foundation.event.custom.DatastoreSaveEvent;
import com.holybuckets.foundation.event.custom.PlayerHasItemEvent;
import com.holybuckets.foundation.event.custom.ServerTickEvent;
import com.holybuckets.foundation.event.custom.TickType;
import com.holybuckets.foundation.model.ManagedChunkUtility;
import com.holybuckets.easymap.Constants;
import com.holybuckets.easymap.LoggerProject;
import com.holybuckets.easymap.config.ModConfig;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.blay09.mods.balm.api.Balm;
import net.blay09.mods.balm.api.event.ChunkLoadingEvent;
import net.blay09.mods.balm.api.event.EventPriority;
import net.blay09.mods.balm.api.event.LevelLoadingEvent;
import net.blay09.mods.balm.api.event.server.ServerStoppedEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapIndex;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class MapChunkManager {

    public static final byte MAP_SCALE = 4;
    public static final int BLOCKS_PER_PIXEL = 16;
    public static final int REGION_SPAN = BLOCKS_PER_PIXEL * 128;
    public static final String TICKET_ID = "hbs_easymap_region";
    private static final String DATA_KEY = "regionMaps";
    private static final int SUBMIT_BLOCK = 8;

    private static final Map<ServerLevel, LongSet> INITIALIZED_CHUNKS = new HashMap<>();
    private static final Map<Level, Map<ChunkPos, Integer>> REGIONS = new HashMap<>();
    private static final Map<String, Set<ChunkPos>> scoutedChunks = new HashMap<>();
    private static final Map<ServerLevel, Set<ChunkPos>> SUBMITTED_PRIORITY_CHUNKS = new HashMap<>();
    private static final Map<ServerLevel, Set<Integer>> RECENTLY_FILLED_MAPS = new ConcurrentHashMap<>();

    //** CONSTRUCTOR **/
    private MapChunkManager() {
    }

    //** UTILITY **/

    /** Minecraft vanilla algorithm **/
    public static int regionCenter(double block) {
        int span = 128 * (1 << MAP_SCALE);
        return Mth.floor((block + 64.0D) / (double) span) * span + span / 2 - 64;
    }

    public static BlockPos nearestRegionCenter(int blockX, int blockZ) {
        return new BlockPos(regionCenter(blockX), 0, regionCenter(blockZ));
    }

    public static boolean isRegionMap(@Nullable MapItemSavedData data, BlockPos center, ResourceKey<Level> dimension) {
        return data != null
            && data.scale == MAP_SCALE
            && data.centerX == center.getX()
            && data.centerZ == center.getZ()
            && data.dimension == dimension;
    }

    public static ChunkPos mapCenterChunk(MapItemSavedData data) {
        return new ChunkPos(new BlockPos(data.centerX, 0, data.centerZ));
    }

    public static void addScoutedChunk(ServerPlayer player, MapItemSavedData data) {
        if (player == null || data == null) return;
        String pId = HBUtil.PlayerUtil.getId(player);
        ChunkPos center = mapCenterChunk(data);
        scoutedChunks.computeIfAbsent(pId, p -> new HashSet<>()).add(center);
    }

    public static boolean isScouted(ServerPlayer player, ChunkPos center) {
        Set<ChunkPos> centers = scoutedChunks.get(HBUtil.PlayerUtil.getId(player));
        return centers != null && centers.contains(center);
    }

    private static Map<ChunkPos, Integer> regions(ServerLevel level) {
        return REGIONS.computeIfAbsent(level, k -> new HashMap<>());
    }

    @Nullable
    public static Integer getRegionMapId(ServerLevel level, int blockX, int blockZ) {
        if (level == null) return null;
        BlockPos center = nearestRegionCenter(blockX, blockZ);
        ChunkPos key = new ChunkPos(center);
        Integer mapId = regions(level).get(key);
        if (mapId != null) {
            if (isRegionMap(MapItem.getSavedData(mapId, level), center, level.dimension()))
                return mapId;
        }

        MapItemSavedData data = MapItemSavedData.createFresh(blockX, blockZ, MAP_SCALE, true, true, level.dimension());
        if (!isRegionMap(data, center, level.dimension())) {
            return null;
        }

        int newId = level.getFreeMapId();
        level.setMapData(MapItem.makeKey(newId), data);
        data.setDirty();
        regions(level).put(new ChunkPos(center), newId);

        LoggerProject.logDebug("016022", "Created region map " + newId + " at key " + key);
        return newId;
    }


    public static int vanillaMapCenter(double block, byte scale) {
        int span = 128 * (1 << scale);
        return Mth.floor((block + 64.0D) / (double) span) * span + span / 2 - 64;
    }

    public static int ensureRegionMaps(ServerLevel level, int minX, int minZ, int maxX, int maxZ) {
        if (level == null) return 0;
        int ensured = 0;
        int firstX = regionCenter(minX);
        int firstZ = regionCenter(minZ);
        int lastX = regionCenter(maxX);
        int lastZ = regionCenter(maxZ);
        for (int x = firstX; x <= lastX; x += REGION_SPAN) {
            for (int z = firstZ; z <= lastZ; z += REGION_SPAN) {
                if (getRegionMapId(level, x, z) != null) ensured++;
            }
        }
        return ensured;
    }

    @Nullable
    public static MapItemSavedData findRegionMap(ServerLevel level, int blockX, int blockZ) {
        if (level == null) return null;
        BlockPos center = nearestRegionCenter(blockX, blockZ);
        Integer mapId = regions(level).get(new ChunkPos(center));
        if (mapId == null) return null;
        MapItemSavedData data = MapItem.getSavedData(mapId, level);
        return isRegionMap(data, center, level.dimension()) ? data : null;
    }

    public static int hydrateFromRegionMaps(ServerLevel level, MapItemSavedData target) {
        if (level == null || target == null || target.locked) return 0;
        if (target.dimension != level.dimension()) return 0;

        int targetBlocksPerPixel = 1 << target.scale;
        int minX = target.centerX - 64 * targetBlocksPerPixel;
        int minZ = target.centerZ - 64 * targetBlocksPerPixel;
        Map<ChunkPos, MapItemSavedData> sources = new HashMap<>();
        int copied = 0;

        for (int pz = 0; pz < 128; pz++) {
            for (int px = 0; px < 128; px++) {
                if (target.colors[px + pz * 128] != 0) continue;

                int blockX = minX + px * targetBlocksPerPixel + targetBlocksPerPixel / 2;
                int blockZ = minZ + pz * targetBlocksPerPixel + targetBlocksPerPixel / 2;
                ChunkPos key = new ChunkPos(nearestRegionCenter(blockX, blockZ));
                MapItemSavedData source;
                if (sources.containsKey(key)) {
                    source = sources.get(key);
                } else {
                    source = findRegionMap(level, blockX, blockZ);
                    sources.put(key, source);
                }
                if (source == null || source == target) continue;

                int sx = Math.floorDiv(blockX - (source.centerX - 64 * BLOCKS_PER_PIXEL), BLOCKS_PER_PIXEL);
                int sz = Math.floorDiv(blockZ - (source.centerZ - 64 * BLOCKS_PER_PIXEL), BLOCKS_PER_PIXEL);
                if (sx < 0 || sx > 127 || sz < 0 || sz > 127) continue;

                byte color = source.colors[sx + sz * 128];
                if (color == 0) continue;
                target.setColor(px, pz, color);
                copied++;
            }
        }
        return copied;
    }

    @Nullable
    public static MapItemSavedData getRegionMap(ServerLevel level, int blockX, int blockZ) {
        Integer mapId = getRegionMapId(level, blockX, blockZ);
        return mapId == null ? null : MapItem.getSavedData(mapId, level);
    }


    //** EVENTS **/
    public static void init(EventRegistrar reg) {
        Balm.getEvents().onEvent(LevelLoadingEvent.Load.class, MapChunkManager::onLevelLoad, EventPriority.Lowest);
        //reg.registerOnLevelLoad(MapChunkManager::onLevelLoad, EventPriority.Lowest);
        reg.registerOnChunkLoad(MapChunkManager::handleChunkLoad);
        reg.registerOnServerTick(TickType.ON_120_TICKS, MapChunkManager::on120Ticks);
        reg.registerOnServerTick(TickType.ON_6000_TICKS, MapChunkManager::on6000TicksEnsurePriorityChunksLoaded);
        reg.registerOnServerStopped(MapChunkManager::onServerStopped);

        reg.registerOnPlayerMatchesItem(MapChunkManager::playerHasMap, MapChunkManager::onPlayerHasItem);
    }

    private static boolean playerHasMap(ItemStack item) {
        return item!=null && item.getItem() instanceof MapItem;
    }


    private static void handleChunkLoad(ChunkLoadingEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ChunkAccess chunk = event.getChunk();
        if (!(chunk instanceof LevelChunk)) return;
        LongSet initialized = INITIALIZED_CHUNKS.get(level);
        if (initialized == null) return;
        long chunkKey = HBUtil.ChunkUtil.getChunkPos1DMap(chunk.getPos());
        if (initialized.contains(chunkKey)) return;

        int blockX = chunk.getPos().getMinBlockX();
        int blockZ = chunk.getPos().getMinBlockZ();

        Integer mapId = getRegionMapId(level, blockX, blockZ);
        MapItemSavedData data = (mapId == null) ? null : MapItem.getSavedData(mapId, level);
        if (data == null) return;

        int px = Math.floorDiv(blockX, BLOCKS_PER_PIXEL) - (Math.floorDiv(data.centerX, BLOCKS_PER_PIXEL) - 64);
        int pz = Math.floorDiv(blockZ, BLOCKS_PER_PIXEL) - (Math.floorDiv(data.centerZ, BLOCKS_PER_PIXEL) - 64);
        if (px < 0 || px > 127 || pz < 0 || pz > 127) {
            initialized.add(chunkKey);
            return;
        }

        int pixel = px + pz * 128;
        if (data.colors[pixel] == 0) {
            capturePixel(level, chunk, data, px, pz, blockX, blockZ);
            if (data.colors[pixel] != 0) markMapFilled(level, mapId);
        }
        if (data.colors[pixel] != 0) initialized.add(chunkKey);
    }

    //playerhasMap, checkMap, updateMap, markDirty, updateColors
    private static final Map<Player, ItemStack> PLAYERS_HAVE_MAP = new HashMap<>();
    public static void onPlayerHasItem(PlayerHasItemEvent event) {
        PLAYERS_HAVE_MAP.put(event.getPlayer(), event.getItemStack());
    }

    private static void on120Ticks(ServerTickEvent event) {
        for (ServerPlayer player : HBUtil.PlayerUtil.getAllPlayers()) {
            if (player == null || !(player.level() instanceof ServerLevel level)) continue;
            preloadNearestRegionCenter(level, player);
        }

        //for all players with maps, check if they have scouted the region, if so, update the map
        for (Player player : PLAYERS_HAVE_MAP.keySet()) {
            if (player instanceof ServerPlayer p)
                refreshHeldMaps(p, PLAYERS_HAVE_MAP.get(player));
        }

        revealStructuresOnFilledMaps();
    }

    private static void markMapFilled(ServerLevel level, int mapId) {
        RECENTLY_FILLED_MAPS.computeIfAbsent(level, k -> ConcurrentHashMap.newKeySet()).add(mapId);
    }

    private static void revealStructuresOnFilledMaps() {
        if (RECENTLY_FILLED_MAPS.isEmpty()) return;

        for (ServerPlayer player : HBUtil.PlayerUtil.getAllPlayers()) {
            if (player == null || !(player.level() instanceof ServerLevel level)) continue;
            Set<Integer> filled = RECENTLY_FILLED_MAPS.get(level);
            if (filled == null || filled.isEmpty()) continue;

            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack stack = player.getInventory().getItem(i);
                if (!MapRevealerManager.isFilledMap(stack)) continue;
                Integer id = MapItem.getMapId(stack);
                if (id == null || !filled.contains(id)) continue;
                MapRevealerManager.revealStructures(level, player, stack);
            }
        }

        RECENTLY_FILLED_MAPS.clear();
    }

    private static void onLevelLoad(LevelLoadingEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        INITIALIZED_CHUNKS.computeIfAbsent(level, k -> new LongOpenHashSet());
        registerExistingRegionMaps(level);
    }

    private static void registerExistingRegionMaps(ServerLevel level) {
        ServerLevel overworld = level.getServer().overworld();
        MapIndex index = overworld.getDataStorage().get(MapIndex::load, "idcounts");
        if (index == null) return;

        CompoundTag counts = index.save(new CompoundTag());
        if (!counts.contains("map", Tag.TAG_ANY_NUMERIC)) return;
        int lastId = counts.getInt("map");

        int found = 0;
        for (int id = 0; id <= lastId; id++) {
            MapItemSavedData data = level.getMapData(MapItem.makeKey(id));
            if (data == null || data.dimension != level.dimension()) continue;
            BlockPos center = nearestRegionCenter(data.centerX, data.centerZ);
            boolean regionMap = isRegionMap(data, center, level.dimension());
            logStoredMap(id, data, regionMap);
            if (!regionMap) continue;
            if (regions(level).putIfAbsent(new ChunkPos(center), id) == null) found++;
        }
        LoggerProject.logInfo("016025", "Registered " + found + " region maps for " + level.dimension().location()
            + " from " + (lastId + 1) + " map ids");
    }

    private static void logStoredMap(int id, MapItemSavedData data, boolean regionMap) {
        int halfSpan = 64 * (1 << data.scale);
        int minX = data.centerX - halfSpan;
        int minZ = data.centerZ - halfSpan;
        int maxX = data.centerX + halfSpan - 1;
        int maxZ = data.centerZ + halfSpan - 1;

        int filled = 0;
        for (byte color : data.colors) {
            if (color != 0) filled++;
        }
        double percent = filled * 100.0D / data.colors.length;

        LoggerProject.logInfo("016027", String.format("Stored map %d (%s, scale %d%s): blocks %d,%d to %d,%d, %d/%d pixels filled (%.1f%%)",
            id, data.dimension.location(), data.scale, regionMap ? ", region map" : "",
            minX, minZ, maxX, maxZ, filled, data.colors.length, percent));
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        REGIONS.clear();
        scoutedChunks.clear();
        SUBMITTED_PRIORITY_CHUNKS.clear();
        RECENTLY_FILLED_MAPS.clear();
    }

    private static void trackPriorityChunk(ServerLevel level, ChunkPos pos) {
        SUBMITTED_PRIORITY_CHUNKS.computeIfAbsent(level, k -> new LinkedHashSet<>()).add(pos);
    }

    private static void on6000TicksEnsurePriorityChunksLoaded(ServerTickEvent event) {
        Iterator<Map.Entry<ServerLevel, Set<ChunkPos>>> it = SUBMITTED_PRIORITY_CHUNKS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<ServerLevel, Set<ChunkPos>> entry = it.next();
            ServerLevel level = entry.getKey();
            ManagedChunkUtility util = ManagedChunkUtility.getInstance(level);
            if (util == null) {
                it.remove();
                continue;
            }

            int before = entry.getValue().size();
            entry.getValue().removeIf(pos -> util.isChunkInitialized(pos));
            int trimmed = before - entry.getValue().size();
            if (entry.getValue().isEmpty()) {
                it.remove();
                LoggerProject.logDebug("016031", "All " + before + " priority chunks initialized for " + level.dimension().location());
                continue;
            }

            List<ChunkPos> pending = new ArrayList<>(entry.getValue());
            ChunkExplorerManager.submitPriorityChunks(level, pending);
            LoggerProject.logDebug("016030", "Trimmed " + trimmed + " initialized priority chunks and resubmitted "
                + pending.size() + " uninitialized priority chunks for " + level.dimension().location());
        }
    }


    //** STATIC CORE **//
    public static void preloadNearestRegionCenter(ServerLevel level, ServerPlayer player) {
        if (level == null || player == null) return;
        BlockPos bp = player.blockPosition();
        ChunkPos center = new ChunkPos(nearestRegionCenter(bp.getX(), bp.getZ()));

        if (ManagedChunkUtility.getInstance(level).isChunkInitialized(center.x, center.z)) return;
        ChunkExplorerManager.submitPriorityChunk(level, new ChunkPos(center.x, center.z));
    }

    public static void preloadRegion(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        submitRegionChunks(level, getRegionMap(level, pos.getX(), pos.getZ()));
    }

    public static void submitRegionChunks(ServerLevel level, MapItemSavedData data) {
        if (level == null || data == null) return;

        int minChunkX = Math.floorDiv(data.centerX, BLOCKS_PER_PIXEL) - 64;
        int minChunkZ = Math.floorDiv(data.centerZ, BLOCKS_PER_PIXEL) - 64;
        int submitted = 0;

        for (int bx = 0; bx < 128; bx += SUBMIT_BLOCK) {
            for (int bz = 0; bz < 128; bz += SUBMIT_BLOCK) {
                if (!hasEmptyPixel(data, bx, bz)) continue;
                int cx = minChunkX + bx + SUBMIT_BLOCK / 2;
                int cz = minChunkZ + bz + SUBMIT_BLOCK / 2;
                ChunkPos pos = new ChunkPos(cx, cz);
                ChunkExplorerManager.submitPriorityChunk(level, pos);
                trackPriorityChunk(level, pos);
                submitted++;
            }
        }

        if (ModConfig.isDevMode()) {
            LoggerProject.logDebug("016026", "Submitted " + submitted + " chunk groups for region map centered "
                + data.centerX + ", " + data.centerZ);
        }
    }

    private static boolean hasEmptyPixel(MapItemSavedData data, int startX, int startZ) {
        for (int x = startX; x < startX + SUBMIT_BLOCK; x++) {
            for (int z = startZ; z < startZ + SUBMIT_BLOCK; z++) {
                if (data.colors[x + z * 128] == 0) return true;
            }
        }
        return false;

    }


    public static int refreshHeldMaps(ServerPlayer player, ItemStack map) {
        MapItemSavedData data = MapItem.getSavedData(map, player.level());
        if (data == null) return 0;
        if (!isScouted(player, mapCenterChunk(data))) return 0;
        data.tickCarriedBy(player, map);
        markMapFullyDirty(MapItem.getMapId(map), data, player);
        MapRevealerManager.revealStructures((ServerLevel) player.level(), player, map);
        return 1;
    }




    //** PIXEL UTILITY **//

    public static void markMapFullyDirty(int mapId, MapItemSavedData data, ServerPlayer player) {
        if (data == null || player == null) return;

        HoldingPlayerAccessor holder = (HoldingPlayerAccessor) data.getHoldingPlayer(player);
        holder.easymapSetMinDirtyX(0);
        holder.easymapSetMinDirtyY(0);
        holder.easymapSetMaxDirtyX(127);
        holder.easymapSetMaxDirtyY(127);
        holder.easymapSetDirtyData(true);
        holder.easymapSetDirtyDecorations(true);
        player.connection.send(data.getUpdatePacket(mapId, player));
    }

    private static void capturePixel(ServerLevel level, ChunkAccess chunk, MapItemSavedData data,
                                     int px, int pz, int blockX, int blockZ) {
        int minY = level.getMinBuildHeight();
        boolean hasCeiling = level.dimensionType().hasCeiling();

        Multiset<MapColor> counts = LinkedHashMultiset.create();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int fluidDepth = 0;
        int samples = 0;

        for (int sx = 0; sx < BLOCKS_PER_PIXEL; sx++) {
            for (int sz = 0; sz < BLOCKS_PER_PIXEL; sz++) {
                int worldX = blockX + sx;
                int worldZ = blockZ + sz;

                if (hasCeiling) {
                    int noise = worldX + worldZ * 231871;
                    noise = noise * noise * 31287121 + noise * 11;
                    counts.add((noise >> 20 & 1) == 0
                        ? Blocks.DIRT.defaultBlockState().getMapColor(level, BlockPos.ZERO)
                        : Blocks.STONE.defaultBlockState().getMapColor(level, BlockPos.ZERO));
                    samples++;
                    continue;
                }

                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, worldX, worldZ) + 1;
                BlockState state;

                if (y <= minY + 1) {
                    state = Blocks.BEDROCK.defaultBlockState();
                } else {
                    do {
                        y--;
                        cursor.set(worldX, y, worldZ);
                        state = chunk.getBlockState(cursor);
                    } while (state.getMapColor(level, cursor) == MapColor.NONE && y > minY);

                    if (y > minY && !state.getFluidState().isEmpty()) {
                        int depthY = y - 1;
                        BlockState below;
                        do {
                            cursor.set(worldX, depthY--, worldZ);
                            below = chunk.getBlockState(cursor);
                            fluidDepth++;
                        } while (depthY > minY && !below.getFluidState().isEmpty());
                    }
                }

                counts.add(state.getMapColor(level, cursor));
                samples++;
            }
        }

        if (samples == 0) return;
        MapColor color = Iterables.getFirst(Multisets.copyHighestCountFirst(counts), MapColor.NONE);
        if (color == MapColor.NONE) return;

        MapColor.Brightness brightness = MapColor.Brightness.NORMAL;
        if (color == MapColor.WATER) {
            double shade = (double) fluidDepth / samples * 0.1 + ((px + pz) & 1) * 0.2;
            if (shade < 0.5) brightness = MapColor.Brightness.HIGH;
            else if (shade > 0.9) brightness = MapColor.Brightness.LOW;
        }

        data.setColor(px, pz, color.getPackedId(brightness));
    }


}
