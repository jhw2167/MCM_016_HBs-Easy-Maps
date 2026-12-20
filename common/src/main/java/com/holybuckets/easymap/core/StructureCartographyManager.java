package com.holybuckets.easymap.core;

import com.holybuckets.easymap.LoggerProject;
import com.holybuckets.easymap.config.ModConfig;
import com.holybuckets.foundation.event.EventRegistrar;
import com.holybuckets.foundation.event.custom.PlayerNearStructureEvent;
import com.holybuckets.foundation.structure.StructureAPI;
import com.holybuckets.foundation.structure.StructureInfo;
import com.holybuckets.foundation.structure.StructureManager;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.blay09.mods.balm.api.event.server.ServerStoppedEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Prepares configured structures for map scouting by placing a cartography table beside a chest and preloading the map region.
 */
public class StructureCartographyManager {

    private static final int FALLBACK_HORIZONTAL_RADIUS = 16;
    private static final int FALLBACK_VERTICAL_RADIUS = 48;

    private static final Map<ResourceKey<Level>, LongSet> processedStructures = new HashMap<>();

    private StructureCartographyManager() {
    }

    public static void init(EventRegistrar reg) {
        reg.registerOnPlayerNearStructure(null, StructureCartographyManager::onPlayerNearStructure);
        reg.registerOnServerStopped(StructureCartographyManager::onServerStopped);
    }


    //** EVENTS **//

    private static void onPlayerNearStructure(PlayerNearStructureEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        if (!(player.level() instanceof ServerLevel level)) return;

        StructureInfo info = event.getStructureInfo();
        if (info == null || info.getOrigin() == null) return;
        if (!ModConfig.getInstance().isCartographyStructure(info.getId())) return;

        LongSet handled = processedStructures.computeIfAbsent(level.dimension(), k -> new LongOpenHashSet());
        long key = info.getOrigin().asLong();
        if (handled.contains(key)) return;

        BoundingBox bounds = structureBounds(level, event);
        List<BlockPos> chests = findChests(level, bounds);
        if (chests == null) return;

        findOrPlaceTable(level, chests, info.getOrigin());
        MapChunkManager.preloadRegion(level, info.getOrigin());
        handled.add(key);
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        processedStructures.clear();
    }

    private static BoundingBox structureBounds(ServerLevel level, PlayerNearStructureEvent event)
    {
        StructureInfo info = event.getStructureInfo();
        StructureStart start = level.structureManager().getStructureAt(info.getOrigin(), event.getStructure());
        if (start != null && start.isValid()) return start.getBoundingBox();

        BlockPos o = info.getOrigin();
        return new BoundingBox(
            o.getX() - FALLBACK_HORIZONTAL_RADIUS, o.getY() - FALLBACK_VERTICAL_RADIUS, o.getZ() - FALLBACK_HORIZONTAL_RADIUS,
            o.getX() + FALLBACK_HORIZONTAL_RADIUS, o.getY() + FALLBACK_VERTICAL_RADIUS, o.getZ() + FALLBACK_HORIZONTAL_RADIUS);
    }

    @Nullable
    private static List<BlockPos> findChests(ServerLevel level, BoundingBox bounds) {
        List<BlockPos> chests = new ArrayList<>();
        for (int cx = bounds.minX() >> 4; cx <= bounds.maxX() >> 4; cx++) {
            for (int cz = bounds.minZ() >> 4; cz <= bounds.maxZ() >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) return null;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof ChestBlockEntity && bounds.isInside(be.getBlockPos())) {
                        chests.add(be.getBlockPos());
                    }
                }
            }
        }
        chests.sort(Comparator.comparingInt((BlockPos p) -> -p.getY()));
        return chests;
    }

    private static void findOrPlaceTable(ServerLevel level, List<BlockPos> chests, BlockPos origin)
    {
        for (BlockPos chest : chests) {
            BlockPos candidate = chest.east();
            if (level.getBlockState(candidate).is(Blocks.CARTOGRAPHY_TABLE)) return ;
            candidate = chest.south();
            if (level.getBlockState(candidate).is(Blocks.CARTOGRAPHY_TABLE)) return ;
        }
        BlockPos chestPos = chests.stream().findAny().orElse(null);
        if (chestPos == null) return;
        BlockState state = level.getBlockState(chestPos);
        Direction facing = state.getValue(ChestBlock.FACING);
        Direction preferred = facing.getAxis() == Direction.Axis.X ? Direction.SOUTH : Direction.EAST;
        level.setBlock(chestPos.relative(preferred), Blocks.CARTOGRAPHY_TABLE.defaultBlockState(), Block.UPDATE_ALL);
    }


    //** MAP DECORATIONS **//

    private static final float MAP_EDGE_PIXELS = 63.0F;
    private static final double CLAMPED_EDGE_PIXELS = 62.5D;
    private static final float VANILLA_OFF_MAP_LIMIT_PIXELS = 320.0F;

    /**
     * Returns the player position pinned just inside the map edge so vanilla keeps an oriented arrow, or null to leave vanilla behavior.
     */
    @Nullable
    public static Vec3 clampPlayerPositionInMapRange(MapItemSavedData data, boolean unlimitedTracking, double x, double z) {
        if (data == null) return null;

        int blocksPerPixel = 1 << data.scale;
        float px = (float) (x - data.centerX) / blocksPerPixel;
        float pz = (float) (z - data.centerZ) / blocksPerPixel;

        boolean inside = Math.abs(px) <= MAP_EDGE_PIXELS && Math.abs(pz) <= MAP_EDGE_PIXELS;
        if (inside) return null;

        boolean beyondVanillaLimit = Math.abs(px) >= VANILLA_OFF_MAP_LIMIT_PIXELS || Math.abs(pz) >= VANILLA_OFF_MAP_LIMIT_PIXELS;
        if (beyondVanillaLimit && !unlimitedTracking) return null;

        double limit = CLAMPED_EDGE_PIXELS * blocksPerPixel;
        double clampedX = Math.max(data.centerX - limit, Math.min(data.centerX + limit, x));
        double clampedZ = Math.max(data.centerZ - limit, Math.min(data.centerZ + limit, z));
        return new Vec3(clampedX, 0.0D, clampedZ);
    }
}
