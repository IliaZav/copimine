package me.copimine.client.waves12mixin;

import me.copimine.fabric.Protocol;
import me.copimine.client.RiftSpellGeometry;
import me.copimine.client.CarrierThreadMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=RiftSpellGeometry.class,remap=false)
abstract class CarrierThreadMixin {
    @Inject(method="emit",at=@At("HEAD"),cancellable=true,require=1,allow=1)
    private static void cm$thread(Protocol.Fx fx,double age,Vec3 camera,int detail,RiftSpellGeometry.Sink sink,CallbackInfo cb){
        if(fx.kind()!=2||!"charge_owner".equals(fx.label()))return;
        cb.cancel();
        var world=Minecraft.getInstance().level;
        if(world==null)return;
        Vec3 p=new Vec3(fx.x(),fx.y(),fx.z()),q=new Vec3(fx.a(),fx.b(),fx.c());
        if(!world.hasChunkAt(BlockPos.containing(p))||!world.hasChunkAt(BlockPos.containing(q)))return;
        if(world.clip(new ClipContext(p,q,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty())).getType()!=HitResult.Type.MISS)return;
        CarrierThreadMesh.emit(p.subtract(camera),q.subtract(camera),fx.color(),age,fx.ticks(),detail,sink);
    }
}
