package me.copimine.fabric.event;
import net.minecraft.core.BlockPos;import net.minecraft.server.level.*;import net.minecraft.world.phys.*;import net.minecraft.world.entity.*;import java.util.*;
/** One graphically connected private practice only; fixture positions test bodies, never changes blocks, HP or phase. */
public final class NativePracticeEdges {
 static void check(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 static Object field(Object o,String n)throws Exception{var c=o instanceof Class<?> k?k:o.getClass();var f=c.getDeclaredField(n);f.setAccessible(true);return f.get(o instanceof Class<?>?null:o);}
 static void put(ServerPlayer p,Vec3 v){p.connection.teleport(v.x,v.y,v.z,p.getYRot(),p.getXRot());p.setDeltaMovement(Vec3.ZERO);}
 static Vec3 airTile(ServerLevel w,ServerPlayer who,ArenaPhaseBridge.Plan plan,Set<BlockPos> used){
   for(var c:plan.cells()){
    var pos=c.pos();if(pos.getY()!=plan.abyss().deckY+1||used.contains(pos)||!w.getBlockState(pos).isAir()||!w.getBlockState(pos.above()).isAir()||!w.getBlockState(pos.below()).isFaceSturdy(w,pos.below(),net.minecraft.core.Direction.UP))continue;
    var at=Vec3.atBottomCenterOf(pos).add(0,.01,0);if(at.distanceToSqr(new Vec3(plan.inner().x(),at.y,plan.inner().z()))>Math.pow(plan.outer().radius()-3,2))continue;var box=who.getBoundingBox().move(at.subtract(who.position()));
    if(!w.noBlockCollision(who,box)||!w.getEntities(who,box.inflate(.4),e->e instanceof LivingEntity&&e.isAlive()).isEmpty())continue;
    used.add(pos);return at;
   }throw new IllegalStateException("no physical test tile");
 }
 public static void verify(ServerLevel w,RiftService r,List<ServerPlayer> peers,ServerPlayer observer,ServerPlayer foreign)throws Exception{
   check(r.phase()==me.copimine.endevent.domain.EventPhase.BOSS_FINISH&&!r.state().official&&r.bossWorld()==w,"not a real practice finish");
   var bridge=(ArenaPhaseBridge)field(ArenaPhaseBridge.class,"active");var plan=(ArenaPhaseBridge.Plan)field(bridge,"plan");var val=ArenaPhaseBridge.class.getDeclaredMethod("validatePhysical",ServerLevel.class,boolean.class,boolean.class);val.setAccessible(true);val.invoke(bridge,w,true,true);
   var future=new HashSet<BlockPos>();for(var c:plan.cells())if(w.getBlockState(c.pos()).isAir())future.add(c.pos());check(future.size()==16053,"expected all native fragments");
   var all=new ArrayList<>(peers);all.add(observer);var reservations=new ArrayList<AABB>();
   for(var p:all){
     Vec3 pick=null;for(var sl:plan.abyss().landings){pick=PracticeRestoreSafety.safeSlot(w,p,sl,plan.abyss().deckY,future,reservations);if(pick!=null)break;}check(pick!=null,"missing safe setup slot");put(p,pick);reservations.add(p.getBoundingBox());
   }
   var saved=new LinkedHashMap<ServerPlayer,Vec3>();for(var p:all)saved.put(p,p.position());
   var gen=r.state().generation;PracticeRestoreSafety.beforeOccupancyCheck(w,plan,gen);
   for(var p:all)check(p.position().distanceToSqr(saved.get(p))<.000001,"moved a free participant");System.out.println("R104_PRACTICE_EDGE free=4 moved=0");
   check(!r.state().roster.contains(foreign.getUUID()),"foreign peer auto-enrolled");var a=peers.getFirst();check(r.bossParticipant(a),"target not native participant");
   var used=new HashSet<BlockPos>();var aPos=airTile(w,a,plan,used);put(a,aPos);var outsiderHome=foreign.position();var foreignPos=airTile(w,foreign,plan,used);put(foreign,foreignPos);
   PracticeRestoreSafety.beforeOccupancyCheck(w,plan,gen);
   check(a.position().distanceToSqr(aPos)<.000001&&foreign.position().distanceToSqr(foreignPos)<.000001,"partial move with outsider");
   System.out.println("R104_PRACTICE_EDGE outsider=registered-nonrosterPlayer moved=0 participantAtOtherCellMoved=0; original occupancy guard still applies");
   put(foreign,outsiderHome);
   System.out.println("R104_EDGE_DIAG testSource="+aPos+" home="+outsiderHome+" actualGen="+r.state().generation+" bridgeGen="+field(bridge,"generation")+" active="+r.active()+" member="+r.bossParticipant(a)+" isSurvival="+a.gameMode.getGameModeForPlayer()+" matches="+plan.abyss().matches(plan.outer(),w)+" oldRadius="+r.arena().radius()+" planRadius="+plan.outer().radius()+" own="+r.state().roster.contains(a.getUUID()));
   double ex=plan.outer().radius()+9.;var ac=plan.inner();var scope=new AABB(ac.x()-ex,ac.y(),ac.z()-ex,ac.x()+ex,ac.y()+72,ac.z()+ex);
   for(var e:w.getEntitiesOfClass(LivingEntity.class,scope,LivingEntity::isAlive))if(PracticeRestoreSafety.overlaps(future,e.getBoundingBox()))System.out.println("R104_EDGE_OCCUPANT type="+e.getType()+" feet="+e.position()+" bb="+e.getBoundingBox()+" initialPlayer="+(e==a)+" roster="+r.state().roster.contains(e.getUUID())+" seat="+e.isPassenger()+" carrying="+e.isVehicle());
   for(var sl:plan.abyss().landings){Vec3 dest=PracticeRestoreSafety.safeSlot(w,a,sl,plan.abyss().deckY,future,List.of());if(dest!=null){System.out.println("R104_EDGE_DIAG candidate="+dest);break;}}

   PracticeRestoreSafety.beforeOccupancyCheck(w,plan,gen);
   double d=a.position().distanceToSqr(aPos);boolean signed=plan.abyss().landings.stream().anyMatch(sl->Math.abs(a.getX()-sl.x()-.5)<.004&&Math.abs(a.getZ()-sl.z()-.5)<.004&&Math.abs(a.getY()-plan.abyss().deckY-1)<.01);
   check(d>1&&signed&&!PracticeRestoreSafety.overlaps(future,a.getBoundingBox()),"occupant not cleared to a signed existing slot");
   for(var p:all)if(p!=a)check(p.position().distanceToSqr(saved.get(p))<.000001,"unrelated member was moved");
   check(foreign.position().distanceToSqr(outsiderHome)<.000001,"unrelated peer was moved");
   System.out.println("R104_PRACTICE_EDGE singleRegisteredOccupant=1 signedSafeDestination=true untouchedMembers=3 outsiderStillAtHome=true source="+aPos+" destination="+a.position());
   put(a,aPos);System.out.println("R104_PRACTICE_EDGE reinserted one paid participant for *normal* final restoration; no method forces the next gameplay step");
 }
}
