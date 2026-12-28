package me.copimine.fabric.brew;
import java.util.*;import java.nio.file.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.*;import net.minecraft.world.entity.*;import net.minecraft.world.entity.animal.golem.*;import net.minecraft.world.item.*;import net.minecraft.world.level.block.*;
/** Server-only fixture: actual recipe -> evap -> press; native inventory filled with cobble, reserved paid batch.
 * Three individually bound workers remain in situ. Unlock one stack after cold load. Physical press clicks
 * compete with their strikes on the server thread. No direct writes to machine state. */
public class PressCold106 extends Hopper105Trial implements DedicatedServerModInitializer {
 final BlockPos panel=press.east().below(),base=panel.below(),chest=base.east(),contract=v.west(2).south(3);
 final String[] bill={"slime_block","chorus_fruit","turtle_scute","emerald"};boolean actor,sawSwing;int taps;Path snap=Path.of("press106-save.txt");
 void full(Container c){for(int i=0;i<c.getContainerSize();i++)c.setItem(i,new ItemStack(Items.COBBLESTONE,64));c.setChanged();}
 int held(BrewLabModule.Still s){return Math.round(s.powderFill*2)+(s.pressLoaded?1:0)+(s.progress>=1?s.pendingUnits:0);}
 int tablet(ItemStack stack){var d=stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);if(d==null)return 0;var tag=d.copyTag();return tag.getLongOr("cm_brew_timestamp",0L)==actual&&"girion".equals(tag.getStringOr("cm_brew_id",""))&&!tag.getBooleanOr("cm_brew_intermediate",false)&&BrewPalette.productSuffix(BrewGraph.OUT_PRESS).equals(tag.getStringOr("cm_brew_form",""))?stack.getCount():0;}
 int tablets(Container inv){int count=0;for(int i=0;i<inv.getContainerSize();i++)count+=tablet(inv.getItem(i));return count;}
 int observe(ServerLevel w,BrewLabModule.Still s){int got=0;for(var q:List.of(base,chest,contract))got+=tablets(iv(w,q));got+=tablets(p.getInventory());for(var id:ids){var a=w.getEntity(id);if(a instanceof CopperGolem g){var wkr=BrewLabModule.instance().golemManager().workerState(id);if(wkr!=null){if(wkr.task.toString().startsWith("PRESS")&&wkr.phase.toString().contains("DO_WORK"))sawSwing=true;got+=tablet(wkr.carry);}}}return got;}
 void finish(ServerLevel w,String stage){if(stopped)return;stopped=true;System.out.println("PRESS106_"+stage+" boot="+boot+" stamp="+actual+" ticks="+n+" issues="+errs);w.getServer().halt(false);}
 public void onInitializeServer(){boot=Integer.parseInt(System.getenv("COPIMINE_COLD_BOOT"));ServerTickEvents.END_SERVER_TICK.register(serv->{if(stopped)return;try{var w=serv.overworld();n++;
  if(n==1){for(int x=8;x<=10;x++)for(int z=8;z<=10;z++)w.setChunkForced(x,z,true);p=MatrixHeadless.connect(serv,"Press106Builder",v);serv.getCommands().performPrefixedCommand(serv.createCommandSourceStack(),"tick rate 120");
     if(boot==1){super.setup(w);b(w,br.south(2),"air");b(w,tr.south(2),"air");b(w,press.east(),"waxed_cut_copper");b(w,tr.north(),"waxed_cut_copper");b(w,tr.west(),"tinted_glass");b(w,press.south(),"chiseled_copper");b(w,panel,"copper_grate");b(w,chest,"chest");hop(w,base,Direction.EAST);full(iv(w,base));full(iv(w,chest));full(iv(w,contract));}else{var l=Files.readAllLines(snap);actual=Long.parseLong(l.getFirst());for(var a:l.subList(1,l.size()))ids.add(UUID.fromString(a));}return;}
  if(n==6&&boot==1)click(w,v,"iron_ingot",true);var s=BrewLabModule.instance().stillAt(v);if(n<15)return;if(s==null){if(n==230){check(false,"missing commissioned bank");finish(w,"ERROR");}return;}
  if(n%4==0&&actual!=0)observe(w,s);
  if(boot==1){if(n==22){check(s.hopperPorts.stream().anyMatch(a->!a.input()&&a.role()==4&&a.hopper().equals(base)),"missing fitted press drain stages="+StillCircuit.stages(s.topo)+" trays="+s.sleeves.stream().map(a->a.core()+":"+a.casing().contains(panel)).toList()+" ports="+s.hopperPorts);click(w,v.below(),"coal_block",false);toggle(w,rel);}
    if(n>=32&&n<=47&&(n-32)%5==0){click(w,v,bill[(n-32)/5],false);if(n==47){actual=s.batchTimestamp;check("girion".equals(s.recipeId)&&s.yieldCap==3,"unpaid /wrong recipe");}}
    if(n==66){for(int i=0;i<3;i++){var g=EntityTypes.COPPER_GOLEM.create(w,EntitySpawnReason.COMMAND);g.setPersistenceRequired();g.setPos(v.getX()-1-i*.4,v.getY(),v.getZ()+2.3);w.addFreshEntity(g);assign(w,g,v.south(3),contract);if(BrewContracts.read(g)!=null)ids.add(g.getUUID());}check(ids.size()==3,"crew binding");}
    if(n>70&&n<3600&&n%11==0&&s.pressLoaded){click(w,s.atMachine(press),"air",false);taps++;}
    if(n%35==0&&s.pressLoaded&&s.pressHits==2&&Math.round(s.powderFill*2)==2&&n>250){int a=observe(w,s);int bh=held(s);check(a==0&&bh==3,"blocked ledger "+a+"+"+bh);System.out.println("PRESS106_HELD granulate="+Math.round(s.powderFill*2)+" press=1 strokes=2 output="+a+" assigned="+ids.size());var lines=new ArrayList<String>();lines.add(""+actual);ids.forEach(x->lines.add(x.toString()));Files.write(snap,lines);serv.getPlayerList().saveAll();finish(w,"SAVED");}
  }else{
    if(n==45){int hits=s.pressHits;check(hits==2&&s.pressStamp==actual&&held(s)==3&&observe(w,s)==0,"cold ledger "+hits+" "+held(s));for(var id:ids){var a=w.getEntity(id);check(a instanceof CopperGolem g&&BrewContracts.check(BrewContracts.read(g),w,s).isEmpty(),"lost bound golem");}iv(w,chest).setItem(0,ItemStack.EMPTY);iv(w,chest).setChanged();}
    if(n==110){/* vanilla hopper displaced cobble into the now free chest slot; give the paid items a real path */iv(w,base).setItem(0,ItemStack.EMPTY);iv(w,base).setChanged();iv(w,chest).setItem(1,ItemStack.EMPTY);iv(w,chest).setChanged();}
    if(n>110&&n%83==0&&s.pressLoaded){click(w,s.atMachine(press),"air",false);taps++;}
    if(n%25==0&&n>130){int a=observe(w,s),bh=held(s);check(a+bh==3,"live accounting "+a+"+"+bh);if(a==3&&bh==0){System.out.println("PRESS106_LEDGER paid=3 output="+a+" held="+bh+" playerStrikes="+taps+" golemPressObserved="+sawSwing+" metal="+iv(w,contract).countItem(Items.COBBLESTONE));finish(w,"DONE");}}
  }
  if(n>3900){check(false,"timeout stamp="+actual+" recipe="+s.recipeId+" heat="+s.temperature+" progress="+s.progress+" paid="+s.pendingUnits+" fill="+s.powderFill+" press="+s.pressLoaded+"/"+s.pressHits+" stored="+observe(w,s)+" circuit="+s.circuit.distance(2,4));finish(w,"TIMEOUT");}
 }catch(Throwable z){z.printStackTrace();check(false,"exception="+z);finish(serv.overworld(),"ERROR");}});}
}
