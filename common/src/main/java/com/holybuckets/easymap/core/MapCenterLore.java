package com.holybuckets.easymap.core;

import com.holybuckets.easymap.Constants;
import com.holybuckets.foundation.event.custom.PlayerHasItemEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import javax.annotation.Nullable;

public class MapCenterLore {

    public static final String TAG_LORE_CENTER = Constants.MOD_ID + "_center";
    public static final String LANG_CENTER = Constants.MOD_ID + ".map_lore.center";

    private MapCenterLore() {
    }

    public static boolean isVanillaFilledMap(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(Items.FILLED_MAP);
    }

    public static void onPlayerHasMap(PlayerHasItemEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;
        applyCenterLore(player.level(), event.getItemStack());
    }

    public static boolean applyCenterLore(Level level, ItemStack map) {
        if (level == null || level.isClientSide() || !isVanillaFilledMap(map)) return false;
        MapItemSavedData data = MapItem.getSavedData(map, level);
        if (data == null) return false;

        long center = BlockPos.asLong(data.centerX, 0, data.centerZ);
        CompoundTag tag = map.getOrCreateTag();
        if (tag.contains(TAG_LORE_CENTER, Tag.TAG_LONG)) {
            long previous = tag.getLong(TAG_LORE_CENTER);
            if (previous == center && hasLine(map, centerLine(previous))) return false;
            removeLine(map, centerLine(previous));
        }

        ListTag lore = loreList(map, true);
        lore.add(StringTag.valueOf(centerLine(center)));
        tag.putLong(TAG_LORE_CENTER, center);
        return true;
    }

    private static String centerLine(long center) {
        BlockPos pos = BlockPos.of(center);
        Component line = Component.translatable(LANG_CENTER, pos.getX(), pos.getZ())
            .withStyle(style -> style.withColor(ChatFormatting.GRAY).withItalic(false));
        return Component.Serializer.toJson(line);
    }

    private static boolean hasLine(ItemStack map, String line) {
        ListTag lore = loreList(map, false);
        if (lore == null) return false;
        for (int i = 0; i < lore.size(); i++) {
            if (line.equals(lore.getString(i))) return true;
        }
        return false;
    }

    private static void removeLine(ItemStack map, String line) {
        ListTag lore = loreList(map, false);
        if (lore == null) return;
        for (int i = lore.size() - 1; i >= 0; i--) {
            if (line.equals(lore.getString(i))) lore.remove(i);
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
