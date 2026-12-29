package me.copimine.fabric.event;
import me.copimine.fabric.RiftMobs.Guardian;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.*;import net.minecraft.core.particles.*;
import net.minecraft.server.level.*;import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;import net.minecraft.world.entity.monster.*;import net.minecraft.world.entity.ai.attributes.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;import net.minecraft.resources.Identifier;import org.slf4j.*;import java.util.*;import java.nio.channels.FileChannel;import java.nio.file.*;import java.io.*;

/**
 * R88 CalderaDuel (rebased cleanly on R78/R85/R87 full API including fsync & poolAmbient):
 * - Snappier Phase III special cadence (~5.2s cooldown instead of ~16s) and FORGE buff does not block KILN/METEORS.
 * - Starts Phase III rotation with KILN (chain wall-tear + lava jets) -> METEORS -> FORGE Infernal Nova.
 * - Zero blue particles (replaces SOUL_FIRE_FLAME with molten FLAME/LAVA).
 * - Upgraded FORGE Infernal Nova with rising forge pillars, double shockwaves, and 6.0-block blast radius.
 */
public final class CalderaDuel implements DedicatedServerModInitializer {
 public static final Logger LOG=LoggerFactory.getLogger("CopiMine/Caldera");
 public static final String PROP="copimine_caldera_relic",MINION="copimine_caldera_spawn",SHOT="copimine_caldera_ember";
 static final Identifier ENRAGE=Identifier.fromNamespaceAndPath("copimine","caldera_haste");
 enum Special{NONE,METEORS,FORGE,KILN}
 static final int WIND=74,SPLIT=12,LAUNCH_SPACING=12,FORGE_IN=58,BUFF=260,LEAP_TICKS=14,SIGIL_LEAD=24;
 static Special active=Special.NONE;static long start,ready,retryAt,phaseAt,buffEnd,stamp;static int serial;static boolean blocked;static ServerLevel world;static Guardian boss;static UUID runBoss;static Path journal;
 static InfernoGeometry.Plan plan;static final Shot[] missiles=new Shot[3];
 static final ArrayList<Mob> followers=new ArrayList<>();static final ArrayList<Vec3> pendingSummons=new ArrayList<>();
 static final ArrayList<Display.ItemDisplay> summonSigils=new ArrayList<>();
 static final ArrayList<ShockPulse> shocks=new ArrayList<>();
 static Display.ItemDisplay main;static Vec3 leapFrom,leapTo;static boolean leaping;

 static final class Shot{final UUID target;final int seat;final Vec3 home;Display.ItemDisplay vis,ring;Vec3 a,b;int age,flight;boolean launched,hit;
  Shot(UUID t,int i,Vec3 q){target=t;seat=i;home=q;}}

 static final class ShockPulse{final Display.ItemDisplay vis;final Vec3 pos;final double startR,endR;final int life;int age;
  ShockPulse(Display.ItemDisplay v,Vec3 p,double sr,double er,int l){vis=v;pos=p;startR=sr;endR=er;life=l;}}

 static void flatPose(Display.ItemDisplay e,Vec3 p,double scaleXZ,double scaleY,float yaw){
  if(e==null||!e.isAlive())return;
  var m=(me.copimine.fabric.caldera.mixin.DisplayRig)e;
  float s=(float)Math.max(0.05,scaleXZ),sy=(float)Math.max(0.05,scaleY);
  m.cm$duration(1);m.cm$travel(1);
  m.cm$shape(new com.mojang.math.Transformation(new org.joml.Vector3f(),new org.joml.Quaternionf().rotateY(yaw),new org.joml.Vector3f(s,sy,s),new org.joml.Quaternionf()));
  m.cm$delay(0);
 }

 static void spawnShock(Vec3 v,double startR,double endR,int life){
  if(world==null)return;
  var e=CalderaRelic.spawn(world,v.add(0,.08,0),"kiln_shock_ring",startR);
  if(e!=null){flatPose(e,v.add(0,.08,0),startR,1.0,serial*.2f);shocks.add(new ShockPulse(e,v.add(0,.08,0),startR,endR,life));}
 }

 static void tickShocks(){
  if(shocks.isEmpty())return;
  shocks.removeIf(sp->{
   sp.age++;
   if(sp.age>sp.life||sp.vis==null||!sp.vis.isAlive()){CalderaRelic.rm(sp.vis);return true;}
   double u=Math.clamp(sp.age/(double)sp.life,0,1);
   double ease=u*(2-u);
   double r=sp.startR+(sp.endR-sp.startR)*ease;
   flatPose(sp.vis,sp.pos,r,Math.max(0.08,1.0-u*0.85),sp.age*.12f);
   return false;
  });
 }

 static void poolAmbient(ServerLevel w,Map<BlockPos,Long> owned,long now){
  if(now%8!=0||owned==null||owned.isEmpty()||w==null)return;
  int n=owned.size(),startIdx=(int)((now/8)*5%n),emitted=0,idx=0;
  for(var pos:owned.keySet()){
   if(idx++<startIdx)continue;
   double x=pos.getX()+.5,y=pos.getY()+.18,z=pos.getZ()+.5;
   w.sendParticles(((emitted+now)&1)==0?ParticleTypes.LAVA:ParticleTypes.SMALL_FLAME,x,y,z,1,.28,.08,.28,.01);
   if(emitted%2==0)w.sendParticles(ParticleTypes.LARGE_SMOKE,x,y+.12,z,1,.22,.14,.22,.015);
   if(++emitted>=6)break;
  }
 }

