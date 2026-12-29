package me.copimine.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.RiftMobs.Guardian;
import me.copimine.fabric.SealTentacleStrikePose.Joint;
import me.copimine.fabric.event.ArenaFrame;

/** Deform the four original artist rails. Socket, signed sweep, defence and UVs stay native. */
final class LivingGrip {
    private static double ease(double x){x=Math.clamp(x,0,1);return x*x*(3-2*x);}
    static Vec3 point(Joint j){return new Vec3(j.x(),j.y(),j.z());}
    static List<Joint> reach(List<Joint> rail,int slot,Vec3 tip,double weight,double time,boolean hold){
        if(rail.size()<2||weight<=0)return rail;
        Vec3 root=point(rail.getFirst());
        Vec3 delta=tip.subtract(root);
        double length=delta.length();
        Vec3 side=new Vec3(-delta.z,0,delta.x).normalize().scale((slot%2==0?1:-1)*Math.min(3,length*.19));
        Vec3 shoulder=point(rail.get(1)).subtract(root).normalize();
        Vec3 a=root.add(shoulder.scale(Math.min(length*.33,3.8))).add(side).add(0,slot<2?2.1:.6,0);
        Vec3 b=tip.subtract(delta.scale(.26)).add(side.scale(-.55)).add(0,Math.min(4,length*.21),0);
        var out=new ArrayList<Joint>(rail.size());out.add(rail.getFirst());
        for(int i=1;i<rail.size();i++){
            double u=(double)i/(rail.size()-1),v=1-u;
            double wave=Math.sin(u*Math.PI);
            Vec3 p=root.scale(v*v*v).add(a.scale(3*v*v*u)).add(b.scale(3*v*u*u)).add(tip.scale(u*u*u));
            p=p.add(side.scale(.16*wave*Math.sin(time*.21+slot-u*7)));
            if(hold&&u>.65){
                double curl=(u-.65)/.35;
                p=p.lerp(tip.add(Math.sin(curl*Math.PI*2)*.49,(curl-.5)*.8,Math.cos(curl*Math.PI*2)*.49),
                    Math.sin(Math.PI*curl)*ease(curl*4));
            }
            Joint j=rail.get(i);p=point(j).lerp(p,ease(weight));
            out.add(new Joint(p.x,p.y,p.z,j.radius()));
        }
        return out;
    }
    static List<Joint> rest(List<Joint> rail,int slot,double time){
        if(rail.size()<2)return rail;
        var out=new ArrayList<Joint>(rail.size());out.add(rail.getFirst());
        var root=point(rail.getFirst());
        for(int i=1;i<rail.size();i++){
            Joint j=rail.get(i);double s=i/(rail.size()-1.);
            double phase=time*(.071+.009*slot)+slot*2.39-s*4.6;
            Vec3 d=point(j).subtract(root);
            double bend=s*s*(.17*Math.sin(phase)+(slot>=2?.28:-.09)*(slot%2==0?1:-1));
            Vec3 p=root.add(d.yRot((float)bend)).add(0,s*s*(.48*Math.sin(phase+.73)-(slot>=2?.72:.12)),0);
            out.add(new Joint(p.x,p.y,p.z,j.radius()));
        }
        return out;
    }
    /** Drive the four artist rails during physical melee casts (8..11). */
    static List<Joint> meleeStrike(List<Joint> rail,int slot,int cast,double progress,double yawRad,double time){
        if(rail.size()<2||progress<=0||progress>=1)return rail;
        double wind=ease(progress/0.35),slash=ease((progress-0.32)/0.28),back=ease((progress-0.65)/0.35);
        double env=Math.min(wind,1.0-back);
        if(env<=1e-3)return rail;
        boolean left=slot%2==0;
        double sideSign=left?1.0:-1.0;
        double sweep=switch(cast){
            case 8 -> sideSign*(1.25*wind-2.4*slash); // sweeping cleave
            case 9 -> (slot<2?-0.95:0.45)*slash;      // overhead slam
            case 10 -> sideSign*(0.7-1.6*slash);      // cross lunge
            default -> sideSign*(0.55*Math.sin(progress*Math.PI));
        };
        double lift=cast==9?3.6*wind-5.2*slash:(slot<2?1.8:-0.4)*wind-1.4*slash;
        var root=point(rail.getFirst());
        var fwd=new Vec3(-Math.sin(yawRad),0,Math.cos(yawRad));
        var out=new ArrayList<Joint>(rail.size());out.add(rail.getFirst());
        for(int i=1;i<rail.size();i++){
            Joint j=rail.get(i);
            double s=(double)i/(rail.size()-1);
            Vec3 d=point(j).subtract(root).yRot((float)(sweep*s*env));
            Vec3 p=root.add(d).add(fwd.scale(2.8*s*s*slash*env)).add(0,lift*s*env+0.25*s*Math.sin(time*0.28+slot-s*4.0),0);
            out.add(new Joint(p.x,p.y,p.z,j.radius()));
        }
        return out;
    }
    /** Drive the four artist rails into distinct silhouettes for Phase IV spell families (2,3,4,7,8). */
    static List<Joint> spellStance(List<Joint> rail,int slot,int family,double progress,double time){
        if(rail.size()<2||progress<=0||progress>=1)return rail;
        double env=ease(progress/0.22)*(1.0-ease((progress-0.78)/0.22));
        if(env<=1e-3)return rail;
        double side=slot%2==0?1.0:-1.0;
        double flare,rise,curl;
        switch(family){
            case 2 -> { flare=0.45*side; rise=2.6; curl=0.22*Math.sin(time*0.24+slot); }       // RING_WAVES
            case 3 -> { flare=0.28*side; rise=3.2; curl=-0.18; }                              // ERUPTION
            case 4 -> { flare=0.68*side; rise=1.5; curl=0.35*Math.sin(time*0.32+slot*1.7); }  // SCATTER
            case 7 -> { flare=0.82*side; rise=2.1; curl=0.14*side; }                          // ABYSSAL_CROSS
            case 8 -> { flare=-0.52*side; rise=3.9; curl=-0.42*side; }                        // VOID_IMPLOSION
            default -> { return rail; }
        }
        var root=point(rail.getFirst());
        var out=new ArrayList<Joint>(rail.size());out.add(rail.getFirst());
        for(int i=1;i<rail.size();i++){
            Joint j=rail.get(i);
            double s=(double)i/(rail.size()-1);
            Vec3 d=point(j).subtract(root).yRot((float)((flare+curl)*s*s*env));
            Vec3 p=root.add(d).add(0,rise*s*s*env+0.32*s*Math.sin(time*0.18+slot*1.5-s*3.0)*env,0);
            out.add(new Joint(p.x,p.y,p.z,j.radius()));
        }
        return out;
    }
    /** Drive the four artist rails during cinematic III->IV wall tearing (cast == 16, age 245..542). */
    static List<Joint> cinematicTear(List<Joint> rail,int slot,ArenaFrame f,double age,double time){
        if(rail.size()<2||age<245||age>542)return rail;
        int idxA=slot,idxB=slot+4;
        double strikeA=310.0+idxA*16.0;
        double strikeB=310.0+idxB*16.0;
        double wA=Math.exp(-Math.pow((age-strikeA)/18.0,2));
        double wB=Math.exp(-Math.pow((age-strikeB)/18.0,2));
        double weight=Math.max(wA,wB);
        if(weight<0.04)return rest(rail,slot,time);
        int chosen=wB>wA?idxB:idxA;
        double angle=chosen*(Math.PI*0.25);
        double reachR=Math.min(f.radius()*0.82,36.0);
        Vec3 wallPoint=f.center().add(Math.cos(angle)*reachR,6.5+2.0*(slot%2),Math.sin(angle)*reachR);
        return reach(rail,slot,wallPoint,weight,time,false);
    }
    static List<Joint> adapt(List<Joint> input,Guardian g,int slot,Vec3 origin){
        if(input.size()<2||g.phase()!=3)return GuardVisualHooks.pose(input,g,slot,origin);
        var lease=ArenaSpectacle.current;
        if(lease==null||lease.world()!=g.level()||lease.frame().entity()!=g.getId()||lease.frame().phase()!=3||
             g.level().getGameTime()-lease.received()>12)
            return GuardVisualHooks.pose(input,g,slot,origin);
        float partial=Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double now=g.level().getGameTime()+partial;
        var f=lease.frame();
        if(g.cast()==16){
            double cAge=f.age()+Math.clamp(now-lease.received(),0.,4.);
            var scaled=GuardVisualHooks.pose(input,g,slot,origin);
            return cinematicTear(scaled,slot,f,cAge,now);
        }
        if(f.engaged()<=0)return GuardVisualHooks.pose(input,g,slot,origin);
        List<Joint> deformed;
        if(g.cast()>=8&&g.cast()<=11&&f.duration()>0){
            double p=Math.clamp((f.age()+Math.clamp(now-lease.received(),0.,4.))/Math.max(1,f.duration()),0.,1.);
            deformed=meleeStrike(input,slot,g.cast(),p,Math.toRadians(g.getYRot(partial)),now);
        }else if(g.cast()==0){
            deformed=rest(input,slot,now);
        }else{
            deformed=input;
        }
        int fam=f.family();
        if(fam==2||fam==3||fam==4||fam==7||fam==8){
            var q=f.clock();
            double total=Math.max(1,q.wind()+q.active()+q.recover());
            double sp=Math.clamp((q.age()+Math.clamp(now-lease.received(),0.,4.))/total,0.,1.);
            deformed=spellStance(deformed,slot,fam,sp,now);
        }
        var rail=GuardVisualHooks.pose(deformed,g,slot,origin);
        for(var hand:f.grips())if(hand.slot()==slot){
            double dt=Math.clamp(now-lease.received(),0.,4.);
            var anchor=hand.anchor().add(0,.84,0);
            var target=g.level().getEntity(hand.target());
            boolean holding=hand.stage()==1||hand.stage()==3;
            double age=hand.elapsed()+dt;
            Vec3 tip=anchor;
            if(holding&&target!=null&&target.isAlive()&&target.position().distanceToSqr(anchor)<36)
                tip=anchor.lerp(target.getPosition(partial).add(0,target.getBbHeight()*.48,0),ease((f.clock().age()+dt-f.clock().wind())/4));
            double blend=hand.stage()==0?age/Math.max(1,f.clock().wind()):holding?1:
                1-age/Math.max(1.,f.clock().recover()*.5);
            if(hand.stage()==4){
                var away=f.center().subtract(anchor).multiply(1,0,1).normalize();
                tip=anchor.add(away.scale(.85+Math.min(3.,age*.52))).add(0,2.35,0);
            }
            return reach(rail,slot,tip,blend,now,holding);
        }
        return rail;
    }
    static ArtistTentacleRig.Rig ordinary(LastSealLimbMesh.Input input,int stage,double age,double stageAge){
        var lease=ArenaSpectacle.current;
        if(input.role()==21&&lease!=null&&!lease.frame().grips().isEmpty()&&lease.world()==Minecraft.getInstance().level
            &&lease.world().getGameTime()-lease.received()<=12&&lease.world().getEntity(lease.frame().entity()) instanceof Guardian g&&g.isAlive())
            return null;
        return ArtistTentacleRig.ordinary(input,stage,age,stageAge);
    }
}
