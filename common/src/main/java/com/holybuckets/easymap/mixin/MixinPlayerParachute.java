package com.holybuckets.easymap.mixin;

import com.holybuckets.easymap.core.ParachuteManager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class MixinPlayerParachute {

    @Inject(method = "tick", at = @At("TAIL"))
    private void tickParachute(CallbackInfo ci) {
        ParachuteManager.tick((Player) (Object) this);
    }
}
