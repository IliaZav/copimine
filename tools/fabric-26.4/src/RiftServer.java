package me.copimine.fabric;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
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
import me.copimine.fabric.event.RiftService;
import static net.minecraft.commands.Commands.literal;
import static net.minecraft.commands.Commands.argument;

/** Operator surface. Every state change is authorized and executed on the server. */
public final class RiftServer implements DedicatedServerModInitializer {
    private Trial trial;
    private RiftMobs.Actor preview;
    private final List<UUID> previewIds=new ArrayList<>();
    private ServerPlayer viewer;
    private MinecraftServer server;
    private int remaining;

    private int preview(ServerPlayer p, boolean echo, int form) {
        if (trial!=null || preview!=null || p.isSpectator()) return 0;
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
        actor.addTag("copimine.preview");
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
    private int previewGuardian(ServerPlayer p,int cast){
        if(trial!=null||preview!=null||p.isSpectator())return 0;
        var level=p.level();
        var at=p.position().add(p.getLookAngle().multiply(1,0,1).normalize().scale(6));
        if(at.distanceToSqr(p.position())<25||!level.hasChunkAt(net.minecraft.core.BlockPos.containing(at)))return 0;
        var actor=RiftMobs.GUARDIAN.create(level,EntitySpawnReason.COMMAND);
        if(actor==null)return 0;
        actor.snapTo(at,p.getYRot()+180,0);actor.setNoAi(true);actor.setPermanentlyInvulnerable(true);
        actor.form(3);actor.cast(cast,200);actor.addTag("copimine.preview");
        if(!level.noCollision(actor)||!level.addFreshEntity(actor))return 0;
        viewer=p;preview=actor;remaining=600;return 1;
    }
    private void stop() {
        if (trial != null) {
            trial.ram.discard();
            if (!trial.player.hasDisconnected() && ServerPlayNetworking.canSend(trial.player,Protocol.Shock.ID))
                ServerPlayNetworking.send(trial.player,new Protocol.Shock(-1,0,0,0,false));
        }
        trial=null;
        if(preview!=null) preview.discard();
        preview=null;
        viewer=null;
        if(!previewIds.isEmpty()){
            var world=server==null?null:server.overworld();
            for(var id:previewIds){var e=world==null?null:world.getEntity(id);if(e!=null)e.discard();}
            previewIds.clear();
        }
    }
    @Override public void onInitializeServer() {
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((w,p,pos,state,block)->
                !(w instanceof net.minecraft.server.level.ServerLevel level)||!RiftService.get().eventBlock(level,pos));
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register(
                (entity,source)->{
                    if(entity instanceof ServerPlayer player){
                        RiftService.get().recordParticipantDeath(player);
                        return;
                    }
                    RiftService.get().waveActorDefeated(entity,source);
                    RiftService.get().recordDeath(entity,source);
                });
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((entity,source,base,actual,blocked)->{
            if(actual>0 && !blocked && entity instanceof ServerPlayer player)
                RiftService.get().interruptChargeDelivery(player);
        });
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity,source,amount)->{
            var direct=source.getDirectEntity();
            if(direct instanceof net.minecraft.world.entity.projectile.arrow.Arrow arrow){
                boolean echo=arrow.entityTags().contains("copimine.echo");
                if(echo || arrow.entityTags().contains("copimine.trial_arrow")){
                    return entity instanceof ServerPlayer player && RiftService.get().trialArrowAllowed(arrow,player,echo);
                }
            }
            return true;
        });
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment) ->
            dispatcher.register(literal("cmrift")
                .requires(net.minecraft.commands.Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .executes(c->{c.getSource().sendSuccess(()->Component.literal(RiftService.get().statusLine()),false);return 1;})
                .then(literal("status").executes(c->{c.getSource().sendSuccess(()->Component.literal(RiftService.get().statusLine()),false);return 1;}))
                .then(literal("music").then(net.minecraft.commands.Commands.argument("track",
                        net.minecraft.commands.arguments.StringArgument.word())
                    .executes(c->RiftService.get().music(c.getSource().getPlayerOrException(),
                        net.minecraft.commands.arguments.StringArgument.getString(c,"track")))))
                .then(literal("cinematic").then(net.minecraft.commands.Commands.argument("name",
                        net.minecraft.commands.arguments.StringArgument.word())
                    .executes(c->RiftService.get().cinematic(c.getSource().getPlayerOrException(),
                        net.minecraft.commands.arguments.StringArgument.getString(c,"name")))))
                .then(literal("animation").then(net.minecraft.commands.Commands.argument("name",
                        net.minecraft.commands.arguments.StringArgument.word())
                    .executes(c->{
                        String name=net.minecraft.commands.arguments.StringArgument.getString(c,"name").toLowerCase(java.util.Locale.ROOT);
                        int cast=switch(name){case "beam"->1;case "slam"->2;case "volley"->3;
                            case "inferno"->4;case "grab"->5;case "sweep"->6;case "final"->7;default->0;};
                        return previewGuardian(c.getSource().getPlayerOrException(),cast);
                    })))
                .then(literal("selftest").executes(c->{
                    int result=RiftService.get().selftest(c.getSource().getServer());
                    c.getSource().sendSuccess(()->Component.literal(result==1?"SELFTEST queued. See server log for results.":"SELFTEST занят официальной попыткой."),false);
                    return result;
                }))
                .then(literal("start").executes(c->RiftService.get().start(c.getSource().getPlayerOrException())))
                .then(literal("startempty").executes(c->{
                    int result=RiftService.get().startEmpty(c.getSource().getServer());
                    c.getSource().sendSuccess(()->Component.literal(result==1?"Пустая попытка запущена":"Нужна свободная арена"),false);
                    return result;
                }))
                .then(literal("editor").executes(c->{
                    c.getSource().getServer().getCommands().performPrefixedCommand(c.getSource(),"cmdungeon editor");
                    return 1;
                }))
                .then(literal("stop").executes(c->RiftService.get().stop(c.getSource().getPlayerOrException())))
                .then(literal("resume").executes(c->RiftService.get().resume(c.getSource().getPlayerOrException())))
                .then(literal("resumeempty").executes(c->{
                    int result=RiftService.get().resumeEmpty(c.getSource().getServer());
                    c.getSource().sendSuccess(()->Component.literal(result==1?"Восстановление поставлено в очередь; см. cmrift status":"Нет доступного восстановления"),false);
                    return result;
                }))
                .then(literal("cleanup").executes(c->{if(RiftService.get().active() || !RiftService.get().cleanup(true))return 0;stop();
                    c.getSource().sendSuccess(()->Component.literal("Сцены и мобы ивента очищены."),false);return 1;}))
                .then(literal("arena")
                    .executes(c->RiftService.get().status(c.getSource().getPlayerOrException()))
                    .then(literal("setpos")
                        .then(argument("x",net.minecraft.commands.arguments.DoubleArgument.doubleArg())
                        .then(argument("y",net.minecraft.commands.arguments.DoubleArgument.doubleArg())
                        .then(argument("z",net.minecraft.commands.arguments.DoubleArgument.doubleArg())
                        .then(argument("radius",net.minecraft.commands.arguments.IntegerArgument.integer(16,256))
                            .executes(c->{
                                double x=net.minecraft.commands.arguments.DoubleArgument.getDouble(c,"x");
                                double y=net.minecraft.commands.arguments.DoubleArgument.getDouble(c,"y");
                                double z=net.minecraft.commands.arguments.DoubleArgument.getDouble(c,"z");
                                int r=net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"radius");
                                int result=RiftService.get().setArenaAt(c.getSource().getServer(),x,y,z,r);
                                c.getSource().sendSuccess(()->Component.literal(result==1?"Арена задана":"Не удалось"),false);
                                return result;
                            }))))))
                    .then(literal("set").then(net.minecraft.commands.Commands.argument("radius",
                            net.minecraft.commands.arguments.IntegerArgument.integer(16,256))
                        .executes(c->RiftService.get().setArena(c.getSource().getPlayerOrException(),
                            net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"radius"))))))
                .then(literal("wave").then(net.minecraft.commands.Commands.argument("wave",
                        net.minecraft.commands.arguments.IntegerArgument.integer(1,7))
                    .executes(c->RiftService.get().wave(c.getSource().getPlayerOrException(),
                        net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"wave")))))
                .then(literal("boss").executes(c->RiftService.get().boss(c.getSource().getPlayerOrException(),1))
                    .then(net.minecraft.commands.Commands.argument("phase",
                            net.minecraft.commands.arguments.IntegerArgument.integer(1,4))
                        .executes(c->RiftService.get().boss(c.getSource().getPlayerOrException(),
                            net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"phase")))))
                .then(literal("echo").executes(c->preview(c.getSource().getPlayerOrException(),true,0)))
                .then(literal("guardian").then(net.minecraft.commands.Commands.argument("phase",
                        net.minecraft.commands.arguments.IntegerArgument.integer(1,4))
                        .executes(c->preview(c.getSource().getPlayerOrException(),false,
                            net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"phase")-1))))
                .then(literal("preview")
                    .then(literal("ram").executes(c->ram(c.getSource().getPlayerOrException())))
                    .then(literal("echo").executes(c->preview(c.getSource().getPlayerOrException(),true,0)))
                    .then(literal("all").executes(c->{
                        var p=c.getSource().getPlayerOrException();
                        stop();
                        previewIds.addAll(RiftService.get().spawnPreview(p));
                        p.sendSystemMessage(Component.literal("Каталог существ создан на 30 секунд."));
                        return 1;
                    })))
                .then(literal("ram").executes(c->ram(c.getSource().getPlayerOrException())))
                .then(literal("performance").executes(c->{
                    c.getSource().sendSuccess(()->Component.literal(RiftService.get().performanceLine()),false);
                    return 1;
                }))));
        ServerEntityEvents.ENTITY_LOAD.register((entity,world) -> {
            if ((entity instanceof Ram && entity.entityTags().contains("copimine.trample.preview"))
                    || entity.entityTags().contains("copimine.preview"))
                world.getServer().execute(() -> {
                    if ((trial == null || trial.ram != entity) && preview != entity && !previewIds.contains(entity.getUUID())) entity.discard();
                });
        });
        ServerPlayConnectionEvents.JOIN.register((handler,packets,server) ->
            {if(!me.copimine.fabric.auth.AuthModule.required())RiftService.get().deliverPending(handler.player);});
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            this.server=server;
            RiftService.get().attach(server);
            System.out.println("COPIMINE_RIFT_READY 26.4 event-runtime-v"+Protocol.VERSION);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            stop();
            RiftService.get().shutdown();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (preview!=null && (--remaining<=0 || viewer.hasDisconnected() || !viewer.isAlive()
                    || preview.level()!=viewer.level() || !preview.isAlive() || viewer.distanceToSqr(preview)>1600)) stop();
            if(!previewIds.isEmpty() && --remaining<=0) stop();
            if (trial!=null && !trial.advance(server)) stop();
            RiftService.get().tick(server);
        });
    }

    private int ram(ServerPlayer p){
        if (!ServerPlayNetworking.canSend(p,Protocol.Shock.ID)) {
            p.sendSystemMessage(Component.literal("Нужен CopiMine 26.4"));
            return 0;
        }
        if (preview!=null || trial!=null || !p.onGround() || p.isSpectator()) return 0;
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
        ram.addTag("copimine.trample.preview");
        if (!level.noCollision(ram) || level.noCollision(ram,ram.getBoundingBox().move(0,-.1,0))
                || !level.addFreshEntity(ram)) {
            p.sendSystemMessage(Component.literal("Нужна ровная площадка перед игроком"));
            return 0;
        }
        trial=new Trial(p,ram);
        return 1;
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