package com.holybuckets.easymap.core;

import com.holybuckets.easymap.Constants;
import com.holybuckets.foundation.event.custom.PlayerHasItemEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class MapStructureLore {

    public static final String TAG_LORE_STRUCTURES = Constants.MOD_ID + "_structures";

    private static final String TAG_DECORATIONS = "Decorations";
    private static final int MAP_SIZE = 128;

    private MapStructureLore() {
    }

    public static void onPlayerHasMap(PlayerHasItemEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;
        applyStructureLore(player.level(), event.getItemStack());
    }

    public static boolean applyStructureLore(Level level, ItemStack map) {
        if (level == null || level.isClientSide() || !MapCenterLore.isVanillaFilledMap(map)) return false;
        MapItemSavedData data = MapItem.getSavedData(map, level);
        if (data == null) return false;

        List<String> desired = buildLines(map, data);
        List<String> previous = storedLines(map);
        ListTag lore = loreList(map, false);
        if (desired.equals(previous) && endsWith(lore, desired)) return false;

        if (lore != null) {
            for (String line : previous) removeLine(lore, line);
        }

        CompoundTag tag = map.getOrCreateTag();
        if (desired.isEmpty()) {
            tag.remove(TAG_LORE_STRUCTURES);
            return true;
        }

        lore = loreList(map, true);
        ListTag stored = new ListTag();
        for (String line : desired) {
            lore.add(StringTag.valueOf(line));
            stored.add(StringTag.valueOf(line));
        }
        tag.put(TAG_LORE_STRUCTURES, stored);
        return true;
    }

    private static List<String> buildLines(ItemStack map, MapItemSavedData data) {
        Map<String, ResourceLocation> found = new TreeMap<>();
        Map<String, Integer> counts = new TreeMap<>();
        CompoundTag tag = map.getTag();
        if (tag != null && tag.contains(TAG_DECORATIONS, Tag.TAG_LIST)) {
            ListTag decorations = tag.getList(TAG_DECORATIONS, Tag.TAG_COMPOUND);
            for (int i = 0; i < decorations.size(); i++) {
                CompoundTag entry = decorations.getCompound(i);
                ResourceLocation structure = structureOf(entry.getString("id"));
                if (structure == null) continue;
                if (!isExplored(data, entry.getDouble("x"), entry.getDouble("z"))) continue;
                String name = prettyName(structure.getPath());
                found.putIfAbsent(name, structure);
                counts.merge(name, 1, Integer::sum);
            }
        }

        List<String> lines = new ArrayList<>();
        if (found.isEmpty()) return lines;

        MutableComponent line = Component.empty();
        boolean first = true;
        for (Map.Entry<String, ResourceLocation> e : found.entrySet()) {
            if (!first) line.append(", ");
            line.append(structureName(e.getValue()));
            int count = counts.get(e.getKey());
            if (count > 1) line.append("(" + count + ")");
            first = false;
        }
        lines.add(toJson(line));
        return lines;
    }

    @Nullable
    private static ResourceLocation structureOf(String decorationId) {
        if (decorationId == null || !decorationId.startsWith(MapIcons.REVEAL_ID_PREFIX)) return null;
        int at = decorationId.lastIndexOf('@');
        if (at <= MapIcons.REVEAL_ID_PREFIX.length()) return null;
        return ResourceLocation.tryParse(decorationId.substring(MapIcons.REVEAL_ID_PREFIX.length(), at));
    }

    private static boolean isExplored(MapItemSavedData data, double x, double z) {
        int blocksPerPixel = 1 << data.scale;
        int px = Math.floorDiv((int) Math.floor(x) - data.centerX, blocksPerPixel) + MAP_SIZE / 2;
        int pz = Math.floorDiv((int) Math.floor(z) - data.centerZ, blocksPerPixel) + MAP_SIZE / 2;
        if (px < 0 || pz < 0 || px >= MAP_SIZE || pz >= MAP_SIZE) return false;
        return data.colors[px + pz * MAP_SIZE] != 0;
    }

    private static Component structureName(ResourceLocation structure) {
        String key = "structure." + structure.getNamespace() + "." + structure.getPath().replace('/', '.');
        return Component.translatableWithFallback(key, prettyName(structure.getPath()));
    }

    private static String prettyName(String path) {
        String[] parts = path.replace('/', ' ').replace('_', ' ').trim().split("\\s+");
        StringBuilder name = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (name.length() > 0) name.append(' ');
            name.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return name.toString();
    }

    private static String toJson(Component line) {
        Component styled = line.copy().withStyle(style -> style.withColor(ChatFormatting.GRAY).withItalic(false));
        return Component.Serializer.toJson(styled);
    }

    private static List<String> storedLines(ItemStack map) {
        List<String> lines = new ArrayList<>();
        CompoundTag tag = map.getTag();
        if (tag == null || !tag.contains(TAG_LORE_STRUCTURES, Tag.TAG_LIST)) return lines;
        ListTag stored = tag.getList(TAG_LORE_STRUCTURES, Tag.TAG_STRING);
        for (int i = 0; i < stored.size(); i++) lines.add(stored.getString(i));
        return lines;
    }

    private static boolean endsWith(@Nullable ListTag lore, List<String> lines) {
        if (lines.isEmpty()) return true;
        if (lore == null || lore.size() < lines.size()) return false;
        int offset = lore.size() - lines.size();
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).equals(lore.getString(offset + i))) return false;
        }
        return true;
    }

    private static void removeLine(ListTag lore, String line) {
        for (int i = lore.size() - 1; i >= 0; i--) {
            if (line.equals(lore.getString(i))) {
                lore.remove(i);
                return;
            }
        }
    }

    @Nullable
    private static ListTag loreList(ItemStack map, boolean create) {
        CompoundTag display = create ? map.getOrCreateTagElement(ItemStack.TAG_DISPLAY) : map.getTagElement(ItemStack.TAG_DISPLAY);
        if (display == null) return null;
        if (!display.contains(ItemStack.TAG_LORE, Tag.TAG_LIST)) {
            if (!create) return null;
            display.put(ItemStack.TAG_LORE, new ListTag());
        }
        return display.getList(ItemStack.TAG_LORE, Tag.TAG_STRING);
    }
}
