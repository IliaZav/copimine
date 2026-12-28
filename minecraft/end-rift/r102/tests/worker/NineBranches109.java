package me.copimine.fabric.brew;
import java.util.*;import java.nio.file.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;import net.minecraft.core.component.DataComponents;import net.minecraft.server.level.*;import net.minecraft.world.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.animal.golem.*;import net.minecraft.world.item.*;import net.minecraft.world.level.block.*;
/** Nine actual water cauldrons, two independent barrel cabinets, three individually bound workers; follows the paid batch across cold boot. */
public class NineBranches109 extends ForkCapacity107 implements DedicatedServerModInitializer{
 final BlockPos src=v.north(2),dest=v.north(3);final List<UUID> workers=new ArrayList<>();Set<BlockPos> worked=new HashSet<>();Set<UUID> hands=new HashSet<>();int manual,prepared;boolean split;
 static int volume(BrewLabModule.Still s){return s.active?(s.portions-1)*s.yieldCap+BrewLabModule.completedUnits(s):0;}
 static int inv(Container c,long id){int n=0;if(c==null)return 0;for(int j=0;j<c.getContainerSize();j++)n+=one(c.getItem(j),id);return n;}
 static int one(ItemStack it,long id){var d=it.get(DataComponents.CUSTOM_DATA);if(d==null)return 0;var t=d.copyTag();return t.getLongOr("cm_brew_timestamp",0)==id&&t.getStringOr("cm_brew_id","").equals("kola")?it.getCount():0;}
 int actual(ServerLevel w,BrewLabModule.Still s){int got=inv(p.getInventory(),serial)+inv((Container)w.getBlockEntity(dest),serial);
   for(var id:workers){var a=BrewLabModule.instance().golemManager().workerState(id);if(a!=null){got+=one(a.carry,serial);if(a.task.toString().equals("COLLECT_BARREL")&&a.phase.toString().contains("DO_WORK")){worked.add(a.workPos);hands.add(id);}}}return got;}
 void finish(ServerLevel w,String why){stopped=true;System.out.println("NINE109_"+why+" boot="+boot+" stamp="+serial+" issues="+errs+" work="+worked+" people="+hands.size()+" tick="+n);w.getServer().halt(false);}
 @Override public void onInitializeServer(){boot=Integer.parseInt(System.getenv("COPIMINE_COLD_BOOT"));ServerTickEvents.END_SERVER_TICK.register(serv->{if(stopped)return;try{var w=serv.overworld();n++;
  if(n==1){for(int x=8;x<=10;x++)for(int z=8;z<=10;z++)w.setChunkForced(x,z,true);p=MatrixHeadless.connect(serv,"Nine109Builder",v);serv.getCommands().performPrefixedCommand(serv.createCommandSourceStack(),"tick rate 115");
   if(boot==1){setup(w);b(w,press,"air");b(w,tr,"barrel");b(w,tr.south(),"chiseled_copper");
    for(int[] d:new int[][]{{0,1},{0,2},{0,3},{1,1},{1,2},{-1,1},{-1,2},{-1,3}})FactoryBatchMatrix.set(w,v.offset(d[0],0,d[1]),Blocks.WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL,3));
    b(w,src,"chest");b(w,dest,"copper_chest");
   }else{var rows=Files.readAllLines(Path.of("nine109.txt"));serial=Long.parseLong(rows.getFirst());for(var item:rows.subList(1,rows.size()))workers.add(UUID.fromString(item));}return;}
  if(boot==1&&n==7)click(w,v,"iron_ingot",true);var s=BrewLabModule.instance().stillAt(v);if(s==null){if(n==160){fail("bank missing");finish(w,"BLOCKED");}return;}
  if(boot==1){if(n==20){turn(w,rel);turn(w,bl);turn(w,tl);click(w,v.below(),"coal_block",false);if(s.topo.vatCount()!=9)fail("expected nine "+s.topo.vatCount());}
   if(n>=36&&n<=51&&(n-36)%5==0)click(w,v,CapacityMatrix.ING[(n-36)/5],false);
   if(n>=70&&n<=105&&(n-70)%5==0){p.getInventory().clearContent();for(int k=0;k<4;k++)p.getInventory().setItem(k+1,FactoryBatchMatrix.item(CapacityMatrix.ING[k]));int before=s.portions;click(w,v,"stick",true);if(s.portions!=before+1)fail("four-key extra payment failed "+before);for(var k:CapacityMatrix.ING)if(p.getInventory().countItem(FactoryBatchMatrix.item(k).getItem())!=0)fail("key not debited "+k);}
   if(n==115){serial=s.batchTimestamp;prepared=s.portions*s.yieldCap;if(prepared!=27)fail("budget "+prepared);System.out.println("NINE109_PAID units="+prepared+" vats="+s.topo.vatCount()+" receipt="+serial);}
   if(n==130){for(int i=0;i<3;i++){var g=EntityTypes.COPPER_GOLEM.create(w,EntitySpawnReason.COMMAND);g.setPersistenceRequired();var a=i==0?br:i==1?tr:v;g.setPos(a.getX()+.5,a.getY(),a.getZ()+3.8);w.addFreshEntity(g);assign(w,g,src,dest);if(BrewContracts.read(g)!=null)workers.add(g.getUUID());else fail("binding denied signedRoot="+s.anchor()+" supplyAllowed="+BrewContracts.reachableChest(w,s.anchor(),src)+" exitAllowed="+BrewContracts.reachableChest(w,s.anchor(),dest));}if(workers.size()!=3)fail("missing contract");}
   if(n>200&&n%20==0&&s.active&&s.progress<1&&(s.heatCharge<.38f||s.fuelTicks<360))click(w,v.below(),"coal_block",false);
   int ea=s.branch.qty(s,br),wb=s.branch.qty(s,tr);if(ea+wb==8&&!split){split=true;when=n;System.out.println("NINE109_TWO_BRANCHES barrels="+ea+"+"+wb+" heldAtBoiler="+volume(s)+" workers="+workers.size());if(ea!=4||wb!=4||volume(s)+8!=27)fail("not held");turn(w,tl);}
   if(split&&n==when+80){click(w,s.atMachine(br),"glass_bottle",false);manual++;}if(split&&n==when+165){turn(w,tl);if(actual(w,s)+volume(s)+s.branch.qty(s,br)+s.branch.qty(s,tr)!=27)fail("closed branch lost inventory");
    var rows=new ArrayList<String>();rows.add(Long.toString(serial));for(var id:workers)rows.add(id.toString());Files.write(Path.of("nine109.txt"),rows);serv.getPlayerList().saveAll();finish(w,"SAVED");}
  }else{if(n==75){int recorded=actual(w,s)+volume(s)+s.branch.qty(s,br)+s.branch.qty(s,tr);System.out.println("NINE109_COLD accounted="+recorded+" src="+volume(s)+" branches="+s.branch.qty(s,br)+"+"+s.branch.qty(s,tr));if(recorded!=27)fail("cold ledger "+recorded);
    ((Container)w.getBlockEntity(src)).setItem(0,new ItemStack(Items.GLASS_BOTTLE,26));((Container)w.getBlockEntity(src)).setChanged();}
   if(n%20==0&&n>70){int given=actual(w,s),held=volume(s)+s.branch.qty(s,br)+s.branch.qty(s,tr);if(given+held!=27)fail("lost at runtime "+given+"+"+held);
     if(n%500==0)System.out.println("NINE109_DELIVERY held="+held+" output="+given+" ops="+worked+" hands="+hands);
     if(held==0&&inv((Container)w.getBlockEntity(dest),serial)+inv(p.getInventory(),serial)==27){System.out.println("NINE109_VERIFIED paid=27 physicalReceipts=27 workHatches="+worked);finish(w,"DONE");}}}
  if(n>(boot==1?8000:12000)){fail("timeout stage "+s.progress+" paid="+volume(s)+" barrels="+s.branch.qty(s,br)+"+"+s.branch.qty(s,tr)+" workers="+workers.size());finish(w,"TIMEOUT");}
 }catch(Throwable z){z.printStackTrace();fail(z.getClass().getName());finish(serv.overworld(),"ERROR");}});}}
