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
    static volatile Lease current;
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
        var solid=new ArrayList<Face>(768);var light=new ArrayList<Face>(1024);
        SealSceneMesh.Sink sink=(a,b,c,d,material,tint,glowing)->{
            if((tint>>>24)>2)(glowing?light:solid).add(new Face(a,b,c,d,tint));
        };
        Vec3 pos=g==null?f.center():g.getPosition(partial);
        double height=g==null?8:Math.clamp(g.getBbHeight(),2.4,11);
        double gTime=g==null?now:(g.tickCount+partial);
        boolean enraged=g!=null&&g.getMaxHealth()>1f&&(g.getHealth()/g.getMaxHealth())<0.20f;
        if(f.phase()==3 && f.engaged()>0){
            Sovereign.sectors(sink,f,dt,fade);
            ArtistWave.draw(out,sink,eye,f,dt);
            AbyssalSpecialRenderer.draw(out,sink,eye,f,dt);
            PhaseFourSpectacle.combat(sink,f,pos,height,enraged,dt,gTime,fade);
        }
        if(g!=null && g.phase()==3 && f.phase()==3 && f.engaged()==0 && f.cast()==16){
            double cAge=f.age()+dt;
            double unfolding=AstralVault.ease((cAge/Math.max(1,f.duration())-.57)/.32);
            Sovereign.mantle(sink,pos,Math.toRadians(g.getYRot(partial)),height,gTime,
                unfolding,0,me.copimine.fabric.event.SealClock.IDLE,0,fade);
            PhaseFourSpectacle.cinematic(sink,f,pos,height,cAge,gTime,fade);
        }
        if(g!=null&&g.phase()==f.phase()&&f.cast()!=16&&(f.phase()!=3||f.engaged()>0))
        {
            double yaw=Math.toRadians(g.getYRot(partial));
            boolean synced=g.cast()==f.cast()&&dt<18;
            if(synced&&f.phase()==2&&f.cast()==27)InfernalCourt.shackles(sink,f,pos,yaw,f.age()+dt,fade);
            AstralVault.body(sink,f,pos,yaw,height,dt,gTime,fade);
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
