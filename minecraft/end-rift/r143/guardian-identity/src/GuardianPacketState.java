package me.copimine.fabric.anticheat;
import java.util.*;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import me.copimine.fabric.RiftMobs;
import ac.grim.grimac.utils.data.packetentity.PacketEntity;
import com.github.retrooper.packetevents.protocol.entity.data.*;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;

/** Native Guardian synchronized fields mirrored by Grim's own metadata transaction. */
public final class GuardianPacketState {
 private GuardianPacketState(){}
 public record State(boolean valid,long generation,int role,int phase,int cast,long castStart,int castTicks){
  public static final State DEFAULT=new State(true,0,0,0,0,0,0);
  public boolean receiverAnchored(long clientGameTime){
   return valid&&phase==0&&cast==1&&((float)(clientGameTime-castStart))<440;
  }
 }
 public interface Access{
  State copimine$guardianState();
  void copimine$guardianState(State state);
 }
 record Layout(int gen,int role,int phase,int cast,int start,int ticks){}
 private static volatile Layout layout;
 static int index(Class<?> type,String field,EntityDataSerializer<?> serializer)throws ReflectiveOperationException{
  var f=type.getDeclaredField(field);f.setAccessible(true);var a=(EntityDataAccessor<?>)f.get(null);
  if(a.serializer()!=serializer||a.id()<0||a.id()>254)throw new IllegalStateException("Guardian metadata serializer "+field);
  return a.id();
 }
 public static void certify(){
  try{
   var a=RiftMobs.Actor.class;var g=RiftMobs.Guardian.class;
   var l=new Layout(index(a,"GENERATION",EntityDataSerializers.LONG),index(a,"ROLE",EntityDataSerializers.INT),
    index(g,"PHASE",EntityDataSerializers.INT),index(g,"CAST",EntityDataSerializers.INT),
    index(g,"CAST_START",EntityDataSerializers.LONG),index(g,"CAST_TICKS",EntityDataSerializers.INT));
   if(Set.of(l.gen,l.role,l.phase,l.cast,l.start,l.ticks).size()!=6)throw new IllegalStateException("duplicate Guardian metadata IDs");
   layout=l;System.out.println("COPIMINE_PE_GUARDIAN_META "+l);
  }catch(ReflectiveOperationException ex){throw new IllegalStateException("Guardian metadata layout changed",ex);}
 }
 public static boolean isGuardian(PacketEntity e){
  if(e==null)return false;
  var row=RiftlingTypeMapping.geometry(e.getType(),ClientVersion.V_26_4);
  return row!=null&&"copimine:rift_guardian".equals(row.name());
 }
 public static State read(PacketEntity e){
  if(!isGuardian(e)||layout==null||!(e instanceof Access a))return null;
  return a.copimine$guardianState();
 }
 public static void applied(PacketEntity e,List<EntityData<?>> fields){
  if(!isGuardian(e)||layout==null||!(e instanceof Access a))return;
  var s=a.copimine$guardianState();var l=layout;
  boolean valid=s.valid;long gen=s.generation,start=s.castStart;int role=s.role,phase=s.phase,cast=s.cast,ticks=s.castTicks;
  for(var f:fields){
   int id=f.getIndex();
   if(id==l.gen||id==l.start){
    if(f.getType()!=EntityDataTypes.LONG||!(f.getValue() instanceof Long value)){valid=false;continue;}
    if(id==l.gen)gen=value;else start=value;
   }else if(id==l.role||id==l.phase||id==l.cast||id==l.ticks){
    if(f.getType()!=EntityDataTypes.INT||!(f.getValue() instanceof Integer value)){valid=false;continue;}
    if(id==l.role)role=value;else if(id==l.phase)phase=value;else if(id==l.cast)cast=value;else ticks=value;
   }
  }
  a.copimine$guardianState(new State(valid,gen,role,phase,cast,start,ticks));
 }
}
