package me.copimine.client;

import java.util.*;
import me.copimine.fabric.SealVictoryFrame;
import me.copimine.fabric.event.ArenaFrame;
import net.minecraft.world.phys.Vec3;

/** CPU-only geometry audit. No world, window, shader execution or client startup. */
public final class VaultCheck {
    static final Vec3 ORIGIN=new Vec3(2048.5,72,2048.5);
    static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static final class Sample implements SealSceneMesh.Sink {
        int count, sectors;
        double extent,top;
        long fingerprint;
        void vertex(Vec3 v){
            var p=v.subtract(ORIGIN);
            require(Double.isFinite(p.lengthSqr())&&p.lengthSqr()<256*256,"invalid vertex "+v);
            double distance=Math.sqrt(p.horizontalDistanceSqr());
            extent=Math.max(distance,extent);
            top=Math.max(top,p.y);
            if(distance>46){
                int sector=Math.floorMod((int)Math.round(Math.atan2(p.z,p.x)*6/Math.PI),12);
                sectors|=1<<sector;
            }
        }
        public void face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int mat,int color,boolean lit){
            vertex(a);vertex(b);vertex(c);vertex(d);
            count++;
            fingerprint=fingerprint*31+color+Double.doubleToLongBits(a.x);
        }
    }
    static ArenaFrame frame(int phase,int family,int age){
        return new ArenaFrame(1,123,"minecraft:overworld",10,phase,phase==2?30:12,age,154,
            58,family,134,ORIGIN,58,List.of(ORIGIN.add(45,0,0)),-1,0);
    }
    public static void main(String[] args){
        for(int quality=0;quality<=1;quality++)for(int family=0;family<=6;family++){
            var a=new Sample();AstralVault.architecture(a,ORIGIN,58,40,43.25,1,family,quality,1);
            AstralVault.surge(a,frame(3,family,26),ORIGIN.add(0,8,0),.5,1);
            require(a.count==0,"rejected architecture or energy river");
            var end=new SealVictoryFrame(1,1,1,1,1,2,10,2051,72,2048,0,2048.5,2048.5,112,58,false);
            for(int t=0;t<=600;t+=6){var extra=new Sample();FinaleCoda.emit(extra,end,t,(x,z)->72.,quality);require(extra.count==0,"extraneous finale overlay");}
        }
        for(int phase=0;phase<4;phase++){var b=new Sample();AstralVault.body(b,frame(phase,1,58),ORIGIN,.72,7.2,.25,200,1);require(phase==3?b.count>100:b.count==0,"phase-specific kagune");}
        System.out.println("VAULT_CHECK PASS approved IV mantle, 0 decorative arches, 0 Coda overlays");
    }
}
