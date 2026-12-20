package com.holybuckets.easymap.core;

import com.holybuckets.easymap.Constants;
import com.holybuckets.foundation.HBUtil;
import com.holybuckets.foundation.event.EventRegistrar;
import com.holybuckets.foundation.event.custom.ClientInputEvent;
import com.holybuckets.foundation.event.custom.PlayerInteractEvent;
import com.holybuckets.foundation.event.custom.SimpleMessageEvent;
import com.holybuckets.foundation.networking.SimpleStringMessage;
import com.mojang.blaze3d.platform.InputConstants;
import net.blay09.mods.balm.api.event.server.ServerStoppedEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ParachuteManager {

    public static final String MSG_ID = Constants.MOD_ID + ":parachute";

    private static final double MAX_FALL_SPEED = -0.12D;
    private static final double FORWARD_PUSH = 0.03D;
    private static final double MAX_HORIZONTAL_SPEED = 0.45D;

    private static final Set<String> ACTIVE_SERVER = ConcurrentHashMap.newKeySet();
    private static final Set<String> ACTIVE_CLIENT = ConcurrentHashMap.newKeySet();

    private ParachuteManager() {
    }

    public static void init(EventRegistrar reg) {
        reg.registerOnClientInput(ParachuteManager::onPlayerRightClick);
        reg.registerOnServerStopped(ParachuteManager::onServerStopped);
    }

    private static String getId(Player player) {
        return HBUtil.PlayerUtil.getId(player);
    }

    private static Set<String> active(Player player) {
        return player.level().isClientSide() ? ACTIVE_CLIENT : ACTIVE_SERVER;
    }

    public static boolean isActive(Player player) {
        return player != null && active(player).contains(getId(player));
    }

    public static boolean isActiveOnClient(String id) {
        return ACTIVE_CLIENT.contains(id);
    }

    public static boolean canDeploy(Player player) {
        if (player == null || isActive(player)) return false;
        return !hasLanded(player) && player.getDeltaMovement().y < 0.0D;
    }

    public static void deploy(Player player) {
        active(player).add(getId(player));
        player.fallDistance = 0.0F;
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.level().playSound(null, serverPlayer.blockPosition(), SoundEvents.WOOL_PLACE,
                SoundSource.PLAYERS, 1.0F, 0.8F);
            broadcast(serverPlayer, true);
        }
    }


    private static void onPlayerRightClick(ClientInputEvent event)
    {
        if(!(event.getLegacyKeyCode()==InputConstants.MOUSE_BUTTON_RIGHT)) return;

        Player player = event.getPlayer();
        if(!isActive(player)) return;
        active(player).remove(getId(player));
        broadcast((ServerPlayer) player, false);
    }

    /**
     * Player tick hook instead of event subscription because its just more straightforward
     * @param player
     */
    public static void tick(Player player) {
        if (!isActive(player)) return;

        if (hasLanded(player)) {
            active(player).remove(getId(player));
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.level().playSound(null, serverPlayer.blockPosition(), SoundEvents.ITEM_BREAK,
                    SoundSource.PLAYERS, 1.0F, 1.0F);
                broadcast(serverPlayer, false);
            }
            return;
        }

        player.fallDistance = 0.0F;
        if (player.level().isClientSide() && player.isLocalPlayer()) glide(player);
    }

    private static boolean hasLanded(Player player) {
        return !player.isAlive()
            || player.onGround()
            || player.isInWater()
            || player.isInLava()
            || player.isFallFlying()
            || player.isPassenger()
            || player.getAbilities().flying;
    }

    private static void glide(Player player) {
        Vec3 motion = player.getDeltaMovement();
        Vec3 look = player.getLookAngle();
        Vec3 forward = new Vec3(look.x, 0.0D, look.z);
        if (forward.lengthSqr() > 1.0E-4D) forward = forward.normalize().scale(FORWARD_PUSH);
        else forward = Vec3.ZERO;

        double horizontalX = motion.x + forward.x;
        double horizontalZ = motion.z + forward.z;
        double horizontal = Math.sqrt(horizontalX * horizontalX + horizontalZ * horizontalZ);
        if (horizontal > MAX_HORIZONTAL_SPEED) {
            double factor = MAX_HORIZONTAL_SPEED / horizontal;
            horizontalX *= factor;
            horizontalZ *= factor;
        }
        player.setDeltaMovement(horizontalX, Math.max(motion.y, MAX_FALL_SPEED), horizontalZ);
    }

    private static void broadcast(ServerPlayer player, boolean deployed) {
        SimpleStringMessage.createAndFire(player, MSG_ID, getId(player) + "," + (deployed ? 1 : 0));;
    }

    public static void onClientMessage(SimpleMessageEvent event) {
        String[] parts = event.getContent().split(",");
        if (parts.length < 2) return;
        try {
            if ("1".equals(parts[1])) ACTIVE_CLIENT.add(parts[0]);
            else ACTIVE_CLIENT.remove(parts[0]);
        } catch (IllegalArgumentException ignored) {
        }
    }

    public static void clearClient() {
        ACTIVE_CLIENT.clear();
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE_SERVER.clear();
    }
}
