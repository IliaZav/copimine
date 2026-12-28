package me.copimine.fabric.brew;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
/** Black-box modular circuit. Real block scans, normal player callbacks, actual signed output and walking worker; no progress/pressure overrides. */
public class ModularPlantTrial implements DedicatedServerModInitializer{
 final boolean wheelMode="enclosedValve".equals(System.getenv("MATRIX_SCENE")),boxed=wheelMode||"enclosed".equals(System.getenv("MATRIX_SCENE")); boolean actuator; final BlockPos v=new BlockPos(145,85,145), hatch=v.south(), input=v.west(2),output=v.east(2),
     barrel=v.north(boxed?7:3),link=barrel.west(boxed?3:1),tray=barrel.west(boxed?7:3),press=tray.south(boxed?7:3),foreign=v.offset(7,0,1);
 ServerPlayer p;CopperGolem g;int tick,cut=-1,restored=-1,maxPress,receipts;boolean suspended,usedShell,sawStir,hitExternalPress;long stamp;String prev="";
 Set<String> fails=new LinkedHashSet<>();void ck(boolean a,String why){if(!a&&fails.add(why))System.out.println("MODULAR_FAIL "+why);}
 void set(ServerLevel w,BlockPos a,String block){w.setBlock(a,FactoryBatchMatrix.b(block),2);}
 void click(ServerLevel w,BlockPos a,String item,boolean shift){CapacityMatrix.use(w,p,a,item,shift);}
 void hit(ServerLevel w){FactoryBatchMatrix.pose(w,p,g.blockPosition());p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_INGOT));p.setShiftKeyDown(true);UseEntityCallback.EVENT.invoker().interact(p,w,InteractionHand.MAIN_HAND,g,null);p.setShiftKeyDown(false);}
 void setup(ServerLevel w){for(int x=8;x<=10;x++)for(int z=8;z<=10;z++)w.setChunkForced(x,z,true);
  for(int x=-11;x<=10;x++)for(int z=-10;z<=6;z++)set(w,v.offset(x,-1,z),"stone_bricks");
  CapacityMatrix.lay(w,v,"campfire",1);
  for(var d:net.minecraft.core.Direction.values()){if(d!=net.minecraft.core.Direction.DOWN)set(w,v.relative(d),"copper_block");}
  set(w,hatch,"chiseled_copper");set(w,v.north(2),"lightning_rod");set(w,barrel,"barrel");
  set(w,link,"lightning_rod");set(w,barrel.west(2),"lightning_rod");set(w,tray,"smooth_quartz_slab");
  set(w,tray.south(),"lightning_rod");set(w,tray.south(2),"lightning_rod");set(w,press,"anvil");
  if(boxed){
    for(int i=1;i<7;i++){set(w,v.north(i),"lightning_rod");set(w,barrel.west(i),"lightning_rod");set(w,tray.south(i),"lightning_rod");}
    set(w,v.north(),"copper_block");set(w,v.above(),"glass");
    for(BlockPos center:List.of(barrel,tray,press))for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
      if(x==0&&y==0&&z==0)continue;String block=y==0&&x==0&&z==1?"chiseled_copper":y==1&&x==0&&z==0||y==0&&x==1&&z==1?"glass":"waxed_cut_copper";
      set(w,center.offset(x,y,z),block);}
    set(w,barrel,"barrel");set(w,tray,"smooth_quartz_slab");set(w,press,"anvil");
  }
  if(wheelMode){
    set(w,v.below(),"fire");set(w,v.below(2),"netherrack");
    for(int x=-12;x<=11;x++)for(int z=-11;z<=7;z++){set(w,v.offset(x,6,z),"stone_bricks");
      if(x==-12||x==11||z==-11||z==7)for(int y=0;y<6;y++)set(w,v.offset(x,y,z),"stone_bricks");}
    var lever=v.north().above();
    for(var d:net.minecraft.core.Direction.values()){var q=lever.relative(d);if(!q.equals(v))set(w,q,d==net.minecraft.core.Direction.WEST?"iron_block":"waxed_cut_copper");}
    FactoryBatchMatrix.set(w,lever,FactoryBatchMatrix.b("lever").setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE,net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
  }
  set(w,input,"chest");set(w,output,"copper_chest");set(w,foreign,"barrel");((Container)w.getBlockEntity(foreign)).setItem(1,new ItemStack(Items.DIAMOND));
  var supply=(Container)w.getBlockEntity(input);for(int i=0;i<4;i++)supply.setItem(i,FactoryBatchMatrix.item(CapacityMatrix.ING[i]));
  var out=(Container)w.getBlockEntity(output);out.setItem(26,new ItemStack(Items.EMERALD));supply.setChanged();out.setChanged();
  g=EntityTypes.COPPER_GOLEM.create(w,EntitySpawnReason.COMMAND);g.setPos(145.5,85,148.5);g.setPersistenceRequired();w.addFreshEntity(g);
 }
 int counted(Container c){int n=0;for(int i=0;i<c.getContainerSize();i++){var it=c.getItem(i);var d=it.get(DataComponents.CUSTOM_DATA);if(d==null)continue;var tag=d.copyTag();if("таблетка".equals(tag.getStringOr("cm_brew_form",""))){n+=it.getCount();ck("kola".equals(tag.getStringOr("cm_brew_id","")),"wrong recipe");ck(stamp!=0&&stamp==tag.getLongOr("cm_brew_timestamp",-1),"serial mismatch");}}return n;}
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(server->{try{
  var w=server.overworld();var lab=BrewLabModule.instance();tick++;
  if(tick==1){p=MatrixHeadless.connect(server,"FactoryReview",v);server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 120");setup(w);}
  if(tick==6)click(w,hatch,"iron_ingot",true);if(tick<9)return;var st=lab.stillAt(v);if(st==null)throw new IllegalStateException("closed vat did not commission from physical hatch");
  if(tick==10){ck(st.mouth!=null&&hatch.equals(st.mouth.pos()),"wrong service hatch");ck(st.circuit.rootFeeds(1)&&!st.circuit.rootFeeds(2)&&!st.circuit.rootFeeds(4),"raw product bypasses reactor");
    ck(st.circuit.feeds(1,2)&&st.circuit.feeds(2,4)&&!st.circuit.feeds(4,2),"incorrect stage direction");if(boxed){ck(st.sleeves.size()==3,"all three module sleeves did not register: "+st.sleeves.size());for(var part:st.sleeves)ck(part.hatch()!=null&&!part.windows().isEmpty(),"missing hatch/gauge for "+part.kind());}ck(!st.topo.containsStructureBlock(foreign),"foreign disconnected barrel claimed");
    System.out.println("MODULAR_TOPO shell="+st.topo.shell().size()+" hatch="+st.mouth+" root=>barrel="+st.circuit.distance(0,1)+" barrel=>tray="+st.circuit.distance(1,2)+" tray=>press="+st.circuit.distance(2,4));}
  if(wheelMode&&tick==11){ck(st.wheel!=null&&st.topo.hasPhysicalValve(),"buried physical valve not linked");if(st.wheel!=null)click(w,st.wheel.pos(),"air",false);}
  if(wheelMode&&tick==14){ck(st.valveOpen&&w.getBlockState(st.topo.valvePos()).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED),"outer wheel did not open physical lever");if(st.wheel!=null)click(w,st.wheel.pos(),"air",false);}
  if(wheelMode&&(tick==120||tick==122||tick==185||tick==240||tick==325))click(w,hatch,"coal_block",false);
  if(tick==17)click(w,hatch,"coal_block",false);if(tick==20){ck(st.fuelTicks>0,"hatch did not refuel");hit(w);}
  if(tick==25)click(w,hatch,"iron_ingot",true);if(tick==30)click(w,input,"iron_ingot",true);if(tick==35)click(w,output,"iron_ingot",true);
  if(tick==40){hit(w);ck(BrewContracts.read(g)!=null,"hatch did not bind existing golem");p.teleportTo(w,151,85,150,Set.of(),80,5,true);}
  if(tick<45)return;var ws=lab.golemManager().workerState(g.getUUID());String role=ws==null?"pending":ws.task+"/"+ws.phase;
  if(ws!=null&&hatch.equals(ws.workPos)&&ws.phase==BrewGolemManager.Phase.DO_WORK){if(ws.task==BrewGolemManager.TaskKind.LOAD_INGREDIENT)usedShell=true;if(ws.task==BrewGolemManager.TaskKind.STIR)sawStir=true;}
  if(boxed&&ws!=null&&ws.phase==BrewGolemManager.Phase.DO_WORK&&ws.task==BrewGolemManager.TaskKind.PRESS_STRIKE&&ws.workPos!=null&&!ws.workPos.equals(press)&&st.housing(ws.workPos)!=null)hitExternalPress=true;
  if(wheelMode&&ws!=null&&st.wheel!=null&&st.wheel.pos().equals(ws.workPos)&&ws.task==BrewGolemManager.TaskKind.VALVE_OPEN&&ws.phase==BrewGolemManager.Phase.DO_WORK)actuator=true;
  if(st.active&&"kola".equals(st.recipeId)&&stamp==0)stamp=st.batchTimestamp;
  if(st.powderFill>0.49&&cut<0){cut=tick;set(w,link,"air");System.out.println("MODULAR_CUT tick="+tick+" qty="+st.powderFill+" paidStamp="+st.powderStamp);}
  if(cut>0&&tick>cut&&tick<cut+110&&st.boundsProblem!=null){suspended=true;ck(st.powderStamp==stamp||st.pressStamp==stamp,"cut lost batch");}
  if(cut>0&&tick==cut+110){set(w,link,"lightning_rod");restored=tick;System.out.println("MODULAR_REPAIR tick="+tick+" paused="+suspended);}
  maxPress=Math.max(maxPress,st.pressHits);receipts=counted((Container)w.getBlockEntity(output));
  ck(((Container)w.getBlockEntity(foreign)).countItem(Items.DIAMOND)==1&&counted((Container)w.getBlockEntity(foreign))==0,"foreign circuit received/moved goods");ck(((Container)w.getBlockEntity(output)).countItem(Items.EMERALD)==1,"foreign chest item moved");ck(counted((Container)w.getBlockEntity(input))==0,"output returned to input");
  if(!role.equals(prev)||tick%250==0){if(tick%250==0||role.contains("DO_WORK")||role.contains("PRESS"))System.out.println("MODULAR_STATE t="+tick+" "+role+" work="+(ws==null?null:ws.workPos)+" active="+st.active+" stamp="+st.batchTimestamp+" psi="+st.pressure+" target="+st.actionValve()+" pct="+st.progress+" b/t/p="+st.barrelFill+"/"+st.powderFill+"/"+st.pressLoaded+" out="+receipts+" issue="+st.boundsProblem);prev=role;}
  if(receipts>=3||tick>5500){if(wheelMode)ck(actuator,"bound worker never used exterior wheel");if(boxed)ck(hitExternalPress,"sealed press received no work from its external service hatch");ck(receipts==3&&stamp>0,"expected three paid outputs");ck(usedShell,"worker did not use physical hatch");ck(sawStir,"no normal paid batch stirring through hatch");ck(cut>0&&suspended&&restored>cut,"break/repair not observed");ck(maxPress>=2,"press animation never hit twice");for(String ing:CapacityMatrix.ING)ck(((Container)w.getBlockEntity(input)).countItem(FactoryBatchMatrix.item(ing).getItem())==0,"did not pay "+ing);
  System.out.println("MODULAR_SETTLE enclosed="+boxed+" wheelMode="+wheelMode+" wheel="+actuator+" extPress="+hitExternalPress+" outputs="+receipts+" service="+usedShell+" stir="+sawStir+" cutPaused="+suspended+" press="+maxPress+" failure="+fails);server.halt(false);}
 }catch(Throwable failure){failure.printStackTrace();System.out.println("MODULAR_FATAL "+failure);server.halt(false);}});}
}
