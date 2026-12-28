package me.copimine.fabric.brew;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.*;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
/** Actual isolated production-class Fabric state, no synthetic pressure, progress, output, or inventory credits. */
public class Plumbing104Trial implements DedicatedServerModInitializer{
 BlockPos v=new BlockPos(145,90,145),br=v.east(6),tr=v.west(6),press=tr.north(6),rel=v.north().above(),back=v.south(),comp=back.east(),bl=br.south(2),tl=tr.south(2);
 int tick,step,when,peak,sampled,bottles;boolean off,relSeen,restored;long stamp;Set<String> failures=new LinkedHashSet<>();ServerPlayer p,other;ItemFrame frame,otherFrame;List<CopperGolem> crew=new ArrayList<>();int[] allocation=new int[2];
 void ck(boolean ok,String msg){if(!ok&&failures.add(msg))System.out.println("PLUMB104_FAIL "+msg);}
 void b(ServerLevel w,BlockPos a,String n){FactoryBatchMatrix.set(w,a,FactoryBatchMatrix.b(n));}
 void shell(ServerLevel w,BlockPos core){for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++)if(x!=0||y!=0||z!=0)b(w,core.offset(x,y,z),y<0?"polished_deepslate":"waxed_cut_copper");b(w,core.north(),"tinted_glass");b(w,core.south(),"chiseled_copper");}
 void lever(ServerLevel w,BlockPos a){w.setBlockAndUpdate(a,Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.SOUTH));}
 void toggle(ServerLevel w,BlockPos a){FactoryBatchMatrix.pose(w,p,a);var s=w.getBlockState(a);((LeverBlock)s.getBlock()).pull(s,w,a,p);}
 void click(ServerLevel w,BlockPos a,String item,boolean shift){CapacityMatrix.use(w,p,a,item,shift);}
 void setup(ServerLevel w){for(int cx=8;cx<=10;cx++)for(int cz=8;cz<=10;cz++)w.setChunkForced(cx,cz,true);
  for(int x=-9;x<=9;x++)for(int z=-9;z<=6;z++)b(w,v.offset(x,-1,z),"stone_bricks");
  CapacityMatrix.lay(w,v,"campfire",1);b(w,back,"copper_block");
  for(int i=1;i<6;i++){b(w,v.east(i),"lightning_rod");b(w,v.west(i),"lightning_rod");b(w,tr.north(i),"lightning_rod");}
  shell(w,br);shell(w,tr);shell(w,press);b(w,br,"barrel");b(w,tr,"smooth_quartz_slab");b(w,press,"anvil");lever(w,bl);lever(w,tl);
  w.setBlockAndUpdate(comp,Blocks.COMPARATOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.WEST));
  b(w,v.south(3),"chest");b(w,v.west(2).south(3),"copper_chest");
 }
 ItemFrame placeFrame(ServerLevel w,ServerPlayer who,BlockPos a,Direction face){FactoryBatchMatrix.pose(w,who,a);who.setShiftKeyDown(false);var h=new BlockHitResult(Vec3.atCenterOf(a).add(face.getStepX()*.5,0,face.getStepZ()*.5),face,a,false);
  who.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.ITEM_FRAME));UseBlockCallback.EVENT.invoker().interact(who,w,InteractionHand.MAIN_HAND,h);who.getMainHandItem().useOn(new UseOnContext(who,InteractionHand.MAIN_HAND,h));
  var found=w.getEntitiesOfClass(ItemFrame.class,new AABB(a.relative(face)).inflate(.2),f->f.getDirection()==face&&!f.isRemoved());if(found.isEmpty())return null;var f=found.getFirst();
  who.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.CLOCK));f.interact(who,InteractionHand.MAIN_HAND,Vec3.ZERO);return f;}
 void useFrame(ServerLevel w,ServerPlayer who,ItemFrame f,ItemStack held){if(f==null)return;FactoryBatchMatrix.pose(w,who,f.getPos());who.setItemInHand(InteractionHand.MAIN_HAND,held);who.setShiftKeyDown(true);UseEntityCallback.EVENT.invoker().interact(who,w,InteractionHand.MAIN_HAND,f,null);who.setShiftKeyDown(false);}
 void assign(ServerLevel w,CopperGolem g,BlockPos input,BlockPos output){FactoryBatchMatrix.pose(w,p,g.blockPosition());p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_INGOT));p.setShiftKeyDown(true);UseEntityCallback.EVENT.invoker().interact(p,w,InteractionHand.MAIN_HAND,g,null);p.setShiftKeyDown(false);click(w,v,"iron_ingot",true);click(w,input,"iron_ingot",true);click(w,output,"iron_ingot",true);FactoryBatchMatrix.pose(w,p,g.blockPosition());p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_INGOT));p.setShiftKeyDown(true);UseEntityCallback.EVENT.invoker().interact(p,w,InteractionHand.MAIN_HAND,g,null);p.setShiftKeyDown(false);}
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(serv->{try{var w=serv.overworld();if(tick++==0){p=MatrixHeadless.connect(serv,"Plumber",v);other=MatrixHeadless.connect(serv,"SecondBuilder",v);serv.getCommands().performPrefixedCommand(serv.createCommandSourceStack(),"tick rate 100");setup(w);return;}
  if(tick==5)click(w,v,"iron_ingot",true);var s=BrewLabModule.instance().stillAt(v);if(tick<8)return;if(s==null){ck(false,"not commissioned");serv.halt(false);return;}
  if(tick==10){ck(s.topo.valvePos()!=null&&s.topo.valvePos().equals(rel),"wrong safety "+s.topo.valvePos());ck(s.gates.size()==2,"expected two route valves: "+s.gates);ck(!s.circuit.rootFeeds(1)&&!s.circuit.rootFeeds(2),"closed gates leak "+s.gates);frame=placeFrame(w,p,back,Direction.SOUTH);otherFrame=placeFrame(w,other,v.north(),Direction.WEST);ck(frame!=null&&otherFrame!=null,"real frames missing");}
  if(tick==20){useFrame(w,p,frame,new ItemStack(Items.IRON_INGOT));useFrame(w,p,otherFrame,new ItemStack(Items.IRON_INGOT));ck(FactoryFittings.instruments(w,s).size()==1,"only the owned clock can register: "+FactoryFittings.instruments(w,s));useFrame(w,p,frame,new ItemStack(Items.COMPASS));ck(frame!=null&&FactoryFittings.data(frame).getAttachedOrElse(FactoryFittings.MODE,-1)==1,"gauge mode");}
  if(tick==30){click(w,v.below(),"coal_block",false);toggle(w,rel);}
  if(tick>=40&&tick<=55&&tick%5==0)click(w,v,CapacityMatrix.ING[(tick-40)/5],false);
  if(tick==70){ck(s.valveOpen&&!s.circuit.rootFeeds(1)&&!s.circuit.rootFeeds(2),"safety toggled routing");off=true;stamp=s.batchTimestamp;}
  if(tick%10==0&&comp!=null&&w.getBlockEntity(comp) instanceof ComparatorBlockEntity be){sampled++;peak=Math.max(peak,be.getOutputSignal());}
  if(step==0&&s.progress>=1&&tick>100){ck(s.barrelFill<=0&&s.powderFill<=0&&!s.pressLoaded,"closed gate created or lost receiver credit");ck(s.batchTimestamp==stamp,"closed route changed batch");when=tick;step=1;}
  if(step==1&&tick>=when+90){
     ck(s.progress>=1&&s.barrelFill==0&&s.powderFill==0&&s.batchTimestamp==stamp,"held unpaid batch changed");ck(peak>=14,"real adjacent comparator did not reach 14–15: "+peak);
     toggle(w,bl);toggle(w,tl);ck(s.valveOpen,"route switch closed safety valve");step=2;when=tick;}
  if(step==2&&tick>when+2&&(s.barrelFill>0||s.powderFill>0||s.pressLoaded)){int a=Math.round(4*s.barrelFill),b=Math.round(2*s.powderFill)+(s.pressLoaded?1:0);allocation[0]=a;allocation[1]=b;ck(a==3&&b==0,"parallel split "+a+":"+b);ck(s.barrelStamp==stamp,"split timestamp changed");step=3;when=tick;}
  if(step==3&&tick>when+10&&tick%12==1&&s.barrelFill>=.249){click(w,s.atMachine(br),"glass_bottle",false);bottles++;}
  if(step==3&&s.pressLoaded&&tick%13==2){click(w,s.atMachine(press),"air",false);}
  if(step==3&&!s.pressLoaded&&s.powderFill==0&&s.barrelFill==0&&bottles>0){ck(bottles==allocation[0],"bottle count");step=4;when=tick;
     // Shared input/output contract, same real station; fourth must be refused without corrupting earlier three.
     for(int i=0;i<4;i++){var g=EntityTypes.COPPER_GOLEM.create(w,EntitySpawnReason.COMMAND);g.setPersistenceRequired();g.setPos(v.getX()-1-i*.4,v.getY(),v.getZ()+2.3);w.addFreshEntity(g);crew.add(g);assign(w,g,v.south(3),v.west(2).south(3));}
     ck(crew.stream().filter(g->BrewContracts.read(g)!=null).count()==3,"crew cap "+crew.stream().filter(g->BrewContracts.read(g)!=null).count());
     ck(BrewContracts.read(crew.get(3))==null,"fourth worker assigned");
  }
  if(step==4&&tick>when+12||tick>4700){ck(step==4,"unfinished step="+step+" tick="+tick+" hold="+s.progress+" gates="+s.gates);System.out.println("PLUMB104_END phase="+step+" actualParallel="+Arrays.toString(allocation)+" realComparatorPeak="+peak+" samples="+sampled+" crew="+crew.size()+" signedBatch="+stamp+" failures="+failures);serv.halt(false);}
 }catch(Throwable x){x.printStackTrace();serv.halt(false);}});}
}
