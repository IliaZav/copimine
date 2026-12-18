package me.copimine.fabric.event;

import java.util.UUID;

/** Shared strike clock. Tick zero commits facing and origin, then contact and recovery. */
public final class GuardianDirector {
    public enum Skill {
        SWIPE(8,13,28), CLEAVE(9,21,39), CRUSH(10,28,47), SHOVE(11,16,34),
        BEAM(1,38,61), SLAM(2,30,58), FAN(3,24,51), FURNACE(4,36,82), CHEST(17,46,86);
        public final int id,impact,ticks;
        Skill(int id,int impact,int ticks){this.id=id;this.impact=impact;this.ticks=ticks;}
        public boolean physical(){return id>=8 && id<=11;}
    }
    public record Cast(Skill skill,UUID target,double x,double y,double z,long start){
        public int left(long tick){return skill.ticks-(int)(tick-start);}
    }
    private int combo,sequence,form,ranged,special;
    private long ready,transitionEnd,magicReady;
    private Cast cast;
    private UUID focus,riftFollowUp;
    private long review,riftFollowUpUntil;
    private final java.util.Map<UUID,Long> pressure=new java.util.HashMap<>();
    public void hit(UUID id,long now){pressure.put(id,now);}
    public UUID focus(){return focus;}
    public boolean reassess(long now){return now>=review;}
    public double score(UUID id,long now,double distance,boolean visible){
        long age=now-pressure.getOrDefault(id,now-200);
        double aggro=Math.clamp(1-age/100.0,0,1);
        return (visible?0:60)+distance*(form==1?.36:.85)-aggro*(form==1?14:7)
            +(id.equals(focus)?-2:0);
    }
    public void select(UUID id,long now){
        focus=id;
        // A watchable commitment. The hunt adjusts sooner than either opening
        // or overload; stale/invisible targets are still replaced immediately.
        review=now+switch(form){case 0->160;case 1->100;case 2->125;default->145;};
    }

    public void enter(int phase,long tick,int transition){
        focus=null;review=0;pressure.clear();
        form=phase;sequence=combo=ranged=special=0;cast=null;
        riftFollowUp=null;riftFollowUpUntil=0;
        transitionEnd=tick+transition;ready=transitionEnd+12;magicReady=transitionEnd+36;
    }
    public int transition(long now){return (int)Math.max(0,transitionEnd-now);}
    public Cast active(){return cast;}
    public void recover(long now){
        ready=now+(cast!=null && cast.skill.physical()?10-2*form:22);cast=null;
    }
    public Cast begin(long now,UUID target,double x,double y,double z,double distance,int nearby){
        if(now<ready || cast!=null || target==null || distance>48)return null;
        // Form II can make space with a single shove and spend that opening
        // on one warned volley. Changing targets or losing the opening must
        // not let the next approach inherit the pre-armed cast.
        if(riftFollowUp!=null){
            if(now>riftFollowUpUntil || !target.equals(riftFollowUp))riftFollowUp=null;
            else if(distance>=5.2 && distance<=13){
                riftFollowUp=null;ranged++;combo=0;magicReady=now+Skill.FAN.ticks+76;
                return cast=new Cast(Skill.FAN,target,x,y,z,now);
            }
        }
        Skill skill;
        if(form<3 && now>=magicReady && (ranged<2 || distance>9) && (distance>5 || combo>=2)){
            int step=special++;
            skill=switch(form){
                case 0->distance<=10 && (nearby>=2 || step%2==0)?Skill.SLAM:Skill.BEAM;
                case 1->distance>18 && step%2==0?Skill.BEAM:distance>9?Skill.CHEST:
                        distance<=4.2 && step%2==0?Skill.SHOVE:Skill.FAN;
                default->step%3==0?Skill.FURNACE:distance>12?(step%3==1?Skill.CHEST:Skill.FAN):Skill.SLAM;
            };
            ranged++;combo=0;magicReady=now+skill.ticks+100-24*form;
            if(form==1 && skill==Skill.SHOVE){
                riftFollowUp=target;riftFollowUpUntil=now+skill.ticks+64;
            }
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
    static boolean strikeHeight(Skill skill,int form,double offset){
        // Awakening telegraphs a low swipe; a timely jump evades it. The
        // broad cleave and the heavy overhead strike are not ground sweeps.
        return Math.abs(offset)<=2.6 && (form!=0 || skill!=Skill.SWIPE || offset<=.85);
    }
    public static boolean inArc(double x,double z,double heading,double range,double half){
        return x*x+z*z<=range*range && Math.abs(Math.IEEEremainder(Math.atan2(z,x)-heading,Math.PI*2))<=half;
    }
    public static boolean gap(double angle,double axis){
        return Math.abs(Math.IEEEremainder(angle-axis,Math.PI))<.38;
    }
}