 public static boolean validVictim(Entity e){if(!(e instanceof ServerPlayer p)||!p.isAlive()||p.isSpectator()||p.isCreative())return false;var r=RiftService.get();return r!=null&&r.bossWorld()==p.level()&&r.bossParticipant(p);}
 public static boolean summoned(Entity e){return e!=null&&(e.entityTags().contains(MINION)||e.entityTags().contains(SHOT));}
 static boolean physical(Guardian g){if(g.cast()==0)return true;for(var s:GuardianDirector.Skill.values())if(s.id==g.cast())return s.physical();return false;}
 static boolean enraged(Guardian g){return g==boss&&world!=null&&g.phase()==2&&buffEnd>world.getGameTime();}
 public static double walk(Mob m,double speed){return m instanceof Guardian g&&enraged(g)?speed*1.25:speed;}
 public static double damage(double base,Entity source){return source instanceof Guardian g&&enraged(g)&&physical(g)?base*1.15:base;}
 public static InfernoClock.Kind disableLegacySpecials(InfernoClock c,long now,boolean busy){return null;}
 static void fsync(Path file)throws IOException{try(var ch=FileChannel.open(file,StandardOpenOption.WRITE)){ch.force(true);}}

 public void onInitializeServer(){
  ServerLifecycleEvents.SERVER_STARTED.register(s->{world=s.overworld();boss=null;runBoss=null;ready=retryAt=buffEnd=phaseAt=start=0;serial=0;blocked=false;active=Special.NONE;leaping=false;leapFrom=leapTo=null;pendingSummons.clear();journal=s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-caldera/last-committed.properties");CalderaLakes.load(world);});
  ServerLifecycleEvents.SERVER_STOPPING.register(s->{if(world!=null)leaving(world);});
  ServerLifecycleEvents.SERVER_STOPPED.register(s->{boss=null;world=null;runBoss=null;journal=null;});
  ServerEntityEvents.ENTITY_LOAD.register((e,w)->{if(e instanceof net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball f&&summoned(f.getOwner()))e.addTag(SHOT);if(e.entityTags().contains(PROP)&&active==Special.NONE||summoned(e)&&(boss==null||!boss.isAlive()||boss.phase()!=2))e.discard();});
  ServerLivingEntityEvents.ALLOW_DAMAGE.register((life,source,amount)->!summoned(source.getEntity())&&!summoned(source.getDirectEntity())||validVictim(life));
  ServerLivingEntityEvents.AFTER_DAMAGE.register((life,source,base,taken,shield)->{if(!shield&&taken>0&&validVictim(life)&&source.getEntity() instanceof Guardian g&&enraged(g)&&physical(g))life.igniteForTicks(60);});
  ServerTickEvents.END_SERVER_TICK.register(s->{if(world==null||s.overworld()!=world)return;var r=RiftService.get();if(boss!=null&&(!boss.isAlive()||boss.phase()!=2||r==null||r.bossMob()!=boss)){leaving(world);return;}if(boss!=null){CalderaLakes.tick(world,world.getGameTime(),boss);tickShocks();long gt=world.getGameTime();if(buffEnd!=0&&gt>=buffEnd)unbuff();else if(buffEnd>gt&&gt%3==0)emberAura(gt);if(gt%10==0)retarget();}});
 }

 static void emberAura(long gt){
  var c=boss.position();boolean beat=gt%20==0;
  for(int i=0;i<6;i++){
   double a=gt*.21+i*(Math.PI/3.0);
   var p=new Vec3(c.x+Math.cos(a)*1.95,c.y+.75+Math.sin(gt*.14+i)*.95,c.z+Math.sin(a)*1.95);
   ParticleOptions pt=switch(i%4){case 0,1->ParticleTypes.FLAME;case 2->ParticleTypes.LAVA;default->ParticleTypes.SMOKE;};
   fx(pt,p,beat?2:1,.09,.09,.09,.014);
  }
  if(beat){
   shockRing(c,2.8,12,ParticleTypes.FLAME,ParticleTypes.LAVA);
   fx(ParticleTypes.LAVA,c.add(0,1.4,0),5,.48,.48,.48,.024);
  }
 }

 static void unbuff(){boolean wasActive=buffEnd!=0;if(boss!=null){var a=boss.getAttribute(Attributes.MOVEMENT_SPEED);if(a!=null)a.removeModifier(ENRAGE);if(wasActive&&world!=null){var p=boss.position().add(0,1.4,0);fx(ParticleTypes.CLOUD,p,18,.95,.85,.95,.05);fx(ParticleTypes.LARGE_SMOKE,p,10,.7,.6,.7,.03);fx(ParticleTypes.WHITE_ASH,p,12,.85,.7,.85,.02);sound(boss.position(),SoundEvents.LAVA_EXTINGUISH,1.1f,.82f);}}buffEnd=0;}
 static void cleanupSigils(){for(var e:summonSigils)CalderaRelic.rm(e);summonSigils.clear();}
 static void cleanupRelics(){CalderaRelic.rm(main);main=null;for(int i=0;i<3;i++){if(missiles[i]!=null){CalderaRelic.rm(missiles[i].vis);CalderaRelic.rm(missiles[i].ring);}missiles[i]=null;}cleanupSigils();}
 static void cleanupShocks(){for(var sp:shocks)CalderaRelic.rm(sp.vis);shocks.clear();}

 public static void leaving(ServerLevel w){if(w!=world)return;ForgeChains.leaving(w);if(boss==null)return;if(active!=Special.NONE||(boss.cast()>=28&&boss.cast()<=30))boss.cast(0,0);unbuff();cleanupRelics();cleanupShocks();for(var mob:followers)CalderaRelic.rm(mob);followers.clear();pendingSummons.clear();CalderaLakes.clear(w);active=Special.NONE;leaping=false;leapFrom=leapTo=null;boss=null;plan=null;}

 static void bind(ServerLevel w,Guardian g,long now){
  if(boss!=g&&boss!=null)leaving(w);
  boss=g;runBoss=g.getUUID();phaseAt=now;ready=now+26;retryAt=0;start=0;serial=0;blocked=false;
  try{if(journal!=null&&Files.isRegularFile(journal)){if(Files.size(journal)>1500)throw new IOException();Properties p=new Properties();try(var in=Files.newInputStream(journal)){p.load(in);}if(runBoss.toString().equals(p.getProperty("boss"))){serial=Integer.parseInt(p.getProperty("serial"));if(serial<0||serial>200000)throw new IOException();ready=now+Math.max(24,Math.min(400,Long.parseLong(p.getProperty("ready"))-w.getGameTime()));}}}catch(Exception e){blocked=true;LOG.warn("CALDERA_SPECIAL_DISABLED invalid committed state");}
 }

 static boolean commit(int n,long stableReady){Path t=null;try{if(journal==null)return false;Files.createDirectories(journal.getParent());t=journal.resolveSibling("cast.tmp");Files.writeString(t,"boss="+runBoss+"\nserial="+n+"\nready="+stableReady+"\n");fsync(t);Files.move(t,journal,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);return true;}catch(IOException ex){blocked=true;LOG.warn("CALDERA_SPECIAL_DISABLED cannot durably plan cast",ex);return false;}finally{if(t!=null)try{Files.deleteIfExists(t);}catch(IOException ignored){}}}
 static List<ServerPlayer> seats(){var a=new ArrayList<ServerPlayer>();for(var p:RiftService.get().bossPlayers())if(validVictim(p))a.add(p);a.sort(Comparator.comparing(ServerPlayer::getUUID));return a;}
 static Vec3 lockedFloor(ServerPlayer p){return validVictim(p)?seat(p.getX(),p.getZ(),p.getY(),false):null;}
 static Vec3 chest(){return boss.position().add(0,2.1,0);}
 static Vec3 crown(){return boss.position().add(0,7.2,0);}
 static void sound(Vec3 v,SoundEvent e,float volume,float pitch){
  if(world==null||e==null)return;
  var r=RiftService.get();
  var players=r==null?List.<ServerPlayer>of():r.bossPlayers();
  if(players!=null&&!players.isEmpty()){
   var holder=net.minecraft.core.Holder.direct(e);
   long seed=world.getRandom().nextLong();
   for(var p:players){
    if(p==null||!p.isAlive()||p.level()!=world||p.connection==null)continue;
    double dist=p.position().distanceTo(v);
    float gain=(float)(volume*Math.clamp(1.0-Math.max(0.0,dist-8.0)/56.0,0.48,1.0));
    double sx=dist<=14.0?v.x:(p.getX()+(v.x-p.getX())*(14.0/dist));
    double sy=dist<=14.0?v.y:(p.getY()+(v.y-p.getY())*(14.0/dist));
    double sz=dist<=14.0?v.z:(p.getZ()+(v.z-p.getZ())*(14.0/dist));
    p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(holder,SoundSource.HOSTILE,sx,sy,sz,gain,pitch,seed));
   }
   return;
  }
  world.playSound(null,v.x,v.y,v.z,e,SoundSource.HOSTILE,volume,pitch);
 }
 static void raidCue(String text){
  var r=RiftService.get();if(r==null||world==null)return;
  var msg=net.minecraft.network.chat.Component.literal(text);
  for(var p:r.bossPlayers())if(p!=null&&p.isAlive()&&p.level()==world)p.sendOverlayMessage(msg);
 }
 public static boolean forceSpecial(RiftService r,String kind){
  if(r==null||world==null||boss==null||!boss.isAlive()||boss.phase()!=2||plan==null)return false;
  Special pick=switch(kind){
   case "kiln","chains","цепи","плиты"->Special.KILN;
   case "meteors","meteor","метеоры"->Special.METEORS;
   case "forge","nova","горн"->Special.FORGE;
   default->Special.NONE;
  };
  if(pick==Special.NONE)return false;
  var ps=seats();
  if(ps.isEmpty())return false;
  if(active==Special.KILN)ForgeChains.finishKiln(world);
  cleanupRelics();
  active=Special.NONE;
  start(pick,ps,world.getGameTime());
  return active!=Special.NONE;
 }
 static <T extends ParticleOptions> void fx(T t,Vec3 p,int n,double dx,double dy,double dz,double speed){world.sendParticles(t,p.x,p.y,p.z,n,dx,dy,dz,speed);}

 static Vec3 seat(double x,double z,double wantedY,boolean avoidCore){if(plan==null)return null;var g=plan.grid();int cx=(int)Math.floor(x),cz=(int)Math.floor(z);for(int e=0;e<=4;e++)for(int dz=-e;dz<=e;dz++)for(int dx=-e;dx<=e;dx++){if(Math.max(Math.abs(dx),Math.abs(dz))!=e)continue;int i=g.at(cx+dx,cz+dz);if(i<0||!plan.legal().get(i)||avoidCore&&g.underCore(i)||Math.abs(g.floor()[i]/16.-wantedY)>3.5)continue;return new Vec3(g.cx(i),g.floor()[i]/16.+.06,g.cz(i));}return null;}

 static boolean hasKilnSeats(InfernoGeometry.Plan p,Guardian g,int id){
  Map<BlockPos,net.minecraft.world.level.block.state.BlockState> signed=ForgeChains.signed;
  if(signed.isEmpty())try{signed=CalderaSurvey.required(RiftService.get().arena());}catch(Exception e){return false;}
  if(signed.isEmpty())return false;
  double theta=id*.918;var grid=p.grid();double y=g.getY();int dominant=Math.floorMod(id+1,4);
  for(int i=0;i<2;i++){
   int face=(dominant+i)%4;double cx=grid.centerX(),cz=grid.centerZ(),r=grid.radius()-3.2,tan=(i==0?-.3:.42)*r+2*Math.sin(theta);
   double x=cx+(face==0?r:face==2?-r:tan),z=cz+(face==1?r:face==3?-r:tan);double preferredY=y+(i==0?7:10);
   var n=ForgeChains.normal(face);
   for(int pass=0;pass<2;pass++){
    int depth=pass==0?4:1;
    for(var e:signed.entrySet()){
     var v=e.getKey();
     if(!ForgeWallLease.brick(e.getValue())||Math.abs(v.getY()-preferredY)>3||Math.abs(v.getX()+.5-x)>6||Math.abs(v.getZ()+.5-z)>6||!FurnaceLease.owned(world,v)||!world.getBlockState(v).equals(e.getValue()))continue;
     if(pass==0?!ForgeChains.clearCorridor(world,v,n,depth):!world.getBlockState(v.offset((int)n.x,0,(int)n.z)).isAir())continue;
     return true;
    }
   }
  }
  return false;
 }

 static void retarget(){var choices=seats();followers.removeIf(x->!x.isAlive());for(var q:followers){if(choices.isEmpty()){q.setTarget(null);continue;}var k=choices.stream().min(Comparator.comparingDouble(p->p.distanceToSqr(q))).get();if(q.getTarget()==null||!validVictim(q.getTarget())||q.distanceToSqr(k)+9<q.distanceToSqr(q.getTarget()))q.setTarget(k);}}
 static void planSummons(int count){pendingSummons.clear();count=Math.max(0,Math.min(count,Math.min(14,4+seats().size())-followers.size()));for(int i=0;i<count;i++){double a=(i+.3)*2*Math.PI/count+serial*.7;Vec3 v=seat(boss.getX()+6*Math.cos(a),boss.getZ()+6*Math.sin(a),boss.getY(),true);if(v!=null)pendingSummons.add(v);}}
 static void summonAt(Vec3 v,int idx){boolean blaze=idx%3==2;Mob m=(blaze?EntityTypes.BLAZE:EntityTypes.MAGMA_CUBE).create(world,EntitySpawnReason.EVENT);if(m==null)return;if(m instanceof net.minecraft.world.entity.monster.cubemob.Slime slim)slim.setSize(idx==0&&seats().size()>=6?2:1,true);m.setPos(v);m.addTag(MINION);m.setPersistenceRequired();m.setCanPickUpLoot(false);m.skipDropExperience();m.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND,0);if(world.addFreshEntity(m)){followers.add(m);fx(ParticleTypes.LAVA,v.add(0,.35,0),10,.34,.28,.34,.035);fx(ParticleTypes.FLAME,v.add(0,.2,0),8,.40,.18,.40,.045);}}
 static void summon(int count){if(pendingSummons.isEmpty())planSummons(count);for(int i=0;i<pendingSummons.size();i++)summonAt(pendingSummons.get(i),i);pendingSummons.clear();retarget();}
 static void shockRing(Vec3 v,double radius,int count,ParticleOptions p1,ParticleOptions p2){for(int i=0;i<count;i++){double a=i*Math.PI*2/count+serial*.26;var t=v.add(Math.cos(a)*radius,.14,Math.sin(a)*radius);fx(i%3==0?p2:p1,t,2,.12,.1,.12,.03);}}

