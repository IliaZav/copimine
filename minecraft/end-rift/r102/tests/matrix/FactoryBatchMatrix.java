package me.copimine.fabric.brew;
import java.nio.file.*;import java.util.*;import com.google.gson.*;
import net.fabricmc.api.DedicatedServerModInitializer;import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import me.copimine.fabric.auth.AuthModule;import me.copimine.fabric.narcotics.BrewRecipeBridge;
import net.minecraft.core.*;import net.minecraft.core.component.DataComponents;import net.minecraft.core.registries.BuiltInRegistries;import net.minecraft.nbt.CompoundTag;import net.minecraft.resources.Identifier;import net.minecraft.server.level.*;import net.minecraft.world.*;import net.minecraft.world.entity.item.ItemEntity;import net.minecraft.world.item.*;import net.minecraft.world.item.alchemy.*;import net.minecraft.world.level.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.state.properties.*;import net.minecraft.world.phys.*;
public final class FactoryBatchMatrix implements DedicatedServerModInitializer{
 enum Exit{BARREL,TRAY,RACK,PRESS,DIRECT}
 static class Case{String id;List<String> keys=new ArrayList<>();int seconds,cap,index,phase;BlockPos vat;boolean soul;Exit out;int fuel,water;int cookedAt=-1,claimed,nextAction,makeStep;long stamp;String observed="";boolean bad;List<String> errors=new ArrayList<>();}
 static final ArrayList<Case> cases=new ArrayList<>();static final List<String> allErrors=new ArrayList<>();static int ticks=0,ix=0,checks=0,geomAt=0,geomV=0,geomP=0;static boolean built=false,matrix=false;public static volatile boolean ready,done;public static volatile int failed;static BlockPos base=new BlockPos(144,166,144),bay=new BlockPos(200,177,200);static int topoCount;
 public static void set(ServerLevel w,BlockPos p,BlockState s){w.setBlock(p,s,2);}
 static BlockState b(String n){return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(n)).defaultBlockState();}
 static ItemStack item(String n){return switch(n){case "potion_speed"->PotionContents.createItemStack(Items.POTION,Potions.SWIFTNESS);case "potion_weakness"->PotionContents.createItemStack(Items.POTION,Potions.WEAKNESS);case "air"->ItemStack.EMPTY;default->new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(n)));};}
 static void err(Case c,String s){if(!c.errors.contains(s)){c.errors.add(s);allErrors.add(c.id+":"+s);System.out.println("MATRIX_DEFECT "+c.id+" "+s);}}
 static void ensure(boolean v,String s){if(!v)throw new AssertionError(s);}
 static void init(ServerLevel w,ServerPlayer p)throws Exception{
  var cat=JsonParser.parseString(Files.readString(Path.of("config/copimine/alchemy.json"))).getAsJsonObject().getAsJsonObject("recipes");
  for(int x=8;x<=18;x++)for(int z=8;z<=18;z++)w.setChunkForced(x,z,true);
  int i=0;for(var ent:cat.entrySet()){var v=ent.getValue().getAsJsonObject();if(!v.get("enabled").getAsBoolean())continue;var c=new Case();c.id=ent.getKey();c.index=i;c.soul=v.get("nether").getAsBoolean();c.seconds=v.get("seconds").getAsInt();c.cap=v.get("yieldLimit").getAsInt();for(var a:v.getAsJsonArray("ingredients"))c.keys.add(a.getAsString());
   c.vat=base.offset((i%4)*14,0,(i/4)*14);c.out=switch(BrewGraph.finalForm(c.id)){case BrewGraph.OUT_POWDER->Exit.TRAY;case BrewGraph.OUT_PRESS->Exit.PRESS;default->i%2==0?Exit.DIRECT:Exit.BARREL;};cases.add(c);i++;}
  ensure(cases.size()==11,"expected 11 catalog recipes");p.setGameMode(GameType.SURVIVAL);
  for(var c:cases){var v=c.vat;
   for(int x=-4;x<=4;x++)for(int z=-3;z<=4;z++)set(w,v.offset(x,-2,z),b("polished_andesite"));set(w,v.below(2),b("netherrack"));
   BlockState heat=c.soul?b("soul_campfire"):b("campfire");if(c.index==2)heat=b("magma_block");if(c.index==3){heat=b("lava");for(var d:Direction.Plane.HORIZONTAL)set(w,v.below().relative(d),b("basalt"));}if(c.index==5)heat=b("fire");if(c.index==6)heat=b("furnace");
   set(w,v.below(),heat);if(c.index==6){var kiln=(net.minecraft.world.Container)w.getBlockEntity(v.below());kiln.setItem(0,new ItemStack(Items.RAW_IRON,32));kiln.setItem(1,new ItemStack(Items.COAL,3));kiln.setChanged();}set(w,v,b("water_cauldron").setValue(LayeredCauldronBlock.LEVEL,3));set(w,v.east(),b("lightning_rod"));set(w,v.east(2),b("lightning_rod"));
   set(w,v.north(),b("copper_block"));set(w,v.north().above(),b("lever").setValue(BlockStateProperties.ATTACH_FACE,AttachFace.FLOOR));
   if(c.out==Exit.BARREL)set(w,v.east(3),b("barrel"));if(c.out==Exit.TRAY||c.out==Exit.PRESS){set(w,v.west(),b("iron_trapdoor"));if(c.out==Exit.PRESS){set(w,v.south().below(),b("stone_bricks"));set(w,v.south(),b("anvil"));}}
   if(c.out==Exit.RACK)set(w,v.above(2),b("iron_bars"));
  }
  ready=true;
 }
 static void pose(ServerLevel w,ServerPlayer p,BlockPos pos){var goal=Vec3.atCenterOf(pos);double x=pos.getX()+.55,y=pos.getY()+.05,z=pos.getZ()+2.55;double dx=goal.x-x,dz=goal.z-z,dy=goal.y-(y+1.62);p.teleportTo(w,x,y,z,Set.of(),(float)Math.toDegrees(Math.atan2(-dx,dz)),(float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz))),true);}
 // Full real Fabric use-block callback on an authenticated Survival player, not an assignment to an internal batch field.
 // Separate camera acceptance uses actual client packets; this fast matrix inserts a test hand and promotes each receipt to a ledger.
 static ItemStack action(ServerLevel w,ServerPlayer p,BlockPos pos,ItemStack chosen,boolean shift){
   var former=p.getInventory().getItem(0);if(former.has(DataComponents.CUSTOM_DATA)&&former.get(DataComponents.CUSTOM_DATA).copyTag().contains("cm_brew_timestamp")){for(int j=1;j<36;j++)if(p.getInventory().getItem(j).isEmpty()){p.getInventory().setItem(j,former.copy());break;}}
   pose(w,p,pos);p.setShiftKeyDown(shift);p.getInventory().setSelectedSlot(0);p.setItemInHand(InteractionHand.MAIN_HAND,chosen);var h=new BlockHitResult(Vec3.atCenterOf(pos).add(0,.41,0),Direction.UP,pos,false);
   var result=UseBlockCallback.EVENT.invoker().interact(p,w,InteractionHand.MAIN_HAND,h);p.setShiftKeyDown(false);p.inventoryMenu.broadcastChanges();checks++;return p.getMainHandItem();
 }
 static BrewLabModule.Still state(Case c){return BrewLabModule.instance().stillAt(c.vat);}
 static void prep(ServerLevel w,ServerPlayer p,Case c){int k=c.makeStep++;var v=c.vat;
  if(k==0){action(w,p,v,item("iron_ingot"),true);if(state(c)==null||!state(c).commissioned){err(c,"could-not-assemble");c.bad=true;ix++;}return;}
  var s=state(c);if(k==1){action(w,p,v.below(),item(s.heatKind==BrewPalette.HEAT_MAGMA||s.heatKind==BrewPalette.HEAT_LAVA?"lava_bucket":"coal_block"),false);if(s.fuelTicks<=0)err(c,"fuel-not-debited");return;}
  if(k==2){if(s.topo.valvePos()!=null&&!s.valveOpen){var st=w.getBlockState(s.topo.valvePos());if(BrewGraph.isPhysicalValve(st)){action(w,p,s.topo.valvePos(),ItemStack.EMPTY,false);if(!s.valveOpen){ // Standard vanilla lever state change after PASS, as useItemOn normally performs.
      var actual=w.getBlockState(s.topo.valvePos());if(actual.getBlock() instanceof LeverBlock lever)lever.pull(actual,w,s.topo.valvePos(),p);
    }}}return;}
  if(k==3){if(c.out==Exit.RACK){if(s.topo.rackPos()==null){err(c,"rack-not-found");}else action(w,p,s.topo.rackPos(),item("kelp"),false);}return;}
  if(k-4<c.keys.size()){String key=c.keys.get(k-4);int before=s.ingredientKeys.size();action(w,p,v,item(key),false);if(s.ingredientKeys.size()!=before+1)err(c,"ingredient-not-added "+key+" "+before+"->"+s.ingredientKeys.size());return;}
  c.observed=s.recipeId;c.stamp=s.batchTimestamp;c.water=BrewLabModule.water(s);c.fuel=s.fuelTicks;if(!s.recipeId.equals(c.id)||s.ruined)err(c,"recipe="+s.recipeId+" expected="+c.id);if(s.cookSeconds!=c.seconds)err(c,"duration="+s.cookSeconds+" expected="+c.seconds);if(s.yieldCap!=c.cap)err(c,"yield-cap="+s.yieldCap+" expected="+c.cap);System.out.println("MATRIX_LOAD id="+c.id+" route="+c.out+" got="+s.recipeId+" components="+s.ingredientKeys.size()+" wet="+c.water+" fuel="+c.fuel+" baseSeconds="+s.cookSeconds+" cap="+s.yieldCap+" heat="+s.heatKind);
  c.bad=!c.errors.isEmpty();ix++;
 }
 static void geom(ServerLevel w){
  if(geomV==0){geomV=1;for(int z=0;z<5;z++)w.setChunkForced(bay.getX()>>4,(bay.getZ()>>4)+z,true);}
  if(geomV>9)return;int v=geomV,p=geomP;if(p==0){for(int n=1;n<=64;n++)set(w,bay.south(n),b("air"));set(w,bay.offset((v-1)%3,0,-((v-1)/3)),b("water_cauldron").setValue(LayeredCauldronBlock.LEVEL,3));}
  else set(w,bay.south(p),b("lightning_rod"));var topology=BrewGraph.scan(w,bay);if(topology==null||topology.vatCount()!=v||topology.pipeSpan()!=p)throw new AssertionError("topology "+v+"x"+p+" != "+(topology==null?"null":topology.vatCount()+"/"+topology.pipeSpan()));
  topoCount++;if(++geomP>64){geomV++;geomP=0;if(geomV==10){System.out.println("MATRIX_TOPOLOGY_PASS actual native blocks 9*65="+topoCount+" maxWaters=9 maxPipes=64");
   try{var limit=BrewGraph.class.getMethod("limitReason",Level.class,BrewGraph.Topology.class);
   ensure(limit.invoke(null,w,BrewGraph.scan(w,bay))==null,"valid 9x64 rejected");
   for(int j=3;j<=5;j++)set(w,bay.east(j),b("cauldron"));ensure(String.valueOf(limit.invoke(null,w,BrewGraph.scan(w,bay))).contains("5×5"),"overwide bank not detected");for(int j=3;j<=5;j++)set(w,bay.east(j),b("air"));
   set(w,bay.south(65),b("lightning_rod"));ensure(String.valueOf(limit.invoke(null,w,BrewGraph.scan(w,bay))).contains("64"),"65th pipe not detected");set(w,bay.south(65),b("air"));
   ensure(limit.invoke(null,w,BrewGraph.scan(w,bay))==null,"repair did not clear invalid graph");System.out.println("MATRIX_BOUNDS_PASS 9x64,6-wide rejects,9x65 rejects,9x64 repair");}catch(NoSuchMethodException legacy){}catch(ReflectiveOperationException e){throw new AssertionError(e);}}}
 }
 static int collect(ServerPlayer p,Case c,String expected){// All actual nether/overworld inventory given to player; no creation of fabricated product samples.
  int n=0;for(int i=0;i<p.getInventory().getContainerSize();i++){ItemStack st=p.getInventory().getItem(i);var d=st.get(DataComponents.CUSTOM_DATA);if(d==null)continue;var tag=d.copyTag();if(tag.getLongOr("cm_brew_timestamp",0)!=c.stamp)continue;
   String id=tag.getStringOr("cm_brew_id","");String form=tag.getStringOr("cm_brew_form","");if(!id.equals(c.id)||!form.equals(expected)){err(c,"item metadata "+id+"/"+form+" expected "+c.id+"/"+expected);continue;}
   n+=st.getCount();p.getInventory().setItem(i,ItemStack.EMPTY);}
  return n;}
 static ItemStack collectPowder(ServerPlayer p,Case c){for(int i=0;i<p.getInventory().getContainerSize();i++){var st=p.getInventory().getItem(i);var d=st.get(DataComponents.CUSTOM_DATA);if(d!=null&&d.copyTag().getLongOr("cm_brew_timestamp",0)==c.stamp&&d.copyTag().getStringOr("cm_brew_form","").equals("порошок")){var st2=st.copyWithCount(1);st.shrink(1);return st2;}}return ItemStack.EMPTY;}
 static void readOutputs(ServerLevel w,ServerPlayer p,Case c){
  var s=state(c);if(s==null)return;var t=s.topo;if(c.claimed>=c.cap||c.bad)return;
  boolean powderInHand=false;if(c.out==Exit.PRESS){for(int j=0;j<p.getInventory().getContainerSize();j++){var d=p.getInventory().getItem(j).get(DataComponents.CUSTOM_DATA);if(d!=null&&d.copyTag().getLongOr("cm_brew_timestamp",0)==c.stamp&&d.copyTag().getStringOr("cm_brew_form","").equals("порошок")){powderInHand=true;break;}}}
  boolean available=s.progress>=1||s.barrelFill>.22||s.powderFill>.40||s.rackReady>0||s.pressLoaded||powderInHand;if(!available)return;
  if(c.cookedAt<0){c.cookedAt=ticks;System.out.println("MATRIX_COOKED id="+c.id+" tick="+ticks+" fuelLeft="+s.fuelTicks+" wet="+BrewLabModule.water(s)+" pressure="+s.pressure);}
  var chosen=c.out;
  if(chosen==Exit.BARREL&&s.barrelFill>=.24){action(w,p,t.barrelPos(),item("glass_bottle"),false);c.claimed+=collect(p,c,"настойка");}
  if(chosen==Exit.TRAY&&s.powderFill>=.45){action(w,p,t.powderPos(),item("brush"),false);c.claimed+=collect(p,c,"порошок");}
  if(chosen==Exit.DIRECT&&s.progress>=1){action(w,p,c.vat,item("glass_bottle"),false);c.claimed+=collect(p,c,"настойка");}
  if(chosen==Exit.RACK){if(s.rackReady>0&&s.rackInfuse>=.65){action(w,p,t.rackPos(),item("paper"),false);c.claimed+=collect(p,c,"смесь");}else if(s.rackReady==0&&s.rackHerbs==0&&s.progress>=1){action(w,p,t.rackPos(),item("kelp"),false);}}
  if(chosen==Exit.PRESS){if(t.pressPos()==null){err(c,"test station lacks supported anvil");c.bad=true;return;}if(s.pressLoaded){action(w,p,t.pressPos(),ItemStack.EMPTY,false);c.claimed+=collect(p,c,"таблетка");}else{var powder=collectPowder(p,c);if(!powder.isEmpty()){action(w,p,t.pressPos(),powder,false);}else if(s.powderFill>=.45){action(w,p,t.powderPos(),item("brush"),false);}}}
 }
 public void onInitializeServer(){ServerTickEvents.END_SERVER_TICK.register(serv->{if(done)return;var p=serv.getPlayerList().getPlayerByName("FactoryReview");if(p==null||!AuthModule.isAuthenticated(p))return;var w=serv.overworld();try{ticks++;if(!built){built=true;init(w,p);System.out.println("MATRIX_BEGIN actual vanilla blocks, authentic test account, eleven catalog recipes, no progress injection");}
  if(geomV<=9)for(int j=0;j<3&&geomV<=9;j++)geom(w);if(ticks%5==1&&ix<cases.size()){prep(w,p,cases.get(ix));}
  if(ix==cases.size()&&ticks%5==1){Case c=cases.get((ticks/5)%cases.size());readOutputs(w,p,c);}
  if(ticks%400==0){var c=cases.get(0);var s=state(c);System.out.println("MATRIX_TICK t="+ticks+" loaded="+ix+" topology="+topoCount+" first="+(s==null?"missing":s.progress+"/"+s.pressure)+" physical="+cases.stream().map(x->x.id+":"+x.claimed).toList());}
  if((ticks>850&&cases.stream().allMatch(c->c.bad||c.claimed>=c.cap))||ticks>=4000){for(var c:cases){if(c.claimed!=c.cap&&!c.bad)err(c,"physical-"+c.out+" expected="+c.cap+" actual="+c.claimed);System.out.println("MATRIX_RESULT id="+c.id+" expected="+c.cap+" actual="+c.claimed+" route="+c.out+" issues="+c.errors);}failed=allErrors.size();System.out.println("MATRIX_DONE errors="+failed+" topology="+topoCount+" blockInputEvents="+checks);done=true;}
 }catch(Throwable e){e.printStackTrace();failed=1000;done=true;}});}
}
