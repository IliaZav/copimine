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
        // Fissures underfoot must be a Phase III signature. A close-range
        // Phase II combatant sees a shove before the telegraphed fan instead.
        director.enter(1,0,0);
        var firstHunt=director.begin(12,player,3,1,0,3,1);
        verify(firstHunt!=null && firstHunt.skill()==SWIPE,"Rift begins with a physical strike");
        director.recover(40);
        var secondHunt=director.begin(48,player,3,1,0,3,1);
        verify(secondHunt!=null && secondHunt.skill()==CRUSH,"Rift heavy pressure keeps its warning");
        director.recover(95);
        var castRift=director.begin(103,player,3,1,0,3,1);
        verify(castRift!=null && castRift.skill()==SHOVE,"Rift disengages with a readable shove; fissures belong to Overload");
        director.recover(137);
        verify(director.begin(144,player,3,1,0,3,1)==null,"Rift must allow seven ticks of response after shove recovery");
        var castRiftFollowUp=director.begin(145,player,7,1,0,7,1);
        verify(castRiftFollowUp!=null && castRiftFollowUp.skill()==FAN,"Rift returns with one warned fan after the disengage");
        verify(GuardianDirector.strikeHeight(SWIPE,0,0),"opening low sweep reaches grounded target");
        verify(!GuardianDirector.strikeHeight(SWIPE,0,1.08),"opening low sweep has an actual jump counter");
        verify(GuardianDirector.strikeHeight(CRUSH,0,1.08),"jump is not a universal melee counter");
        verify(GuardianDirector.strikeHeight(SWIPE,1,1.08),"Rift's higher swing is distinct from the opening swipe");
        var another=UUID.fromString("22222222-2222-3333-4444-555555555555");
        director.enter(1,0,0);
        director.begin(12,player,3,1,0,3,1);director.recover(40);
        director.begin(48,player,3,1,0,3,1);director.recover(95);
        verify(director.begin(103,player,3,1,0,3,1).skill()==SHOVE,"follow-up setup");
        director.recover(137);
        verify(director.begin(145,another,7,1,0,7,1)==null,"the old shove cannot be spent on a new target");
        verify(director.begin(146,player,7,1,0,7,1)==null,"changing target cancels the follow-up");
        var muzzle=new net.minecraft.world.phys.Vec3(1,2.55,0);
        var raised=new net.minecraft.world.phys.Vec3(8,4,0);
        var fan=GuardianProjectilePattern.lock(FAN,muzzle,raised);
        verify(fan.size()==7 && fan.get(0).z*fan.get(6).z<0,"the full spread leaves separate advertised lanes");
        var centerShot=fan.get(3);var upward=raised.subtract(muzzle).normalize();
        verify(centerShot.y>0 && centerShot.normalize().dot(upward)>.99999,"walkway target is not shot beneath");
        verify(fan.stream().allMatch(v->Math.abs(v.length()-.44)<1e-6 && Math.abs(v.y-centerShot.y)<1e-6),
                "sideways spread must not change elevation, pitch or velocity");
        var lowered=raised.subtract(new net.minecraft.world.phys.Vec3(0,5,0));
        verify(GuardianProjectilePattern.lock(FAN,muzzle,lowered).get(3).y<0,"a descending lane also tracks the captured elevation");
        var chest=GuardianProjectilePattern.lock(CHEST,muzzle,raised);
        verify(chest.size()==1 && chest.getFirst().normalize().dot(upward)>.99999,"the chest shot uses exactly its announced fixed frame");
        var edge=GuardianProjectilePattern.edge(muzzle,centerShot,net.minecraft.world.phys.Vec3.ZERO,28);
        verify(Math.abs(edge.horizontalDistance()-28)<1e-6,"projectile warning stops on the playable boundary");
        verify(GuardianProjectilePattern.lock(FAN,muzzle,muzzle).isEmpty(),"degenerate target emits no phantom shot");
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