 static void start(Special type,List<ServerPlayer> ps,long now){
  int next=serial+1;
  Vec3 center=null;
  if(type==Special.METEORS){
   var g=plan.grid();center=seat(g.centerX(),g.centerZ(),boss.getY(),false);
   if(center==null){
      for(int k=0;k<8 && center==null;k++){
       double a=k*Math.PI/4;
       center=seat(g.centerX()+Math.cos(a)*2.5,g.centerZ()+Math.sin(a)*2.5,boss.getY(),false);
      }
      if(center==null){LOG.warn("CALDERA_FALLBACK no meteor seat serial={}",next);type=Special.FORGE;}
   }
  }else if(type==Special.KILN&&!hasKilnSeats(plan,boss,next)){
   // Fall back cleanly if wall bricks are unavailable so Phase III never stalls
   LOG.warn("CALDERA_FALLBACK no signed wall seat serial={}",next);
   type=Special.FORGE;
  }
  long phaseDuration=type==Special.METEORS?178:type==Special.KILN?210:FORGE_IN+20;
  // Preserve a melee window. One rotation fits into a shorter damage phase.
  long after=phaseDuration+(boss.getHealth()<boss.getMaxHealth()*.46?68:86);
  if(!commit(next,world.getGameTime()+after))return;
  serial=next;active=type;start=now;ready=now+after;retryAt=0;stamp=world.getGameTime();
  if(type==Special.METEORS){
   boss.getNavigation().stop();
   leapTo=center;leapFrom=boss.position();
   if(leapFrom.distanceToSqr(center)>.25){
    leaping=true;
    Vec3 d=center.subtract(leapFrom);
    boss.setDeltaMovement(d.x/LEAP_TICKS,.52,d.z/LEAP_TICKS);
    boss.resetFallDistance();
    fx(ParticleTypes.LARGE_SMOKE,leapFrom.add(0,.3,0),12,.6,.2,.6,.04);
    fx(ParticleTypes.FLAME,leapFrom.add(0,.2,0),10,.55,.2,.55,.05);
    sound(leapFrom,SoundEvents.BLAZE_SHOOT.value(),1.1f,.54f);
   }else{
    leaping=false;boss.setDeltaMovement(Vec3.ZERO);boss.resetFallDistance();
   }
   boss.cast(28,WIND+SPLIT+3*LAUNCH_SPACING+34);
   main=CalderaRelic.spawn(world,crown(),"caldera_meteor",.25);
   Collections.rotate(ps,-Math.floorMod(serial,ps.size()));
   for(int i=0;i<3;i++)missiles[i]=new Shot(ps.get(i%ps.size()).getUUID(),i,crown());
   sound(center,SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(),1.5f,.56f);
   raidCue("§c☄ МЕТЕОРЫ КАЛЬДЕРЫ — выходи из огненных колец!");
  }else if(type==Special.KILN){
   ForgeChains.beginKiln(world,boss,plan,serial);boss.cast(30,210);
   raidCue("§6⛓ ПЕЧЬ: цепи рвут стены — берегись плит и лавы!");
  }else{
   cleanupSigils();
   pendingSummons.clear();
   boss.cast(29,FORGE_IN+1);boss.getNavigation().stop();sound(boss.position(),SoundEvents.RESPAWN_ANCHOR_CHARGE,1.25f,.52f);
   raidCue("§e🔥 ГОРН ЯРОСТИ — отойди от ударной волны!");
  }
  LOG.info("CALDERA_CAST kind={} serial={} participants={} center={}",type,serial,ps.size(),boss.blockPosition());
 }

