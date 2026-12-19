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
import net.minecraft.world.level.border.WorldBorder;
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
        try{next.save(FILE);settings=next;}
        catch(IOException e){throw new UncheckedIOException(e);}
    }
    private static WorldBorder previewBorder(ServerLevel home,int radius) {
        var spawn=home.getRespawnData().pos();
        return WorldBorderFootprint.at(home.getWorldBorder(),spawn.getX()+.5,spawn.getZ()+.5,radius);
    }
    private static void installBorder(ServerLevel home,WorldBorder projection) {
        var active=home.getWorldBorder();
        if(active.getCenterX()!=projection.getCenterX() || active.getCenterZ()!=projection.getCenterZ())
            active.setCenter(projection.getCenterX(),projection.getCenterZ());
        if(active.getSize()!=projection.getSize() || active.getLerpTime()>0)active.setSize(projection.getSize());
        if(active.getWarningBlocks()!=64)active.setWarningBlocks(64);
    }
    private static void apply(MinecraftServer server) {
        var home=server.overworld();
        var active=home.getWorldBorder();
        var spawn=home.getRespawnData().pos();
        installBorder(home,WorldBorderFootprint.startup(active,spawn.getX()+.5,spawn.getZ()+.5,settings.radius()));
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
    private static boolean persist(CommandSourceStack src,WorldSettings next) {
        try {
            next.save(FILE);
            settings=next;
            return true;
        } catch(IOException e) {
            src.sendFailure(Component.literal("Не удалось сохранить настройки миров."));
            return false;
        }
    }
    private static int changeDimension(CommandSourceStack src,WorldSettings next,boolean confirm) {
        var server=src.getServer();
        var previous=settings;
        if(!confirm) for(var p:server.getPlayerList().getPlayers()) {
            var dim=p.level().dimension();
            if((dim==Level.NETHER && previous.nether() && !next.nether())
                    || (dim==Level.END && previous.end() && !next.end())) {
                src.sendFailure(Component.literal("В мире есть игроки. Для переселения добавьте confirm."));
                return 0;
            }
        }
        if(!next.equals(previous) && !persist(src,next))return 0;
        // A flag change must not re-center the Overworld border.
        if((previous.nether()&&!next.nether()) || (previous.end()&&!next.end()))enforce(server);
        return status(src);
    }
    private static boolean allowBorderChange(CommandSourceStack src,ServerLevel home,WorldBorder projection,boolean confirm) {
        if(confirm)return true;
        var active=home.getWorldBorder();
        for(var p:src.getServer().getPlayerList().getPlayers()) {
            // In 26.4 each dimension stores its own WorldBorder. This command changes only the Overworld.
            if(p.isAlive() && p.level()==home
                    && WorldBorderFootprint.newlyExcludes(active,projection,p.getX(),p.getZ())) {
                src.sendFailure(Component.literal("Новая граница оставит игроков снаружи. Проверьте центр и добавьте confirm."));
                return false;
            }
        }
        return true;
    }
    private static int applyBorder(CommandSourceStack src,boolean confirm) {
        var server=src.getServer();
        var home=server.overworld();
        var projection=previewBorder(home,settings.radius());
        if(!allowBorderChange(src,home,projection,confirm))return 0;
        installBorder(home,projection);
        enforce(server);
        return status(src);
    }
    private static int changeBorder(CommandSourceStack src,int requested,boolean confirm) {
        var server=src.getServer();
        var home=server.overworld();
        var projection=previewBorder(home,requested);
        if(!allowBorderChange(src,home,projection,confirm))return 0;
        if(settings.radius()!=requested && !persist(src,radius(requested)))return 0;
        installBorder(home,projection);
        enforce(server);
        return status(src);
    }
    /** Operator aliases use the same operation and report its real outcome. */
    public static int openForOperator(CommandSourceStack src,boolean nether) {
        if(!src.permissions().hasPermission(Permissions.COMMANDS_ADMIN))return 0;
        return changeDimension(src,toggle(nether,true),false);
    }
    public static int applyBorderForOperator(CommandSourceStack src) {
        if(!src.permissions().hasPermission(Permissions.COMMANDS_ADMIN))return 0;
        return applyBorder(src,false);
    }
    private static WorldSettings toggle(boolean nether,boolean enabled) {
        return new WorldSettings(nether?enabled:settings.nether(),nether?settings.end():enabled,settings.radius());
    }
    private static LiteralArgumentBuilder<CommandSourceStack> dimension(String name,boolean nether) {
        return literal(name).executes(c->status(c.getSource()))
            .then(literal("status").executes(c->status(c.getSource())))
            .then(literal("open").executes(c->changeDimension(c.getSource(),toggle(nether,true),false)))
            .then(literal("close").executes(c->changeDimension(c.getSource(),toggle(nether,false),false))
                .then(literal("confirm").executes(c->changeDimension(c.getSource(),toggle(nether,false),true))));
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
                    .then(literal("apply").executes(c->applyBorder(c.getSource(),false))
                        .then(literal("confirm").executes(c->applyBorder(c.getSource(),true))))
                    .then(literal("set").then(argument("radius",IntegerArgument.integer(1000,100000))
                        .executes(c->changeBorder(c.getSource(),IntegerArgument.getInteger(c,"radius"),false))
                        .then(literal("confirm").executes(c->changeBorder(c.getSource(),IntegerArgument.getInteger(c,"radius"),true))))))));
    }
}
