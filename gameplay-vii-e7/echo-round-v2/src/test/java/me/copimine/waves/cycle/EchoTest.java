package me.copimine.waves.cycle;
import java.util.*;import java.io.*;
public final class EchoTest {
 static int n;static void ok(boolean v){n++;if(!v)throw new AssertionError("case "+n);}
 static UUID id(int i){return new UUID(0,i);}static void throwsIo(byte[] bytes,long gen,List<UUID> r){try{EchoRound.load(bytes,gen,r);throw new AssertionError("accepted corrupt");}catch(IOException expected){n++;}}
 public static void main(String[] args)throws Exception{
  // Historical E6 save at tick 63: 77 ticks left out of 140. E7 preserves elapsed
  // time, adds 60 only to an unfinished intro, and cannot grant an early duel.
  var old=new ByteArrayOutputStream();try(var d=new DataOutputStream(old)){
   d.writeInt(0x45524432);d.writeByte(1);d.writeLong(43);d.writeByte(0);d.writeByte(1);
   d.writeLong(0);d.writeLong(1);d.writeByte(1);d.writeLong(0);d.writeLong(44);
   d.writeByte(0);d.writeShort(77);d.writeByte(0);
  }
  var migrated=EchoRound.load(old.toByteArray(),43,List.of(id(1)));
  ok(migrated.view(id(1)).introLeft()==137);
  ok(EchoRound.load(migrated.save(),43,List.of(id(1))).view(id(1)).introLeft()==137);
  for(int tick=0;tick<137;tick++){ok(migrated.presentTick(43,id(1),id(44)));if(tick<136)ok(!migrated.mayFight(43,id(1),id(44),id(1)));}
  ok(migrated.mayFight(43,id(1),id(44),id(1)));
  var ten=new ArrayList<UUID>();for(int i=0;i<10;i++)ten.add(id(i+1));
  var r=new EchoRound(9,ten);int k=100;for(UUID owner:ten)ok(r.bind(9,owner,id(++k)));
  ok(!r.bind(9,id(2),id(101)));ok(!r.acceptedKill(9,id(1),id(101),id(1)));
  for(int t=0;t<EchoRound.INTRO;t++)for(int i=1;i<=10;i++){ok(r.presentTick(9,id(i),id(100+i)));if(t<EchoRound.INTRO-1)ok(!r.mayFight(9,id(i),id(100+i),id(i)));}
  ok(!r.mayFight(9,id(5),id(105),id(6)));ok(!r.mayFight(8,id(1),id(101),id(1)));ok(!r.acceptedKill(9,id(1),id(109),id(1)));
  for(int i=1;i<9;i++)ok(r.acceptedKill(9,id(i),id(100+i),id(i)));
  ok(r.participantDefeated(9,id(9)));ok(!r.mayFight(9,id(9),id(109),id(1)));ok(r.phase()==EchoRound.Phase.PERSONAL);
  r=EchoRound.load(r.save(),9,ten);ok(r.phase()==EchoRound.Phase.PERSONAL);
  ok(r.participantDefeated(9,id(10)));ok(r.phase()==EchoRound.Phase.AID);ok(!r.certified(9,ten));ok(!r.mayFight(9,id(10),id(110),id(65)));
  ok(r.acceptedKill(9,id(10),id(110),id(4)));ok(!r.acceptedKill(9,id(10),id(110),id(4)));
  ok(r.acceptedKill(9,id(9),id(109),id(2)));ok(r.phase()==EchoRound.Phase.WON);ok(r.certified(9,ten));ok(!r.certified(10,ten));
  var bytes=r.save();ok(Arrays.equals(bytes,EchoRound.load(bytes,9,ten).save()));throwsIo(bytes,11,ten);
  for(int i=0;i<bytes.length;i++)throwsIo(Arrays.copyOf(bytes,i),9,ten);
  throwsIo(Arrays.copyOf(bytes,bytes.length+1),9,ten);
  var single=List.of(id(1));var fail=new EchoRound(2,single);ok(fail.bind(2,id(1),id(45)));for(int i=0;i<EchoRound.INTRO;i++)fail.presentTick(2,id(1),id(45));ok(fail.participantDefeated(2,id(1)));ok(fail.phase()==EchoRound.Phase.LOST&&!fail.certified(2,single));
  var rng=new SplittableRandom(7);for(int trial=0;trial<100;trial++){
   int c=rng.nextInt(1,65);var people=new ArrayList<UUID>();for(int i=0;i<c;i++)people.add(id(i+1));var q=new EchoRound(7,people);
   for(int i=0;i<c;i++){var o=id(i+1);var a=id(i+1001);q.bind(7,o,a);for(int t=0;t<EchoRound.INTRO;t++)q.presentTick(7,o,a);}
   for(int i=0;i<c;i++){if(rng.nextBoolean())q.participantDefeated(7,id(i+1));else q.acceptedKill(7,id(i+1),id(i+1001),id(i+1));}
   if(q.phase()==EchoRound.Phase.AID){for(int i=0;i<c;i++)if(q.view(id(i+1)).state()==EchoRound.State.LOST)ok(q.acceptedKill(7,id(i+1),id(i+1001),id(1)));}
   ok(q.certified(7,people)==(q.phase()==EchoRound.Phase.WON));ok(EchoRound.load(q.save(),7,people).phase()==q.phase());
  }
  var bow=new EchoFootwork.Kit(true,true,false,true);for(long seed=0;seed<8;seed++){
   var brain=new EchoFootwork(seed);int lag=brain.delay(),draw=0,release=0;
   for(int t=0;t<40;t++){var d=brain.tick(new EchoFootwork.Seen(t,8,0,true,false,false,false,0),bow);if(t<lag)ok(d.observed()==-1);else ok(d.observed()==t-lag);if(d.move()==EchoFootwork.Move.DRAW){draw++;ok(t==lag);}if(d.move()==EchoFootwork.Move.RELEASE){release++;ok(t==lag+17);}}
   ok(draw==1&&release==1);brain.reset();int launches=0;
   for(int t=0;t<25;t++){var d=brain.tick(new EchoFootwork.Seen(t,8,0,t<10,false,false,false,0),bow);if(d.move()==EchoFootwork.Move.RELEASE)launches++;}ok(launches==0);
  }
  // Every legal delay, single-tick feint vs sustained target, memory/adaptation and true LOS veto.
  for(int seed=0;seed<8;seed++){
   var brain=new EchoFootwork(seed);var kit=new EchoFootwork.Kit(false,true,true,false);
   ok(brain.delay()==(seed<4?2:seed<6?3:seed==6?4:5));int swings=0;
   for(int t=0;t<100;t++){
    double range=t==50||t>=78?2.2:8;var d=brain.tick(new EchoFootwork.Seen(t,range,0,true,t<40,t<40,false,t<40?.3f:-.3f),kit);
    if(t==39){ok(brain.style().rush()>.8f);ok(brain.style().guard()>.8f);ok(brain.style().side()>.65f);}
    if(d.move()==EchoFootwork.Move.SWING){ok(t>=78+brain.delay());swings++;}
    if(t>=55&&t<=77)ok(d.move()!=EchoFootwork.Move.SWING&&d.move()!=EchoFootwork.Move.BREAK_GUARD);
   }
   ok(swings>0);ok(brain.style().guard()<.1f&&brain.style().side()<-.75f);
  }
  ok(EchoTempo.maxHp(20)==30&&EchoTempo.maxHp(28)==38);
  ok(EchoTempo.recovery(1.6)==13&&EchoTempo.recovery(1)==20);
  int criticalCombinations=0;for(int mask=0;mask<128;mask++){
   boolean ground=(mask&1)!=0,climb=(mask&2)!=0,wet=(mask&4)!=0,restricted=(mask&8)!=0,riding=(mask&16)!=0,sprint=(mask&32)!=0,ascending=(mask&64)!=0;
   boolean yes=EchoTempo.critical(ground,.075,ascending?.152:-.152,climb,wet,restricted,riding,sprint);
   ok(yes==(mask==0));if(yes)criticalCombinations++;
  }
  ok(criticalCombinations==1&&!EchoTempo.critical(false,0,-.15,false,false,false,false,false));
  System.out.println("PASS "+n+" Echo receipt/intro/target/AI checks");
 }
}
