package me.copimine.fabric.platform;

import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import me.copimine.fabric.PublicFeed;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import static net.minecraft.commands.Commands.*;

/**
 * Optional BlueMap integration. BlueMap 5.31 has a native Fabric 26.4 build;
 * it is not bundled because it carries its own Mojang client resources and
 * lifecycle. This module only reports the configured loopback map endpoint to
 * the read API and validates the settings.
 */
public final class MapModule implements DedicatedServerModInitializer {
    private static MapModule INSTANCE;
    private static final Path CONFIG=FabricLoader.getInstance().getConfigDir().resolve("bluemap/webserver.conf");
    private volatile boolean loaded;
    private volatile boolean available;
    private volatile String bind="127.0.0.1";
    private volatile int port=8100;

    @Override public void onInitializeServer(){
        INSTANCE=this;
        load();
        publish();
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%1200==0){load();publish();}
        });
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmmap").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN))).executes(c->status(c.getSource()));
            root.then(literal("status").executes(c->status(c.getSource())));
            root.then(literal("reload").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                    .executes(c->{load();publish();c.getSource().sendSuccess(()->Component.literal(
                            available?"BlueMap: "+bind+":"+port:"BlueMap не установлен"),false);return 1;}));
            dispatcher.register(root);
        });
    }

    private void load(){
        available=FabricLoader.getInstance().isModLoaded("bluemap");
        bind="127.0.0.1";port=8100;
        if(!Files.exists(CONFIG)){loaded=available;return;}
        try{
            for(String line:Files.readAllLines(CONFIG)){
                String value=line.strip();
                if(value.startsWith("ip:"))bind=unquote(value.substring(3));
                else if(value.startsWith("port:"))port=Integer.parseInt(unquote(value.substring(5)));
            }
            loaded=true;
        }catch(Exception e){loaded=false;available=false;}
    }
    public static boolean available(){return INSTANCE!=null&&INSTANCE.available;}
    private static String unquote(String value){
        String out=value.strip();
        if(out.length()>=2&&out.startsWith("\"")&&out.endsWith("\""))out=out.substring(1,out.length()-1);
        return out;
    }
    private void publish(){
        String url=bind.equals("0.0.0.0")||bind.equals("::0")
                ? "http://127.0.0.1:"+port+"/"
                : "http://"+bind+":"+port+"/";
        PublicFeed.publish("map",Map.of(
                "available",available,
                "backend","bluemap",
                "interactive",available,
                "bind",bind,
                "port",port,
                "url",url,
                "configLoaded",loaded));
    }
    private int status(CommandSourceStack src){
        src.sendSuccess(()->Component.literal(available
                ? "Карта BlueMap: "+bind+":"+port+" • "+url()
                : "BlueMap не установлен; используйте docs/fabric-26.4/MAP.md"),false);
        return 1;
    }
    private String url(){
        return "http://"+(bind.equals("0.0.0.0")||bind.equals("::0")?"127.0.0.1":bind)+":"+port+"/";
    }
}