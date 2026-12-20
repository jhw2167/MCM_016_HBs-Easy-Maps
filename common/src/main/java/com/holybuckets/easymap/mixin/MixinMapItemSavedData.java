package com.holybuckets.easymap.mixin;

import com.holybuckets.easymap.core.StructureCartographyManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

/**
 * Quick mixin keeps the player symbol an arrow when he is on the edge of the map
 * always hated the little dot that doesnt tell you where you're going
 */
@Mixin(MapItemSavedData.class)
public abstract class MixinMapItemSavedData {

    @Shadow
    @Final
    private boolean unlimitedTracking;

    @Shadow
    private void addDecoration(MapDecoration.Type type, @Nullable LevelAccessor level, String id,
                               double x, double z, double rot, @Nullable Component name) {
        throw new AssertionError();
    }

    @Inject(method = "addDecoration", at = @At("HEAD"), cancellable = true)
    private void keepPlayerArrowOnEdge(MapDecoration.Type type, @Nullable LevelAccessor level, String id,
                                               double x, double z, double rot, @Nullable Component name,
                                               CallbackInfo ci) {
        if (type != MapDecoration.Type.PLAYER) return;

        MapItemSavedData self = (MapItemSavedData) (Object) this;
        Vec3 clamped = StructureCartographyManager.clampPlayerPositionInMapRange(self, this.unlimitedTracking, x, z);
        if (clamped == null) return;

        ci.cancel();
        this.addDecoration(type, level, id, clamped.x, clamped.z, rot, name);
    }
}
