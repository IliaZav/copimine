import java.util.UUID;
import me.copimine.fabric.event.ChargeChannel;
import me.copimine.fabric.event.CheckpointWire;

public class CheckpointTrial {
    static int checks=0;
    static final UUID A=UUID.randomUUID(),B=UUID.randomUUID(), CORE=UUID.randomUUID(), CORE2=UUID.randomUUID();
    static final String SHARD=UUID.randomUUID().toString(), SHARD2=UUID.randomUUID().toString();
    static void req(boolean value,String name){if(!value)throw new AssertionError(name);checks++;}
    static void advance(ChargeChannel c,UUID u,String o,UUID core,long gen,int n){
        for(int i=0;i<n;i++)req(c.advance(u,o,core,gen)==ChargeChannel.Progress.HOLDING,"hold "+i);
    }
    static void start(ChargeChannel c,UUID u,String o,UUID core,long gen,int expected){
        c.start(u,o,core,gen);req(c.chargeTicks(u)==expected&&c.active(u)&&c.players().contains(u),"start/resume "+expected);
    }
    static void paused(ChargeChannel c,UUID u,int expected){
        req(c.pause(u),"pause active");
        req(c.chargeTicks(u)==expected&&!c.active(u)&&!c.players().contains(u),"checkpoint "+expected);
        req(!c.pause(u)&&c.chargeTicks(u)==expected,"repeated release idempotent");
    }
    public static void main(String[] args){
        for(int ticks:new int[]{0,1,74,75,76,149,150,151,224,225,226,299}){
            var c=new ChargeChannel();
            start(c,A,SHARD,CORE,9,0);advance(c,A,SHARD,CORE,9,ticks);
            paused(c,A,ticks/75*75);
            start(c,A,SHARD,CORE,9,ticks/75*75);
        }
        var c=new ChargeChannel();
        start(c,A,SHARD,CORE,9,0);advance(c,A,SHARD,CORE,9,90);paused(c,A,75);
        start(c,A,SHARD,CORE,9,75);advance(c,A,SHARD,CORE,9,85);paused(c,A,150);
        start(c,A,SHARD,CORE,9,150);advance(c,A,SHARD,CORE,9,85);paused(c,A,225);
        start(c,A,SHARD,CORE,9,225);advance(c,A,SHARD,CORE,9,74);
        req(c.advance(A,SHARD,CORE,9)==ChargeChannel.Progress.COMPLETE,"exactly 300 active ticks");
        req(c.advance(A,SHARD,CORE,9)==ChargeChannel.Progress.CANCELLED&&c.chargeTicks(A)==0,"no duplicate completion");
        for(int change=0;change<5;change++){
            c.clear();start(c,A,SHARD,CORE,9,0);advance(c,A,SHARD,CORE,9,82);paused(c,A,75);
            switch(change){
                case 0 -> start(c,A,SHARD2,CORE,9,0);
                case 1 -> start(c,A,SHARD,CORE2,9,0);
                case 2 -> start(c,A,SHARD,CORE,10,0);
                case 3 -> {start(c,B,SHARD,CORE,9,0);start(c,A,SHARD,CORE,9,0);}
                case 4 -> {c.prune(CORE,9,(u,o)->false);start(c,A,SHARD,CORE,9,0);}
            }
        }
        c.clear();start(c,A,SHARD,CORE,9,0);advance(c,A,SHARD,CORE,9,76);paused(c,A,75);c.remove(A);start(c,A,SHARD,CORE,9,0);
        advance(c,A,SHARD,CORE,9,76);paused(c,A,75);c.clear();start(c,A,SHARD,CORE,9,0);
        for(int flags=8;flags<16;flags++)for(int ticks=0;ticks<=300;ticks++)for(boolean active:new boolean[]{false,true}){
            int encoded=CheckpointWire.encode(flags,ticks,active);
            req((encoded&15)==flags&&CheckpointWire.ticks(encoded)==ticks&&CheckpointWire.active(encoded)==active&&CheckpointWire.present(encoded),"wire");
            req(CheckpointWire.visible(encoded)==(active||ticks>0),"visibility");
        }
        req(CheckpointWire.encode(0,225,true)==0&&!CheckpointWire.present(8),"old wire untouched");
        System.out.println("CHECKPOINT_UNIT_PASS checks="+checks+" boundaries=4x75");
    }
}
