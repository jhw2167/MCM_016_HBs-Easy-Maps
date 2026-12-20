package com.holybuckets.easymap.core;

import com.holybuckets.easymap.Constants;
import com.holybuckets.easymap.mixin.MapItemSavedDataAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;


public class MapIcons {

    public static final ResourceLocation ICON_SHEET = new ResourceLocation(Constants.MOD_ID, "textures/map/structure_icons.png");
    public static final int ICONS_PER_PAGE = 16;
    public static final int SHEET_COLUMNS = 16;
    public static final int ID_PAGE_SIZE = 100;

    public static final MapDecoration.Type[] PAGES = {
        MapDecoration.Type.BLUE_MARKER,
        MapDecoration.Type.TARGET_X,
        MapDecoration.Type.TARGET_POINT,
        MapDecoration.Type.RED_MARKER,
        MapDecoration.Type.PLAYER_OFF_MAP
    };

    private static final String TAG_DECORATIONS = "Decorations";
    private static final String TAG_DISCOVERED = "EasyMapDiscovered";

    private MapIcons() {
    }

    public static boolean isIconType(MapDecoration.Type type) {
        for (MapDecoration.Type page : PAGES) {
            if (page == type) return true;
        }
        return false;
    }

    public static int pageOf(MapDecoration.Type type) {
        for (int i = 0; i < PAGES.length; i++) {
            if (PAGES[i] == type) return i;
        }
        return -1;
    }

    public static int sheetIndex(MapDecoration decoration) {
        int page = pageOf(decoration.getType());
        if (page < 0) return -1;
        return page * ICONS_PER_PAGE + (decoration.getRot() & 15);
    }

    public static boolean isValidIndex(int iconId) {
        if (iconId < 0) return false;
        return iconId / ID_PAGE_SIZE < PAGES.length && iconId % ID_PAGE_SIZE < ICONS_PER_PAGE;
    }

    public static String validIdRanges() {
        StringBuilder ranges = new StringBuilder();
        for (int page = 0; page < PAGES.length; page++) {
            if (page > 0) ranges.append(", ");
            int start = page * ID_PAGE_SIZE;
            ranges.append(start).append('-').append(start + ICONS_PER_PAGE - 1);
        }
        return ranges.toString();
    }

    public static final String REVEAL_ID_PREFIX = Constants.MOD_ID + ":";
    private static final double VANILLA_TARGET_ROT = 180.0D;

    //Add custom icon deco to map
    public static boolean addIconDecoration(ItemStack map, BlockPos pos, String id, int iconIndex) {
        if (!isValidIndex(iconIndex)) return false;
        MapDecoration.Type type = PAGES[iconIndex / ID_PAGE_SIZE];
        return putDecoration(map, pos, id, type, (iconIndex % ID_PAGE_SIZE) * 22.5D);
    }

    public static boolean addMarkerDecoration(ItemStack map, BlockPos pos, String id, MapDecoration.Type type) {
        return putDecoration(map, pos, id, type, VANILLA_TARGET_ROT);
    }

    /**
     * Adds or replaces a decoration entry by id, leaving the tag
     *  untouched when an identical entry already exists.
     */
    public static boolean putDecoration(ItemStack map, BlockPos pos, String id, MapDecoration.Type type, double rot) {
        if (map == null || map.isEmpty() || pos == null || id == null || type == null) return false;

        ListTag list = decorations(map, true);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag existing = list.getCompound(i);
            if (!id.equals(existing.getString("id"))) continue;
            if (existing.getByte("type") == type.getIcon()
                && existing.getDouble("x") == pos.getX()
                && existing.getDouble("z") == pos.getZ()
                && existing.getDouble("rot") == rot) return true;
            list.remove(i--);
        }

        CompoundTag entry = new CompoundTag();
        entry.putByte("type", type.getIcon());
        entry.putString("id", id);
        entry.putDouble("x", pos.getX());
        entry.putDouble("z", pos.getZ());
        entry.putDouble("rot", rot);
        list.add(entry);
        return true;
    }

    /**
     * Removes this mod's reveal decorations whose ids are not in the keep set.
     */
    public static void pruneRevealDecorations(ItemStack map, Set<String> keep) {
        ListTag list = decorations(map, false);
        if (list == null) return;
        Set<String> discovered = discovered(map);
        for (int i = 0; i < list.size(); i++) {
            String id = list.getCompound(i).getString("id");
            if (id.startsWith(REVEAL_ID_PREFIX) && !keep.contains(id) && !discovered.contains(id)) list.remove(i--);
        }
    }

    public static int removeOtherDecorationsAt(ItemStack map, @Nullable MapItemSavedData data, BlockPos pos, String keepId) {
        ListTag list = decorations(map, false);
        if (list == null || pos == null) return 0;
        int removed = 0;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            String id = entry.getString("id");
            if (id.equals(keepId)) continue;
            if (entry.getDouble("x") != pos.getX() || entry.getDouble("z") != pos.getZ()) continue;
            list.remove(i--);
            removed++;
            if (data != null) ((MapItemSavedDataAccessor) data).easymapRemoveDecoration(id);
        }
        return removed;
    }

    public static void markDiscovered(ItemStack map, String id) {
        if (map == null || map.isEmpty() || id == null) return;
        CompoundTag tag = map.getOrCreateTag();
        ListTag list = tag.getList(TAG_DISCOVERED, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) {
            if (id.equals(list.getString(i))) return;
        }
        list.add(StringTag.valueOf(id));
        tag.put(TAG_DISCOVERED, list);
    }

    private static Set<String> discovered(ItemStack map) {
        Set<String> ids = new HashSet<>();
        CompoundTag tag = map.getTag();
        if (tag == null || !tag.contains(TAG_DISCOVERED, Tag.TAG_LIST)) return ids;
        ListTag list = tag.getList(TAG_DISCOVERED, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) ids.add(list.getString(i));
        return ids;
    }

    @Nullable
    private static ListTag decorations(ItemStack map, boolean create) {
        if (map == null || map.isEmpty()) return null;
        CompoundTag tag = create ? map.getOrCreateTag() : map.getTag();
        if (tag == null) return null;
        if (tag.contains(TAG_DECORATIONS, Tag.TAG_LIST)) return tag.getList(TAG_DECORATIONS, Tag.TAG_COMPOUND);
        if (!create) return null;
        ListTag list = new ListTag();
        tag.put(TAG_DECORATIONS, list);
        return list;
    }
}
