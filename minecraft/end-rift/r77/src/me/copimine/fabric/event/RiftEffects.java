package me.copimine.fabric.event;

import java.lang.reflect.Field;
import java.util.*;import net.minecraft.server.MinecraftServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import me.copimine.fabric.RiftMobs.*;
import static net.minecraft.core.particles.ParticleTypes.*;

/** Shared cues are sampled from actual cast clocks. Private duel cues have exactly one recipient. */
final class RiftEffects {
 static final System.Logger LOG=System.getLogger("CopiMine/RiftEffects");
 static final DustParticleOptions[] TINT={
  new DustParticleOptions(0x71dfee,1.08f),new DustParticleOptions(0xdb79ff,1.12f),
  new DustParticleOptions(0xff7832,1.22f),new DustParticleOptions(0xb289ff,1.17f)};
 static final Field SEAL=seal();
 static Field seal(){try{var f=RiftService.class.getDeclaredField("lastSeal");f.setAccessible(true);return f;}catch(ReflectiveOperationException e){return null;}}
 static int lastCast=-1,lastAge=-1,lastPlates=-1,lastMode=-1,previousId=-1,lastRamId=-1;
 static long lastCrackTick=-1000L;
 static String lastFamily="";
 static int familyTime;
 static void point(ServerLevel w,ParticleOptions type,Vec3 v){
  w.sendParticles(type,v.x,v.y,v.z,1,0,0,0,0);
 }
 static void burst(ServerLevel w,Vec3 p,ParticleOptions fx,int count,double spread){
  w.sendParticles(fx,p.x,p.y,p.z,count,spread,.18,spread,.045);
 }
 static void landing(ServerLevel w,Vec3 v){
  for(int i=0;i<14;i++){
   double a=i*Math.PI*2/14.;
   var p=v.add(Math.cos(a)*2.3,.14,Math.sin(a)*2.3);
   burst(w,p,i%2==0?CLOUD:ASH,2,.18);
  }
  burst(w,v.add(0,.2,0),SMALL_FLAME,14,.85);
  w.playSound(null,BlockPos.containing(v),SoundEvents.ANVIL_LAND,SoundSource.HOSTILE,.9f,.52f);
 }
 static void fracture(ServerLevel w,BlockPos p,int i){
  fracture(w,p,Blocks.DEEPSLATE_TILES.defaultBlockState(),i);
 }
 static void fracture(ServerLevel w,BlockPos p,BlockState state,int i){
  if(i%24!=0)return;
  var v=Vec3.atCenterOf(p);
  burst(w,v,REVERSE_PORTAL,5,.38);
  burst(w,v,new BlockParticleOption(BLOCK,state),6,.38);
  if(i%720==0&&w.getGameTime()-lastCrackTick>=6){
   lastCrackTick=w.getGameTime();
   w.playSound(null,p,SoundEvents.ANVIL_LAND,SoundSource.HOSTILE,.9f,.58f);
  }
 }
 // Clear the edge of the dismantled forge before measuring lift and landing.
 static void recall(ServerLevel w,Guardian g,ArenaConfig a){
  var from=g.position();
  for(int j=0;j<=8;j++){
   double theta=(j-1)*Math.PI*.25;
   double d=j==0?0:6;
   var v=new Vec3(a.x()+d*Math.cos(theta),a.y()+.002,a.z()+d*Math.sin(theta));
   var box=g.getBoundingBox().move(v.subtract(from)).inflate(.18,0,.18);
   if(!w.noCollision(g,box)||w.containsAnyLiquid(box)||!w.getEntities(g,box,e->e instanceof net.minecraft.world.entity.LivingEntity&&e.isAlive()).isEmpty())continue;
   boolean solid=true;
   for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
    var pos=BlockPos.containing(v).offset(x,-1,z);
    if(!w.hasChunkAt(pos)||!w.getBlockState(pos).isFaceSturdy(w,pos,Direction.UP))solid=false;
   }
   if(!solid)continue;
   for(int i=0;i<6;i++)burst(w,from.add(0,.55+i*.55,0),i%2==0?REVERSE_PORTAL:PORTAL,5,.28);
   for(int i=0;i<16;i++){
    double u=i/16.;var p=from.lerp(v,u).add(0,1.3+Math.sin(Math.PI*u)*2.1,0);
    point(w,i<8?TINT[2]:TINT[3],p);
   }
   burst(w,from.add(0,1.2,0),SMALL_FLAME,26,.76);
   g.setDeltaMovement(Vec3.ZERO);g.setPos(v);g.resetFallDistance();
   for(int i=0;i<12;i++){
    double ang=i*Math.PI*2/12.;
    var ring=v.add(Math.cos(ang)*2.2,.14,Math.sin(ang)*2.2);
    burst(w,ring,i%2==0?CLOUD:REVERSE_PORTAL,2,.14);
   }
   burst(w,v.add(0,1.2,0),REVERSE_PORTAL,31,.91);
   w.playSound(null,g.blockPosition(),SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.HOSTILE,1.2f,.55f);
   return;
  }
  LOG.log(System.Logger.Level.WARNING,"RIFT_RECALL no clear floor candidate around arena center "+a.x()+","+a.y()+","+a.z());
 }
 static void tick(MinecraftServer s){
  var r=RiftService.get();
  if(!r.active()||r.arena()==null){
   previousId=lastCast=lastAge=lastPlates=lastMode=lastRamId=-1;
   lastFamily="";familyTime=0;
   return;
  }
  var bossWorld=r.bossWorld();
  if(r.wave()==6&&s.getTickCount()%3==0&&bossWorld!=null)ram(r,bossWorld);
  Guardian g=r.bossMob();if(g==null||!g.isAlive()||!(g.level() instanceof ServerLevel w))return;
  if(previousId!=g.getId()){lastAge=lastCast=-1;lastFamily="";familyTime=0;previousId=g.getId();}
  int c=g.cast(),phase=Math.clamp(g.phase(),0,3),t=Math.max(0,(int)g.castAge(0)),length=g.castTicks();
  var base=g.position();double h=Math.clamp(g.getBbHeight(),2.4,8.0),yaw=Math.toRadians(g.yBodyRot);
  var forward=new Vec3(-Math.sin(yaw),0,Math.cos(yaw));var side=new Vec3(forward.z,0,-forward.x);
  var chest=base.add(0,h*.69,0).add(forward.scale(.45));
  var tint=TINT[phase];
  String family="";
  if(phase==3&&SEAL!=null)try{
   var v=((LastSealController)SEAL.get(r)).activeFamily();if(v!=null)family=v.name();
  }catch(IllegalAccessException ignored){}
  if(!family.equals(lastFamily)){familyTime=0;lastFamily=family;}
  if(!family.isEmpty()&&familyTime++%3==0){
   double u=familyTime*.17;
   for(int i=0;i<5;i++){
    double a=u+i*Math.PI*.4;
    Vec3 v=switch(family){
     case "SWEEP360"->base.add(2.5*Math.cos(a),.28,2.5*Math.sin(a));
     case "GRAB_THROW"->chest.add(side.scale(1.3+.3*Math.cos(a))).add(forward.scale(.85+.6*Math.sin(a))).add(0,.18*i,0);
     case "ERUPTION"->base.add(1.6*Math.cos(a),.15+1.85*(.5-.5*Math.cos((.3*i+u)*Math.PI)),1.6*Math.sin(a));
     case "RING_WAVES"->base.add((1.45+.45*Math.sin(u))*Math.cos(a),.65,(1.45+.45*Math.sin(u))*Math.sin(a));
     case "BEAM"->chest.add(forward.scale(.7+.24*i)).add(side.scale(.25*Math.sin(a))).add(0,.25*Math.cos(a),0);
     default->chest.add(1.7*Math.cos(a),.65*Math.sin(2*a),1.7*Math.sin(a));
    };
    point(w,i==0?END_ROD:tint,v);
   }
  }
  int impact=(int)(length*.56);String kind="CHANNEL";
  for(var skill:GuardianDirector.Skill.values())if(skill.id==c){impact=skill.impact;kind=skill.name();break;}
  if(c==0||length<2||t>=length){lastAge=t;lastCast=c;return;}
  boolean castChanged=c!=lastCast;
  if(castChanged||t<lastAge){
   lastAge=-1;
   burst(w,chest,tint,7,.3);
  }
  if(!castChanged&&t==lastAge)return;
  boolean hit=t>=impact&&lastAge<impact;lastCast=c;lastAge=t;
  double u=Math.clamp((double)t/Math.max(1,impact),0,1);
  if(hit){
   burst(w,kind.equals("SLAM")||kind.equals("CRUSH")?base.add(0,.12,0):chest,phase==2?SMALL_FLAME:ELECTRIC_SPARK,13,.67);
  }
  if(t%3!=0)return;
  if(c==27&&length>144){
   // Smooth advancing square perimeter front across all 4 sides, keeping the combat deck legible.
   double radius=(t-195)/6.6;
   if(radius>1&&radius<=r.arena().radius()){
    var a=r.arena();
    double shift=(t*.08)%1.0;
    for(int k=0;k<4;k++){
     double along=((k+shift)/4.0*2.0-1.0)*radius;
     for(int sgn=0;sgn<4;sgn++){
      double ox=switch(sgn){case 0->radius;case 1->-radius;default->along;};
      double oz=switch(sgn){case 2->radius;case 3->-radius;default->along;};
      var p=new Vec3(a.x()+ox,a.y()+.21,a.z()+oz);
      burst(w,p,SMALL_FLAME,2,.18);
      if((k+sgn)%2==0)point(w,ASH,p.add(0,.56,0));
     }
    }
    if(t%18==0)w.playSound(null,BlockPos.containing(a.x(),a.y(),a.z()),SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(),SoundSource.HOSTILE,.6f,.48f);
   }
  }
  if(t>impact+8&&length<145)return;
  for(int i=0;i<4;i++){
   double a=(t-i)*.21,sign=(i%2)*2-1;
   Vec3 p=switch(kind){
    case "SWIPE","CLEAVE"->chest.add(side.scale(Math.sin(4*u-2-i*.11)*1.8)).add(forward.scale(.65+Math.cos(4*u-2))).add(0,kind.equals("CLEAVE")?1.15-1.6*u:0,0);
    case "CRUSH","SLAM"->base.add(side.scale(sign*(1+u))).add(0,.1+Math.sin(Math.PI*u)*(.4+i*.19),0).add(forward.scale(i*.47));
    case "SHOVE"->chest.add(side.scale((i-1.5)*.51)).add(forward.scale(.5+u*.88));
    case "BEAM","CHEST"->chest.add(side.scale((1.15-u)*Math.sin(a+i))).add(0,(1.15-u)*Math.cos(a+i),0).add(forward.scale(.6+u));
    case "FAN"->chest.add(side.scale((i-1.5)*u)).add(forward.scale(1.4-Math.abs(i-1.5)*.37));
    case "FURNACE"->base.add(1.54*Math.sin(a+i),.35+u*h,1.54*Math.cos(a+i));
    default->chest.add(side.scale(sign*(1.04+.35*Math.cos(a)))).add(forward.scale(.15)).add(0,.43*Math.sin(a+i),0);
   };
   point(w,i==0?(phase==2?SMALL_FLAME:END_ROD):tint,p);
  }
 }
 static void ram(RiftService r,ServerLevel w){
  var a=r.arena();var box=new AABB(a.x()-40,a.y()-5,a.z()-40,a.x()+40,a.y()+26,a.z()+40);
  var list=w.getEntitiesOfClass(Ram.class,box,e->e.isAlive());
  if(list.isEmpty()){lastRamId=lastPlates=lastMode=-1;return;}
  var m=list.getFirst();int plates=m.armour(),mode=m.mode();var v=m.position();
  if(m.getId()!=lastRamId){lastRamId=m.getId();lastPlates=plates;lastMode=mode;}
  if(lastPlates>plates){burst(w,v.add(0,1.2,0),ELECTRIC_SPARK,18,.77);burst(w,v.add(0,.9,0),CRIT,12,.54);}
  if(mode==4&&lastMode!=4)burst(w,v.add(0,.25,0),WHITE_ASH,14,.91);
  lastPlates=plates;lastMode=mode;
  if(mode==3){burst(w,v.add(0,.22,0),CLOUD,3,.48);return;}
  if(plates<=0||mode>2||w.getGameTime()%2!=0)return;
  var towers=w.getEntitiesOfClass(Tower.class,box,e->e.isAlive()&&e.form()==5&&e.progress(0)>.97);
  if(towers.size()!=1)return;
  var target=towers.getFirst().position();
  var raw=target.subtract(v).multiply(1,0,1);
  if(raw.lengthSqr()<1e-6)return;
  var n=raw.normalize();
  var aim=target.add(n.scale(8.7));
  var below=BlockPos.containing(aim).below();
  if(a.distanceSqr(aim.x,aim.z)>Math.pow(a.radius()-1,2)||!w.hasChunkAt(below)||!w.getBlockState(below).isFaceSturdy(w,below,Direction.UP))return;
  boolean brace=mode==2;
  long gt=w.getGameTime();
  for(int i=-2;i<=2;i++){
   double pulse=brace?.08*Math.sin(gt*.45+Math.abs(i)*.7):0;
   var p=aim.add(n.scale(.37*Math.abs(i))).add(-n.z*.42*i,.12+pulse,n.x*.42*i);
   ParticleOptions dot=brace?(((gt/2+i)&1)==0?ELECTRIC_SPARK:FLAME):(mode==1?ELECTRIC_SPARK:TINT[0]);
   point(w,dot,p);
  }
  double shift=((gt*.12)%1.0);
  for(int i=0;i<4;i++){
   double f=(i+shift)/4.0;
   var cPos=new Vec3(v.x+(target.x-v.x)*f,v.y+.18,v.z+(target.z-v.z)*f);
   point(w,brace?FLAME:(i%2==0?ELECTRIC_SPARK:TINT[0]),cPos);
  }
 }
}
