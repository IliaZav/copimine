package me.copimine.review;
import java.nio.file.*;import java.util.*;
import net.fabricmc.api.ClientModInitializer;import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.*;import net.minecraft.client.gui.screens.Screen;
public final class StudioGraphClient implements ClientModInitializer {
 int stage,wait,age,auth,motion;boolean sent,done;long lastCapture;
 public void onInitializeClient(){ClientTickEvents.END_CLIENT_TICK.register(this::tick);}
 static boolean click(Minecraft m,String name){if(m.gui.screen()==null)return false;for(var child:m.gui.screen().children())if(child instanceof Button b&&b.active&&b.getMessage().getString().equals(name)){b.onPress(null);return true;}return false;}
 static boolean field(Minecraft m,String text){if(m.gui.screen()==null)return false;for(var child:m.gui.screen().children())if(child instanceof EditBox e){e.setValue(text);return true;}return false;}
 static String screen(Minecraft m){return m.gui.screen()==null?"":m.gui.screen().getClass().getName();}
 void shot(Minecraft m,String filename){Screenshot.grab(m.gameDirectory,filename+".png",m.gameRenderer.mainRenderTarget(),1,c->System.out.println("D10_NATIVE_FRAME "+filename));}
 void advance(){stage++;wait=0;}
 void tick(Minecraft m){if(done||m.player==null||m.level==null||m.getConnection()==null)return; m.gui.toastManager().clear();
  if(++age>1400){System.out.println("D10_GRAPH_TIMEOUT stage="+stage+" screen="+screen(m));done=true;m.stop();return;}
  if(!sent){sent=true;String n=UUID.randomUUID().toString().replace("-","").substring(0,24);m.getConnection().sendCommand("register "+n+" "+n);}
  if((stage>0||screen(m).endsWith("BuilderScreen"))&&System.nanoTime()-lastCapture>160_000_000L){lastCapture=System.nanoTime();String filename=String.format(Locale.ROOT,"motion-%05d.png",motion++);Screenshot.grab(m.gameDirectory,filename,m.gameRenderer.mainRenderTarget(),1,c->{});System.out.println("D10_MOTION "+filename+" "+lastCapture);}
  if(++wait<24)return;
  switch(stage){
   case 0->{if(screen(m).endsWith("BuilderScreen")){shot(m,"01-existing-editor");if(click(m,"Маршруты и мобы"))advance();}}
   case 1->{if(screen(m).endsWith("StudioScreen")){field(m,"ROOM.hall");advance();}}
   case 2->{if(click(m,"ROOM.hall")){advance();}}
   case 3->{shot(m,"02-zone-search");if(click(m,"Комнаты"))advance();}
   case 4->{if(click(m,"gallery"))advance();}
   case 5->{shot(m,"03-room-route");if(click(m,"Мобы"))advance();}
   case 6->{if(click(m,"Хранитель Энда"))advance();}
   case 7->{shot(m,"04-native-mob-model");if(click(m,"Сундук")){m.getConnection().sendCommand("dunencounter chest-preview 0 63 5");advance();}}
   case 8->{shot(m,"05-native-chest");m.getConnection().sendCommand("dunencounter chest-preview 1 63 5");advance();}
   case 9->{shot(m,"06-unopened-loot");if(click(m,"Мобы"))advance();}
   case 10->{if(click(m,"Силуэты на спавне"))advance();}
   case 11->{if(m.gui.screen()==null){shot(m,"07-world-silhouettes");System.out.println("D10_GRAPH_CLIENT_PASS actualServerPackets=true nativeScreens=7 recordedNativeFrames="+motion);done=true;m.stop();}}
  }
 }
}
