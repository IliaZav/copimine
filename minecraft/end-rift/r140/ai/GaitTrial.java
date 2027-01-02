package me.copimine.client;
import java.util.*;
/** Executes compiled renderer pose routing without launching the Minecraft client or opening an audio device. */
public final class GaitTrial {
 static int checked;
 static void asserted(boolean yes,String message){checked++;if(!yes)throw new AssertionError(message);}
 public static void main(String[] args){
  boolean edited=Boolean.parseBoolean(args[0]);var state=new NativeRenderers.FormState();state.phase=3;
  int originalDeviations=0,animated=0;Object prev=null;
  for(int t=0;t<80;t++)for(float v:new float[]{0f,.08f,.18f,.31f}){
   var normal=PhaseOneMotion.sample(0,0,0,t+.25f,v);
   var p=PhaseFourMotion.sampleScoped(0,0,0,t+.25f,v,state);
   if(!p.deltas().equals(normal.deltas()))originalDeviations++;
   if(edited)asserted(p.deltas().equals(normal.deltas()),"gait phase I/IV mismatch @ "+t+" "+v);
   if(v>.30f){if(prev!=null&&!prev.equals(p.deltas()))animated++;prev=p.deltas();}
  }
  for(int id:new int[]{5,8,11,14,35})for(int t=1;t<45;t+=3){
   var legacy=PhaseFourMotion.sample(id,t,80,t*.25f,.2f);
   var p=PhaseFourMotion.sampleScoped(id,t,80,t*.25f,.2f,state);
   asserted(p.deltas().equals(legacy.deltas()),"changed committed cast "+id+" tick "+t);
  }
  asserted(edited?originalDeviations==0:originalDeviations>0,"baseline is not distinct");asserted(animated>0,"static gait");System.out.println("GAIT_PASS edited="+edited+" ordinarySamples=320 differing="+originalDeviations+" movingFrames="+animated+" checks="+checked);
 }
}
