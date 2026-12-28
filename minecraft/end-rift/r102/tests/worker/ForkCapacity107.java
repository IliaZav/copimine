package me.copimine.fabric.brew;
import java.util.*;import java.nio.file.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.core.component.DataComponents;import net.minecraft.world.item.*;
/** Two independently routed and individually operated ageing barrels share one actual recipe, never a cloned recipe.
 * A deliberate disconnect parks the paid buffer and preserves the previous address through a cold start. */
public class ForkCapacity107 extends Plumbing104Trial implements DedicatedServerModInitializer{
 int boot,n;boolean stopped;long serial;boolean broken,restored;Set<String> errs=new LinkedHashSet<>();Path saved=Path.of("fork107-actual.txt");
 void fail(String s){if(errs.add(s))System.out.println("FORK107_FAIL "+s);}
 void stop(ServerLevel w,String why){stopped=true;System.out.println("FORK107_"+why+" boot="+boot+" stamp="+serial+" issues="+errs+" ticks="+n);w.getServer().halt(false);}
 int got(String key,long serial){int n=0;var inv=p.getInventory();for(int i=0;i<inv.getContainerSize();i++){var it=inv.getItem(i);var d=it.get(DataComponents.CUSTOM_DATA);
  if(d!=null){var t=d.copyTag();if(t.getStringOr("cm_brew_id","").equals(key)&&t.getLongOr("cm_brew_timestamp",0)==serial)n+=it.getCount();}}return n;}
 public void onInitializeServer(){boot=Integer.parseInt(System.getenv("COPIMINE_COLD_BOOT"));ServerTickEvents.END_SERVER_TICK.register(serv->{if(stopped)return;try{var w=serv.overworld();n++;
   if(n==1){for(int x=8;x<=10;x++)for(int z=8;z<=10;z++)w.setChunkForced(x,z,true);p=MatrixHeadless.connect(serv,"Fork107Builder",v);serv.getCommands().performPrefixedCommand(serv.createCommandSourceStack(),"tick rate 120");
     if(boot==1){setup(w);b(w,press,"air");b(w,tr,"barrel");b(w,tr.south(),"chiseled_copper");}else serial=Long.parseLong(Files.readString(saved).trim());return;}
   if(boot==1&&n==7)click(w,v,"iron_ingot",true);var s=BrewLabModule.instance().stillAt(v);if(s==null){if(n==250){fail("bank not commissioned");stop(w,"BLOCKED");}return;}
   if(boot==1){if(n==22){turn(w,rel);turn(w,bl);turn(w,tl);click(w,v.below(),"coal_block",false);System.out.println("FORK107_NODES "+StillCircuit.nodes(s.topo));}
     if(n>=36&&n<=51&&(n-36)%5==0){click(w,v,CapacityMatrix.ING[(n-36)/5],false);if(n==51){serial=s.batchTimestamp;if(s.yieldCap!=3||serial<=0)fail("batch not paid");}}
     int a=s.branch.qty(s,br),bb=s.branch.qty(s,tr);if(a+bb==3&&!broken){if(Math.min(a,bb)!=1||Math.max(a,bb)!=2)fail("unbalanced distribution "+a+"/"+bb);System.out.println("FORK107_DISTRIBUTED paid=3 east="+a+" west="+bb+" gates="+s.gates);
        // Detach the other physical bank without claiming the contents by a nearby arbitrary panel.
        b(w,v.west(3),"air");broken=true;when=n;}
     if(broken&&!restored&&n==when+80){click(w,br.south(),"glass_bottle",false);if(got("kola",serial)>0)fail("removed pipe allowed withdraw while mismatch");b(w,v.west(3),"lightning_rod");restored=true;when=n;}
     if(restored&&n>when+85&&n%15==0){if(s.branch.qty(s,br)+s.branch.qty(s,tr)!=3)fail("lost at reconnect");Files.writeString(saved,""+serial);serv.getPlayerList().saveAll();stop(w,"SAVED");}
   }else{if(n==75){int a=s.branch.qty(s,br),bb=s.branch.qty(s,tr);if(a+bb!=3||Math.min(a,bb)!=1)fail("lost round robin/stamp after restart "+a+"/"+bb);System.out.println("FORK107_COLD held="+a+"+"+bb);}
     if(n>=90&&n<=210&&n%15==0){BlockPos which=(n/15)%2==0?br:tr;click(w,s.atMachine(which),"glass_bottle",false);}
     if(n==240){int got=got("kola",serial);if(got!=3||s.branch.qty(s,br)+s.branch.qty(s,tr)!=0)fail("withdraw "+got);System.out.println("FORK107_HANDS paid=3 collected="+got+" leftovers="+(s.branch.qty(s,br)+s.branch.qty(s,tr)));stop(w,"DONE");}}
   if(n>3700){fail("timeout stages="+StillCircuit.nodes(s.topo)+" error="+s.boundsProblem+" circuit="+s.circuit.distance(0,8)+" progress="+s.progress+" paid="+s.pendingUnits+" liquid="+s.barrelFill);stop(w,"TIMEOUT");}
 }catch(Throwable z){z.printStackTrace();fail(z.getClass().getName());stop(serv.overworld(),"ERROR");}});}
 void turn(ServerLevel w,BlockPos a){toggle(w,a);}
}
