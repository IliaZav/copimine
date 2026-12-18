package me.copimine.client;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegeBallistics;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** Bounded, batched encounter presentation. One draw submit per frame. */
public final class RiftVfx {
    private static final int MAX_EFFECTS=24;
    private record Entry(Protocol.Fx fx,long start){}
    private static volatile List<Entry> entries=List.of();
    private static volatile Entry crown;
    private static final Identifier TENDRIL=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/end_rift_tentacle_hd.png");
    private static final Identifier WHITE=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png");

    public static void accept(Protocol.Fx fx){
        var level=Minecraft.getInstance().level;
        long now=level==null?0:level.getGameTime();
        if(fx.kind()==Protocol.Fx.CROWN){
            crown=fx.ticks()==0?null:new Entry(fx,now);
            return;
        }
        var next=new ArrayList<>(entries);
        next.removeIf(e->now-e.start>e.fx.ticks());
        if(fx.label().equals("guardian_clear") && fx.ticks()==0){
            next.removeIf(e->e.fx.label().startsWith("guardian_"));
            entries=List.copyOf(next);return;
        }
        if(fx.label().equals("guardian_seal_beam_warn"))
            next.removeIf(e->e.fx.label().equals("guardian_seal_beam_warn"));
        if(fx.label().equals("guardian_beam_live")){
            next.removeIf(e->e.fx.label().equals("guardian_beam_live") || e.fx.label().equals("guardian_seal_beam_warn"));
        }
        if(fx.kind()==Protocol.Fx.BATTERY && fx.ticks()==0){
            next.removeIf(e->e.fx.kind()==Protocol.Fx.BATTERY && (fx.label().equals("cancel")
                    || fx.a()==e.fx.a() && fx.b()==e.fx.b() && fx.c()==e.fx.c())
                    || fx.label().equals("cancel") && e.fx.label().equals("siege_warning"));
            entries=List.copyOf(next);return;
        }
        if(next.size()>=MAX_EFFECTS)next.removeFirst();
        next.add(new Entry(fx,now));
        entries=List.copyOf(next);
    }
    public static void clear(){entries=List.of();crown=null;}

