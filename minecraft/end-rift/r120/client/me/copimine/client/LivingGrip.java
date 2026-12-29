package me.copimine.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.RiftMobs.Guardian;
import me.copimine.fabric.SealTentacleStrikePose.Joint;
import me.copimine.fabric.event.ArenaFrame;
import me.copimine.fabric.event.AbyssalSpecials;

/** Deform the four original artist rails attached to the infected torso back sockets.
 *  Socket (joint 0), signed sweep, defence and UVs stay native. Temporal root-relative
 *  exponential smoothing blends every state transition seamlessly without trailing.
 *  R112: adds FAMILY_STORM (9) sky-channeling crown stance + Phase IV Enrage (<22% HP) predator fury. */
final class LivingGrip {
    private static final class SmoothState {
        List<Vec3> offsets;
        double lastTime;
        SmoothState(List<Vec3> offsets, double lastTime) {
            this.offsets = offsets;
            this.lastTime = lastTime;
        }
    }
    private static final Map<Integer, SmoothState> SMOOTH = new HashMap<>();

    private static double ease(double x){x=Math.clamp(x,0,1);return x*x*(3-2*x);}
    private static double bell(double x,double peak,double width){double d=(x-peak)/width;return Math.exp(-d*d);}
    static Vec3 point(Joint j){return new Vec3(j.x(),j.y(),j.z());}

    /** Pure deterministic root-relative blend between two rails; joint 0 stays strictly pinned to target[0]. */
    static List<Joint> smoothStep(List<Joint> prev, List<Joint> target, double blend) {
        if (prev == null || target == null || prev.size() != target.size() || target.size() < 2) return target;
        double a = Math.clamp(blend, 0.0, 1.0);
        if (a >= 0.999) return target;
        Vec3 pRoot = point(prev.getFirst());
        Vec3 tRoot = point(target.getFirst());
        var out = new ArrayList<Joint>(target.size());
        out.add(target.getFirst());
        for (int i = 1; i < target.size(); i++) {
            Joint tj = target.get(i);
            Vec3 pOff = point(prev.get(i)).subtract(pRoot);
            Vec3 tOff = point(tj).subtract(tRoot);
            Vec3 blended = pOff.lerp(tOff, a).add(tRoot);
            out.add(new Joint(blended.x, blended.y, blended.z, tj.radius()));
        }
        return out;
    }

    /** Frame-rate independent root-relative exponential smoothing keyed by (entityId << 3) | slot. */
    static List<Joint> smooth(int key, List<Joint> target, double now, double rate) {
        if (target == null || target.size() < 2 || !Double.isFinite(now)) return target;
        Vec3 tRoot = point(target.getFirst());
        var st = SMOOTH.get(key);
        if (st == null || st.offsets.size() != target.size() || now < st.lastTime || now - st.lastTime > 6.0 || rate >= 100) {
            var offs = new ArrayList<Vec3>(target.size());
            for (var j : target) offs.add(point(j).subtract(tRoot));
            if (SMOOTH.size() > 64) SMOOTH.clear();
            SMOOTH.put(key, new SmoothState(offs, now));
            return target;
        }
        double dt = now - st.lastTime;
        if (dt <= 1e-4) {
            var out = new ArrayList<Joint>(target.size());
            out.add(target.getFirst());
            for (int i = 1; i < target.size(); i++) {
                Vec3 p = tRoot.add(st.offsets.get(i));
                out.add(new Joint(p.x, p.y, p.z, target.get(i).radius()));
            }
            return out;
        }
        double alpha = Math.clamp(1.0 - Math.exp(-dt * rate), 0.0, 1.0);
        var nextOffs = new ArrayList<Vec3>(target.size());
        var out = new ArrayList<Joint>(target.size());
        nextOffs.add(Vec3.ZERO);
        out.add(target.getFirst());
        for (int i = 1; i < target.size(); i++) {
            Joint tj = target.get(i);
            Vec3 tOff = point(tj).subtract(tRoot);
            Vec3 bOff = st.offsets.get(i).lerp(tOff, alpha);
            nextOffs.add(bOff);
            Vec3 p = tRoot.add(bOff);
            out.add(new Joint(p.x, p.y, p.z, tj.radius()));
        }
        st.offsets = nextOffs;
        st.lastTime = now;
        return out;
    }