 static boolean forge(int age){
  if(age<FORGE_IN){
   boss.setDeltaMovement(0,boss.getDeltaMovement().y,0);
   // Draw the heat inward over each existing forge beat. No extra hit or terrain edit.
   if(age%2==0){
    Vec3 focus=chest();
    for(int lane=0;lane<6;lane++){
     double u=((age+lane*3)%18)/17.;
     double theta=lane*Math.PI/3+u*.88;
     Vec3 root=boss.position().add(Math.cos(theta)*4.8,.22,Math.sin(theta)*4.8);
     Vec3 ember=root.lerp(focus,u*u).add(0,.64*Math.sin(u*Math.PI),0);
     fx(lane%2==0?ParticleTypes.SMALL_FLAME:ParticleTypes.FLAME,ember,1,.025,.025,.025,0);
    }
   }
   if(age==12||age==30||age==48){
    int beat=age==12?0:age==30?1:2;
    sound(boss.position(),SoundEvents.ANVIL_LAND,.95f+beat*.25f,.52f+beat*.16f);
    spawnShock(boss.position(),1.6,7.5,15);
    shockRing(boss.position(),3.2+beat*2.15,16+beat*4,ParticleTypes.FLAME,ParticleTypes.LAVA);
    // Rising molten forge pillars around the boss
    for(int p=0;p<6;p++){
     double ang=p*(Math.PI/3.0)+beat*0.35;
     double pr=3.4+beat*0.9;
     for(int h=0;h<6;h++){
      Vec3 col=boss.position().add(Math.cos(ang)*pr,0.4+h*0.85,Math.sin(ang)*pr);
      fx(h%2==0?ParticleTypes.FLAME:ParticleTypes.LAVA,col,2,.18,.18,.18,.04);
     }
    }
   }
   if(age==FORGE_IN-SIGIL_LEAD){
    cleanupSigils();
    int count=Math.clamp(2+2*(seats().size()/4),2,6);
    planSummons(count);
    for(var s:pendingSummons){
     sound(s,SoundEvents.FIRECHARGE_USE,.72f,.72f);
     var sig=CalderaRelic.spawn(world,s.add(0,.05,0),"kiln_target_ring",2.4);
     if(sig!=null){flatPose(sig,s.add(0,.05,0),2.4,1.0,0f);summonSigils.add(sig);}
    }
   }
   if(age>=FORGE_IN-SIGIL_LEAD){
    double f=(age-(FORGE_IN-SIGIL_LEAD))/(double)SIGIL_LEAD;
    for(int idx=0;idx<summonSigils.size();idx++){
     var sig=summonSigils.get(idx);
     double sz=2.5-.85*f+.22*Math.sin(age*.42+idx);
     flatPose(sig,pendingSummons.get(Math.min(idx,pendingSummons.size()-1)),sz,1.0,age*.1f);
    }
    if(age%2==0){
     for(var s:pendingSummons){
      double r=1.35-.55*f;
      for(int j=0;j<4;j++){
       double ang=j*Math.PI*.5+age*.22;
       var pt=s.add(Math.cos(ang)*r,.14,Math.sin(ang)*r);
       fx(j==0?ParticleTypes.FLAME:ParticleTypes.SMALL_FLAME,pt,1,.04,.04,.04,.005);
      }
      if(age%4==0)fx(ParticleTypes.LAVA,s.add(0,.18,0),1,.15,.05,.15,0);
     }
    }
   }
   if(age%2==0){var c=chest();for(int i=0;i<6;i++){double a=i*(Math.PI/3.0)+serial*1.73+.16*Math.sin(age*.073+i);double u=Math.floorMod(age+i*9,34)/34.;double r=(1-u)*(5.4+1.6*Math.sin(i+serial));var v=new Vec3(c.x+Math.cos(a)*r,boss.getY()+.18+u*u*2.2,c.z+Math.sin(a)*r);fx(ParticleTypes.FLAME,v,2,.08,.08,.08,.006);if(i==age%6)fx(ParticleTypes.LAVA,v,1,0,0,0,0);}}
   return true;
  }
  if(age==FORGE_IN){
   cleanupSigils();
   buffEnd=world.getGameTime()+BUFF;
   var a=boss.getAttribute(Attributes.MOVEMENT_SPEED);
   if(a!=null){a.removeModifier(ENRAGE);a.addTransientModifier(new AttributeModifier(ENRAGE,.25,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));}
   int count=Math.clamp(2+2*(seats().size()/4),2,6);
   summon(count);
   spawnShock(boss.position(),1.6,9.5,20);
   spawnShock(boss.position(),1.0,6.2,14);
   var rs=RiftService.get();
   for(var p:seats()){
    double d=p.position().distanceTo(boss.position());
    if(d>7.5||!rs.bossClear(boss,chest(),p.getEyePosition()))continue;
    if(rs.bossDamage(p,boss,8.5)){
     p.igniteForTicks(40);
     Vec3 away=p.position().subtract(boss.position());double n=Math.hypot(away.x,away.z);
     if(n>.001)p.push(away.x/n*.78,.36,away.z/n*.78);else p.push(0,.50,0);
     p.syncVelocity=true;
    }
   }
   sound(chest(),SoundEvents.BLAZE_SHOOT.value(),1.45f,.58f);
   sound(boss.position(),SoundEvents.ANVIL_LAND,1.5f,.46f);
   sound(boss.position(),SoundEvents.GENERIC_EXPLODE.value(),1.25f,.62f);
   shockRing(boss.position(),5.5,22,ParticleTypes.LAVA,ParticleTypes.LARGE_SMOKE);
   shockRing(boss.position(),3.2,16,ParticleTypes.FLAME,ParticleTypes.LAVA);
   fx(ParticleTypes.LAVA,chest(),24,.95,.8,.95,.075);
   LOG.info("CALDERA_FORGE buffTicks={} speed=1.25 damage=1.15 igniteTicks=60 summons={}",BUFF,followers.size());
   active=Special.NONE;
  }
  return false;
 }

