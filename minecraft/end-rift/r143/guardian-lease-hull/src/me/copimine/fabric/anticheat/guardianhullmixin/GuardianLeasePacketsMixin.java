package me.copimine.fabric.anticheat.guardianhullmixin;
import ac.grim.grimac.checks.GrimProcessor;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.events.packets.PacketEntityReplication;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPluginMessage;
import me.copimine.fabric.anticheat.GuardianHardHull;
import me.copimine.fabric.anticheat.GuardianLeaseState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(value=PacketEntityReplication.class,remap=false)
public abstract class GuardianLeasePacketsMixin extends GrimProcessor {
    protected GuardianLeasePacketsMixin(GrimPlayer p){super(p);}
    @Inject(method="onPacketSend",at=@At("TAIL"))
    private void copimine$leaseSent(PacketSendEvent event,CallbackInfo ci){
        if(event.isCancelled())return;
        if(event.getPacketType()==PacketType.Play.Server.RESPAWN || event.getPacketType()==PacketType.Play.Server.JOIN_GAME){
            copimine$fence(event,ignored->GuardianHardHull.lease(player).clear());
            return;
        }
        if(event.getPacketType()!=PacketType.Play.Server.PLUGIN_MESSAGE)return;
        WrapperPlayServerPluginMessage packet=new WrapperPlayServerPluginMessage(event);
        if(!"copimine:guardian_body_lease".equals(packet.getChannelName()))return;
        GuardianLeaseState.Wire wire=GuardianLeaseState.Wire.decode(packet.getData());
        if(wire==null)return;
        copimine$fence(event,sent->GuardianHardHull.lease(player).accept(wire,player.worldName,GuardianHardHull.eligible(player),sent));
    }
    @Unique private void copimine$fence(PacketSendEvent event,java.util.function.LongConsumer confirmed){
        // PacketEvents executes this after the original write, including other packets in a bundle.
        event.getTasksAfterSend().add(()->{
            if(event.isCancelled())return;
            long sent=System.nanoTime();
            int fence=player.lastTransactionSent.get()+1;
            player.latencyUtils.addRealTimeTask(fence,()->confirmed.accept(sent));
            player.sendTransaction();
        });
    }
    @Inject(method="onPacketReceive",at=@At("HEAD"))
    private void copimine$advanceLease(PacketReceiveEvent event,CallbackInfo ci){
        if(event.getPacketType()==PacketType.Play.Client.CLIENT_TICK_END && !event.isCancelled())
            GuardianHardHull.lease(player).endClientTick();
    }
}