    static List<Joint> reach(List<Joint> rail,int slot,Vec3 tip,double weight,double time,boolean hold){
        if(rail.size()<2||weight<=0)return rail;
        Vec3 root=point(rail.getFirst());
        Vec3 delta=tip.subtract(root);
        double length=delta.length();
        Vec3 side=new Vec3(-delta.z,0,delta.x).normalize().scale((slot%2==0?1:-1)*Math.min(3.2,length*.20));
        Vec3 shoulder=point(rail.get(1)).subtract(root).normalize();
        Vec3 a=root.add(shoulder.scale(Math.min(length*.35,4.1))).add(side).add(0,slot<2?2.3:.7,0);
        Vec3 b=tip.subtract(delta.scale(.25)).add(side.scale(-.55)).add(0,Math.min(4.2,length*.22),0);
        var out=new ArrayList<Joint>(rail.size());out.add(rail.getFirst());
        for(int i=1;i<rail.size();i++){
            double u=(double)i/(rail.size()-1),v=1-u;
            double wave=Math.sin(u*Math.PI);
            Vec3 p=root.scale(v*v*v).add(a.scale(3*v*v*u)).add(b.scale(3*v*u*u)).add(tip.scale(u*u*u));
            p=p.add(side.scale(.17*wave*Math.sin(time*.21+slot*1.9-u*7.2)));
            if(hold&&u>.65){
                double curl=(u-.65)/.35;
                p=p.lerp(tip.add(Math.sin(curl*Math.PI*2)*.52,(curl-.5)*.85,Math.cos(curl*Math.PI*2)*.52),
                    Math.sin(Math.PI*curl)*ease(curl*4));
            }
            Joint j=rail.get(i);p=point(j).lerp(p,ease(weight));
            out.add(new Joint(p.x,p.y,p.z,j.radius()));
        }
        return out;
    }

    /** Organic infected-back idle: upper pair poised over shoulders, lower pair coiled along flanks. */
    static List<Joint> rest(List<Joint> rail,int slot,double time){
        if(rail.size()<2)return rail;
        var out=new ArrayList<Joint>(rail.size());out.add(rail.getFirst());
        var root=point(rail.getFirst());
        boolean upper=slot<2;
        double sideSign=(slot%2==0)?1.0:-1.0;
        double breath=Math.sin(time*0.048+slot*0.65);
        for(int i=1;i<rail.size();i++){
            Joint j=rail.get(i);double s=i/(rail.size()-1.);
            double phase=time*(0.068+0.008*slot)+slot*2.15-s*4.9;
            double sec=time*(0.115+0.007*slot)+slot*1.37-s*7.1;
            Vec3 d=point(j).subtract(root);
            double archYaw=upper
                ? sideSign*(0.18*Math.sin(s*Math.PI)-0.12*s)+0.16*s*s*Math.sin(phase)
                : sideSign*(0.42*s-0.14*s*s)+0.24*s*s*(0.72*Math.sin(phase)+0.28*Math.cos(sec));
            double lift=upper
                ? (1.35*Math.sin(s*Math.PI)+0.42*s*s*breath+0.38*s*s*Math.sin(phase+0.68))
                : (-0.68*s+0.35*s*s*Math.sin(phase+0.82)+0.14*s*s*Math.cos(sec));
            double radialScale=1.0+(upper?0.055:0.04)*breath*Math.sin(s*Math.PI);
            Vec3 p=root.add(d.scale(radialScale).yRot((float)archYaw)).add(0,lift,0);
            out.add(new Joint(p.x,p.y,p.z,j.radius()));
        }
        return out;
    }

