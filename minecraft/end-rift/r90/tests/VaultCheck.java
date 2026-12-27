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
        int max=0;
        var patterns=new HashSet<Long>();
        for(int quality=0;quality<=1;quality++){
            for(int family=0;family<=6;family++){
                var a=new Sample();
                AstralVault.architecture(a,ORIGIN,58,40,43.25,1,family,quality,1);
                require(a.sectors==4095&&a.top>29&&a.extent>50,"vault coverage "+a.sectors);
                if(quality==1)patterns.add(a.fingerprint);
                if(family>0){
                    var charge=new Sample();
                    AstralVault.surge(charge,frame(3,family,26),ORIGIN.add(0,8,0),.5,1);
                    require(charge.top>14&&charge.extent>14,"charge");
                    var release=new Sample();
                    AstralVault.surge(release,frame(3,family,100),ORIGIN.add(0,8,0),.5,1);
                    require(release.top>14&&charge.fingerprint!=release.fingerprint,"release");
                }
                max=Math.max(max,a.count);
            }
            var end=new SealVictoryFrame(1,1,1,1,1,2,10,2051,72,2048,0,2048.5,2048.5,112,58,false);
            for(int i=0;i<=600;i+=3){
                var intro=new Sample();
                RiftVisuals.drawRibs(intro,1,2048.5,2048.5,112,58,40,i,false,2,1,quality);
                if(i<112)require(intro.count==0,"early intro");
                if(i>=390&&i<524)require(intro.sectors==4095,"intro coverage");
                if(i>405)continue;
                var outro=new Sample();
                FinaleCoda.emit(outro,end,i,(x,z)->72.,quality);
                if(i<100)require(outro.sectors==4095,"victory coverage");
                if(i>399)require(outro.count==0,"stale coda");
            }
        }
        require(patterns.size()==7,"duplicate spell response");
        for(int phase=0;phase<4;phase++){
            var body=new Sample();
            AstralVault.body(body,frame(phase,1,58),ORIGIN,.72,7.2,.25,200,1);
            require(body.count>=32,"body phase "+phase);
        }
        var seal=new Sample();
        AstralVault.seal(seal,ORIGIN,0,32,1,false,ORIGIN,0);
        require(seal.extent>=2.25&&seal.top>10,"seal");
        var expired=new Sample();
        AstralVault.seal(expired,ORIGIN,0,80,0,true,ORIGIN,31);
        require(expired.count==0,"late seal");
        System.out.println("VAULT_CHECK PASS phases=4 sectors=12 families=6 detail=2 radius=58 maxArchFaces="+max+" clientLaunched=false");
    }
}
