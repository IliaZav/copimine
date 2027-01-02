import java.lang.reflect.*;
import java.util.*;
import com.google.common.collect.ImmutableList;
import me.copimine.fabric.RiftMobs;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.*;
import net.minecraft.network.syncher.*;
import sun.misc.Unsafe;

/** Actual native inherited LivingEntity.doPush -> Entity.push and exact new override.
 * Fixture allocates minimal real native objects without a Level, client or server; the tested push method is unmodified.
 */
public final class GripPassiveTrial {
 static final Unsafe U;
 static {try{var f=Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);U=(Unsafe)f.get(null);}catch(Exception e){throw new ExceptionInInitializerError(e);}}
 static int checks;
 static void ok(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static Field f(Class<?> c,String n)throws Exception{var v=c.getDeclaredField(n);v.setAccessible(true);return v;}
 static void set(Entity e,String field,Object value)throws Exception{f(Entity.class,field).set(e,value);}
 static <E extends Entity>E allocate(Class<E> c,double x,double z,double width,double height)throws Exception{
    E e=(E)U.allocateInstance(c);set(e,"position",new Vec3(x,64,z));set(e,"deltaMovement",Vec3.ZERO);set(e,"passengers",ImmutableList.of());
    e.setBoundingBox(new AABB(x-width/2,64,z-width/2,x+width/2,64+height,z+width/2));return e;
 }
 /** Only stand-in behavior is target's pushability; native position, push(DDD), impulse/velocity and collision math untouched. */
 static final class Peer extends Entity {
    Peer(){super(null,null);throw new AssertionError("only allocated headlessly");}
    public boolean isPushable(){return true;}
    protected void defineSynchedData(SynchedEntityData.Builder b){}
    protected void readAdditionalSaveData(ValueInput input){}
    protected void addAdditionalSaveData(ValueOutput output){}
    public boolean hurtServer(ServerLevel world,DamageSource source,float dmg){throw new AssertionError("not a combat fixture");}
 }
 @SuppressWarnings("unchecked") static <T>SynchedEntityData.DataItem<T> item(Class<?> c,String name,T value)throws Exception{return new SynchedEntityData.DataItem<>((EntityDataAccessor<T>)f(c,name).get(null),value);}
 static RiftMobs.Tentacle tentacle(int role,int stage,double x,double z)throws Exception{
    var t=allocate(RiftMobs.Tentacle.class,x,z,role==21?1.5:1.6,role==21?1.55:3.15);
    var entries=List.of(item(RiftMobs.Actor.class,"ROLE",role),item(RiftMobs.Actor.class,"VARIANT",stage),item(LivingEntity.class,"DATA_HEALTH_ID",20f));
    int len=entries.stream().mapToInt(i->i.getAccessor().id()+1).max().orElseThrow();var data=new SynchedEntityData.DataItem<?>[len];for(var e:entries)data[e.getAccessor().id()]=e;
    var ctor=SynchedEntityData.class.getDeclaredConstructor(SyncedDataHolder.class,SynchedEntityData.DataItem[].class);ctor.setAccessible(true);set(t,"entityData",ctor.newInstance(t,data));return t;
 }
 static final Method PUSH;
 static {try{PUSH=LivingEntity.class.getDeclaredMethod("doPush",Entity.class);PUSH.setAccessible(true);}catch(Exception e){throw new ExceptionInInitializerError(e);}}
 static double nativePush(RiftMobs.Tentacle t,Peer p)throws Exception{ok(t.getBoundingBox().intersects(p.getBoundingBox()),"fixture not overlapping");PUSH.invoke(t,p);return p.getDeltaMovement().horizontalDistance();}
 public static void main(String[] args)throws Exception{
    SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
    // Native vanilla control: boat's ordinary pushability + base Entity.push remain enabled.
    var ordinary=allocate(Boat.class,.5,0,1.375,.5625);var p=allocate(Peer.class,0,0,.6,1.8);p.push(ordinary);
    ok(ordinary.isPushable()&&ordinary.getDeltaMovement().horizontalDistance()>.03&&p.getDeltaMovement().horizontalDistance()>.03,"vanilla boat collision no longer pushes");
    double vanilla=ordinary.getDeltaMovement().horizontalDistance();
    var other=tentacle(24,0,.5,0);var target=allocate(Peer.class,0,0,.6,1.8);double preserved=nativePush(other,target);ok(preserved>.03&&!other.isPushable(),"role24 native inherited push removed");
    var legacy=tentacle(0,0,.5,0);var lpeer=allocate(Peer.class,0,0,.6,1.8);double normalRole=nativePush(legacy,lpeer);ok(normalRole>.03,"other role behavior changed");
    var dim=RiftMobs.Tentacle.class.getDeclaredMethod("getDefaultDimensions",Pose.class);dim.setAccessible(true);
    double max=0;int stages=0;for(int s=0;s<5;s++){
      var t=tentacle(21,s,.5,0);ok(!t.isPushable()&&t.gripStage()==s&&t.role()==21,"role metadata");
      var d=(EntityDimensions)dim.invoke(t,Pose.STANDING);ok(Math.abs(d.width()-1.5)<1e-6&&Math.abs(d.height()-1.55)<1e-6,"grapple hitbox changed");
      ok(t.isPickable()==(s<=1||s==3),"sever pickability changed stage "+s);
      for(int i=0;i<32;i++){
        double angle=i*Math.PI/16,rad=.35+.26*(i%3)/2.;var q=allocate(Peer.class,.5+Math.cos(angle)*rad,Math.sin(angle)*rad,.6,1.8);double got=nativePush(t,q);max=Math.max(max,got);
        if(i==0)System.out.printf(Locale.ROOT,"GRIP_STAGE_NATIVE role=21 stage=%d actualPassiveImpulse=%.7f targetSync=%s%n",s,got,q.needsSync);
      }stages++;
    }
    System.out.printf(Locale.ROOT,"GRIP_PASSIVE_MEASURE role21Max=%.8f role24=%.8f role0=%.8f vanilla=%.8f stages=%d%n",max,preserved,normalRole,vanilla,stages);
    ok(max==0,"RED: nonpushable role21 sends native passive velocity through inherited LivingEntity.doPush: "+max);
    // Direct native motion remains effective (same setter used by authored grip/throw). Not a check exemption.
    var held=allocate(Peer.class,0,0,.6,1.8);held.setDeltaMovement(new Vec3(.22,.31,-.18));ok(held.getDeltaMovement().equals(new Vec3(.22,.31,-.18)),"authored native force setter altered");
    System.out.printf(Locale.ROOT,"GRIP_PASSIVE_PASS checks=%d poses=%d stages=%d role21Max=%.6f role24=%.6f role0=%.6f vanilla=%.6f explicitMotionPreserved=true severPickabilityPreserved=true%n",checks,160,stages,max,preserved,normalRole,vanilla);
 }
}
