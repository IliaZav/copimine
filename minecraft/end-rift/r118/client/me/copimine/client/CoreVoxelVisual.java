package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** Existing physical lodestone remains the receiver; this is its existing Core entity's restrained artwork. */
public final class CoreVoxelVisual {
    private static RenderType tex(String name){
        return RenderTypes.entityCutout(Identifier.fromNamespaceAndPath("copimineclient","textures/entity/"+name+".png"));
    }
    private static final RenderType[] CORE={tex("rift_core_0"),tex("rift_core_1"),tex("rift_core_2"),tex("rift_core_3")};
    private CoreVoxelVisual(){}
    public static void submit(RiftStructures.StructureState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
        int charge=Math.clamp(s.hp,0,3);
        // Pixelated three-step crystal on the vanilla receiver, stationary and small.
        pose.pushPose();pose.translate(0,.08,0);
        out.submitCustomGeometry(pose,CORE[charge],(m,b)->{
            box(m,b,.25f,0,.19f);box(m,b,.38f,.19f,.67f);box(m,b,.25f,.67f,.86f);
        });
        pose.popPose();
    }
    private static void box(PoseStack.Pose m,VertexConsumer b,float r,float y,float Y){
        quad(m,b,r,y,-r,-r,y,-r,-r,Y,-r,r,Y,-r,0,0,-1,0xffd0c3d6);
        quad(m,b,-r,y,r,r,y,r,r,Y,r,-r,Y,r,0,0,1,0xffc7b9cd);
        quad(m,b,-r,y,-r,-r,y,r,-r,Y,r,-r,Y,-r,-1,0,0,0xffb4a1bf);
        quad(m,b,r,y,r,r,y,-r,r,Y,-r,r,Y,r,1,0,0,0xffb4a1bf);
        quad(m,b,-r,Y,-r,-r,Y,r,r,Y,r,r,Y,-r,0,1,0,0xffffffff);
        quad(m,b,-r,y,r,-r,y,-r,r,y,-r,r,y,r,0,-1,0,0xff877290);
    }
    private static void quad(PoseStack.Pose m,VertexConsumer b,float x0,float y0,float z0,float x1,float y1,float z1,
        float x2,float y2,float z2,float x3,float y3,float z3,float nx,float ny,float nz,int color){
        v(m,b,x0,y0,z0,0,1,nx,ny,nz,color);v(m,b,x1,y1,z1,1,1,nx,ny,nz,color);
        v(m,b,x2,y2,z2,1,0,nx,ny,nz,color);v(m,b,x3,y3,z3,0,0,nx,ny,nz,color);
    }
    private static void v(PoseStack.Pose m,VertexConsumer b,float x,float y,float z,float u,float v,float nx,float ny,float nz,int c){
        b.addVertex(m,x,y,z).setColor(c).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(m,nx,ny,nz);
    }
}
