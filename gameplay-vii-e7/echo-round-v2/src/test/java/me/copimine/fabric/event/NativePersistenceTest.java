package me.copimine.fabric.event;
import java.nio.file.*;import java.util.*;
import me.copimine.waves.cycle.EchoRound;
public final class NativePersistenceTest{
 static int n;static void ok(boolean b){if(!b)throw new AssertionError("case "+n);n++;}
 public static void main(String[] args)throws Exception{
  var roster=List.of(new UUID(2,1),new UUID(2,2));var t=RunState.fresh(18,roster);t.wave=7;t.phase="WAVE_7";t.target=4;t.progress=0;
  t.waveSeven=EchoEnvelope.fresh(18,roster);String text=t.waveSeven.encode();ok(text.startsWith("echo2:"));ok(!t.waveObjectiveComplete());ok(t.waveSeven.certified(18,roster,7,4,0));ok(!t.waveSeven.certified(19,roster,7,4,0));
  var d=Files.createTempDirectory("echo-w7-persistence-");var path=d.resolve("attempt.properties");
  try{
   t.save(path);var reopened=RunState.load(path);ok(reopened.waveSeven!=null&&reopened.waveSeven.encode().equals(text));ok(!reopened.waveObjectiveComplete());
   WaveSevenReceipt r=reopened.waveSeven;var s=EchoEnvelope.get(r);
   var wallet=s.pouches.computeIfAbsent(roster.get(0),x->new EchoPouch());
   ok(wallet.reserve(1,1));ok(!wallet.reserve(1,1));wallet.nextUse=71;wallet.restAt=22;wallet.restHearts=3;wallet.cooldowns.put("duty",145L);
   var reread=EchoEnvelope.get(WaveSevenReceipt.decode(r.encode())).pouches.get(roster.get(0));
   ok(reread.spent[1]==1&&reread.nextUse==71&&reread.restAt==22&&reread.restHearts==3&&reread.cooldowns.get("duty")==145);
   ok(!reread.reserve(1,1));reread.release(1);ok(reread.reserve(1,1));
   try(var buffer=new java.io.ByteArrayOutputStream();var w=new java.io.DataOutputStream(buffer)){
    w.writeByte(1);w.writeLong(18);w.writeByte(roster.size());for(var u:roster){w.writeLong(u.getMostSignificantBits());w.writeLong(u.getLeastSignificantBits());}
    byte[] z=s.round.save();w.writeShort(z.length);w.write(z);for(var u:roster){w.writeInt(0);w.writeInt(0);w.writeFloat(0);w.writeLong(0);w.writeShort(0);}
    var oldEnvelope=EchoEnvelope.get(WaveSevenReceipt.decode("echo2:"+Base64.getEncoder().encodeToString(buffer.toByteArray())));
    ok(oldEnvelope.round.owners().equals(s.round.owners())&&oldEnvelope.pouches.isEmpty());
   }
   int seat=4;for(UUID owner:roster){var actor=new UUID(3,++seat);ok(s.round.bind(18,owner,actor));
    for(int tick=0;tick<EchoRound.INTRO;tick++)s.round.presentTick(18,owner,actor);
    // This witness tests host receipt serialization only. Real item bytes and entity hits belong to the separate in-game witness.
    s.kits.put(owner,new byte[]{1,0,0});s.nativeProfiles.put(owner,"opaque-fixture-profile");}
   ok(s.round.acceptedKill(18,roster.get(0),new UUID(3,5),roster.get(0)));ok(s.round.participantDefeated(18,roster.get(1)));ok(!reopened.waveObjectiveComplete());
   reopened.save(path);var group=RunState.load(path);ok(EchoEnvelope.get(group.waveSeven).round.phase()==EchoRound.Phase.AID);
   var proof=EchoEnvelope.get(group.waveSeven).round;ok(proof.acceptedKill(18,roster.get(1),new UUID(3,6),roster.get(0)));
   // The existing RunState gate still refuses a terminal token before explicit genuine completion.
   ok(!group.waveObjectiveComplete());group.progress=4;group.waveSeven.stage=4;ok(group.waveObjectiveComplete());
   group.save(path);var finalState=RunState.load(path);ok(finalState.waveObjectiveComplete());ok(finalState.waveSeven.certified(18,roster,8,0,0));ok(!finalState.waveSeven.certified(19,roster,8,0,0));
   finalState.waveSeven=null;ok(!finalState.waveObjectiveComplete());
   String old=WaveSevenReceipt.begin(18,roster,0).encode();ok(old.startsWith("v1:"));ok(WaveSevenReceipt.decode(old).encode().equals(old));
   for(String bad:List.of("echo2:","echo2:a","echo2:"+Base64.getEncoder().encodeToString(new byte[]{1,0,127}),text+"AA")){try{WaveSevenReceipt.decode(bad);throw new AssertionError();}catch(IllegalArgumentException ex){n++;}}
   System.out.println("PASS "+n+" native R1 fresh/legacy/restart/End-gate assertions; no world or boss completion claimed");
  }finally{Files.deleteIfExists(path);Files.deleteIfExists(d);}
 }
}
