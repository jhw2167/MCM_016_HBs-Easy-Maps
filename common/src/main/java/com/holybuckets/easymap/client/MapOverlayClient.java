package com.holybuckets.easymap.client;

import com.holybuckets.easymap.config.ModConfig;
import com.holybuckets.foundation.HBUtil;
import com.holybuckets.foundation.client.ClientEventRegistrar;
import com.holybuckets.easymap.Constants;
import com.holybuckets.foundation.client.overlay.ClientOverlayManager;
import com.holybuckets.foundation.client.overlay.OverlayPosition;
import com.holybuckets.foundation.client.overlay.OverlayPriority;
import com.holybuckets.foundation.event.EventRegistrar;
import com.holybuckets.foundation.event.custom.ClientTickEvent;
import com.holybuckets.foundation.event.custom.PlayerInteractEvent;
import com.holybuckets.foundation.event.custom.TickType;
import com.holybuckets.foundation.player.ManagedPlayer;
import com.holybuckets.foundation.sample.SamplePlayerData;
import com.holybuckets.foundation.structure.StructureAPI;
import com.holybuckets.foundation.structure.StructureInfo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.blay09.mods.balm.api.event.client.DisconnectedFromServerEvent;
import net.blay09.mods.balm.api.event.client.GuiDrawEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Client HUD overlay for pinned maps and compasses
 */
public class MapOverlayClient {

    private static final ResourceLocation MAP_BACKGROUND = new ResourceLocation("textures/map/map_background.png");
    private static final ResourceLocation MAP_ICONS = new ResourceLocation("textures/map/map_icons.png");
    private static final int MARGIN = 2;
    private static final int LINE_GAP = 1;
    private static final int TEXT_COLOR = 0xFFFFFF;
    private static final double STRUCTURE_NAME_RANGE_XZ = 66.0;
    private static final double LARGE_STRUCTURE_NAME_RANGE_XZ = 80.0;
    private static final double STRUCTURE_NAME_RANGE_Y = 32.0;
    private static final int STRUCTURE_DISTANCE_HIDE_BELOW = 16;
    private static final double STRUCTURE_NAME_RANGE = Math.sqrt(
        LARGE_STRUCTURE_NAME_RANGE_XZ * LARGE_STRUCTURE_NAME_RANGE_XZ + STRUCTURE_NAME_RANGE_Y * STRUCTURE_NAME_RANGE_Y);

    private static Integer pinnedMapId = null;
    private static boolean compassPinned = false;

    private MapOverlayClient() {
    }

    private static boolean useClickHandled = false;

    public static void init(ClientEventRegistrar reg) {
        ClientOverlayManager.register(Constants.MOD_ID, OverlayPriority.PRIMARY, MapOverlayClient::drawOverlay, MapOverlayClient::isOverlayVisible);
        reg.registerOnClientTick(TickType.ON_SINGLE_TICK, MapOverlayClient::onClientTick);
        reg.registerOnDisconnectedFromServer(MapOverlayClient::onDisconnected);
        EventRegistrar serverReg = EventRegistrar.getInstance();
        serverReg.registerOnPlayerInteract(PlayerInteractEvent.RightClickInteraction.class, MapOverlayClient::onUseMap);
    }


    //** INPUT **//

    public static void onUseMap(PlayerInteractEvent.RightClickInteraction event)
    {
        if( event.getItemStack()==null || event.getItemStack().isEmpty() ) return;
        if( event.getItemStack().is(Items.MAP) ) return;

        if (useClickHandled) return;
        useClickHandled = true;
        Minecraft mc = Minecraft.getInstance();

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        if (event.getFace() != null && event.getPos() != null) {
            BlockPos pos = event.getPos();
            if (mc.level.getBlockEntity(pos) != null) return;
            if (mc.level.getBlockState(pos).is(Blocks.CARTOGRAPHY_TABLE)) return;
        }

        ItemStack item = player.getMainHandItem();
        if (item.is(Items.COMPASS)) {
            compassPinned = !compassPinned;
        } else if (item.is(Items.FILLED_MAP)) {
            pinnedMapId = (pinnedMapId == null) ? MapItem.getMapId(item) : null;
        }
    }

    private static void onClientTick(ClientTickEvent event) {
        if (!Minecraft.getInstance().options.keyUse.isDown()) useClickHandled = false;
    }

