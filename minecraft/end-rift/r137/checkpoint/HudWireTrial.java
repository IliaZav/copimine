import me.copimine.fabric.Protocol;
import me.copimine.fabric.event.CheckpointWire;
import me.copimine.client.CheckpointHud;

public class HudWireTrial {
    public static void main(String[] args)throws Exception{
        Class.forName("me.copimine.client.EventHud",false,HudWireTrial.class.getClassLoader());
        int count=0;
        for(int ticks=0;ticks<=300;ticks++)for(boolean active:new boolean[]{false,true}){
            int flags=CheckpointWire.encode(8,ticks,active);
            Protocol.State frame=new Protocol.State(1,"WAVE_1",1,"","",0,3,0,"","",flags,10);
            if(CheckpointHud.visible(null,frame)!=(active||ticks>0)||CheckpointHud.ticks(null,frame)!=ticks)throw new AssertionError("HUD "+ticks+"/"+active);
            count++;
        }
        System.out.println("CHECKPOINT_HUD_PASS states="+count+" actual client helper and EventHud verifier");
    }
}
