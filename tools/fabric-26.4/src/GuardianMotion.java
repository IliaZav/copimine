package me.copimine.client;

import java.util.*;
import me.copimine.client.ChameleonGuardianGeometry.*;
import me.copimine.fabric.event.GuardianDirector;

/** Layer authored upper-body motion over planted legs. Contact is keyed to the server clock. */
final class GuardianMotion {
    private static final GuardianDirector.Skill[] skills=GuardianDirector.Skill.values();
    // Tops of the two authored thighs are at Y=36; the body bind pivot is at Y=62.
    // The geometry adapter flips source Y. Keep the centre of the seam on the
    // same point as the planted idle legs while the combat layer twists the torso.
    static final Point HIP_SEAM=new Point(0,-36,.75f);
    private static final class Attachments {
        static final ChameleonGuardianGeometry GEOMETRY=ChameleonGuardianGeometry.load();
        static final Map<String,Point> ROOTS=Map.of(
            "head",pivot("head"),"right_hand",pivot("right_hand"),"left_hand",pivot("left_hand"));
        private static Point pivot(String name){
            var p=GEOMETRY.transformedBonePivot(name);
            return new Point(p.x(),p.y(),p.z());
        }
    }
    private static float smooth(float u){u=Math.clamp(u,0,1);return u*u*(3-2*u);}
    private record Clip(String id,float marker,float duration){}
    static int appearance(int phase,float hp){
        int form=Math.clamp(phase,0,3);
        if(form!=3)return form;
        return hp<=.10f?5:hp<=.20f?4:3;
    }
    private static Clip source(int id,int duration){
        return switch(id){
            case 8->new Clip("MELEE_SWIPE",26,60);
            case 2->new Clip("GROUND_SLAM",110,180.834f);
            case 3->new Clip("SPELL_RIFT_ARROWS",5.6f,20);
            case 4->new Clip("SPELL_ARENA_INFERNO",5.2f,20);
            case 18->new Clip("HURT",7,20);
            case 12->duration>100?new Clip("LAST_STAND_INTRO",74,104):new Clip("PHASE_TRANSITION",18,44);
            case 17->new Clip("CHEST_STRIKE",40,80.834f);
            default->null;
        };
    }
    static float sourceFrame(float age,float contact,float duration,float marker,float clipDuration){
        if(age<=contact)return marker*Math.clamp(age/Math.max(1,contact),0,1);
        return marker+(clipDuration-marker)*Math.clamp((age-contact)/Math.max(1,duration-contact),0,1);
    }
    private static Point mix(Point a,Point b,float u){
        return new Point(a.x()+(b.x()-a.x())*u,a.y()+(b.y()-a.y())*u,a.z()+(b.z()-a.z())*u);
    }
    private static void blend(Map<String,BoneDelta> map,String key,BoneDelta b,float u){
        var a=map.getOrDefault(key,new BoneDelta(null,null,null));
        map.put(key,new BoneDelta(mix(a.translation(),b.translation(),u),mix(a.rotation(),b.rotation(),u),mix(a.scale(),b.scale(),u)));
    }
    private static void turn(Map<String,BoneDelta> map,String key,float x,float y,float z){
        var old=map.getOrDefault(key,new BoneDelta(null,null,null));
        var r=old.rotation();
        map.put(key,new BoneDelta(old.translation(),new Point(r.x()+x,r.y()+y,r.z()+z),old.scale()));
    }
    private static BoneDelta shift(BoneDelta bone,float x,float y,float z){
        var t=bone.translation();
        // BoneDelta uses source coordinates; the measured offset uses renderer coordinates.
        return new BoneDelta(new Point(t.x()-x,t.y()-y,t.z()+z),bone.rotation(),bone.scale());
    }
    private static void anchorUpperBody(Map<String,BoneDelta> map,GuardianPose base){
        var geo=Attachments.GEOMETRY;
        var rest=base.deltaFor("body");
        var rotated=map.get("body");
        if(rest.equals(rotated))return;
        var seam=geo.transformBodyAttachment(HIP_SEAM,rest);
        var moved=geo.transformBodyAttachment(HIP_SEAM,rotated);
        var anchored=shift(rotated,seam.x()-moved.x(),seam.y()-moved.y(),seam.z()-moved.z());
        map.put("body",anchored);
        // The Bedrock head and arms are independent roots, not children of the
        // body. Carry their anchors along without changing their individual turns.
        Attachments.ROOTS.forEach((name,point)->{
            var before=geo.transformBodyAttachment(point,rest);
            var after=geo.transformBodyAttachment(point,anchored);
            map.put(name,shift(map.get(name),after.x()-before.x(),after.y()-before.y(),after.z()-before.z()));
        });
    }
    static GuardianPose stance(int phase,float time){
        var base=UserEndBossAnimationPlayer.sample("IDLE_BREATH",time);
        if(phase<=0)return base;
        var map=new HashMap<>(base.deltas());
        float breath=(float)Math.sin(time*.12f);
        switch(phase){
            case 1->{
                turn(map,"body",4,11,0);turn(map,"head",-6,-9,-3);
                turn(map,"right_hand",-17,12,8);turn(map,"left_hand",12,-8,-28);
                turn(map,"right_hand_low",-22,0,11);
            }
            case 2->{
                turn(map,"body",-5,0,breath*1.6f);turn(map,"head",8,0,0);
                turn(map,"right_hand",-28,10,26);turn(map,"left_hand",-29,-10,-26);
                turn(map,"right_hand_low",-31,10,3);turn(map,"left_hand_low",-31,-10,-3);
            }
            default->{
                turn(map,"body",13+breath*2,0,0);turn(map,"head",-8,0,0);
                turn(map,"right_hand",8,9,38);turn(map,"left_hand",8,-9,-38);
                turn(map,"right_hand_low",18,11,-4);turn(map,"left_hand_low",18,-11,4);
            }
        }
        anchorUpperBody(map,base);
        return new GuardianPose(map);
    }
    private static GuardianPose connect(GuardianPose from,GuardianPose to,float progress){
        var bones=new HashMap<>(from.deltas());
        var names=new HashSet<>(from.deltas().keySet());names.addAll(to.deltas().keySet());
        for(var name:names)blend(bones,name,to.deltaFor(name),progress);
        return new GuardianPose(bones);
    }
    private static GuardianPose death(float age){
        if(age<100)return UserEndBossAnimationPlayer.sample("DEATH_STAGGER",age*.6f);
        if(age<200)return connect(UserEndBossAnimationPlayer.sample("DEATH_STAGGER",60),
                UserEndBossAnimationPlayer.sample("DEATH_KNEEL",(age-100)*.8f),smooth((age-100)/18));
        if(age<300)return connect(UserEndBossAnimationPlayer.sample("DEATH_KNEEL",80),
                UserEndBossAnimationPlayer.sample("DEATH_SHATTER",(age-200)*.6f),smooth((age-200)/18));
        return connect(UserEndBossAnimationPlayer.sample("DEATH_SHATTER",60),
                UserEndBossAnimationPlayer.sample("DYING",Math.min(age-300,40)),smooth((age-300)/13));
    }
    static GuardianPose hurt(GuardianPose base,float remaining){
        if(remaining<=0)return base;
        var hit=UserEndBossAnimationPlayer.sample("HURT",(10-Math.clamp(remaining,0,10))*2);
        var map=new HashMap<>(base.deltas());
        float strength=.68f*smooth(remaining/7);
        for(String key:List.of("body","head","right_hand","right_hand_low","left_hand","left_hand_low"))
            blend(map,key,hit.deltaFor(key),strength);
        anchorUpperBody(map,base);
        return new GuardianPose(map);
    }
    static GuardianPose sample(int id,float age,int duration,float time,float speed){
        age=Math.max(0,age);
        if(id==me.copimine.fabric.Protocol.DEATH_CAST)return death(age);
        if(id==0 || age>=duration)return UserEndBossAnimationPlayer.sample(speed>.05?"RUN":"IDLE_BREATH",time);
        float contact=switch(id){case 5,13,14,15->30;case 6->45;case 12->duration*.56f;case 17->46;case 18->9;default->50;};
        if(id!=1 || duration<100)for(var skill:skills)if(skill.id==id)contact=skill.impact;
        var base=UserEndBossAnimationPlayer.sample("IDLE_BREATH",time);
        var map=new HashMap<>(base.deltas());
        float wind=smooth(age/(contact*.72f))*(1-smooth((age-contact*.72f)/(contact*.28f)));
        float hit=smooth((age-contact+6)/6)*(1-smooth((age-contact)/Math.max(1,duration-contact)));
        float follow=smooth((age-contact)/5)*(1-smooth((age-contact-5)/Math.max(1,duration-contact-5)));
        if(id==1 && duration>100){
            if(age>=contact && age<duration-30){
                // Brace until the last damage frame, with a quiet pulse instead
                // of easing all the way back to idle while the beam is live.
                hit=.86f+.12f*(float)Math.sin((age-contact)*.21);
            }else if(age>=duration-30)hit=.85f*(1-smooth((age-duration+30)/30));
        }
        float twist=0,lean=-9*wind+14*hit,raise=0,open=0;
        switch(id){
            case 8,9->{twist=(id==8?42:-62)*(wind-hit);raise=34*wind+73*hit;open=58*wind-39*hit;}
            case 2,10,13->{raise=138*wind+35*hit;lean=-17*wind+32*hit;open=19*wind;}
            case 11->{raise=35*wind+90*hit;open=-29*wind+12*hit;}
            case 1->{open=66*(wind+hit);raise=56*wind+68*hit;lean=-14*wind+6*hit;}
            case 5->{twist=34*wind-47*follow;raise=92*hit+24*wind;open=45*wind-54*hit;}
            case 6->{twist=55*wind-68*hit;open=80*(hit+wind);raise=45*hit;}
            case 12->{raise=125*wind+68*hit;open=55*hit;lean=19*wind-18*hit;}
            case 18->{raise=28+16*wind;open=18*wind;lean=25*(1-smooth(age/duration));twist=0;}
            case 17->{raise=70*wind+40*hit;open=22*wind+50*hit;lean=-12*wind+18*hit;twist=-18*wind+28*hit;}
            default->{raise=95*wind+55*hit;open=43*wind+68*hit;twist=15*follow;}
        }
        turn(map,"body",lean,twist,5*follow);
        turn(map,"head",-lean*.7f,-twist*.65f,0);
        for(int side:new int[]{-1,1}){
            String hand=side<0?"right_hand":"left_hand";
            float strength=(id==8 || id==5) && side>0?.25f:1;
            turn(map,hand,-raise*strength,side*open*strength,side*15*wind);
            turn(map,hand+"_low",(-44*wind+19*follow)*strength,side*19*hit,-side*10*follow);
        }
        var clip=source(id,duration);
        if(clip!=null){
            float frame=sourceFrame(age,contact,duration,clip.marker,clip.duration);
            float local=frame/(float)me.copimine.protocol.BossAnimationPlayback.rate(clip.id);
            var authored=UserEndBossAnimationPlayer.sample(clip.id,local);
            // Keep the published planted leg mesh; authored upper body follows
            // the exact gameplay contact marker with smooth entry and recovery.
            float blend=.64f*smooth(age/4)*smooth((duration-age)/9);
            for(String key:List.of("body","head","right_hand","right_hand_low","left_hand","left_hand_low"))
                blend(map,key,authored.deltaFor(key),blend);
        }
        anchorUpperBody(map,base);
        return new GuardianPose(map);
    }
}
