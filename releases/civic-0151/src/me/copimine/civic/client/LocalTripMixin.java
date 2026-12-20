package me.copimine.civic.client;

import me.copimine.client.TripVisuals;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class LocalTripMixin {
    @Inject(method="extract",at=@At("TAIL"))
    private void civicTrip(DeltaTracker tracker,boolean renderLevel,CallbackInfo info){
        var client=Minecraft.getInstance();
        var player=client.player;
        if(!renderLevel||player==null||client.getCameraEntity()!=player||!player.isAlive()
                ||client.options.screenEffectScale().get()<=0)return;
        var id=TripVisuals.localEffect(player.getId(),player.getUUID());
        if(id==null)return;
        var effects=((GameRenderer)(Object)this).gameRenderState().requestedPostEffects;
        if(!effects.contains(id))effects.add(id);
    }
}
