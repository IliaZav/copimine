package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SiegeArrowVisual;
import me.copimine.fabric.SiegeBallistics;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.phys.Vec3;

public final class SiegeMunitionRenderer {
    public static final Identifier ATLAS=Identifier.fromNamespaceAndPath("copimine","textures/effect/siege_munitions.png");
    private static final class ArrowLayers {
        static final RenderType HULL=RenderTypes.entityCutoutCull(ATLAS);
        static final RenderType WAKE=RenderTypes.entityTranslucentEmissive(ATLAS);
    }

    public static final class ArrowFrame {
        private final SiegeArrowVisual style;
        private final SiegeMunitionMesh.Basis basis;
        private final boolean grounded;
        private final double speed;
        private ArrowFrame(SiegeArrowVisual style,SiegeMunitionMesh.Basis basis,boolean grounded,double speed){
            this.style=style;this.basis=basis;this.grounded=grounded;this.speed=speed;
        }
    }
    public interface ArrowFrameAccess {
        void copimine$munitionFrame(ArrowFrame frame);
        ArrowFrame copimine$munitionFrame();
    }

    private SiegeMunitionRenderer(){}

    /** Stable owner gate as well as a server-only marker: named ordinary arrows are never hijacked. */
    public static boolean supportedOwner(boolean ownerPresent,boolean spire,boolean waveSixSkeleton){
        return !ownerPresent||spire||waveSixSkeleton;
    }

    public static ArrowFrame extract(Arrow arrow,ArrowRenderState state,boolean grounded){
        var style=SiegeArrowVisual.decode(arrow.getCustomName());
        if(style==null)return null;
        state.nameTag=null;
        state.scoreText=null;
        var owner=arrow.getOwner();
        if(!supportedOwner(owner!=null,owner instanceof RiftMobs.Harbinger,
                owner instanceof RiftMobs.Riftling guard&&guard.role()==6&&guard.variant()==2))return null;
        var packet=arrow.getDeltaMovement();
        var actual=arrow.position().subtract(arrow.oldPosition());
        var basis=SiegeMunitionMesh.arrowBasis(packet,actual,state.yRot,state.xRot,grounded);
        if(basis==null)return null;
        boolean goodPacket=SiegeMunitionMesh.finite(packet)&&packet.lengthSqr()>.01&&packet.lengthSqr()<64;
        boolean goodActual=SiegeMunitionMesh.finite(actual)&&actual.lengthSqr()>.01&&actual.lengthSqr()<64;
        double speed=goodPacket?packet.length():goodActual?actual.length():0;
        return new ArrowFrame(style,basis,grounded,speed);
    }

    public static void submitArrow(ArrowFrame frame,ArrowRenderState state,PoseStack pose,SubmitNodeCollector out){
        // Keep the medieval material under scene lighting; only the moving wake emits.
        int light=state.lightCoords;
        out.submitCustomGeometry(pose,ArrowLayers.HULL,(m,b)->
                SiegeMunitionMesh.emitArrow(frame.style,frame.basis,frame.speed,frame.grounded,false,sink(m,b,light)));
        if(!frame.grounded&&frame.speed>=.10)out.submitCustomGeometry(pose,ArrowLayers.WAKE,(m,b)->
                SiegeMunitionMesh.emitArrow(frame.style,frame.basis,frame.speed,false,true,sink(m,b,0xF000F0)));
    }

    public static void drawBattery(PoseStack.Pose matrix,VertexConsumer out,Protocol.Fx fx,double age,
                                   Vec3 camera,int detail,boolean trail){
        var flight=battery(fx,camera);
        if(flight!=null)SiegeMunitionMesh.emit(flight,age,detail,trail,sink(matrix,out,0xF000F0));
    }
    static SiegeBallistics battery(Protocol.Fx fx,Vec3 camera){
        if(fx.kind()!=Protocol.Fx.BATTERY || fx.ticks()<=0 || !SiegeMunitionMesh.finite(camera))return null;
        boolean cannon=SiegeFxIds.cannon(fx.label());
        if(!cannon&&!fx.label().equals("stone")
                && !(fx.label().startsWith("stone:")&&SiegeFxIds.identified(fx.label())))return null;
        var from=new Vec3(fx.x(),fx.y(),fx.z()).subtract(camera);
        var target=new Vec3(fx.a(),fx.b(),fx.c()).subtract(camera);
        if(!SiegeMunitionMesh.finite(from)||!SiegeMunitionMesh.finite(target))return null;
        var path=new SiegeBallistics(from,target,cannon);
        return fx.ticks()==path.duration()?path:null;
    }

    private static SiegeMunitionMesh.Sink sink(PoseStack.Pose m,VertexConsumer out,int light){
        return (a,b,c,d,normal)->{
            vertex(m,out,a,normal,light);vertex(m,out,b,normal,light);
            vertex(m,out,c,normal,light);vertex(m,out,d,normal,light);
        };
    }
    private static void vertex(PoseStack.Pose m,VertexConsumer out,SiegeMunitionMesh.Vertex v,Vec3 normal,int light){
        var p=v.pos();
        out.addVertex(m,(float)p.x,(float)p.y,(float)p.z).setColor(v.argb()).setUv(v.u(),v.v())
                .setLight(light).setOverlay(OverlayTexture.NO_OVERLAY).setNormal(m,(float)normal.x,(float)normal.y,(float)normal.z);
    }
}
