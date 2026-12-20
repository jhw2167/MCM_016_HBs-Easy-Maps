package com.holybuckets.easymap.api;

import com.holybuckets.easymap.core.MapChunkManager;
import com.holybuckets.easymap.core.MapIcons;
import com.holybuckets.foundation.HBUtil;
import com.holybuckets.foundation.core.Rarity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapDecoration;

import javax.annotation.Nullable;

public final class EasyMapsAPI {

    public static final byte REGION_MAP_SCALE = MapChunkManager.MAP_SCALE;
    public static final int ICON_RARITY_BLOCK = MapIcons.ID_PAGE_SIZE;

    public record StructureIcon(ResourceLocation structure, @Nullable Integer iconId) {
    }

    private EasyMapsAPI() {
    }

    /**
     * Creates a map localized around the given position,
     * @param level
     * @param pos
     * @param scale
     * @return
     */
    public static ItemStack createLocalMap(ServerLevel level, BlockPos pos, byte scale) {
        scale = (byte) Mth.clamp(scale, 0, REGION_MAP_SCALE);
        int halfSpan = MapChunkManager.REGION_SPAN / 2;
        int centerX = MapChunkManager.vanillaMapCenter(pos.getX(), scale);
        int centerZ = MapChunkManager.vanillaMapCenter(pos.getZ(), scale);
        MapChunkManager.ensureRegionMaps(level,
            centerX - halfSpan, centerZ - halfSpan, centerX + halfSpan - 1, centerZ + halfSpan - 1);
        return MapItem.create(level, pos.getX(), pos.getZ(), scale, true, true);
    }


    public static ItemStack createRegionAlignedMap(ServerLevel level, BlockPos pos, byte scale) {
        scale = (byte) Mth.clamp(scale, 0, REGION_MAP_SCALE);
        BlockPos center = MapChunkManager.nearestRegionCenter(pos.getX(), pos.getZ());
        return MapItem.create(level, center.getX(), center.getZ(), scale, true, true);
    }

    public static int hydrateFromRegionMaps(ServerLevel level, ItemStack map) {
        if (level == null || map == null || map.isEmpty()) return 0;
        return MapChunkManager.hydrateFromRegionMaps(level, MapItem.getSavedData(map, level));
    }

    @Nullable
    public static Integer getRegionMapId(ServerLevel level, BlockPos pos) {
        return MapChunkManager.getRegionMapId(level, pos.getX(), pos.getZ());
    }

    public static StructureIcon parseStructureIcon(String entry) {
        if (entry == null || entry.isBlank()) throw new IllegalArgumentException("empty entry");
        String[] parts = entry.trim().split("[=,]", 2);
        ResourceLocation structure = HBUtil.LOC(parts[0].trim());

        Integer iconId = null;
        if (parts.length > 1 && !parts[1].isBlank()) {
            iconId = Integer.parseInt(parts[1].trim());
            if (!isValidIcon(iconId)) {
                throw new IllegalArgumentException("icon id " + iconId + " is not on the icon sheet, valid ids are "
                    + MapIcons.validIdRanges());
            }
        }
        return new StructureIcon(structure, iconId);
    }

    public static int ruinIcon(Rarity rarity) {
        return (rarity.ordinal() + 1) * ICON_RARITY_BLOCK;
    }

    public static boolean isRarityIcon(int iconId, Rarity rarity) {
        return isValidIcon(iconId) && iconId / ICON_RARITY_BLOCK == rarity.ordinal() + 1;
    }

    public static boolean isValidIcon(int iconIndex) {
        return MapIcons.isValidIndex(iconIndex);
    }

    public static boolean addIcon(ItemStack map, BlockPos pos, String id, int iconIndex) {
        return MapIcons.addIconDecoration(map, pos, id, iconIndex);
    }

    public static boolean addRuinIcon(ItemStack map, BlockPos pos, String id, Rarity rarity) {
        return addIcon(map, pos, id, ruinIcon(rarity));
    }

    public static boolean addMarker(ItemStack map, BlockPos pos, String id, MapDecoration.Type type) {
        return MapIcons.addMarkerDecoration(map, pos, id, type);
    }
}