    /** Drive the four artist rails as true melee weapons (cleave, slam, scissor cross-rend, staggered spear lunge). */
    static List<Joint> meleeStrike(List<Joint> rail,int slot,int cast,double progress,double yawRad,double time){
        if(rail.size()<2||progress<=0||progress>=1)return rail;
        double shift=cast==11?slot*0.035:0.0;
        double u=Math.clamp(progress-shift,0.0,1.0);
        double wind=ease(u/0.35),slash=ease((u-0.31)/0.29),back=ease((u-0.64)/0.36);
        double env=Math.min(wind,1.0-back);
        if(env<=1e-3)return rest(rail,slot,time);
        boolean left=slot%2==0;
        boolean upper=slot<2;
        double sideSign=left?1.0:-1.0;
        double sweep,lift,thrust;
        switch(cast){
            case 8 -> {
                boolean activeSide=left;
                sweep=activeSide?sideSign*(1.62*wind-2.95*slash):sideSign*(0.62*wind+0.78*slash);
                lift=(upper?2.05:-0.25)*wind-(upper?1.22:0.35)*slash;
                thrust=(activeSide?3.6:1.35)*slash;
            }
            case 9 -> {
                sweep=sideSign*(0.62*wind-0.36*slash);
                lift=(upper?4.6:3.1)*wind-(upper?6.5:4.5)*slash;
                thrust=3.3*slash;
            }
            case 10 -> {
                sweep=sideSign*(1.32*wind-2.48*slash);
                lift=(upper?2.35:0.65)*wind-(upper?2.15:1.25)*slash;
                thrust=3.85*slash;
            }
            default -> {
                sweep=sideSign*(0.42*wind*(1.0-slash));
                lift=(upper?1.35:-0.45)*(1.0-slash)+0.48*slash;
                thrust=-1.55*wind*(1.0-slash)+4.65*slash;
            }
        }
        var root=point(rail.getFirst());
        var fwd=new Vec3(-Math.sin(yawRad),0,Math.cos(yawRad));
        var out=new ArrayList<Joint>(rail.size());out.add(rail.getFirst());
        for(int i=1;i<rail.size();i++){
            Joint j=rail.get(i);
            double s=(double)i/(rail.size()-1);
            Vec3 d=point(j).subtract(root).yRot((float)(sweep*s*env));
            Vec3 p=root.add(d)
                .add(fwd.scale(thrust*s*s*env))
                .add(0,lift*s*env+0.26*s*Math.sin(time*0.28+slot*1.4-s*4.2)*env,0);
            out.add(new Joint(p.x,p.y,p.z,j.radius()));
        }
        return out;
    }

    /** Retain the prior normalized probe API; the live path passes the signed clock. */
    static List<Joint> spellStance(List<Joint> rail,int slot,int family,double progress,double time){
        double total=switch(family){
            case AbyssalSpecials.FAMILY_CROSS -> AbyssalSpecials.CROSS_END;
            case AbyssalSpecials.FAMILY_IMPLOSION -> AbyssalSpecials.IMP_END;
            case AbyssalSpecials.FAMILY_STORM -> AbyssalSpecials.STORM_END;
            default -> 100;
        };
        return spellStance(rail,slot,family,progress*total,total,time);
    }

