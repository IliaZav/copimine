package me.copimine.client;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.Protocol;

/** Local-space continuous tubes with shared rings. No entities, world reads or texture uploads. */
final class ArenaCrown {
    private static final int SIDES=8;
    private static final double TAU=Math.PI*2;
    private static final double[] SIN=new double[SIDES],COS=new double[SIDES];
    static {
        for(int i=0;i<SIDES;i++){SIN[i]=Math.sin(i*TAU/SIDES);COS[i]=Math.cos(i*TAU/SIDES);}
    }
    static void draw(PoseStack.Pose pose,VertexConsumer out,Protocol.Fx f,double elapsed,Vec3 camera,boolean light){
        double cx=f.x()-camera.x,cy=f.y()-camera.y,cz=f.z()-camera.z;
        double age=elapsed+f.c(), radius=f.a(), roof=f.b();
        boolean abyss=f.label().equals("abyss");
        double[] previous=new double[SIDES*3],ring=new double[SIDES*3];
        if(abyss && light){
            eclipse(pose,out,cx,cy,cz,roof,radius,age);
            return;
        }
        int arms=light?3:8;
        for(int arm=0;arm<arms;arm++){
            double growth=Math.clamp((age-arm*6)/(light?46:135),0,1);
            if(growth<=0)continue;
            growth=growth*growth*(3-2*growth);
            int steps=light?64:24;
            for(int i=0;i<=steps;i++){
                double p=i/(double)steps,u=growth*p;
                double a=light?TAU*u+age*(arm%2==0?.005:-.007):arm*TAU/arms+(arm%2==0?1:-1)*u*1.34;
                double sin=Math.sin(a),cos=Math.cos(a);
                double pulse=Math.sin(age*.045-u*9+arm);
                double r=light?radius*(.12+arm*.105):radius*(.97-.105*Math.sin(u*3.14)-.48*Math.pow(u,4))+.42*pulse;
                double y=light?roof-3+Math.sin(a*(arm+1)+age*.03)*(1+arm*.65):
                        -2+u*(roof-.4)+Math.sin(u*5+arm*.8)*1.35+pulse*.36;
                double width=light?.19+.08*pulse:(2.15-1.95*p)*(1+.09*pulse+.13*Math.cos(u*47))*Math.min(1,growth*4);
                double x=cx+cos*r,z=cz+sin*r;
                for(int j=0;j<SIDES;j++){
                    double rad=width*COS[j],up=width*SIN[j];
                    ring[3*j]=x+rad*cos+up*sin*(light?0:.45);
                    ring[3*j+1]=cy+y+up;
                    ring[3*j+2]=z+rad*sin-up*cos*(light?0:.45);
                }
                if(i!=0)for(int j=0;j<SIDES;j++){
                    int k=(j+1)%SIDES;
                    int tint=light?(abyss?0xffd697ff:0xffff931f):
                            (j==2 || j==6?0xffdaa4ff:i%4==0?0xff422852:0xff856c9e);
                    float v=(float)((i-1)%4)*.25f;
                    vertex(pose,out,previous,j,j/8f,v,tint);
                    vertex(pose,out,ring,j,j/8f,v+.25f,tint);
                    vertex(pose,out,ring,k,(j+1)/8f,v+.25f,tint);
                    vertex(pose,out,previous,k,(j+1)/8f,v,tint);
                }
                var swap=previous;previous=ring;ring=swap;
            }
        }
    }
    /** Segmented iris suspended from eight ribs. One emissive batch, no particle spam. */
    private static void eclipse(PoseStack.Pose pose,VertexConsumer out,double x,double y,double z,
                                double roof,double radius,double age){
        double u=Math.clamp((age-38)/110,0,1);
        if(u<=0)return;
        double scale=radius*u*u*(3-2*u);
        double h=y+roof-2.8+Math.sin(age*.029)*.38;
        for(int i=0;i<64;i++){
            double a=TAU*i/64+age*.003,b=a+TAU/64;
            double tooth=(i%4==0?.06:0);
            facet(pose,out,x,h,z,a,b,scale*.092,scale*(.18+tooth),.46,0xff693990);
            facet(pose,out,x,h-.04,z,a,b,scale*.084,scale*.105,.1,0xffffd6fd);
            if(i%8!=7)facet(pose,out,x,h+.5,z,a,b,scale*.31,scale*.325,.08,0xffcb82ff);
            if(i%4==0)facet(pose,out,x,h+.47,z,a,b,scale*.32,scale*.393,-1.15,0xff8355be);
        }
        for(int i=0;i<8;i++){
            double a=TAU*i/8+(i%2==0?1:-1)*1.34;
            facet(pose,out,x,h+.4,z,a-.017,a+.017,scale*.317,scale*.49,-.52,0xffdfaeff);
        }
    }
    private static void facet(PoseStack.Pose p,VertexConsumer out,double x,double y,double z,double a,double b,
                              double r,double R,double drop,int color){
        point(p,out,x,y,z,a,r,color);point(p,out,x,y+drop,z,a,R,color);
        point(p,out,x,y+drop,z,b,R,color);point(p,out,x,y,z,b,r,color);
    }
    private static void point(PoseStack.Pose p,VertexConsumer out,double x,double y,double z,double a,double r,int color){
        out.addVertex(p,(float)(x+r*Math.cos(a)),(float)y,(float)(z+r*Math.sin(a))).setColor(color)
            .setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(p,0,-1,0);
    }
    private static void vertex(PoseStack.Pose pose,VertexConsumer out,double[] ring,int j,float u,float v,int color){
        int i=j*3;
        out.addVertex(pose,(float)ring[i],(float)ring[i+1],(float)ring[i+2]).setColor(color)
            .setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(pose,0,1,0);
    }
}
