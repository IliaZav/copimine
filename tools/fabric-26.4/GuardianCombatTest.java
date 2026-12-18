package me.copimine.fabric.event;

import java.util.UUID;
import static me.copimine.fabric.event.GuardianDirector.Skill.*;

public final class GuardianCombatTest {
    private static void verify(boolean ok,String name){if(!ok)throw new AssertionError(name);}

    public static void main(String[] args) {
        UUID player=UUID.fromString("11111111-2222-3333-4444-555555555555");
        var director=new GuardianDirector();
        for(int p=0;p<4;p++){
            director.enter(p,100,20);
            verify(director.begin(131,player,1,2,3,3,3)==null,"attack during transition");
            var cast=director.begin(132,player,1,2,3,3,3);
            verify(cast.skill()==CLEAVE&&cast.x()==1&&cast.y()==2&&cast.z()==3,"first group strike frame");
            verify(cast.left(cast.start()+cast.skill().impact)>0,"contact must leave recovery");
            verify(director.begin(200,player,1,2,3,3,3)==null,"no overlap");
            director.recover(201);
            verify(director.begin(202,player,1,2,3,3,1)==null,"physical recovery gate");
            var next=director.begin(220,player,1,2,3,3,1);
            verify(next.skill()==CRUSH,"authored combo order");
            director.enter(p,250,0);
            verify(director.active()==null && director.focus()==null,"phase reset leaves no attack or old target");
            var ranged=director.begin(300,player,1,2,3,25,1);
            if(p==3)verify(ranged==null,"Last Seal uses its own heavy slot");
            else verify(ranged.skill()==(p==2?FURNACE:BEAM),"phase's first ranged answer");
        }
        verify(GuardianDirector.inArc(5,0,0,6,.5),"front in reach");
        verify(!GuardianDirector.inArc(0,5,0,6,.5),"side is a dodge");
        verify(!GuardianDirector.inArc(7,0,0,6,.5),"outside reach");
        verify(GuardianDirector.gap(Math.PI,0) && !GuardianDirector.gap(Math.PI/2,0),"visible gaps appear on opposite exits");

        verify(me.copimine.fabric.GuardianArc.shape(0)==0 &&
                me.copimine.fabric.GuardianArc.shape(me.copimine.fabric.GuardianArc.WARNING)==1 &&
                me.copimine.fabric.GuardianArc.shape(me.copimine.fabric.GuardianArc.WARNING+me.copimine.fabric.GuardianArc.TICKS/2)==1 &&
                me.copimine.fabric.GuardianArc.shape(me.copimine.fabric.GuardianArc.WARNING+me.copimine.fabric.GuardianArc.TICKS+
                        me.copimine.fabric.GuardianArc.RECOVERY)==0,"whole sweep model mirrors gameplay phase");
        int warning=LastSealClock.BEAM_WARN, live=LastSealClock.BEAM_ACTIVE, recovery=LastSealClock.BEAM_RECOVER;
        verify(live==20*20,"20 second beam");
        verify(LastSealClock.moment(warning-1,warning,live,recovery)==LastSealClock.Moment.WARNING,"cannot damage during warning");
        verify(LastSealClock.moment(warning,warning,live,recovery)==LastSealClock.Moment.CONTACT,"first active tick");
        verify(LastSealClock.moment(warning+live-1,warning,live,recovery)==LastSealClock.Moment.CONTACT,"last active tick");
        verify(LastSealClock.moment(warning+live,warning,live,recovery)==LastSealClock.Moment.RECOVERY,"contact ends before recovery");
        verify(LastSealClock.moment(warning+live+recovery,warning,live,recovery)==LastSealClock.Moment.DONE,"slot releases");
        verify(LastSealClock.resumeGap(10,-1)==10,"idle restart preserves short gap");
        verify(LastSealClock.resumeGap(10,12)==72,"interrupted cast must not replay");
        verify(LastSealClock.resumeGap(150,12)==150,"longer stored gap wins");
        verify(LastSealClock.ticks(Long.MAX_VALUE)==6000 && LastSealClock.ticks(Long.MIN_VALUE)==0,"corrupt cooldown does not overflow");
        System.out.println("GuardianCombatTest OK");
    }
}
