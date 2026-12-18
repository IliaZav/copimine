package me.copimine.client;

import java.util.Set;
import me.copimine.client.ChameleonGuardianGeometry.*;
import me.copimine.fabric.event.GuardianDirector.Skill;

public final class GuardianAttachmentTest {
    private static double distance(Point a,Point b){
        return Math.sqrt(Math.pow(a.x()-b.x(),2)+Math.pow(a.y()-b.y(),2)+Math.pow(a.z()-b.z(),2));
    }

    public static void main(String[] args){
        var g=ChameleonGuardianGeometry.load();
        var lower=Set.of("right_leg","left_leg","right_leg_low","left_leg_low","group","group2","group3","group4","group5","group6");
        double before=0,after=0,swipeBefore=0,slamBefore=0;
        int frames=0;
        for(var skill:Skill.values())for(int sample=0;sample<skill.ticks*4;sample++){
            float t=sample/4f;
            var base=UserEndBossAnimationPlayer.sample("IDLE_BREATH",t);
            var pose=GuardianMotion.sample(skill.id,t,skill.ticks,t,0);
            var resting=base.deltaFor("body");
            var corrected=pose.deltaFor("body");
            var unanchored=new BoneDelta(resting.translation(),corrected.rotation(),corrected.scale());
            var hip=GuardianMotion.HIP_SEAM;
            var fixed=g.transformBodyAttachment(hip,resting);
            double old=distance(fixed,g.transformBodyAttachment(hip,unanchored));
            before=Math.max(before,old);
            if(skill==Skill.SWIPE)swipeBefore=Math.max(swipeBefore,old);
            if(skill==Skill.SLAM)slamBefore=Math.max(slamBefore,old);
            after=Math.max(after,distance(fixed,g.transformBodyAttachment(hip,corrected)));
            for(var name:lower)if(!base.deltaFor(name).equals(pose.deltaFor(name)))throw new AssertionError("Moved "+name);
            if(sample==4*skill.impact){
                var prior=g.faces(base).stream().filter(f->lower.contains(f.boneName())).toList();
                var current=g.faces(pose).stream().filter(f->lower.contains(f.boneName())).toList();
                if(prior.isEmpty()||!prior.equals(current))throw new AssertionError("Foot geometry changed at "+skill);
            }
            frames++;
        }
        if(GuardianMotion.sourceFrame(30,30,58,110,180.834f)!=110
                || GuardianMotion.sourceFrame(46,46,86,40,80.834f)!=40
                || GuardianMotion.sourceFrame(13,13,28,26,60)!=26)
            throw new AssertionError("Authored release marker slipped from server contact");
        var braced=GuardianMotion.sample(1,386,480,0,0).deltaFor("right_hand");
        var recovered=GuardianMotion.sample(1,480,480,0,0).deltaFor("right_hand");
        if(distance(braced.rotation(),recovered.rotation())<20)throw new AssertionError("Beam returned to idle before recovery");
        for(float edge:new float[]{100,200,300,340}){
            var beforeEdge=GuardianMotion.sample(16,edge-.01f,400,0,0).deltaFor("body");
            var afterEdge=GuardianMotion.sample(16,edge+.01f,400,0,0).deltaFor("body");
            if(distance(beforeEdge.rotation(),afterEdge.rotation())>.4)throw new AssertionError("Death scene snaps at "+edge);
        }
        var calm=GuardianMotion.stance(0,7);
        var stance=new java.util.HashSet<ChameleonGuardianGeometry.BoneDelta>();
        for(int phase=0;phase<4;phase++){
            var frame=GuardianMotion.stance(phase,7);
            stance.add(frame.deltaFor("right_hand"));
            for(var name:lower)if(!frame.deltaFor(name).equals(calm.deltaFor(name)))
                throw new AssertionError("Phase stance moved planted "+name);
        }
        if(stance.size()!=4)throw new AssertionError("Phase stances are not distinct");
        for(int p=0;p<4;p++)if(GuardianMotion.appearance(p,.40f)!=p)
            throw new AssertionError("Wrong authored atlas for form "+p);
        if(GuardianMotion.appearance(3,.20f)!=4 || GuardianMotion.appearance(3,.10f)!=5
                || GuardianMotion.appearance(2,.05f)!=2 || GuardianMotion.appearance(3,.1001f)!=4)
            throw new AssertionError("Last Seal damage thresholds or earlier phase distinction lost");
        int prev=g.faces(GuardianPose.identity(),0).size();
        for(int tier=1;tier<=2;tier++){
            int next=g.faces(GuardianPose.identity(),tier).size();
            if(next>=prev)throw new AssertionError("Damaged stage did not remove authored plates");
            prev=next;
        }
        if(before<2||after>0.00005)throw new AssertionError("Unstable hip seam: "+before+" -> "+after);
        System.out.printf(java.util.Locale.ROOT,
            "Guardian hip across %d poses: raw %.6f -> anchored %.9f model px; SWIPE raw %.6f; SLAM raw %.6f; identical leg mesh at contact%n",
            frames,before,after,swipeBefore,slamBefore);
    }
}
