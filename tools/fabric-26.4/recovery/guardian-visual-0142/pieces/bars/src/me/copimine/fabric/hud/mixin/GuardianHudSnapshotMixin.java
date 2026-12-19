package me.copimine.fabric.hud.mixin;

import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.hud.GuardianHudFrame;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value=RiftService.class,remap=false)
abstract class GuardianHudSnapshotMixin {
    @Redirect(method="state(Lnet/minecraft/server/level/ServerPlayer;Z)V",
      at=@At(value="INVOKE",target="Lnet/fabricmc/fabric/api/networking/v1/ServerPlayNetworking;send(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V"),
      require=1,allow=1)
    private void copimine$guardianSnapshot(ServerPlayer viewer,CustomPacketPayload payload){
        // Leave the original data and order untouched for *every* receiver.
        ServerPlayNetworking.send(viewer,payload);
        if(!(payload instanceof Protocol.State snapshot)||snapshot.generation()<=0||snapshot.wave()!=8
                ||(snapshot.flags()&Protocol.State.FLAG_BOSS)==0||snapshot.bossHealth()<=0
                ||viewer.isSpectator()||!ServerPlayNetworking.canSend(viewer,GuardianHudFrame.ID))return;
        var encounter=(RiftService)(Object)this;
        if(encounter.phase()!=EventPhase.BOSS_ACTIVE||!encounter.bossParticipant(viewer))return;
        var boss=encounter.bossMob(); var world=encounter.bossWorld();
        if(boss==null||world==null||boss.level()!=viewer.level()||!boss.isAlive())return;
        float hp=boss.getHealth(),max=boss.getMaxHealth();
        if(!Float.isFinite(hp)||!Float.isFinite(max)||hp<=0||max<=0||hp>max)return;
        // Exact Fabric baseline has no combat-root shield. Structural anchors are
        // already transmitted separately; do not infer combat immunity from them.
        int mode=encounter.bossVulnerable(boss)?GuardianHudFrame.OPEN:GuardianHudFrame.TRANSITION;
        ServerPlayNetworking.send(viewer,new GuardianHudFrame(snapshot.generation(),snapshot.gameTime(),boss.phase(),hp,max,mode));
    }
}