 static void impact(Shot s,Vec3 v,long now){
  if(s.hit)return;s.hit=true;CalderaRelic.rm(s.vis);s.vis=null;CalderaRelic.rm(s.ring);s.ring=null;
  fx(ParticleTypes.EXPLOSION_EMITTER,v.add(0,.65,0),1,0,0,0,0);
  fx(ParticleTypes.EXPLOSION_EMITTER,v.add(0,2.15,0),1,0,0,0,0);
  spawnShock(v,1.8,9.8,18);
  for(int h=0;h<6;h++){
   fx(h%2==0?ParticleTypes.LARGE_SMOKE:ParticleTypes.ASH,v.add(0,.8+h*.85,0),5,.65,.45,.65,.04);
   fx(h%2==0?ParticleTypes.FLAME:ParticleTypes.LAVA,v.add(0,.6+h*.75,0),4,.48,.42,.48,.05);
  }
  sound(v,SoundEvents.GENERIC_EXPLODE.value(),1.8f,.54f+.09f*s.seat);
  sound(v,SoundEvents.ANVIL_LAND,.95f,.46f+.06f*s.seat);
  int tagged=0;var r=RiftService.get();
  for(var p:seats()){double d=p.position().distanceTo(v);if(d>5.8||!r.bossClear(boss,v.add(0,.65,0),p.getEyePosition()))continue;if(r.bossDamage(p,boss,6+(1-d/5.8)*9)){p.igniteForTicks(30);Vec3 away=p.position().subtract(v);double n=Math.hypot(away.x,away.z);double k=.26+.58*(1-d/5.8);if(n>.001)p.push(away.x/n*k,.26+.28*(1-d/5.8),away.z/n*k);else p.push(0,.49,0);p.syncVelocity=true;tagged++;}}
  shockRing(v,2.4,16,ParticleTypes.FLAME,ParticleTypes.LARGE_SMOKE);
  shockRing(v,4.8,16,ParticleTypes.SMALL_FLAME,ParticleTypes.LAVA);
  int pool=CalderaLakes.add(world,plan,v,serial*188L+s.seat*19L,now+200);
  LOG.info("CALDERA_METEOR_HIT serial={} seat={} target={} poolCells={} players={} pos={}",serial,s.seat,s.target,pool,tagged,BlockPos.containing(v));
 }

