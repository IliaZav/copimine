package me.copimine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import me.copimine.fabric.RiftMobs;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/**
 * Authored meshes for the encounter constructions. These replace the first
 * prototype's single textured cube: every object has its own silhouette,
 * animated layers and a damage-aware texture.
 */
public final class RiftStructures {
    private static final Identifier CORE=tex("heart_lit");
    private static final Identifier CORE_READY=tex("heart");
    private static final Identifier PORTAL=tex("end_event_ritual_membrane");
    private static final Identifier PORTAL_FRAME=tex("end_event_ritual_shell");
    private static final Identifier OBELISK_FULL=tex("end_event_rift_obelisk_full");
    private static final Identifier OBELISK_DAMAGED=tex("end_event_rift_obelisk_damaged");
    private static final Identifier OBELISK_CRITICAL=tex("end_event_rift_obelisk_critical");
    private static final Identifier TENTACLE=tex("end_rift_tentacle_hd");
    private static final RenderType CORE_CUT=RenderTypes.entityCutout(CORE);
    private static final RenderType CORE_GLOW=RenderTypes.entityTranslucentEmissive(CORE);
    private static final RenderType CORE_READY_CUT=RenderTypes.entityCutout(CORE_READY);
    private static final RenderType PORTAL_CUT=RenderTypes.entityCutout(PORTAL);
    private static final RenderType PORTAL_FRAME_CUT=RenderTypes.entityCutout(PORTAL_FRAME);
    private static final RenderType PORTAL_GLOW=RenderTypes.entityTranslucentEmissive(PORTAL);
    private static final RenderType OBELISK_FULL_CUT=RenderTypes.entityCutout(OBELISK_FULL);
    private static final RenderType OBELISK_DAMAGED_CUT=RenderTypes.entityCutout(OBELISK_DAMAGED);
    private static final RenderType OBELISK_CRITICAL_CUT=RenderTypes.entityCutout(OBELISK_CRITICAL);
    private static final RenderType OBELISK_FULL_GLOW=RenderTypes.entityTranslucentEmissive(OBELISK_FULL);
    private static final RenderType OBELISK_DAMAGED_GLOW=RenderTypes.entityTranslucentEmissive(OBELISK_DAMAGED);
    private static final RenderType OBELISK_CRITICAL_GLOW=RenderTypes.entityTranslucentEmissive(OBELISK_CRITICAL);
    private static final RenderType TENTACLE_CUT=RenderTypes.entityCutout(TENTACLE);
    private static final RenderType TENTACLE_GLOW=RenderTypes.entityTranslucentEmissive(TENTACLE);

    private RiftStructures() {}

    private static Identifier tex(String name){
        return Identifier.fromNamespaceAndPath("copimineclient","textures/entity/"+name+".png");
    }

    public static final class StructureState extends EntityRenderState {
        int hp=1, max=1;float dx,dz,bend,growth,wind;int role; float gripX,gripY,gripZ,spellHeight;
    }

