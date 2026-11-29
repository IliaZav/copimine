"""Run the authoritative wave clock and signed metadata validation."""
from pathlib import Path
import os
import subprocess

ROOT=Path(__file__).resolve().parents[1]


def test_wave_intro_clock_and_signed_metadata_are_bounded(tmp_path):
    source='''import java.util.*;
import me.copimine.endevent.domain.WaveTwoCinematicPolicy;
import me.copimine.endevent.domain.WaveTwoHuntPolicy;
import me.copimine.protocol.EndEventBridgeBodyCodec;
public class WaveIntroProbe {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static EndEventBridgeBodyCodec.Body packet(String visual,String metadata,String status){
  return new EndEventBridgeBodyCodec.Body(EndEventBridgeBodyCodec.Type.END_PLAYER_STATE,7,1234,UUID.randomUUID(),
   visual.equals("WAVE1_CARRIER_V1")?"wave1-carrier-charge":"wave2-hunt-mark","",visual,
   status.equals("ACTIVE")?8000:0,.25f,0,0,visual.equals("WAVE1_CARRIER_V1")?"overworld|wave1|1":"overworld|wave2|1",metadata,"","",status);
 }
 static boolean accepted(String visual,String metadata,String status){
  try{var body=packet(visual,metadata,status);return EndEventBridgeBodyCodec.decode(EndEventBridgeBodyCodec.encode(body)).equals(body);}
  catch(IllegalArgumentException expected){return false;}
 }
 public static void main(String[] args){
  check(WaveTwoCinematicPolicy.INTRO_TICKS==360 && WaveTwoCinematicPolicy.INTRO_MILLIS==18000,
   "opening is exactly 18 s / 360 ticks at 20 TPS");
  check(!WaveTwoCinematicPolicy.combatReady(1000,18999),"combat cannot start before the full scene");
  check(WaveTwoCinematicPolicy.combatReady(1000,19000),"combat starts exactly at the 360 tick boundary");
  check(!WaveTwoCinematicPolicy.combatReady(0,19000),"missing clock is not ready");
  check(WaveTwoCinematicPolicy.age(1000,999)==0,"clock rollback is bounded");
  check(WaveTwoCinematicPolicy.age(1000,Long.MAX_VALUE)==18000,"late join skips the whole scene");
  check(WaveTwoCinematicPolicy.stageAt(0)==0 && WaveTwoCinematicPolicy.stageAt(1999)==0,"stage 0 calm 0-2 s");
  check(WaveTwoCinematicPolicy.stageAt(2000)==1 && WaveTwoCinematicPolicy.stageAt(4999)==1,"stage 1 rift 2-5 s");
  check(WaveTwoCinematicPolicy.stageAt(5000)==2 && WaveTwoCinematicPolicy.stageAt(9999)==2,"stage 2 council 5-10 s");
  check(WaveTwoCinematicPolicy.stageAt(10000)==3 && WaveTwoCinematicPolicy.stageAt(12999)==3,"stage 3 gaze 10-13 s");
  check(WaveTwoCinematicPolicy.stageAt(13000)==4 && WaveTwoCinematicPolicy.stageAt(15999)==4,"stage 4 scream 13-16 s");
  check(WaveTwoCinematicPolicy.stageAt(16000)==5 && WaveTwoCinematicPolicy.stageAt(17999)==5,"stage 5 hunt prep 16-18 s");
  check(WaveTwoCinematicPolicy.stageAt(18000)==6,"admission only after 360 ticks");
  check(WaveTwoCinematicPolicy.restoreStart(null,50000,1)==32000,"legacy live group never replays the scene");
  check(WaveTwoCinematicPolicy.restoreStart("1000",180000,0)==1000,"restart retains opening clock");
  check(WaveTwoCinematicPolicy.restoreCombatStart(null,1000,0,19000)==0,"combat epoch waits for the first group");
  check(WaveTwoCinematicPolicy.restoreCombatStart(null,1000,1,19000)==19000,"live group resumes at the deadline");
  check(WaveTwoCinematicPolicy.restoreCombatStart("7000",1000,1,19000)==7000,"persisted combat epoch wins");
  check(WaveTwoHuntPolicy.markEpoch(19000,38999)==0,"intro never consumes the first 400 tick mark interval");
  check(WaveTwoHuntPolicy.markEpoch(19000,39000)==1,"the first mark interval starts at the first group");
  for(String value:new String[]{"intro-age=0","intro-age=2000","intro-age=18000"})check(accepted("WAVE2_HUNT_MARK_V1",value,"ACTIVE"),"valid signed age "+value);
  for(String value:new String[]{"intro-age=-1","intro-age=18001","intro-age=NaN","intro-age=9999999999999","unknown=1"})check(!accepted("WAVE2_HUNT_MARK_V1",value,"ACTIVE"),"reject malformed age "+value);
  check(!accepted("WAVE1_CARRIER_V1","intro-age=1","ACTIVE"),"age cannot leak into other waves");
  check(!accepted("WAVE2_HUNT_MARK_V1","intro-age=1","CLEAR"),"clear is not an opening command");
  check(accepted("WAVE2_HUNT_MARK_V1","","CLEAR"),"ordinary clear remains valid");
 }
}'''
    path=tmp_path/'WaveIntroProbe.java';path.write_text(source,encoding='utf-8')
    roots=[ROOT/'copimine-end-event/src',ROOT/'tools/minecraft-26.3/protocol/src/main/java']
    built=subprocess.run(['javac','-encoding','UTF-8','-sourcepath',os.pathsep.join(map(str,roots)),'-d',str(tmp_path),str(path)],capture_output=True,text=True)
    assert built.returncode==0,built.stderr
    ran=subprocess.run(['java','-cp',str(tmp_path),'WaveIntroProbe'],capture_output=True,text=True)
    assert ran.returncode==0,ran.stderr
