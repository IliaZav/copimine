package me.copimine.fabric.narcotics;

import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import me.copimine.fabric.PlayerMenu;
import me.copimine.fabric.Panel;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import com.google.gson.JsonParser;
import java.lang.reflect.*;
import java.util.*;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Dedicated Fabric smoke. Disposable flat world, synthetic private configuration, embedded players. */
public final class AlchemyNativeFixture implements DedicatedServerModInitializer {
    private record Bench(ServerLevel level,BlockPos pos,Vec3 feet){}
    private final Map<UUID,EmbeddedChannel> pipes=new HashMap<>();
    private ServerPlayer player,other;
    private Bench regular,soul;
    private int stage=0,netherAt,expiryStarted;
    private ServerLevel targetNether;
    private Object beforeRefresh;
    private PlayerMenu.Grant activeGrant;
    private long reloadAt;
    private static void must(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.alchemyNative"))throw new IllegalStateException("fixture opt-in required");
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }
    private static void supply(ServerPlayer p,Item... items){
        p.getInventory().clearContent();
        for(int i=0;i<items.length;i++)p.getInventory().setItem(i,new ItemStack(items[i],3));
    }
    private static Object field(Object owner,String name)throws ReflectiveOperationException{
        var f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner);
    }
    private static Object invoke(Object o,String name,Class<?>[] types,Object... args)throws Exception{
        var m=o.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(o,args);
    }
    private static Object value(Object owner,String name)throws Exception{return invoke(owner,name,new Class<?>[0]);}
    @SuppressWarnings("unchecked")
    private static Object batch(ServerPlayer p)throws Exception{
        return ((Map<UUID,?>)field(NarcoticsModule.laboratory(),"batches")).get(p.getUUID());
    }
    private static long revision()throws Exception{return ((RecipeBook)field(NarcoticsModule.laboratory(),"book")).snapshot().revision();}
    private static int start(ServerPlayer p)throws Exception{
        var lab=NarcoticsModule.laboratory();lab.openRecipes(p);
        var segments=new ArrayList<String>();
        for(int i=0;i<3;i++)segments.add(AlchemyIngredient.key(p.getInventory().getItem(i)));
        var result=(int)invoke(lab,"start",new Class<?>[]{ServerPlayer.class,String.class,long.class},p,"0_1_2",revision());
        System.out.printf("ALCHEMY_NATIVE_START status=%d syntheticIngredients=%s retainedCount=%d live=%s eye=%s hit=%s%n",result,segments,p.getInventory().getItem(0).getCount(),p.isAlive(),p.getEyePosition(),p.pick(5,1,false));
        return result;
    }
    private static void look(ServerPlayer p,Bench station){
        var at=station.feet;
        p.snapTo(at.x,at.y,at.z,0,0);
        p.setDeltaMovement(Vec3.ZERO);
        p.lookAt(EntityAnchorArgument.Anchor.EYES,Vec3.atCenterOf(station.pos));
        must(p.pick(5,1,false) instanceof BlockHitResult hit&&hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(station.pos),"test eye ray did not hit intended cauldron: "+p.pick(5,1,false));
    }
    private static Bench bench(ServerLevel world,BlockPos pos,boolean soul){
        for(int z=-3;z<=0;z++){
            world.setBlock(pos.offset(0,-1,z),Blocks.SMOOTH_STONE.defaultBlockState(),3);
            for(int y=0;y<4;y++)world.setBlock(pos.offset(0,y,z),Blocks.AIR.defaultBlockState(),3);
        }
        if(soul){
            must(world.setBlock(pos.below(2),Blocks.SOUL_SAND.defaultBlockState(),3) || world.getBlockState(pos.below(2)).is(Blocks.SOUL_SAND),"failed to place synthetic soul sand");
            must(world.setBlock(pos.below(),Blocks.SOUL_FIRE.defaultBlockState(),3) && world.getBlockState(pos.below()).is(Blocks.SOUL_FIRE),"failed to place synthetic soul fire");
        }else must(world.setBlock(pos.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),3) && world.getBlockState(pos.below()).is(Blocks.MAGMA_BLOCK),"failed to place synthetic magma");
        var b=new Bench(world,pos,new Vec3(pos.getX()+.5,pos.getY(),pos.getZ()-2.5));
        refill(b);return b;
    }
    private static void refill(Bench b){
        b.level.setBlock(b.pos,Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3),3);
    }
    private ServerPlayer join(MinecraftServer server,String name,Bench station){
        var profile=new GameProfile(UUID.randomUUID(),name);
        var cookie=CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,station.level,profile,cookie.clientInformation());
        var connection=new Connection(PacketFlow.SERVERBOUND);
        var pipe=new EmbeddedChannel(connection);
        pipes.put(p.getUUID(),pipe);server.getPlayerList().placeNewPlayer(connection,p,cookie);
        p.setGameMode(GameType.SURVIVAL);
        acknowledge(p);
        if(p.level()!=station.level){
            var at=station.feet;
            must(p.teleportTo(station.level,at.x,at.y,at.z,Set.of(),0,0,true),"test Nether transfer failed");
            acknowledge(p);
        }
        look(p,station);
        must(me.copimine.fabric.auth.AuthModule.isAuthenticated(p),"isolated fixture expected auth disabled");
        p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER,List.of(PlayerMenu.Grant.ID.id(),Panel.ID.id(),Panel.Menu.ID.id()))));
        must(ServerPlayNetworking.canSend(p,PlayerMenu.Grant.ID),"synthetic menu grant channel not registered");
        return p;
    }
    private void acknowledge(ServerPlayer p){
        var pipe=pipes.get(p.getUUID());
        Object record;ClientboundPlayerPositionPacket position=null;
        while((record=pipe.readOutbound())!=null){
            if(record instanceof ClientboundPlayerPositionPacket target)position=target;
            ReferenceCountUtil.release(record);
        }
        if(position!=null){
            var v=position.change().position();
            p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(position.id(),v.x,v.y,v.z,p.getYRot(),p.getXRot()));
        }
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
    }
    private static int direction(AlchemySession p){
        int d=Math.floorMod(p.target()-p.dial(),7);
        return (p.energy()>88?AlchemySession.Action.VENT:d>=3||d==0?AlchemySession.Action.PULSE:AlchemySession.Action.RUNE).ordinal();
    }
    private static String key(Object b)throws Exception{return value(b,"key").toString();}
    private static AlchemySession puzzle(Object b)throws Exception{return (AlchemySession)value(b,"puzzle");}
    private static int step(ServerPlayer p,String token,int action)throws Exception{
        return (int)invoke(NarcoticsModule.laboratory(),"step",new Class<?>[]{ServerPlayer.class,String.class,int.class},p,token,action);
    }
    private static int itemCount(ServerPlayer p,String id){
        var item=NarcoticsModule.ITEMS.get(id);int n=0;
        for(int s=0;s<36;s++)if(p.getInventory().getItem(s).is(item))n+=p.getInventory().getItem(s).getCount();
        return n;
    }
    private static int complete(ServerPlayer p,boolean fullCheck)throws Exception{
        Object b=Objects.requireNonNull(batch(p));
        int turns=0;
        while(b!=null && turns++<30){
            var before=puzzle(b);var token=key(b);int op=direction(before);
            var simulated=before.act(AlchemySession.Action.values()[op]);
            if(fullCheck&&simulated.finished()){
                for(int i=0;i<36;i++)p.getInventory().setItem(i,new ItemStack(Items.COBBLESTONE,64));
                must(step(p,token,op)==0&&batch(p)==b,"full inventory consumed final step");
                p.getInventory().setItem(35,ItemStack.EMPTY);
                System.out.println("ALCHEMY_NATIVE_FULL_INVENTORY finalStepPreserved=true");
            }
            must(step(p,token,op)==1,"server rejected legal puzzle action");
            var after=batch(p);
            if(after!=null){
                must(puzzle(after).equals(simulated),"server declined legal puzzle input");
                must(!key(after).equals(token),"step token was not rotated");
                must(step(p,token,op)==0&&batch(p)==after,"same old action replayed");
            }
            if(after==null){must(simulated.finished(),"turns exhausted before fourth seal");return simulated.finalQuality();}
            b=after;
        }
        throw new AssertionError("completion did not finish in 30 moves");
    }
    private void refereeStation(MinecraftServer server)throws Exception{
        refill(regular);
        supply(player,Items.FLINT,Items.IRON_INGOT,Items.STICK);
        look(player,regular);
        must(start(player)==1,"failed to acquire disputed synthetic station");
        var prior=Objects.requireNonNull(batch(player));
        var contender=join(server,"AlchemyTestC",regular);
        supply(contender,Items.FLINT,Items.IRON_INGOT,Items.STICK);
        must(start(contender)==0&&batch(player)==prior&&contender.getInventory().getItem(0).getCount()==3,
                "live owner lost station or denied contender paid");
        var normal=regular.feet;
        player.snapTo(normal.x+6,normal.y,normal.z,0,0);
        must(start(contender)==0&&batch(player)==prior,
                "short inventory/positioning break should preserve the owner's active claim");
        player.snapTo(normal.x+14,normal.y,normal.z,0,0);
        must(start(contender)==1,"ABANDONED_CAULDRON_RED: far-away owner kept live station blocked");
        must(batch(player)==null && batch(contender)!=null&&contender.getInventory().getItem(0).getCount()==2,
                "station transfer lost wrong batch / debited contender incorrectly");
        must(step(player,key(prior),direction(puzzle(prior)))==0
                && itemCount(player,"chups")==0,"old stage could still complete or earn output");
        must(player.getInventory().getItem(0).getCount()==2,"released uncompleted owner got extra ingredients");
        int quality=complete(contender,false);
        int count=itemCount(contender,"chups");
        must(count==((quality>=94)?3:(quality>=75)?2:1),"contender output duplicated or missing");
        must(step(player,key(prior),0)==0 && itemCount(contender,"chups")==count,
                "old holder changed a completed contender result");
        System.out.println("ALCHEMY_NATIVE_STATION_PASS liveOwnerPreserved=true shortBreakPreserved=true abandonedReleased=true staleStageRejected=true confirmedRewardUnchanged=true");
    }
    private static PlayerMenu.Grant grant(ServerPlayer p)throws Exception{
        var f=PlayerMenu.class.getDeclaredField("LEASES");f.setAccessible(true);
        var lease=((Map<?,?>)f.get(null)).get(p.getUUID());
        return lease==null?null:(PlayerMenu.Grant)field(lease,"view");
    }
    private void publishWhileBrewing(MinecraftServer server)throws Exception{
        refill(regular);look(player,regular);
        supply(player,Items.FLINT,Items.IRON_INGOT,Items.STICK);
        must(PlayerMenu.open(player,PlayerMenu.Service.LAB,regular.pos,Laboratory::isStation),
                "test client failed to open the real physical cauldron");
        must(start(player)==1,"publication test failed to begin an active paid batch");
        beforeRefresh=Objects.requireNonNull(batch(player));
        activeGrant=Objects.requireNonNull(grant(player));
        must(activeGrant.page()==PlayerMenu.Page.LAB_PLAY,"publication test lacked an active play grant");
        var book=(RecipeBook)field(NarcoticsModule.laboratory(),"book");
        var data=JsonParser.parseString(Files.readString(Path.of("config/copimine/alchemy.json"))).getAsJsonObject();
        data.getAsJsonObject("recipes").getAsJsonObject("drun").addProperty("seconds",21);
        var req=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+book.port()+"/api/v1/admin/alchemy/recipes"))
                .timeout(Duration.ofSeconds(6)).header("Authorization","Bearer "+System.getenv("COPIMINE_ALCHEMY_TOKEN"))
                .header("Content-Type","application/json").PUT(HttpRequest.BodyPublishers.ofString(data.toString())).build();
        var result=HttpClient.newHttpClient().send(req,HttpResponse.BodyHandlers.discarding());
        must(result.statusCode()==200&&book.snapshot().revision()==2,"synthetic recipe publication failed");
        reloadAt=server.getTickCount();
    }
    private void checkRefresh()throws Exception{
        must(batch(player)==beforeRefresh && player.getInventory().getItem(0).getCount()==2,
                "catalog save reset or re-debited active paid mixture");
        must(activeGrant.equals(grant(player)), "CATALOG_GRANT_RED: recipe publication revoked running LAB_PLAY grant");
        int op=direction(puzzle(beforeRefresh));
        var request=new PlayerMenu.Request(activeGrant.nonce(),PlayerMenu.Action.LAB_STEP,
                new PlayerMenu.LabStep(UUID.fromString(key(beforeRefresh)),op));
        player.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(request));
        var after=Objects.requireNonNull(batch(player));
        must(after!=beforeRefresh && !key(after).equals(key(beforeRefresh)),
                "unchanged active grant did not accept the next real Fabric menu request");
        complete(player,false);
        System.out.println("ALCHEMY_NATIVE_CATALOG_PASS httpRevision=2 existingPaidBatch=true existingPlayGrant=true physicalStepAccepted=true");
    }
    private void tick(MinecraftServer server){
        if(server.getTickCount()<55||stage==99)return;
        try{
            switch(stage){
                case 0 -> {var level=server.overworld();
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 74");
                    var pos=new BlockPos(0,level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,0,0)+4,0);
                    regular=bench(level,pos,false);
                    player=join(server,"AlchemyTestA",regular);
                    must(revision()==1,"synthetic fixture catalog not loaded");
                    supply(player,Items.FLINT,Items.IRON_INGOT,Items.STICK);
                    var heirloom=player.getInventory().getItem(2);
                    heirloom.set(DataComponents.LORE,new ItemLore(List.of(Component.literal("fixture heirloom"))));
                    must(start(player)==0&&batch(player)==null && heirloom.getCount()==3,"decorated ingredient was consumed");
                    supply(player,Items.FLINT,Items.IRON_INGOT,Items.STICK);
                    must(start(player)==1&&batch(player)!=null && player.getInventory().getItem(0).getCount()==2,"ordinary recipe did not debit one item");
                    int quality=complete(player,true);
                    int count=itemCount(player,"chups");
                    must(count==((quality>=94)?3:(quality>=75)?2:1),"incorrect output count vs quality");
                    must(regular.level.getBlockState(regular.pos).is(Blocks.CAULDRON),"survival completion did not empty cauldron");
                    refill(regular);
                    supply(player,Items.GOLD_INGOT,Items.PAPER,Items.REDSTONE);
                    must(start(player)==0&&batch(player)==null && player.getInventory().getItem(0).getCount()==3,"wrong heat consumed ingredients");
                    System.out.println("ALCHEMY_NATIVE_ORDINARY fourSeals=true reward="+count+" quality="+quality+" replayRejected=true wrongHeatNoDebit=true customProtected=true");
                    supply(player,Items.FLINT,Items.IRON_INGOT,Items.STICK);
                    must(start(player)==1,"failed to start failure fixture");
                    for(int i=0;i<3;i++){var b=batch(player);must(b!=null,"vent failure occurred prematurely");step(player,key(b),2);}
                    must(batch(player)==null && itemCount(player,"chups")==0&&regular.level.getBlockState(regular.pos).is(Blocks.CAULDRON),"over-cooled batch did not fail cleanly");
                    refill(regular);
                    supply(player,Items.GLASS_BOTTLE,Items.CLAY_BALL,Items.BONE_MEAL);
                    must(start(player)==1,"fallback start failed");complete(player,false);
                    must(itemCount(player,"zhuzevo")==1,"bad mix did not yield in-game fallback");
                    System.out.println("ALCHEMY_NATIVE_FAILURE noRewardOnVentFailure=true wrongMixOutput=true");
                    refereeStation(server);
                    publishWhileBrewing(server);
                    stage=3;
                }
                case 3 -> {
                    if(server.getTickCount()-reloadAt<3)return;
                    checkRefresh();
                    targetNether=server.getLevel(Level.NETHER);must(targetNether!=null,"Nether level unavailable");
                    targetNether.getChunk(0,0); netherAt=server.getTickCount();stage=1;
                }
                case 1 -> {if(server.getTickCount()-netherAt<15)return;
                    soul=bench(targetNether,new BlockPos(5,80,7),true);
                    other=join(server,"AlchemyTestB",soul);
                    supply(other,Items.GOLD_INGOT,Items.PAPER,Items.REDSTONE);
                    must(start(other)==1,"soul recipe failed to start");
                    var b=batch(other);must(b!=null && (Boolean)value(b,"nether"),"soul mode did not recognize the restricted bench");
                    complete(other,false);
                    must(itemCount(other,"ashveil")>=1,"soul bench awarded no synthetic result");
                    System.out.println("ALCHEMY_NATIVE_SOUL netherOnly=true soulBed=true fourSeals=true validReward=true");
                    look(player,regular);refill(regular);
                    supply(player,Items.FLINT,Items.IRON_INGOT,Items.STICK);
                    must(start(player)==1&&batch(player)!=null,"could not start timer check");
                    expiryStarted=server.getTickCount();stage=2;
                }
                case 2 -> {if(batch(player)!=null){must(server.getTickCount()-expiryStarted<=430,"expired batch never retired");return;}
                    must(server.getTickCount()-expiryStarted>=400,"batch expired too soon");
                    must(player.getInventory().getItem(0).getCount()==2 && itemCount(player,"chups")==0,"expiry refunded or rewarded an unfinished batch");
                    must(regular.level.getBlockState(regular.pos).is(Blocks.WATER_CAULDRON),"expiry unexpectedly changed a vanilla block");
                    look(player,regular);
                    must(start(player)==1&&batch(player)!=null,"orders stranded after expiry");
                    System.out.println("ALCHEMY_NATIVE_PASS gameplay=bothModes finishReplayProtected=true failure=true realExpiry=true restart=true noProductionCatalog=true");
                    stage=99;server.halt(false);
                }
            }
        }catch(Throwable failure){failure.printStackTrace();stage=99;server.halt(false);}
    }
}
