package me.copimine.client;

import java.util.ArrayList;
import com.mojang.blaze3d.vertex.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.RiftMobs.Guardian;
import me.copimine.fabric.event.ArenaFrame;

public final class ArenaSpectacle implements ClientModInitializer {
    record Lease(ClientLevel world,ArenaFrame frame,long received){}
    record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int argb){}
    static final Identifier WHITE=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png");
    private static Lease current;
    public void onInitializeClient(){
        ClientPlayConnectionEvents.JOIN.register((l,s,m)->current=null);
        ClientPlayConnectionEvents.DISCONNECT.register((l,m)->current=null);
        ClientPlayNetworking.registerGlobalReceiver(ArenaFrame.ID,(f,ctx)->ctx.client().execute(()->{
            var m=Minecraft.getInstance();
            if(m.level==null||!m.level.dimension().identifier().toString().equals(f.dimension()))return;
            if(current!=null&&current.world==m.level&&current.frame.generation()==f.generation()&&current.frame.tick()>f.tick())return;
            current=new Lease(m.level,f,m.level.getGameTime());
        }));
        LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{
            var q=ctx.levelState();
            draw(ctx.submitNodeCollector(),q.cameraRenderState.pos,q.gameTime+q.worldPartialTicks,q.worldPartialTicks);
        });
    }
    static void draw(SubmitNodeCollector out,Vec3 eye,double now,float partial){
        var m=Minecraft.getInstance();var l=current;
        if(l==null)return;
        if(m.level!=l.world||m.player==null||!m.player.isAlive()||m.player.isSpectator()||now-l.received>64||now<l.received-2){
            current=null;return;
        }
        var f=l.frame;
        if(eye.distanceToSqr(f.center())>180*180)return;
        var tracked=l.world.getEntity(f.entity());
        Guardian g=tracked instanceof Guardian guard?guard:null;
        if(tracked!=null&&(g==null||!g.isAlive()||g.phase()!=f.phase()))return;
        if(g==null&&f.phase()<2)return;
        double dt=Math.clamp(now-l.received,0,24);
        double fade=1-AstralVault.ease((now-l.received-36)/28);
        var solid=new ArrayList<Face>(640);var light=new ArrayList<Face>(760);
        SealSceneMesh.Sink sink=(a,b,c,d,material,tint,glowing)->{
            if((tint>>>24)>2)(glowing?light:solid).add(new Face(a,b,c,d,tint));
        };
        Vec3 pos=g==null?f.center():g.getPosition(partial);
        double height=g==null?8:Math.clamp(g.getBbHeight(),2.4,11);
        if(f.phase()==2)InfernalCourt.furnace(sink,f,dt,fade);
        if(f.phase()==3&&f.engaged()>0){
            double t=f.engaged()+dt;
            double u=AstralVault.sat((f.age()+dt)/Math.max(1,f.duration()));
            double power=f.clock().wind()>0?Sovereign.power(f.clock(),dt):Math.sin(Math.PI*u);
            Sovereign.sectors(sink,f,dt,fade);
            Meridian.emit(sink,f.center(),f.radius(),40,t,1,fade,f.family(),power);
            InfernalCourt.coronation(sink,f,t,fade);
            AstralVault.horizonCrown(sink,f.center(),f.radius(),t,f.family(),fade);
            AstralVault.architecture(sink,f.center(),f.radius(),40,t,1,f.family(),1,fade);
            if(g!=null&&f.family()>0)AstralVault.surge(sink,f,pos.add(0,height*.85,0),dt,fade);
            double age=(Math.max(1,f.engaged())-1)%400+dt;
            double visible=AstralVault.ease(age/16)*(1-AstralVault.ease((age-355)/17))*fade;
            for(int i=0;i<f.seals().size();i++){
                double opacity=f.claimed()<0?visible:visible*(1-AstralVault.ease((f.returnAge()+dt)/7));
                AstralVault.seal(sink,f.seals().get(i),i,t,opacity,i==f.claimed(),pos.add(0,height*.68,0),f.returnAge()+dt);
            }
        }
        if(g!=null && f.phase()==3 && f.engaged()==0 && f.cast()==16){
            double unfolding=AstralVault.ease(((f.age()+dt)/Math.max(1,f.duration())-.57)/.32);
            Sovereign.mantle(sink,pos,Math.toRadians(g.getYRot(partial)),height,g.tickCount+partial,
                unfolding,0,me.copimine.fabric.event.SealClock.IDLE,0,fade);
        }
        if(g!=null&&f.cast()!=16&&(f.phase()!=3||f.engaged()>0))
        {
            double yaw=Math.toRadians(g.getYRot(partial));
            // Entity metadata and arena packets arrive independently. Keep armour on the live skeleton.
            boolean synced=g.cast()==f.cast()&&dt<18;
            if(synced&&f.phase()==2&&f.cast()==27)InfernalCourt.shackles(sink,f,pos,yaw,f.age()+dt,fade);
            AstralVault.body(sink,f,pos,yaw,height,dt,g.tickCount+partial,fade);
            GuardianRegalia.emit(sink,f,pos,yaw,height,dt,fade);
            if(synced)InfernalCourt.cast(sink,f,pos,yaw,height,dt,fade);
        }
        submit(out,eye,solid,false);submit(out,eye,light,true);
    }
    static void submit(SubmitNodeCollector out,Vec3 eye,ArrayList<Face> faces,boolean emissive){
        if(faces.isEmpty())return;
        out.submitCustomGeometry(new PoseStack(),emissive?RenderTypes.entityTranslucentEmissive(WHITE):RenderTypes.entityTranslucent(WHITE),(pose,b)->{
            for(var f:faces){
                var n=f.b.subtract(f.a).cross(f.c.subtract(f.a)).normalize();
                vertex(pose,b,eye,f.a,n,f.argb,0,1);vertex(pose,b,eye,f.b,n,f.argb,1,1);
                vertex(pose,b,eye,f.c,n,f.argb,1,0);vertex(pose,b,eye,f.d,n,f.argb,0,0);
            }
        });
    }
    static void vertex(PoseStack.Pose m,VertexConsumer b,Vec3 eye,Vec3 p,Vec3 n,int c,float u,float v){
        b.addVertex(m,(float)(p.x-eye.x),(float)(p.y-eye.y),(float)(p.z-eye.z)).setColor(c)
         .setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(m,(float)n.x,(float)n.y,(float)n.z);
    }
}
