package me.copimine.fabric.test;

import java.nio.file.Files;
import java.util.UUID;
import me.copimine.fabric.PlayerMenu;
import me.copimine.fabric.PlayerMenu.*;
import me.copimine.fabric.ServiceCatalogRules.Pickup;
import me.copimine.fabric.artifacts.Artifacts;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

public final class ArPhysicalFixture implements DedicatedServerModInitializer {
    final ServiceServerFixture h=new ServiceServerFixture();
    int phase,ticks;
    String delivery;
    ItemStack[] inventory;
    boolean room;
    public void onInitializeServer() {
        if(!Boolean.getBoolean("copimine.test.arPhysicalExact"))throw new IllegalStateException("loopback isolated only");
        ServerTickEvents.END_SERVER_TICK.register(this::accept);
    }
    public static void positionForPhysicalClick(ServerPlayer p,BlockPos at) {
        if(at.getY()!=64||at.getZ()!=20||(at.getX()!=-4&&at.getX()!=-3))throw new AssertionError("incorrect physical test station");
        var w=p.level(); double x=at.getX()+.5,z=at.getZ()-1.0;
        p.snapTo(x,64,z,0,0);
        p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        if(p.gameMode()!=GameType.SURVIVAL||w.getServer().getPlayerList().isOp(p.nameAndId())||!w.mayInteract(p,at)
                ||!w.getBlockState(BlockPos.containing(x,63,z)).isSolidRender()||!w.noCollision(p,p.getBoundingBox()))
            throw new AssertionError("test expects a reachable, unprivileged physical station");
    }
    void accept(MinecraftServer server) {
        if(phase==99||h.step==99)return;
        try {
            if(!room) {
                if(server.getTickCount()<25)return;
                var w=server.overworld();
                for(int x=-5;x<=-2;x++)for(int z=18;z<=20;z++) {
                    var floor=new BlockPos(x,63,z);w.getChunk(floor);
                    w.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
                    if(!w.getBlockState(floor.above()).isAir()||!w.getBlockState(floor.above(2)).isAir())
                        throw new AssertionError("isolated route not clear");
                }
                room=true;
            }
            if(h.step<4){h.tick(server);return;}
            h.capture();
            if(++ticks>1600)throw new AssertionError("fixture stage timeout "+phase+" chat="+h.chat);
            var paid=Artifacts.ITEMS.get("zhilorez_pickaxe");
            switch(phase) {
                case 0 -> {
                    var f=h.signals.resolve("checkout-ok");if(!Files.exists(f))return;
                    delivery=Files.readString(f).strip();
                    if(delivery.isEmpty()||delivery.length()>100)throw new AssertionError("bad local receipt");
                    h.frames.forEach(java.util.List::clear);
                    h.click(h.a,ServiceServerFixture.SHOP);
                    h.click(h.b,ServiceServerFixture.SHOP);
                    h.check(ServiceServerFixture.SHOP.equals(PlayerMenu.anchor(h.a,Service.SHOP))&&
                            ServiceServerFixture.SHOP.equals(PlayerMenu.anchor(h.b,Service.SHOP)),"physical SHOP grants both sessions");
                    next();
                }
                case 1 -> {
                    var a=h.data(0,"orderItems");var b=h.data(1,"orderItems");
                    if(a==null||b==null||h.grant(Page.SHOP_ORDERS)==null||h.newest(1,Page.SHOP_ORDERS)==null)return;
                    h.check(a.size()==1&&Pickup.decode(a.getFirst()).id().equals(delivery)&&b.isEmpty(),"owner listing exact receipt");
                    h.request(1,Page.SHOP_ORDERS,Action.SHOP_CLAIM,new Text(delivery));
                    next();
                }
                case 2 -> {
                    if(ticks<15)return;
                    h.check(h.count(h.b,paid)==0&&h.count(h.a,paid)==0,"other player not issued native item");
                    inventory=new ItemStack[36];
                    for(int i=0;i<36;i++){inventory[i]=h.a.getInventory().getItem(i).copy();h.a.getInventory().setItem(i,new ItemStack(Items.COBBLESTONE,64));}
                    h.req(Page.SHOP_ORDERS,Action.SHOP_CLAIM,new Text(delivery));
                    next();
                }
                case 3 -> {
                    var notice=h.panel("serviceNotice");
                    if(notice==null||notice.size()<2||!notice.get(1).contains("слот"))return;
                    h.check(h.count(h.a,paid)==0&&h.count(h.b,paid)==0,"full inventory issued nothing");
                    Files.writeString(h.signals.resolve("full-claim-denied"),"1\n");
                    next();
                }
                case 4 -> {
                    if(!Files.exists(h.signals.resolve("full-sql-verified")))return;
                    for(int i=0;i<36;i++)h.a.getInventory().setItem(i,inventory[i]);
                    h.frames.getFirst().clear();h.click(h.a,ServiceServerFixture.SHOP);next();
                }
                case 5 -> {
                    var queue=h.data(0,"orderItems");var grant=h.grant(Page.SHOP_ORDERS);
                    if(queue==null||grant==null)return;
                    h.check(queue.size()==1&&Pickup.decode(queue.getFirst()).id().equals(delivery),"same paid delivery survives full inventory");
                    h.req(Page.SHOP_ORDERS,Action.SHOP_CLAIM,new Text(delivery));
                    h.send(grant,Action.SHOP_CLAIM,new Text(delivery));
                    next();
                }
                case 6 -> {
                    var receipt=h.panel("pickupReceipt");
                    if(receipt==null||receipt.size()<2||!receipt.get(1).equals(delivery))return;
                    h.check(h.count(h.a,paid)==1&&h.count(h.b,paid)==0,"one legitimate item after two menu requests");
                    h.frames.getFirst().clear();h.click(h.a,ServiceServerFixture.SHOP);next();
                }
                case 7 -> {
                    var queue=h.data(0,"orderItems");if(queue==null||h.grant(Page.SHOP_ORDERS)==null)return;
                    h.check(queue.isEmpty(),"delivery disappears from pickup backlog");
                    h.req(Page.SHOP_ORDERS,Action.SHOP_CLAIM,new Text(delivery));
                    next();
                }
                case 8 -> {
                    var receipt=h.panel("pickupReceipt");
                    if(receipt==null||receipt.size()<2||!receipt.get(1).equals(delivery))return;
                    h.check(h.count(h.a,paid)==1&&h.count(h.b,paid)==0,"durable receipt stable after replay");
                    Files.writeString(h.signals.resolve("claim-verified"),"1\n");
                    System.out.println("AR_PHYSICAL_0149_PICKUP_PASS owner=1 other=0 fullNoLoss=true sameReceipt=true replayNoDuplicate=true bank=-4/64/20 shop=-3/64/20");
                    phase=99;server.halt(false);
                }
            }
        } catch(Throwable failure) {
            failure.printStackTrace();System.err.println("AR_PHYSICAL_0149_FAIL");phase=99;server.halt(false);
        }
    }
    private void next(){phase++;ticks=0;}
}
