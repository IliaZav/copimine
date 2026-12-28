package me.copimine.fabric.brew;
import java.util.*;import java.nio.file.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.*;import net.minecraft.world.item.*;import net.minecraft.world.level.block.*;import net.minecraft.world.phys.*;
/** An actual T with a clamp on its north edge, not its east outlet and not on a casing. */
public class Inline110Trial extends ForkCapacity107 implements DedicatedServerModInitializer{
 final BlockPos tee=v.east(3),east=v.east(8),north=tee.north(6);int firstDone;int draws;long first;boolean second;
 InteractionResult knob(ServerLevel w,boolean install,boolean sneak){FactoryBatchMatrix.pose(w,p,tee);p.setShiftKeyDown(sneak);p.setItemInHand(InteractionHand.MAIN_HAND,install?new ItemStack(Items.LEVER):ItemStack.EMPTY);
  var hit=new BlockHitResult(Vec3.atCenterOf(tee).add(0,0,-.43),Direction.NORTH,tee,false);var val=UseBlockCallback.EVENT.invoker().interact(p,w,InteractionHand.MAIN_HAND,hit);p.setShiftKeyDown(false);return val;}
 void snap(BrewLabModule.Still s,String stage){System.out.println("EDGE110_"+stage+" manual="+s.inlineValves+" feeds="+s.circuit.rootFeeds(StillCircuit.node(s.topo,east))+"/"+s.circuit.rootFeeds(StillCircuit.node(s.topo,north))+" relief="+s.valveOpen+" east/north="+s.branch.qty(s,east)+"/"+s.branch.qty(s,north));}
 void end(ServerLevel w,String stage){stopped=true;System.out.println("EDGE110_"+stage+" boot="+boot+" issues="+errs+" tick="+n);w.getServer().halt(false);}
 @Override public void onInitializeServer(){boot=Integer.parseInt(System.getenv("COPIMINE_COLD_BOOT"));ServerTickEvents.END_SERVER_TICK.register(serv->{if(stopped)return;try{var w=serv.overworld();n++;
  if(n==1){for(int x=8;x<=10;x++)for(int z=8;z<=10;z++)w.setChunkForced(x,z,true);p=MatrixHeadless.connect(serv,"Axis110Builder",v);serv.getCommands().performPrefixedCommand(serv.createCommandSourceStack(),"tick rate 115");
   if(boot==1){for(int x=-2;x<=11;x++)for(int z=-8;z<4;z++)b(w,v.offset(x,-1,z),"stone_bricks");CapacityMatrix.lay(w,v,"campfire",1);
    for(int k=1;k<8;k++)b(w,v.east(k),"lightning_rod");for(int k=1;k<6;k++)b(w,tee.north(k),"lightning_rod");
    shell(w,east);shell(w,north);b(w,east,"barrel");b(w,north,"barrel");}else serial=Long.parseLong(Files.readString(Path.of("edge110.txt")).trim());return;}
  if(boot==1&&n==7)click(w,v,"iron_ingot",true);var s=BrewLabModule.instance().stillAt(v);if(s==null){if(n==180){fail("bank absent");end(w,"BLOCKED");}return;}
  if(boot==1){
   if(n==22){turn(w,rel);click(w,v.below(),"coal_block",false);var was=s.valveOpen;var r=knob(w,true,true);if(r!=InteractionResult.SUCCESS||!p.getMainHandItem().isEmpty()||!s.inlineValves.containsKey(tee)||s.inlineValves.get(tee).edge()!=Direction.NORTH)fail("installation did not consume/choose north "+r);if(was!=s.valveOpen)fail("relief moved at fit");snap(s,"INSTALLED");}
   if(n>=36&&n<=51&&(n-36)%5==0){click(w,v,CapacityMatrix.ING[(n-36)/5],false);if(n==51)first=s.batchTimestamp;}
   int a=s.branch.qty(s,east),b=s.branch.qty(s,north);if(firstDone==0&&a+b==3){if(Math.min(a,b)!=1||Math.max(a,b)!=2)fail("paid split "+a+"+"+b);firstDone=n;snap(s,"PAID_OPEN");}
   if(firstDone>0){int k=n-firstDone;if(k==10||k==20||k==30){var q=s.branch.qty(s,east)>0?east:north;click(w,s.atMachine(q),"glass_bottle",false);draws++;}
    if(k==48){boolean before=s.valveOpen;knob(w,false,false);if(s.valveOpen!=before||s.circuit.rootFeeds(StillCircuit.node(s.topo,north))||!s.circuit.rootFeeds(StillCircuit.node(s.topo,east)))fail("closed entire T/relief");snap(s,"EDGE_ONLY");}
    if(k==52)turn(w,rel);if(k==62){if(s.circuit.rootFeeds(StillCircuit.node(s.topo,north))||!s.circuit.rootFeeds(StillCircuit.node(s.topo,east)))fail("relief altered edge");turn(w,rel);}
    if(k==80){click(w,v,"water_bucket",false);click(w,v.below(),"coal_block",false);}
    if(k>=100&&k<=115&&(k-100)%5==0){click(w,v,CapacityMatrix.ING[(k-100)/5],false);if(k==115){serial=s.batchTimestamp;second=true;if(serial<=0||serial==first)fail("second paid recipe");}}
    if(second&&a+b==3){if(a!=3||b!=0)fail("new charge entered closed north "+a+"+"+b);snap(s,"PAID_CLOSED");Files.writeString(Path.of("edge110.txt"),""+serial);serv.getPlayerList().saveAll();end(w,"SAVED");}}
  }else if(n==70){snap(s,"REBOOT");if(!s.inlineValves.containsKey(tee)||s.inlineValves.get(tee).open()||s.branch.qty(s,east)!=3||s.branch.qty(s,north)!=0||s.circuit.rootFeeds(StillCircuit.node(s.topo,north)))fail("reboot changed valve/batch");}
   else if(n==80){knob(w,false,false);if(!s.circuit.rootFeeds(StillCircuit.node(s.topo,north)))fail("reopen failed");}
   else if(n==90){b(w,tee.south().below(),"stone_bricks");b(w,tee.south(2).below(),"stone_bricks");w.setBlockAndUpdate(tee.south(),Blocks.REPEATER.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,Direction.SOUTH));w.setBlockAndUpdate(tee.south(2),Blocks.REDSTONE_BLOCK.defaultBlockState());}
   else if(n==140){if(!FactoryFittings.driven(w,tee,null)||s.circuit.rootFeeds(StillCircuit.node(s.topo,north))||!s.circuit.rootFeeds(StillCircuit.node(s.topo,east)))fail("external signal closed wrong branches");System.out.println("EDGE110_SIGNAL powered="+FactoryFittings.driven(w,tee,null)+" physical="+w.getBlockState(tee.south()));snap(s,"PHYSICAL_REPEATER_SHUT");w.setBlockAndUpdate(tee.south(2),Blocks.AIR.defaultBlockState());}
   else if(n==190){if(FactoryFittings.driven(w,tee,null)||!s.circuit.rootFeeds(StillCircuit.node(s.topo,north)))fail("lost saved manual state after external signal");snap(s,"PHYSICAL_REPEATER_RELEASED");}
   else if(n==200){knob(w,false,true);if(p.getInventory().countItem(Items.LEVER)!=1||s.inlineValves.containsKey(tee))fail("no one-time refund");}
   else if(n==210){if(s.branch.qty(s,east)!=3)fail("uninstall altered paid inventory");end(w,"DONE");}
  if(n>8500){fail("timeout "+s.boundsProblem+" first="+first+" done="+firstDone+" second="+second+" units="+s.portions+" recipe="+s.recipeId);end(w,"TIMEOUT");}
 }catch(Throwable ex){ex.printStackTrace();fail(ex.toString());end(serv.overworld(),"ERROR");}});}}