    private abstract static class Base<T extends net.minecraft.world.entity.Entity>
            extends EntityRenderer<T,StructureState> {
        protected Base(EntityRendererProvider.Context c){super(c);}
        public StructureState createRenderState(){return new StructureState();}
        @Override public void extractRenderState(T actor,StructureState s,float partial){
            super.extractRenderState(actor,s,partial);
            if(actor instanceof RiftMobs.Structure structure){
                s.hp=structure.hp();s.max=Math.max(1,structure.maxHp());
            }else if(actor instanceof RiftMobs.Tentacle arm){
                float age=arm.elapsed()+partial;
                s.role=arm.role();
                s.growth=Math.clamp((arm.tickCount+partial)/(s.role==24?22f:10f),0,1);
                s.wind=s.role==24?Math.clamp(Math.min(age/15,(24-age)/9),0,1):0;
                s.dx=arm.dx();s.dz=arm.dz();
                float k=Math.clamp(age<24?(age-15)/9:(42-age)/18,0,1);
                s.bend=s.role==24?k*k*(3-2*k):0;
                s.gripX=s.gripY=s.gripZ=s.spellHeight=0;
                if(s.role==20){
                    var shape=(float)me.copimine.fabric.GuardianArc.shape(age);
                    double a=me.copimine.fabric.GuardianArc.heading(0,age-me.copimine.fabric.GuardianArc.WARNING);
                    double reach=Math.max(2.1,s.dx);
                    s.dx=(float)(Math.cos(a)*reach);
                    s.dz=(float)(Math.sin(a)*reach);
                    s.bend=shape;s.spellHeight=6.4f-5.73f*shape;
                    s.growth*=1-Math.clamp((age-89)/20,0,1);
                }
                if(s.role==22||s.role==23){
                    float strike=Math.clamp((age-29)/7,0,1);
                    s.growth=Math.clamp(age/21,0,1)*(1-Math.clamp((age-40)/18,0,1));
                    s.spellHeight=(s.role==22?3.2f:2.1f)+(s.role==22?3.6f:2.8f)*strike;
                    double a=arm.variant()*2.39996323;
                    s.dx=(float)Math.cos(a)*1.3f;s.dz=(float)Math.sin(a)*1.3f;
                    s.bend=.43f*(1-strike);
                }
                if(s.role==21){
                    float life=arm.gripAge()+partial;
                    var direction=new net.minecraft.world.phys.Vec3(arm.dx(),0,arm.dz());
                    var finalTip=me.copimine.fabric.KaguneGrip.hook(direction,1);
                    if(arm.gripStage()==1 || arm.gripStage()==3){
                        var hook=arm.gripStage()==3?finalTip:me.copimine.fabric.KaguneGrip.hook(direction,life/32);
                        float coil=arm.gripStage()==3?Math.clamp(life/8,0,1):0;
                        s.gripX=(float)(hook.x-direction.x*.48*coil);
                        s.gripY=(float)hook.y+1.35f+.28f*coil;
                        s.gripZ=(float)(hook.z-direction.z*.48*coil);
                        s.bend=.92f;
                    }else if(arm.gripStage()==4){
                        float release=Math.clamp(life/7,0,1);
                        double extension=-.48+2.0*Math.sin(release*Math.PI/2);
                        s.gripX=(float)(finalTip.x+direction.x*extension);
                        s.gripZ=(float)(finalTip.z+direction.z*extension);
                        s.gripY=(float)finalTip.y+1.35f+.28f*(1-release);
                        s.growth*=1-Math.clamp((life-7)/19,0,1);s.bend=.92f;
                    }else if(arm.gripStage()==2 || arm.gripStage()==5){
                        s.growth*=1-Math.clamp(life/16,0,1);
                        if(arm.gripStage()==2){
                            s.gripX=(float)finalTip.x;s.gripY=(float)finalTip.y+1.35f;s.gripZ=(float)finalTip.z;
                            s.bend=.92f;
                        }
                    }
                }
            }
        }
        protected static void vertex(PoseStack.Pose pose,VertexConsumer out,
                                     float x,float y,float z,float u,float v,int color){
            out.addVertex(pose,x,y,z).setColor(color).setUv(u,v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
                    .setNormal(pose,0,1,0);
        }
        protected static void quad(PoseStack.Pose pose,VertexConsumer out,
                                   float x0,float y0,float z0,float x1,float y1,float z1,
                                   float x2,float y2,float z2,float x3,float y3,float z3,
                                   float u0,float v0,float u1,float v1,int color){
            vertex(pose,out,x0,y0,z0,u0,v0,color);
            vertex(pose,out,x1,y1,z1,u1,v0,color);
            vertex(pose,out,x2,y2,z2,u1,v1,color);
            vertex(pose,out,x3,y3,z3,u0,v1,color);
        }
        /** A tapered n-gon tube between two heights. */
        protected static void tube(PoseStack.Pose pose,VertexConsumer out,int sides,
                                   float y0,float y1,float r0,float r1,
                                   float bendX,float bendZ,int color){
            for(int i=0;i<sides;i++){
                double a=Math.PI*2*i/sides,b=Math.PI*2*(i+1)/sides;
                float x0=(float)(Math.cos(a)*r0),z0=(float)(Math.sin(a)*r0);
                float x1=(float)(Math.cos(b)*r0),z1=(float)(Math.sin(b)*r0);
                float x2=(float)(Math.cos(b)*r1+bendX),z2=(float)(Math.sin(b)*r1+bendZ);
                float x3=(float)(Math.cos(a)*r1+bendX),z3=(float)(Math.sin(a)*r1+bendZ);
                quad(pose,out,x0,y0,z0,x1,y0,z1,x2,y1,z2,x3,y1,z3,
                        i/(float)sides,0,(i+1)/(float)sides,1,color);
            }
        }
    }

    public static final class SealRenderer extends Base<RiftMobs.Seal> {
        private static final RenderType IDLE=RenderTypes.entityTranslucentEmissive(tex("seal"));
        private static final RenderType LIT=RenderTypes.entityTranslucentEmissive(tex("seal_lit"));
        public SealRenderer(EntityRendererProvider.Context context){super(context);}
        @Override public void submit(StructureState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            float progress=s.hp/(float)s.max;
            float age=s.ageInTicks;
            pose.pushPose();
            pose.translate(0,.045,0);
            pose.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(age*.35f)));
            out.submitCustomGeometry(pose,s.hp>0?LIT:IDLE,(m,b)->{
                quad(m,b,-3,0,-3,-3,0,3,3,0,3,3,0,-3,0,0,1,1,-1);
                for(int i=0;i<20;i++){
                    double a=Math.PI*i/10;
                    float x=2.2f*(float)Math.cos(a),z=2.2f*(float)Math.sin(a);
                    float h=.06f+(i<20*progress?.32f:.02f)+.03f*(float)Math.sin(age*.1+i);
                    box(m,b,x-.07f,.01f,z-.07f,x+.07f,h,z+.07f,i<20*progress?0xff7cfff6:0x995d48ad);
                }
            });
            pose.popPose();
        }
    }

    /** Floating crystal with three counter-rotating rune rings. */
    public static final class CoreRenderer extends Base<RiftMobs.Core> {
        public CoreRenderer(EntityRendererProvider.Context c){super(c);}
        @Override public void submit(StructureState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            float t=s.ageInTicks;
            var cut=s.hp==0?CORE_READY_CUT:CORE_CUT;
            var glow=CORE_GLOW;
            pose.pushPose();
            pose.translate(0,1.15+Math.sin(t*.06)*.12,0);
            pose.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(t*(.6f+.22f*s.hp))));
            out.submitCustomGeometry(pose,cut,(m,b)->{
                // Octahedral crystal, each face spans the material
                for(int i=0;i<4;i++){
                    double a=Math.PI/2*i,bAngle=Math.PI/2*(i+1);
                    float x0=(float)Math.cos(a)*.72f,z0=(float)Math.sin(a)*.72f;
                    float x1=(float)Math.cos(bAngle)*.72f,z1=(float)Math.sin(bAngle)*.72f;
                    quad(m,b,0,1.15f,0,x0,0,z0,x1,0,z1,x1,0,z1,.25f,.25f,.5f,.75f,-1);
                    quad(m,b,x0,0,z0,x1,0,z1,0,-1.15f,0,0,-1.15f,0,.5f,.25f,.75f,.75f,-1);
                }
            });
            for(int ring=0;ring<3;ring++){
                float radius=.95f+ring*.18f, y=.15f+ring*.55f;
                final float radiusFinal=radius;
                float spin=t*(ring%2==0?.7f:-.55f)+ring*40;
                final int colorFinal=ring<s.hp?0xff8afff6:0xbba18ada;
                pose.pushPose();
                pose.translate(0,(ring-1)*.34,0);
                pose.mulPose(new org.joml.Matrix4f().rotation(Axis.XP.rotationDegrees(25+ring*45)));
                pose.mulPose(new org.joml.Matrix4f().rotation(Axis.YP.rotationDegrees(spin)));
                out.submitCustomGeometry(pose,glow,(m,b)->ring(m,b,radiusFinal,.085f,colorFinal));
                pose.popPose();
            }
            pose.popPose();
        }
        private static void ring(PoseStack.Pose m,VertexConsumer b,float r,float h,int color){
            int n=32;
            for(int i=0;i<n;i++){
                double a=Math.PI*2*i/n,c=Math.PI*2*(i+1)/n;
                float x0=(float)Math.cos(a)*r,z0=(float)Math.sin(a)*r;
                float x1=(float)Math.cos(c)*r,z1=(float)Math.sin(c)*r;
                quad(m,b,x0,0,z0,x1,0,z1,x1,h,z1,x0,h,z0,0,0,1,1,color);
            }
        }
    }

    /** A real gate: stone frame, recessed swirl surface, moving rune bands. */
    public static final class PortalRenderer extends Base<RiftMobs.Portal> {
        public PortalRenderer(EntityRendererProvider.Context c){super(c);}
        @Override public void submit(StructureState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            // The server places the frame and animated field in the block grid.
        }
    }

    /** Tapered obelisk with a cap, cracks and the damage texture. */
    public static final class ObeliskRenderer extends Base<RiftMobs.Obelisk> {
        public ObeliskRenderer(EntityRendererProvider.Context c){super(c);}
        @Override public void submit(StructureState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            Identifier texture=s.hp<=1?OBELISK_CRITICAL:s.hp<s.max?OBELISK_DAMAGED:OBELISK_FULL;
            var cut=s.hp<=1?OBELISK_CRITICAL_CUT:s.hp<s.max?OBELISK_DAMAGED_CUT:OBELISK_FULL_CUT;
            var glow=s.hp<=1?OBELISK_CRITICAL_GLOW:s.hp<s.max?OBELISK_DAMAGED_GLOW:OBELISK_FULL_GLOW;
            float t=s.ageInTicks;
            pose.pushPose();
            out.submitCustomGeometry(pose,cut,(m,b)->{
                box(m,b,-1.5f,0,-1.5f,1.5f,.45f,1.5f,0xFFFFFFFF);
                tube(m,b,4,.45f,4.3f,1.55f,.72f,0,0,0xFFFFFFFF);
                tube(m,b,4,4.3f,5.0f,.72f,.32f,0,0,0xFFFFFFFF);
                box(m,b,-.36f,5.0f,-.36f,.36f,5.45f,.36f,0xFFFFFFFF);
            });
            // vertical energy seams and a slow cap halo
            out.submitCustomGeometry(pose,glow,(m,b)->{
                for(int i=0;i<4;i++){
                    double a=Math.PI/2*i;
                    float x=(float)Math.cos(a)*.95f,z=(float)Math.sin(a)*.95f;
                    box(m,b,x-.06f,.55f,z-.06f,x+.06f,4.1f,z+.06f,0xA9C9FF);
                }
                float r=.65f+(float)(Math.sin(t*.08f)*.12f);
                ring(m,b,4.9f,r,.035f,0xC7E7FF);
            });
            pose.popPose();
        }
        private static void ring(PoseStack.Pose m,VertexConsumer b,float y,float r,float h,int color){
            int n=24;
            for(int i=0;i<n;i++){
                double a=Math.PI*2*i/n,c=Math.PI*2*(i+1)/n;
                float x0=(float)Math.cos(a)*r,z0=(float)Math.sin(a)*r;
                float x1=(float)Math.cos(c)*r,z1=(float)Math.sin(c)*r;
                quad(m,b,x0,y,z0,x1,y,z1,x1,y+h,z1,x0,y+h,z0,0,0,1,1,color);
            }
        }
    }

    /** Thick, tapered tentacle tube with a glowing tip. */
    public static final class TentacleRenderer extends Base<RiftMobs.Tentacle> {
        public TentacleRenderer(EntityRendererProvider.Context c){super(c);}
        @Override public void submit(StructureState s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
            float bend=s.bend;
            float dx=s.role==21?s.gripX*s.growth:s.dx*bend,dz=s.role==21?s.gripZ*s.growth:s.dz*bend;
            float growth=s.growth*s.growth*(3-2*s.growth);
            float height=(s.role==21?(s.gripY>0?s.gripY:1.55f):s.spellHeight>0?s.spellHeight:(8-7.4f*bend))*growth;
            float ax=s.dx*s.wind*-.19f,az=s.dz*s.wind*-.19f;
            var cut=TENTACLE_CUT;
            var glow=TENTACLE_GLOW;
            float t=s.ageInTicks;
            pose.pushPose();
            out.submitCustomGeometry(pose,cut,(m,b)->{
                int n=16;
                for(int i=0;i<n;i++){
                    float f0=i/(float)n,f1=(i+1)/(float)n;
                    float y0=f0*height,y1=f1*height;
                    float r0=.8f*(1-f0*.65f),r1=.8f*(1-f1*.65f);
                    float wave0=flex(f0,t,bend),wave1=flex(f1,t,bend);
                    float px=dx*f0+ax*f0*f0+wave0,pz=dz*f0+az*f0*f0-wave0;
                    float qx=dx*f1+ax*f1*f1+wave1,qz=dz*f1+az*f1*f1-wave1;
                    tubeSegment(m,b,r0,r1,y0,y1,px,pz,qx,qz,i%4==0?0xff745285:0xffe6d9fc);
                    if(i%3==1){
                        float side=i%2==0?1:-1;
                        tubeSegment(m,b,r0*.46f,.018f,y0,y1+.24f,px+side*r0*.76f,pz,
                            qx+side*r0*1.76f,qz-.13f,0xffcbb6db);
                    }
                }
            });
            out.submitCustomGeometry(pose,glow,(m,b)->{
                float r=.35f+(float)(Math.sin(t*.15f)*.05f);
                float x=dx+ax,z=dz+az;
                tubeSegment(m,b,r,.04f,height-.12f,height+.65f,x,z,x,z,0xffefd6ff);
                if(s.role==24 || s.role==21)for(int i=1;i<=3;i++){
                    float y=Math.min(height, (float)RiftMobs.Tentacle.vulnerableHeight(s.role))*i*.22f;
                    float u=y/Math.max(.01f,height);
                    float px=dx*u+ax*u*u+flex(u,t,bend),pz=dz*u+az*u*u-flex(u,t,bend);
                    tubeSegment(m,b,.81f,.81f,y,y+.09f,px,pz,px,pz,s.wind>.2?0xffffa976:0xffd49aff);
                }
            });
            pose.popPose();
        }
        private static float flex(float u,float t,float bend){
            return u*(1-u)*(1-bend)*(2.2f+(float)Math.sin(u*6-t*.09)*1.6f);
        }
        private static void tubeSegment(PoseStack.Pose m,VertexConsumer b,float r0,float r1,
                                        float y0,float y1,float ax,float az,float bx,float bz,int color){
            int sides=8;
            for(int i=0;i<sides;i++){
                double a=Math.PI*2*i/sides,c=Math.PI*2*(i+1)/sides;
                float x0=(float)Math.cos(a)*r0,z0=(float)Math.sin(a)*r0;
                float x1=(float)Math.cos(c)*r0,z1=(float)Math.sin(c)*r0;
                float x2=(float)Math.cos(c)*r1+bx,z2=(float)Math.sin(c)*r1+bz;
                float x3=(float)Math.cos(a)*r1+bx,z3=(float)Math.sin(a)*r1+bz;
                quad(m,b,x0+ax,y0,z0+az,x1+ax,y0,z1+az,x2,y1,z2,x3,y1,z3,
                        i/(float)sides,0,(i+1)/(float)sides,1,color);
            }
        }
    }

    private static void box(PoseStack.Pose m,VertexConsumer b,
                            float x0,float y0,float z0,float x1,float y1,float z1,int color){
        Base.quad(m,b,x0,y0,z0,x1,y0,z0,x1,y1,z0,x0,y1,z0,0,0,1,1,color);
        Base.quad(m,b,x1,y0,z1,x0,y0,z1,x0,y1,z1,x1,y1,z1,0,0,1,1,color);
        Base.quad(m,b,x0,y0,z1,x0,y0,z0,x0,y1,z0,x0,y1,z1,0,0,1,1,color);
        Base.quad(m,b,x1,y0,z0,x1,y0,z1,x1,y1,z1,x1,y1,z0,0,0,1,1,color);
        Base.quad(m,b,x0,y1,z0,x1,y1,z0,x1,y1,z1,x0,y1,z1,0,0,1,1,color);
        Base.quad(m,b,x0,y0,z1,x1,y0,z1,x1,y0,z0,x0,y0,z0,0,0,1,1,color);
    }
}