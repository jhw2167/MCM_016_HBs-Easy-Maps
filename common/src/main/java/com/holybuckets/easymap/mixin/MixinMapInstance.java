package com.holybuckets.easymap.mixin;

import com.holybuckets.easymap.core.MapIcons;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.MapRenderer;

import java.util.ArrayList;
import java.util.List;

/**
 * Mixin is mostly reproduced vanilla icon draw code
 * so custom icons can be drawn using rotation encoding from MapIcons
 */
@Mixin(targets = "net.minecraft.client.gui.MapRenderer$MapInstance")
public abstract class MixinMapInstance {

    @Unique
    private static final RenderType EASYMAP_ICONS = RenderType.text(MapIcons.ICON_SHEET);

    @Unique
    private static final int EASYMAP_Z_BASE = 64;

    @Shadow
    private MapItemSavedData data;

    @Redirect(method = "draw", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/saveddata/maps/MapItemSavedData;getDecorations()Ljava/lang/Iterable;"))
    private Iterable<MapDecoration> skipIconDecorations(MapItemSavedData mapData) {
        List<MapDecoration> vanilla = new ArrayList<>();
        for (MapDecoration decoration : mapData.getDecorations()) {
            if (!MapIcons.isIconType(decoration.getType())) vanilla.add(decoration);
        }
        return vanilla;
    }

    @Inject(method = "draw", at = @At("TAIL"))
    private void drawIconDecorations(PoseStack poseStack, MultiBufferSource buffer, boolean active,
                                             int packedLight, CallbackInfo ci) {
        int k = EASYMAP_Z_BASE;
        for (MapDecoration decoration : this.data.getDecorations()) {
            int index = MapIcons.sheetIndex(decoration);
            if (index < 0) continue;

            float u0 = (float) (index % MapIcons.SHEET_COLUMNS) / MapIcons.SHEET_COLUMNS;
            float v0 = (float) (index / MapIcons.SHEET_COLUMNS) / MapIcons.SHEET_COLUMNS;
            float u1 = u0 + 1.0F / MapIcons.SHEET_COLUMNS;
            float v1 = v0 + 1.0F / MapIcons.SHEET_COLUMNS;

            poseStack.pushPose();
            poseStack.translate(decoration.getX() / 2.0F + 64.0F, decoration.getY() / 2.0F + 64.0F, -0.02F);
            poseStack.scale(4.0F, 4.0F, 3.0F);
            poseStack.translate(-0.125F, 0.125F, 0.0F);

            Matrix4f matrix = poseStack.last().pose();
            float z = k * -0.001F;
            VertexConsumer consumer = buffer.getBuffer(EASYMAP_ICONS);
            consumer.vertex(matrix, -1.0F, 1.0F, z).color(255, 255, 255, 255).uv(u0, v0).uv2(packedLight).endVertex();
            consumer.vertex(matrix, 1.0F, 1.0F, z).color(255, 255, 255, 255).uv(u1, v0).uv2(packedLight).endVertex();
            consumer.vertex(matrix, 1.0F, -1.0F, z).color(255, 255, 255, 255).uv(u1, v1).uv2(packedLight).endVertex();
            consumer.vertex(matrix, -1.0F, -1.0F, z).color(255, 255, 255, 255).uv(u0, v1).uv2(packedLight).endVertex();
            poseStack.popPose();
            k++;
        }
    }
}
