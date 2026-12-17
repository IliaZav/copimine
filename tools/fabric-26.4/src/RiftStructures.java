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
        int hp=1, max=1;float dx,dz,bend;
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
                s.dx=arm.dx();s.dz=arm.dz();
                float k=Math.clamp(age<24?(age-15)/9:(42-age)/18,0,1);
                s.bend=k*k*(3-2*k);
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
            float t=s.ageInTicks;
            var stone=PORTAL_FRAME_CUT;
            var glow=PORTAL_GLOW;
            pose.pushPose();
            // frame
            out.submitCustomGeometry(pose,stone,(m,b)->{
                box(m,b,-2.6f,0,-.55f,-2.15f,7,.55f,0xFFFFFFFF);
                box(m,b,2.15f,0,-.55f,2.6f,7,.55f,0xFFFFFFFF);
                box(m,b,-2.6f,6.5f,-.55f,2.6f,7,.55f,0xFFFFFFFF);
                box(m,b,-2.6f,0,-.55f,2.6f,.35f,.55f,0xFFFFFFFF);
            });
            // three translucent, counter-scrolling membranes
            for(int layer=0;layer<3;layer++){
                float radius=1.25f-layer*.16f;
                float z=.0f+layer*.035f;
                float spin=t*(layer==1?-1.8f:2.4f);
                int alpha=layer==0?190:layer==1?130:90;
                pose.pushPose();
                pose.translate(0,3.5f,z);
                pose.mulPose(new org.joml.Matrix4f().rotation(Axis.ZP.rotationDegrees(spin)));
                out.submitCustomGeometry(pose,glow,(m,b)->{
                    int sides=28;
                    for(int i=0;i<sides;i++){
                        double a=Math.PI*2*i/sides,c=Math.PI*2*(i+1)/sides;
                        float x0=(float)Math.cos(a)*radius,y0=(float)Math.sin(a)*radius;
                        float x1=(float)Math.cos(c)*radius,y1=(float)Math.sin(c)*radius;
                        vertex(m,b,0,0,0,.5f,.5f,(alpha<<24)|0xD9B7FF);
                        vertex(m,b,x0,y0,0,.5f+(float)Math.cos(a)*.5f,.5f+(float)Math.sin(a)*.5f,(alpha<<24)|0x7B4DFF);
                        vertex(m,b,x1,y1,0,.5f+(float)Math.cos(c)*.5f,.5f+(float)Math.sin(c)*.5f,(alpha<<24)|0x7B4DFF);
                        vertex(m,b,x1,y1,0,.5f+(float)Math.cos(c)*.5f,.5f+(float)Math.sin(c)*.5f,(alpha<<24)|0xD9B7FF);
                    }
                });
                pose.popPose();
            }
            // rune bands travelling up the frame
            for(int i=0;i<8;i++){
                float y=1+(i+t*.045f)%5.2f;
                float side=(i%2==0)?-2.37f:2.37f;
                out.submitCustomGeometry(pose,glow,(m,b)->box(m,b,side-.08f,y,-.03f,side+.08f,y+.12f,.03f,
                        0xFFE5D4FF));
            }
            pose.popPose();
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
            float dx=s.dx*bend,dz=s.dz*bend;
            float height=8-7.4f*bend;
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
                    float bx=(float)Math.sin(f0*5+t*.012f)*.5f,bz=(float)Math.cos(f0*5+t*.012f)*.5f;
                    float wave0=f0*(1-f0)*(1-bend),wave1=f1*(1-f1)*(1-bend);
                    tubeSegment(m,b,r0,r1,y0,y1,dx*f0+wave0, dz*f0-wave0,
                        dx*f1+wave1,dz*f1-wave1,0xFFE3D4FF);
                }
            });
            out.submitCustomGeometry(pose,glow,(m,b)->{
                float r=.35f+(float)(Math.sin(t*.15f)*.05f);
                box(m,b,dx-r,height,dz-r,dx+r,height+.25f,dz+r,0xFFE8B7FF);
            });
            pose.popPose();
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