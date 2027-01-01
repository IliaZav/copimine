package me.copimine.fabric.brew;

import java.net.InetSocketAddress;
import java.util.*;
import com.google.gson.JsonObject;
import io.netty.channel.embedded.EmbeddedChannel;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;

public final class FactoryAssemblyTrial implements DedicatedServerModInitializer {
    final BlockPos v=new BlockPos(240,110,256), extended=v.east(20), hatch=extended.north(2).above(4), barrel=extended.east(4);
    int ticks,seq,stage; boolean failed,done; ServerPlayer p; EmbeddedChannel ch;
    static final BlockState WATER=Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3);
    static void req(boolean b,String m){if(!b)throw new AssertionError(m);}
    void check(boolean b,String m){if(!b){failed=true;System.out.println("FACTORY_REGRESSION_FAIL "+m);}else System.out.println("FACTORY_REGRESSION_OK "+m);}
    static BlockState vanilla(String id){return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(id)).defaultBlockState();}
    void block(ServerLevel w,BlockPos a,BlockState b){w.setBlock(a,b,3);}
    void connect(MinecraftServer s,ServerLevel w)throws Exception{
        var profile=new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("FactoryR134Ordinary".getBytes()),"FactoryR134");
        var cookie=CommonListenerCookie.createInitial(profile,false);
        p=new ServerPlayer(s,w,profile,cookie.clientInformation());
        var conn=new Connection(PacketFlow.SERVERBOUND);ch=new EmbeddedChannel(conn);
        var af=Connection.class.getDeclaredField("address");af.setAccessible(true);af.set(conn,new InetSocketAddress("127.0.0.1",41902));
        s.getPlayerList().placeNewPlayer(conn,p,cookie);
        me.copimine.fabric.anticheat.FixturePeer.join(p,ch);
        p.setGameMode(GameType.SURVIVAL);
        req(!p.getAbilities().instabuild,"survival only");
    }
    void aim(ServerLevel w,BlockPos at,Direction face){
        var point=Vec3.atCenterOf(at).add(face.getStepX()*2.2,0,face.getStepZ()*2.2);
        block(w,BlockPos.containing(point.x,at.getY()-2,point.z),Blocks.STONE.defaultBlockState());
        p.teleportTo(w,point.x,at.getY()-1,point.z,Set.of(),face.toYRot()+180,0,false);
        ch.runPendingTasks();ch.flushOutbound();
        ClientboundPlayerPositionPacket last=null;
        for(var x:ch.outboundMessages())if(x instanceof ClientboundPlayerPositionPacket a)last=a;
        if(last!=null)p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(last.id(),p.getX(),p.getY(),p.getZ(),p.getYRot(),p.getXRot()));
        p.setOnGround(true);
        ch.outboundMessages().clear();
    }
    void use(ServerLevel w,BlockPos at,Direction face,ItemStack held,boolean shift){
        aim(w,at,face);p.setShiftKeyDown(shift);p.setItemInHand(InteractionHand.MAIN_HAND,held);
        var hit=Vec3.atCenterOf(at).add(.49*face.getStepX(),.49*face.getStepY(),.49*face.getStepZ());
        p.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,new BlockHitResult(hit,face,at,false),++seq));
        ch.runPendingTasks();ch.flushOutbound();
    }
    String hints(){StringBuilder a=new StringBuilder();for(Object o:ch.outboundMessages()){
        if(o instanceof ClientboundSetActionBarTextPacket b)a.append(b.text().getString()).append("\n");
        if(o instanceof ClientboundSystemChatPacket b)a.append(b.content().getString()).append("\n");
      }return a.toString();
    }
    JsonObject inspect(ServerLevel w,BlockPos pos){var o=new JsonObject();BrewEngineering.describe(o,w,null,BrewGraph.scan(w,pos));return o;}
    void build(ServerLevel w){
        for(int x=13;x<19;x++)for(int z=15;z<19;z++){w.setChunkForced(x,z,true);w.getChunk(x,z);}
        // 4-vat compact copper housing, normal copper and directly covered top.
        for(int x=-1;x<=2;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=2;z++){
            var q=v.offset(x,y,z);
            boolean casing=x==-1||x==2||y!=0||z==-1||z==2;
            block(w,q,casing?vanilla("waxed_cut_copper"):Blocks.AIR.defaultBlockState());
        }
        for(int x=0;x<2;x++)for(int z=0;z<2;z++){
            block(w,v.offset(x,0,z),WATER);block(w,v.offset(x,-1,z),Blocks.MAGMA_BLOCK.defaultBlockState());
        }
        // Large sealed clearance, valid glass and high chiseled hatch reachable externally.
        for(int x=-2;x<=2;x++)for(int y=-1;y<=5;y++)for(int z=-2;z<=2;z++){
            boolean wall=Math.abs(x)==2||Math.abs(z)==2||y==-1||y==5;
            block(w,extended.offset(x,y,z),wall?vanilla("waxed_cut_copper"):Blocks.AIR.defaultBlockState());
        }
        block(w,extended.below(),Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT,true));
        block(w,extended,WATER);
        block(w,extended.west(2),Blocks.GLASS.defaultBlockState());
        block(w,hatch,vanilla("chiseled_copper"));
        block(w,extended.east(3),vanilla("lightning_rod").setValue(BlockStateProperties.FACING,Direction.EAST));
        block(w,barrel,Blocks.BARREL.defaultBlockState());
        block(w,extended.south(3),Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.SOUTH).setValue(BlockStateProperties.POWERED,true));
        // ordinary cold wet vat and hot dry vat
        block(w,v.west(8),WATER);
        block(w,v.west(12),Blocks.CAULDRON.defaultBlockState());
        block(w,v.west(12).below(),Blocks.MAGMA_BLOCK.defaultBlockState());
    }
    void run(MinecraftServer srv)throws Exception{
        var w=srv.overworld();var lab=BrewLabModule.instance();ticks++;
        if(ticks==1){build(w);connect(srv,w);aim(w,v.south(2),Direction.SOUTH);srv.getCommands().performPrefixedCommand(srv.createCommandSourceStack(),"tick rate 115");return;}
        req(srv.getPlayerList().getPlayer(p.getUUID())==p&&ch.isOpen(),"survival peer must remain connected");
        if(ticks==40){
            var t=BrewGraph.scan(w,v);req(t!=null&&t.vatCount()==4&&t.waterLevelMax()==3,"invalid 4-vat fixture");
            var mouth=StillCircuit.service(w,t.vats(),t.shell(),t.pipes(),t.valvePos());req(mouth!=null,"compact mouth");
            // Direct read-only diagnostic (ordinary player does not need admin visor to commission).
            var o=inspect(w,v);
            check(o.get("why").getAsString().contains("Shift")&&o.has("service"),"dormant four-vat structure names activation port: "+o.get("why"));
            check(inspect(w,v.west(8)).get("why").getAsString().contains("жар"),"cold-water diagnostic");
            check(inspect(w,v.west(12)).get("why").getAsString().contains("вод"),"hot-dry diagnostic");
            var tall=BrewGraph.scan(w,extended);
            var service=StillCircuit.service(w,tall.vats(),tall.shell(),tall.pipes(),tall.valvePos());
            req(service!=null&&service.pos().equals(hatch)&&tall.barrelPos().equals(barrel)&&!tall.heatBeds().isEmpty(),"invalid high-hatch fixture service="+service+" pipe="+tall.pipes()+" receiver="+tall.barrelPos());
            check(service.face()==Direction.NORTH,"service face points outward: "+service);
            System.out.println("FACTORY_FIXTURE high service="+service+" legacySeed="+BrewGraph.findNearbyCauldronSeed(w,hatch));
        }
        if(ticks==60){
            var wrong=v.south(2);var t=BrewGraph.scan(w,v);var service=StillCircuit.service(w,t.vats(),t.shell(),t.pipes(),t.valvePos());
            if(wrong.equals(service.pos()))wrong=v.east(2);
            use(w,wrong,wrong.getX()>v.getX()?Direction.EAST:Direction.SOUTH,new ItemStack(Items.IRON_INGOT),true);
            check(lab.stillAt(v)==null&&hints().contains("Shift")&&hints().contains("ПКМ"),"wrong wall reports exact service instead of silent no-op; "+hints());
            check(p.getMainHandItem().getCount()==1,"diagnostic consumes no ingot");
        }
        if(ticks==75){
            var t=BrewGraph.scan(w,v);var service=StillCircuit.service(w,t.vats(),t.shell(),t.pipes(),t.valvePos());
            use(w,service.pos(),service.face(),new ItemStack(Items.IRON_INGOT),true);
            check(lab.stillAt(v)!=null&&lab.stillAt(v).commissioned,"normal survivor commissions compact 4-vat enclosure via use packet");
        }
        if(ticks==90){
            use(w,hatch,Direction.NORTH,new ItemStack(Items.IRON_INGOT),true);
            var s=lab.stillAt(extended);
            check(s!=null&&s.commissioned,"ordinary survival player high hatch commission via packet");
            if(s==null||!s.commissioned){finish(srv);return;}
        }
        if(ticks==105){use(w,hatch,Direction.NORTH,new ItemStack(Items.COAL_BLOCK),false);check(p.getMainHandItem().isEmpty(),"paid fuel accepted through hatch");}
        if(ticks>=120&&ticks<=150&&(ticks-120)%10==0){
            Item[] ingredients={Items.SUGAR,Items.COCOA_BEANS,Items.SWEET_BERRIES,Items.HONEYCOMB};
            use(w,hatch,Direction.NORTH,new ItemStack(ingredients[(ticks-120)/10]),false);
            check(p.getMainHandItem().isEmpty(),"actual consumed ingredient "+ingredients[(ticks-120)/10]);
            if(ticks==150){var s=lab.stillAt(extended);check(s.active&&s.recipeId.equals("kola")&&s.batchTimestamp>0,"paid batch identified");}
        }
        if(ticks>155&&ticks%20==0){
            var s=lab.stillAt(extended);
            if(s==null)throw new AssertionError("active batch lost");
            if(stage==0&&s.barrelFill>0.001f&&s.barrelStamp>0){
                use(w,barrel,Direction.EAST,new ItemStack(Items.GLASS_BOTTLE),false);
                boolean result=false;
                for(int i=0;i<p.getInventory().getContainerSize();i++){var stack=p.getInventory().getItem(i);var d=stack.get(DataComponents.CUSTOM_DATA);
                    if(d!=null&&d.copyTag().getStringOr("cm_brew_id","").equals("kola"))result=true;}
                check(result,"finished paid potion bottled into inventory via packet");finish(srv);
            }
            if(ticks>5500)throw new AssertionError("brew timeout progress="+s.progress+" barrelFill="+s.barrelFill+" fuel="+s.fuelTicks+" valve="+s.valveOpen);
        }
    }
    void finish(MinecraftServer srv){done=true;System.out.println(failed?"FACTORY_ASSEMBLY_FAIL":"FACTORY_ASSEMBLY_PASS");srv.halt(false);}
    @Override public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(s->{if(done)return;try{run(s);}catch(Throwable e){e.printStackTrace();failed=true;finish(s);}});}
}
