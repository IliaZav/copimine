package me.copimine.client;
import java.util.List;import net.minecraft.client.Minecraft;import net.minecraft.resources.Identifier;import me.copimine.fabric.SealSceneTimeline;
/** Dedicated victory-only presentation uniform. Never toggles wave II effects, status, controls or world state. */
public final class VictorySpace {
 public static final Identifier POST=Identifier.fromNamespaceAndPath("copimine","victory_space");static float value,phase;
 public static float strength(double t){double in=SealSceneTimeline.ease((t-246)/30),burst=1-SealSceneTimeline.ease((t-288)/34);return (float)(in*burst*.88);}
 public static void request(List<Identifier> list,float partial,boolean renderLevel){list.remove(POST);value=phase=0;var m=Minecraft.getInstance();var f=SceneFraming.win;if(!renderLevel||m==null||m.level==null||m.player==null||f==null||m.level!=SceneFraming.winWorld||!m.player.isAlive()||m.player.isSpectator()||System.nanoTime()>SceneFraming.winExpires||!SceneFraming.tookVictoryView())return;double t=f.age()+Math.clamp(m.level.getGameTime()-SceneFraming.winTick+partial,0,45);value=strength(t);phase=(float)((t-246)/80.);if(value>.0005){list.remove(WaveTwoVisionState.POST);list.add(POST);}}
 public static float amount(float wave){return value>.0005?value:wave;}public static float phase(float wave){return value>.0005?phase:wave;}
}
