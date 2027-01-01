package me.copimine.fabric.anticheat;
import com.github.retrooper.packetevents.protocol.entity.type.*;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.util.mappings.SimpleTypesBuilderData;
public final class CarrierTypeMapping {
 private CarrierTypeMapping(){}
 private static CarrierRegistrySnapshot.Row bound;
 private static EntityType mapped;
 public static synchronized EntityType type(){
  var row=CarrierRegistrySnapshot.current();
  if(row==null){bound=null;mapped=null;return null;}
  if(row!=bound){
   // Distinct custom identity with native PathfinderMob hierarchy; never use a vanilla alias.
   var data=new SimpleTypesBuilderData(new ResourceLocation(CarrierRegistrySnapshot.NAME),row.rawId()){
    @Override public int getId(ClientVersion v){return v==ClientVersion.V_26_4?super.getId(v):-1;}
   };
   mapped=new StaticEntityType(data,EntityTypes.ABSTRACT_CREATURE);bound=row;
  }
  return mapped;
 }
 public static CarrierRegistrySnapshot.Row geometry(EntityType type,ClientVersion version){
  var row=CarrierRegistrySnapshot.current();
  if(row==null||version!=ClientVersion.V_26_4||type==null||type!=type())return null;
  return row;
 }
}
