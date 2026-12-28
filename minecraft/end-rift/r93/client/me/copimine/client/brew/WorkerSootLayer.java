package me.copimine.client.brew;
import java.util.*;import com.mojang.blaze3d.vertex.PoseStack;import net.minecraft.client.model.animal.golem.CopperGolemModel;import net.minecraft.client.renderer.SubmitNodeCollector;import net.minecraft.client.renderer.entity.RenderLayerParent;import net.minecraft.client.renderer.entity.layers.RenderLayer;import net.minecraft.client.renderer.entity.state.CopperGolemRenderState;import net.minecraft.resources.Identifier;import net.minecraft.world.entity.animal.golem.CopperGolem;import me.copimine.fabric.brew.BrewSoot;
/** Authored pixel grime cutout laid onto the moving original model, never a tint over the world. */
public final class WorkerSootLayer extends RenderLayer<CopperGolemRenderState,CopperGolemModel>{
 private static final Map<CopperGolemRenderState,Integer> bands=new WeakHashMap<>();private static final Identifier[] masks=new Identifier[8];static{for(int i=1;i<8;i++)masks[i]=Identifier.fromNamespaceAndPath("copimine","textures/entity/worker/soot_"+i+".png");}
 public WorkerSootLayer(RenderLayerParent<CopperGolemRenderState,CopperGolemModel> parent){super(parent);}
 public static void extract(CopperGolem g,CopperGolemRenderState s){int b=BrewSoot.band(g);if(b>0)bands.put(s,Math.min(7,b));else bands.remove(s);}
 public void submit(PoseStack pose,SubmitNodeCollector out,int light,CopperGolemRenderState state,float yaw,float pitch){int b=bands.getOrDefault(state,0);if(b==0||state.isInvisible)return;renderColoredCutoutModel(getParentModel(),masks[b],pose,out,light,state,-1,1);}
}