    /** Distinct existing silhouettes evaluated at the real server age. */
    static List<Joint> spellStance(List<Joint> rail,int slot,int family,double age, double total, double time){
        if(rail.size()<2||age<=0||age>=total||total<=0)return rail;
        double progress=age/total;
        double env=family>=7?PhaseFourCueClock.envelope(age,total*.20,PhaseFourCueClock.activeEnd(family,(int)total),total):ease(progress/0.20)*(1.0-ease((progress-0.80)/0.20));
        if(env<=1e-3)return rail;
        double side=slot%2==0?1.0:-1.0;
        boolean upper=slot<2;
        double flare,rise,curl,stretch;
        switch(family){
            case 2 -> {
                flare=0.38*side;
                rise=-2.8*ease(progress/0.35)+1.0*Math.sin(progress*Math.PI*2);
                curl=0.18*Math.sin(time*0.24+slot);
                stretch=1.12;
            }
            case 3 -> {
                double pulse=Math.sin(progress*Math.PI*3.0)*0.45;
                flare=(upper?0.52:0.26)*side;
                rise=upper?(3.8+pulse):(-2.3-pulse*0.6);
                curl=upper?-0.16*side:0.22*side;
                stretch=1.08;
            }
            case 4 -> {
                double flick=Math.sin(time*0.58+slot*1.62);
                flare=0.62*side+0.36*flick;
                rise=(upper?1.8:0.5)+0.75*Math.cos(time*0.52+slot*1.8);
                curl=0.40*flick;
                stretch=1.10;
            }
            case 7 -> {
                double rot2=PhaseFourCueClock.crossTwist(age)*(Math.PI*0.25);
                flare=0.92*side+(upper?0.12:-0.12)*side+rot2*0.65;
                rise=(upper?2.4:-0.6)+0.18*Math.sin(time*0.32+slot);
                curl=0.06*side;
                stretch=1.22;
            }
            case 8 -> {
                if(age<=AbyssalSpecials.IMP_OUTER_WARN){
                    double w=PhaseFourCueClock.ramp(age,0,AbyssalSpecials.IMP_OUTER_WARN);
                    flare=1.05*side*w; rise=3.2*w; curl=0.20*side; stretch=1.20;
                } else if(age<=AbyssalSpecials.IMP_INNER_WARN-5){
                    double k=PhaseFourCueClock.implosionPull(age);
                    flare=(1.05-1.85*k)*side; rise=3.2-2.6*k; curl=(0.20-0.98*k)*side; stretch=1.20-0.34*k;
                } else {
                    double burst=PhaseFourCueClock.implosionBlast(age);
                    flare=(-0.80+1.95*burst)*side; rise=0.6+3.9*burst; curl=(-0.78+1.13*burst)*side; stretch=0.86+0.39*burst;
                }
            }
            case 9 -> { // CELESTIAL_STORM: all 4 kagune thrust skyward like a dark obsidian crown calling down 3 meteor volleys!
                double volleyRecoil = PhaseFourCueClock.stormRecoil(age) * (slot%2==0?0.75:-0.75);
                flare = (upper ? 0.58 : 0.88) * side + 0.14 * Math.sin(time * 0.36 + slot);
                rise = (upper ? 4.8 : 3.2) + volleyRecoil;
                curl = -0.24 * side + 0.12 * Math.cos(time * 0.42 + slot * 1.4);
                stretch = 1.24;
            }
            default -> { return rail; }
        }
        var root=point(rail.getFirst());
        var out=new ArrayList<Joint>(rail.size());out.add(rail.getFirst());
        for(int i=1;i<rail.size();i++){
            Joint j=rail.get(i);
            double s=(double)i/(rail.size()-1);
            double sc=1.0+(stretch-1.0)*s*env;
            Vec3 d=point(j).subtract(root).scale(sc).yRot((float)((flare+curl)*s*s*env));
            Vec3 p=root.add(d).add(0,rise*s*s*env+0.28*s*Math.sin(time*0.18+slot*1.5-s*3.0)*env,0);
            out.add(new Joint(p.x,p.y,p.z,j.radius()));
        }
        return out;
    }

