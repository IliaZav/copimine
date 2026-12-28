package me.copimine.fabric.brew;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;

/** Black-box settlement witness. Tests real inventories and the worker's normal walk, not simulated item delivery. */
public final class WorkerSettlement implements DedicatedServerModInitializer {
    private static final BlockPos VAT = new BlockPos(145, 85, 145);
    private static final BlockPos INPUT = VAT.west(2), OUTPUT = VAT.east(2);
    private final boolean press = "press".equals(System.getenv("MATRIX_SCENE"));
    private final boolean race = "race".equals(System.getenv("MATRIX_SCENE"));
    private int playerClaimed;
    private final List<String> defects = new ArrayList<>();
    private ServerPlayer player;
    private CopperGolem golem;
    private int tick, paidAt = -1, maxHits, cookedAt=-1;
    private long stamp;
    private String previousState="";
    private int packets;

    private static void require(boolean ok, String m) { if (!ok) throw new AssertionError(m); }
    private void check(boolean ok, String m) { if (!ok && !defects.contains(m)) defects.add(m); }
    private static void hitGolem(ServerLevel w, ServerPlayer p, CopperGolem g) {
        FactoryBatchMatrix.pose(w,p,g.blockPosition());p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_INGOT));
        p.setShiftKeyDown(true);UseEntityCallback.EVENT.invoker().interact(p,w,InteractionHand.MAIN_HAND,g,null);p.setShiftKeyDown(false);
    }
    private static void use(ServerLevel w,ServerPlayer p,BlockPos a,String id,boolean sneak){CapacityMatrix.use(w,p,a,id,sneak);}
    private void setup(ServerLevel w) {
        for (int x=8;x<=10;x++) for (int z=8;z<=10;z++) w.setChunkForced(x,z,true);
        for (int x=-6;x<=6;x++) for (int z=-6;z<=6;z++) w.setBlock(VAT.offset(x,-1,z),Blocks.STONE_BRICKS.defaultBlockState(),2);
        CapacityMatrix.lay(w,VAT,"campfire",1);
        // Independent receipt stores, both on direct axes; no vanilla sorting or chest sharing.
        for (var pos:List.of(INPUT,OUTPUT)) w.setBlock(pos,Blocks.CHEST.defaultBlockState(),2);
        if (press) {w.setBlock(VAT.west(),Blocks.IRON_TRAPDOOR.defaultBlockState(),2);w.setBlock(VAT.south(2),Blocks.ANVIL.defaultBlockState(),2);}
        var c=(Container)w.getBlockEntity(INPUT);c.setItem(0,new ItemStack(Items.GLASS_BOTTLE,4));c.setChanged();
        var outcome=(Container)w.getBlockEntity(OUTPUT);outcome.setItem(26,new ItemStack(Items.EMERALD,1));outcome.setChanged();
        golem=EntityTypes.COPPER_GOLEM.create(w,EntitySpawnReason.COMMAND);require(golem!=null,"create golem");golem.snapTo(VAT.getX()+.5,VAT.getY(),VAT.getZ()-2.5,0,0);golem.setPersistenceRequired();require(w.addFreshEntity(golem),"spawn golem");
        for (int n:new int[]{1,34,38,62,70}) {var b=new RegistryFriendlyByteBuf(Unpooled.buffer(),w.registryAccess());try{var f=new BrewWork(golem.getId(),BrewWork.STIR,VAT,100,n,0x93afca);BrewWork.CODEC.encode(b,f);var r=BrewWork.CODEC.decode(b);check(f.equals(r),"cue "+n+" decoded as "+r.length());packets++;} finally {b.release();}}
    }
    private void fixture(ServerLevel w,int n) {
        var lab=BrewLabModule.instance();if(n==0){setup(w);return;}
        if(n==1){use(w,player,VAT,"iron_ingot",true);require(lab.stillAt(VAT)!=null&&lab.stillAt(VAT).commissioned,"commissioning");return;}
        var s=lab.stillAt(VAT);
        if(n==2){use(w,player,VAT.below(),"coal_block",false);require(s.fuelTicks>0,"paid coal");return;}
        if(n==3){if(!s.valveOpen){var x=s.topo.valvePos();use(w,player,x,"air",false);if(!s.valveOpen&&w.getBlockState(x).getBlock() instanceof LeverBlock l)l.pull(w.getBlockState(x),w,x,player);}return;}
        if(n>=4&&n<=7){use(w,player,VAT,CapacityMatrix.ING[n-4],false);return;}
        if(n==8){require(s.recipeId.equals("kola")&&s.yieldCap==3,"recipe and paid yield: "+s.recipeId+"/"+s.yieldCap);require(press?(s.topo.powderPos()!=null&&s.topo.pressPos()!=null):s.topo.barrelPos()==null&&s.topo.powderPos()==null,"unexpected routing");stamp=s.batchTimestamp;paidAt=tick;hitGolem(w,player,golem);return;}
        if(n==9){use(w,player,VAT,"iron_ingot",true);return;}
        if(n==10){use(w,player,INPUT,"iron_ingot",true);return;}
        if(n==11){use(w,player,OUTPUT,"iron_ingot",true);return;}
        if(n==12){hitGolem(w,player,golem);var a=BrewContracts.read(golem);require(a!=null&&a.input()==INPUT.asLong()&&a.output()==OUTPUT.asLong(),"binding through player input");player.teleportTo(w,VAT.getX()+3,VAT.getY(),VAT.getZ()+4,Set.of(),140,10,true);System.out.println("WORKER_BIND paid=1 separate_chests=true mode="+(press?"press":"vat"));}
    }
    private int count(Container c,String form) {int n=0;for(int i=0;i<c.getContainerSize();i++){ItemStack it=c.getItem(i);var data=it.get(DataComponents.CUSTOM_DATA);if(data==null)continue;var tag=data.copyTag();if(!tag.getStringOr("cm_brew_id","").equals("kola"))continue;check(tag.getLongOr("cm_brew_timestamp",-2)==stamp,"batch identity changed");if(form.equals(tag.getStringOr("cm_brew_form","")))n+=it.getCount();}return n;}
    private int inspect(ServerLevel w){var s=BrewLabModule.instance().stillAt(VAT);var state=BrewLabModule.instance().golemManager().workerState(golem.getUUID());var cin=(Container)w.getBlockEntity(INPUT);var out=(Container)w.getBlockEntity(OUTPUT);maxHits=Math.max(maxHits,s.pressHits);if(cookedAt<0&&(s.progress>=1||s.powderFill>0||!s.active))cookedAt=tick;int n=count(out,press?"таблетка":"настойка");String track=state==null?"none":state.task+"/"+state.phase;if(!track.equals(previousState)||tick%250==0){System.out.println("WORKER_STATE tick="+tick+" task="+track+" xyz="+golem.position()+" grounded="+golem.onGround()+" nav="+(golem.getNavigation().getPath()==null?"none":golem.getNavigation().getPath().getTarget())+" wanted="+(state==null?"-":state.workPos)+" suspended="+(state==null?"-":state.suspended)+" state="+s.progress+" qty="+s.pendingUnits+" fill="+s.powderFill+" hits="+s.pressHits+" receipts="+n);previousState=track;}
        if (race && playerClaimed==0 && n==2 && s.pendingUnits==1 && state!=null
            && state.phase==BrewGolemManager.Phase.DO_WORK && state.task.name().equals("COLLECT_VAT")) {
            use(w,player,VAT,"glass_bottle",false);
            playerClaimed=count(player.getInventory(),"настойка");
            player.teleportTo(w,VAT.getX()+3,VAT.getY(),VAT.getZ()+4,Set.of(),140,10,true);
        }
        require(out.getItem(26).is(Items.EMERALD),"foreign item moved");check(count(cin,press?"таблетка":"настойка")==0,"receipts in input");return n;}
    private void finish(ServerLevel w,int n){var a=(Container)w.getBlockEntity(INPUT);int remain=a.countItem(Items.GLASS_BOTTLE);check(n+playerClaimed==3,"expected 3 paid outputs actual="+(n+playerClaimed));check(remain==(press?4:race?2:1),"wrong bottle ledger="+remain);if(race){check(playerClaimed==1&&n==2,"raced final unit duplicated or lost");check(((Container)w.getBlockEntity(OUTPUT)).countItem(Items.GLASS_BOTTLE)==0,"unused input moved to output");}if(press)check(maxHits>=2,"press not struck three times");System.out.println("WORKER_SETTLE mode="+(press?"press":race?"race":"vat")+" receipts="+n+" manual="+playerClaimed+" bottles="+remain+" codecCases="+packets+" paidAt="+paidAt+" cookedAt="+cookedAt+" defects="+defects);}
    @Override public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(server->{try{var w=server.overworld();if(tick++==0){player=MatrixHeadless.connect(server,"FactoryReview",VAT);server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 120");}if(tick<=65&&tick%5==1)fixture(w,(tick-1)/5);if(tick<66)return;int n=inspect(w);if(n>=3||(race&&playerClaimed==1&&n==2&&((Container)w.getBlockEntity(INPUT)).countItem(Items.GLASS_BOTTLE)==2)||tick>3400||(cookedAt>0&&tick-cookedAt>1300)){finish(w,n);server.halt(false);}}catch(Throwable t){t.printStackTrace();System.out.println("WORKER_WITNESS_FAILURE "+t.getMessage());server.halt(false);}});}
}
