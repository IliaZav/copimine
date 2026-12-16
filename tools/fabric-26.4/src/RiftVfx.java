package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.Protocol;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** Bounded, batched encounter presentation. One draw submit per frame. */
public final class RiftVfx {
    private static final int MAX_EFFECTS=64;
    private record Entry(Protocol.Fx fx,long start){}
    private static volatile List<Entry> entries=List.of();
    private static final Identifier WHITE=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png");

    public static void accept(Protocol.Fx fx){
        var level=Minecraft.getInstance().level;
        long now=level==null?0:level.getGameTime();
        var next=new ArrayList<>(entries);
        next.removeIf(e->now-e.start>e.fx.ticks());
        if(next.size()>=MAX_EFFECTS)next.removeFirst();
        next.add(new Entry(fx,now));
        entries=List.copyOf(next);
    }
    public static void clear(){entries=List.of();}

    public static void register(){
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
            var list=entries;var level=Minecraft.getInstance().level;
            if(list.isEmpty()||level==null)return;
            var layer=RenderTypes.entityTranslucentEmissive(WHITE);
            var camera=ctx.levelState().cameraRenderState.pos;
            var pose=new PoseStack();
            ctx.submitNodeCollector().submitCustomGeometry(pose,layer,(matrix,out)->{
                long now=level.getGameTime();
                for(var e:list){
                    double age=now-e.start+eAge(level);
                    if(age<0||age>e.fx.ticks())continue;
                    draw(matrix,out,e.fx,age,camera);
                }
            });
        });
    }
    private static double eAge(net.minecraft.client.multiplayer.ClientLevel level){
        return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }
    private static void draw(PoseStack.Pose pose,VertexConsumer out,Protocol.Fx f,double age,Vec3 camera){
        double t=Math.clamp(age/Math.max(1,f.ticks()),0,1);
        int alpha=(int)(Math.min(1,(1-t)*2.2)*220);
        int color=(alpha<<24)|(f.color()&0xFFFFFF);
        double cx=f.x()-camera.x,cy=f.y()-camera.y,cz=f.z()-camera.z;
        switch(f.kind()){
            case Protocol.Fx.RING -> ring(pose,out,cx,cy,cz,Math.max(1,f.label().equals("final")?18:12)*t,color,0.08);
            case Protocol.Fx.SPAWN -> {
                ring(pose,out,cx,cy+.05,cz,3+5*t,color,0.1);
                pillar(pose,out,cx,cy,cz,2.4,6*(1-t),color);
            }
            case Protocol.Fx.GEYSER -> {
                pillar(pose,out,cx,cy,cz,1.4,Math.max(2,f.a())*2,color);
                ring(pose,out,cx,cy+.1,cz,2.4+2.6*t,color,0.08);
            }
            case Protocol.Fx.BEAM -> beam(pose,out,cx,cy,cz,
                    f.a()-camera.x,f.b()-camera.y,f.c()-camera.z,.22+ .2*(1-t),color);
            case Protocol.Fx.SWEEP -> ring(pose,out,cx,cy,cz,Math.max(2,f.a()*t),color,0.18);
            case Protocol.Fx.SLASH -> ring(pose,out,cx,cy,cz,1.2+2.4*t,color,0.06);
            case Protocol.Fx.TENTACLE -> tentacle(pose,out,cx,cy,cz,f.a(),8,color,t);
            case Protocol.Fx.DEBRIS -> {
                for(int i=0;i<6;i++){double a=i*1.7;
                    box(pose,out,cx+Math.cos(a)*2*t,cy+Math.sin(a*2)*2*t,cz+Math.sin(a)*2*t,.25,.25,.25,color);}
            }
            default -> ring(pose,out,cx,cy,cz,1.6+2*t,color,0.05);
        }
    }
    private static void ring(PoseStack.Pose p,VertexConsumer out,double x,double y,double z,double r,int color,double thickness){
        int n=64;
        for(int i=0;i<n;i++){
            double a=Math.PI*2*i/n,b=Math.PI*2*(i+1)/n;
            double x1=x+Math.cos(a)*r,z1=z+Math.sin(a)*r,x2=x+Math.cos(b)*r,z2=z+Math.sin(b)*r;
            quad(p,out,(float)x1,(float)y,(float)z1,(float)x2,(float)y,(float)z2,
                    (float)x2,(float)(y+thickness),(float)z2,(float)x1,(float)(y+thickness),(float)z1,color);
            quad(p,out,(float)x1,(float)y,(float)z1,(float)x1,(float)(y+thickness),(float)z1,
                    (float)x2,(float)(y+thickness),(float)z2,(float)x2,(float)y,(float)z2,color);
        }
    }
    private static void pillar(PoseStack.Pose p,VertexConsumer out,double x,double y,double z,double radius,double height,int color){
        int n=12;
        for(int i=0;i<n;i++){
            double a=Math.PI*2*i/n,b=Math.PI*2*(i+1)/n;
            float x1=(float)(x+Math.cos(a)*radius),z1=(float)(z+Math.sin(a)*radius);
            float x2=(float)(x+Math.cos(b)*radius),z2=(float)(z+Math.sin(b)*radius);
            quad(p,out,x1,(float)y,z1,x2,(float)y,z2,x2,(float)(y+height),z2,x1,(float)(y+height),z1,color);
        }
    }
    private static void beam(PoseStack.Pose p,VertexConsumer out,double x,double y,double z,
                             double tx,double ty,double tz,double width,int color){
        double dx=tx-x,dy=ty-y,dz=tz-z;double len=Math.sqrt(dx*dx+dy*dy+dz*dz);
        if(len<.01)return;
        double ux=dx/len,uy=dy/len,uz=dz/len;
        double sx=-uz,sy=0,sz=ux;double sl=Math.sqrt(sx*sx+sz*sz);
        if(sl<.01){sx=1;sz=0;sl=1;}sx/=sl;sz/=sl;
        float ax=(float)(x+sx*width),az=(float)(z+sz*width),bx=(float)(x-sx*width),bz=(float)(z-sz*width);
        float tax=(float)(tx+sx*width),taz=(float)(tz+sz*width),tbx=(float)(tx-sx*width),tbz=(float)(tz-sz*width);
        quad(p,out,ax,(float)y,az,tax,(float)ty,taz,tbx,(float)ty,tbz,bx,(float)y,bz,color);
        quad(p,out,ax,(float)y,az,tbx,(float)ty,tbz,tax,(float)ty,taz,bx,(float)y,bz,color);
    }
    private static void tentacle(PoseStack.Pose p,VertexConsumer out,double x,double y,double z,
                                 double yaw,int segments,int color,double t){
        double a=Math.toRadians(yaw);
        double dx=-Math.sin(a),dz=Math.cos(a);
        double h=8,radius=.35;
        for(int i=0;i<segments;i++){
            double f0=i/(double)segments,f1=(i+1)/(double)segments;
            double x0=x+dx*Math.sin(f0*3)*.8+Math.sin(f0*8+t*6)*.35;
            double z0=z+dz*Math.sin(f0*3)*.8+Math.cos(f0*8+t*6)*.35;
            double x1=x+dx*Math.sin(f1*3)*.8+Math.sin(f1*8+t*6)*.35;
            double z1=z+dz*Math.sin(f1*3)*.8+Math.cos(f1*8+t*6)*.35;
            double y0=y+h*f0,y1=y+h*f1;
            quad(p,out,(float)(x0-radius), (float)y0,(float)z0,(float)(x1-radius),(float)y1,(float)z1,
                    (float)(x1+radius),(float)y1,(float)z1,(float)(x0+radius),(float)y0,(float)z0,color);
            quad(p,out,(float)x0,(float)y0,(float)(z0-radius),(float)x1,(float)y1,(float)(z1-radius),
                    (float)x1,(float)y1,(float)(z1+radius),(float)x0,(float)y0,(float)(z0+radius),color);
        }
    }
    private static void box(PoseStack.Pose p,VertexConsumer out,double x,double y,double z,
                            double sx,double sy,double sz,int color){
        float x0=(float)(x-sx),x1=(float)(x+sx),y0=(float)(y-sy),y1=(float)(y+sy),z0=(float)(z-sz),z1=(float)(z+sz);
        quad(p,out,x0,y0,z0,x1,y0,z0,x1,y1,z0,x0,y1,z0,color);
        quad(p,out,x1,y0,z1,x0,y0,z1,x0,y1,z1,x1,y1,z1,color);
        quad(p,out,x0,y0,z1,x0,y0,z0,x0,y1,z0,x0,y1,z1,color);
        quad(p,out,x1,y0,z0,x1,y0,z1,x1,y1,z1,x1,y1,z0,color);
        quad(p,out,x0,y1,z0,x1,y1,z0,x1,y1,z1,x0,y1,z1,color);
        quad(p,out,x0,y0,z1,x1,y0,z1,x1,y0,z0,x0,y0,z0,color);
    }
    private static void quad(PoseStack.Pose p,VertexConsumer out,
                             float x0,float y0,float z0,float x1,float y1,float z1,
                             float x2,float y2,float z2,float x3,float y3,float z3,int color){
        vertex(p,out,x0,y0,z0,0,0,color);vertex(p,out,x1,y1,z1,1,0,color);
        vertex(p,out,x2,y2,z2,1,1,color);vertex(p,out,x3,y3,z3,0,1,color);
    }
    private static void vertex(PoseStack.Pose p,VertexConsumer out,float x,float y,float z,float u,float v,int color){
        out.addVertex(p,x,y,z).setColor(color).setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(p,0,1,0);
    }
}