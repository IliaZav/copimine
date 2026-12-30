import java.util.*;import me.copimine.waves.cycle.EchoRound;
/** Uses the shipped domain class unchanged, including save+load. */
class EchoMixedProof{
 static void c(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
 long g=199;var p=List.of(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());var a=List.of(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());var e=new EchoRound(g,p);
 for(int i=0;i<3;i++){c(e.bind(g,p.get(i),a.get(i)));for(int j=0;j<EchoRound.INTRO;j++)c(e.presentTick(g,p.get(i),a.get(i)));}
 c(!e.acceptedKill(g,p.get(2),a.get(2),p.get(0)));c(e.acceptedKill(g,p.get(0),a.get(0),p.get(0)));c(!e.mayFight(g,p.get(0),a.get(0),p.get(2)));
 c(e.participantDefeated(g,p.get(1)));c(e.phase()==EchoRound.Phase.PERSONAL);c(!e.mayFight(g,p.get(1),a.get(1),p.get(0)));c(e.mayFight(g,p.get(2),a.get(2),p.get(2)));c(!e.certified(g,p));
 e=EchoRound.load(e.save(),g,p);c(e.phase()==EchoRound.Phase.PERSONAL);c(e.acceptedKill(g,p.get(2),a.get(2),p.get(2)));c(e.phase()==EchoRound.Phase.AID);e=EchoRound.load(e.save(),g,p);
 c(!e.mayFight(g-1,p.get(1),a.get(1),p.get(0)));c(!e.mayFight(g,p.get(1),a.get(1),UUID.randomUUID()));c(e.mayFight(g,p.get(1),a.get(1),p.get(0)));c(e.acceptedKill(g,p.get(1),a.get(1),p.get(0)));
 c(e.view(p.get(1)).state()==EchoRound.State.RESCUED);c(e.certified(g,p));c(!e.acceptedKill(g,p.get(1),a.get(1),p.get(0)));c(EchoRound.load(e.save(),g,p).certified(g,p));c(!e.certified(g-1,p));System.out.println("SHIPPED_DOMAIN_PASS EARLY_WIN MIXED_LOSS RESTART_PERSONAL ALL_SETTLED_AID RESTART_AID RESCUED_AND_CERTIFIED NO_DUPLICATE NO_FOREIGN_ROSTER");
 }
}
