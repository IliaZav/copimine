package me.copimine.fabric.event;
import me.copimine.endevent.domain.EndRiftObjective;
import me.copimine.endevent.domain.EventPhase;

/** Pure public/internal mapping; deliberately does not renumber durable enum constants. */
public final class RouteContract {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args) {
  for(int n=-200;n<=200;n++) {
   int internal=PublicWaveRoute.command(n);
   check(internal==(n>=1&&n<=6?(n==6?7:n):-1),"command mapping "+n);
   if(internal>0)check(PublicWaveRoute.number(internal)==n&&internal!=6,"roundtrip "+n);
  }
  check(PublicWaveRoute.COUNT==6&&PublicWaveRoute.number(6)==0,"historical Ram is not wave VI");
  check(PublicWaveRoute.number(8)==6,"boss follows six completed waves");
  for(EventPhase p:EventPhase.values()){
   String wanted=switch(p){case WAVE_7->"WAVE_6";case WAVE_6,INTERMISSION_6->"ARCHIVED_RAM";default->p.name();};
   check(PublicWaveRoute.phase(p).equals(wanted),"phase mapping "+p);
  }
  check(CompactFlow.next(5)==7&&CompactFlow.next(7)==8,"unchanged compact route");
  check(EndRiftObjective.title(7).equals("Личное Эхо"),"public title");
  check(PublicWaveRoute.musicInput("wave_6").equals("wave_7")&&PublicWaveRoute.musicInput("6").equals("7"),"existing asset alias");
  check(!PublicWaveRoute.musicInput("wave_7").equals("wave_7")&&!PublicWaveRoute.musicInput("7").equals("7"),"archived public alias");
  check(PublicWaveRoute.musicLabel("end_rift/wave_7").equals("end_rift/wave_6"),"public track label");
  check(!PublicWaveRoute.routeHint(8).contains("волна"),"boss is not wave seven");
  System.out.println("R140_PUBLIC_ROUTE_CONTRACT_PASS 401 command boundaries + every EventPhase + archived slot and music labels");
 }
}
