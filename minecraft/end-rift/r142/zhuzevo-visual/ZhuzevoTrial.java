package me.copimine.client;
import java.util.*;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.narcotics.ElixirQuality;

/** Actual patched lease lifecycle; deterministic simulated refresh timestamps, no client window. */
public final class ZhuzevoTrial {
 static int checks=0;static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static final UUID PLAYER=new UUID(76,51),OTHER=new UUID(581,27);
 @SuppressWarnings("unchecked") static Map<Integer,TripVisuals.Visual> visuals()throws Exception{var f=TripVisuals.class.getDeclaredField("VISUALS");f.setAccessible(true);return (Map<Integer,TripVisuals.Visual>)f.get(null);}
 static int hash(int x){x^=x>>>16;x*=0x7feb352d;x^=x>>>15;x*=0x846ca68b;x^=x>>>16;return x;}
 static int index(float seed){return Integer.remainderUnsigned(hash((int)seed^0x3e92a1ab),20);}
 public static void main(String[] args)throws Exception{
  var state=new HashMap<Integer,TripVisuals.Visual>();long now=1000000;var packet=new Protocol.TripVisual(11,PLAYER,"ZHUZEVO",800);
  var first=ZhuzevoLease.next(packet,now,state);state.put(11,new TripVisuals.Visual(first.uuid(),first.mode(),first.start(),first.until(),90));float seed=ZhuzevoLease.seed(first,PLAYER,now+1);
  ok(seed>=1&&seed<=(1<<23)&&seed==(int)seed,"uniform seed invalid");int main=index(seed);
  for(int tick=10;tick<800;tick+=10){long at=now+tick*50L;var v=ZhuzevoLease.next(new Protocol.TripVisual(11,PLAYER,"ZHUZEVO",800-tick),at,state);
   ok(v.start()==now&&v.until()==now+40000&&v.grade()==90,"ordinary refresh reset dose");ok(ZhuzevoLease.seed(v,PLAYER,at)==seed&&index(seed)==main,"main changed mid-dose");ok(ZhuzevoLease.seed(v,OTHER,at)==0,"other viewer seed");state.put(11,v);}
  ok(ZhuzevoLease.seed(state.get(11),PLAYER,now+40000)==0,"expired seed not neutral");
  var newDose=ZhuzevoLease.next(packet,now+40010,state);ok(newDose.start()==now+40010&&ZhuzevoLease.seed(newDose,PLAYER,now+40011)!=seed,"new dose reused random seed");
  var reused=ZhuzevoLease.next(new Protocol.TripVisual(11,OTHER,"ZHUZEVO",800),now+2000,state);ok(reused.start()==now+2000&&reused.uuid().equals(OTHER),"reused entity id inherited old dose");
  var vanillaMode=new Protocol.TripVisual(11,PLAYER,"SBP",100);var other=ZhuzevoLease.next(vanillaMode,now+2000,state);ok(other.start()==now+2000&&other.grade()==50&&ZhuzevoLease.seed(other,PLAYER,now+2001)==0,"other visual semantics changed");
  Set<Integer> all=new HashSet<>();Set<Float> seeds=new HashSet<>();for(int i=1;i<=2000;i++){var v=new TripVisuals.Visual(PLAYER,"ZHUZEVO",now+i*40001L,now+i*40001L+40000,80);float s=ZhuzevoLease.seed(v,PLAYER,v.start()+1);all.add(index(s));seeds.add(s);}ok(all.size()==20&&seeds.size()>=1990,"main distribution too narrow");
  // Execute actual patched TripVisuals accepts and shared intensity path. Full duration refresh retains initial start and quality.
  TripVisuals.clear();TripVisuals.accept(packet);TripVisuals.grade(new ElixirQuality.Frame(11,PLAYER,"ZHUZEVO",90));var current=visuals().get(11);long t=System.currentTimeMillis();visuals().put(11,new TripVisuals.Visual(PLAYER,"ZHUZEVO",t-3000,t+35000,90));float before=TripVisuals.intensity(11);long began=visuals().get(11).start();float actualSeed=ZhuzevoLease.seed(visuals().get(11),PLAYER,t);
  for(int i=0;i<60;i++){TripVisuals.accept(new Protocol.TripVisual(11,PLAYER,"ZHUZEVO",700-i));var v=visuals().get(11);ok(v.start()==began&&v.grade()==90&&ZhuzevoLease.seed(v,PLAYER,System.currentTimeMillis())==actualSeed,"actual accept lost stable lease");ok(Math.abs(TripVisuals.intensity(11)-before)<.002&&TripVisuals.visualTime(11)>=3,"actual smooth envelope reset");}
  ok(TripVisuals.localEffect(11,PLAYER).getPath().equals("trip_zhuzevo"),"binding missing");ok(TripVisuals.localEffect(11,OTHER)==null,"wrong viewer");
  TripVisuals.accept(new Protocol.TripVisual(11,OTHER,"NONE",0));ok(TripVisuals.localEffect(11,PLAYER)!=null,"wrong actor clear");TripVisuals.accept(new Protocol.TripVisual(11,PLAYER,"NONE",0));ok(visuals().isEmpty()&&TripVisuals.intensity(11)==0,"explicit end not cleared");
  TripVisuals.accept(packet);ok(ZhuzevoLease.seed(visuals().get(11),PLAYER,System.currentTimeMillis())!=actualSeed,"new accept inherited previous dose");
  var old=visuals().get(11);visuals().put(11,new TripVisuals.Visual(old.uuid(),old.mode(),t-40000,t-1,90));ok(TripVisuals.localEffect(11,PLAYER)==null&&visuals().isEmpty(),"expired lease not cleared");
  TripVisuals.accept(packet);TripVisuals.clear();ok(visuals().isEmpty(),"disconnect leaked dose");
  System.out.printf(Locale.ROOT,"ZHUZEVO_LEASE_PASS checks=%d simulatedRefreshes=79 actualRefreshes=60 distinctSeeds=%d mainProfiles=%d stableMain=true zeroExpired=true otherModesPreserved=true%n",checks,seeds.size(),all.size());
 }
}
