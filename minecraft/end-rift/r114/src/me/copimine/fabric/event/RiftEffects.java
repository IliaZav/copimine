package me.copimine.fabric.event;

import java.lang.reflect.Field;
import java.util.*;
import me.copimine.fabric.RiftMobs.*;
import me.copimine.fabric.RiftSounds;
import me.copimine.fabric.SealSceneTimeline;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import static net.minecraft.core.particles.ParticleTypes.*;

/** Shared cues are sampled from actual cast clocks. Private duel cues have exactly one recipient.
 *  R112: adds full theatrical Phase IV (cast == 16) III->IV arena-shattering cinematic server cues,
 *  visual lightning at all 8 shattering wall sections, surround RiftSounds, and raid titles. */
final class RiftEffects {
 static final System.Logger LOG=System.getLogger("CopiMine/RiftEffects");
 static final DustParticleOptions[] TINT={
  new DustParticleOptions(0x71dfee,1.08f),new DustParticleOptions(0xdb79ff,1.12f),
  new DustParticleOptions(0xff7832,1.22f),new DustParticleOptions(0xb289ff,1.17f)};
 static final Field SEAL=seal();
 static Field seal(){try{var f=RiftService.class.getDeclaredField("lastSeal");f.setAccessible(true);return f;}catch(ReflectiveOperationException e){return null;}}
 static int lastCast=-1,lastAge=-1,lastPlates=-1,lastMode=-1,previousId=-1,lastRamId=-1,introBurstId=-1;
 static int lastP4BeatMask=0,lastP4CinId=-1;
 static long lastCrackTick=-1000L;
 static String lastFamily="";
 static int familyTime;
 static void point(ServerLevel w,ParticleOptions type,Vec3 v){
  burst(w,v,type,1,0);
 }
 static void burst(ServerLevel w,Vec3 p,ParticleOptions fx,int count,double spread){
  for(var player:w.players()){
   double d=player.distanceToSqr(p);
   if(d<=96*96)w.sendParticles(player,fx,d>30*30,false,p.x,p.y,p.z,count,spread,spread==0?0:.18,spread,spread==0?0:.045);
  }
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

 /** R112 synchronized III -> IV arena-shattering cinematic spectacle (t = 0..572). */
 private static void tickPhaseFourCinematic(RiftService r, ServerLevel w, Guardian g, int t) {
  if (lastP4CinId != g.getId()) {
   lastP4CinId = g.getId();
   lastP4BeatMask = 0;
  }
  var a = r.bossArena() != null ? r.bossArena() : r.arena();
  if (a == null) return;
  var players = r.bossPlayers();
  Vec3 center = new Vec3(a.x(), a.y(), a.z());
  Vec3 bossPos = g.position();

  // Beat 0: Sky Rupture (t >= 42)
  if (t >= SealSceneTimeline.RUPTURE && (lastP4BeatMask & 1) == 0) {
   lastP4BeatMask |= 1;
   AbyssalSpecials.raidTitle(w, players, "§5§lРАЗЛОМ ПРОРВАН", "§7Последняя печать трещит по швам…", 52);
   AbyssalSpecials.raidSound(w, players, RiftSounds.SEAL_SCENE_RUPTURE, 1.15f, 0.85f);
   AbyssalSpecials.visualLightning(w, bossPos.x, bossPos.y + 4.0, bossPos.z);
   AbyssalSpecials.farParticles(w, players, REVERSE_PORTAL, bossPos.x, bossPos.y + 3.0, bossPos.z, 70, 2.5, 4.0, 2.5, 0.14);
  }
  // Rising ascension spiral around the lifting boss (t = 82..235)
  if (t >= SealSceneTimeline.GRIP_EMERGE && t < SealSceneTimeline.TRANSFORM && t % 3 == 0) {
   double rad = 2.4 + 2.2 * Math.sin((t - 82) * 0.04);
   for (int k = 0; k < 4; k++) {
    double ang = t * 0.24 + k * (Math.PI * 0.5);
    Vec3 pt = bossPos.add(Math.cos(ang) * rad, 1.2 + (k % 2) * 1.4, Math.sin(ang) * rad);
    AbyssalSpecials.farParticles(w, players, k % 2 == 0 ? END_ROD : REVERSE_PORTAL, pt.x, pt.y, pt.z, 2, 0.15, 0.25, 0.15, 0.04);
   }
  }
  // Beat 11: Mid-ascension dimensional rumble & sky crack (t >= 150)
  if (t >= 150 && (lastP4BeatMask & (1 << 11)) == 0) {
   lastP4BeatMask |= (1 << 11);
   AbyssalSpecials.raidSound(w, players, RiftSounds.WAVE2_FRACTURE, 0.95f, 0.68f);
   AbyssalSpecials.farParticles(w, players, END_ROD, bossPos.x, bossPos.y + 4.5, bossPos.z, 36, 3.4, 2.5, 3.4, 0.12);
  }
  // Beat 1: Metamorphosis / 1.75x Giant Sovereign Birth (t >= 235)
  if (t >= SealSceneTimeline.TRANSFORM && (lastP4BeatMask & 2) == 0) {
   lastP4BeatMask |= 2;
   AbyssalSpecials.raidSound(w, players, RiftSounds.SEAL_SCENE_BIRTH, 1.2f, 0.82f);
   AbyssalSpecials.raidSound(w, players, SoundEvents.WITHER_SPAWN, 0.9f, 0.60f);
   AbyssalSpecials.visualLightning(w, bossPos.x, bossPos.y + 2.0, bossPos.z);
   AbyssalSpecials.farParticles(w, players, EXPLOSION_EMITTER, bossPos.x, bossPos.y + 3.5, bossPos.z, 3, 1.5, 1.5, 1.5, 0.04);
   AbyssalSpecials.farParticles(w, players, SOUL_FIRE_FLAME, bossPos.x, bossPos.y + 3.0, bossPos.z, 64, 3.2, 2.8, 3.2, 0.18);
  }
  // Beats 2..9: All 8 wall-shattering kagune impacts (t = 310 + i*16, i = 0..7)
  for (int i = 0; i < SealSceneTimeline.IMPACTS; i++) {
   int bit = 1 << (2 + i);
   if (t >= SealSceneTimeline.impact(i) && (lastP4BeatMask & bit) == 0) {
    lastP4BeatMask |= bit;
    double ang = i * (Math.PI * 0.25);
    double rWall = Math.min(Math.max(a.radius() * 0.62, 28.0), 38.0);
    double wx = center.x + Math.cos(ang) * rWall;
    double wz = center.z + Math.sin(ang) * rWall;
    AbyssalSpecials.visualLightning(w, wx, center.y + 2.0, wz);
    AbyssalSpecials.raidSound(w, players, RiftSounds.WAVE3_COLLAPSE, 0.95f, 0.66f + i * 0.04f);
    AbyssalSpecials.raidSound(w, players, SoundEvents.GENERIC_EXPLODE.value(), 0.85f, 0.54f + i * 0.03f);
    AbyssalSpecials.farParticles(w, players, EXPLOSION_EMITTER, wx, center.y + 5.0, wz, 2, 1.4, 2.2, 1.4, 0.04);
    AbyssalSpecials.farParticles(w, players, SOUL_FIRE_FLAME, wx, center.y + 4.5, wz, 28, 2.4, 3.0, 2.4, 0.15);
    AbyssalSpecials.farParticles(w, players, REVERSE_PORTAL, wx, center.y + 6.0, wz, 34, 2.8, 3.5, 2.8, 0.18);
   }
  }
  // Beat 12: Pre-landing descending dive roar & gravity pressure cue (t >= 496)
  if (t >= 496 && (lastP4BeatMask & (1 << 12)) == 0) {
   lastP4BeatMask |= (1 << 12);
   AbyssalSpecials.raidSound(w, players, SoundEvents.WARDEN_SONIC_BOOM, 0.85f, 0.56f);
   AbyssalSpecials.raidSound(w, players, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.95f, 0.52f);
   AbyssalSpecials.farParticles(w, players, REVERSE_PORTAL, center.x, center.y + 1.2, center.z, 48, 5.5, 0.8, 5.5, 0.12);
  }
  // Beat 10: Colossal Sovereign Landing on the expanded R=58 arena (t >= 538)
  if (t >= SealSceneTimeline.LAND && (lastP4BeatMask & (1 << 10)) == 0) {
   lastP4BeatMask |= (1 << 10);
   AbyssalSpecials.raidTitle(w, players, "§d§lВЛАДЫКА ПОСЛЕДНЕЙ ПЕЧАТИ", "§eБольшая арена открыта — сокрушите его!", 58);
   AbyssalSpecials.raidSound(w, players, RiftSounds.WAVE3_GIANT_HEAVY, 1.25f, 0.64f);
   AbyssalSpecials.raidSound(w, players, RiftSounds.SEAL_SCENE_ROAR, 1.15f, 0.84f);
   AbyssalSpecials.visualLightning(w, center.x, center.y, center.z);
   AbyssalSpecials.farParticles(w, players, EXPLOSION_EMITTER, center.x, center.y + 1.8, center.z, 3, 2.0, 0.8, 2.0, 0.05);
   for (double rad : new double[]{8.0, 18.0, 30.0}) {
    for (int k = 0; k < 20; k++) {
     double ang = k * (Math.PI * 2.0 / 20.0);
     AbyssalSpecials.farParticles(w, players, k % 2 == 0 ? SOUL_FIRE_FLAME : REVERSE_PORTAL,
         center.x + Math.cos(ang) * rad, center.y + 0.6, center.z + Math.sin(ang) * rad, 3, 0.35, 0.4, 0.35, 0.08);
    }
   }
  }
 }

 static void tick(MinecraftServer s){
  var r=RiftService.get();
  if(!r.active()||r.arena()==null){
   previousId=lastCast=lastAge=lastPlates=lastMode=lastRamId=introBurstId=-1;
   lastP4BeatMask=0;lastP4CinId=-1;
   lastFamily="";familyTime=0;
   return;
  }
  var bossWorld=r.bossWorld();
  if(r.wave()==6&&s.getTickCount()%3==0&&bossWorld!=null)ram(r,bossWorld);
  Guardian g=r.bossMob();if(g==null||!g.isAlive()||!(g.level() instanceof ServerLevel w))return;
  if(previousId!=g.getId()){lastAge=lastCast=introBurstId=-1;lastP4BeatMask=0;lastP4CinId=-1;lastFamily="";familyTime=0;previousId=g.getId();}
  int c=g.cast(),phase=Math.clamp(g.phase(),0,3),t=Math.max(0,(int)g.castAge(0)),length=g.castTicks();
  if(phase==3&&c==16&&length>100){
   tickPhaseFourCinematic(r,w,g,t);
   return;
  }
  var base=g.position();double h=Math.clamp(g.getBbHeight(),2.4,8.0),yaw=Math.toRadians(g.yBodyRot);
  var forward=new Vec3(-Math.sin(yaw),0,Math.cos(yaw));var side=new Vec3(forward.z,0,-forward.x);
  var chest=base.add(0,h*.69,0).add(forward.scale(.45));
  var tint=TINT[phase];
  String family="";
  if(phase==3&&SEAL!=null)try{
   var v=((LastSealController)SEAL.get(r)).activeFamily();if(v!=null)family=v.name();
  }catch(IllegalAccessException ignored){}
  if(!family.equals(lastFamily)){familyTime=0;lastFamily=family;}
  // Phase IV arena-scaled radial telegraphs & rim resonance pulses (0.35R / 0.70R / R-2).
  if(!family.isEmpty()&&familyTime++%3==0){
   var a=r.bossArena();
   double R=Math.max(10.0,a.radius());
   double r1=0.35*R,r2=0.70*R,rRim=Math.max(4.0,R-2.0);
   Vec3 ac=new Vec3(a.x(),a.y()+7.4,a.z());
   double u=familyTime*.14;
   switch(family){
    case "SWEEP360"->{
     for(int arm=0;arm<2;arm++){
      double ang=u*1.1+arm*Math.PI;
      double cx=Math.cos(ang),sz=Math.sin(ang);
      point(w,tint,ac.add(cx*r1,0.12,sz*r1));
      burst(w,ac.add(cx*r2,0.16,sz*r2),END_ROD,1,.14);
      point(w,tint,ac.add(cx*rRim,0.28,sz*rRim));
     }
     for(int i=0;i<6;i++){
      double ang=-u*.45+i*(Math.PI/3.0);
      point(w,tint,ac.add(Math.cos(ang)*rRim,0.25,Math.sin(ang)*rRim));
     }
    }
    case "RING_WAVES"->{
     double pulse=(familyTime*.075)%1.0;
     double[] bands={r1,r2,rRim};
     double activeR=pulse<0.33?r1+(r2-r1)*(pulse/0.33):pulse<0.66?r2+(rRim-r2)*((pulse-0.33)/0.33):rRim;
     for(int i=0;i<10;i++){
      double ang=i*(Math.PI*2.0/10.0)+u*.2;
      point(w,i%2==0?END_ROD:tint,ac.add(Math.cos(ang)*activeR,0.22,Math.sin(ang)*activeR));
     }
     for(double br:bands){
      double ang=u*.7+br*.25;
      point(w,tint,ac.add(Math.cos(ang)*br,0.16,Math.sin(ang)*br));
      point(w,tint,ac.add(-Math.cos(ang)*br,0.16,-Math.sin(ang)*br));
     }
    }
    case "ERUPTION"->{
     for(int i=0;i<6;i++){
      double ang=i*(Math.PI/3.0)+u*.12;
      double cx=Math.cos(ang),sz=Math.sin(ang);
      point(w,tint,ac.add(cx*r1,0.14+.4*Math.sin(u*2+i),sz*r1));
      point(w,i%2==0?SMALL_FLAME:tint,ac.add(cx*r2,0.18+.6*Math.cos(u*2+i),sz*r2));
      burst(w,ac.add(cx*rRim,0.25,sz*rRim),i%2==0?REVERSE_PORTAL:tint,1,.18);
     }
    }
    case "SCATTER"->{
     for(int i=0;i<4;i++){
      double a1=u*.5+i*Math.PI*.5,a2=-u*.4+i*Math.PI*.5+0.4,a3=u*.3+i*Math.PI*.5;
      point(w,END_ROD,ac.add(Math.cos(a1)*r1,0.35+.55*Math.abs(Math.sin(u+i)),Math.sin(a1)*r1));
      point(w,tint,ac.add(Math.cos(a2)*r2,0.25+.75*Math.abs(Math.cos(u+i)),Math.sin(a2)*r2));
      burst(w,ac.add(Math.cos(a3)*rRim,0.3,Math.sin(a3)*rRim),tint,1,.16);
     }
    }
    case "GRAB_THROW"->{
     for(int i=0;i<4;i++){
      double ang=u*.65+i*Math.PI*.5;
      Vec3 rimPt=ac.add(Math.cos(ang)*rRim,0.45,Math.sin(ang)*rRim);
      Vec3 midPt=chest.lerp(ac.add(Math.cos(ang)*r2,0.5,Math.sin(ang)*r2),0.55).add(0,1.2,0);
      point(w,END_ROD,midPt);
      point(w,tint,ac.add(Math.cos(ang)*r2,0.25,Math.sin(ang)*r2));
      burst(w,rimPt,REVERSE_PORTAL,1,.18);
     }
     for(int i=0;i<6;i++){
      double ang=u+i*(Math.PI/3.0);
      point(w,tint,ac.add(Math.cos(ang)*r1,0.2,Math.sin(ang)*r1));
     }
    }
    case "BEAM"->{
     for(int k=1;k<=4;k++){
      double d=r1*(k/2.0);
      if(d>rRim)break;
      point(w,k%2==0?END_ROD:tint,chest.add(forward.scale(d)));
     }
     for(int i=0;i<6;i++){
      double ang=u*.35+i*(Math.PI/3.0);
      point(w,tint,ac.add(Math.cos(ang)*rRim,0.28,Math.sin(ang)*rRim));
     }
    }
    default->{
     for(int i=0;i<6;i++){
      double ang=u*.5+i*(Math.PI/3.0);
      point(w,tint,ac.add(Math.cos(ang)*r2,0.22,Math.sin(ang)*r2));
      point(w,END_ROD,ac.add(Math.cos(ang+0.3)*rRim,0.3,Math.sin(ang+0.3)*rRim));
     }
    }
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
  if(phase<=1&&c<27&&t<=impact&&(hit||t%2==0)){
   boolean heavy=kind.equals("SLAM")||kind.equals("CRUSH");
   for(int sign:new int[]{-1,1}){
    double theta=u*(phase==0?Math.PI:Math.PI*2)+c*.64;
    double wing=(1-u)*h*.38+.21;
    Vec3 palm=chest.add(side.scale(sign*wing)).add(forward.scale(.18+1.23*u*u));
    if(heavy)palm=palm.add(0,h*(.18*Math.sin(Math.PI*u)-.63*u*u),0);
    for(int k=0;k<3;k++){
     double a=theta-.23*k, rad=(.14+.24*(1-u))*(1-k*.19);
     point(w,hit?END_ROD:tint,palm.add(side.scale(sign*rad*Math.cos(a))).add(0,rad*Math.sin(a),0));
    }
   }
   if(hit)w.playSound(null,BlockPos.containing(chest),heavy?SoundEvents.ANVIL_LAND:SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.HOSTILE,1.1f,phase==0?.79f:1.13f);
  }
  if(hit&&c<28){
   burst(w,kind.equals("SLAM")||kind.equals("CRUSH")?base.add(0,.12,0):chest,phase==2?SMALL_FLAME:ELECTRIC_SPARK,13,.67);
  }
  // Roaring continuous intro perimeter front (t >= 195 every 2t) + massive radial burst at t=340.
  if(c==27&&length>144){
   var a=r.arena();
   if(t==91||t==168||t==251||t==430||t==542||t==655){
    int idx=t==91?0:t==168?4:t==251?2:t==430?6:t==542?1:5;
    var where=BlockPos.containing(a.x()+Math.cos(idx*Math.PI/4)*a.radius()*.79,a.y()+4,a.z()+Math.sin(idx*Math.PI/4)*a.radius()*.79);
    AbyssalSpecials.raidSound(w,r.bossPlayers(),t==655?SoundEvents.FIRE_EXTINGUISH:SoundEvents.ANVIL_LAND,1.35f,t<340?.64f:.86f);
    burst(w,Vec3.atCenterOf(where),t==655?CLOUD:SMALL_FLAME,14,.67);
   }
   if(t>=340&&t<=344&&introBurstId!=g.getId()){
    introBurstId=g.getId();
    Vec3 ctr=new Vec3(a.x(),a.y()+.35,a.z());
    point(w,EXPLOSION_EMITTER,ctr.add(0,1.2,0));
    burst(w,ctr.add(0,.8,0),LARGE_SMOKE,26,1.6);
    burst(w,ctr.add(0,.6,0),LAVA,22,1.5);
    for(int ring=0;ring<3;ring++){
     double rad=4.0+ring*5.0;
     for(int i=0;i<16;i++){
      double ang=i*Math.PI*2.0/16.0+ring*.22;
      var p=new Vec3(a.x()+Math.cos(ang)*rad,a.y()+.28+.2*ring,a.z()+Math.sin(ang)*rad);
      burst(w,p,i%3==0?LAVA:i%2==0?FLAME:LARGE_SMOKE,2,.28);
     }
    }
    AbyssalSpecials.raidSound(w,r.bossPlayers(),SoundEvents.GENERIC_EXPLODE.value(),1.45f,.48f);
    AbyssalSpecials.raidSound(w,r.bossPlayers(),SoundEvents.ANVIL_LAND,1.30f,.45f);
   }
   if(t%2==0&&t>=195){
    double radius=(t-195)/6.6;
    if(radius>1&&radius<=a.radius()){
     double shift=(t*.09)%1.0;
     for(int k=0;k<5;k++){
      double along=((k+shift)/5.0*2.0-1.0)*radius;
      for(int sgn=0;sgn<4;sgn++){
       double ox=switch(sgn){case 0->radius;case 1->-radius;default->along;};
       double oz=switch(sgn){case 2->radius;case 3->-radius;default->along;};
       var p=new Vec3(a.x()+ox,a.y()+.24,a.z()+oz);
       burst(w,p,(k+sgn)%3==0?LAVA:FLAME,2,.22);
       if((k+sgn)%2==0)point(w,LARGE_SMOKE,p.add(0,.68,0));
      }
     }
     if(t%14==0)w.playSound(null,BlockPos.containing(a.x(),a.y(),a.z()),SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(),SoundSource.HOSTILE,.78f,.46f);
    }
   }
   return;
  }
  if(c==28){
   if(t%2==0){
    Vec3 crown=base.add(0,h+1.65,0);
    double prog=Math.clamp(t/96.0,0.0,1.0);
    double rad=2.8*(1.0-0.55*prog)+0.25*Math.sin(t*.25);
    for(int i=0;i<3;i++){
     double ang=t*.21+i*2.094395;
     Vec3 pt=crown.add(Math.cos(ang)*rad,Math.sin(ang*.65)*0.75-0.9*(1.0-prog),Math.sin(ang)*rad);
     point(w,i==0?LAVA:FLAME,pt);
     point(w,SMALL_FLAME,pt.add(0,0.35,0));
    }
   }
   if(t==96||t==109||t==122){
    Vec3 crown=base.add(0,h+1.8,0);
    burst(w,crown,FLAME,14,.95);
    burst(w,crown,LAVA,6,.6);
   }
   return;
  }
  if(c==29){
   if(t%2==0){
    double prog=Math.clamp(t/64.0,0.0,1.0);
    double rad=Math.max(0.55,3.8*(1.0-prog));
    for(int i=0;i<4;i++){
     double ang=t*.28+i*Math.PI*.5;
     Vec3 pt=base.add(Math.cos(ang)*rad,0.35+prog*h*0.62+0.3*Math.sin(t*.2+i),Math.sin(ang)*rad);
     point(w,i==0?SOUL_FIRE_FLAME:i%2==0?FLAME:LAVA,pt);
    }
   }
   if(t==14||t==34||t==52||t==64){
    burst(w,base.add(0,0.35,0),t==64?LAVA:FLAME,t==64?18:10,t==64?1.1:.65);
    burst(w,chest,t==64?SOUL_FIRE_FLAME:SMALL_FLAME,t==64?14:6,.55);
   }
   return;
  }
  if(c==30){
   if(t%2==0){
    for(int sgn=-1;sgn<=1;sgn+=2){
     int local=sgn<0?t:t-65;
     if(local<0||local>125)continue;
     Vec3 sh=base.add(0,h*.78,0).add(side.scale(sgn*1.35));
     double swirl=local*.24*sgn;
     Vec3 draft=sh.add(forward.scale(0.85+0.45*Math.sin(swirl))).add(side.scale(0.32*Math.cos(swirl))).add(0,0.28*Math.sin(swirl*.8),0);
     point(w,local>=33&&local<60?LAVA:FLAME,draft);
     if(local%4==0)point(w,LARGE_SMOKE,sh.add(0,0.4,0));
    }
   }
   if(t==58||t==123){
    burst(w,chest,LAVA,12,.85);
    burst(w,base.add(0,0.3,0),FLAME,14,1.0);
   }
   return;
  }
  if(t%3!=0)return;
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
 /** Branch-free helper invoked by SealArenaPresentation.advanceVictory so FALL/SETTLE/CLOSE have resonant audio. */
 public static net.minecraft.sounds.SoundEvent victorySound(Object cueObj,net.minecraft.sounds.SoundEvent current){
  if(!(cueObj instanceof me.copimine.fabric.SealVictoryTimeline.Cue cue))return current;
  return switch(cue){
   case FALL->SoundEvents.ENDER_DRAGON_GROWL;
   case SETTLE->SoundEvents.AMETHYST_BLOCK_CHIME;
   case CLOSE->SoundEvents.BEACON_DEACTIVATE;
   default->current;
  };
 }
 public static float victoryVolume(Object cueObj,float current){
  if(!(cueObj instanceof me.copimine.fabric.SealVictoryTimeline.Cue cue))return current;
  return switch(cue){
   case FALL->0.72f;
   case SETTLE->0.55f;
   case CLOSE->1.05f;
   default->current;
  };
 }
 public static float victoryPitch(Object cueObj,float current){
  if(!(cueObj instanceof me.copimine.fabric.SealVictoryTimeline.Cue cue))return current;
  return switch(cue){
   case FALL->0.52f;
   case SETTLE->0.68f;
   case CLOSE->0.62f;
   default->current;
  };
 }
}
