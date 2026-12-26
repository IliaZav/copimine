package me.copimine.fabric.event;
import me.copimine.fabric.RiftMobs.Guardian;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.*;import net.minecraft.core.particles.*;
import net.minecraft.server.level.*;import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;import net.minecraft.world.entity.monster.*;import net.minecraft.world.entity.ai.attributes.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;import net.minecraft.resources.Identifier;import org.slf4j.*;import java.util.*;import java.nio.channels.FileChannel;import java.nio.file.*;import java.io.*;
/** Server-authoritative replacement for the two former Phase III specials, with material native projectiles
 * and signed, no-flow pools. Cosmetic entities never do contact damage. Post-restart never replays an impact. */
public final class CalderaDuel implements DedicatedServerModInitializer {
 public static final Logger LOG=LoggerFactory.getLogger("CopiMine/Caldera");
 public static final String PROP="copimine_caldera_relic",MINION="copimine_caldera_spawn",SHOT="copimine_caldera_ember";
 static final Identifier ENRAGE=Identifier.fromNamespaceAndPath("copimine","caldera_haste");
 enum Special{NONE,METEORS,FORGE,KILN}
 static final int WIND=82,SPLIT=14,LAUNCH_SPACING=13,FORGE_IN=64,BUFF=280,LEAP_TICKS=14,SIGIL_LEAD=16;
 static Special active=Special.NONE;static long start,ready,retryAt,phaseAt,buffEnd,stamp;static int serial;static boolean blocked;static ServerLevel world;static Guardian boss;static UUID runBoss;static Path journal;
 static InfernoGeometry.Plan plan;static final Shot[] missiles=new Shot[3];
 static final ArrayList<Mob> followers=new ArrayList<>();static final ArrayList<Vec3> pendingSummons=new ArrayList<>();
 static Display.ItemDisplay main;static Vec3 leapFrom,leapTo;static boolean leaping;
 static final class Shot{final UUID target;final int seat;final Vec3 home;Display.ItemDisplay vis;Vec3 a,b;int age,flight;boolean launched,hit;
 Shot(UUID t,int i,Vec3 q){target=t;seat=i;home=q;}}
 public static boolean validVictim(Entity e){if(!(e instanceof ServerPlayer p)||!p.isAlive()||p.isSpectator()||p.isCreative())return false;var r=RiftService.get();return r!=null&&r.bossWorld()==p.level()&&r.bossParticipant(p);}
 public static boolean summoned(Entity e){return e!=null&&(e.entityTags().contains(MINION)||e.entityTags().contains(SHOT));}
 static boolean physical(Guardian g){if(g.cast()==0)return true;for(var s:GuardianDirector.Skill.values())if(s.id==g.cast())return s.physical();return false;}
 static boolean enraged(Guardian g){return g==boss&&world!=null&&g.phase()==2&&buffEnd>world.getGameTime();}
 public static double walk(Mob m,double speed){return m instanceof Guardian g&&enraged(g)?speed*1.25:speed;}
 public static double damage(double base,Entity source){return source instanceof Guardian g&&enraged(g)&&physical(g)?base*1.15:base;}
 public static InfernoClock.Kind disableLegacySpecials(InfernoClock c,long now,boolean busy){return null;}
 static void fsync(Path file)throws IOException{try(var ch=FileChannel.open(file,StandardOpenOption.WRITE)){ch.force(true);}}
 public void onInitializeServer(){ServerLifecycleEvents.SERVER_STARTED.register(s->{world=s.overworld();boss=null;runBoss=null;ready=retryAt=buffEnd=phaseAt=start=0;serial=0;blocked=false;active=Special.NONE;leaping=false;leapFrom=leapTo=null;pendingSummons.clear();journal=s.getWorldPath(LevelResource.ROOT).resolve("data/copimine-caldera/last-committed.properties");CalderaLakes.load(world);});
 ServerLifecycleEvents.SERVER_STOPPING.register(s->{if(world!=null)leaving(world);});ServerLifecycleEvents.SERVER_STOPPED.register(s->{boss=null;world=null;runBoss=null;journal=null;});
 ServerEntityEvents.ENTITY_LOAD.register((e,w)->{if(e instanceof net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball f&&summoned(f.getOwner()))e.addTag(SHOT);if(e.entityTags().contains(PROP)&&active==Special.NONE||summoned(e)&&(boss==null||!boss.isAlive()||boss.phase()!=2))e.discard();});
 ServerLivingEntityEvents.ALLOW_DAMAGE.register((life,source,amount)->!summoned(source.getEntity())&&!summoned(source.getDirectEntity())||validVictim(life));
 ServerLivingEntityEvents.AFTER_DAMAGE.register((life,source,base,taken,shield)->{if(!shield&&taken>0&&validVictim(life)&&source.getEntity() instanceof Guardian g&&enraged(g)&&physical(g))life.igniteForTicks(60);});
 ServerTickEvents.END_SERVER_TICK.register(s->{if(world==null||s.overworld()!=world)return;var r=RiftService.get();if(boss!=null&&(!boss.isAlive()||boss.phase()!=2||r==null||r.bossMob()!=boss)){leaving(world);return;}if(boss!=null){CalderaLakes.tick(world,world.getGameTime(),boss);long gt=world.getGameTime();if(buffEnd!=0&&gt>=buffEnd)unbuff();else if(buffEnd>gt&&gt%3==0)emberAura(gt);if(gt%10==0)retarget();}});}
 static void emberAura(long gt){var c=boss.position();for(int i=0;i<4;i++){double a=gt*.19+i*Math.PI*.5;var p=new Vec3(c.x+Math.cos(a)*1.65,c.y+.9+Math.sin(gt*.13+i)*.85,c.z+Math.sin(a)*1.65);fx(i==0?ParticleTypes.FLAME:ParticleTypes.SMALL_FLAME,p,1,.08,.08,.08,.01);if(i==0&&gt%6==0)fx(ParticleTypes.LAVA,p,1,.05,.05,.05,0);}}
 static void unbuff(){boolean wasActive=buffEnd!=0;if(boss!=null){var a=boss.getAttribute(Attributes.MOVEMENT_SPEED);if(a!=null)a.removeModifier(ENRAGE);if(wasActive&&world!=null){var p=boss.position().add(0,1.4,0);fx(ParticleTypes.CLOUD,p,18,.95,.85,.95,.05);fx(ParticleTypes.LARGE_SMOKE,p,10,.7,.6,.7,.03);fx(ParticleTypes.WHITE_ASH,p,12,.85,.7,.85,.02);sound(boss.position(),SoundEvents.LAVA_EXTINGUISH,1.1f,.82f);}}buffEnd=0;}
 static void cleanupRelics(){CalderaRelic.rm(main);main=null;for(int i=0;i<3;i++){if(missiles[i]!=null)CalderaRelic.rm(missiles[i].vis);missiles[i]=null;}}
 public static void leaving(ServerLevel w){if(w!=world)return;ForgeChains.leaving(w);if(boss==null)return;if(active!=Special.NONE||(boss.cast()>=28&&boss.cast()<=30))boss.cast(0,0);unbuff();cleanupRelics();for(var mob:followers)CalderaRelic.rm(mob);followers.clear();pendingSummons.clear();CalderaLakes.clear(w);active=Special.NONE;leaping=false;leapFrom=leapTo=null;boss=null;plan=null;}
 static void bind(ServerLevel w,Guardian g,long now){if(boss!=g&&boss!=null)leaving(w);boss=g;runBoss=g.getUUID();phaseAt=now;ready=now+36;retryAt=0;start=0;serial=0;blocked=false;
 try{if(journal!=null&&Files.isRegularFile(journal)){if(Files.size(journal)>1500)throw new IOException();Properties p=new Properties();try(var in=Files.newInputStream(journal)){p.load(in);}if(runBoss.toString().equals(p.getProperty("boss"))){serial=Integer.parseInt(p.getProperty("serial"));if(serial<0||serial>200000)throw new IOException();ready=now+Math.max(30,Math.min(700,Long.parseLong(p.getProperty("ready"))-w.getGameTime()));}}}catch(Exception e){blocked=true;LOG.warn("CALDERA_SPECIAL_DISABLED invalid committed state");}}
 static boolean commit(int n,long stableReady){Path t=null;try{if(journal==null)return false;Files.createDirectories(journal.getParent());t=journal.resolveSibling("cast.tmp");Files.writeString(t,"boss="+runBoss+"\nserial="+n+"\nready="+stableReady+"\n");fsync(t);Files.move(t,journal,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);return true;}catch(IOException ex){blocked=true;LOG.warn("CALDERA_SPECIAL_DISABLED cannot durably plan cast",ex);return false;}finally{if(t!=null)try{Files.deleteIfExists(t);}catch(IOException ignored){}}}
 static List<ServerPlayer> seats(){var a=new ArrayList<ServerPlayer>();for(var p:RiftService.get().bossPlayers())if(validVictim(p))a.add(p);a.sort(Comparator.comparing(ServerPlayer::getUUID));return a;}
 static Vec3 lockedFloor(ServerPlayer p){return validVictim(p)?seat(p.getX(),p.getZ(),p.getY(),false):null;}
 static Vec3 chest(){return boss.position().add(0,2.1,0);}static Vec3 crown(){return boss.position().add(0,7.2,0);}
 static void sound(Vec3 v,SoundEvent e,float volume,float pitch){world.playSound(null,v.x,v.y,v.z,e,SoundSource.HOSTILE,volume,pitch);}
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
 static void summonAt(Vec3 v,int idx){Mob m=(idx%3==2?EntityTypes.BLAZE:EntityTypes.MAGMA_CUBE).create(world,EntitySpawnReason.EVENT);if(m==null)return;if(m instanceof net.minecraft.world.entity.monster.cubemob.Slime slim)slim.setSize(1,true);m.setPos(v);m.addTag(MINION);m.setPersistenceRequired();m.setCanPickUpLoot(false);m.skipDropExperience();m.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND,0);if(world.addFreshEntity(m)){followers.add(m);fx(ParticleTypes.LAVA,v.add(0,.35,0),8,.3,.25,.3,.03);fx(ParticleTypes.FLAME,v.add(0,.2,0),6,.35,.15,.35,.04);}}
 static void summon(int count){if(pendingSummons.isEmpty())planSummons(count);for(int i=0;i<pendingSummons.size();i++)summonAt(pendingSummons.get(i),i);pendingSummons.clear();retarget();}
 static void shockRing(Vec3 v,double radius,int count,ParticleOptions p1,ParticleOptions p2){for(int i=0;i<count;i++){double a=i*Math.PI*2/count+serial*.26;var t=v.add(Math.cos(a)*radius,.14,Math.sin(a)*radius);fx(i%3==0?p2:p1,t,2,.12,.1,.12,.03);}}
 static void start(Special type,List<ServerPlayer> ps,long now){
  int next=serial+1;
  Vec3 center=null;
  // Validate target geometry BEFORE committing durable serial or burning cooldown.
  if(type==Special.METEORS){
   var g=plan.grid();center=seat(g.centerX(),g.centerZ(),boss.getY(),false);
   if(center==null){retryAt=now+20;LOG.warn("CALDERA_SKIP kind={} reason=no_center_seat serial={}",type,next);return;}
  }else if(type==Special.KILN&&!hasKilnSeats(plan,boss,next)){
   retryAt=now+20;LOG.warn("CALDERA_SKIP kind={} reason=no_kiln_seats serial={}",type,next);return;
  }
  long phaseDuration=type==Special.METEORS?195:type==Special.KILN?194:FORGE_IN+BUFF;
  long after=phaseDuration+315;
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
   main=CalderaRelic.spawn(world,crown(),"caldera_meteor",.15);
   Collections.rotate(ps,-Math.floorMod(serial,ps.size()));
   for(int i=0;i<3;i++)missiles[i]=new Shot(ps.get(i%ps.size()).getUUID(),i,crown());
   sound(center,SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(),1.5f,.56f);
  }else if(type==Special.KILN){
   ForgeChains.beginKiln(world,boss,plan,serial);boss.cast(30,194);
  }else{
   pendingSummons.clear();
   boss.cast(29,FORGE_IN+1);boss.getNavigation().stop();sound(boss.position(),SoundEvents.RESPAWN_ANCHOR_CHARGE,1.1f,.53f);
  }
  LOG.info("CALDERA_CAST kind={} serial={} participants={} center={}",type,serial,ps.size(),boss.blockPosition());
 }
 static boolean forge(int age){
  if(age<FORGE_IN){
   boss.setDeltaMovement(0,boss.getDeltaMovement().y,0);
   if(age==14||age==34||age==52){
    int beat=age==14?0:age==34?1:2;
    sound(boss.position(),SoundEvents.ANVIL_LAND,.78f+beat*.24f,.58f+beat*.17f);
    shockRing(boss.position(),2.0+beat*1.4,10+beat*4,ParticleTypes.FLAME,ParticleTypes.LAVA);
   }
   if(age==FORGE_IN-SIGIL_LEAD){
    int count=Math.clamp(2+2*(seats().size()/4),2,6);
    planSummons(count);
    for(var s:pendingSummons)sound(s,SoundEvents.FIRECHARGE_USE,.65f,.72f);
   }
   if(age>=FORGE_IN-SIGIL_LEAD&&age%2==0){
    double f=(age-(FORGE_IN-SIGIL_LEAD))/(double)SIGIL_LEAD;
    for(var s:pendingSummons){
     double r=1.1-.45*f;
     for(int j=0;j<4;j++){
      double ang=j*Math.PI*.5+age*.22;
      var pt=s.add(Math.cos(ang)*r,.12,Math.sin(ang)*r);
      fx(j==0?ParticleTypes.FLAME:ParticleTypes.SMALL_FLAME,pt,1,.04,.04,.04,.005);
     }
     if(age%4==0)fx(ParticleTypes.LAVA,s.add(0,.18,0),1,.15,.05,.15,0);
    }
   }
   if(age%2==0){var c=chest();for(int i=0;i<5;i++){double a=i*Math.PI*.4+serial*1.73+.16*Math.sin(age*.073+i);double u=Math.floorMod(age+i*11,38)/38.;double r=(1-u)*(4.7+1.6*Math.sin(i+serial));var v=new Vec3(c.x+Math.cos(a)*r,boss.getY()+.18+u*u*1.9,c.z+Math.sin(a)*r);fx(ParticleTypes.SMALL_FLAME,v,2,.07,.07,.07,.004);if(i==age%5)fx(ParticleTypes.LAVA,v,1,0,0,0,0);}}
   return true;
  }
  if(age==FORGE_IN){
   buffEnd=world.getGameTime()+BUFF;
   var a=boss.getAttribute(Attributes.MOVEMENT_SPEED);
   if(a!=null){a.removeModifier(ENRAGE);a.addTransientModifier(new AttributeModifier(ENRAGE,.25,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));}
   int count=Math.clamp(2+2*(seats().size()/4),2,6);
   summon(count);
   sound(chest(),SoundEvents.BLAZE_SHOOT.value(),1.3f,.6f);
   sound(boss.position(),SoundEvents.ANVIL_LAND,1.35f,.52f);
   shockRing(boss.position(),4.2,16,ParticleTypes.LAVA,ParticleTypes.LARGE_SMOKE);
   fx(ParticleTypes.LAVA,chest(),15,.7,.65,.7,.05);
   LOG.info("CALDERA_FORGE buffTicks={} speed=1.25 damage=1.15 igniteTicks=60 summons={}",BUFF,followers.size());
   active=Special.NONE;
  }
  return false;
 }
 static void impact(Shot s,Vec3 v,long now){
  if(s.hit)return;s.hit=true;CalderaRelic.rm(s.vis);s.vis=null;
  fx(ParticleTypes.EXPLOSION_EMITTER,v.add(0,.63,0),1,0,0,0,0);
  sound(v,SoundEvents.GENERIC_EXPLODE.value(),1.7f,.58f+.09f*s.seat);
  sound(v,SoundEvents.ANVIL_LAND,.85f,.48f+.06f*s.seat);
  int tagged=0;var r=RiftService.get();
  for(var p:seats()){double d=p.position().distanceTo(v);if(d>5.6||!r.bossClear(boss,v.add(0,.65,0),p.getEyePosition()))continue;if(r.bossDamage(p,boss,4+(1-d/5.6)*11)){Vec3 away=p.position().subtract(v);double n=Math.hypot(away.x,away.z);double k=.22+.54*(1-d/5.6);if(n>.001)p.push(away.x/n*k,.24+.25*(1-d/5.6),away.z/n*k);else p.push(0,.47,0);p.syncVelocity=true;tagged++;}}
  shockRing(v,2.2,14,ParticleTypes.FLAME,ParticleTypes.LARGE_SMOKE);
  shockRing(v,4.4,12,ParticleTypes.SMALL_FLAME,ParticleTypes.LAVA);
  int pool=CalderaLakes.add(world,plan,v,serial*188L+s.seat*19L,now+160);
  LOG.info("CALDERA_METEOR_HIT serial={} seat={} target={} poolCells={} players={} pos={}",serial,s.seat,s.target,pool,tagged,BlockPos.containing(v));
 }
 static void dangerRing(Vec3 floor,int age,int launch){
  double progress=Math.clamp((age-(launch-22))/22.,0,1);
  double expand=1.1+4.3*((age-(launch-22))%11)/11.;
  for(int i=0;i<8;i++){
   double ang=i*Math.PI*.25+age*.09;
   fx(i%2==0?ParticleTypes.FLAME:ParticleTypes.SMALL_FLAME,floor.add(Math.cos(ang)*5.1,.14,Math.sin(ang)*5.1),1,.04,.02,.04,.003);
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
   // Dampen knockback and keep boss anchored near center while crown orbits.
   double dx=leapTo.x-boss.getX(),dz=leapTo.z-boss.getZ(),d2=dx*dx+dz*dz;
   if(d2>2.25){double inv=1.5/Math.sqrt(d2);boss.setPos(leapTo.x-dx*inv,boss.getY(),leapTo.z-dz*inv);}
   boss.setDeltaMovement(d2>.04?dx*.22:0,boss.getDeltaMovement().y,d2>.04?dz*.22:0);
   boss.resetFallDistance();
  }
  Vec3 c=crown();
  if(age<=WIND){
   double u=(double)age/WIND;
   if(main!=null){main.setPos(c);CalderaRelic.scale(main,.22+4.0*(u*u*(3-2*u)),age*.028);}
   if(age%3==0){for(int i=0;i<3;i++){double a=age*.08+i*2.094;Vec3 q=c.add(Math.cos(a)*(2.6-u),Math.sin(a*.78)*1.5,Math.sin(a)*(2.6-u));fx(ParticleTypes.FLAME,q,2,.15,.19,.15,.012);}}
   return true;
  }
  if(age==WIND+1){CalderaRelic.rm(main);main=null;for(Shot s:missiles)if(s!=null){s.vis=CalderaRelic.spawn(world,c,"caldera_meteor",1.94);}sound(c,SoundEvents.FIRECHARGE_USE,.95f,.6f);}
  boolean all=true;
  for(Shot s:missiles){
   if(s==null||s.hit)continue;all=false;
   double ang=2*Math.PI*s.seat/3.+.34;int launch=WIND+SPLIT+s.seat*LAUNCH_SPACING;
   Vec3 orbit=c.add(2.1*Math.cos(ang),.6+.5*Math.sin(ang*1.5),2.1*Math.sin(ang));
   if(age>=launch-22&&!s.launched&&s.b==null){
    var target=RiftService.get().bossPlayer(s.target);s.b=lockedFloor(target);
    if(s.b!=null){fx(ParticleTypes.LAVA,s.b.add(0,.15,0),7,.55,.09,.55,.006);sound(s.b,SoundEvents.FIRECHARGE_USE,.65f,.58f+.06f*s.seat);}
   }
   if(s.b!=null&&age>=launch-22&&age%2==0)dangerRing(s.b,age,launch);
   if(age==launch-10&&s.b!=null&&!s.launched)sound(s.b,SoundEvents.FIRECHARGE_USE,.72f,.85f+.07f*s.seat);
   if(age<launch){double f=Math.clamp((double)(age-WIND)/SPLIT,0,1);var v=c.lerp(orbit,Math.sin(f*Math.PI*.5));if(s.vis!=null){s.vis.setPos(v);CalderaRelic.scale(s.vis,1.87,s.seat+age*.065);}continue;}
   if(!s.launched){
    var chosen=RiftService.get().bossPlayer(s.target);
    if(!validVictim(chosen)){
     var options=seats();
     if(options.isEmpty()){
      s.hit=true;CalderaRelic.rm(s.vis);s.vis=null;
      fx(ParticleTypes.SMOKE,orbit,8,.3,.3,.3,.03);fx(ParticleTypes.LARGE_SMOKE,orbit,3,.2,.2,.2,.01);
      sound(orbit,SoundEvents.FIRE_EXTINGUISH,.8f,1.15f);
      continue;
     }
     chosen=options.get(s.seat%options.size());
    }
    Vec3 target=s.b!=null?s.b:lockedFloor(chosen);
    if(target==null){
     s.hit=true;CalderaRelic.rm(s.vis);s.vis=null;
     fx(ParticleTypes.SMOKE,orbit,8,.3,.3,.3,.03);
     sound(orbit,SoundEvents.FIRE_EXTINGUISH,.8f,1.15f);
     continue;
    }
    s.a=orbit;s.b=target;s.flight=Math.clamp((int)Math.ceil(s.a.distanceTo(s.b)/1.20),15,31);s.launched=true;s.age=0;
    shockRing(orbit,1.0,8,ParticleTypes.FLAME,ParticleTypes.CRIT);
    fx(ParticleTypes.SMALL_FLAME,target.add(0,.18,0),6,.55,.09,.55,.005);
    sound(orbit,SoundEvents.BLAZE_SHOOT.value(),1.15f,.72f+.11f*s.seat);
    LOG.info("CALDERA_METEOR_LAUNCH serial={} seat={} target={} flight={} pos={}",serial,s.seat,chosen.getUUID(),s.flight,BlockPos.containing(target));
   }
   double u=Math.clamp(s.age++/(double)s.flight,0,1);
   Vec3 v=s.a.lerp(s.b,u).add(0,Math.sin(u*Math.PI)*1.25,0);
   if(s.vis!=null){s.vis.setPos(v);CalderaRelic.scale(s.vis,1.65+.3*(1-u),age*.11+s.seat);}
   fx(ParticleTypes.FLAME,v,5,.32,.28,.32,.023);
   if(age%2==0){fx(ParticleTypes.LARGE_SMOKE,v,3,.25,.19,.25,.014);fx(ParticleTypes.LAVA,v,1,.18,.18,.18,.01);}
   if(u>=1)impact(s,s.b,world.getGameTime());
  }
  if(all){cleanupRelics();leaping=false;leapFrom=leapTo=null;active=Special.NONE;LOG.info("CALDERA_METEOR_END serial={}",serial);return false;}
  return true;
 }
 public static boolean update(InfernoController ic,ServerLevel w,Guardian g,ArenaConfig arena,long now,boolean busy){
  boolean floor=ic.tick(w,g,arena,now,busy);
  if(g.phase()!=2||w!=world)return floor;
  // A wall breach can invalidate the walkable surface. The controller must
  // rescan that floor, but the arm animation still owns its full attack slot.
  if(boss==g&&active==Special.KILN){
   if(now-start<194&&g.cast()==30)return true;
   ForgeChains.finishKiln(w);
   active=Special.NONE;
   return floor;
  }
  var geometry=ic.scenePlan();
  if(geometry==null||geometry.available()<8)return floor;
  if(boss!=g)bind(w,g,now);
  plan=geometry;
  if(blocked)return floor;
  if(active==Special.NONE&&!busy&&now>=ready&&now>=retryAt&&buffEnd<=world.getGameTime()){
   var p=seats();
   if(!p.isEmpty())start(switch(Math.floorMod(serial,3)){
    case 0->Special.METEORS;
    case 1->Special.FORGE;
    default->Special.KILN;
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
