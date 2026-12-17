package me.copimine.fabric.event;

import java.util.UUID;

/** Deterministic encounter clock. The entity renderer uses the same cast ID and duration. */
public final class GuardianDirector {
    public enum Skill {
        BEAM(1,42), SLAM(2,40), FAN(3,50), FURNACE(4,60), GRAB(5,90), SWEEP(6,72), LANCE(7,68);
        public final int id,ticks;
        Skill(int id,int ticks){this.id=id;this.ticks=ticks;}
    }
    private static final Skill[][] DECK={
        {Skill.BEAM,Skill.SLAM},
        {Skill.FAN,Skill.SLAM,Skill.BEAM,Skill.FURNACE},
        {Skill.FURNACE,Skill.SWEEP,Skill.FAN,Skill.GRAB},
        {Skill.LANCE,Skill.GRAB,Skill.SWEEP,Skill.BEAM,Skill.FURNACE,Skill.FAN}
    };
    public record Cast(Skill skill,UUID target,double x,double y,double z,long start){
        public int left(long tick){return skill.ticks-(int)(tick-start);}
    }
    private int cursor,form;
    private long ready,transitionEnd;
    private Cast cast;
    public void enter(int phase,long tick,int transition){
        form=phase;cursor=0;cast=null;
        transitionEnd=tick+transition;
        ready=transitionEnd+(transition>0?24:80);
    }
    public int transition(long now){return (int)Math.max(0,transitionEnd-now);}
    public Cast active(){return cast;}
    public void recover(long now){
        cast=null;ready=now+64-8*form;
    }
    public Cast begin(long now,UUID target,double x,double y,double z,double distance){
        if(now<ready || cast!=null || target==null)return null;
        var deck=DECK[form];
        var skill=deck[cursor++%deck.length];
        if(skill==Skill.GRAB && distance>=18)skill=Skill.LANCE;
        if(skill==Skill.SLAM && distance>14)skill=Skill.FAN;
        return cast=new Cast(skill,target,x,y,z,now);
    }
}