 static void dangerRing(Vec3 floor,int age,int launch){
  double progress=Math.clamp((age-(launch-28))/28.,0,1);
  double expand=1.1+4.6*((age-(launch-28))%14)/14.;
  for(int i=0;i<10;i++){
   double ang=i*Math.PI*.2+age*.09;
   fx(i%2==0?ParticleTypes.FLAME:ParticleTypes.SMALL_FLAME,floor.add(Math.cos(ang)*5.5,.14,Math.sin(ang)*5.5),1,.04,.02,.04,.003);
   if(i%2==0)fx(progress>.65?ParticleTypes.LAVA:ParticleTypes.FLAME,floor.add(Math.cos(ang)*expand,.15,Math.sin(ang)*expand),1,.03,.03,.03,.004);
  }
 }

 static boolean meteors(int age){
  if(leaping&&leapFrom!=null&&leapTo!=null){
   double u=Math.clamp(age/(double)LEAP_TICKS,0,1);
   Vec3 pos=leapFrom.lerp(leapTo,u).add(0,Math.sin(u*Math.PI)*1.45,0);
   Vec3 vel=pos.subtract(boss.position());
   boss.setPos(pos);boss.setDeltaMovement(vel);boss.resetFallDistance();
   if(age%2==0)fx(ParticleTypes.FLAME,pos.add(0,.3,0),3,.25,.15,.25,.02);
   if(age>=LEAP_TICKS){
    leaping=false;boss.setPos(leapTo);boss.setDeltaMovement(Vec3.ZERO);boss.resetFallDistance();
    shockRing(leapTo,2.8,16,ParticleTypes.LARGE_SMOKE,ParticleTypes.LAVA);
    fx(ParticleTypes.FLAME,leapTo.add(0,.2,0),14,.85,.15,.85,.06);
    sound(leapTo,SoundEvents.ANVIL_LAND,1.3f,.48f);
   }
  }else if(leapTo!=null&&age<=WIND+SPLIT+3*LAUNCH_SPACING){
   double dx=leapTo.x-boss.getX(),dz=leapTo.z-boss.getZ(),d2=dx*dx+dz*dz;
   if(d2>2.25){double inv=1.5/Math.sqrt(d2);boss.setPos(leapTo.x-dx*inv,boss.getY(),leapTo.z-dz*inv);}
   boss.setDeltaMovement(d2>.04?dx*.22:0,boss.getDeltaMovement().y,d2>.04?dz*.22:0);
   boss.resetFallDistance();
  }
  Vec3 c=crown();
  if(age<=WIND){
   double u=(double)age/WIND;
   if(main!=null){main.setPos(c);CalderaRelic.scale(main,.25+4.95*(u*u*(3-2*u)),age*.032);}
   if(age%2==0){for(int i=0;i<3;i++){double a=age*.095+i*2.094;Vec3 q=c.add(Math.cos(a)*(3.2-1.2*u),Math.sin(a*.78)*1.7,Math.sin(a)*(3.2-1.2*u));fx(i==0?ParticleTypes.LAVA:ParticleTypes.FLAME,q,2,.15,.19,.15,.014);}}
   return true;
  }
  if(age==WIND+1){CalderaRelic.rm(main);main=null;for(Shot s:missiles)if(s!=null){s.vis=CalderaRelic.spawn(world,c,"caldera_meteor",2.4);}sound(c,SoundEvents.FIRECHARGE_USE,1.1f,.58f);}
  boolean all=true;
  for(Shot s:missiles){
   if(s==null||s.hit)continue;all=false;
   double ang=2*Math.PI*s.seat/3.+.34+age*.025;int launch=WIND+SPLIT+s.seat*LAUNCH_SPACING;
   Vec3 orbit=c.add(2.8*Math.cos(ang),.7+.55*Math.sin(ang*1.5),2.8*Math.sin(ang));
   if(age>=launch-28&&!s.launched&&s.b==null){
    var target=RiftService.get().bossPlayer(s.target);s.b=lockedFloor(target);
    if(s.b!=null){
     fx(ParticleTypes.LAVA,s.b.add(0,.15,0),9,.65,.12,.65,.008);
     sound(s.b,SoundEvents.FIRECHARGE_USE,.75f,.56f+.06f*s.seat);
     s.ring=CalderaRelic.spawn(world,s.b.add(0,.05,0),"kiln_target_ring",6.8);
     if(s.ring!=null)flatPose(s.ring,s.b.add(0,.05,0),6.8,1.0,s.seat*.8f);
    }
   }
   if(s.b!=null&&age>=launch-28){
    if(s.ring!=null){
     double lp=Math.clamp((age-(launch-28))/28.,0,1);
     flatPose(s.ring,s.b.add(0,.05,0),7.2-2.6*lp+.28*Math.sin(age*.48),1.0,age*.11f+s.seat);
    }
    if(age%2==0){
     dangerRing(s.b,age,launch);
     if(!s.launched){
      for(int k=1;k<=4;k++){
       Vec3 tether=orbit.lerp(s.b,k/5.0);
       fx(k%2==0?ParticleTypes.FALLING_LAVA:ParticleTypes.SMALL_FLAME,tether,1,.08,.12,.08,.005);
      }
     }
    }
   }
   if(age==launch-10&&s.b!=null&&!s.launched)sound(s.b,SoundEvents.FIRECHARGE_USE,.78f,.85f+.07f*s.seat);
   if(age<launch){
    double f=Math.clamp((double)(age-WIND)/SPLIT,0,1);var v=c.lerp(orbit,Math.sin(f*Math.PI*.5));
    if(s.vis!=null){s.vis.setPos(v);CalderaRelic.scale(s.vis,2.4*(.45+.55*Math.sin(f*Math.PI*.5)),s.seat+age*.075);}
    if(f<1)fx(ParticleTypes.LAVA,c.lerp(v,.67),2,.08,.08,.08,0);
    if(age%2==0)fx(ParticleTypes.FLAME,v,2,.22,.20,.22,.015);
    continue;
   }
   if(!s.launched){
    var chosen=RiftService.get().bossPlayer(s.target);
    if(!validVictim(chosen)){
     var options=seats();
     if(options.isEmpty()){
      s.hit=true;CalderaRelic.rm(s.vis);s.vis=null;CalderaRelic.rm(s.ring);s.ring=null;
      fx(ParticleTypes.SMOKE,orbit,8,.3,.3,.3,.03);fx(ParticleTypes.LARGE_SMOKE,orbit,3,.2,.2,.2,.01);
      sound(orbit,SoundEvents.FIRE_EXTINGUISH,.8f,1.15f);
      continue;
     }
     chosen=options.get(s.seat%options.size());
    }
    Vec3 target=s.b!=null?s.b:lockedFloor(chosen);
    if(target==null){
     s.hit=true;CalderaRelic.rm(s.vis);s.vis=null;CalderaRelic.rm(s.ring);s.ring=null;
     fx(ParticleTypes.SMOKE,orbit,8,.3,.3,.3,.03);
     sound(orbit,SoundEvents.FIRE_EXTINGUISH,.8f,1.15f);
     continue;
    }
    s.a=orbit;s.b=target;s.flight=Math.clamp((int)Math.ceil(s.a.distanceTo(s.b)/0.85),22,34);s.launched=true;s.age=0;
    if(s.ring==null){
     s.ring=CalderaRelic.spawn(world,target.add(0,.05,0),"kiln_target_ring",6.2);
     if(s.ring!=null)flatPose(s.ring,target.add(0,.05,0),6.2,1.0,s.seat*.8f);
    }
    shockRing(orbit,1.2,10,ParticleTypes.FLAME,ParticleTypes.CRIT);
    fx(ParticleTypes.SMALL_FLAME,target.add(0,.18,0),8,.65,.12,.65,.006);
    sound(orbit,SoundEvents.BLAZE_SHOOT.value(),1.25f,.68f+.11f*s.seat);
    LOG.info("CALDERA_METEOR_LAUNCH serial={} seat={} target={} flight={} pos={}",serial,s.seat,chosen.getUUID(),s.flight,BlockPos.containing(target));
   }
   double u=Math.clamp(s.age++/(double)s.flight,0,1);
   if(s.age==(int)(s.flight*0.65)){sound(s.b,SoundEvents.BLAZE_SHOOT.value(),1.1f,0.52f+0.08f*s.seat);}
   Vec3 v=s.a.lerp(s.b,u).add(0,Math.sin(u*Math.PI)*3.8,0);
   double tail=Math.max(0,u-1.0/s.flight);
   var prev=s.a.lerp(s.b,tail).add(0,Math.sin(tail*Math.PI)*3.8,0);
   fx(ParticleTypes.FLAME,v.lerp(prev,.55),2,.14,.12,.14,.008);
   if(s.age%2==0)fx(ParticleTypes.SMOKE,prev,2,.22,.2,.22,.01);
   if(s.vis!=null){s.vis.setPos(v);CalderaRelic.scale(s.vis,2.1+.45*(1-u),age*.12+s.seat);}
   fx(ParticleTypes.FLAME,v,6,.36,.32,.36,.026);
   if(age%2==0){
    fx(ParticleTypes.LARGE_SMOKE,v,3,.28,.22,.28,.016);fx(ParticleTypes.LAVA,v,2,.20,.20,.20,.012);
    double spiralA=age*.45+s.seat*2.1;
    fx(ParticleTypes.FLAME,v.add(Math.cos(spiralA)*1.15,0.2,Math.sin(spiralA)*1.15),2,.08,.08,.08,.015);
   }
   if(u>=1)impact(s,s.b,world.getGameTime());
  }
  if(all){cleanupRelics();leaping=false;leapFrom=leapTo=null;active=Special.NONE;LOG.info("CALDERA_METEOR_END serial={}",serial);return false;}
  return true;
 }

 public static boolean update(InfernoController ic,ServerLevel w,Guardian g,ArenaConfig arena,long now,boolean busy){
  boolean floor=ic.tick(w,g,arena,now,busy);
  if(g.phase()!=2||w!=world)return floor;
  if(boss==g&&active==Special.KILN){
   if(now-start<210&&g.cast()==30)return true;
   ForgeChains.finishKiln(w);
   active=Special.NONE;
   return floor;
  }
  var geometry=ic.scenePlan();
  if(geometry==null||geometry.available()<8)return floor;
  if(boss!=g)bind(w,g,now);
  plan=geometry;
  if(blocked)return floor;
  if(active==Special.NONE&&!busy&&now>=ready&&now>=retryAt){
   var p=seats();
   if(!p.isEmpty())start(switch(Math.floorMod(serial,3)){
    case 0->Special.KILN;
    case 1->Special.METEORS;
    default->Special.FORGE;
   },p,now);
  }
  return switch(active){
   case METEORS->meteors((int)(now-start));
   case FORGE->forge((int)(now-start));
   case KILN->true;
   case NONE->floor;
  };
 }
}
