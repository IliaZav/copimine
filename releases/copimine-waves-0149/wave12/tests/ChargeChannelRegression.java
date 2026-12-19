import java.util.UUID;
import me.copimine.fabric.event.ChargeChannel;

public final class ChargeChannelRegression {
    private static void must(boolean v,String m){if(!v)throw new AssertionError(m);}
    private static void hold(ChargeChannel q,UUID who,String origin,int n){
        for(int i=0;i<n;i++)must(q.advance(who,origin)==ChargeChannel.Progress.HOLDING,"hold:"+i);
    }
    public static void main(String[] args) {
        ChargeChannel q=new ChargeChannel();
        UUID owner=new UUID(0,1), other=new UUID(0,2);
        q.start(owner,"carrier-1");hold(q,owner,"carrier-1",149);
        q.start(owner,"carrier-1");hold(q,owner,"carrier-1",150);
        must(q.advance(owner,"carrier-1")==ChargeChannel.Progress.COMPLETE,"duplicate START discarded accepted centering time");
        must(q.advance(owner,"carrier-1")==ChargeChannel.Progress.CANCELLED,"terminal must be single-use");
        q.start(owner,"carrier-2");hold(q,owner,"carrier-2",200);
        q.start(other,"carrier-3");hold(q,other,"carrier-3",100);
        must(q.remove(owner),"real release removes only own hold");
        q.start(owner,"carrier-2");hold(q,owner,"carrier-2",299);
        q.start(owner,"different");hold(q,owner,"different",299);
        must(q.advance(owner,"carrier-2")==ChargeChannel.Progress.CANCELLED,"different charge must not borrow a hold");
        hold(q,other,"carrier-3",199);
        must(q.advance(other,"carrier-3")==ChargeChannel.Progress.COMPLETE,"independent charge lost its timer");
        System.out.println("WAVE1_CHARGE_DUPLICATE_NATIVE_POLICY_PASS");
    }
}
