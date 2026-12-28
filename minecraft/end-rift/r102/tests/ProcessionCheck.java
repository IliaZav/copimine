package me.copimine.client;

import java.util.*;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.fabric.event.ArenaFrame;
import static me.copimine.client.VaultCheck.*;

public final class ProcessionCheck {
    static SealSceneFrame scene(double radius,boolean compact){
        return new SealSceneFrame(4,8,19400,1,13,SealSceneFrame.ACTIVE,true,
            2048.5,72,2048.5,radius,112,12,2040,72,2050,86.5,2048.5,72,2048.5,compact,2);
    }
    public static void main(String[] args){
        var limbs=new HashSet<Long>();
        int maxLimb=0;
        for(int family=1;family<=6;family++){
            var clock=new me.copimine.fabric.event.SealClock(35,25,24,15,new Vec3(1,0,0));
            var mesh=new Sample();
            Sovereign.mantle(mesh,ORIGIN,.74,8,90,1,family,clock,0,1);
            require(mesh.count>350&&mesh.count<1800,"mantle budget");
            limbs.add(mesh.fingerprint);
            maxLimb=Math.max(maxLimb,mesh.count);
        }
        require(limbs.size()==6,"six distinct family poses");
        int seen=0;
        for(int cycle=0;cycle<4;cycle++){
            int t=cycle*400+221;
            var frame=new ArenaFrame(1,100,"minecraft:overworld",2,3,14,20,60,30,3,t,ORIGIN,58,List.of(),-1,0);
            var strike=new Sample();
            Sovereign.sectors(strike,frame,0,1);
            require(strike.count>0 && strike.extent>53,"perimeter strike");
            for(int i=0;i<12;i++){
                var offset=AstralVault.spoke(i*Math.PI/6).scale(45);
                boolean hit=me.copimine.fabric.event.VaultSector.contains(offset,58,1,t);
                require(hit==((strike.sectors & (1<<i))!=0),"render / hit mismatch");
                require(!me.copimine.fabric.event.VaultSector.contains(offset.scale(.25),58,1,t),"centre");
                if(hit)seen|=1<<i;
            }
            var cancel=new Sample();
            Sovereign.sectors(cancel,new ArenaFrame(1,100,"minecraft:overworld",2,3,14,20,60,30,3,t,ORIGIN,58,List.of(ORIGIN),0,11),0,1);
            require(cancel.count==strike.count&&cancel.fingerprint==strike.fingerprint,"legacy pickup incorrectly hides sector");
        }
        require(seen==4095,"perimeter rotation");
        System.out.println("SOVEREIGN PASS poses=6 sectors=12 centreSafe=true noCancel=true faces="+maxLimb);
        var shackles=new Sample();
        var kiln=new ArenaFrame(1,123,"minecraft:overworld",10,2,27,269,720,269,0,0,ORIGIN,34,List.of(),-1,0);
        InfernalCourt.shackles(shackles,kiln,ORIGIN,0,269,1);
        require(shackles.count>360&&shackles.extent>30,"four wall locks");
        var clearedChains=new Sample();
        InfernalCourt.shackles(clearedChains,kiln,ORIGIN,0,414,1);
        require(clearedChains.count==0,"late shackle");
        var vault=new Sample();
        InfernalCourt.coronation(vault,frame(3,3,68),68,1);
        require(vault.count==0,"unapproved gem pillars");
        System.out.println("R91_CHAINS PASS shackleFaces="+shackles.count+" crownFaces="+vault.count);
        double max=0,far=0;
        int n=0;
        for(int i=0;i<8;i++)for(double radius:new double[]{34,55,58}){
            var f=scene(radius,false);
            var compact=scene(radius,true);
            double angle=i*Math.PI/4;
            SealSceneCameraPath.Shot last=null;
            for(int j=0;j<=2288;j++){
                double age=j*.25;
                var current=f.current(19400+(long)age,(int)age,SealSceneFrame.ACTIVE,true,2);
                var shot=Procession.sample(current,age,angle);
                require(shot.eye().distanceTo(shot.look())>1,"camera inside focal point");
                require(shot.eye().y>72&&shot.eye().y<112,"shot height");
                double dist=shot.eye().subtract(ORIGIN).horizontalDistance();
                far=Math.max(far,dist);
                require(dist<radius,"outside arena "+dist);
                if(last!=null)max=Math.max(max,last.eye().distanceTo(shot.eye()));
                last=shot;
                double amount=Procession.blend(age,age,false);
                require(amount>=0&&amount<=1&&Procession.blend(age,age,true)<=.401,"capture");
                if(j==0||j==2288)require(amount==0,"camera release");
                if(j%100==0)require(Procession.sample(compact,age,angle).equals(SealSceneCameraPath.sample(compact,age,angle)),"compact fallback");
                n++;
            }
        }
        require(max<.5&&far>25,"camera jump="+max+" reach="+far);
        for(int i=0;i<8;i++){
            int t=me.copimine.fabric.SealSceneTimeline.impact(i);
            var shot=new Sample();
            InfernalCourt.eclipse(shot,ORIGIN.add(0,40,0),58,40,t,1);
            require(shot.count==0,"unapproved iris "+i);
        }
        var silhouettes=new HashSet<Long>();
        for(int p=0;p<4;p++){
            var ready=new Sample();
            GuardianRegalia.emit(ready,frame(p,1,58),ORIGIN,.72,7.2,.1,1);
            silhouettes.add(ready.fingerprint);
            require(ready.count==0,"unapproved shoulders "+ready.count);
            var spring=new Sample();
            GuardianRegalia.emit(spring,frame(p,1,63),ORIGIN,.72,7.2,.1,1);
            require(spring.count==0,"unapproved shoulder recoil");
        }
        require(silhouettes.size()==1,"persistent shoulder overlay");
        for(int i=0;i<8;i++){
            var debris=new Sample();
            GuardianRegalia.keystones(debris,ORIGIN.add(0,40,0),58,40,me.copimine.fabric.SealSceneTimeline.impact(i)+13,1);
            require(debris.count==0,"unapproved keystone "+i);
        }
        System.out.println("REGALIA PASS phases=4 shoulderOverlays=0 keystones=0");
        int casts=0;
        for(int phase=2;phase<=3;phase++){
            int[] ids=phase==2?new int[]{1,2,3,5,8,9,10,11,17,28,29,30}:new int[]{1,5,6,8,9,10,11,13,14,15,17};
            for(int id:ids){
                var cast=new Sample();
                var f=new ArenaFrame(8,500,"minecraft:overworld",2,phase,id,21,160,29,0,500,ORIGIN,34,List.of(),-1,0);
                InfernalCourt.cast(cast,f,ORIGIN,.72,6,.1,1);
                require(cast.count==0,"unapproved generic hand ornament "+id);
                var done=new Sample();
                InfernalCourt.cast(done,f,ORIGIN,.72,6,144,1);
                require(done.count==0,"stale spell "+id);
                casts++;
            }
        }
        int faces=0;
        for(int age=0;age<720;age+=2){
            var f=new ArenaFrame(1,age,"minecraft:overworld",2,2,27,age,720,340,0,0,ORIGIN,34,List.of(),-1,0);
            var furnace=new Sample();
            InfernalCourt.furnace(furnace,f,0,1);
            if(age>280)require(furnace.count==0,"extra furnace overlay");
            faces=Math.max(faces,furnace.count);
        }
        require(faces<1400,"furnace budget");
        var sig=new HashSet<Long>();
        for(int i=1;i<=6;i++){
            var shot=new Sample();
            InfernalCourt.cast(shot,frame(3,i,55),ORIGIN,.72,7.2,.25,1);
            require(shot.count==0,"unapproved family overlay "+i);
            sig.add(shot.fingerprint);
        }
        require(sig.size()==1,"unexpected decorative cast");
        for(int i=0;i<7;i++){
            require(RiftRamArmorAnimationPolicy.breakKnock(i,12)==0,"late knock");
            for(int t=0;t<120;t++){
                float angle=RiftRamArmorAnimationPolicy.plateRotation(i,7,t/10f,t/10f,1);
                require(Math.abs(angle)<.25,"plate jump");
            }
        }
        System.out.println("PROCESSION_CHECK PASS samples="+n+" maxStepQuarterTick="+max+
            " castCases="+casts+" impacts=8 maxDistance="+far+" maxFurnaceFaces="+faces+" families="+sig.size()+" armor=7 clientLaunched=false");
    }
}
