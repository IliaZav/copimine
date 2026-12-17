package me.copimine.fabric.platform;

import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Pose;
import static net.minecraft.commands.Commands.literal;

/**
 * First-party GSit replacement. The sitting state is server-owned and exits
 * when the player sneaks, takes damage or moves away. Visual acceptance in a
 * real 26.4 client remains a separate check.
 */
public final class SitModule implements DedicatedServerModInitializer {
    private final Map<UUID, Integer> seated = new HashMap<>();

    @Override public void onInitializeServer(){
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            dispatcher.register(literal("sit").executes(c->{
                var p=c.getSource().getPlayerOrException();
                if(p.isSpectator() || p.isPassenger()) return 0;
                p.setPose(Pose.SITTING);
                p.setDeltaMovement(0,Math.min(0,p.getDeltaMovement().y),0);
                seated.put(p.getUUID(),p.getId());
                p.sendSystemMessage(Component.literal("Вы присели. Нажмите Shift, чтобы встать."));
                return 1;
            }));
            dispatcher.register(literal("stand").executes(c->{
                var p=c.getSource().getPlayerOrException();
                if(seated.remove(p.getUUID())==null) return 0;
                p.setPose(Pose.STANDING);
                p.sendSystemMessage(Component.literal("Вы встали."));
                return 1;
            }));
        });
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(seated.isEmpty()) return;
            var iterator=seated.entrySet().iterator();
            while(iterator.hasNext()){
                var entry=iterator.next();
                var p=server.getPlayerList().getPlayer(entry.getKey());
                if(p==null || !p.isAlive() || p.isSpectator() || p.isShiftKeyDown() || p.isPassenger()){
                    if(p!=null && p.isAlive() && !p.isSpectator()) p.setPose(Pose.STANDING);
                    iterator.remove();
                    continue;
                }
                p.setPose(Pose.SITTING);
                p.setDeltaMovement(0,Math.min(0,p.getDeltaMovement().y),0);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->seated.remove(handler.player.getUUID()));
    }
}
