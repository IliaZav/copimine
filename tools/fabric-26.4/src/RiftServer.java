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
import me.copimine.fabric.RiftMobs.Ram;
import static net.minecraft.commands.Commands.literal;

/** Isolated operator encounter. No access to Paper, production data or other players. */
public final class RiftServer implements DedicatedServerModInitializer {
    private SiegeCourse siege;
    private Trial trial;
    private RiftMobs.Actor preview;
    private ServerPlayer viewer;
    private int remaining;
    private int preview(ServerPlayer p, boolean echo, int form) {
        if (siege!=null || trial!=null || preview!=null || p.isSpectator()) return 0;
        var level=p.level();
        var at=p.position().add(p.getLookAngle().multiply(1,0,1).normalize().scale(6));
        if(at.distanceToSqr(p.position())<25 || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(at))) return 0;
        RiftMobs.Actor actor=echo ? RiftMobs.ECHO.create(level,EntitySpawnReason.COMMAND)
                : RiftMobs.GUARDIAN.create(level,EntitySpawnReason.COMMAND);
        if(actor==null) return 0;
        actor.snapTo(at,p.getYRot()+180,0);
        actor.setNoAi(true);
        actor.setPermanentlyInvulnerable(true);
        actor.form(echo?p.getId():form);
        if (echo) for (var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,
                EquipmentSlot.FEET,EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND)) {
            actor.setItemSlot(slot,p.getItemBySlot(slot).copy());
            actor.setDropChance(slot,0f);
        }
        if(!level.noCollision(actor)||!level.addFreshEntity(actor))return 0;
        viewer=p;
        preview=actor;
        remaining=600;
        return 1;
    }
    private void stop() {
        if(siege!=null)siege.close();
        siege=null;
        if (trial != null) {
            trial.ram.discard();
            if (!trial.player.hasDisconnected() && ServerPlayNetworking.canSend(trial.player,Protocol.Shock.ID))
                ServerPlayNetworking.send(trial.player,new Protocol.Shock(-1,0,0,0,false));
        }
        trial=null;
        if(preview!=null) preview.discard();
        preview=null;
        viewer=null;
    }
    @Override public void onInitializeServer() {
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment) ->
            dispatcher.register(literal("cmrift")
                .requires(net.minecraft.commands.Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .then(literal("status").executes(c -> {
                    c.getSource().sendSuccess(() -> Component.literal("Fabric 26.4 / " +
                        (siege!=null?"siege "+siege.stage+"/7":preview!=null ? "preview "+remaining : trial == null ? "idle" : "trample tick "+trial.tick)),false);
                    return 1;
                }))
                .then(literal("stop").executes(c -> { stop(); return 1; }))
                .then(literal("echo").executes(c -> preview(c.getSource().getPlayerOrException(),true,0)))
                .then(literal("guardian").then(net.minecraft.commands.Commands.argument("phase",
                        net.minecraft.commands.arguments.IntegerArgument.integer(1,4))
                        .executes(c -> preview(c.getSource().getPlayerOrException(),false,
                            net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"phase")-1))))
                .then(literal("siege").executes(c -> {
                    if(siege!=null || preview!=null || trial!=null)return 0;
                    siege=SiegeCourse.start(c.getSource().getPlayerOrException());
                    if(siege==null)c.getSource().sendFailure(Component.literal("Нужна свободная ровная площадка"));
                    return siege==null?0:1;
                }))
                .then(literal("ram").executes(c -> {
                    var p=c.getSource().getPlayerOrException();
                    if (!ServerPlayNetworking.canSend(p,Protocol.Shock.ID)) {
                        c.getSource().sendFailure(Component.literal("Нужен CopiMine 26.4"));
                        return 0;
                    }
                    if (siege!=null || preview!=null || trial!=null || !p.onGround() || p.isSpectator()) return 0;
                    var level=p.level();
                    var at=p.position().add(p.getLookAngle().multiply(1,0,1).normalize().scale(9));
                    if (at.distanceToSqr(p.position())<64 || !level.hasChunkAt(net.minecraft.core.BlockPos.containing(at))) return 0;
                    var ram=RiftMobs.RAM.create(level,EntitySpawnReason.COMMAND);
                    if (ram==null) return 0;
                    ram.snapTo(at,p.getYRot()+180,0);
                    ram.setNoAi(true);
                    ram.beginStomp(level.getGameTime(),1);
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
            if (entity instanceof Ram && entity.entityTags().contains("copimine.trample.preview")
                    && (trial == null || trial.ram != entity))
                world.getServer().execute(() -> {
                    if (trial == null || trial.ram != entity) entity.discard();
                });
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (preview!=null && (--remaining<=0 || viewer.hasDisconnected() || !viewer.isAlive()
                    || preview.level()!=viewer.level() || !preview.isAlive() || viewer.distanceToSqr(preview)>1600)) stop();
            if (siege!=null && !siege.advance()) stop();
            if (trial!=null && !trial.advance(server)) stop();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> stop());
        ServerLifecycleEvents.SERVER_STARTED.register(server ->
            System.out.println("COPIMINE_RIFT_READY 26.4 training-only"));
    }

    private static final class Trial implements Trample.Output {
        final ServerPlayer player;
        final Ram ram;
        final Trample cast;
        final double floor;
        int tick;
        Trial(ServerPlayer player,Ram ram) {
            this.player=player; this.ram=ram; floor=player.getY();
            cast=new Trample(Set.of(player.getUUID()));
        }
        boolean advance(MinecraftServer server) {
            if (server.getPlayerList().getPlayer(player.getUUID())!=player || !player.isAlive()
                    || player.isSpectator() || !ram.isAlive() || player.level()!=ram.level()
                    || player.distanceToSqr(ram)>40*40 || Math.abs(ram.getY()-floor)>.6) return false;
            if (tick++<RamMotion.WINDUP) {
                if (tick==1) ram.level().playSound(null,ram.blockPosition(),SoundEvents.RAVAGER_ROAR,SoundSource.HOSTILE,1f,.8f);
                return true;
            }
            var direction=player.position().subtract(ram.position()).multiply(1,0,1);
            var step=RamMotion.march(ram.getYRot(),direction.x,direction.z,tick-1,ram.beats());
            ram.setYRot(step.yaw());
            ram.setYBodyRot(step.yaw());
            ram.setYHeadRot(step.yaw());
            var move=new net.minecraft.world.phys.Vec3(step.dx(),0,step.dz());
            var next=ram.getBoundingBox().move(move);
            if (ram.level().noCollision(ram,next) && !ram.level().noCollision(ram,next.move(0,-.1,0)))
                ram.move(MoverType.SELF,move);
            return cast.advance(ram.getX(),ram.getZ(),step.yaw(),List.of(new Trample.Body(player.getUUID(),
                    player.getX(),player.getZ(),player.getY()-floor,player.onGround())),this);
        }
        public void draw(Trample.Front f) {
            var level=player.level();
            if (f.contact()) level.playSound(null,f.x(),floor,f.z(),SoundEvents.RAVAGER_STEP,
                    SoundSource.HOSTILE,1.3f,f.finale()?.5f:.8f);
            if (f.contact()) ServerPlayNetworking.send(player,
                    new Protocol.Shock(level.getGameTime(),f.x(),floor,f.z(),f.finale()));
        }
        public void hit(UUID id,double damage) {
            player.hurtServer(player.level(),ram.damageSources().mobAttack(ram),(float)damage);
        }
    }
}
