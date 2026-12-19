package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

public final class LastSealLimbRender {
    static final Identifier ATLAS=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/end_rift_tentacle_hd.png");
    private record Tick(int stage,double age,double stageAge) {}
    private static final WeakHashMap<RiftStructures.StructureState,Tick> CLOCKS=new WeakHashMap<>();
    private LastSealLimbRender(){}

    /** Called from the original render-state extraction, never guessed by local elapsed wall time. */
    public static void authorClock(RiftStructures.StructureState s,int stage,double age,double stageAge) {
        CLOCKS.put(s,new Tick(stage,age,stageAge));
    }
    public static boolean submit(RiftStructures.StructureState s,PoseStack pose,SubmitNodeCollector out) {
        if(!LastSealLimbMesh.phaseIV(s.role))return false;
        var state=CLOCKS.get(s);
        if(state==null)state=new Tick(0,s.ageInTicks,0);
        var input=new LastSealLimbMesh.Input(s.role,s.growth,s.bend,s.dx,s.dz,s.spellHeight,
                new Vec3(s.gripX,s.gripY,s.gripZ),s.ageInTicks,s.distanceToCameraSq);
        var rig=ArtistTentacleRig.ordinary(input,state.stage,state.age,state.stageAge);
        if(rig!=null){
            int light=(s.lightCoords&0xF00000)|Math.max(s.lightCoords&0xF0,0x70);
            draw(rig,s.distanceToCameraSq<36*36,Vec3.ZERO,light,pose,out);
        }
        return true;
    }
    static void draw(ArtistTentacleRig.Rig rig,boolean close,Vec3 camera,int light,
                     PoseStack pose,SubmitNodeCollector out) {
        out.submitCustomGeometry(pose,RenderTypes.entityCutout(ATLAS),(m,b)->
             ArtistTentacleRig.emit(rig,close,(p,q,r,s)->{
                var a=p.p().subtract(camera);var c=q.p().subtract(camera);
                var d=r.p().subtract(camera);var e=s.p().subtract(camera);
                var n=c.subtract(a).cross(d.subtract(a)).normalize();
                if(n.lengthSqr()<.5)n=c.subtract(a).cross(e.subtract(a)).normalize();
                if(n.lengthSqr()<.5)return;
                vertex(m,b,p,a,n,light);vertex(m,b,q,c,n,light);
                vertex(m,b,r,d,n,light);vertex(m,b,s,e,n,light);
             }));
    }
    public static double cinematicWidth(double canonicalWidth){return LastSealLimbMesh.filmWidth(canonicalWidth);}
    private static void vertex(PoseStack.Pose stack,VertexConsumer out,ArtistTentacleRig.Corner c,Vec3 p,Vec3 n,int light) {
        out.addVertex(stack,(float)p.x,(float)p.y,(float)p.z)
           .setColor(0xffffffff).setUv(c.u(),c.v()).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
           .setNormal(stack,(float)n.x,(float)n.y,(float)n.z);
    }
}
