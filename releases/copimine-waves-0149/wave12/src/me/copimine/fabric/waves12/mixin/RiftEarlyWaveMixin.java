package me.copimine.fabric.waves12.mixin;

import me.copimine.fabric.Protocol;
import me.copimine.fabric.waves12.FocusMaterial;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.event.ChargeChannel;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=RiftService.class,remap=false)
abstract class RiftEarlyWaveMixin {
    @Shadow @Final private ChargeChannel chargeHold;

    /** This specific effect already routes solely to its owner; keep the exact Fx wire. */
    @Inject(method="fxTo",at=@At("HEAD"),cancellable=true,require=1,allow=1)
    private void cm$ownerThread(ServerPlayer player,byte kind,double x,double y,double z,
            double tx,double ty,double tz,int color,int ticks,String label,CallbackInfo cb){
        if(kind!=2||!"charge_owner".equals(label))return;
        cb.cancel();
        if(player==null||player.hasDisconnected()||!ServerPlayNetworking.canSend(player,Protocol.Fx.ID))return;
        // The socket agrees with the existing charging ray checked by the W1 mixin.
        Vec3 socket=new Vec3(x,y-.7,z);
        Vec3 carrier=new Vec3(tx,ty,tz);
        var world=player.level();
        if(!world.hasChunkAt(BlockPos.containing(socket))||!world.hasChunkAt(BlockPos.containing(carrier))
            ||world.clip(new ClipContext(socket,carrier,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,player)).getType()!=HitResult.Type.MISS)return;
        int stage=FocusMaterial.stage(chargeHold.chargeTicks(player.getUUID()));
        ServerPlayNetworking.send(player,new Protocol.Fx(kind,socket.x,socket.y,socket.z,carrier.x,carrier.y,carrier.z,FocusMaterial.rgb(stage),ticks,label));
    }

    /** Do not hide the native corpse until the scene has actually signed the replacement. */
    @Redirect(method="waveActorDefeated",at=@At(value="INVOKE",
        target="Lme/copimine/fabric/RiftMobs$Riftling;setInvisible(Z)V"),require=1,allow=1)
    private void cm$delayObserverConceal(RiftMobs.Riftling actor,boolean hidden) {}
}
