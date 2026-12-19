package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

public final class LastSealLimbRender {
    private static final Identifier ATLAS=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/last_seal_limb.png");
    private LastSealLimbRender(){}
    public static boolean submit(RiftStructures.StructureState s,PoseStack pose,SubmitNodeCollector out) {
        if(!LastSealLimbMesh.phaseIV(s.role))return false;
        var input=new LastSealLimbMesh.Input(s.role,s.growth,s.bend,s.dx,s.dz,s.spellHeight,
                new Vec3(s.gripX,s.gripY,s.gripZ),s.ageInTicks,s.distanceToCameraSq);
        // Keep real sky light and a modest block-light floor. Never use emissive/fullbright.
        int light=(s.lightCoords&0xF00000)|Math.max(s.lightCoords&0xF0,0x70);
        out.submitCustomGeometry(pose,RenderTypes.entityCutout(ATLAS),(m,b)->
             LastSealLimbMesh.emit(input,(a,c,d,e,u0,v0,u1,v1,color)->{
                var n=c.subtract(a).cross(e.subtract(a)).normalize();
                if(n.lengthSqr()<.5)n=c.subtract(a).cross(d.subtract(a)).normalize();
                if(n.lengthSqr()<.5)return;
                vertex(m,b,a,n,u0,v0,color,light);vertex(m,b,c,n,u1,v0,color,light);
                vertex(m,b,d,n,u1,v1,color,light);vertex(m,b,e,n,u0,v1,color,light);
             }));
        return true;
    }
    public static double cinematicWidth(double canonicalWidth){return LastSealLimbMesh.filmWidth(canonicalWidth);}
    private static void vertex(PoseStack.Pose stack,VertexConsumer out,Vec3 p,Vec3 n,double u,double v,int tint,int light) {
        out.addVertex(stack,(float)p.x,(float)p.y,(float)p.z)
           .setColor(tint).setUv((float)u,(float)v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
           .setNormal(stack,(float)n.x,(float)n.y,(float)n.z);
    }
}
