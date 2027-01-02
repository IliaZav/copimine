package me.copimine.w4.clientmixin;

import me.copimine.fabric.event.WaveFourVisualMotion;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ThrownItemRenderer.class)
public abstract class W4FireballSpriteMixin {
    @Inject(method="extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/ThrownItemRenderState;F)V",at=@At("TAIL"),require=1)
    private void copimine$sprite(Entity entity,ThrownItemRenderState pose,float alpha,CallbackInfo ci){
        if(entity instanceof LargeFireball b){
            var v=WaveFourVisualMotion.sample(b,alpha);
            if(v!=null){pose.x=v.x;pose.y=v.y;pose.z=v.z;}
        }
    }
}
