package me.copimine.fabric.platform;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

/**
 * R88 SitModule:
 * - Right-click any bottom slab or bottom stair with an empty main hand to sit directly on it.
 * - /sit and /stand available to all authenticated players.
 * - Keeps holdPose(ServerPlayer) and PlayerHubWire.SeatState sync intact.
 */
public final class SitModule implements DedicatedServerModInitializer {
    private static final Map<UUID, Seat> seated = new HashMap<>();

    static final class Seat {
        final ServerPlayer owner;
        final ServerLevel level;
        final Vec3 origin;
        final long seatedAtTick;

        Seat(ServerPlayer owner, ServerLevel level, Vec3 origin, long seatedAtTick) {
            this.owner = owner;
            this.level = level;
            this.origin = origin;
            this.seatedAtTick = seatedAtTick;
        }
    }

    static boolean canSit(ServerPlayer player) {
        return player.isAlive()
            && !player.isSpectator()
            && !player.isPassenger()
            && !player.isSleeping()
            && !player.isFallFlying()
            && !player.isInWater()
            && !player.isShiftKeyDown()
            && fitsGroundedPose(player);
    }

    private static boolean fitsGroundedPose(ServerPlayer player) {
        if (player.onGround()) return true;
        return player.level()
            .getBlockCollisions(player, player.getBoundingBox().move(0.0, -0.055, 0.0))
            .iterator()
            .hasNext();
    }

    public static boolean holdPose(ServerPlayer player) {
        Seat seat = seated.get(player.getUUID());
        return seat != null && seat.owner == player && canKeep(seat, player);
    }

    private static boolean canKeep(Seat seat, ServerPlayer player) {
        RiftService rift = RiftService.get();
        if (player.level() != seat.level) return false;
        if (!player.isAlive()
            || player.isSpectator()
            || player.isPassenger()
            || player.isSleeping()
            || player.isFallFlying()
            || player.isInWater()
            || player.isShiftKeyDown()) {
            return false;
        }
        if (rift != null && rift.active() && rift.participant(player)) {
            return false;
        }
        long age = seat.level.getGameTime() - seat.seatedAtTick;
        if (age <= 10L) {
            return true;
        }
        return fitsGroundedPose(player) && player.position().distanceToSqr(seat.origin) <= 0.16;
    }

    private static void sendSeat(ServerPlayer player, boolean value) {
        if (player.connection != null
            && !player.hasDisconnected()
            && ServerPlayNetworking.canSend(player, PlayerHubWire.SeatState.ID)) {
            ServerPlayNetworking.send(player, new PlayerHubWire.SeatState(value));
        }
    }

    static boolean seated(ServerPlayer player) {
        Seat seat = seated.get(player.getUUID());
        return seat != null && seat.owner == player;
    }

    static boolean sit(ServerPlayer player) {
        if (!canSit(player) || seated(player)) {
            return false;
        }
        return engageSeat(player, player.position());
    }

    static boolean sitOnBlock(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
        if (seated(player)) {
            stand(player);
        }
        if (!player.isAlive()
            || player.isSpectator()
            || player.isPassenger()
            || player.isSleeping()
            || player.isFallFlying()
            || player.isInWater()
            || player.isShiftKeyDown()) {
            return false;
        }
        RiftService rift = RiftService.get();
        if (rift != null && rift.active() && rift.participant(player)) {
            return false;
        }
        if (!AuthModule.isAuthenticated(player)) {
            return false;
        }
        // Require clear headroom above the slab/stair
        BlockPos above1 = pos.above();
        BlockPos above2 = above1.above();
        if (!level.getBlockState(above1).getCollisionShape(level, above1).isEmpty()
            || !level.getBlockState(above2).getCollisionShape(level, above2).isEmpty()) {
            return false;
        }
        double seatY = pos.getY() + 0.50;
        double seatX = pos.getX() + 0.5;
        double seatZ = pos.getZ() + 0.5;
        float yaw = player.getYRot();
        if (state.getBlock() instanceof StairBlock && state.hasProperty(StairBlock.FACING)) {
            // Face outward from the stair backrest and clear the 0.3 half-width collision box
            Direction out = state.getValue(StairBlock.FACING).getOpposite();
            yaw = out.toYRot();
            seatX += out.getStepX() * 0.31;
            seatZ += out.getStepZ() * 0.31;
        }
        Vec3 seatPos = new Vec3(seatX, seatY, seatZ);
        player.connection.teleport(seatX, seatY, seatZ, yaw, Math.clamp(player.getXRot(), -65.0f, 65.0f));
        player.setPos(seatX, seatY, seatZ);
        player.setDeltaMovement(Vec3.ZERO);
        return engageSeat(player, seatPos);
    }

