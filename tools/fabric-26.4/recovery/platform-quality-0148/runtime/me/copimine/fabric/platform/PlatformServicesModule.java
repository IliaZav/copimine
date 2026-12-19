package me.copimine.fabric.platform;

import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import me.copimine.fabric.world.WorldModule;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import static net.minecraft.commands.Commands.*;

/** Small first-party replacements for spawn, TAB and ClearLag behaviour. */
public final class PlatformServicesModule implements DedicatedServerModInitializer {
    private static PermissionCheck admin(){return new PermissionCheck.Require(Permissions.COMMANDS_ADMIN);}
    private long removed;

    @Override public void onInitializeServer(){
        ServerPlayConnectionEvents.JOIN.register((handler,packets,server)->tab(handler.player,server.getPlayerList().getPlayerCount()));
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%12000==0)clearLag(server.overworld(),true);
            if(server.getTickCount()%200==0){
                var header=Component.literal("§bCopiMine §8• §f26.4");
                var footer=Component.literal("§7Онлайн §f"+server.getPlayerList().getPlayerCount()
                        +" §8• §7Esc → Меню CopiMine");
                var packet=new ClientboundTabListPacket(header,footer);
                for(var p:server.getPlayerList().getPlayers())p.connection.send(packet);
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            dispatcher.register(literal("spawn").requires(hasPermission(admin()))
                .executes(c->goToSpawn(c.getSource().getPlayerOrException()) ? 1 : 0));
            dispatcher.register(literal("setspawn").requires(hasPermission(admin())).executes(c->{
                var p=c.getSource().getPlayerOrException();
                var world=p.level();
                world.setRespawnData(LevelData.RespawnData.of(world.dimension(),p.blockPosition(),p.getYRot(),0));
                c.getSource().sendSuccess(()->Component.literal("Спавн установлен: "+p.blockPosition().toShortString()),false);
                return 1;
            }));
            dispatcher.register(literal("clearlag").requires(hasPermission(admin()))
                .executes(c->{
                    int n=clearLag(c.getSource().getServer().overworld(),false);
                    c.getSource().sendSuccess(()->Component.literal("Удалено предметов: "+n),false);return 1;
                })
                .then(literal("now").executes(c->{
                    int n=clearLag(c.getSource().getServer().overworld(),false);
                    c.getSource().sendSuccess(()->Component.literal("Удалено предметов: "+n),false);return 1;
                })));
        });
    }
    private record SpawnTarget(ServerLevel level, Vec3 point) {}

    private static SpawnTarget safeSpawn(ServerPlayer p){
        var server=p.level().getServer();
        var configured=server.overworld().getRespawnData();
        var world=server.getLevel(configured.dimension());
        // The global vanilla respawn may still refer to the End while CopiMine has it locked.
        // Look for a real Overworld floor at its horizontal position, without loading new chunks.
        boolean fallback=world==null||WorldModule.locked(world);
        if(fallback)world=server.overworld();
        var origin=configured.pos();
        for(int radius=0;radius<=2;radius++){
            for(int dz=-radius;dz<=radius;dz++)for(int dx=-radius;dx<=radius;dx++){
                if(Math.max(Math.abs(dx),Math.abs(dz))!=radius)continue;
                var pos=origin.offset(dx,0,dz);
                if(!world.hasChunkAt(pos)||!world.getWorldBorder().isWithinBounds(pos))continue;
                if(fallback){
                    int y=world.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,pos.getX(),pos.getZ());
                    if(world.isOutsideBuildHeight(y-1)||world.isOutsideBuildHeight(y+1))continue;
                    pos=new BlockPos(pos.getX(),y,pos.getZ());
                }
                var base=world.getBlockState(pos.below());
                if(!base.isFaceSturdy(world,pos.below(),Direction.UP)||!base.getFluidState().isEmpty()||base.is(Blocks.POWDER_SNOW)||base.is(Blocks.MAGMA_BLOCK)||base.is(Blocks.CAMPFIRE)
                    ||base.is(Blocks.SOUL_CAMPFIRE)||!world.getFluidState(pos).isEmpty()||!world.getFluidState(pos.above()).isEmpty())continue;
                var feet=world.getBlockState(pos);var head=world.getBlockState(pos.above());
                if(feet.is(Blocks.FIRE)||feet.is(Blocks.SOUL_FIRE)||head.is(Blocks.FIRE)||head.is(Blocks.SOUL_FIRE)||feet.is(Blocks.POWDER_SNOW))continue;
                var v=Vec3.atBottomCenterOf(pos);
                if(world.noCollision(p,p.getDimensions(Pose.STANDING).makeBoundingBox(v)))return new SpawnTarget(world,v);
            }
        }
        return null;
    }

    static boolean canGoToSpawn(ServerPlayer p){return safeSpawn(p)!=null;}

    static boolean goToSpawn(ServerPlayer p){
        var target=safeSpawn(p);
        if(target==null){p.sendSystemMessage(Component.literal("Спавн закрыт, не загружен или перекрыт."));return false;}
        var at=target.point();
        if(!p.teleportTo(target.level(),at.x,at.y,at.z,Set.of(),p.getYRot(),0,false))return false;
        p.sendSystemMessage(Component.literal("Вы на спавне."));
        return true;
    }
    private void tab(ServerPlayer p,int online){
        p.connection.send(new ClientboundTabListPacket(Component.literal("§bCopiMine §8• §f26.4"),
                Component.literal("§7Онлайн §f"+online+" §8• §7Esc → Меню CopiMine")));
    }
    private int clearLag(ServerLevel world,boolean announce){
        var box=new AABB(-30000000,-2048,-30000000,30000000,2048,30000000);
        int removedNow=0;
        for(var e:world.getEntities((Entity)null,box,x->x instanceof ItemEntity))
            if(e instanceof ItemEntity item&&item.tickCount>6000&&!item.entityTags().contains("copimine.event")){
                item.discard();removedNow++;
            }
        removed+=removedNow;
        if(announce&&removedNow>0)for(var p:world.getServer().getPlayerList().getPlayers())
            p.sendSystemMessage(Component.literal("§8[§bCopiMine§8] §7Очищено предметов: §f"+removedNow));
        return removedNow;
    }
}
