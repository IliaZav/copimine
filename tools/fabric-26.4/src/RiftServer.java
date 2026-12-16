package me.copimine.fabric;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Ravager;
import static net.minecraft.commands.Commands.literal;

/** Isolated operator encounter. No access to Paper, production data or other players. */
public final class RiftServer implements DedicatedServerModInitializer {
    private Trial trial;
    private void stop() {
        if (trial != null) {
            trial.ram.discard();
            if (!trial.player.hasDisconnected() && ServerPlayNetworking.canSend(trial.player,Protocol.Shock.ID))
                ServerPlayNetworking.send(trial.player,new Protocol.Shock(-1,0,0,0,false));
        }
        trial=null;
    }
    @Override public void onInitializeServer() {
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment) ->
            dispatcher.register(literal("cmrift")
                .requires(s -> s.permissions().hasPermission(Permissions.COMMANDS_ADMIN))
                .then(literal("status").executes(c -> {
                    c.getSource().sendSuccess(() -> Component.literal("Fabric 26.4 / " +
                        (trial == null ? "idle" : "trample tick "+trial.tick)),false);
                    return 1;
                }))
                .then(literal("stop").executes(c -> { stop(); return 1; }))
                .then(literal("ram").executes(c -> {
                    var p=c.getSource().getPlayerOrException();
                    if (!ServerPlayNetworking.canSend(p,Protocol.Shock.ID)) {
                        c.getSource().sendFailure(Component.literal("Нужен CopiMine 26.4"));
                        return 0;
                    }
                    if (trial!=null || !p.onGround() || p.isSpectator()) return 0;
                    var level=p.level();
                    var at=p.position().add(p.getLookAngle().multiply(1,0,1).normalize().scale(9));
                    if (at.distanceToSqr(p.position())<64 || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(at))) return 0;
                    var ram=EntityTypes.RAVAGER.create(level,EntitySpawnReason.COMMAND);
                    if (ram==null) return 0;
                    ram.snapTo(at,p.getYRot()+180,0);
                    ram.setNoAi(true);
                    ram.setPermanentlyInvulnerable(true);
                    ram.setSilent(true);

                    if (!level.noCollision(ram) || level.noCollision(ram,ram.getBoundingBox().move(0,-.1,0))
                            || !level.addFreshEntity(ram)) {
                        c.getSource().sendFailure(Component.literal("Нужна ровная площадка перед игроком"));
                        return 0;
                    }
                    trial=new Trial(p,ram); ram.addTag("copimine.trample.preview");
                    return 1;
                }))));
        ServerEntityEvents.ENTITY_LOAD.register((entity,world) -> {
            if (entity instanceof Ravager && entity.entityTags().contains("copimine.trample.preview")
                    && (trial == null || trial.ram != entity))
                world.getServer().execute(() -> {
                    if (trial == null || trial.ram != entity) entity.discard();
                });
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (trial!=null && !trial.advance(server)) stop();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> stop());
        ServerLifecycleEvents.SERVER_STARTED.register(server ->
            System.out.println("COPIMINE_RIFT_READY 26.4 training-only"));
    }

    private static final class Trial implements Trample.Output {
        final ServerPlayer player;
        final Ravager ram;
        final Trample cast;
        final double floor;
        int tick;
        Trial(ServerPlayer player,Ravager ram) {
            this.player=player; this.ram=ram; floor=player.getY();
            cast=new Trample(Set.of(player.getUUID()));
        }
        boolean advance(MinecraftServer server) {
            if (server.getPlayerList().getPlayer(player.getUUID())!=player || !player.isAlive()
                    || player.isSpectator() || !ram.isAlive() || player.level()!=ram.level()
                    || player.distanceToSqr(ram)>40*40 || Math.abs(ram.getY()-floor)>.6) return false;
            if (tick++<20) {
                if (tick==1) ram.level().playSound(null,ram.blockPosition(),SoundEvents.RAVAGER_ROAR,SoundSource.HOSTILE,1f,.8f);
                return true;
            }
            var direction=player.position().subtract(ram.position()).multiply(1,0,1);
            if (direction.lengthSqr()>9) {
                var step=direction.normalize().scale(.12);
                ram.setYRot((float)Math.toDegrees(Math.atan2(-step.x,step.z)));
                ram.setYBodyRot(ram.getYRot());
                ram.move(MoverType.SELF,step);
            }
            return cast.advance(ram.getX(),ram.getZ(),List.of(new Trample.Body(player.getUUID(),
                    player.getX(),player.getZ(),player.getY()-floor,player.onGround())),this);
        }
        public void draw(Trample.Front f) {
            var level=player.level();
            if (f.contact()) level.playSound(null,ram.blockPosition(),SoundEvents.RAVAGER_STEP,
                    SoundSource.HOSTILE,1.3f,f.finale()?.5f:.8f);
            if (f.contact()) ServerPlayNetworking.send(player,
                    new Protocol.Shock(level.getGameTime(),f.x(),floor,f.z(),f.finale()));
        }
        public void hit(UUID id,double damage) {
            player.hurtServer(player.level(),ram.damageSources().mobAttack(ram),(float)damage);
        }
    }
}
