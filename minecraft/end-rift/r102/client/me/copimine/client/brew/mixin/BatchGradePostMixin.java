package me.copimine.client.brew.mixin;
import java.util.Map;import com.mojang.renderpearl.api.buffers.GpuBuffer;import com.mojang.blaze3d.framegraph.FrameGraphBuilder;import com.mojang.blaze3d.resource.ResourceHandle;import com.mojang.blaze3d.pipeline.RenderTarget;import net.minecraft.resources.Identifier;import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.Minecraft;import net.minecraft.client.renderer.PostPass;import net.minecraft.client.renderer.MappableRingBuffer;import me.copimine.client.TripVisuals;import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Only alters our explicitly named UBO. Allocate once per cached pass, stage into the next ring slot and
 * close at the normal shader/resource reload; no hook into other mods' or vanilla post effects. */
@Mixin(PostPass.class) public abstract class BatchGradePostMixin {
 @Shadow @Final private Map<String,GpuBuffer> customUniforms;
 @Unique private MappableRingBuffer cm$gradeRing; @Unique private GpuBuffer cm$staticGrade;
 @Inject(method="addToFrame",at=@At("HEAD"))private void cm$update(FrameGraphBuilder graph,Map<Identifier,ResourceHandle<RenderTarget>> targets,GpuBufferSlice projection,CallbackInfo callback){
   final String name="CopimineTripEnvelope";if(!customUniforms.containsKey(name))return;
   if(cm$gradeRing==null){cm$staticGrade=customUniforms.get(name);cm$gradeRing=new MappableRingBuffer(()->"CopiMine batch envelope",GpuBuffer.USAGE_MAP_WRITE|GpuBuffer.USAGE_UNIFORM,16);}
   cm$gradeRing.rotate();GpuBuffer buf=cm$gradeRing.currentBuffer();Minecraft mc=Minecraft.getInstance();var p=mc.player;float strength=p==null?0:TripVisuals.intensity(p.getId());float time=p==null?0:TripVisuals.visualTime(p.getId());
   float comfort=mc.options.screenEffectScale().get().floatValue();
   try(var mapped=buf.map(false,true)){var data=mapped.data().order(java.nio.ByteOrder.nativeOrder());data.putFloat(0,strength);data.putFloat(4,time);data.putFloat(8,comfort);data.putFloat(12,0);}
   customUniforms.put(name,buf);
 }
 @Inject(method="close",at=@At("HEAD"))private void cm$close(CallbackInfo ci){if(cm$gradeRing!=null){customUniforms.put("CopimineTripEnvelope",cm$staticGrade);cm$gradeRing.close();cm$gradeRing=null;cm$staticGrade=null;}}
}
