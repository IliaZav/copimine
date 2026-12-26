package me.copimine.fabric.event;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
public class WaveCold implements DedicatedServerModInitializer {
 public void onInitializeServer(){
  if(Boolean.getBoolean("copimine.qa.wave6.cut")||Boolean.getBoolean("copimine.qa.wave6.resume")){
   var q=new WaveSixNativeTrial();
   q.onInitializeServer();
   ServerTickEvents.END_SERVER_TICK.register(s->{q.tick(s);if(q.flowSucceeded)s.halt(false);});
  }else{
   var q=new WaveSevenNativeTrial();
   q.onInitializeServer();
   ServerTickEvents.END_SERVER_TICK.register(s->{q.tick(s);if(q.flowSucceeded)s.halt(false);});
  }
 }
}
