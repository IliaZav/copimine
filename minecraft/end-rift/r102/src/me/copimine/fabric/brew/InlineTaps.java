package me.copimine.fabric.brew;
import java.util.*;import com.google.gson.*;
import net.minecraft.core.*;import net.minecraft.server.level.*;import net.minecraft.world.*;import net.minecraft.world.item.*;
import net.minecraft.sounds.*;import net.minecraft.world.phys.*;import net.minecraft.world.level.block.Blocks;
/** One paid block item represents a stopcock on one signed edge, never the entire junction or station. */
final class InlineTaps{
 record Seat(Direction edge,boolean open,boolean paid){}
 private static boolean tube(BrewLabModule.Still s,BlockPos p){
  return s.level.hasChunkAt(p)&&s.topo.pipes().contains(p)&&!s.topo.vats().contains(p)&&!s.topo.shell().contains(p)&&!s.topo.collars().contains(p)&&s.housing(p)==null&&
   !StillCircuit.nodes(s.topo).containsValue(p)&&!s.level.getBlockState(p).is(Blocks.HOPPER)&&BrewGraph.isPipeBlock(s.level.getBlockState(p));}
 static boolean candidate(BrewLabModule.Still s,BlockPos p){return s.inlineValves.containsKey(p)||tube(s,p);}
 static List<Direction> options(BrewLabModule.Still s,BlockPos p){
  List<Direction> dirs=new ArrayList<>(6);for(var d:Direction.values()){var a=p.relative(d);if(!s.level.hasChunkAt(a))continue;
    if(tube(s,a)||s.topo.vats().contains(a)||s.topo.shell().contains(a)||s.topo.collars().contains(a)||s.housing(a)!=null||StillCircuit.nodes(s.topo).containsValue(a))dirs.add(d);}return dirs;}
 static Direction choose(BrewLabModule.Still s,BlockHitResult hit){
  var p=hit.getBlockPos();var opts=options(s,p);if(opts.size()==1)return opts.getFirst();if(opts.contains(hit.getDirection()))return hit.getDirection();
  var delta=hit.getLocation().subtract(Vec3.atCenterOf(p));Direction best=null;double top=-2,next=-2;for(var d:opts){
    double dot=delta.x*d.getStepX()+delta.y*d.getStepY()+delta.z*d.getStepZ();if(dot>top){next=top;top=dot;best=d;}else if(dot>next)next=dot;}
  if(top-next>.055)return best;
  // A single straight pipe has no branching ambiguity. At an actual junction require the targeted face.
  if(opts.size()==2&&opts.getFirst().getOpposite()==opts.getLast())return opts.getFirst();return null;}
 static InteractionResult interact(ServerPlayer player,ServerLevel w,BlockHitResult hit,BrewLabModule.Still st,ItemStack held){
  var p=hit.getBlockPos();var old=st.inlineValves.get(p);boolean shift=player.isShiftKeyDown();
  if(old==null&&(!held.is(Items.LEVER)||!shift))return InteractionResult.PASS;
  if(old!=null&&!held.isEmpty()&&!held.is(Items.LEVER))return InteractionResult.PASS;
  if(!FactoryFittings.permits(player,w,p)||st.boundsProblem!=null)return InteractionResult.FAIL;
  if(old==null){if(!tube(st,p)||st.inlineValves.size()>=24){FactoryFittings.note(player,"Кран ставится на продуктовую трубу, до 24 на завод.");return InteractionResult.FAIL;}
    Direction side=choose(st,hit);if(side==null){FactoryFittings.note(player,"На развилке нажми ближе к нужной ветке.");return InteractionResult.FAIL;}
    boolean paid=!player.getAbilities().instabuild;st.inlineValves.put(p.immutable(),new Seat(side,true,paid));if(paid)held.shrink(1);
  }else if(held.isEmpty()&&shift){st.inlineValves.remove(p);if(old.paid())BrewLabModule.giveOrDrop(player,new ItemStack(Items.LEVER));
  }else if(held.isEmpty()){st.inlineValves.put(p,new Seat(old.edge(),!old.open(),old.paid()));
  }else return InteractionResult.FAIL;
  w.playSound(null,p,SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,.38F,old!=null&&old.open()?.72f:.97f);return InteractionResult.SUCCESS;}
 static List<FactoryFittings.Gate> frames(BrewLabModule.Still st,BrewGraph.Topology t,List<ModuleCasings.Skin> skins){List<FactoryFittings.Gate> out=new ArrayList<>();
  for(var e:st.inlineValves.entrySet()){var p=e.getKey();var v=e.getValue();if(!tube(st,p))continue;
    // Direct repeater power deliberately locks the valve shut. Valve manual position is restored on loss of power.
    boolean open=v.open()&&!FactoryFittings.driven(st.level,p,null);out.add(new FactoryFittings.Gate(p,p.relative(v.edge()),128+v.edge().get3DDataValue(),open));}
  out.addAll(FactoryFittings.gates(st.level,t,skins));out.sort(Comparator.comparing(FactoryFittings.Gate::pos));return List.copyOf(out);}
 static void refund(ServerPlayer p,BrewLabModule.Still s){int n=0;for(var v:s.inlineValves.values())if(v.paid())n++;s.inlineValves.clear();if(n>0)BrewLabModule.giveOrDrop(p,new ItemStack(Items.LEVER,n));}
 static void save(BrewLabModule.Still s,JsonObject o){var a=new JsonArray();for(var e:s.inlineValves.entrySet()){var x=new JsonObject();x.addProperty("p",e.getKey().asLong());x.addProperty("d",e.getValue().edge().get3DDataValue());x.addProperty("open",e.getValue().open());x.addProperty("paid",e.getValue().paid());a.add(x);}o.add("edgeValves",a);}
 static void load(BrewLabModule.Still s,JsonObject o){if(!o.has("edgeValves"))return;var a=o.getAsJsonArray("edgeValves");if(a.size()>24)throw new IllegalArgumentException("excessive edge valves");for(var e:a){
   var x=e.getAsJsonObject();var p=BlockPos.of(x.get("p").getAsLong());int d=x.get("d").getAsInt();if(d<0||d>5||p.distManhattan(s.anchor())>92||s.inlineValves.putIfAbsent(p,new Seat(Direction.from3DDataValue(d),x.get("open").getAsBoolean(),x.get("paid").getAsBoolean()))!=null)throw new IllegalArgumentException("bad edge valve");}}
}