    public static void register(){
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
            var list=entries;var level=Minecraft.getInstance().level;
            if(level==null)return;
            var layer=RenderTypes.entityTranslucentEmissive(WHITE);
            var camera=ctx.levelState().cameraRenderState.pos;
            var pose=new PoseStack();
            double now=ctx.levelState().gameTime+ctx.levelState().worldPartialTicks;
            var scene=crown;
            if(scene!=null && now>=scene.start && now-scene.start<scene.fx.ticks()){
                var f=scene.fx;
                if(f.label().equals("abyss"))
                    ctx.submitNodeCollector().submitCustomGeometry(pose,RenderTypes.entityCutout(TENDRIL),
                        (matrix,out)->ArenaCrown.draw(matrix,out,f,now-scene.start,camera,false));
                ctx.submitNodeCollector().submitCustomGeometry(pose,layer,
                        (matrix,out)->ArenaCrown.draw(matrix,out,f,now-scene.start,camera,true));
            }
            if(list.isEmpty() || now>list.getLast().start+600)return;
            ctx.submitNodeCollector().submitCustomGeometry(pose,layer,(matrix,out)->{
                for(var e:list){
                    double age=now-e.start;
                    if(age<0||age>e.fx.ticks() || camera.distanceToSqr(e.fx.x(),e.fx.y(),e.fx.z())>160*160)continue;
                    draw(matrix,out,e.fx,age,camera);
                }
            });
        });
    }
    private static void draw(PoseStack.Pose pose,VertexConsumer out,Protocol.Fx f,double age,Vec3 camera){
        double t=Math.clamp(age/Math.max(1,f.ticks()),0,1);
        int alpha=(int)(Math.min(1,(1-t)*2.2)*220);
        int color=(alpha<<24)|(f.color()&0xFFFFFF);
        double cx=f.x()-camera.x,cy=f.y()-camera.y,cz=f.z()-camera.z;
        switch(f.kind()){
            case Protocol.Fx.ARC,Protocol.Fx.FRONT -> {
                boolean front=f.kind()==Protocol.Fx.FRONT;
                boolean hit=f.label().equals("hit") || f.label().equals("guardian_hit");
                if(f.label().equals("guardian_fissure_warn")){
                    // The dangerous footprint is fixed from the first warning
                    // frame. Jagged fault lines brighten inward; the edge does not move.
                    ring(pose,out,cx,cy,cz,f.a(),color,.045+.023*t);
                    for(int i=0;i<4;i++){
                        double a=f.b()+i*Math.PI/2+.24;
                        double x=Math.cos(a),z=Math.sin(a);
                        beam(pose,out,cx,cy,cz,cx+x*f.a()*.54-z*.19,cy+.015,cz+z*f.a()*.54+x*.19,.043,color);
                        beam(pose,out,cx+x*f.a()*.54-z*.19,cy+.015,cz+z*f.a()*.54+x*.19,
                             cx+x*f.a()*.96,cy,cz+z*f.a()*.96,.062+.023*t,color);
                    }
                    break;
                }
                if(f.label().equals("guardian_eruption_box")){
                    double r=f.a();
                    beam(pose,out,cx-r,cy,cz-r,cx+r,cy,cz-r,.075,color);
                    beam(pose,out,cx+r,cy,cz-r,cx+r,cy,cz+r,.075,color);
                    beam(pose,out,cx+r,cy,cz+r,cx-r,cy,cz+r,.075,color);
                    beam(pose,out,cx-r,cy,cz+r,cx-r,cy,cz-r,.075,color);
                    break;
                }
                double radius=f.a()*(front?t:hit?.7+.3*t:1);
                int n=front?64:20;
                double half=front?Math.PI:f.c();
                for(int i=0;i<n;i++){
                    double a=f.b()-half+2*half*i/n,b=a+2*half/n;
                    if(front && me.copimine.fabric.event.GuardianDirector.gap((a+b)*.5,f.b()))continue;
                    double y=cy+(front?.18*Math.sin(i*1.7+age*.4):0);
                    beam(pose,out,cx+radius*Math.cos(a),y,cz+radius*Math.sin(a),
                        cx+radius*Math.cos(b),y,cz+radius*Math.sin(b),front?.23:hit?.17:.075,
                        front?0xDFAF5EFF:color);
                }
                if(!front && !hit && f.label().startsWith("guardian_") && half<3){
                    for(double edge:new double[]{f.b()-half,f.b()+half})
                        beam(pose,out,cx,cy,cz,cx+radius*Math.cos(edge),cy,cz+radius*Math.sin(edge),.045,color);
                }
            }
            case Protocol.Fx.RING -> {
                boolean burstWarning=f.label().equals("trial_burst_warning"),burstContact=f.label().equals("trial_burst_contact");
                boolean warning=burstWarning || f.label().equals("trial_warning") || f.label().equals("siege_warning");
                double radius=(f.a()>0?f.a():12)*(warning?1:t);
                ring(pose,out,cx,cy,cz,radius,color,warning?.069+.026*Math.sin(age*.65):.08);
                if(burstWarning){
                    ring(pose,out,cx,cy+.035,cz,.7+(radius-.7)*t,color,.045+t*.04);
                    for(int i=0;i<8;i++){
                        double a=i*Math.PI/4,bx=Math.cos(a)*radius,bz=Math.sin(a)*radius;
                        pillar(pose,out,cx+bx,cy,cz+bz,.068,.20+t*.56,color);
                    }
                }else if(burstContact && radius>.7)ring(pose,out,cx,cy+.31,cz,radius-.6,color,.14*(1-t));
            }
            case Protocol.Fx.SPAWN -> ring(pose,out,cx,cy+.05,cz,3+4*t,color,0.07);
            case Protocol.Fx.GEYSER -> {
                boolean fissure=f.label().equals("guardian_fissure_live");
                double eruption=fissure?1-t*t:Math.sin(Math.PI*Math.pow(t,.69));
                if(fissure)ring(pose,out,cx,cy+.04,cz,f.a(),color,.10*(1-t));
                pillar(pose,out,cx,cy,cz,Math.max(.35,f.a())*eruption,Math.max(2,f.b())*eruption,color);
            }
            case Protocol.Fx.BEAM -> {
                double ex=f.a()-camera.x,ey=f.b()-camera.y,ez=f.c()-camera.z;
                if(f.label().equals("guardian_beam_live")){
                    // Crossed core plus an envelope matched to the actual hit radius.
                    beam(pose,out,cx,cy,cz,ex,ey,ez,1.70,0x469374CF);
                    beam(pose,out,cx,cy,cz,ex,ey,ez,.42,0xE2B798ED);
                    beam(pose,out,cx,cy,cz,ex,ey,ez,.13,0xFFFAEEFF);
                    verticalBeam(pose,out,cx,cy,cz,ex,ey,ez,.32,0xCDD3B0FF);
                }else if(f.label().equals("guardian_beam_warn") || f.label().equals("guardian_seal_beam_warn")){
                    beam(pose,out,cx,cy,cz,ex,ey,ez,.10,color);
                    verticalBeam(pose,out,cx,cy,cz,ex,ey,ez,.10,color);
                }else if(f.label().equals("guardian_fan_ray") || f.label().equals("guardian_shot_warn")){
                    boolean fan=f.label().equals("guardian_fan_ray");
                    var d=new Vec3(ex-cx,ey-cy,ez-cz);
                    int steps=Math.clamp((int)Math.ceil(d.length()/(fan?1.7:1.35)),1,30);
                    double w=(fan?.034:.061)*(1+.40*t);
                    int tint=(((fan?112:158)+(int)(40*t))<<24)|(f.color()&0xFFFFFF);
                    for(int i=0;i<steps;i++){
                        var a=d.scale((double)i/steps);
                        var b=d.scale((i+.5+.18*t)/steps);
                        beam(pose,out,cx+a.x,cy+a.y,cz+a.z,cx+b.x,cy+b.y,cz+b.z,w,tint);
                        if(!fan)verticalBeam(pose,out,cx+a.x,cy+a.y,cz+a.z,cx+b.x,cy+b.y,cz+b.z,w,tint);
                    }
                }else if(f.label().equals("trial_warning")){
                    double length=Math.sqrt((ex-cx)*(ex-cx)+(ey-cy)*(ey-cy)+(ez-cz)*(ez-cz));
                    int n=Math.clamp((int)Math.ceil(length/.75),1,32);
                    for(int i=0;i<n;i++){
                        double a=(double)i/n,b=(i+.58)/n;
                        beam(pose,out,cx+(ex-cx)*a,cy+(ey-cy)*a,cz+(ez-cz)*a,
                                cx+(ex-cx)*b,cy+(ey-cy)*b,cz+(ez-cz)*b,.047+.04*t,color);
                    }
                }else if(f.label().equals("shelter")){
                    pillar(pose,out,cx,cy,cz,.17,ey-cy,color);
                }else beam(pose,out,cx,cy,cz,ex,ey,ez,.22+.2*(1-t),color);
            }
            case Protocol.Fx.SWEEP -> {
                for(int trail=0;trail<2;trail++){
                    double a=me.copimine.fabric.GuardianArc.heading(f.b(),age-trail*.75);
                    double co=Math.cos(a),si=Math.sin(a);
                    int tint=((215-trail*60)<<24)|(trail==0?0xffebfe:f.color()&0xffffff);
                    beam(pose,out,cx+co*2,cy,cz+si*2,cx+co*f.a(),cy,cz+si*f.a(),.34,tint);
                }
            }
            case Protocol.Fx.SLASH -> ring(pose,out,cx,cy,cz,1.2+2.4*t,color,0.06);
            case Protocol.Fx.TENTACLE -> tentacle(pose,out,cx,cy,cz,f.a(),8,color,t);
            case Protocol.Fx.BATTERY -> {
                var shot=new SiegeBallistics(new Vec3(cx,cy,cz),
                        new Vec3(f.a()-camera.x,f.b()-camera.y,f.c()-camera.z),f.label().equals("cannon"));
                var q=shot.at(age);var dest=shot.target();
                ring(pose,out,dest.x,dest.y+.06,dest.z,3,0xCC000000|f.color(),.09);
                box(pose,out,q.x,q.y,q.z,.43,.43,.43,0xFF493743);
                for(int i=1;i<=2;i++){
                    var tail=shot.at(age-i*.55);double w=.27-i*.05;
                    box(pose,out,tail.x,tail.y,tail.z,w,w,w,((160-i*35)<<24)|f.color());
                }
            }
            case Protocol.Fx.DEBRIS -> {
                if(f.label().startsWith("destruction")){
                    for(int i=0;i<3;i++){
                        double a=i*2.1+.4;
                        box(pose,out,cx+Math.cos(a)*(2.5+t*3),cy+.2,cz+Math.sin(a)*(2.5+t*3),
                            .9,.12,.55,color);
                    }
                }else{
                    for(int i=0;i<3;i++){double a=i*2.2;
                        box(pose,out,cx+Math.cos(a)*2*t,cy+Math.sin(a*2)*2*t,cz+Math.sin(a)*2*t,
                            .22,.22,.22,color);}
                }
            }
            default -> ring(pose,out,cx,cy,cz,1.6+2*t,color,0.05);
        }
    }
    private static void ring(PoseStack.Pose p,VertexConsumer out,double x,double y,double z,double r,int color,double thickness){
        int n=40;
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
        quad(p,out,bx,(float)y,bz,tbx,(float)ty,tbz,tax,(float)ty,taz,ax,(float)y,az,color);
    }
    private static void verticalBeam(PoseStack.Pose p,VertexConsumer out,double x,double y,double z,
                                     double tx,double ty,double tz,double half,int color){
        quad(p,out,(float)x,(float)(y-half),(float)z,(float)tx,(float)(ty-half),(float)tz,
                (float)tx,(float)(ty+half),(float)tz,(float)x,(float)(y+half),(float)z,color);
        quad(p,out,(float)x,(float)(y-half),(float)z,(float)x,(float)(y+half),(float)z,
                (float)tx,(float)(ty+half),(float)tz,(float)tx,(float)(ty-half),(float)tz,color);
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