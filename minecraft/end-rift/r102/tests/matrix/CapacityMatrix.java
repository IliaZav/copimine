package me.copimine.fabric.brew;
import java.util.*;import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import me.copimine.fabric.auth.AuthModule;import net.minecraft.core.*;import net.minecraft.core.component.DataComponents;import net.minecraft.server.level.*;import net.minecraft.world.*;import net.minecraft.world.item.*;import net.minecraft.world.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.properties.*;
public final class CapacityMatrix implements DedicatedServerModInitializer{
 static final String[] FUEL={"coal_block","lava_bucket","blaze_rod","dried_kelp_block","coal","charcoal","blaze_powder","oak_log","oak_planks","stick","magma_cream"};
 static final String[] HEAT={"campfire","fire","furnace","magma_block","lava"};
 static final String[] ING={"sugar","cocoa_beans","sweet_berries","honeycomb"};
 static BlockPos base=new BlockPos(248,150,62),fuelBase=new BlockPos(240,150,122);
 static record Port(int n,BlockPos v){}static List<Port> cases=new ArrayList<>();static int[] made=new int[26],got=new int[26];static long[] stamps=new long[26];static int extraFuel;static int ticks,fi,ix,k,fpass,allowed,fp,owner,overflowAt=-1,phase;static float before;static boolean built,closed;static List<String> problems=new ArrayList<>();
 static void err(String msg){if(!problems.contains(msg)){problems.add(msg);System.out.println("CAPACITY_FAIL "+msg);}}
 static void bop(ServerLevel w,BlockPos p,String name){FactoryBatchMatrix.set(w,p,FactoryBatchMatrix.b(name));}
 static void lay(ServerLevel w,BlockPos v,String bed,int vats){
  for(int n=-1;n<=vats;n++)for(int z=-1;z<=3;z++)bop(w,v.offset(n,-2,z),"stone_bricks");
  bop(w,v.below(2),"netherrack");if(bed.equals("lava"))for(var d:Direction.Plane.HORIZONTAL)bop(w,v.below().relative(d),"basalt");bop(w,v.below(),bed);
  if(bed.equals("furnace")){var c=(Container)w.getBlockEntity(v.below());c.setItem(0,new ItemStack(Items.RAW_IRON,32));c.setItem(1,new ItemStack(Items.COAL,4));c.setChanged();}
  for(int n=0;n<vats;n++)FactoryBatchMatrix.set(w,v.offset(n%5,0,n/5),FactoryBatchMatrix.b("water_cauldron").setValue(LayeredCauldronBlock.LEVEL,3));
  bop(w,v.north(),"copper_block");FactoryBatchMatrix.set(w,v.north().above(),FactoryBatchMatrix.b("lever").setValue(BlockStateProperties.ATTACH_FACE,AttachFace.FLOOR));bop(w,vats>5?v.west():v.south(),"lightning_rod");
 }
 static BlockPos fuelPos(int q){return fuelBase.offset((q%FUEL.length)*6,0,(q/FUEL.length)*6);}
 static void init(ServerLevel w,ServerPlayer p){for(int x=14;x<=21;x++)for(int z=3;z<=9;z++)w.setChunkForced(x,z,true);
  for(int i=1;i<=9;i++){var v=base.offset(((i-1)%3)*15,0,((i-1)/3)*8);cases.add(new Port(i,v));lay(w,v,"campfire",i);}
  var huge=base.offset(52,0,0);cases.add(new Port(25,huge));lay(w,huge,"campfire",25);for(int i=0;i<HEAT.length*FUEL.length;i++)lay(w,fuelPos(i),HEAT[i/FUEL.length],1);p.setGameMode(GameType.SURVIVAL);p.getInventory().clearContent();
  System.out.println("CAPACITY_NATIVE_START 55 real isolated fuel tests; paid batches 1–9 and 25 real vats");
 }
 static BrewLabModule.Still state(BlockPos p){return BrewLabModule.instance().stillAt(p);}
 static ItemStack use(ServerLevel w,ServerPlayer p,BlockPos pos,String id,boolean shift){return FactoryBatchMatrix.action(w,p,pos,FactoryBatchMatrix.item(id),shift);}
 static void fuel(ServerLevel w,ServerPlayer p){if(fi>=55)return;var pos=fuelPos(fi);String id=FUEL[fi%FUEL.length];int stage=fp++%2;
  if(stage==0){use(w,p,pos,"iron_ingot",true);return;}var s=state(pos);if(s==null||!s.commissioned){err("fuel station missing "+fi);fi++;return;}
  boolean expect=BrewPalette.heatChargeGain(s.heatKind,FactoryBatchMatrix.item(id))>0&&BrewPalette.fuelTicks(FactoryBatchMatrix.item(id))>0;int old=s.fuelTicks;var hand=use(w,p,pos.below(),id,false);boolean changed=s.fuelTicks>old,paid=hand.isEmpty()||id.equals("lava_bucket")&&hand.is(Items.BUCKET);
  if(changed!=expect||paid!=expect)err(HEAT[fi/FUEL.length]+"/"+id+" expected="+expect+" ticks="+old+"->"+s.fuelTicks+" consumed="+paid);else fpass++;
  if(expect)allowed++;fi++;if(fi==55)System.out.println("CAPACITY_FUELS "+fpass+"/55 debit + timer correct; accepted="+allowed+" rejected="+(55-allowed));
 }
 static void load(ServerLevel w,ServerPlayer p,Port c){int n=c.n();BlockPos pos=c.v();int j=k++;if(j==0){use(w,p,pos,"iron_ingot",true);return;}var s=state(pos);if(s==null){err("not commissioned "+n);ix++;k=0;return;}
  if(j==1){use(w,p,pos.below(),"coal_block",false);return;}
  if(j==2){if(!s.valveOpen){var x=s.topo.valvePos();use(w,p,x,"air",false);if(!s.valveOpen&&w.getBlockState(x).getBlock() instanceof LeverBlock l)l.pull(w.getBlockState(x),w,x,p);}return;}
  if(j<7){use(w,p,pos,ING[j-3],false);return;}
  if(j<7+n-1){p.getInventory().clearContent();for(int idx=0;idx<4;idx++)p.getInventory().setItem(idx+1,FactoryBatchMatrix.item(ING[idx]));int prev=s.portions;
   use(w,p,pos,"stick",true);if(s.portions!=prev+1||java.util.Arrays.stream(ING).map(FactoryBatchMatrix::item).anyMatch(a->p.getInventory().countItem(a.getItem())!=0))err("not all four debited once n="+n+" prev="+prev+" now="+s.portions);return;}
  made[n]=s.portions;stamps[n]=s.batchTimestamp;if(made[n]!=n||!s.recipeId.equals("kola"))err("load "+n+" paid="+made[n]+" id="+s.recipeId);
  System.out.println("CAPACITY_LOADED vats="+n+" paid="+made[n]+" basePerPortion="+s.yieldCap+" expected="+(3*n));ix++;k=0;
 }
 static void testBoundary(ServerLevel w){var c=cases.get(8);var s=state(c.v());if(s==null)return;var extra=c.v().east(5);
  if(phase==0){bop(w,extra,"cauldron");phase++;return;}
  if(phase==1&&s.boundsProblem!=null){before=s.progress;overflowAt=ticks;phase++;return;}
  if(phase==2&&ticks-overflowAt>65){if(s.progress!=before||s.portions!=9)err("suspended vat altered batch");bop(w,extra,"air");phase++;return;}
  if(phase==3&&s.boundsProblem==null&&s.progress>before){phase++;System.out.println("CAPACITY_SUSPEND_RESUME confirmed old identity,9 paid portions unchanged,repaired without reset");}
 }
 static void collect(ServerLevel w,ServerPlayer p,Port c){int n=c.n();if(got[n]>=3*n)return;var s=state(c.v());
  if(n==25&&s!=null&&s.active&&s.progress<1&&(s.heatCharge<.38f||s.fuelTicks<360)){
     var rem=use(w,p,c.v().below(),"coal_block",false);if(rem.isEmpty())extraFuel++;return;}
  if(s==null||s.boundsProblem!=null||s.progress<1)return;
  use(w,p,c.v(),"glass_bottle",false);int receipts=0;for(int z=0;z<p.getInventory().getContainerSize();z++){var stack=p.getInventory().getItem(z);var d=stack.get(DataComponents.CUSTOM_DATA);if(d==null)continue;var tag=d.copyTag();if(tag.getStringOr("cm_brew_id","").equals("kola")&&tag.getLongOr("cm_brew_timestamp",0)==stamps[n]){receipts+=stack.getCount();p.getInventory().setItem(z,ItemStack.EMPTY);}}
  if(receipts!=1)err("not 1 bottle -> 1 paid item n="+n+" actual="+receipts);got[n]+=receipts;
 }
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(serv->{if(closed)return;var p=serv.getPlayerList().getPlayerByName("FactoryReview");if(p==null||!AuthModule.isAuthenticated(p))return;var w=serv.overworld();try{ticks++;if(!built){built=true;init(w,p);}if(ticks%5==1){if(fi<55)fuel(w,p);else if(ix<cases.size())load(w,p,cases.get(ix));else {testBoundary(w);var pick=(ticks/5)%cases.size();collect(w,p,cases.get(pick));}}
  if(ticks%600==0)System.out.println("CAPACITY_TICK t="+ticks+" fuel="+fi+" paid="+Arrays.toString(made)+" actual="+Arrays.toString(got)+" phase="+phase+" supplementaryPaidCoal="+extraFuel);
  if(ix==cases.size()&&Arrays.stream(got).sum()==210||ticks>16800){if(Arrays.stream(got).sum()!=210||phase!=4)err("incomplete paid outputs "+Arrays.toString(got)+" phase="+phase+" supplementaryPaidCoal="+extraFuel);
   System.out.println("CAPACITY_DONE errors="+problems.size()+" 55 fuels + outputs="+Arrays.toString(got));closed=true;FactoryBatchMatrix.failed=problems.size();FactoryBatchMatrix.done=true;}
 }catch(Throwable e){e.printStackTrace();closed=true;FactoryBatchMatrix.failed=1000;FactoryBatchMatrix.done=true;}});}
}
