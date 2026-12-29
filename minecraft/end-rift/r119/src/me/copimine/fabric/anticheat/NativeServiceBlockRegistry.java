package me.copimine.fabric.anticheat;

import java.lang.reflect.Field;
import java.util.*;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.MaterialType;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.*;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.util.IdTable;
import com.github.retrooper.packetevents.util.VersionRange;
import com.github.retrooper.packetevents.util.mappings.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Proposed exact-protocol native service-block registry extension; no substitution with vanilla IDs.
 * Must pass isolated TCP/Grim and all vanilla map regression before any production integration.
 * Only the three registered CopiMine one-state full cubes are considered.
 */
public final class NativeServiceBlockRegistry {
 static final Set<String> ALLOWED=Set.of("copimine:bank_terminal","copimine:election_tribune","copimine:artifact_shop_counter");
 private static boolean installed;
 private NativeServiceBlockRegistry(){}
 static Object field(Class<?> owner,Object instance,String name)throws ReflectiveOperationException{
  Field field=owner.getDeclaredField(name);field.setAccessible(true);return field.get(instance);
 }
 static void check(boolean yes,String why){if(!yes)throw new IllegalStateException(why);}
 static List<WrappedBlockState> vanilla(ClientVersion version){
  var n=new ArrayList<WrappedBlockState>();
  for(Block block:BuiltInRegistries.BLOCK){
   var id=BuiltInRegistries.BLOCK.getKey(block);
   if(!id.getNamespace().equals("minecraft"))continue;
   var type=StateTypes.getById(version,BuiltInRegistries.BLOCK.getId(block));
   check(type!=null&&type.getMapped().getName().toString().equals(id.toString()),"vanilla block mismatch "+id);
   for(var state:block.getStateDefinition().getPossibleStates()){
    int raw=Block.getId(state);var mapped=WrappedBlockState.getByGlobalId(version,raw,false);
    check(mapped.getGlobalId()==raw&&mapped.getType()==type,"vanilla state mismatch "+id+" #"+raw);
    n.add(mapped);
   }
  }
  return n;
 }
 record Native(String id,int blockId,int stateId,StateType type,WrappedBlockState state){}
 public static synchronized boolean fallbackSafe(){
   if(installed)return false;
   try{
    ClientVersion v=PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
    if(v!=ClientVersion.V_26_4)return false;
    vanilla(v);
    for(String id:ALLOWED){
      var b=BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));int rawBlock=BuiltInRegistries.BLOCK.getId(b),rawState=Block.getId(b.defaultBlockState());
      if(StateTypes.getRegistry().getByName(v,id)!=null||StateTypes.getById(v,rawBlock)!=null||WrappedBlockState.getByGlobalId(v,rawState,false).getGlobalId()==rawState)return false;
    }
    return true;
   }catch(RuntimeException failure){return false;}
 }
 @SuppressWarnings({"unchecked","rawtypes"})
 public static synchronized void install(MinecraftServer server)throws ReflectiveOperationException{
  if(installed)return;
  ClientVersion version=PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
  check(version==ClientVersion.V_26_4,"protocol mismatch");
  var prior=vanilla(version);
  var registry=StateTypes.getRegistry();var builder=registry.getTypesBuilder();
  int typeIndex=builder.getDataIndex(version);
  byte stateIndex=(byte)field(WrappedBlockState.class,WrappedBlockState.getDefaultState(version,StateTypes.STONE,false),"mappingsIndex");
  var names=(Map<String,StateType.Mapped>[])field(VersionedRegistry.class,registry,"typeNames");
  var entries=(Set<StateType.Mapped>)field(VersionedRegistry.class,registry,"entries");
  var blockIds=(IdTable<StateType.Mapped>)field(VersionedRegistry.class,registry,"typeIdTable");
  var strings=(Map<String,WrappedBlockState>[])field(WrappedBlockState.class,null,"BY_STRING");
  var defaults=(Map<StateType,WrappedBlockState>[])field(WrappedBlockState.class,null,"DEFAULT_STATES");
  var intoStrings=(Map<WrappedBlockState,String>[])field(WrappedBlockState.class,null,"INTO_STRING");
  var intoIds=(Map<WrappedBlockState,Integer>[])field(WrappedBlockState.class,null,"INTO_ID");
  var stateIds=(IdTable<WrappedBlockState>)field(WrappedBlockState.class,null,"BY_ID");
  var world=server.overworld();var pos=BlockPos.ZERO;
  List<Native> proposed=new ArrayList<>();
  for(String id:ALLOWED.stream().sorted().toList()){
   Block block=BuiltInRegistries.BLOCK.getValue(Identifier.parse(id));int rawBlock=BuiltInRegistries.BLOCK.getId(block);
   check(BuiltInRegistries.BLOCK.getKey(block).toString().equals(id),"native ID missing "+id);
   BlockState value=block.defaultBlockState();int rawState=Block.getId(value);
   var collision=value.getCollisionShape(world,pos).toAabbs();
   check(block.getStateDefinition().getPossibleStates().size()==1&&value.getValues().findAny().isEmpty(),"not single state "+id);
   check(collision.size()==1&&collision.getFirst().equals(new AABB(0,0,0,1,1,1))&&value.isCollisionShapeFullBlock(world,pos)&&!value.isAir()&&value.getFluidState().isEmpty()&&!value.canBeReplaced(),"native block not exact solid full cube "+id);
   check(block.getFriction()==.6f&&block.getSpeedFactor()==1f&&block.getJumpFactor()==1f,"native block movement material mismatch "+id);
   check(value.getDestroySpeed(world,pos)>=0&&Float.isFinite(value.getDestroySpeed(world,pos))&&Float.isFinite(block.getExplosionResistance()),"unsupported hardness/resistance "+id);
   check(registry.getByName(version,id)==null&&registry.getById(version,rawBlock)==null&&stateIds.lookup(stateIndex,rawState)==null&&strings[stateIndex].get(id)==null,"existing type/state collision "+id);
   int size=Math.max(builder.getVersions().length,typeIndex+1);
   int[] ids=new int[size];Arrays.fill(ids,-1);ids[typeIndex]=rawBlock;
   var data=new TypesBuilderData(new ResourceLocation(id),ids,builder,new VersionRange(version));
   // Native full cube uses standard stone movement/interaction parameters; hardness/resistance/tool are actual values.
   var type=new StateType(data,block.getExplosionResistance(),value.getDestroySpeed(world,pos),true,true,false,value.requiresCorrectToolForDrops(),false,MaterialType.STONE);
   check(type.getMapped().getId(version)==rawBlock&&type.getMapped().getName().toString().equals(id),"type id construction");
   var mapped=new WrappedBlockState(type,Collections.emptyMap(),rawState,stateIndex);
   proposed.add(new Native(id,rawBlock,rawState,type,mapped));
   System.out.println("R119_NATIVE_BLOCK "+id+" type="+rawBlock+" state="+rawState+" hardness="+value.getDestroySpeed(world,pos)+" resistance="+block.getExplosionResistance()+" correctTool="+value.requiresCorrectToolForDrops()+" tags="+block.builtInRegistryHolder().tags().map(k->k.location().toString()).sorted().toList());
  }
  check(proposed.size()==3,"incomplete block set");
  // Replace only the exact-version slot, not a shared vanilla map or another protocol version.
  var oldNames=names[typeIndex];var oldStrings=strings[stateIndex];var oldDefaults=defaults[stateIndex];
  var oldIntoStrings=intoStrings[stateIndex];var oldIntoIds=intoIds[stateIndex];
  var oldBlockRaw=blockIds.get(typeIndex);var oldStateRaw=stateIds.get(stateIndex);
  // IdTable.get exposes its internally shifted (-1 sentinel) array; put expects unshifted IDs.
  var oldBlockNegative=(StateType.Mapped)oldBlockRaw[0];var oldStateNegative=(WrappedBlockState)oldStateRaw[0];
  var oldBlockArray=Arrays.copyOfRange(oldBlockRaw,1,oldBlockRaw.length);
  var oldStateArray=Arrays.copyOfRange(oldStateRaw,1,oldStateRaw.length);
  var nextNames=new HashMap<>(oldNames);var nextStrings=new HashMap<>(oldStrings);var nextDefaults=new HashMap<>(oldDefaults);
  var nextIntoStrings=new HashMap<>(oldIntoStrings);var nextIntoIds=new HashMap<>(oldIntoIds);
  var blockArray=Arrays.copyOf(oldBlockArray,Math.max(oldBlockArray.length,proposed.stream().mapToInt(Native::blockId).max().orElseThrow()+1));
  var stateArray=Arrays.copyOf(oldStateArray,Math.max(oldStateArray.length,proposed.stream().mapToInt(Native::stateId).max().orElseThrow()+1));
  for(var n:proposed){
   nextNames.put(n.id,n.type.getMapped());blockArray[n.blockId]=n.type.getMapped();
   nextStrings.put(n.id,n.state);stateArray[n.stateId]=n.state;
   nextDefaults.put(n.type,n.state);nextIntoStrings.put(n.state,n.id);nextIntoIds.put(n.state,n.stateId);
  }
  boolean blockMutable=blockIds.isMutable(),stateMutable=stateIds.isMutable();
  try{
   blockIds.mutable();stateIds.mutable();
   names[typeIndex]=Map.copyOf(nextNames);blockIds.put(typeIndex,blockArray);blockIds.put(typeIndex,-1,oldBlockNegative);
   strings[stateIndex]=Map.copyOf(nextStrings);defaults[stateIndex]=Map.copyOf(nextDefaults);
   intoStrings[stateIndex]=Map.copyOf(nextIntoStrings);intoIds[stateIndex]=Map.copyOf(nextIntoIds);stateIds.put(stateIndex,stateArray);stateIds.put(stateIndex,-1,oldStateNegative);
   for(var n:proposed)entries.add(n.type.getMapped());
   check(blockIds.lookup(typeIndex,-1)==oldBlockNegative&&stateIds.lookup(stateIndex,-1)==oldStateNegative,"negative sentinel changed");
   for(var n:proposed){
    var byId=WrappedBlockState.getByGlobalId(version,n.stateId,false);
    check(registry.getByName(version,n.id)==n.type.getMapped()&&StateTypes.getById(version,n.blockId)==n.type,"type lookup "+n.id);
    check(byId==n.state&&byId.toString().equals(n.id)&&WrappedBlockState.getByString(version,n.id,false)==n.state&&WrappedBlockState.getDefaultState(version,n.type,false)==n.state,"state lookup "+n.id);
   }
   var after=vanilla(version);check(after.size()==prior.size(),"vanilla count changed");for(int i=0;i<after.size();i++)check(after.get(i)==prior.get(i),"vanilla state object changed "+i);installed=true;
   System.out.println("R119_NATIVE_BLOCK_MAP_READY blocks=3 vanillaStates="+prior.size());
  }catch(Throwable failure){
   names[typeIndex]=oldNames;blockIds.put(typeIndex,oldBlockArray);blockIds.put(typeIndex,-1,oldBlockNegative);strings[stateIndex]=oldStrings;defaults[stateIndex]=oldDefaults;
   intoStrings[stateIndex]=oldIntoStrings;intoIds[stateIndex]=oldIntoIds;stateIds.put(stateIndex,oldStateArray);stateIds.put(stateIndex,-1,oldStateNegative);
   for(var n:proposed)entries.remove(n.type.getMapped());
   throw failure;
  }finally{if(!blockMutable)blockIds.immutable();if(!stateMutable)stateIds.immutable();}
 }
}
