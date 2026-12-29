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
    static List<Joint> adapt(List<Joint> input,Guardian g,int slot,Vec3 origin){
        if(input.size()<2||g.phase()!=3)return GuardVisualHooks.pose(input,g,slot,origin);
        var lease=ArenaSpectacle.current;
        if(lease==null||lease.world()!=g.level()||lease.frame().entity()!=g.getId()||lease.frame().phase()!=3||
             lease.frame().engaged()<=0||g.cast()==16||g.level().getGameTime()-lease.received()>12)
            return GuardVisualHooks.pose(input,g,slot,origin);
        float partial=Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double now=g.level().getGameTime()+partial;
        var rail=GuardVisualHooks.pose(g.cast()==0?rest(input,slot,now):input,g,slot,origin);
        for(var hand:lease.frame().grips())if(hand.slot()==slot){
            double dt=Math.clamp(now-lease.received(),0.,4.);
            var anchor=hand.anchor().add(0,.84,0);
            var target=g.level().getEntity(hand.target());
            boolean holding=hand.stage()==1||hand.stage()==3;
            double age=hand.elapsed()+dt;
            Vec3 tip=anchor;
            if(holding&&target!=null&&target.isAlive()&&target.position().distanceToSqr(anchor)<36)
                tip=anchor.lerp(target.getPosition(partial).add(0,target.getBbHeight()*.48,0),ease((lease.frame().clock().age()+dt-lease.frame().clock().wind())/4));
            double blend=hand.stage()==0?age/Math.max(1,lease.frame().clock().wind()):holding?1:
                1-age/Math.max(1.,lease.frame().clock().recover()*.5);
            if(hand.stage()==4){
                var away=lease.frame().center().subtract(anchor).multiply(1,0,1).normalize();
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
