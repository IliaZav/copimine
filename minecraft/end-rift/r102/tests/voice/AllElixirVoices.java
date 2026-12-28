package me.copimine.client;
import java.util.*;import java.util.function.Consumer;import de.maxhenkel.voicechat.api.events.*;import me.copimine.fabric.Protocol;import me.copimine.fabric.narcotics.ElixirQuality;
/** Synthetic speech packets passed through the real receive event callback; no microphone, no remote server. */
public final class AllElixirVoices {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args) throws Exception{
  UUID a=new UUID(5,11),b=new UUID(4,22);var listenA=EuphoriaDirectionTrial.receive(a);var listenB=EuphoriaDirectionTrial.receive(b);
  short[] sample=new short[2305];for(int j=0;j<sample.length;j++)sample[j]=(short)((8500*Math.sin(j*.043)+3400*Math.sin(j*.102)+1100*Math.cos(j*.19))*(.79+.2*Math.cos(j*.002)));
  int channels=0;for(var mode:"FETA KOLA GIRION SBP SOS DRUN CHUPS BORSHEVIK ASHVEIL SOULFIRE VOIDTEAR".split(" ")){
   short[][][] all=new short[3][12][];for(int g=0;g<3;g++){TripVisuals.clear();TripVisuals.accept(new Protocol.TripVisual(100,a,mode,500));
    TripVisuals.grade(new ElixirQuality.Frame(100,a,mode,new int[]{20,50,95}[g]));
    for(int k=0;k<12;k++){short[] ra=EuphoriaDirectionTrial.hear(listenA,b,sample),rb=EuphoriaDirectionTrial.hear(listenB,a,sample);boolean ego=mode.equals("SBP");
      check(ego?rb==sample:ra==sample,mode+" changed wrong listener");
      all[g][k]=(ego?ra:rb).clone();}
    boolean coloured=false;for(var packet:all[g])if(!Arrays.equals(packet,sample))coloured=true;
    check(coloured,mode+" silent transform");TripVisuals.accept(new Protocol.TripVisual(100,a,"NONE",0));
    check(EuphoriaDirectionTrial.hear(listenA,b,sample)==sample&&EuphoriaDirectionTrial.hear(listenB,a,sample)==sample,mode+" clear");
    TripVisuals.accept(new Protocol.TripVisual(100,a,mode,500));TripVisuals.grade(new ElixirQuality.Frame(100,a,mode,new int[]{20,50,95}[g]));
    check(Arrays.equals(all[g][0],mode.equals("SBP")?EuphoriaDirectionTrial.hear(listenA,b,sample):EuphoriaDirectionTrial.hear(listenB,a,sample)),mode+" residual transformer");
    TripVisuals.clear();check(EuphoriaDirectionTrial.hear(listenA,b,sample)==sample&&EuphoriaDirectionTrial.hear(listenB,a,sample)==sample,mode+" reconnect");channels++;}
   check(!Arrays.deepEquals(all[0],all[1])&&!Arrays.deepEquals(all[1],all[2]),mode+" grade ignored");System.out.println("VOICE109 "+mode+" grades=3 direction="+(mode.equals("SBP")?"listener":"speaker")+" cleanup/echo-memory=clean");}
  System.out.println("VOICE109_DONE profiles=11 grades="+channels+" source=synthetic event=ClientReceiveSoundEvent.EntitySound");}}