    /** Drive the four artist rails across the ENTIRE Phase IV cinematic (cast == 16, age 82..572):
     *  82..232 coiled awakening -> 232..282 metamorphosis violent flare -> 282..525 8-wall tearing strikes -> 525..572 landing roar! */
    static List<Joint> cinematicTear(List<Joint> rail,int slot,ArenaFrame f,double age,double time){
        if(rail.size()<2||age<82||age>572)return rail;
        double side=slot%2==0?1.0:-1.0;
        boolean upper=slot<2;
        var root=point(rail.getFirst());
        if(age<282){
            double awaken=ease((age-82.0)/60.0);
            double flare=ease((age-232.0)/18.0)*(1.0-ease((age-264.0)/18.0));
            double coil=awaken*(1.0-flare);
            var out=new ArrayList<Joint>(rail.size());out.add(rail.getFirst());
            for(int i=1;i<rail.size();i++){
                Joint j=rail.get(i);
                double s=(double)i/(rail.size()-1);
                double yaw=(coil*(-0.85*side)+flare*(1.22*side))*s*s;
                double lift=(coil*(upper?1.1:-0.6)+flare*(upper?4.4:2.1))*s*s
                    +0.32*s*Math.sin(time*0.26+slot*1.7-s*4.5)*(awaken+flare);
                double sc=1.0-0.22*coil*s+0.26*flare*s;
                Vec3 p=root.add(point(j).subtract(root).scale(sc).yRot((float)yaw)).add(0,lift,0);
                out.add(new Joint(p.x,p.y,p.z,j.radius()));
            }
            return out;
        }
        if(age>525){
            double landFlare=bell(age,540.0,15.0);
            if(landFlare<0.04)return rest(rail,slot,time);
            var out=new ArrayList<Joint>(rail.size());out.add(rail.getFirst());
            for(int i=1;i<rail.size();i++){
                Joint j=rail.get(i);
                double s=(double)i/(rail.size()-1);
                Vec3 p=root.add(point(j).subtract(root).scale(1.0+0.22*landFlare*s).yRot((float)(side*1.05*landFlare*s*s)))
                    .add(0,(upper?3.6:1.4)*landFlare*s*s,0);
                out.add(new Joint(p.x,p.y,p.z,j.radius()));
            }
            return out;
        }
        int idxA=slot,idxB=slot+4;
        double strikeA=310.0+idxA*16.0;
        double strikeB=310.0+idxB*16.0;
        double wA=bell(age,strikeA,18.0);
        double wB=bell(age,strikeB,18.0);
        double weight=Math.max(wA,wB);
        if(weight<0.04)return rest(rail,slot,time);
        int chosen=wB>wA?idxB:idxA;
        double angle=chosen*(Math.PI*0.25);
        double reachR=Math.min(f.radius()*0.82,36.0);
        Vec3 wallPoint=f.center().add(Math.cos(angle)*reachR,6.5+2.0*(slot%2),Math.sin(angle)*reachR);
        return reach(rail,slot,wallPoint,weight,time,false);
    }

