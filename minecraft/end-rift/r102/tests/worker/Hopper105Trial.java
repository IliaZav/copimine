package me.copimine.fabric.brew;
import java.util.*;import java.nio.file.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;import net.minecraft.core.component.DataComponents;import net.minecraft.server.level.*;import net.minecraft.world.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.animal.golem.*;import net.minecraft.world.item.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.properties.*;import net.minecraft.world.phys.AABB;
/** Two real dedicated-server processes, native hopper block entities and Survival use events.
 * Phase 1 stops the server with an unpaid bottle and a paid, completed batch blocked by full output.
 * Phase 2 must recover the same three units once, through an unblocked hopper and a simultaneous hand claim. */
public class Hopper105Trial extends Plumbing104Trial implements DedicatedServerModInitializer{
 BlockPos feed=v.south(2), wrong=v.north().west(), decoy=v.north(3),glassIn=br.east(2),metalFloor=br.east().below(),drain=metalFloor.below();
 int n,boot;boolean stopped,hand;long actual;Set<String> errs=new LinkedHashSet<>();List<UUID> ids=new ArrayList<>();Path saved=Path.of("hopper105-paid.fixture");
 void check(boolean b,String m){if(!b&&errs.add(m))System.out.println("HOP105_FAIL "+m);}
 Container iv(ServerLevel w,BlockPos a){return (Container)w.getBlockEntity(a);}
 void hop(ServerLevel w,BlockPos a,Direction d){w.setBlockAndUpdate(a,Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING,d));}
 void testSetup(ServerLevel w){super.setup(w);b(w,br.south(2),"air");b(w,tr.south(2),"air");b(w,back,"chiseled_copper");b(w,br.east(),"waxed_chiseled_copper");b(w,metalFloor,"copper_grate");b(w,drain,"air");hop(w,drain,Direction.EAST);hop(w,glassIn,Direction.WEST);hop(w,feed,Direction.NORTH);
     hop(w,wrong,Direction.WEST);b(w,decoy,"copper_block");b(w,tr.east(),"cut_copper");hop(w,tr.east(2),Direction.WEST);iv(w,tr.east(2)).setItem(1,new ItemStack(Items.EMERALD));hop(w,decoy.below(),Direction.EAST);iv(w,decoy.below()).setItem(1,new ItemStack(Items.DIAMOND));iv(w,wrong).setItem(0,new ItemStack(Items.SUGAR));
     for(int i=0;i<5;i++)iv(w,drain).setItem(i,new ItemStack(Items.COBBLESTONE,64));iv(w,glassIn).setItem(0,new ItemStack(Items.GLASS_BOTTLE,3));iv(w,glassIn).setChanged();
 }
 int count(Container c,String key,long ts){int sum=0;for(int i=0;i<c.getContainerSize();i++){var a=c.getItem(i);var d=a.get(DataComponents.CUSTOM_DATA);if(d!=null&&d.copyTag().getLongOr("cm_brew_timestamp",0)==ts&&d.copyTag().getStringOr("cm_brew_id","").equals(key))sum+=a.getCount();}return sum;}
 void close(ServerLevel w,String stage){System.out.println("HOP105_"+stage+" boot="+boot+" stamp="+actual+" ticks="+n+" issues="+errs);w.getServer().halt(false);}
 public void onInitializeServer(){boot=Integer.parseInt(System.getenv("COPIMINE_COLD_BOOT"));ServerTickEvents.END_SERVER_TICK.register(serv->{try{var w=serv.overworld();n++;
   if(n==1){for(int cx=8;cx<=10;cx++)for(int cz=8;cz<=10;cz++)w.setChunkForced(cx,cz,true);p=MatrixHeadless.connect(serv,"HopperBuilder",v);serv.getCommands().performPrefixedCommand(serv.createCommandSourceStack(),"tick rate 100");if(boot==1)testSetup(w);else{var l=Files.readAllLines(saved);actual=Long.parseLong(l.getFirst());for(String s:l.subList(1,l.size()))ids.add(UUID.fromString(s));}return;}
   if(n==5&&boot==1)click(w,v,"iron_ingot",true);var s=BrewLabModule.instance().stillAt(v);if(n<15)return;if(s==null){if(n==250){check(false,"missing commissioned bank after cold boot");close(w,"END");}return;}
   if(boot==1){
    if(n==22){check(s.hopperPorts.stream().anyMatch(x->x.input()&&x.hopper().equals(feed)),"input not recognized "+s.hopperPorts);check(s.hopperPorts.stream().anyMatch(x->!x.input()&&x.hopper().equals(drain)),"drain not recognized "+s.hopperPorts);check(s.hopperPorts.stream().noneMatch(x->x.hopper().equals(wrong)||x.hopper().equals(decoy.below())||x.hopper().equals(tr.east(2))),"foreign hopper captured");
      var stock=iv(w,feed);stock.setItem(0,new ItemStack(Items.COAL_BLOCK));for(int i=0;i<3;i++)stock.setItem(1+i,FactoryBatchMatrix.item(CapacityMatrix.ING[i]));stock.setItem(4,new ItemStack(Items.FEATHER));stock.setChanged();}
    if(n>=36&&s.ingredientKeys.size()==3&&!hand){click(w,v,CapacityMatrix.ING[3],false);hand=true;toggle(w,rel);actual=s.batchTimestamp;}
    if(n==120){for(int i=0;i<4;i++){var g=EntityTypes.COPPER_GOLEM.create(w,EntitySpawnReason.COMMAND);g.setPersistenceRequired();g.setPos(v.getX()-1-i*.4,v.getY(),v.getZ()+2.3);w.addFreshEntity(g);crew.add(g);
          // Three golems share two explicitly empty storage chests; hopper pay/settlement is concurrent.
          assign(w,g,v.south(3),v.west(2).south(3));if(BrewContracts.read(g)!=null)ids.add(g.getUUID());}
      check(ids.size()==3&&BrewContracts.read(crew.get(3))==null,"three seats plus rejection (claimed "+ids.size()+")");}
    if(n>200&&n%30==0&&s.barrelFill>=.749f&&actual>0){check(Math.round(s.barrelFill*4)==3&&s.barrelStamp==actual,"full output lost credit");check(iv(w,glassIn).getItem(0).getCount()==3,"debited empties while output full");check(iv(w,feed).getItem(4).is(Items.FEATHER),"accepted invalid item");
       check(iv(w,wrong).getItem(0).is(Items.SUGAR)&&iv(w,decoy.below()).getItem(1).is(Items.DIAMOND)&&iv(w,tr.east(2)).getItem(1).is(Items.EMERALD),"foreign item changed");
       var lines=new ArrayList<String>();lines.add(""+actual);ids.forEach(x->lines.add(x.toString()));Files.write(saved,lines);close(w,"PAID_HELD");return;}
   }else{
     if(n==50){check(s.barrelStamp==actual&&Math.round(s.barrelFill*4)==3,"cold batch mismatched "+s.barrelStamp+"/"+s.barrelFill);long retained=0;for(var id:ids){var ent=w.getEntity(id);if(ent instanceof CopperGolem gg&&BrewContracts.check(BrewContracts.read(gg),w,s).isEmpty())retained++;}check(retained==3,"cold crew count="+retained);check(iv(w,glassIn).getItem(0).getCount()==3,"cold tare lost");
       // Redstone lock at the VISIBLE normal hopper. Unlock only after clearing the destination.
       w.setBlockAndUpdate(drain.west(),Blocks.REDSTONE_BLOCK.defaultBlockState());iv(w,drain).setItem(2,ItemStack.EMPTY);iv(w,drain).setChanged();}
     if(n==90){check(s.barrelFill>=.749f&&count(iv(w,drain),"kola",actual)==0,"redstone lock leaked");w.setBlockAndUpdate(drain.west(),Blocks.AIR.defaultBlockState());}
     if(n==95)click(w,s.atMachine(br),"glass_bottle",false);
     if(n==160){int out=count(iv(w,drain),"kola",actual),inHand=count(p.getInventory(),"kola",actual),empty=0;for(int i=0;i<5;i++){var st=iv(w,glassIn).getItem(i);if(st.is(Items.GLASS_BOTTLE))empty+=st.getCount();}
       check(out+inHand==3&&s.barrelFill<=.001f&&out>0&&inHand>0,"handoff "+out+"+"+inHand+" rem="+s.barrelFill);check(empty==3-out,"input bottle delta="+empty+" vs "+(3-out));System.out.println("HOP105_LEDGER paid=3 throughHopper="+out+" hand="+inHand+" unspentBottles="+empty+" persistentCrew="+ids.size());close(w,"END");return;}
   }
   if(n>4200){check(false,"timeout, active="+s.active+" progress="+s.progress+" paid="+s.barrelFill+" tare="+iv(w,glassIn).getItem(0)+" ports="+s.hopperPorts+" keys="+s.ingredientKeys);close(w,"END");}
 }catch(Throwable z){z.printStackTrace();check(false,"exception");close(serv.overworld(),"END");}});}
}
