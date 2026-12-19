package me.copimine.fabric.world;

import java.io.*;
import java.nio.file.*;
import java.util.Set;
import net.minecraft.commands.arguments.IntegerArgument;
import com.mojang.brigadier.builder.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.permissions.*;
import net.minecraft.world.level.Level;
import static net.minecraft.commands.Commands.*;

public final class WorldModule implements DedicatedServerModInitializer {
    private static final Path FILE=FabricLoader.getInstance().getConfigDir().resolve("copimine/worlds.properties");
    private static volatile WorldSettings settings;
    private static final RelocationQueue relocationQueue=new RelocationQueue();
    public static boolean locked(ServerLevel target) {
        var current=settings;
        if(target.dimension()==Level.NETHER) return current==null || !current.nether();
        if(target.dimension()==Level.END) return current==null || !current.end();
        return false;
    }
    /** Official victory is the only automatic opener. The value is persisted. */
    public static void openEnd(MinecraftServer server){
        var current=settings;
        if(current==null||current.end())return;
        var next=new WorldSettings(current.nether(),true,current.radius());
        try{next.save(FILE);settings=next;apply(server);}
        catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static void apply(MinecraftServer server) {
        var world=server.overworld();
        var center=world.getRespawnData().pos();
        var border=world.getWorldBorder();
        border.setCenter(center.getX()+.5,center.getZ()+.5);
        border.setSize(settings.radius()*2.0);
        border.setWarningBlocks(64);
    }
    private static void enforce(MinecraftServer server) {
        var home=server.overworld();
        relocationQueue.process(server.getPlayerList().getPlayers(),4,player->{
            if(!player.isAlive() || player.isChangingDimension())return false;
            if(!locked(player.level()) && (player.level()!=home ||
                    home.getWorldBorder().isWithinBounds(player.position())))return false;
            var target=player.adjustSpawnLocation(home,home.getRespawnData().pos());
            player.stopRiding();
            if(player.teleportTo(home,target.getX()+.5,target.getY(),target.getZ()+.5,
                    Set.of(),player.getYRot(),0f,true))
                player.sendSystemMessage(Component.literal("Область закрыта. Вы возвращены на спавн."));
            return true;
        });
    }
    public static boolean netherOpen(){return settings!=null&&settings.nether();}
    public static boolean endOpen(){return settings!=null&&settings.end();}
    public static int radius(){return settings==null?0:settings.radius();}
    private static void sendGui(ServerPlayer player){
        var current=settings;if(current==null)return;
        if(ServerPlayNetworking.canSend(player,me.copimine.fabric.Protocol.WorldFrame.ID))
            ServerPlayNetworking.send(player,new me.copimine.fabric.Protocol.WorldFrame(
                    current.nether(),current.end(),current.radius()));
    }
    private static int status(CommandSourceStack src) {
        src.sendSuccess(()->Component.literal("Радиус "+settings.radius()+" • Незер "+
                (settings.nether()?"открыт":"закрыт")+" • Энд "+(settings.end()?"открыт":"закрыт")),false);
        return 1;
    }
    private static int change(CommandSourceStack src,WorldSettings next,boolean confirm) {
        var server=src.getServer();
        var home=server.overworld();
        var center=home.getRespawnData().pos();
        if(!confirm) for(var p:server.getPlayerList().getPlayers()) {
            var dim=p.level().dimension();
            if((dim==Level.NETHER && settings.nether() && !next.nether())
                    || (dim==Level.END && settings.end() && !next.end())
                    || (p.level()==home && next.radius()<settings.radius() &&
                       (Math.abs(p.getX()-center.getX()-.5)>=next.radius() ||
                        Math.abs(p.getZ()-center.getZ()-.5)>=next.radius()))) {
                src.sendFailure(Component.literal("В зоне есть игроки. Для переселения добавьте confirm."));
                return 0;
            }
        }
        try {next.save(FILE);}
        catch(IOException e) {
            src.sendFailure(Component.literal("Не удалось сохранить настройки миров."));
            return 0;
        }
        settings=next;
        apply(server);
        enforce(server);
        return status(src);
    }
    /** Operator aliases use the same operation and report its real outcome. */
    public static int openForOperator(CommandSourceStack src,boolean nether) {
        if(!src.permissions().hasPermission(Permissions.COMMANDS_ADMIN))return 0;
        return change(src,toggle(nether,true),false);
    }
    public static int applyBorderForOperator(CommandSourceStack src) {
        if(!src.permissions().hasPermission(Permissions.COMMANDS_ADMIN))return 0;
        apply(src.getServer());
        return 1;
    }
    private static WorldSettings toggle(boolean nether,boolean enabled) {
        return new WorldSettings(nether?enabled:settings.nether(),nether?settings.end():enabled,settings.radius());
    }
    private static LiteralArgumentBuilder<CommandSourceStack> dimension(String name,boolean nether) {
        return literal(name).executes(c->status(c.getSource()))
            .then(literal("status").executes(c->status(c.getSource())))
            .then(literal("open").executes(c->change(c.getSource(),toggle(nether,true),false)))
            .then(literal("close").executes(c->change(c.getSource(),toggle(nether,false),false))
                .then(literal("confirm").executes(c->change(c.getSource(),toggle(nether,false),true))));
    }
    private static WorldSettings radius(int n){return new WorldSettings(settings.nether(),settings.end(),n);}
    public void onInitializeServer() {
        try {
            if(Files.notExists(FILE)) new WorldSettings(false,false,10000).save(FILE);
            settings=WorldSettings.load(FILE);
        } catch(IOException e) {throw new UncheckedIOException(e);}
        ServerLifecycleEvents.SERVER_STARTED.register(WorldModule::apply);
        ServerTickEvents.END_SERVER_TICK.register(s->{if(s.getTickCount()%5==0)enforce(s);});
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->
            dispatcher.register(literal("cmworld").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .executes(c->status(c.getSource()))
                .then(literal("status").executes(c->status(c.getSource())))
                .then(literal("gui").executes(c->{sendGui(c.getSource().getPlayerOrException());return 1;}))
                .then(dimension("nether",true)).then(dimension("end",false))
                .then(literal("safecheck").executes(c->{enforce(c.getSource().getServer());return 1;}))
                .then(literal("border").executes(c->status(c.getSource()))
                    .then(literal("status").executes(c->status(c.getSource())))
                    .then(literal("apply").executes(c->{apply(c.getSource().getServer());return 1;}))
                    .then(literal("set").then(argument("radius",IntegerArgument.integer(1000,100000))
                        .executes(c->change(c.getSource(),radius(IntegerArgument.getInteger(c,"radius")),false))
                        .then(literal("confirm").executes(c->change(c.getSource(),radius(IntegerArgument.getInteger(c,"radius")),true))))))));
    }
}
