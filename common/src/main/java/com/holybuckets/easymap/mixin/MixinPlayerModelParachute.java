package com.holybuckets.easymap.mixin;

import com.holybuckets.easymap.core.ParachuteManager;
import com.holybuckets.foundation.HBUtil;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class MixinPlayerModelParachute {

    private static final float HANG_X_ROT = (float) Math.PI;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void hangFromParachute(LivingEntity entity, float limbSwing, float limbSwingAmount,
                                           float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (!(entity instanceof Player player)) return;
        if (!ParachuteManager.isActiveOnClient(HBUtil.PlayerUtil.getId(player))) return;

        PlayerModel<?> model = (PlayerModel<?>) (Object) this;
        raiseArm(model.rightArm, model.rightSleeve);
        raiseArm(model.leftArm, model.leftSleeve);
    }

    private static void raiseArm(ModelPart arm, ModelPart sleeve) {
        arm.xRot = HANG_X_ROT;
        arm.yRot = 0.0F;
        arm.zRot = 0.0F;
        sleeve.copyFrom(arm);
    }
}
