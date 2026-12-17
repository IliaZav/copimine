package me.copimine.fabric.platform;

import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import me.copimine.fabric.PublicFeed;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.world.WorldModule;

/** Publishes immutable platform snapshots for the loopback API. */
public final class ApiModule implements DedicatedServerModInitializer {
    @Override public void onInitializeServer(){
        PublicFeed.init();
        ServerPlayConnectionEvents.JOIN.register((handler,packets,server)->{
            PublicFeed.publish("players/"+handler.player.getUUID(),Map.of(
                    "uuid",handler.player.getUUID().toString(),
                    "name",handler.player.getName().getString(),
                    "online",true));
            PublicFeed.publishEvent("player.joined",Map.of("uuid",handler.player.getUUID().toString(),
                    "name",handler.player.getName().getString()));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{
            PublicFeed.publish("players/"+handler.player.getUUID(),Map.of(
                    "uuid",handler.player.getUUID().toString(),
                    "name",handler.player.getName().getString(),
                    "online",false));
            PublicFeed.publishEvent("player.left",Map.of("uuid",handler.player.getUUID().toString(),
                    "name",handler.player.getName().getString()));
        });
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%100!=0)return;
            var rift=RiftService.get();
            var state=rift.state();
            PublicFeed.publish("server/status",Map.of(
                    "online",server.getPlayerList().getPlayerCount(),
                    "maxPlayers",server.getPlayerList().getMaxPlayers(),
                    "version","26.4",
                    "phase",rift.phase().name(),
                    "world",server.overworld().dimension().identifier().toString(),
                    "nether",WorldModule.netherOpen(),
                    "end",WorldModule.endOpen(),
                    "border",WorldModule.radius()));
            PublicFeed.publish("event",Map.of(
                    "type","end_rift",
                    "phase",rift.phase().name(),
                    "wave",rift.wave(),
                    "active",state!=null&&state.active()));
            PublicFeed.publish("worlds",Map.of(
                    "overworld",true,"nether",WorldModule.netherOpen(),
                    "end",WorldModule.endOpen(),"border",WorldModule.radius()));
        });
    }
}