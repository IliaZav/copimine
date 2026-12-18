package me.copimine.fabric.admin;

import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import me.copimine.fabric.event.RiftService;
import static net.minecraft.commands.Commands.*;

/**
 * Server-owned operator surface. A client cannot invoke these actions with a
 * fabricated packet: every mutation is checked against server permissions.
 */
public final class AdminModule implements DedicatedServerModInitializer {
    private static PermissionCheck admin(){return new PermissionCheck.Require(Permissions.COMMANDS_ADMIN);}

    @Override public void onInitializeServer(){
        PrankScenes.register();
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmadmin").requires(hasPermission(admin()))
                    .executes(c->{openConsole(c.getSource().getPlayerOrException());return 1;});
            root.then(literal("gui").executes(c->{
                openConsole(c.getSource().getPlayerOrException());
                return 1;
            }));
            root.then(literal("blocks").executes(c->{
                c.getSource().sendSuccess(()->Component.literal("Блоки: "+String.join(", ",
                        me.copimine.fabric.platform.PlatformBlocks.items().keySet())),false);
                return 1;
            }));
            root.then(literal("check").executes(c->{
                var server=c.getSource().getServer();
                var text="Экономика "+(me.copimine.fabric.economy.EconomyModule.ready()?"ON":"OFF")
                        +" • BlueMap "+(me.copimine.fabric.platform.MapModule.available()?"ON":"OFF")
                        +" • блоков "+me.copimine.fabric.platform.PlatformBlocks.items().size()
                        +" • Незер "+(me.copimine.fabric.world.WorldModule.netherOpen()?"open":"closed")
                        +" • Энд "+(me.copimine.fabric.world.WorldModule.endOpen()?"open":"closed")
                        +" • игроков "+server.getPlayerList().getPlayerCount();
                c.getSource().sendSuccess(()->Component.literal(text),false);
                c.getSource().sendSuccess(()->Component.literal(RiftService.get().statusLine()),false);
                return 1;
            }));
            root.then(literal("players").executes(c->{
                var server=c.getSource().getServer();
                for(var p:server.getPlayerList().getPlayers())
                    c.getSource().sendSuccess(()->Component.literal(p.getName().getString()
                            +" • "+p.level().dimension().identifier()+" • HP "
                            +Math.round(p.getHealth())+"/"+Math.round(p.getMaxHealth())
                            +" • "+Math.round(p.getX())+" "+Math.round(p.getY())+" "+Math.round(p.getZ())),false);
                return server.getPlayerList().getPlayerCount();
            }));
            root.then(literal("heal").then(argument("player",EntityArgument.player()).executes(c->{
                var p=EntityArgument.getPlayer(c,"player");
                p.setHealth(p.getMaxHealth());
                p.addEffect(new MobEffectInstance(MobEffects.SATURATION,20,0,false,false));
                p.sendSystemMessage(Component.literal("Здоровье восстановлено администратором."));
                c.getSource().sendSuccess(()->Component.literal("Исцелён "+p.getName().getString()),false);
                return 1;
            })));
            root.then(literal("feed").then(argument("player",EntityArgument.player()).executes(c->{
                var p=EntityArgument.getPlayer(c,"player");
                p.getFoodData().setFoodLevel(20);
                p.getFoodData().setSaturation(20);
                return 1;
            })));
            root.then(literal("clear").then(argument("player",EntityArgument.player()).executes(c->{
                var p=EntityArgument.getPlayer(c,"player");
                p.getInventory().clearContent();
                p.sendSystemMessage(Component.literal("Инвентарь очищен администратором."));
                return 1;
            })));
            root.then(literal("tp").then(argument("player",EntityArgument.player())
                .then(argument("x",net.minecraft.commands.arguments.DoubleArgument.doubleArg())
                .then(argument("y",net.minecraft.commands.arguments.DoubleArgument.doubleArg())
                .then(argument("z",net.minecraft.commands.arguments.DoubleArgument.doubleArg())
                    .executes(c->{
                        var p=EntityArgument.getPlayer(c,"player");
                        double x=net.minecraft.commands.arguments.DoubleArgument.getDouble(c,"x");
                        double y=net.minecraft.commands.arguments.DoubleArgument.getDouble(c,"y");
                        double z=net.minecraft.commands.arguments.DoubleArgument.getDouble(c,"z");
                        if(!p.teleportTo(p.level(),x,y,z,Set.of(),p.getYRot(),p.getXRot(),false)){
                            c.getSource().sendFailure(Component.literal("Телепорт отклонён сервером."));
                            return 0;
                        }
                        return 1;
                    }))))));
            root.then(literal("inventory").then(argument("player",EntityArgument.player()).executes(c->{
                var p=EntityArgument.getPlayer(c,"player");
                int used=0;int total=0;
                for(int i=0;i<p.getInventory().getContainerSize();i++){
                    ItemStack stack=p.getInventory().getItem(i);
                    if(!stack.isEmpty())used++;
                    total+=stack.getCount();
                }
                int u=used,t=total;
                c.getSource().sendSuccess(()->Component.literal(p.getName().getString()
                        +": слотов "+u+", предметов "+t),false);
                return 1;
            })));
            root.then(literal("event")
                .then(literal("status").executes(c->{
                    c.getSource().sendSuccess(()->Component.literal(RiftService.get().statusLine()),false);return 1;}))
                .then(literal("stop").executes(c->RiftService.get().stop(c.getSource().getPlayerOrException())))
                .then(literal("start").executes(c->RiftService.get().start(c.getSource().getPlayerOrException())))
                .then(literal("boss").executes(c->RiftService.get().boss(c.getSource().getPlayerOrException(),1))));
            root.then(literal("performance").executes(c->{
                var server=c.getSource().getServer();
                Runtime runtime=Runtime.getRuntime();
                long used=(runtime.totalMemory()-runtime.freeMemory())/1024/1024;
                c.getSource().sendSuccess(()->Component.literal("Игроков "+server.getPlayerList().getPlayerCount()
                        +" • память "+used+" МБ • тиков "+server.getTickCount()),false);
                return 1;
            }));
            root.then(literal("world").then(literal("nether").then(literal("open").executes(c->{
                c.getSource().getServer().getCommands().performPrefixedCommand(c.getSource(),"cmworld nether open");return 1;})))
                .then(literal("end").then(literal("open").executes(c->{
                    c.getSource().getServer().getCommands().performPrefixedCommand(c.getSource(),"cmworld end open");return 1;})))
                .then(literal("border").then(literal("apply").executes(c->{
                    c.getSource().getServer().getCommands().performPrefixedCommand(c.getSource(),"cmworld border apply");return 1;}))));
            root.then(literal("scene").then(argument("player",EntityArgument.player())
                .then(argument("id",net.minecraft.commands.arguments.IntegerArgument.integer(0,15))
                .executes(c->PrankScenes.start(c.getSource().getPlayerOrException(),EntityArgument.getPlayer(c,"player"),
                    net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"id"))))));
            dispatcher.register(root);
            dispatcher.register(literal("admin").requires(hasPermission(admin())).executes(c->{
                openConsole(c.getSource().getPlayerOrException());return 1;}));
        });
    }
    public static void openConsole(ServerPlayer p){
        var server=p.level().getServer();
        if(server==null)return;
        var service=RiftService.get();
        if(ServerPlayNetworking.canSend(p,me.copimine.fabric.Protocol.AdminFrame.ID))
            ServerPlayNetworking.send(p,new me.copimine.fabric.Protocol.AdminFrame(
                    server.getPlayerList().getPlayerCount(),service.wave(),service.phase().name(),
                    me.copimine.fabric.world.WorldModule.netherOpen(),
                    me.copimine.fabric.world.WorldModule.endOpen(),
                    me.copimine.fabric.world.WorldModule.radius(),0));
    }
    private static int help(CommandSourceStack source){
        source.sendSuccess(()->Component.literal("cmadmin: players, heal, feed, clear, tp, inventory, event, performance, world, blocks"),false);
        return 1;
    }
}