    private static void onDisconnected(DisconnectedFromServerEvent event) {
        pinnedMapId = null;
        compassPinned = false;
        useClickHandled = false;
    }


    private static boolean hasMap(LocalPlayer player) {
        if (player == null) return false;
        return player.getMainHandItem().getItem() instanceof MapItem || player.getOffhandItem().getItem() instanceof MapItem;
    }

    private static boolean hasCompass(LocalPlayer player) {
        if (player == null) return false;
        return player.getMainHandItem().is(Items.COMPASS) || player.getOffhandItem().is(Items.COMPASS);
    }

    //** RENDER **//
    private static boolean isOverlayVisible() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return false;
        return pinnedSavedData(mc) != null || compassPinned || hasCompass(player) || hasMap(player);
    }

    private static MapItemSavedData pinnedSavedData(Minecraft mc) {
        return (pinnedMapId == null) ? null : MapItem.getSavedData(pinnedMapId, mc.level);
    }

    private static void drawOverlay(GuiDrawEvent.Post event, OverlayPosition position) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.options.hideGui || mc.options.renderDebug) return;

        MapItemSavedData data = pinnedSavedData(mc);
        boolean compassActive = compassPinned || hasCompass(player);
        if (data == null && !compassActive && !hasMap(player)) return;

        GuiGraphics g = event.getGuiGraphics();
        boolean right = position.isRight();
        int edgeX = position.edgeX(mc.getWindow().getGuiScaledWidth(), MARGIN);

        int size = ModConfig.getOverlayMapSize();
        float textScale = ModConfig.getOverlayTextScale();
        List<String> lines = buildLines(mc, player, compassActive);
        lines.removeIf(line -> line == null || line.isEmpty());
        int mapHeight = (data == null) ? 0 : size + MARGIN;
        int textHeight = Math.round(lines.size() * (mc.font.lineHeight + LINE_GAP) * textScale);
        int y = position.topY(mc.getWindow().getGuiScaledHeight(), mapHeight + textHeight, MARGIN);

        if (data != null) {
            int x = right ? edgeX - size : edgeX;
            renderMap(g, mc, player, pinnedMapId, data, x, y, size);
            y += mapHeight;
        }

        drawLines(g, mc.font, lines, edgeX, y, right, textScale);
    }

    private static void renderMap(GuiGraphics g, Minecraft mc, LocalPlayer player, int mapId,
                                  MapItemSavedData data, int x, int y, int size) {
        g.blit(MAP_BACKGROUND, x, y, 0.0F, 0.0F, size, size, size, size);

        int inset = Math.max(1, Math.round(size * 7.0F / 142.0F));
        float scale = (size - inset * 2) / 128.0F;

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x + inset, y + inset, 1.0F);
        pose.scale(scale, scale, -1.0F);
        mc.gameRenderer.getMapRenderer().render(pose, g.bufferSource(), mapId, data, false, LightTexture.FULL_BRIGHT);
        g.flush();
        pose.popPose();

        if (!isCarried(player, mapId)) {
        //    renderPlayerMarker(g, player, data, x + inset, y + inset, scale);
        }
    }

    private static boolean isCarried(LocalPlayer player, int mapId) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() instanceof MapItem && Integer.valueOf(mapId).equals(MapItem.getMapId(stack))) return true;
        }
        return false;
    }

    private static void renderPlayerMarker(GuiGraphics g, LocalPlayer player, MapItemSavedData data,
                                           int mapX, int mapY, float scale) {
        if (player.level().dimension() != data.dimension) return;

        int blocksPerPixel = 1 << data.scale;
        float px = Mth.clamp((float) (player.getX() - data.centerX) / blocksPerPixel + 64.0F, 0.0F, 128.0F);
        float pz = Mth.clamp((float) (player.getZ() - data.centerZ) / blocksPerPixel + 64.0F, 0.0F, 128.0F);

        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(mapX + px * scale, mapY + pz * scale, 2.0F);
        pose.scale(scale, scale, 1.0F);
        pose.mulPose(Axis.ZP.rotationDegrees(player.getYRot() + 180.0F));
        g.blit(MAP_ICONS, -4, -4, 0.0F, 0.0F, 8, 8, 128, 128);
        pose.popPose();
    }

    private static List<String> buildLines(Minecraft mc, LocalPlayer player, boolean compassActive) {
        List<String> lines = new ArrayList<>();
        BlockPos pos = player.blockPosition();
        lines.add(biomeName(mc.level.getBiome(pos)));
        lines.add(formatPos(pos));
        lines.add(nearbyStructureName(mc.level, pos));
        if (!compassActive) return lines;

        lines.add("Home: " + formatHome(mc, player));
        Direction dir = player.getDirection();
        String alignment = dir.getName() + ",";
        switch (dir) {
            case NORTH -> alignment += "-Z";
            case SOUTH -> alignment += "+Z";
            case WEST -> alignment += "-X";
            case EAST -> alignment += "+X";
        }
        lines.add("Facing: " + alignment);
        player.getLastDeathLocation().ifPresent(death ->
            lines.add("Last Death: " + formatPos(death.pos()) + dimensionSuffix(player, death.dimension())));
        return lines;
    }

    private static String nearbyStructureName(Level level, BlockPos pos) {
        StructureAPI api = StructureAPI.get(level);
        if (api == null) return "";
        StructureInfo shown = null;
        for (StructureInfo info : api.structuresWithin(pos, STRUCTURE_NAME_RANGE)) {
            BlockPos origin = info.getOrigin();
            if (origin == null) continue;
            if (Math.abs(origin.getY() - pos.getY()) > STRUCTURE_NAME_RANGE_Y) continue;
            boolean large = ModConfig.getInstance().isLargeStructure(info.getStructureLocation());
            double range = large ? LARGE_STRUCTURE_NAME_RANGE_XZ : STRUCTURE_NAME_RANGE_XZ;
            double dx = origin.getX() - pos.getX();
            double dz = origin.getZ() - pos.getZ();
            if (dx*dx + dz*dz > range * range) continue;
            if (large) {
                shown = info;
                break;
            }
            if (shown == null) shown = info;
        }
        return shown == null ? "" : structureLine(shown, pos);
    }

    private static String structureLine(StructureInfo info, BlockPos pos) {
        String name = structureDisplayName(info);
        if (name.isEmpty()) return "";
        BlockPos origin = info.getOrigin();
        double dx = origin.getX() - pos.getX();
        double dy = origin.getY() - pos.getY();
        double dz = origin.getZ() - pos.getZ();
        int blocks = (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
        if (blocks < STRUCTURE_DISTANCE_HIDE_BELOW) return name;
        return name + ", " + blocks + " blocks away";
    }

    private static String structureDisplayName(StructureInfo info) {
        if (info.getStructureConcept() != null) {
            String concept = info.getStructureConcept();
            int stage = info.getCurrentStage();
            return stage < 0 ? concept : concept + ", Stage " + stage;
        }
        ResourceLocation id = info.getId();
        if (id != null) {
            String key = "structure." + id.getNamespace() + "." + id.getPath().replace('/', '.');
            if (I18n.exists(key)) return I18n.get(key);
        }
        String name = info.getCommonName();
        return name == null ? "" : name;
    }

    private static String biomeName(Holder<Biome> biome) {
        String name = HBUtil.LevelUtil.getBiomeSimpleName(biome);
        return name == null ? "" : name;
    }

    private static String formatHome(Minecraft mc, LocalPlayer player) {
        BlockPos spawn = null;
        try {
            ManagedPlayer managed = ManagedPlayer.getManagedPlayer(player);
            SamplePlayerData spd = managed == null ? null : (SamplePlayerData) managed.getSubclass(SamplePlayerData.class);
            spawn = spd == null ? null : spd.getHomePos();
        } catch (Exception ignored) {
        }
        return formatPos(spawn == null ? mc.level.getSharedSpawnPos() : spawn);
    }

    private static String dimensionSuffix(LocalPlayer player, ResourceKey<Level> dimension) {
        if (dimension == null || dimension == player.level().dimension()) return "";
        return " (" + dimension.location().getPath() + ")";
    }

    private static String formatPos(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    private static void drawLines(GuiGraphics g, Font font, List<String> lines, int edgeX, int y,
                                  boolean right, float scale) {
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(edgeX, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        int lineY = 0;
        for (String line : lines) {
            if(line==null || line.isEmpty()) continue;
            int x = right ? -font.width(line) : 0;
            g.drawString(font, line, x, lineY, TEXT_COLOR, true);
            lineY += font.lineHeight + LINE_GAP;
        }
        pose.popPose();
    }
}