    static List<Joint> adapt(List<Joint> input,Guardian g,int slot,Vec3 origin){
        return adapt(input,g,slot,origin,false);
    }
    static List<Joint> adapt(List<Joint> input,Guardian g,int slot,Vec3 origin,boolean signed){
        if(input.size()<2||g.phase()!=3)return GuardVisualHooks.pose(input,g,slot,origin);
        if(signed){
            // Caller supplies the original server-authored sweep rail computed from the same signed frame
            // as its hit/defence geometry. Never add decorative swing or smoothing on that rail.
            var physical=GuardVisualHooks.pose(input,g,slot,origin);
            var mc=Minecraft.getInstance();
            double now=g.level().getGameTime()+mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            return smooth((g.getId()<<3)|(slot&7),physical,now,100);
        }
        var lease=ArenaSpectacle.current;
        if(lease==null||lease.world()!=g.level()||lease.frame().entity()!=g.getId()||lease.frame().phase()!=3||
             g.level().getGameTime()-lease.received()>12)
            return GuardVisualHooks.pose(input,g,slot,origin);
        float partial=Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double now=g.level().getGameTime()+partial;
        var f=lease.frame();
        int key=(g.getId()<<3)|(slot&7);
        if(g.cast()==16){
            double cAge=f.age()+Math.clamp(now-lease.received(),0.,4.);
            var scaled=GuardVisualHooks.pose(input,g,slot,origin);
            return smooth(key,cinematicTear(scaled,slot,f,cAge,now),now,0.52);
        }
        if(f.engaged()<=0)return smooth(key,GuardVisualHooks.pose(rest(input,slot,now),g,slot,origin),now,0.22);
        // During the server's signed defence, retain its exact existing physical rail before
        // cosmetic sway, attack deformation or the causal smoother can move it away from the hitbox.
        var shield=GuardVisualHooks.active;
        if(shield!=null && GuardVisualHooks.level==g.level() && shield.entity()==g.getId()
            && g.level().getGameTime()-GuardVisualHooks.seen>=0 && g.level().getGameTime()-GuardVisualHooks.seen<=6
            && slot==(shield.side()==1?0:1))
            return smooth(key,GuardVisualHooks.pose(input,g,slot,origin),now,100);
        List<Joint> deformed;
        double smoothRate=0.24;
        if(g.cast()>=8&&g.cast()<=11&&f.duration()>0){
            double p=PhaseFourCueClock.meleeProgress(f.age()+Math.clamp(now-lease.received(),0.,4.),f.duration(),f.impact());
            deformed=meleeStrike(input,slot,g.cast(),p,Math.toRadians(g.getYRot(partial)),now);
            smoothRate=100;
        }else if(g.cast()==0){
            deformed=rest(input,slot,now);
        }else{
            deformed=input;
        }
        int fam=f.family();
        if(fam==2||fam==3||fam==4||fam==7||fam==8||fam==9){
            var q=f.clock();
            double total=Math.max(1,q.wind()+q.active()+q.recover());
            double spellAge=q.age()+Math.clamp(now-lease.received(),0.,4.);
            deformed=spellStance(deformed,slot,fam,spellAge,total,now);
            smoothRate=Math.max(smoothRate,fam>=7?100:fam==4?0.44:0.32);
        }
        var rail=GuardVisualHooks.pose(deformed,g,slot,origin);
        boolean enraged = g.getMaxHealth() > 1f && (g.getHealth() / g.getMaxHealth()) < 0.20f;
        // Living recoil when struck, trailing body-velocity sway while moving, and R112 Enrage predator quiver
        if(g.hurtTime>0||enraged||g.getDeltaMovement().horizontalDistanceSqr()>0.002){
            double flinch=g.hurtTime>0?Math.sin(now*1.9+slot*1.7)*0.22*(g.hurtTime/10.0):0.0;
            double fury=enraged?Math.sin(now*0.72+slot*2.1)*0.16:0.0;
            Vec3 vel=g.getDeltaMovement();
            Vec3 lag=new Vec3(-vel.x*1.2,0,-vel.z*1.2);
            double maxLag=1.1;
            if(lag.lengthSqr()>maxLag*maxLag)lag=lag.normalize().scale(maxLag);
            var live=new ArrayList<Joint>(rail.size());live.add(rail.getFirst());
            for(int i=1;i<rail.size();i++){
                Joint j=rail.get(i);double s=(double)i/(rail.size()-1);
                Vec3 p=point(j).add(lag.scale(s*s)).add(fury*s*s*Math.cos(slot), (flinch+fury*0.8)*s, fury*s*s*Math.sin(slot));
                live.add(new Joint(p.x,p.y,p.z,j.radius()));
            }
            rail=live;
        }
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
            return smooth(key,reach(rail,slot,tip,blend,now,holding),now,holding||hand.stage()==4?100:0.58);
        }
        return smooth(key,rail,now,smoothRate);
    }

    static ArtistTentacleRig.Rig ordinary(LastSealLimbMesh.Input input,int stage,double age,double stageAge){
        var lease=ArenaSpectacle.current;
        if(input.role()==21&&lease!=null&&!lease.frame().grips().isEmpty()&&lease.world()==Minecraft.getInstance().level
            &&lease.world().getGameTime()-lease.received()<=12&&lease.world().getEntity(lease.frame().entity()) instanceof Guardian g&&g.isAlive())
            return null;
        return ArtistTentacleRig.ordinary(input,stage,age,stageAge);
    }
}
