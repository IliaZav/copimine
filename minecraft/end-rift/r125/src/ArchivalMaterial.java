package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.r6rig.mixin.RenderTypeFactory;

import me.copimine.cinematic.r7.R7PoseRig;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.EntityRenderPipelineVariant;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static me.copimine.cinematic.r6.R6PoseRig.ease;

/** A separate material for the scoped body and a small reflection on verified blackstone ceiling cells. */
final class ArchivalMaterial {
 private ArchivalMaterial(){}
 static final Identifier SHADER=Identifier.fromNamespaceAndPath("copimine_r7_rig","core/rapture_reflection");
 static final Identifier KEY=Identifier.fromNamespaceAndPath("copimine_r7_rig","pipeline/rapture_reflection");
 static final RenderType[] SKIN=new RenderType[6];
 static final Identifier STONE=Identifier.fromNamespaceAndPath("minecraft","textures/block/blackstone_top.png");
 static RenderType stone; static RenderPipeline pipeline;
 static RenderPipeline pipeline(){
  if(pipeline!=null)return pipeline;
  RenderPipeline base=RenderPipelines.entity(new RenderPipelines.EntityParameters(EntityRenderPipelineVariant.CUTOUT,null));
  var b=RenderPipeline.builder().withLocation(KEY).withCull(base.isCull()).withPolygonMode(base.getPolygonMode())
    .withPrimitiveTopology(base.getPrimitiveTopology()).withDepthStencilState(base.getDepthStencilState()).withPushConstantSize(base.pushConstantSize())
    .withVertexShader(base.getShaders().get(ShaderType.VERTEX)).withFragmentShader(SHADER);
  base.getBindGroupLayouts().forEach(b::withBindGroupLayout);
  var v=base.getVertexFormatBindings(); for(int i=0;i<v.size();i++)b.withVertexBinding(i,v.get(i));
  var c=base.getColorTargetStates();for(int i=0;i<c.size();i++)if(c.get(i)!=null)b.withColorTargetState(i,c.get(i));else b.withUnusedColorTargetState(i);
  base.getShaderDefines().flags().forEach(b::withShaderDefine);
  base.getShaderDefines().values().forEach((k,s)->{
   if(s.matches("-?\\d+"))b.withShaderDefine(k,Integer.parseInt(s));
   else b.withShaderDefine(k,Float.parseFloat(s));
  });
  return pipeline=b.build();
 }
 static RenderType type(Identifier atlas,boolean stone){
  var s=RenderSetup.nonOitBuilder(pipeline()).withTexture("Sampler0",atlas).useLightmap().useOverlay();
  if(!stone)s.affectsCrumbling().setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE);
  return RenderTypeFactory.r7$make(stone?"r7_signed_vault_reflection":"r7_guardian_reflection",s.createRenderSetup());
 }
 static RenderType skin(int i){
  if(i<0||i>5)throw new IllegalArgumentException("R1 art tier");
  if(SKIN[i]==null){String tail=i==0?"":"_stage"+i;
   SKIN[i]=type(Identifier.fromNamespaceAndPath("copimineclient","textures/entity/end_rift_user_boss"+tail+".png"),false);}
  return SKIN[i];
 }

 static RenderType bind(Identifier id,SealSceneGripRenderer.Presentation p){return p==null?net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(id):skin(ExactR10.atlas(p));}
 static void scale(NativeRenderers.FormState f,PoseStack p){if(f.lastSeal==null)GuardVisualHooks.scale(f,p);}
 static double weight(double real,double ny,double nx,double nz,double y){double art=ExactR10.art(real);double g=ease(79,170,art)*(1-ease(710,820,art));double top=.91*Math.sqrt(Math.clamp(-ny,0.,1.)),rim=.69*Math.pow(Math.max(0,Math.abs(nz*.76+nx*.65)),.68);return Math.clamp(g*(top+(1-top)*rim+.15*ease(54,63,-y)*rim),0,1);}
}