    private static boolean engageSeat(ServerPlayer player, Vec3 origin) {
        player.setPose(Pose.SITTING);
        player.setDeltaMovement(0.0, Math.min(0.0, player.getDeltaMovement().y), 0.0);
        ServerLevel level = player.level();
        seated.put(player.getUUID(), new Seat(player, level, origin, level.getGameTime()));
        sendSeat(player, true);
        player.sendSystemMessage(Component.literal("Вы присели. Нажмите Shift, чтобы встать."));
        return true;
    }

    static boolean stand(ServerPlayer player) {
        if (!seated(player)) {
            return false;
        }
        seated.remove(player.getUUID());
        restore(player);
        sendSeat(player, false);
        player.sendSystemMessage(Component.literal("Вы встали."));
        return true;
    }

    private static void restore(ServerPlayer player) {
        if (player.isAlive() && !player.isSpectator() && player.getPose() == Pose.SITTING) {
            player.setPose(Pose.STANDING);
        }
    }

    private static boolean isSittableSlabOrStair(BlockState state) {
        if (state.getBlock() instanceof SlabBlock) {
            return state.hasProperty(SlabBlock.TYPE) && state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
        }
        if (state.getBlock() instanceof StairBlock) {
            return state.hasProperty(StairBlock.HALF) && state.getValue(StairBlock.HALF) == Half.BOTTOM;
        }
        return false;
    }

    @Override
    public void onInitializeServer() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("sit").executes(ctx -> {
                ServerPlayer player = ctx.getSource().getPlayerOrException();
                return sit(player) ? 1 : 0;
            }));
            dispatcher.register(Commands.literal("stand").executes(ctx -> {
                ServerPlayer player = ctx.getSource().getPlayerOrException();
                return stand(player) ? 1 : 0;
            }));
        });

        // Right-clicking a bottom slab or stair with an empty main hand sits the player on it.
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            if (sp.isShiftKeyDown() || !sp.getMainHandItem().isEmpty()) {
                return InteractionResult.PASS;
            }
            if (hitResult.getDirection() == Direction.DOWN) {
                return InteractionResult.PASS;
            }
            BlockPos pos = hitResult.getBlockPos();
            if (sp.position().distanceToSqr(Vec3.atCenterOf(pos)) > 12.25) {
                return InteractionResult.PASS;
            }
            BlockState state = world.getBlockState(pos);
            if (!isSittableSlabOrStair(state)) {
                return InteractionResult.PASS;
            }
            if (sitOnBlock(sp, (ServerLevel) world, pos, state)) {
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (seated.isEmpty()) return;
            Iterator<Map.Entry<UUID, Seat>> it = seated.entrySet().iterator();
            while (it.hasNext()) {
                Seat seat = it.next().getValue();
                ServerPlayer owner = seat.owner;
                if (owner == null || owner.hasDisconnected() || !canKeep(seat, owner)) {
                    it.remove();
                    if (owner != null) {
                        restore(owner);
                        sendSeat(owner, false);
                    }
                } else if (owner.getPose() != Pose.SITTING) {
                    owner.setPose(Pose.SITTING);
                }
            }
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, taken, blocked) -> {
            if (entity instanceof ServerPlayer sp && taken > 0.0f && seated(sp)) {
                stand(sp);
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer sp = handler.getPlayer();
            if (sp != null) {
                seated.remove(sp.getUUID());
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> seated.clear());
    }
}
