package com.holybuckets.easymap.client;

import com.holybuckets.easymap.core.ParachuteManager;
import com.holybuckets.easymap.item.ModItems;
import com.holybuckets.foundation.HBUtil;
import com.holybuckets.foundation.client.ClientEventRegistrar;
import com.holybuckets.foundation.event.custom.RenderLevelEvent;
import com.holybuckets.foundation.event.custom.SimpleMessageEvent;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.blay09.mods.balm.api.event.client.DisconnectedFromServerEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public class ParachuteRenderer {

    private static final float CANOPY_HEIGHT = 1.9F;
    private static final float CANOPY_SCALE = 3.0F;

    private ParachuteRenderer() {
    }

    public static void init(ClientEventRegistrar reg) {
        reg.registerOnRenderLevel(RenderLevelEvent.RenderStage.AFTER_PARTICLES, ParachuteRenderer::onRenderLevel);
        reg.registerOnSimpleMessage(ParachuteManager.MSG_ID, ParachuteRenderer::onParachuteMessage);
        reg.registerOnDisconnectedFromServer(ParachuteRenderer::onDisconnected);
    }

    private static void onParachuteMessage(SimpleMessageEvent event) {
        ParachuteManager.onClientMessage(event);
    }

    private static void onDisconnected(DisconnectedFromServerEvent event) {
        ParachuteManager.clearClient();
    }

    private static void onRenderLevel(RenderLevelEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || ModItems.wheatParachute == null) return;

        ItemStack canopy = null;
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        float partialTick = event.getPartialTick();
        boolean drew = false;

        for (AbstractClientPlayer player : mc.level.players())
        {
            if(player == null || !ParachuteManager.isActiveOnClient(HBUtil.PlayerUtil.getId(player)))
                return;

            if (canopy == null) canopy = new ItemStack(ModItems.wheatParachute.get());

            double x = Mth.lerp(partialTick, player.xo, player.getX());
            double y = Mth.lerp(partialTick, player.yo, player.getY());
            double z = Mth.lerp(partialTick, player.zo, player.getZ());
            float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(x, y + CANOPY_HEIGHT, z));

            pose.pushPose();
            pose.translate(x - camera.x, y - camera.y + CANOPY_HEIGHT, z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
            pose.scale(CANOPY_SCALE, CANOPY_SCALE, CANOPY_SCALE);
            mc.getItemRenderer().renderStatic(canopy, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                pose, buffers, mc.level, player.getId());
            pose.popPose();
            drew = true;
        }

        if (drew) buffers.endBatch();
    }
}
