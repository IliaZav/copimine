import java.nio.ByteBuffer;
import java.util.UUID;
import me.copimine.fabric.anticheat.GuardianLeaseState;
import me.copimine.fabric.anticheat.GuardianHardHull;
import ac.grim.grimac.utils.collisions.datatypes.SimpleCollisionBox;
public class GuardianLeaseAndShapeTrial {
 static int tests;
 static void ok(boolean b){if(!b)throw new AssertionError("case "+tests);tests++;}
 static byte[] wire(int id,long gen,long tick,int life){ByteBuffer b=ByteBuffer.allocate(22);int iv=id;while((iv&~127)!=0){b.put((byte)((iv&127)|128));iv>>>=7;}b.put((byte)iv);b.putLong(gen).putLong(tick).put((byte)life);return java.util.Arrays.copyOf(b.array(),b.position());}
 static boolean approx(double a,double b){return Math.abs(a-b)<1e-10;}
 public static void main(String[] args){
  var time=new java.util.concurrent.atomic.AtomicLong(100);var state=new GuardianLeaseState(time::get);var id=UUID.randomUUID();var other=UUID.randomUUID();String world="rift";
  var data=GuardianLeaseState.Wire.decode(wire(167,31,100,28));ok(data!=null&&data.id()==167&&data.life()==28);
  ok(GuardianLeaseState.Wire.decode(wire(167,0,100,28))==null);ok(GuardianLeaseState.Wire.decode(wire(167,31,-1,28))==null);ok(GuardianLeaseState.Wire.decode(wire(167,31,100,37))==null);ok(GuardianLeaseState.Wire.decode(wire(-1,31,100,28))==null);ok(GuardianLeaseState.Wire.decode(new byte[24])==null);
  ok(state.activeId(world,true)==-1);ok(state.accept(data,world,true));ok(!state.binds(world,true,167,31,id,16));ok(state.binds(world,true,167,31,id,0));ok(state.binds(world,true,167,31,id,35));ok(!state.binds(world,true,167,31,other,0));ok(!state.binds(world,true,168,31,id,0));ok(!state.binds(world,true,167,32,id,0));ok(!state.binds("elsewhere",true,167,31,id,0));ok(!state.binds(world,false,167,31,id,0));ok(!state.accept(new GuardianLeaseState.Wire(167,31,99,28),world,true));
  for(int n=0;n<28;n++)state.endClientTick();ok(state.activeId(world,true)==167);state.endClientTick();ok(state.activeId(world,true)==-1);
  ok(state.accept(new GuardianLeaseState.Wire(167,31,112,28),world,true));ok(state.binds(world,true,167,31,id,5));ok(state.accept(new GuardianLeaseState.Wire(168,32,1,28),world,true));ok(state.binds(world,true,168,32,other,0));state.clear();ok(state.activeId(world,true)==-1);
  long sent=time.get();ok(state.accept(data,world,true,sent));time.addAndGet(1_450_000_001L);ok(state.activeId(world,true)==-1); // no client tick packets: wall bound still expires
  ok(!state.accept(data,world,true,sent)); // stale transaction cannot resurrect old lease
  ok(state.accept(new GuardianLeaseState.Wire(167,31,112,28),world,true,time.get()));ok(state.activeId(world,true)==167);state.clear();
  var hull=GuardianHardHull.definite(new SimpleCollisionBox(0,63,0,0,63,0),2.6,5,2.6);ok(hull!=null);ok(approx(hull.minX,-1.3)&&approx(hull.maxY,68));
  var top=new SimpleCollisionBox(-.3,68,-.3,.3,69.8,.3);ok(approx(hull.collideY(top,-.0784),0));ok(approx(hull.collideY(top,.2),.2));
  var side=new SimpleCollisionBox(1.3,63,-.3,1.9,64.8,.3);ok(approx(hull.collideX(side,-.4),0));ok(approx(hull.collideX(side,.4),.4));
  var far=new SimpleCollisionBox(3,68,3,3.6,69.8,3.6);ok(!hull.isCollided(far));ok(approx(hull.collideY(far,-.0784),-.0784));
  var moving=GuardianHardHull.definite(new SimpleCollisionBox(0,63,0,.2,63,.1),2.6,5,2.6);ok(moving!=null&&approx(moving.minX,-1.1)&&approx(moving.maxX,1.3)&&approx(moving.maxY,68));ok(approx(moving.collideY(top,-.0784),0));
  ok(GuardianHardHull.definite(new SimpleCollisionBox(0,63,0,10,63,10),2.6,5,2.6)==null);ok(GuardianHardHull.definite(new SimpleCollisionBox(0,63,0,0,69,0),2.6,5,2.6)==null);
  System.out.println("GUARDIAN_LEASE_SHAPE_PASS checks="+tests+" nativeGrimCollideAxes=true exactLifetime=true noSweptPhantom=true");
 }
}
