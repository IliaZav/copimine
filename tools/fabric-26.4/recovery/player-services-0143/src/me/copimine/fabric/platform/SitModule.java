package me.copimine.fabric.platform;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.api.DedicatedServerModInitializer;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import static net.minecraft.commands.Commands.hasPermission;
import static net.minecraft.commands.Commands.literal;

/** Server-owned pose; stand on Shift, approved damage, movement, or lost floor. */
public final class SitModule implements DedicatedServerModInitializer {
    private record Seat(ServerPlayer owner, ServerLevel level, Vec3 origin) {}
    private static final Map<UUID, Seat> seated = new HashMap<>();

    static boolean canSit(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && !p.isPassenger() && !p.isSleeping()
            && !p.isFallFlying() && !p.isInWater() && !p.isShiftKeyDown() && fitsGroundedPose(p);
    }

    private static boolean fitsGroundedPose(ServerPlayer p){
        return p.onGround() || p.level().getBlockCollisions(p,p.getBoundingBox().move(0,-.055,0)).iterator().hasNext();
    }

    /** Called before the vanilla local desired-pose routine resets non-passenger players to STANDING. */
    public static boolean holdPose(ServerPlayer p) {
        Seat s=seated.get(p.getUUID());
        return s!=null && s.owner==p && canKeep(s,p);
    }

    private static boolean canKeep(Seat seat,ServerPlayer p){
        var rift=RiftService.get();
        return p.level()==seat.level && canSit(p) && p.position().distanceToSqr(seat.origin)<=.20*.20
            && !(rift.active() && rift.participant(p));
    }

    private static void sendSeat(ServerPlayer p, boolean on){
        if(p.connection!=null&&!p.hasDisconnected()&&ServerPlayNetworking.canSend(p,PlayerHubWire.SeatState.ID))
            ServerPlayNetworking.send(p,new PlayerHubWire.SeatState(on));
    }

    static boolean seated(ServerPlayer p) {
        Seat s = seated.get(p.getUUID());
        return s != null && s.owner == p;
    }

    static boolean sit(ServerPlayer p) {
        if (!canSit(p) || seated(p)) return false;
        p.setPose(Pose.SITTING);
        p.setDeltaMovement(0,Math.min(0,p.getDeltaMovement().y),0);
        seated.put(p.getUUID(),new Seat(p,p.level(),p.position()));
        sendSeat(p,true);
        p.sendSystemMessage(Component.literal("Вы присели. Нажмите Shift, чтобы встать."));
        return true;
    }

    static boolean stand(ServerPlayer p) {
        if (!seated(p)) return false;
        seated.remove(p.getUUID());
        restore(p);
        sendSeat(p,false);
        p.sendSystemMessage(Component.literal("Вы встали."));
        return true;
    }

    private static void restore(ServerPlayer p) {
        if(p.isAlive() && !p.isSpectator() && p.getPose() == Pose.SITTING) p.setPose(Pose.STANDING);
    }

    @Override public void onInitializeServer(){
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            java.util.function.Predicate<CommandSourceStack> admin=hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN));
            dispatcher.register(literal("sit").requires(admin).executes(c->sit(c.getSource().getPlayerOrException()) ? 1 : 0));
            dispatcher.register(literal("stand").requires(admin).executes(c->stand(c.getSource().getPlayerOrException()) ? 1 : 0));
        });
        ServerTickEvents.END_SERVER_TICK.register(server->{
            var iterator=seated.entrySet().iterator();
            while(iterator.hasNext()){
                var entry=iterator.next();
                var seat=entry.getValue();
                var p=server.getPlayerList().getPlayer(entry.getKey());
                if(p!=seat.owner || !canKeep(seat,p)){
                    if(p==seat.owner){restore(p);sendSeat(p,false);}
                    iterator.remove();
                    continue;
                }
                p.setPose(Pose.SITTING);
                p.setDeltaMovement(0,Math.min(0,p.getDeltaMovement().y),0);
            }
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked)->{
            if (entity instanceof ServerPlayer p && seated(p) && damage > 0) { seated.remove(p.getUUID()); restore(p); sendSeat(p,false); }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{
            if(seated(handler.player))seated.remove(handler.player.getUUID());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server->seated.clear());
    }
}
