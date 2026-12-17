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
        int arms=light?3:8;
        for(int arm=0;arm<arms;arm++){
            double growth=Math.clamp((age-arm*6)/(light?46:135),0,1);
            if(growth<=0)continue;
            growth=growth*growth*(3-2*growth);
            int steps=light?64:24;
            for(int i=0;i<=steps;i++){
                double p=i/(double)steps,u=growth*p;
                double a=light?TAU*u+age*(arm%2==0?.005:-.007):arm*TAU/arms+u*1.12;
                double sin=Math.sin(a),cos=Math.cos(a);
                double pulse=Math.sin(age*.045-u*9+arm);
                double r=light?radius*(.12+arm*.105):radius*(.96-.10*Math.sin(u*3.14))+.42*pulse;
                double y=light?roof-3+Math.sin(a*(arm+1)+age*.03)*(1+arm*.65):
                        -2+u*roof*.68+Math.sin(u*5)*2+pulse*.45;
                double width=light?.19+.08*pulse:(2.05-1.95*p)*(1+.12*pulse)*Math.min(1,growth*4);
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
                            (j==2 || j==6?0xffd799ff:0xff80659d);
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
    private static void vertex(PoseStack.Pose pose,VertexConsumer out,double[] ring,int j,float u,float v,int color){
        int i=j*3;
        out.addVertex(pose,(float)ring[i],(float)ring[i+1],(float)ring[i+2]).setColor(color)
            .setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(pose,0,1,0);
    }
}
