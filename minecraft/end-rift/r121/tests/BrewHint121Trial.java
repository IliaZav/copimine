package me.copimine.fabric.brew;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.*;

/** Real paid recipe and physical modules. Inspect/blocked press must not debit or manufacture items. */
public final class BrewHint121Trial extends Plumbing104Trial implements DedicatedServerModInitializer {
    final String[] ingredients={"slime_block","chorus_fruit","turtle_scute","emerald"};
    final BlockPos tray=v.west(6),a=tray.north(6),b=tray.south(6);
    int n,nextAction,stage;long paid;BlockPos extra;int baselineOutputs;boolean stop;
    static void req(boolean value,String what){if(!value)throw new AssertionError(what);}
    static String lastHint(ServerPlayer p,String contains){String last="";var c=MatrixHeadless.CHANNELS.get(p.getUUID());
      c.runPendingTasks();c.flushOutbound();for(Object o:c.outboundMessages()){
        String s=o instanceof ClientboundSetActionBarTextPacket a?a.text().getString():o instanceof ClientboundSystemChatPacket a&&a.overlay()?a.content().getString():"";
        if(s.contains(contains))last=s;
      }return last;
    }
    void start(ServerLevel w){for(int x=7;x<11;x++)for(int z=7;z<11;z++)w.setChunkForced(x,z,true);
      for(int x=-10;x<5;x++)for(int z=-10;z<11;z++)b(w,v.offset(x,-1,z),"stone_bricks");CapacityMatrix.lay(w,v,"campfire",1);}
    BlockPos hopper(BlockPos pos){return pos.east().below(2);}
    Container inventory(ServerLevel w,BlockPos pos){return (Container)w.getBlockEntity(hopper(pos));}
    void modules(ServerLevel w){
      for(int i=1;i<6;i++){b(w,v.west(i),"lightning_rod");b(w,tray.north(i),"lightning_rod");b(w,tray.south(i),"lightning_rod");}
      shell(w,tray);shell(w,a);shell(w,b);b(w,tray,"smooth_quartz_slab");b(w,tray.north(),"waxed_cut_copper");b(w,a,"anvil");b(w,b,"anvil");b(w,b.north(),"waxed_cut_copper");
      for(BlockPos p:List.of(a,b)){b(w,p.east().below(),"copper_grate");w.setBlockAndUpdate(hopper(p),Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,Direction.EAST));for(int i=0;i<5;i++)inventory(w,p).setItem(i,new ItemStack(Items.COBBLESTONE,64));inventory(w,p).setChanged();}
    }
    int receipts(Container c){int v=0;for(int i=0;i<c.getContainerSize();i++){var it=c.getItem(i);var d=it.get(DataComponents.CUSTOM_DATA);if(d!=null&&d.copyTag().getLongOr("cm_brew_timestamp",0)==paid){req(d.copyTag().getStringOr("cm_brew_id","").equals("girion"),"wrong batch");v+=it.getCount();}}return v;}
    int total(ServerLevel w){return receipts(p.getInventory())+receipts(inventory(w,a))+receipts(inventory(w,b));}
    public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(serv->{if(stop)return;try{
      var w=serv.overworld();n++;
      if(n==1){p=MatrixHeadless.connect(serv,"Hint121Builder",v);serv.getCommands().performPrefixedCommand(serv.createCommandSourceStack(),"tick rate 115");start(w);return;}
      if(n==7)click(w,v,"iron_ingot",true);var s=BrewLabModule.instance().stillAt(v);if(n<15)return;req(s!=null,"commissioned");
      if(n==22){click(w,v.below(),"coal_block",false);if(!s.valveOpen)toggle(w,s.topo.valvePos());}
      if(n>=36&&n<=51&&(n-36)%5==0){var rem=CapacityMatrix.use(w,p,v,ingredients[(n-36)/5],false);req(rem.isEmpty(),"paid ingredient not consumed");if(n==51){paid=s.batchTimestamp;req(paid>0&&"girion".equals(s.recipeId)&&s.yieldCap==3,"paid tablet recipe");}}
      if(stage==0&&paid>0&&s.progress>=1){int count=s.pendingUnits;var ing=List.copyOf(s.ingredientKeys);var hint=BrewLabModule.inspect(s,v);
        req(hint.contains("выпариватель")&&hint.contains("пресс")&&!hint.contains("бутылкой")&&!hint.contains("сушилк"),"wrong unsupported route hint: "+hint);
        click(w,v,"air",true);req(!lastHint(p,"выпариватель").isEmpty(),"route hint not delivered to client");
        req(s.pendingUnits==count&&s.ingredientKeys.equals(ing)&&s.batchTimestamp==paid&&receipts(p.getInventory())==0,"inspection changed paid batch");
        System.out.println("R121_BREW_ROUTE_NATIVE PASS pending="+count+" noItemCreated=true correctModuleHint=true");
        modules(w);stage=1;nextAction=n+35;
      }
      if(stage==1&&n>=nextAction){
        req(s.boundsProblem==null,"module topology "+s.boundsProblem);var nodes=StillCircuit.nodes(s.topo);var press=nodes.entrySet().stream().filter(e->e.getKey()>=8&&s.branch.kind(s,e.getValue())==4).findFirst();
        if(press.isPresent()){extra=press.get().getValue();if(s.branch.qty(s,extra)>0){req(s.hopperPorts.stream().anyMatch(x->!x.input()&&x.role()==press.get().getKey()&&x.hopper().equals(hopper(extra))),"bound physical overflow hopper");req(total(w)==0,"product before press");System.out.println("R121_BREW_EXTRA_PRESS_READY role="+press.get().getKey()+" qty="+s.branch.qty(s,extra));stage=2;nextAction=n+12;}}
      }
      if(stage>=2&&stage<=4&&n>=nextAction){var slot=s.branch.slots.get(extra);req(slot!=null&&slot.qty==1,"paid press slot absent");int before=slot.hits;int qty=slot.qty;int products=total(w);
        click(w,s.atMachine(extra),"air",false);String hint=stage==4?lastHint(p,"Выход пресса заполнен"):lastHint(p,"/3");
        req(!hint.isEmpty(),"no native press hint stage "+stage);
        if(stage==4){req(slot.hits==before&&slot.qty==qty&&total(w)==products&&inventory(w,extra).countItem(Items.COBBLESTONE)==320,"blocked press mutated paid inventory");System.out.println("R121_BREW_BLOCKED_PRESS PASS hits="+slot.hits+" receiptDelta=0 hopperUnchanged=true");for(var k:List.of(a,b)){inventory(w,k).setItem(0,ItemStack.EMPTY);inventory(w,k).setChanged();}}
        else req(slot.hits==before+1&&total(w)==products,"press animation created premature item");stage++;nextAction=n+12;
      }
      if(stage==5&&n>=nextAction){click(w,s.atMachine(extra),"air",false);req(total(w)==1,"third press after free output did not settle once");stage=6;nextAction=n+12;}
      if(stage==6&&n>=nextAction){for(var at:List.of(a,b)){if(s.branch.qty(s,at)>0)click(w,s.atMachine(at),"air",false);}nextAction=n+12;
        if(total(w)>=3){req(total(w)==3&&s.branch.qty(s,a)==0&&s.branch.qty(s,b)==0&&s.branch.qty(s,tray)==0,"paid ledger duplicate or leftovers");System.out.println("R121_BREW_HINT_NATIVE PASS paid=3 receipts="+total(w)+" deniedNoDebit=true bothPresses=true");stop=true;serv.halt(false);}}
      if(n>5200)throw new AssertionError("timeout step="+stage+" progress="+s.progress+" output="+s.pendingUnits+" nodes="+StillCircuit.nodes(s.topo)+" press="+s.pressLoaded+" branches="+s.branch.readouts(s));
    }catch(Throwable failure){failure.printStackTrace();System.out.println("R121_BREW_HINT_NATIVE FAIL "+failure);stop=true;serv.halt(false);}});}
}
