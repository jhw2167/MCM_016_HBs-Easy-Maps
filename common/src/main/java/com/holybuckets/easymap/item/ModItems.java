package com.holybuckets.easymap.item;


import com.holybuckets.easymap.Constants;
import com.holybuckets.foundation.item.FoundationCreativeTab;
import net.blay09.mods.balm.api.DeferredObject;
import net.blay09.mods.balm.api.item.BalmItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

public class ModItems {

    public static final ResourceLocation EASYMAP_TAB = id(Constants.MOD_ID);
    public static final int PARACHUTE_STACK_SIZE = 16;

    public static DeferredObject<CreativeModeTab> creativeModeTab;
    public static DeferredObject<Item> wheatParachute;

    public static void initialize(BalmItems items) {
        //creativeModeTab = items.registerCreativeModeTab(() -> new ItemStack(wheatParachute.get()), EASYMAP_TAB);
        wheatParachute = items.registerItem(
            rl -> new WheatParachuteItem(items.itemProperties().stacksTo(PARACHUTE_STACK_SIZE)),
            id("wheat_parachute"),
            EASYMAP_TAB);

        FoundationCreativeTab.register(Constants.MOD_ID, Constants.MOD_NUM, () -> new ItemLike[] { wheatParachute.get() });
    }

    private static ResourceLocation id(String name) {
        return new ResourceLocation(Constants.MOD_ID, name);
    }

}
