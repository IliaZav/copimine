package me.copimine.fabric.event;

import java.util.UUID;

/** Shared strike clock. Tick zero commits facing and origin, then contact and recovery. */
public final class GuardianDirector {
    public enum Skill {
        SWIPE(8,13,28), CLEAVE(9,21,39), CRUSH(10,28,47), SHOVE(11,16,34),
        BEAM(1,38,61), SLAM(2,30,58), FAN(3,24,51), FURNACE(4,36,82);
        public final int id,impact,ticks;
        Skill(int id,int impact,int ticks){this.id=id;this.impact=impact;this.ticks=ticks;}
        public boolean physical(){return id>=8;}
    }
    public record Cast(Skill skill,UUID target,double x,double y,double z,long start){
        public int left(long tick){return skill.ticks-(int)(tick-start);}
    }
    private int combo,sequence,form,ranged,special;
    private long ready,transitionEnd,magicReady;
    private Cast cast;
    public void enter(int phase,long tick,int transition){
        form=phase;sequence=combo=ranged=special=0;cast=null;
        transitionEnd=tick+transition;ready=transitionEnd+12;magicReady=transitionEnd+36;
    }
    public int transition(long now){return (int)Math.max(0,transitionEnd-now);}
    public Cast active(){return cast;}
    public void recover(long now){
        ready=now+(cast!=null && cast.skill.physical()?10-2*form:22);cast=null;
    }
    public Cast begin(long now,UUID target,double x,double y,double z,double distance,int nearby){
        if(now<ready || cast!=null || target==null)return null;
        Skill skill;
        if(form<3 && now>=magicReady && ranged<2 && (distance>5 || combo>=2)){
            int step=special++;
            skill=switch(form){
                case 0->distance<=12?Skill.SLAM:Skill.BEAM;
                case 1->step%3==2?Skill.FAN:Skill.FURNACE;
                default->step%2==0?Skill.FURNACE:Skill.SLAM;
            };
            ranged++;combo=0;magicReady=now+skill.ticks+100-24*form;
        }else{
            if(distance>5)return null;
            ranged=0;
            combo++;
            skill=switch(sequence++%4){
                case 0->nearby>=2?Skill.CLEAVE:Skill.SWIPE;
                case 1->Skill.CRUSH;
                case 2->nearby>=2?Skill.SWIPE:Skill.CLEAVE;
                default->Skill.SHOVE;
            };
        }
        return cast=new Cast(skill,target,x,y,z,now);
    }
    public static boolean inArc(double x,double z,double heading,double range,double half){
        return x*x+z*z<=range*range && Math.abs(Math.IEEEremainder(Math.atan2(z,x)-heading,Math.PI*2))<=half;
    }
    public static boolean gap(double angle,double axis){
        return Math.abs(Math.IEEEremainder(angle-axis,Math.PI))<.38;
    }
}
