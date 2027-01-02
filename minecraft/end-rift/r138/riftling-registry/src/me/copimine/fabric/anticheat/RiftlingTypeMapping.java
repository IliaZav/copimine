package me.copimine.fabric.anticheat;
import java.util.*;
import com.github.retrooper.packetevents.protocol.entity.type.*;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.util.mappings.SimpleTypesBuilderData;
public final class RiftlingTypeMapping {
 private RiftlingTypeMapping(){}
 private record Bind(Map<String,RiftlingRegistrySnapshot.Row> nativeRows,Map<Integer,EntityType> ids,Map<String,EntityType> names,Map<EntityType,RiftlingRegistrySnapshot.Row> shape){}
 private static volatile Bind binding;
 private static Bind active(){
  var r=RiftlingRegistrySnapshot.current();var b=binding;
  if(b!=null && b.nativeRows()==r)return b;
  return refresh();
 }
 private static synchronized Bind refresh(){
  var r=RiftlingRegistrySnapshot.current();var b=binding;
  if(b!=null && b.nativeRows()==r)return b;
  var ids=new HashMap<Integer,EntityType>();var names=new HashMap<String,EntityType>();var shape=new IdentityHashMap<EntityType,RiftlingRegistrySnapshot.Row>();
  for(var row:r.values()){
   var data=new SimpleTypesBuilderData(new ResourceLocation(row.name()),row.rawId()){
    @Override public int getId(ClientVersion v){return v==ClientVersion.V_26_4?super.getId(v):-1;}
   };
   EntityType type=new StaticEntityType(data,EntityTypes.ABSTRACT_CREATURE);ids.put(row.rawId(),type);names.put(row.name(),type);shape.put(type,row);
  }
  return binding=new Bind(r,Map.copyOf(ids),Map.copyOf(names),Collections.unmodifiableMap(shape));
 }
 public static EntityType byId(ClientVersion version,int id){return version==ClientVersion.V_26_4?active().ids().get(id):null;}
 public static EntityType byName(String name){return name==null?null:active().names().get(name);}
 public static RiftlingRegistrySnapshot.Row geometry(EntityType type,ClientVersion version){return type==null||version!=ClientVersion.V_26_4?null:active().shape().get(type);}
}
