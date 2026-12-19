package me.copimine.fabric.test;
import java.nio.file.Files;
import me.copimine.fabric.PlayerMenu.*;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.economy.EconomyModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;

public final class PickupRestartFixture implements DedicatedServerModInitializer {
    final ServiceServerFixture h=new ServiceServerFixture();
    int state,ticks;
    String receipt;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.pickupRestart"))throw new IllegalStateException("loopback restart only");
        ServerTickEvents.END_SERVER_TICK.register(s->{
          if(state==99)return;
          try {
            h.capture();
            h.check(++ticks<1000,"waiting restart at "+state);
            var paid=Artifacts.ITEMS.get("zhilorez_pickaxe");
            switch(state){
             case 0->{
              if(!EconomyModule.ready())return;
              var saved=s.getPlayerList().loadPlayerData(new NameAndId(ServiceServerFixture.A,"NativeAaron")).orElseThrow();
              h.a=h.join(s,ServiceServerFixture.A,"NativeAaron",true);
              h.a.load(TagValueInput.create(ProblemReporter.DISCARDING,s.registryAccess(),saved));
              h.a.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
              h.a.snapTo(.5,4,.5,0,0);
              h.check(h.count(h.a,paid)==1,"actual restart restored the one bought item");
              receipt=Files.readString(h.signals.resolve("checkout-ok")).strip();
              h.click(h.a,ServiceServerFixture.SHOP);
              state++;
             }
             case 1->{
              var queue=h.data(0,"orderItems");if(queue==null||h.grant(Page.SHOP_ORDERS)==null)return;
              h.check(queue.isEmpty(),"delivered receipt remains absent from claimable list");
              h.req(Page.SHOP_ORDERS,Action.SHOP_CLAIM,new Text(receipt));
              state++;
             }
             case 2->{
              var panel=h.panel("pickupReceipt");if(panel==null)return;
              h.check(panel.get(1).equals(receipt)&&h.count(h.a,paid)==1,"remembered receipt never duplicates the inventory");
              Files.writeString(h.signals.resolve("restart-ok"),"1");
              System.out.println("PICKUP_RESTART_PASS restoredNativeItem=1 previousReceipt=true noDuplicate=true");
              state=99;s.halt(false);
             }
            }
          }catch(Throwable failure){
           failure.printStackTrace();System.err.println("PICKUP_RESTART_FAIL");state=99;s.halt(false);
          }
        });
    }
}
