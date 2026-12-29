package me.copimine.fabric.brew;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import me.copimine.fabric.narcotics.BrewRecipeBridge;
/** No fake player, generated credits or pull from any neighbouring chest. A real unlocked
 * vanilla hopper must point into a signed metal panel (input) or sit beneath one with
 * its spout pointing away (output). Generic walls and other dimensions do not qualify. */
final class FactoryHoppers {
 record Port(BlockPos hopper,BlockPos panel,int role,boolean input){}
 static boolean socket(net.minecraft.world.level.block.state.BlockState bs,boolean input){return BrewGraph.blockPath(bs).endsWith(input?"chiseled_copper":"copper_grate");}
 static List<Port> locate(BrewLabModule.Still s){
    var w=s.level;Map<BlockPos,Integer> panels=new HashMap<>();for(var p:s.topo.shell())if(ModuleCasings.metal(w.getBlockState(p)))panels.put(p,0);
    for(var h:s.sleeves)for(var p:h.casing())if(ModuleCasings.metal(w.getBlockState(p)))panels.merge(p,StillCircuit.node(s.topo,h.core()),(a,b)->Objects.equals(a,b)?a:-1);
    Map<BlockPos,Port> found=new LinkedHashMap<>();Set<BlockPos> ambiguous=new HashSet<>();
    for(var e:panels.entrySet()){if(e.getValue()<0)continue;var p=e.getKey();for(var side:Direction.values()){
       var q=p.relative(side);if(!w.hasChunkAt(q)||!(w.getBlockEntity(q) instanceof HopperBlockEntity))continue;
       var bs=w.getBlockState(q);var face=bs.getOptionalValue(HopperBlock.FACING).orElse(Direction.DOWN);
       boolean feed=socket(w.getBlockState(p),true)&&q.relative(face).equals(p),drain=socket(w.getBlockState(p),false)&&side==Direction.DOWN&&!q.relative(face).equals(p);
       if(feed||drain){var port=new Port(q.immutable(),p.immutable(),e.getValue(),feed);if(found.putIfAbsent(q,port)!=null)ambiguous.add(q);}
    }}
    ambiguous.forEach(found::remove);return found.values().stream().sorted(Comparator.comparing(Port::hopper)).toList();
 }
 static boolean identity(BrewLabModule.Still s,Port p,boolean enabled){
    var w=s.level;if(!w.hasChunkAt(p.hopper)||!w.hasChunkAt(p.panel)||!socket(w.getBlockState(p.panel),p.input))return false;
    var state=w.getBlockState(p.hopper);if(!state.is(Blocks.HOPPER)||enabled&&!state.getValue(HopperBlock.ENABLED))return false;
    var into=p.hopper.relative(state.getValue(HopperBlock.FACING));if(p.input?!into.equals(p.panel):!p.hopper.above().equals(p.panel)||into.equals(p.panel))return false;
    var owner=BrewLabModule.instance().stillAt(p.panel);return owner==s&&s.level==w&&s.commissioned&&!s.suspended&&s.boundsProblem==null;
 }
 static Port bound(BrewLabModule.Still s,BlockPos a,boolean input){if(s!=null)for(var p:s.hopperPorts)if(p.hopper.equals(a)&&p.input==input&&identity(s,p,false))return p;return null;}
 static HopperBlockEntity hopper(BrewLabModule.Still s,Port p){if(!identity(s,p,true))return null;var be=s.level.getBlockEntity(p.hopper);return be instanceof HopperBlockEntity h&&!h.isLocked()&&h.getLootTable()==null?h:null;}
 static int slot(HopperBlockEntity h,ItemStack st){if(st.isEmpty())return -1;for(int i=0;i<h.getContainerSize();i++){var old=h.getItem(i);if(old.isEmpty()||ItemStack.isSameItemSameComponents(old,st)&&old.getCount()<Math.min(old.getMaxStackSize(),h.getMaxStackSize()))return i;}return -1;}
 static void give(HopperBlockEntity h,int i,ItemStack st){var old=h.getItem(i);if(old.isEmpty())h.setItem(i,st.copyWithCount(1));else old.grow(1);h.setChanged();}
 static int firstEmpty(HopperBlockEntity h){for(int i=0;i<h.getContainerSize();i++)if(h.getItem(i).isEmpty())return i;return -1;}
 static boolean freeForReturn(HopperBlockEntity h,int i,ItemStack product){return product.isEmpty()||h.getItem(i).getCount()==1||slot(h,product)>=0;}
 static void debit(HopperBlockEntity h,int i,ItemStack back){h.removeItem(i,1);if(!back.isEmpty()){int k=slot(h,back);if(k<0)throw new IllegalStateException("preflight remainder slot disappeared");give(h,k,back);}h.setChanged();}
 static boolean firstKey(BrewLabModule.Still s,String key){if(key.isEmpty())return false;for(var recipe:me.copimine.fabric.narcotics.BrewCatalogLookup.enabledRecipes(s.topo.soulMode()))if(recipe.contains(key))return true;return false;}
 static boolean intake(BrewLabModule lab,BrewLabModule.Still s,Port p,HopperBlockEntity h){
   for(int k=0;k<h.getContainerSize();k++){var real=h.getItem(k);if(real.isEmpty())continue;var one=real.copyWithCount(1);
      if(p.role>=8){if(s.branch.inlet(lab,s,p.role,one)){debit(h,k,ItemStack.EMPTY);return true;}continue;}
      if(p.role==BrewGraph.OUT_PRESS){if(!s.pressLoaded&&BrewLabModule.pressInput(one)){lab.golemLoadPress(s,one);if(s.pressLoaded){debit(h,k,ItemStack.EMPTY);return true;}}continue;}
      if(p.role!=0)continue;
      if(real.is(Items.WATER_BUCKET)){if(!freeForReturn(h,k,new ItemStack(Items.BUCKET)))continue;var result=lab.golemFillWater(s,one);if(result.is(Items.BUCKET)){debit(h,k,result);return true;}continue;}
      String key=BrewRecipeBridge.ingredientKey(one);boolean valid=s.ingredientKeys.isEmpty()?firstKey(s,key):BrewLabModule.nextIngredient(s,key);
      if(valid&&(!s.active||s.progress<.24f)&&s.portions==1&&s.fuelTicks>0&&BrewLabModule.water(s)>0&&s.heatCharge>.15f){
         if(!freeForReturn(h,k,one.is(Items.POTION)?new ItemStack(Items.GLASS_BOTTLE):ItemStack.EMPTY))continue;
         int before=s.ingredientKeys.size();var rem=lab.golemAddIngredient(s,one);if(s.ingredientKeys.size()==before+1){debit(h,k,rem);return true;}continue;
      }
      if(!BrewLabModule.recipeInput(one)&&BrewPalette.heatChargeGain(s.heatKind,one)>0&&(s.fuelTicks<360||s.heatCharge<.40f)){
         if(!freeForReturn(h,k,one.is(Items.LAVA_BUCKET)?new ItemStack(Items.BUCKET):ItemStack.EMPTY))continue;
         int before=s.fuelTicks;float heat=s.heatCharge;var ret=lab.golemStoke(s,s.topo.heatBeds().isEmpty()?s.anchor():s.topo.heatBeds().getFirst(),one);
         if(s.fuelTicks>before||s.heatCharge>heat){debit(h,k,ret);return true;}
      }
   }return false;
 }
 static HopperBlockEntity sourceBottle(BrewLabModule.Still s,int role){for(var p:s.hopperPorts){if(!p.input||p.role!=role)continue;var h=hopper(s,p);if(h!=null&&h.countItem(Items.GLASS_BOTTLE)>0)return h;}return null;}
 static int bottleSlot(HopperBlockEntity h){for(int i=0;i<h.getContainerSize();i++)if(h.getItem(i).is(Items.GLASS_BOTTLE))return i;return -1;}
 static boolean emit(BrewLabModule.Still s,int role,ItemStack produced){for(var p:s.hopperPorts)if(!p.input&&p.role==role){var h=hopper(s,p);if(h!=null){int k=slot(h,produced);if(k>=0){give(h,k,produced);return true;}}}return false;}
 static boolean presentOutput(BrewLabModule.Still s,int role){for(var p:s.hopperPorts)if(!p.input&&p.role==role&&identity(s,p,false))return true;return false;}
 static boolean room(BrewLabModule.Still s,int role,ItemStack ref){for(var p:s.hopperPorts)if(!p.input&&p.role==role){var h=hopper(s,p);if(h!=null&&slot(h,ref)>=0)return true;}return false;}
 static void update(BrewLabModule lab,BrewLabModule.Still s,long now){
    if(now%8!=0||s.hopperPorts.isEmpty()||!s.commissioned||s.boundsProblem!=null)return;
    // A cut pipe or a moved port must invalidate the previous snapshot before the next debit.
    if(!lab.currentRoute(s,now))return;
    for(var p:s.hopperPorts)if(p.input){
        var h=hopper(s,p);
        if(h!=null&&intake(lab,s,p,h)&&s.lastTopologyTick!=now)return;
    }
    for(var p:s.hopperPorts)if(!p.input){var out=hopper(s,p);if(out==null)continue;if(p.role>=8){s.branch.drain(lab,s,p,out);continue;}boolean barrel=p.role==BrewGraph.OUT_BARREL&&s.barrelFill>=.249f,vat=p.role==0&&BrewLabModule.canBottleVat(s);
       if(barrel||vat){var preview=lab.buildProductStack(barrel?s.barrelRecipeId:s.recipeId,BrewGraph.OUT_BARREL,barrel?s.barrelAgingTier:(byte)0,barrel?s.barrelQuality:s.quality,barrel?s.barrelStamp:s.batchTimestamp);int dest=slot(out,preview);if(dest<0)continue;
           boolean done=false;for(var q:s.hopperPorts){if(!q.input||q.role!=p.role)continue;var h=hopper(s,q);if(h==null)continue;
               for(int i=0;i<h.getContainerSize();i++)if(h.getItem(i).is(Items.GLASS_BOTTLE)){var made=barrel?lab.golemCollectBarrel(s,new ItemStack(Items.GLASS_BOTTLE)):lab.collectVatBottle(s,p.panel);
                   if(!made.isEmpty()&&!made.is(Items.GLASS_BOTTLE)){debit(h,i,ItemStack.EMPTY);give(out,dest,made);done=true;}break;}
               if(done)break;}
       }else if(p.role==BrewGraph.OUT_POWDER&&s.powderFill>=.499f&&(BrewGraph.finalForm(s.powderRecipeId)!=BrewGraph.OUT_PRESS||!s.branch.connectedPress(s,s.topo.powderPos()))){
           var proto=lab.buildProductStack(s.powderRecipeId,BrewGraph.OUT_POWDER,(byte)0,s.powderQuality,s.powderStamp);int dest=slot(out,proto);if(dest>=0){var st=lab.golemCollectPowder(s);if(!st.isEmpty())give(out,dest,st);}
       }
    }
 }
}
