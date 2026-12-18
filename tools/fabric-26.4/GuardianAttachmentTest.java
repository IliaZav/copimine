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
        if(before<2||after>0.00005)throw new AssertionError("Unstable hip seam: "+before+" -> "+after);
        System.out.printf(java.util.Locale.ROOT,
            "Guardian hip across %d poses: raw %.6f -> anchored %.9f model px; SWIPE raw %.6f; SLAM raw %.6f; identical leg mesh at contact%n",
            frames,before,after,swipeBefore,slamBefore);
    }
}
