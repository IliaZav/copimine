package me.copimine.defense;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Private audit-only survival movement signal. Off unless explicitly observed. */
public final class MovementAuditModule implements DedicatedServerModInitializer {
    private static final Logger LOG=LoggerFactory.getLogger("CopiMine.Defense");
    private record Session(ServerPlayer player, GroundStrideReview review, ResourceKey<Level> world) {}
    private static final ConcurrentHashMap<UUID,Session> TRACK=new ConcurrentHashMap<>();
    private static boolean enabled;
    private int windowStart, reports;
    @Override public void onInitializeServer() {
        enabled="observe".equals(System.getProperty("copimine.defense.movementAudit"));
        if(!enabled)return;
        ServerPlayConnectionEvents.JOIN.register((handler,pkts,server)->reset(handler.player,server.getTickCount()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->
            TRACK.computeIfPresent(handler.player.getUUID(),(key,s)->s.player()==handler.player?null:s));
        ServerLifecycleEvents.SERVER_STOPPED.register(server->{TRACK.clear();windowStart=0;reports=0;});
        ServerTickEvents.END_SERVER_TICK.register(this::scan);
    }
    private static void reset(ServerPlayer player,int tick) {
        var review=new GroundStrideReview();
        review.reset(tick);
        TRACK.put(player.getUUID(),new Session(player,review,player.level().dimension()));
    }
    public static void onTeleport(ServerPlayer player) {
        if(!enabled || player==null)return;
        var server=player.level().getServer();
        if(server.isSameThread())reset(player,server.getTickCount());
        else TRACK.remove(player.getUUID());
    }
    private void scan(MinecraftServer server) {
        int now=server.getTickCount();
        if(now-windowStart>=1200){windowStart=now;reports=0;}
        boolean timely=server.getAverageTickTimeNanos()<=54_000_000L;
        for(var p:server.getPlayerList().getPlayers()) {
            var s=TRACK.get(p.getUUID());
            if(s==null||s.player()!=p||!s.world().equals(p.level().dimension())) {
                reset(p,now);continue;
            }
            boolean comparable=timely&&comparable(p);
            var position=p.position();
            var observation=new GroundStrideReview.Observation(now,position.x,position.z,comparable,
                comparable?p.getAttributeValue(Attributes.MOVEMENT_SPEED):0);
            if(s.review().sample(observation) && reports<4) {
                reports++;
                LOG.info("COPIMINE_MOVEMENT_REVIEW playerId={} signal=grounded-stride action=none",p.getUUID());
            }
        }
    }
    private static boolean comparable(ServerPlayer p) {
        if(p.hasDisconnected()||p.connection==null||!p.connection.hasClientLoaded()
            || p.connection.latency()<0||p.connection.latency()>125 || !p.isAlive()
            || !AuthModule.isAuthenticated(p) || p.gameMode()!=GameType.SURVIVAL
            || p.permissions().hasPermission(Permissions.COMMANDS_ADMIN)
            || RiftService.get().participant(p)
            || p.getAbilities().mayfly||p.getAbilities().flying||p.isChangingDimension()
            || p.isSleeping()||p.isPassenger()||!p.onGround()||p.isFallFlying()||p.isAutoSpinAttack()
            || p.isInWater()||p.isInLava()||p.onClimbable()||p.hurtTime>0
            || p.hasEffect(MobEffects.SPEED)||p.hasEffect(MobEffects.JUMP_BOOST)||
               p.hasEffect(MobEffects.LEVITATION)||p.hasEffect(MobEffects.DOLPHINS_GRACE))return false;
        var level=p.level();
        var floor=BlockPos.containing(p.getX(),p.getY()-.10,p.getZ());
        if(!level.hasChunkAt(floor))return false;
        var state=level.getBlockState(floor);
        return state.getBlock().getFriction()<=.62f && state.isCollisionShapeFullBlock(level,floor);
    }
}
