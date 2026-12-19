package me.copimine.fabric.waves12.mixin;

import java.util.ArrayList;
import java.util.List;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.waves12.WatcherDeathVisibility;
import me.copimine.fabric.WaveTwoRuptureFrame;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets="me.copimine.fabric.event.WaveTwoSpectres",remap=false)
abstract class WatcherRuptureVisibilityMixin {
    @Shadow @Final private ArrayList<?> ruptures;
    @Shadow private ServerLevel level;
    @Shadow private boolean eligible(ServerPlayer player){throw new AssertionError();}
    @Unique private int cm$priorRuptureCount;
    @Inject(method="defeated",at=@At("HEAD"),require=1,allow=1)
    private void cm$recordPriorRupture(RiftMobs.Riftling actor,long now,List<ServerPlayer> audience,CallbackInfo cb){
        cm$priorRuptureCount=ruptures.size();
    }
    @Inject(method="defeated",at=@At("RETURN"),require=1)
    private void cm$concealOnlyAfterReceipt(RiftMobs.Riftling actor,long now,List<ServerPlayer> audience,CallbackInfo cb){
        if(level==null||ruptures.size()!=cm$priorRuptureCount+1)return;
        boolean noVanillaWitness=true;
        for(var viewer:level.players()){
            if(viewer.hasDisconnected()||viewer.distanceToSqr(actor)>7056)continue;
            // Do not assume ordinary tracking is exactly the same audience as this private scene.
            if(!audience.contains(viewer)||!eligible(viewer)||
                    !ServerPlayNetworking.canSend(viewer,WaveTwoRuptureFrame.ID)){
                noVanillaWitness=false;break;
            }
        }
        if(WatcherDeathVisibility.mayHide(cm$priorRuptureCount,ruptures.size(),noVanillaWitness))actor.setInvisible(true);
    }
}
