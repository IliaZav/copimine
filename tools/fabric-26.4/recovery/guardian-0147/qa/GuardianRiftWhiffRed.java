package me.copimine.fabric.event;

import java.util.UUID;

/** Exact unmodified baseline reproducer: a phase-II shove is treated as landed without any hit. */
public final class GuardianRiftWhiffRed {
    public static void main(String[] args) {
        UUID player=UUID.fromString("467dc71f-4928-44bf-b83f-9891f944395a");
        GuardianDirector d=new GuardianDirector();
        d.enter(1,0,0);
        var a=d.begin(40,player,4,72,0,4,1);
        require(a!=null && a.skill()==GuardianDirector.Skill.SWIPE,"expected first approach");
        d.recover(100);
        var b=d.begin(140,player,4,72,0,4,1);
        require(b!=null && b.skill()==GuardianDirector.Skill.CRUSH,"expected second physical attack");
        d.recover(200);
        var c=d.begin(240,player,4,72,0,4,1);
        require(c!=null && c.skill()==GuardianDirector.Skill.SHOVE,"expected committed Rift shove");
        // No accepted hit is reported. The player independently moves out while the attack recovers.
        long end=c.start()+c.skill().ticks;
        d.recover(end);
        var next=d.begin(end+20,player,8,72,0,8,1);
        require(next==null, "RIFT_SHOVE_WHIFF_BUG: selected "+(next==null?"null":next.skill())+" without accepted shove");
        System.out.println("RIFT_SHOVE_NO_FREE_FOLLOWUP_PASS");
    }
    private static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
