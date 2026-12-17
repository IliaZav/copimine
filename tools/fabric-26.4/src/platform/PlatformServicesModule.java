package me.copimine.fabric.platform;

import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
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
                        +" §8• §7/help для команд");
                var packet=new ClientboundTabListPacket(header,footer);
                for(var p:server.getPlayerList().getPlayers())p.connection.send(packet);
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            dispatcher.register(literal("spawn").executes(c->{
                var p=c.getSource().getPlayerOrException();
                var home=p.level().getServer().overworld();
                var pos=home.getRespawnData().pos();
                if(p.teleportTo(home,pos.getX()+.5,pos.getY(),pos.getZ()+.5,Set.of(),p.getYRot(),0,false)){
                    p.sendSystemMessage(Component.literal("Вы на спавне."));return 1;
                }
                return 0;
            }));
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
    private void tab(ServerPlayer p,int online){
        p.connection.send(new ClientboundTabListPacket(Component.literal("§bCopiMine §8• §f26.4"),
                Component.literal("§7Онлайн §f"+online+" §8• §7/help")));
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