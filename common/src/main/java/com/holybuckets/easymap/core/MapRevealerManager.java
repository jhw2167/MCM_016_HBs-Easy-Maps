package com.holybuckets.easymap.core;

import com.holybuckets.easymap.Constants;
import com.holybuckets.foundation.event.EventRegistrar;
import com.holybuckets.foundation.event.custom.PlayerInteractEvent;
import com.holybuckets.foundation.event.custom.PlayerNearStructureEvent;
import com.holybuckets.foundation.structure.StructureAPI;
import com.holybuckets.foundation.structure.StructureInfo;
import com.holybuckets.easymap.config.ModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.holybuckets.foundation.CommonClass.DEBUG;
import static com.holybuckets.foundation.CommonClass.MESSAGER;

public class MapRevealerManager {

    public static final String TAG_MAP = "map";
    public static final double CARTOGRAPHY_STRUCTURE_RANGE = 32.0D;
    private static final int CARTOGRAPHY_STRUCTURE_QUERY_LIMIT = 4;

    private MapRevealerManager() {
    }

    public static void init(EventRegistrar reg) {
        reg.registerOnPlayerInteract(PlayerInteractEvent.RightClickInteraction.class,
            MapRevealerManager::onRightClickInteraction);
        reg.registerOnPlayerNearStructure(null, MapRevealerManager::onPlayerNearStructure);
        reg.registerOnPlayerMatchesItem(MapCenterLore::isVanillaFilledMap, MapCenterLore::onPlayerHasMap);
        reg.registerOnPlayerMatchesItem(MapCenterLore::isVanillaFilledMap, MapStructureLore::onPlayerHasMap);
    }

