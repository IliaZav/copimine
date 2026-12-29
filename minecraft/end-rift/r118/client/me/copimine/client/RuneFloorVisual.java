package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;

/** Static pixel-art floor marks; both initial and inter-wave seals use their existing radius. */
public final class RuneFloorVisual {
    private static RenderType mark(String name){
        return RenderTypes.entityTranslucentEmissive(Identifier.fromNamespaceAndPath("copimineclient","textures/entity/"+name+".png"));
    }
    private static final RenderType IDLE=mark("floor_rune"),
        LIT=mark("floor_rune_lit");
    private RuneFloorVisual(){}
    public static void submit(RiftStructures.StructureState s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera){
        float r=s.max==1?1.5f:3f;
        // Exact old footprint and logical HP; no particles, spinning disk, columns, or physical buttons.
        pose.pushPose();
        pose.translate(0,.022,0);
        out.submitCustomGeometry(pose,s.hp>0?LIT:IDLE,(m,b)->{
            v(m,b,-r,-r,0,0);v(m,b,-r,r,0,1);v(m,b,r,r,1,1);v(m,b,r,-r,1,0);
        });
        pose.popPose();
    }
    private static void v(PoseStack.Pose m,VertexConsumer b,float x,float z,float u,float v){
        b.addVertex(m,x,0,z).setColor(-1).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(m,0,1,0);
    }
}
