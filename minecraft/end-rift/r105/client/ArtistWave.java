package me.copimine.client;

import java.util.*;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.event.ArenaFrame;
import me.copimine.fabric.PhaseFourRingMath;
import me.copimine.fabric.SealSpellShape;
import static me.copimine.client.SealSceneKaguneMesh.*;

/** One batch per wave. Both wave directions use the same accessible sectors as server contact. */
final class ArtistWave {
    private static final double GAP=.38;
    static int perArc(double radius){return Math.max(1,(int)Math.ceil((Math.PI-2*GAP)*radius/1.05));}
    static boolean active(ArenaFrame frame){return frame.phase()==3&&frame.engaged()>0&&frame.family()==2;}
    static List<Rail> rails(Vec3 center,double limit,double axis,double age){
        if(age<0||age>=192||limit<4||limit>128)return List.of();
        int wave=(int)(age/64)+1;
        double local=age%64;
        double t=PhaseFourRingMath.visualAge(local,wave);
        var band=SealSpellShape.ringBand(limit,t);
        double radius=(band.inner()+band.outer())*.5;
        int count=perArc(radius);
        var rails=new ArrayList<Rail>(2*count);
        for(int half=0;half<2;half++)for(int i=0;i<count;i++){
            double a=axis+half*Math.PI+GAP+(i+.5)*(Math.PI-2*GAP)/count;
            double dx=Math.cos(a),dz=Math.sin(a);
            double beat=age*.12+7*a;
            double h=14.2+1.35*(1+Math.sin(beat));
            double lean=Math.min(radius*.04,1.35)*(wave==2?-1:1);
            double sway=.32*Math.sin(beat+1);
            Vec3 foot=center.add(dx*radius,0,dz*radius);
            rails.add(new Rail(foot,foot.add(-dz*sway,h*.32,dx*sway),
                foot.add(-dx*lean*.6+dz*sway,h*.71,-dz*lean*.6-dx*sway),
                foot.add(dx*lean,h,dz*lean),Math.min(.53,radius*.32),a));
        }
        return rails;
    }
    static void draw(SubmitNodeCollector out,Vec3 eye,ArenaFrame f,double dt){
        if(!active(f))return;
        var clock=f.clock();
        var axis=clock.heading();
        double age=clock.age()+Math.min(4,dt)-clock.wind();
        if(age>=clock.active())return;
        var rails=rails(f.center().subtract(eye),f.radius(),Math.atan2(axis.z,axis.x),age);
        if(rails.isEmpty())return;
        var faces=faces();
        out.submitCustomGeometry(new PoseStack(),RenderTypes.entityCutout(LastSealLimbRender.ATLAS),(pose,buf)->{
            var cache=new HashMap<Vec3,Vec3>(64);
            for(var rail:rails){
                cache.clear();
                for(var face:faces){
                    var vertices=face.vertices();
                    for(var v:vertices)if(!cache.containsKey(v.source()))cache.put(v.source(),rail.warp(v.source()));
                    var a=cache.get(vertices.getFirst().source());
                    var n=cache.get(vertices.get(1).source()).subtract(a).cross(cache.get(vertices.get(2).source()).subtract(a)).normalize();
                    for(var v:vertices){
                        Vec3 p=cache.get(v.source());
                        buf.addVertex(pose,(float)p.x,(float)p.y,(float)p.z).setColor(-1).setUv(v.u(),v.v())
                           .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose,(float)n.x,(float)n.y,(float)n.z);
                    }
                }
            }
        });
    }
}
