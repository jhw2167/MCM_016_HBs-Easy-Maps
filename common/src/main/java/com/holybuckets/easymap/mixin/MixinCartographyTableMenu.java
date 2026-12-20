package com.holybuckets.easymap.mixin;

import com.holybuckets.easymap.core.MapRevealerManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CartographyTableMenu.class)
public abstract class MixinCartographyTableMenu {

    @Shadow
    @Final
    public Container container;

    @Shadow
    @Final
    private ResultContainer resultContainer;

    @Shadow
    @Final
    private ContainerLevelAccess access;

    @Unique
    private Player easymapPlayer;

    @Inject(method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/inventory/ContainerLevelAccess;)V", at = @At("TAIL"))
    private void easymapCapturePlayer(int containerId, Inventory inventory, ContainerLevelAccess levelAccess, CallbackInfo ci) {
        this.easymapPlayer = inventory.player;
    }

    @Inject(method = "slotsChanged", at = @At("TAIL"))
    private void easymapRevealLoneMap(Container changed, CallbackInfo ci) {
        ItemStack map = this.container.getItem(0);
        if (map.isEmpty() || !this.container.getItem(1).isEmpty()) return;

        this.access.execute((level, pos) -> {
            if (!(level instanceof ServerLevel serverLevel)) return;
            ServerPlayer player = (this.easymapPlayer instanceof ServerPlayer serverPlayer) ? serverPlayer : null;
            ItemStack result = MapRevealerManager.createRevealedMap(serverLevel, player, pos, map);
            if (result.isEmpty()) return;
            this.resultContainer.setItem(2, result);
            ((AbstractContainerMenu) (Object) this).broadcastChanges();
        });
    }
}
