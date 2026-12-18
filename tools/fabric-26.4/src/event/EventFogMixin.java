package me.copimine.client.input;

import me.copimine.client.EventHud;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A leased vanilla fog pass, not a darkness status, full-screen filter or shaderpack toggle. */
@Mixin(FogRenderer.class)
abstract class EventFogMixin {
    @Inject(method="setupFog",at=@At("RETURN"))
    private void copimine$leasedRiftFog(CallbackInfoReturnable<FogData> cir){
        if(!EventHud.exposedFog())return;
        var fog=cir.getReturnValue();
        fog.environmentalStart=Math.min(fog.environmentalStart,2.2f);
        fog.environmentalEnd=Math.min(fog.environmentalEnd,9.0f);
        fog.renderDistanceStart=Math.min(fog.renderDistanceStart,5.0f);
        fog.renderDistanceEnd=Math.min(fog.renderDistanceEnd,13.5f);
        fog.skyEnd=Math.min(fog.skyEnd,12.0f);
        fog.cloudEnd=Math.min(fog.cloudEnd,13.5f);
        fog.color=new Vector4f(.045f,.030f,.063f,1f);
    }
}