    private static void onPlayerNearStructure(PlayerNearStructureEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        if (!(player.level() instanceof ServerLevel level)) return;

        StructureInfo info = event.getStructureInfo();
        if (info == null || info.getOrigin() == null) return;
        if (!isRevealable(info.getId())) return;

        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!isFilledMap(stack)) continue;
            revealDiscoveredStructure(level, stack, info);
        }
    }

    /**
     * Marks a structure the player walked near on a map that covers it, kept even when it is not among the nearest revealed structures.
     */
    public static boolean revealDiscoveredStructure(ServerLevel level, ItemStack map, StructureInfo info) {
        MapItemSavedData data = MapItem.getSavedData(map, level);
        if (data == null || data.locked || data.dimension != level.dimension()) return false;

        BlockPos origin = info.getOrigin();
        int halfSpan = 64 * (1 << data.scale);
        if (Math.abs(origin.getX() - data.centerX) >= halfSpan) return false;
        if (Math.abs(origin.getZ() - data.centerZ) >= halfSpan) return false;

        String id = revealId(info);
        MapIcons.markDiscovered(map, id);
        MapIcons.removeOtherDecorationsAt(map, data, origin, id);
        Integer icon = iconFor(info.getId());
        if (icon != null && MapIcons.addIconDecoration(map, origin, id, icon)) return true;
        return MapIcons.addMarkerDecoration(map, origin, id, MapDecoration.Type.RED_X);
    }

    private static boolean isRevealable(ResourceLocation loc) {
        return ModConfig.getInstance().isRevealable(loc) || MobBiomeCartographyManager.isMobType(loc);
    }

    @Nullable
    private static Integer iconFor(ResourceLocation loc) {
        if (MobBiomeCartographyManager.isPseudoType(loc)) return MobBiomeCartographyManager.getIcon(loc);
        return ModConfig.getInstance().getStructureIcon(loc);
    }

    private static Set<ResourceLocation> revealableTypes() {
        Set<ResourceLocation> types = new HashSet<>(ModConfig.getInstance().getRevealableStructures());
        types.addAll(MobBiomeCartographyManager.getMobPseudoTypes());
        return types;
    }

    public static String revealId(StructureInfo info) {
        return MapIcons.REVEAL_ID_PREFIX + info.getId() + "@" + new ChunkPos(info.getOrigin());
    }

    private static void onRightClickInteraction(PlayerInteractEvent.RightClickInteraction event)
    {
        BlockPos pos = event.getPos();
        Level level = event.getLevel();
        Player player = event.getPlayer();

        if (player == null || pos == null || level == null || level.isClientSide()) return;
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (!level.getBlockState(pos).is(Blocks.CARTOGRAPHY_TABLE)) return;
        if (!isMap(event.getItemStack())) return;

        onCartographyTableUse(serverLevel, serverPlayer, pos, event.getItemStack());
    }

    public static boolean isBlankMap(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(Items.MAP);
    }

    public static boolean isFilledMap(ItemStack stack) {
        return stack != null && !stack.isEmpty()
            && (stack.is(Items.FILLED_MAP) || stack.getItem() instanceof MapItem);
    }

    public static boolean isMap(ItemStack stack) {
        return isBlankMap(stack) || isFilledMap(stack);
    }

    public static void onCartographyTableUse(ServerLevel level, ServerPlayer player, BlockPos tablePos, ItemStack map) {
        MapItemSavedData existing = isBlankMap(map) ? null : MapItem.getSavedData(map, level);
        if (existing != null && existing.locked) {
            MESSAGER.sendBottomActionHint(player, Constants.MOD_ID, Constants.MOD_ID + ".map_reveal.locked");
            return;
        }
        if (isAlreadyRegionScale(map, existing)) {
            String reason = isSameRegion(level, tablePos, existing) ? ".map_reveal.rejected_same" : ".map_reveal.rejected_scaled";
            MESSAGER.sendBottomActionHint(player, Constants.MOD_ID, Constants.MOD_ID + reason);
            return;
        }
        if (!canScoutFrom(level, player)) {
            MESSAGER.sendBottomActionHint(player, Constants.MOD_ID, Constants.MOD_ID + ".map_reveal.rejected_height");
            return;
        }

        Integer mapId = MapChunkManager.getRegionMapId(level, tablePos.getX(), tablePos.getZ());
        if (mapId == null) {
            MESSAGER.sendBottomActionHint(player, Constants.MOD_ID, Constants.MOD_ID + ".map_reveal.rejected");
            return;
        }
        MapItemSavedData mapData = MapItem.getSavedData(mapId, level);
        MapChunkManager.addScoutedChunk(player, mapData );

        ItemStack result = map;
        if (isBlankMap(map)) {
            result = new ItemStack(Items.FILLED_MAP);
            map.shrink(1);
        }

        result.getOrCreateTag().putInt(TAG_MAP, mapId);
        MapChunkManager.submitRegionChunks(level, MapItem.getSavedData(result, level));
        revealStructures(level, player, result);
        MapCenterLore.applyCenterLore(level, result);
        MapStructureLore.applyStructureLore(level, result);

        if (result!=map && !player.getInventory().add(result)) {
            player.drop(result, false);
        }

        MESSAGER.sendBottomActionHint(player, Constants.MOD_ID, Constants.MOD_ID + ".map_reveal.created");
    }

    public static ItemStack createRevealedMap(ServerLevel level, @Nullable ServerPlayer player, BlockPos tablePos, ItemStack source) {
        if (!isFilledMap(source)) return ItemStack.EMPTY;
        Integer mapId = MapChunkManager.getRegionMapId(level, tablePos.getX(), tablePos.getZ());
        if (mapId == null) return ItemStack.EMPTY;

        MapItemSavedData mapData = MapItem.getSavedData(mapId, level);
        if (player != null) MapChunkManager.addScoutedChunk(player, mapData);

        ItemStack result = source.copy();
        result.setCount(1);
        result.getOrCreateTag().putInt(TAG_MAP, mapId);
        MapChunkManager.submitRegionChunks(level, mapData);
        revealStructures(level, player, result);
        MapCenterLore.applyCenterLore(level, result);
        MapStructureLore.applyStructureLore(level, result);
        return result;
    }

    private static boolean isAlreadyRegionScale(ItemStack map, @Nullable MapItemSavedData existing) {
        if (isBlankMap(map) || MapItem.getMapId(map) == null) return false;
        return existing != null && existing.scale == MapChunkManager.MAP_SCALE;
    }

    private static boolean isSameRegion(ServerLevel level, BlockPos tablePos, MapItemSavedData existing) {
        BlockPos center = MapChunkManager.nearestRegionCenter(tablePos.getX(), tablePos.getZ());
        return MapChunkManager.isRegionMap(existing, center, level.dimension());
    }

    public static boolean canScoutFrom(ServerLevel level, ServerPlayer player) {
        if (player.getBlockY() >= ModConfig.getMinBlockHeightCartographyScout()) return true;
        return isNearCartographyStructure(level, player.blockPosition());
    }

    public static boolean isNearCartographyStructure(ServerLevel level, BlockPos pos) {
        Set<ResourceLocation> cartographyStructures = ModConfig.getInstance().getCartographyStructures();
        if (cartographyStructures.isEmpty()) return false;
        StructureAPI api = StructureAPI.get(level);
        if (api == null) return false;

        List<StructureInfo> nearest = api.nearestStructuresOfTypes(pos, cartographyStructures, CARTOGRAPHY_STRUCTURE_QUERY_LIMIT);
        if (nearest == null) return false;
        for (StructureInfo info : nearest) {
            BlockPos origin = info.getOrigin();
            if (origin == null) continue;
            double dx = origin.getX() - pos.getX();
            double dz = origin.getZ() - pos.getZ();
            if (dx * dx + dz * dz <= CARTOGRAPHY_STRUCTURE_RANGE * CARTOGRAPHY_STRUCTURE_RANGE) return true;
        }
        return false;
    }

    public static boolean revealStructures(ServerLevel level, @Nullable ServerPlayer player, ItemStack map) {
        MapItemSavedData data = MapItem.getSavedData(map, level);
        if (data == null || data.dimension != level.dimension()) return false;

        if (player != null) ProximityMarkerManager.revealVisited(level, player, map);
        Set<ResourceLocation> whitelist = revealableTypes();

        StructureAPI api = StructureAPI.get(level);
        if (api == null) return false;

        int halfSpan = MapChunkManager.REGION_SPAN / 2;
        BlockPos center = new BlockPos(data.centerX, 0, data.centerZ);
        int max = ModConfig.getMaxIconsPerMap();

        List<StructureInfo> candidates = api.nearestStructuresOfTypes(center, whitelist, max * 4);
        if (candidates == null) return false;

        List<StructureInfo> inBounds = new ArrayList<>();
        for (StructureInfo info : candidates) {
            if (info == null || info.getOrigin() == null) continue;
            if (Math.abs(info.getOrigin().getX() - data.centerX) > halfSpan) continue;
            if (Math.abs(info.getOrigin().getZ() - data.centerZ) > halfSpan) continue;
            inBounds.add(info);
        }

        inBounds.sort(Comparator.comparingDouble(i -> i.getOrigin().distSqr(center)));
        Set<String> keep = new HashSet<>();
        for (int i = 0; i < Math.min(max, inBounds.size()); i++) {
            StructureInfo info = inBounds.get(i);
            ResourceLocation loc = info.getId();
            String id = revealId(info);
            keep.add(id);
            MapIcons.removeOtherDecorationsAt(map, data, info.getOrigin(), id);
            Integer icon = iconFor(loc);
            if (icon == null || !MapIcons.addIconDecoration(map, info.getOrigin(), id, icon)) {
                MapIcons.addMarkerDecoration(map, info.getOrigin(), id, MapDecoration.Type.RED_X);
            }
        }
        MapIcons.pruneRevealDecorations(map, keep);
        return true;
    }
}
