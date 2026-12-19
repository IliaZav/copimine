package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.Panel;
import me.copimine.fabric.ServiceCatalogFrame;
import me.copimine.fabric.ServiceCatalogRules.Pickup;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.economy.EconomyModule;
import me.copimine.fabric.items.EventItems;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

public final class ServiceServerFixture implements DedicatedServerModInitializer {
    static final UUID A=UUID.fromString("6b650f21-501d-4c7f-89f3-dd9100226a41");
    static final UUID B=UUID.fromString("6b650f21-501d-4c7f-89f3-dd9100226a42");
    int step,seconds; ServerPlayer a,b;
    final List<EmbeddedChannel> channels=new ArrayList<>();
    final List<List<String>> chat=new ArrayList<>();
    final List<List<CustomPacketPayload>> frames=new ArrayList<>();
    String cashToken;
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.service.server.fixture"))throw new IllegalStateException("Tests only");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    void check(boolean yes,String msg){if(!yes)throw new AssertionError(step+" "+msg);}
    ServerPlayer join(MinecraftServer server,UUID id,String name,boolean catalog){
        var profile=new GameProfile(id,name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var player=new ServerPlayer(server,server.overworld(),profile,cookie.clientInformation());
        var c=new Connection(PacketFlow.SERVERBOUND);
        channels.add(new EmbeddedChannel(c));chat.add(new ArrayList<>());frames.add(new ArrayList<>());
        server.getPlayerList().placeNewPlayer(c,player,cookie);
        var registrations=new ArrayList<>(List.of(Panel.ID.id(),Panel.Menu.ID.id()));
        if(catalog)registrations.add(ServiceCatalogFrame.ID.id());
        player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER,registrations)));
        return player;
    }
    void capture(){
        for(int i=0;i<channels.size();i++){
            Object msg;
            while((msg=channels.get(i).readOutbound())!=null){
                if(msg instanceof ClientboundSystemChatPacket c)chat.get(i).add(c.content().getString());
                if(msg instanceof ClientboundCustomPayloadPacket f)frames.get(i).add(f.payload());
                ReferenceCountUtil.release(msg);
            }
        }
    }
    List<String> panel(int i,String page){
        return frames.get(i).stream().filter(Panel.Menu.class::isInstance).map(Panel.Menu.class::cast)
            .map(Panel.Menu::panel).filter(p->p.page().equals(page)).map(Panel::lines).reduce((a,b)->b).orElse(null);
    }
    void cmd(ServerPlayer p,String text){p.connection.handleChatCommand(new ServerboundChatCommandPacket(text));}
    void next(){seconds=0;step++;System.out.println("SERVICE_WITNESS_STEP "+step);}
    int copies(ServerPlayer p,net.minecraft.world.item.Item item){
        int count=0;for(int i=0;i<36;i++)if(p.getInventory().getItem(i).is(item))count+=p.getInventory().getItem(i).getCount();
        return count;
    }
    void tick(MinecraftServer s){
        try{
            if(step==99)return;
            // EmbeddedChannels are not attached to the socket listener list. Tick the regular
            // packet listeners just as Minecraft does for real connections.
            if(a!=null){a.connection.tick();b.connection.tick();}
            capture();
            check(++seconds<900,"timed out; chat "+chat);
            if(step>0&&seconds<25)return; // respect vanilla per-player command cadence
            switch(step){
                case 0->{
                    if(!EconomyModule.ready())return;
                    a=join(s,A,"NativeAaron",true);b=join(s,B,"NativeBella",false);
                    s.getCommands().performPrefixedCommand(s.createCommandSourceStack(),"cmeco admin credit NativeAaron 100 confirm");
                    cmd(a,"cmshop catalog");cmd(b,"cmshop catalog");cmd(a,"cmeco");next();
                }
                case 1->{
                    var catalog=frames.get(0).stream().filter(ServiceCatalogFrame.class::isInstance)
                        .map(ServiceCatalogFrame.class::cast).findFirst().orElse(null);
                    var bank=panel(0,"bank");
                    if(catalog==null||bank==null)return;
                    check(catalog.entries().size()==1,"only active fixtures in AR catalog");
                    var offer=catalog.entries().getFirst();
                    check(offer.id().equals("zhilorez_pickaxe")&&offer.label().equals("Жилорез")&&offer.price()==17,"canonical price, registered id & title");
                    check(frames.get(1).stream().noneMatch(ServiceCatalogFrame.class::isInstance)
                        &&chat.get(1).stream().anyMatch(x->x.contains("copimine.ru/#shop")),"legacy does not receive unknown payload");
                    check(bank.getFirst().equals("100 AR"),"catalog must not debit AR");
                    cmd(a,"cmeco payname NativeBella 7");next();
                }
                case 2->{
                    var p=panel(0,"confirm");if(p==null)return;
                    check(p.get(0).equals("NativeBella")&&p.get(1).equals("7"),"real bank draft");
                    cmd(a,"cmeco confirm "+p.get(2));next();
                }
                case 3->{
                    var p=panel(0,"receipt");if(p==null)return;
                    check(!p.get(0).isBlank()&&p.get(2).equals("7"),"transfer receipt");
                    cmd(a,"cmeco history");cmd(a,"cmeco withdraw 12");next();
                }
                case 4->{
                    var hist=panel(0,"bankHistory");var p=panel(0,"cash");if(p==null||hist==null)return;
                    check(hist.stream().anyMatch(x->x.startsWith("Исходящий  −7"))&&p.getFirst().equals("12 AR"),"history plus cash quote: "+hist+" "+p);
                    cashToken=p.get(1);
                    cmd(a,"cmeco cash "+cashToken);cmd(a,"cmshop list");cmd(b,"cmshop list");next();
                }
                case 5->{
                    var p=panel(0,"orderItems");var legacy=panel(1,"orders");if(p==null||legacy==null)return;
                    var queue=p.stream().map(Pickup::decode).toList();
                    check(queue.size()==2&&queue.stream().anyMatch(o->o.id().equals(cashToken)&&o.item().equals("ar_note")&&o.available()),"cash appears in typed queue");
                    check(queue.stream().anyMatch(o->o.id().equals("fixture-delivery")&&o.item().equals("zhilorez_pickaxe")&&o.available()),"typed artifact queue");
                    check(legacy.isEmpty(),"legacy other player's queue stays empty");
                    check(copies(a,Artifacts.ITEMS.get("zhilorez_pickaxe"))==0,"list does not grant items");
                    cmd(a,"cmshop claim fixture-delivery");next();
                }
                case 6->{
                    var p=panel(0,"pickupReceipt");if(p==null)return;
                    check(p.get(1).equals("fixture-delivery"),"artifact receipt");
                    check(copies(a,Artifacts.ITEMS.get("zhilorez_pickaxe"))==1,"one inventory item");
                    frames.get(0).removeIf(f->f instanceof Panel.Menu q&&q.panel().page().equals("pickupReceipt"));
                    cmd(a,"cmshop claim "+cashToken);next();
                }
                case 7->{
                    var p=panel(0,"pickupReceipt");if(p==null)return;
                    check(p.get(1).equals(cashToken)&&copies(a,EventItems.NOTE)==1,"one physical cash note & receipt");
                    for(var q:frames)q.removeIf(f->f instanceof Panel.Menu m&&m.panel().page().equals("bank"));
                    cmd(a,"cmeco");cmd(b,"cmeco");next();
                }
                case 8->{
                    var pa=panel(0,"bank");var pb=panel(1,"bank");if(pa==null||pb==null)return;
                    check(pa.getFirst().equals("81 AR")&&pb.getFirst().equals("7 AR"),"only transfer and withdrawal mutated balances");
                    System.out.println("SERVICE_SERVER_PASS catalog=17 AR legacy=preserved bank=81/7 artifact=1 note=1 receipts=3");
                    step=99;s.halt(false);
                }
            }
        }catch(Throwable failure){
            failure.printStackTrace();System.err.println("SERVICE_SERVER_FAIL");step=99;s.halt(false);
        }
    }
}
