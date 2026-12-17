package me.copimine.client;

import java.util.*;
import me.copimine.client.ChameleonGuardianGeometry.*;
import me.copimine.fabric.event.GuardianDirector;

/** Layer authored upper-body motion over planted legs. Contact is keyed to the server clock. */
final class GuardianMotion {
    private static final GuardianDirector.Skill[] skills=GuardianDirector.Skill.values();
    private static float smooth(float u){u=Math.clamp(u,0,1);return u*u*(3-2*u);}
    private static void turn(Map<String,BoneDelta> map,String key,float x,float y,float z){
        var old=map.getOrDefault(key,new BoneDelta(null,null,null));
        var r=old.rotation();
        map.put(key,new BoneDelta(old.translation(),new Point(r.x()+x,r.y()+y,r.z()+z),old.scale()));
    }
    static GuardianPose sample(int id,float age,int duration,float time,float speed){
        if(id==0 || age>=duration)return UserEndBossAnimationPlayer.sample(speed>.05?"RUN":"IDLE_BREATH",time);
        float contact=switch(id){case 5,13,14,15->30;case 6->45;case 12->duration*.56f;default->50;};
        if(id!=1 || duration<100)for(var skill:skills)if(skill.id==id)contact=skill.impact;
        var map=new HashMap<>(UserEndBossAnimationPlayer.sample("IDLE_BREATH",time).deltas());
        float wind=smooth(age/(contact*.72f))*(1-smooth((age-contact*.72f)/(contact*.28f)));
        float hit=smooth((age-contact+6)/6)*(1-smooth((age-contact)/Math.max(1,duration-contact)));
        float follow=smooth((age-contact)/5)*(1-smooth((age-contact-5)/Math.max(1,duration-contact-5)));
        float twist=0,lean=-9*wind+14*hit,raise=0,open=0;
        switch(id){
            case 8,9->{twist=(id==8?42:-62)*(wind-hit);raise=34*wind+73*hit;open=58*wind-39*hit;}
            case 2,10,13->{raise=138*wind+35*hit;lean=-17*wind+32*hit;open=19*wind;}
            case 11->{raise=35*wind+90*hit;open=-29*wind+12*hit;}
            case 1->{open=66*(wind+hit);raise=56*wind+68*hit;lean=-14*wind+6*hit;}
            case 5->{twist=34*wind-47*follow;raise=92*hit+24*wind;open=45*wind-54*hit;}
            case 6->{twist=55*wind-68*hit;open=80*(hit+wind);raise=45*hit;}
            case 12->{raise=125*wind+68*hit;open=55*hit;lean=19*wind-18*hit;}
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
        return new GuardianPose(map);
    }
}
