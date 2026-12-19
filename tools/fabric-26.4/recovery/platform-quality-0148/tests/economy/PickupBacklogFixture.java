package me.copimine.fabric.test;
import java.nio.file.Files;
import java.util.UUID;
import me.copimine.fabric.PlayerMenu.*;
import me.copimine.fabric.ServiceCatalogRules.Pickup;
import me.copimine.fabric.artifacts.Artifacts;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class PickupBacklogFixture implements DedicatedServerModInitializer {
    final ServiceServerFixture h=new ServiceServerFixture();
    int phase,ticks;
    String delivery;
    ItemStack[] inventory;
    boolean candidate=Boolean.getBoolean("copimine.test.pickupCandidate");
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.pickupBacklog"))throw new IllegalStateException("loopback test only");
        ServerTickEvents.END_SERVER_TICK.register(this::test);
    }
    void test(MinecraftServer server){
        try {
            if(phase==99 || h.step==99)return;
            if(h.step<4){ h.tick(server);return; } // Four canonically mined notes, physical bank deposits, actual transfer.
            h.capture();
            h.check(++ticks<1000,"waiting for authorized shop actions "+phase);
            var paid=Artifacts.ITEMS.get("zhilorez_pickaxe");
            switch(phase){
              case 0->{
                var f=h.signals.resolve("checkout-ok");if(!Files.exists(f))return;
                delivery=Files.readString(f).strip();
                h.click(h.a,ServiceServerFixture.SHOP);
                h.click(h.b,ServiceServerFixture.SHOP);
                next();
              }
              case 1->{
                var a=h.data(0,"orderItems");var b=h.data(1,"orderItems");
                if(a==null||b==null||h.grant(Page.SHOP_ORDERS)==null)return;
                h.check(a.size()==1 && Pickup.decode(a.getFirst()).id().equals(delivery) && b.isEmpty(),"owner-only order listing");
                inventory=new ItemStack[36];
                for(int i=0;i<36;i++){inventory[i]=h.a.getInventory().getItem(i).copy();h.a.getInventory().setItem(i,new ItemStack(Items.COBBLESTONE,64));}
                h.req(Page.SHOP_ORDERS,Action.SHOP_CLAIM,new Text(delivery));next();
              }
              case 2->{
                var notice=h.panel("serviceNotice");if(notice==null||notice.size()<2||!notice.get(1).contains("слот"))return;
                h.check(h.count(h.a,paid)==0,"full inventory claim must not issue");
                Files.writeString(h.signals.resolve("full-claim-denied"),"1");
                for(int i=0;i<36;i++)h.a.getInventory().setItem(i,inventory[i]);
                h.frames.getFirst().clear();h.click(h.a,ServiceServerFixture.SHOP);
                next();
              }
              case 3->{
                if(!Files.exists(h.signals.resolve("tested-full"))||h.grant(Page.SHOP_ORDERS)==null)return;
                h.req(Page.SHOP_ORDERS,Action.SHOP_CLAIM,new Text(delivery));
                Files.writeString(h.signals.resolve("blocked-main-start"),"1");
                // Block the test server's own tick after the authorized UI request was queued.
                // The worker still uses production's real 15-second deadline, no mocked locks.
                Thread.sleep(19_000);
                next();
              }
              case 4->{
                if(ticks<12)return;
                int owned=h.count(h.a,paid);
                Files.writeString(h.signals.resolve("after-block"),Integer.toString(owned));
                if(!candidate){
                   h.check(owned==1,"baseline should show held item despite timing out persisted delivery acknowledgment");
                   System.out.println("PICKUP_BACKLOG_RED ownerHasItem=true lateCallbackRan=true");
                   next();return;
                }
                h.check(owned==0 && h.count(h.b,paid)==0,"cancelled queued pickup cannot grant any item");
                h.frames.getFirst().clear();h.click(h.a,ServiceServerFixture.SHOP);
                next();
              }
              case 5->{
                if(!Files.exists(h.signals.resolve("tested-block")))return;
                if(!candidate){stop(server);return;}
                var queue=h.data(0,"orderItems");if(queue==null||h.grant(Page.SHOP_ORDERS)==null)return;
                h.check(queue.size()==1 && Pickup.decode(queue.getFirst()).id().equals(delivery),"same paid order restored after certain cancellation");
                var grant=h.grant(Page.SHOP_ORDERS);
                h.req(Page.SHOP_ORDERS,Action.SHOP_CLAIM,new Text(delivery));
                h.send(grant,Action.SHOP_CLAIM,new Text(delivery));next();
              }
              case 6->{
                var receipt=h.panel("pickupReceipt");if(receipt==null||h.grant(Page.SHOP_RECEIPT)==null)return;
                h.check(receipt.get(1).equals(delivery) && h.count(h.a,paid)==1 && h.count(h.b,paid)==0,"exactly one paid item after recovery");
                Files.writeString(h.signals.resolve("correct-pickup"),"1");
                System.out.println("PICKUP_BACKLOG_GREEN fullNoDebit=true queuedCancelled=true sameReceipt=true owner=1 other=0");
                next();
              }
              case 7->{if(Files.exists(h.signals.resolve("tested-green")))stop(server);}
            }
        } catch(Throwable failure){
            failure.printStackTrace();System.err.println("PICKUP_BACKLOG_FAIL");stop(server);
        }
    }
    void next(){phase++;ticks=0;}
    void stop(MinecraftServer server){phase=99;server.halt(false);}
}
