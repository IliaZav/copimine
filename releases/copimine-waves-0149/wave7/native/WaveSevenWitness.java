package me.copimine.fabric.test;

import static me.copimine.fabric.test.TrialPeers.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.WaveSevenCastFrame;
import me.copimine.fabric.WaveSevenCastFrame.Cast;
import me.copimine.fabric.WaveSevenCastFrame.Trace;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.event.SealSceneLocks;
import me.copimine.fabric.event.WaveSevenMovementLock;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Headless Fabric: real registered peers, native cast channel, collisions and saved practice events. */
public final class WaveSevenWitness implements DedicatedServerModInitializer {
    private static final String MODE=System.getProperty("copimine.test.trialNative.mode","duo");
    private static final Path CHECKPOINT=Path.of("trial-native-witness.properties");
    private static final int CLEAR=0,ACTIVE=1,SUSPEND=2,WINDUP=0,LIVE=1,RECOVER=2;
    private static final Set<Integer> WARDEN=Set.of(1,2,3,4,21,22);
    // The activated staff is the bounded push here; generic old MAGE_REPEL is not a second damaging action.
    private static final Set<Integer> MAGE=Set.of(14,16,17,18,23,24,25,26);
    private static final UUID ID_A=id("NativeTrialA"), ID_B=id("NativeTrialB");
    private final RiftService r=RiftService.get();
    private ServerLevel level;
    private Vec3 anchor;
    private Peer a,b,guest;
    private final List<Peer> party=new ArrayList<>();
    private final Map<Peer,Integer> cursor=new HashMap<>();
    private final Map<Integer,UUID> owners=new HashMap<>();
    private final Map<Integer,Integer> actorType=new HashMap<>();
    private final Map<UUID,Set<Integer>> echoMoves=new HashMap<>();
    private final Map<Integer,Set<Integer>> seen=new HashMap<>();
    private final Map<Integer,Set<Integer>> released=new HashMap<>();
    private final Map<Integer,Set<Integer>> shotKinds=new HashMap<>();
    private final Set<Integer> physicalShots=new HashSet<>();
    private final Map<Integer,List<Historical>> nativeShotHistory=new HashMap<>();
    private final Set<Long> scenes=new HashSet<>();
    private final Map<Long,Cast> phases=new HashMap<>();
    private final Set<Long> handled=new HashSet<>();
    private final Set<Integer> cohort=new HashSet<>();
    private final List<Damage> damage=new ArrayList<>();
    private final Set<Integer> terminal=new HashSet<>();
    private final Set<Integer> actorsWithRealDamage=new HashSet<>();
    private final Set<Integer> attemptedShots=new HashSet<>();
    private final Set<Integer> projectileContact=new HashSet<>(), projectileCover=new HashSet<>();
    private final List<Impact> impactReceipts=new ArrayList<>();
    private boolean mageFangsNative,mageStepNative,mageVexNative,mageThreeSpears;
    private record SpearBirth(int id,int caster,long tick,Vec3 origin,Vec3 velocity){}
    private final List<SpearBirth> spearBirths=new ArrayList<>();
    private UUID oldEchoId;
    private WaveSevenCastFrame.Shot offeredShot;
    private long generation,handoff;
    private int start,stage=-1,stageAt,knockbackLockObservations,restoreJoinAt=-1,rejoinedAt=-1;
    private boolean done,knockbackWitness,coveredSonic,openSonic,legalEchoAttack,wrongOwnerRejected;
    private boolean sweepContact,burstContact,frontLocked,frontRecovered;
    private long frontHitAt=-1;
    private boolean echoAbsence,echoReturned,echoOwnerVerified,echoArrowOwnerHit,echoAxeContact,echoBurstContact;
    private boolean giantSpawned,wardenLow,mageLow,shooterLow;
    private long giantCalledAt=Long.MIN_VALUE, giantCallId;
    private int giantEntityId;
    private boolean coldJoinStarted,oldEchoAssetsClean;
    private ShotProbe projectile,echoProjectile;
    private long probeDeadline;
    private Pending probe;
    private Wall wall;
    private Properties old;
    private record Damage(UUID player,int direct,int causing,long time,float amount){}
    private record Pending(long id,int actor,int kind,long at,boolean wall,UUID victim,float startHealth,Vec3 atPoint){}
    private record ShotProbe(int actor,int entity,int kind,UUID victim,long launched,boolean blocked,Vec3 obstacle){}
    private record Impact(int actor,int kind,long time,Vec3 at,boolean struckBody){}
    private record Historical(long tick,NativeShot state){}

    private static UUID id(String n){return UUID.nameUUIDFromBytes(n.getBytes(StandardCharsets.UTF_8));}
    private static boolean coldRestore(){return MODE.endsWith("-restore");}
    private static boolean echoRestore(){return MODE.equals("cold-echo-restore");}
    private static boolean quick(){return MODE.equals("cold-handoff-seed");}
    private static boolean five(){return MODE.equals("five");}

    @Override public void onInitializeServer(){
        if(!Boolean.getBoolean("copimine.test.trialNative"))throw new IllegalStateException("local-only test opt-in");
        if(MODE.equals("footfall")){new FootfallWitness().register();return;}
        ServerTickEvents.START_SERVER_TICK.register(server->{
            rememberShots();
            for(var p:party)turn(p);turn(guest);
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity,w)->{
            if(w!=level||done||!(entity instanceof RiftMobs.Fireball ball)||!owned(ball)
                    ||!ball.entityTags().contains("copimine.w7_mage_spear"))return;
            var caster=w.getEntity(ball.owner());
            check(caster instanceof RiftMobs.Archmage&&owned(caster),"native spear birth lost trial ownership");
            spearBirths.removeIf(prior->ball.birth-prior.tick()>45);
            spearBirths.add(new SpearBirth(ball.getId(),ball.owner(),ball.birth,ball.position(),ball.getDeltaMovement()));
        });
        ServerTickEvents.END_LEVEL_TICK.register(w->{if(w==level)rememberShots();});
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((life,source,base,amount,blocked)->{
            if(done||level==null||blocked||amount<=0||!(life instanceof ServerPlayer p))return;
            var direct=source.getDirectEntity();var causing=source.getEntity();
            if(direct==null&&causing==null)return;
            damage.add(new Damage(p.getUUID(),direct==null?-1:direct.getId(),
                    causing==null?-1:causing.getId(),level.getGameTime(),amount));
            if(direct instanceof net.minecraft.world.entity.projectile.EvokerFangs&&owned(direct)
                    &&direct.entityTags().contains("copimine.w7_mage_fang")){
                check(r.participant(p),"actual Mage fang reached a non-participant");
                mageFangsNative=true;
            }
        });
    }

    private void prepare(MinecraftServer server)throws Exception{
        level=server.overworld();var spawn=level.getRespawnData().pos();level.getChunk(spawn);
        int sx=spawn.getX(),sz=spawn.getZ();
        double floor=FogFixtureTerrain.supportedArenaY(level,sx+.5,sz+.5,
                level.getHeight(Heightmap.Types.MOTION_BLOCKING,sx,sz));
        check(Double.isFinite(floor),"no real trial arena deck");
        anchor=new Vec3(sx+.5,floor,sz+.5);
        for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)
            level.getChunkAt(BlockPos.containing(anchor.add(x*16,0,z*16)));
        server.getGameRules().set(GameRules.SPAWN_MONSTERS,false,server);
        wall=new Wall(level);
        b=join(server,level,"NativeTrialB",anchor.add(-11,0,9));party.add(b);
        b.player().setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.NETHERITE_AXE));
        b.player().setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
        if(!echoRestore())joinA(server);
        if(five())for(int i=0;i<3;i++)party.add(join(server,level,"NativeTrialExtra"+i,anchor.add((i-1)*6,0,-13)));
        if(coldRestore()){
            old=read(CHECKPOINT);
            check(r.phase().name().equals("RECOVERY_REQUIRED")&&r.resumeEmpty(server)==1,"cold practice did not queue legitimate native resume");
        }else check(r.setArenaAt(server,anchor.x,anchor.y,anchor.z,38)==1&&r.wave(a.player(),7)==1,
                "practice W7 command did not start");
        generation=r.state().generation;
        guest=join(server,level,"NativeTrialGuest",anchor.add(16,0,-9));
        check(!r.participant(guest.player()),"late observer entered the frozen practice roster");
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),"tick rate 115");
        System.out.printf("COPIMINE_TRIAL_NATIVE START mode=%s generation=%d trueDeck=%.3f frozen=%d%n",MODE,generation,anchor.y,r.state().roster.size());
        start=server.getTickCount();
    }

    private void joinA(MinecraftServer server){
        a=join(server,level,"NativeTrialA",anchor.add(0,0,7));party.add(a);
        a.player().setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));
        a.player().setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
        check(a.player().getInventory().add(new ItemStack(Items.ARROW,12)),"finite fixture bow ammo was not given");
    }

    private static Properties read(Path p)throws Exception{
        var state=new Properties();try(var in=Files.newInputStream(p)){state.load(in);}return state;
    }

    private <T extends Entity> List<T> live(Class<T> type){
        return level.getEntitiesOfClass(type,new AABB(anchor,anchor).inflate(55,20,55),Entity::isAlive);
    }
    private boolean owned(Entity e) { return e!=null&&e.entityTags().contains("copimine.gen."+generation); }
    private Entity actor(int id){return level.getEntity(id);}
    private void rememberShots(){
        if(level==null||anchor==null||generation==0||stage<1||stage>3||done)return;
        long tick=level.getGameTime();
        nativeShotHistory.values().forEach(history->history.removeIf(s->tick-s.tick()>8));
        nativeShotHistory.values().removeIf(List::isEmpty);
        for(var e:level.getEntities((Entity)null,new AABB(anchor,anchor).inflate(55,20,55),
                x->x.isAlive()&&owned(x)&&(x instanceof Arrow||x instanceof RiftMobs.Fireball))){
            var state=nativeShot(e,generation);var history=nativeShotHistory.computeIfAbsent(e.getId(),ignored->new ArrayList<>());
            if(history.isEmpty()||!history.getLast().state().equals(state))history.add(new Historical(tick,state));
        }
    }

    private static boolean matches(NativeShot got,WaveSevenCastFrame.Shot s){
        return got!=null&&got.owned()&&got.caster()==s.actorId()
                &&got.pos().distanceToSqr(new Vec3(s.x(),s.y(),s.z()))<.0004
                &&got.velocity().distanceToSqr(new Vec3(s.vx(),s.vy(),s.vz()))<.0004;
    }

    private static int type(Entity actor){
        if(actor instanceof RiftMobs.Warden)return 0;
        if(actor instanceof RiftMobs.Echo)return 1;
        if(actor instanceof RiftMobs.Marksman||actor instanceof RiftMobs.PortalGiant)return 2;
        if(actor instanceof RiftMobs.Archmage)return 3;
        return -1;
    }

    private void take(Peer p,WaveSevenCastFrame f){
        check(f.generation()==generation&&f.trial()>=0&&f.trial()<=3&&f.sceneId()>0,"foreign trial frame: "+f);
        if(f.mode()!=ACTIVE){
            check(f.casts().isEmpty()&&f.shots().isEmpty(),"SUSPEND/CLEAR carried live visuals");
            if(f.mode()==CLEAR)terminal.add(f.trial()+10*p.player().getId());
            return;
        }
        check(f.dimension().equals(level.dimension().identifier().toString()),"cast frame in wrong dimension");
        scenes.add(f.sceneId());
        check(f.casts().stream().filter(c->c.kind()==24&&c.phase()==LIVE).count()<=1,
                "multiple Archmage Crown plans coexisted");
        for(var c:f.casts()){
            check(c.id()>0&&c.actorId()>0&&c.kind()>=1&&c.kind()<=28&&c.phase()>=WINDUP&&c.phase()<=RECOVER
                    &&c.age()>=0&&c.duration()>0&&c.age()<=c.duration()&&!c.traces().isEmpty(),"unbounded cast: "+c);
            var e=actor(c.actorId());
            int actual=type(e);
            if(actual>=0){
                check(actual==f.trial()&&owned(e),"cast claimed another trial/attempt actor");
                actorType.put(c.actorId(),actual);
            }
            if(f.trial()==1){
                if(e instanceof RiftMobs.Echo echo&&echo.duel!=null)owners.put(c.actorId(),echo.duel.owner());
                var owner=owners.get(c.actorId());
                check(owner!=null&&owner.equals(p.id()),"private Echo cast reached other peer "+p.id()+" / "+c);
                echoMoves.computeIfAbsent(owner,ignored->new HashSet<>()).add((int)c.kind());
            }
            if(c.kind()==27)checkGiantCue(f,c,e);
            var prev=phases.get(c.id());
            if(prev==null||c.phase()>=prev.phase())phases.put(c.id(),c);
            if(prev!=null)check(prev.kind()==c.kind()&&prev.actorId()==c.actorId(),"unstable cast identity");
            seen.computeIfAbsent((int)f.trial(),ignored->new HashSet<>()).add((int)c.kind());
            if(c.phase()==LIVE){
                released.computeIfAbsent((int)f.trial(),ignored->new HashSet<>()).add((int)c.kind());
                // Literal LIVE guide and immutable ENTITY_LOAD records are independent of Netty.
                // The 17t release differs from individual 6/8t impact leases.
                if(c.kind()==16&&c.duration()==17&&!mageThreeSpears){
                    long began=f.tick()-c.age();
                    var births=spearBirths.stream().filter(q->q.caster()==c.actorId()
                            &&Math.abs(q.tick()-began)<=2).toList();
                    check(c.traces().size()==3,"Spear release was not a signed three-lane volley");
                    if(!births.isEmpty()){
                        check(births.size()==3&&births.stream().map(SpearBirth::id).distinct().count()==3,
                                "native Spear release did not contain exactly three new entities");
                        int directions=0;
                        for(var q:births){
                            var v=q.velocity();
                            check(Math.abs(v.length()-.61)<.001,"actual spear had the wrong speed");
                            int match=-1;
                            for(int lane=0;lane<3;lane++){
                                var t=c.traces().get(lane);
                                var axis=end(t).subtract(from(t)).normalize();
                                if(from(t).distanceToSqr(q.origin())<.00001
                                        &&axis.dot(v.normalize())>.9999)match=lane;
                            }
                            check(match>=0&&(directions&(1<<match))==0,"actual spear did not launch in a separate committed direction");
                            directions|=1<<match;
                        }
                        mageThreeSpears=true;
                        System.out.printf("COPIMINE_TRIAL_NATIVE SPEAR_VOLLEY actors=%s speed=.61 signed=true age=%d%n",
                                births.stream().map(SpearBirth::id).toList(),c.age());
                    }
                }
                if(c.kind()==17&&e instanceof RiftMobs.Archmage&&c.age()<7&&!c.traces().isEmpty()){
                    var t=c.traces().getFirst();
                    if(from(t).distanceToSqr(end(t))>3&&e.position().distanceToSqr(end(t))<.32)mageStepNative=true;
                }
                if(c.duration()<=8&&c.traces().size()==1){
                    var t=c.traces().getFirst();
                    if(from(t).distanceToSqr(end(t))<=.19)impactReceipts.add(new Impact(c.actorId(),c.kind(),level.getGameTime(),
                            from(t),t.halfWidth()>.19));
                }
            }
            for(var trace:c.traces())check(Double.isFinite(trace.x()+trace.y()+trace.z()+trace.tx()+trace.ty()+trace.tz())
                    &&Float.isFinite(trace.halfWidth()+trace.height())&&trace.halfWidth()>=0&&trace.height()>=0,
                    "invalid native trial trace");
        }
        var samples=p.atAppend().remove(f);
        for(var s:f.shots()){
            var shot=actor(s.entityId());
            var caster=actor(s.actorId());
            check(s.age()>=0&&Double.isFinite(s.x()+s.y()+s.z()+s.vx()+s.vy()+s.vz()),"invalid real shot frame");
            if(f.trial()==1){
                if(caster instanceof RiftMobs.Echo echo&&echo.duel!=null)owners.put(s.actorId(),echo.duel.owner());
                check(p.id().equals(owners.get(s.actorId())),"private Echo shot escaped owner");
            }
            var emitted=samples==null?null:samples.get(s.entityId());
            var history=nativeShotHistory.getOrDefault(s.entityId(),List.of());
            var constructed=TrialSceneSnapshot.nativeShot(f,s.entityId());
            check(matches(constructed,s),
                    "typed shot not backed by the actual live game entity while snapshot was built: "
                            +s+" / built="+constructed+" append="+emitted+" history="+history);
            physicalShots.add(s.entityId());
            if(shot==null||!shot.isAlive())continue; // actual contact can occur before this receiver drains its queue
            if(p==a&&s.age()<=3&&(s.kind()==7||s.kind()==11||s.kind()==12||s.kind()==13||s.kind()==16)
                    &&!attemptedShots.contains(s.entityId()))offeredShot=s;
            shotKinds.computeIfAbsent(s.actorId(),ignored->new HashSet<>()).add((int)s.kind());
        }
    }

    private void readFrames(){
        for(var p:party){
            drain(p);
            int i=cursor.getOrDefault(p,0);
            while(i<p.frames().size())take(p,p.frames().get(i++));
            cursor.put(p,i);
        }
        drain(guest);
        check(guest.frames().isEmpty(),"unauthorized late visitor received a typed Wave VII frame");
        for(var p:party)for(var e:owners.entrySet())if(!p.id().equals(e.getValue()))
            check(!p.tracked().containsKey(e.getKey()),"non-owner received vanilla Echo actor spawn");
        for(var e:owners.entrySet())check(!guest.tracked().containsKey(e.getKey()),"late visitor received vanilla Echo actor spawn");
    }

    private void supported(Peer peer,Vec3 xz){
        double y=FogFixtureTerrain.supportedArenaY(level,xz.x,xz.z,anchor.y);
        check(Double.isFinite(y),"fixture target has no physically usable trial floor: "+xz);
        place(peer,new Vec3(xz.x,y,xz.z));
    }

    private void parkSupport(Peer peer,Vec3 xz){
        double y=FogFixtureTerrain.supportedArenaY(level,xz.x,xz.z,anchor.y);
        if(Double.isFinite(y))place(peer,new Vec3(xz.x,y,xz.z));
    }

    private void approach(Peer p,LivingEntity enemy,double near){
        for(int i=0;i<8;i++){
            double theta=i*Math.PI/4;
            var at=enemy.position().add(Math.cos(theta)*near,0,Math.sin(theta)*near);
            double y=FogFixtureTerrain.supportedArenaY(level,at.x,at.z,anchor.y);
            if(!Double.isFinite(y))continue;
            var dest=new Vec3(at.x,y,at.z);
            place(p,dest);
            if(p.player().hasLineOfSight(enemy))return;
        }
        throw new AssertionError("could not find a genuine reachable attack angle for "+enemy.getType());
    }

    private void kill(Peer p,LivingEntity enemy){
        wall.clear();approach(p,enemy,2.1);
        var attribute=p.player().getAttribute(Attributes.ATTACK_DAMAGE);
        double old=attribute.getBaseValue();
        attribute.setBaseValue(1600);
        try{playerAttack(p,enemy);}finally{attribute.setBaseValue(old);}
        check(!enemy.isAlive(),"legal native serverbound attack did not clear armed actor "+enemy.getType()+" hp="+enemy.getHealth());
    }

    private boolean chip(Peer p,LivingEntity enemy,double fraction){
        approach(p,enemy,2.6);
        float damage=enemy.getHealth()-enemy.getMaxHealth()*(float)fraction;
        return damage>0&&enemy.hurtServer(level,level.damageSources().playerAttack(p.player()),damage);
    }

    private boolean has(int phase,int kind){return seen.getOrDefault(phase,Set.of()).contains(kind);}
    private boolean actualHit(int actor,UUID victim,long after){
        return damage.stream().anyMatch(d->d.player().equals(victim)&&d.time()>=after&&(d.direct()==actor||d.causing()==actor));
    }

    private Cast current(int actor){
        if(a==null||a.last()==null||a.last().mode()!=ACTIVE)return null;
        return a.last().casts().stream().filter(c->c.actorId()==actor&&c.phase()==WINDUP).findFirst().orElse(null);
    }
    private static Vec3 from(Trace t){return new Vec3(t.x(),t.y(),t.z());}
    private static Vec3 end(Trace t){return new Vec3(t.tx(),t.ty(),t.tz());}

    private void armProbe(Cast c,int witnessStage){
        if(!handled.add(c.id())||c.traces().isEmpty())return;
        int kind=c.kind();
        if(kind!=1&&kind!=2&&kind!=3&&kind!=4&&kind!=14&&kind!=18&&kind!=21&&kind!=22)return;
        var t=c.traces().get(c.traces().size()/2);var from=from(t);var to=end(t);
        var nativeActor=actor(c.actorId());
        if(kind==22){
            if(nativeActor==null)return;
            from=nativeActor.position().add(0,1.1,0);to=from.add(0,0,9.5);
        }
        boolean ring=kind==2||kind==4;
        if(!ring&&kind!=14&&from.distanceToSqr(to)<3)return;
        boolean cover=kind==3&&!coveredSonic || kind==22;
        if(cover&&from.distanceToSqr(to)<36)return;
        Vec3 aim=kind==3||kind==18?from.lerp(to,.65):from.lerp(to,.55);
        if(ring&&nativeActor!=null){
            aim=nativeActor.position().lerp(from.lerp(to,.5),kind==2?.61:.56);
        }
        if(cover){
            wall.install(from,to,.40);
            aim=from.lerp(to,.75);
        }
        supported(a,aim);
        probe=new Pending(c.id(),c.actorId(),kind,level.getGameTime(),cover,a.id(),a.player().getHealth(),a.player().position());
        probeDeadline=level.getGameTime()+c.duration()-c.age()+12;
        actorType.put(c.actorId(),witnessStage);
    }

    private void finishProbe(){
        if(probe==null)return;
        var c=phases.get(probe.id());
        if(c==null||c.phase()==WINDUP){
            if(level.getGameTime()>probeDeadline){probe=null;wall.clear();}
            return;
        }
        var q=probe;probe=null;wall.clear();
        boolean hit=actualHit(q.actor(),q.victim(),q.at()+2);
        if(q.kind()==3&&q.wall()){
            check(!hit&&a.player().getHealth()>=q.startHealth()-.01,"Sonic damaged a physically occluded body");
            coveredSonic=true;
        }else if(q.kind()==22){
            check(hit,"R10 intentional same-floor Resonance failed its through-cover contact");
        }else if(hit){
            actorsWithRealDamage.add(q.actor());
            if(q.kind()==1)knockbackWitness|=a.player().getDeltaMovement().horizontalDistanceSqr()>.05;
            if(q.kind()==2)sweepContact=true;
            if(q.kind()==3)openSonic=true;
            if(q.kind()==4)burstContact=true;
            if(q.kind()==21&&!frontLocked){
                check(WaveSevenMovementLock.locked(a.player()),"actual FRONT damage did not apply the bounded movement lock");
                frontLocked=true;
                frontHitAt=damage.stream().filter(d->d.player().equals(a.id())&&d.causing()==q.actor()&&d.time()>=q.at())
                        .mapToLong(Damage::time).max().orElse(level.getGameTime());
                var before=a.player().position();
                FogFixtureTerrain.step(a.player(),before.add(.29,0,0));
                check(a.player().position().distanceToSqr(before)<.0001,
                        "native serverbound movement escaped a live FRONT control lock");
            }
        }
    }

    private boolean projectileProof(int trial){
        if(projectile!=null){
            var q=projectile;var shot=actor(q.entity());
            if(shot!=null&&shot.isAlive()&&level.getGameTime()-q.launched()<=17)return true;
            projectile=null;wall.clear();
            var impact=impactReceipts.stream().filter(h->h.time()>=q.launched()&&h.actor()==q.actor()
                    &&h.kind()==q.kind()&&h.struckBody()!=q.blocked()
                    &&(q.blocked()?h.at().distanceToSqr(q.obstacle())<1.6:
                            b.player().getBoundingBox().inflate(.65).contains(h.at()))).findFirst().orElse(null);
            boolean wound=damage.stream().anyMatch(d->d.player().equals(q.victim())&&d.time()>=q.launched()
                    &&(d.direct()==q.entity()||trial==3&&impact!=null&&d.causing()==q.actor()
                            &&Math.abs(d.time()-impact.time())<=5));
            if(q.blocked()){
                check(!wound,"real projectile damaged a body behind the verified native wall");
                if(impact!=null&&(shot==null||!shot.isAlive()||shot.getDeltaMovement().lengthSqr()<.025))
                    projectileCover.add(trial);
            }else if(wound&&impact!=null)projectileContact.add(trial);
            if(trial==3)System.out.printf(
                    "COPIMINE_TRIAL_NATIVE SPEAR_PROBE id=%d wall=%s wound=%s impact=%s ticks=%d%n",
                    q.entity(),q.blocked(),wound,impact,level.getGameTime()-q.launched());
            return false;
        }
        var packet=offeredShot;offeredShot=null;
        if(packet==null||attemptedShots.contains(packet.entityId())
                ||(projectileContact.contains(trial)&&projectileCover.contains(trial)))return false;
        boolean cover=projectileContact.contains(trial);
        var shot=actor(packet.entityId());
        var shooter=actor(packet.actorId());
        if(shot==null||!shot.isAlive()||!owned(shot)||type(shooter)!=trial)return false;
        var pos=shot.position();
        var vel=shot.getDeltaMovement();
        if(vel.horizontalDistanceSqr()<.18||Math.abs(vel.y)>.48)return false;
        var axis=vel.normalize();
        var near=pos.add(axis.scale(cover?5.0:2.4));
        double deck=FogFixtureTerrain.supportedArenaY(level,near.x,near.z,anchor.y);
        if(!Double.isFinite(deck)||near.y<deck+.30||near.y>deck+1.62)return false;
        if(!FogFixtureTerrain.free(level,new Vec3(near.x,deck,near.z)))return false;
        Vec3 obstacle=null;
        if(cover){
            var start=pos.add(axis.scale(.2));
            if(start.distanceToSqr(near)<9)return false;
            obstacle=wall.install(start,near,.39);
            // The chosen body must still fit outside our real fixture blocks
            // on its original deck rather than being clipped into the cover
            // or parked on its roof. A bad test placement isn't a pass.
            if(!FogFixtureTerrain.free(level,new Vec3(near.x,deck,near.z))){
                wall.clear();return false;
            }
        }
        place(b,new Vec3(near.x,deck,near.z));
        // A straight spear travels .61 blocks/tick. Five velocity ticks only
        // cover 3.05 blocks, not the five-block behind-cover test location.
        // Validate alignment using the precise body distance on the unit axis;
        // the subsequent impact still has to occur in the live game world.
        var last=pos.add(axis.scale(pos.distanceTo(near)+.5));
        if(b.player().getBoundingBox().inflate(.20).clip(pos,last).isEmpty()){
            wall.clear();return false;
        }
        attemptedShots.add(packet.entityId());
        projectile=new ShotProbe(packet.actorId(),packet.entityId(),packet.kind(),b.id(),level.getGameTime(),cover,obstacle);
        return true;
    }

    private Cast wallFront;
    private double wallFrontHealth;
    private Vec3 wallFrontOpen, wallFrontFeet;
    private boolean wallFrontPrepared;
    private long wallPreparedAt, wallFrontId;

    // Real Warden, scheduler, block collision, target and damage receipt; only arms the existing FRONT at a controlled position.
    private void frontCover(MinecraftServer server, long now) throws ReflectiveOperationException {
        var list = live(RiftMobs.Warden.class);
        if (list.isEmpty()) return;
        var w = list.getFirst();
        if (!wallFrontPrepared) {
            var encounterField = RiftService.class.getDeclaredField("waveSeven");
            encounterField.setAccessible(true);
            var encounter = encounterField.get(r);
            var wardenField = encounter.getClass().getDeclaredField("warden");
            wardenField.setAccessible(true);
            Object controller = wardenField.get(encounter);
            if (!r.waveSevenReady(a.player()) || !r.waveSevenReady(b.player())
                    || !WaveSevenTrialFixtureControl.idle(controller,w)) return;
            double floor=FogFixtureTerrain.supportedArenaY(level,anchor.x-11,anchor.z-11,anchor.y);
            check(Double.isFinite(floor),"no known physical Warden fixture position");
            Vec3 feet = new Vec3(anchor.x-11,floor,anchor.z-11);
            wallFrontFeet = feet;
            w.setPos(feet.x,feet.y,feet.z);
            w.setDeltaMovement(Vec3.ZERO);
            w.setOnGround(true);
            Vec3 origin = feet.add(0,1.2,0);
            supported(a,feet.add(6,0,0));
            supported(b,feet.add(7,0,-12.0/13*4));
            wallFrontOpen = b.player().position();
            Vec3 offset = origin.add(0,0,-12.0/13*4);
            wall.install(offset,offset.add(9,0,0),.44);
            boolean accepted = WaveSevenTrialFixtureControl.prepare(controller,level,r,w,a.player(),feet,origin);
            check(accepted,"fixture failed to prepare actual FRONT");
            wallFrontId=WaveSevenTrialFixtureControl.frontId(controller);
            wallFrontPrepared=true;
            wallPreparedAt=now;
            System.out.printf("W7_FRONT_WITNESS_ARMED id=%d wallBlocks=%d feet=%s%n",wallFrontId,wall.saved.size(),wallFrontFeet);
            return;
        }
        check(now-wallPreparedAt<95,"wall FRONT never obtained native LIVE for committed id " + wallFrontId);
        w.setPos(wallFrontFeet.x,wallFrontFeet.y,wallFrontFeet.z);
        w.setDeltaMovement(Vec3.ZERO);
        w.setOnGround(true);
        if (wallFront == null) {
            Cast cue = phases.get(wallFrontId);
            if (cue==null || cue.kind()!=WaveSevenCastFrame.WARDEN_FRONT || cue.phase()!=WINDUP) return;
            check(!fixtureFrontTraceContains(cue.traces(),wallFrontOpen),"real warning already covered wall-protected player");
            check(fixtureFrontTraceContains(cue.traces(),a.player().position()),"real warning did not cover center control player");
            wallFront=cue;
            wallFrontHealth=b.player().getHealth();
            wall.clear();
            check(w.hasLineOfSight(b.player()),"removing real wall did not expose previously protected body");
            System.out.printf("W7_FRONT_WITNESS_OPEN id=%d warnAge=%d warnStrips=%d center=%s side=%s%n",wallFrontId,cue.age(),cue.traces().size(),a.player().position(),wallFrontOpen);
            return;
        }
        var state=phases.get(wallFront.id());
        if (state==null || state.phase()!=LIVE) return;
        System.out.printf("W7_FRONT_WITNESS_LIVE id=%d strips=%d knownDamage=%d%n",wallFrontId,state.traces().size(),damage.size());
        long centerDamage = damage.stream().filter(d -> d.player().equals(a.id()) && d.causing()==w.getId()
                && d.time()>=wallPreparedAt).count();
        long sideDamage = damage.stream().filter(d -> d.player().equals(b.id()) && d.causing()==w.getId()
                && d.time()>=wallPreparedAt).count();
        boolean centerStun = WaveSevenMovementLock.locked(a.player());
        boolean sideStun = WaveSevenMovementLock.locked(b.player());
        boolean sideLive = fixtureFrontTraceContains(state.traces(),wallFrontOpen);
        System.out.printf("W7_FRONT_WITNESS_OUTCOME id=%d warnStrips=%d liveStrips=%d centerDamage=%d centerStun=%s sideDamage=%d sideStun=%s sideHP=%.2f=>%.2f sideLive=%s%n",
                wallFrontId,wallFront.traces().size(),state.traces().size(),centerDamage,centerStun,
                sideDamage,sideStun,wallFrontHealth,b.player().getHealth(),sideLive);
        check(centerDamage==1 && centerStun, "control player within warning was not hit and briefly locked");
        check(sideDamage==0 && b.player().getHealth() >= wallFrontHealth-.01f
                && !sideStun,"actual FRONT damaged or stunned newly exposed unwarned player");
        check(!sideLive,"LIVE frame grew into previously occluded lane");
        System.out.printf("COPIMINE_TRIAL_NATIVE PASS mode=front-cover warnId=%d trueWall=true openedDuringWindup=true signedCenterHit=true unannouncedHealth=unchanged noStun=true liveSubset=true%n",wallFront.id());
        finish(server);
    }

    private static boolean fixtureFrontTraceContains(List<Trace> traces,Vec3 at) {
        for (Trace trace : traces) {
            Vec3 base=from(trace), along=end(trace).subtract(base).multiply(1,0,1);
            Vec3 delta=at.subtract(base).multiply(1,0,1);
            if (along.lengthSqr()<.001) continue;
            Vec3 direction=along.normalize();
            double forward=delta.dot(direction);
            double across=Math.abs(delta.x*direction.z-delta.z*direction.x);
            if (forward>=-.00001 && forward<=along.length()+.00001 && across<=trace.halfWidth()+.00001) return true;
        }
        return false;
    }

    private void warden(int elapsed){
        var list=live(RiftMobs.Warden.class);
        if(list.isEmpty())return;
        var w=list.getFirst();
        if(quick()||five()){if(elapsed>85)kill(a,w);return;}
        finishProbe();
        if(frontHitAt>=0&&!frontRecovered){
            long held=level.getGameTime()-frontHitAt;
            if(WaveSevenMovementLock.locked(a.player())){
                check(held<=20,"FRONT lock persisted beyond its 20 tick ownership");
                knockbackLockObservations++;
                return;
            }
            check(held>=19&&held<=21,"FRONT lock did not expire after actual contact: "+held);
            frontRecovered=true;
            System.out.printf("COPIMINE_TRIAL_NATIVE FRONT hit=true packetMoveDenied=true releasedAfter=%d%n",held);
        }
        var c=current(w.getId());
        if(c!=null&&probe==null)armProbe(c,0);
        if(c==null&&probe==null){
            boolean far=elapsed%360>=145&&elapsed%360<270;
            if(!wardenLow&&elapsed>420&&has(0,1)&&has(0,2)&&has(0,3))wardenLow=chip(a,w,.18);
            else parkSupport(a,w.position().add(0,0,far?10:3.1));
            if(seen.getOrDefault(0,Set.of()).containsAll(WARDEN)&&coveredSonic&&knockbackWitness
                    &&openSonic&&sweepContact&&burstContact&&frontRecovered
                    &&released.getOrDefault(0,Set.of()).containsAll(Set.of(1,2,3,4,21,22)))kill(a,w);
        }
    }

    private RiftMobs.Echo echo(UUID owner){
        for(var e:live(RiftMobs.Echo.class))if(e.duel!=null&&e.duel.owner().equals(owner))return e;
        return null;
    }

    private boolean echoArrow(RiftMobs.Echo bowEcho) {
        if(echoProjectile!=null){
            var q=echoProjectile;var old=actor(q.entity());
            if(old!=null&&old.isAlive()&&level.getGameTime()-q.launched()<=18)return true;
            echoProjectile=null;
            boolean wrong=damage.stream().anyMatch(d->d.direct()==q.entity()&&!d.player().equals(q.victim()));
            check(!wrong,"physical Echo arrow damaged a wrong player across its lane");
            if(damage.stream().anyMatch(d->d.direct()==q.entity()&&d.player().equals(q.victim())))echoArrowOwnerHit=true;
            return false;
        }
        var frame=offeredShot;
        if(echoArrowOwnerHit||frame==null||frame.actorId()!=bowEcho.getId()||frame.kind()!=7)return false;
        var shot=actor(frame.entityId());
        if(!(shot instanceof Arrow arrow)||!arrow.isAlive())return false;
        var pos=arrow.position();var velocity=arrow.getDeltaMovement();
        var along=velocity.normalize();
        if(along.horizontalDistanceSqr()<.9)return false;
        var ahead=pos.add(along.scale(2.5));
        double deck=FogFixtureTerrain.supportedArenaY(level,ahead.x,ahead.z,anchor.y);
        if(!Double.isFinite(deck)||ahead.y<deck+.35||ahead.y>deck+1.62)return false;
        supported(b,ahead);
        if(b.player().getBoundingBox().inflate(.22).clip(pos,pos.add(along.scale(5))).isEmpty())return false;
        attemptedShots.add(frame.entityId());
        echoProjectile=new ShotProbe(frame.actorId(),frame.entityId(),frame.kind(),a.id(),level.getGameTime(),false,null);
        return true;
    }

    private void echoTrial(MinecraftServer server,int now,int elapsed)throws Exception{
        var ea=echo(ID_A);var eb=echo(ID_B);
        if(ea!=null)owners.put(ea.getId(),ID_A);
        if(eb!=null)owners.put(eb.getId(),ID_B);
        if(echoRestore()){
            check(r.state().roster.size()==2&&r.state().roster.containsAll(Set.of(ID_A,ID_B))
                    &&r.waveSevenEchoCleared(ID_B)&&eb==null,"cold Echo revived a lawfully cleared owner or rerolled the roster");
            if(!coldJoinStarted&&elapsed>=25){
                check(a==null&&ea==null,"pending Echo spawned without admitted owner");
                joinA(server);coldJoinStarted=true;restoreJoinAt=now;return;
            }
            if(ea==null)return;
            var actors=old.getProperty("actors","");var shots=old.getProperty("shots","");
            check(!actors.contains(ea.getUUID().toString())&&live(Arrow.class).stream().noneMatch(q->shots.contains(q.getUUID().toString())),
                    "cold rebind resurrected an old actor or shot");
            check(r.state().generation==Long.parseLong(old.getProperty("generation"))
                    &&!r.waveSevenEchoCleared(ID_A),"not the same unfinished W7 objective");
            oldEchoAssetsClean=true;
            if(now-restoreJoinAt>=18)kill(a,ea);
            return;
        }
        if(echoAbsence&&!echoReturned&&now-restoreJoinAt>=20){
            var original=server.getPlayerList().getPlayer(ID_A);
            check(original==null,"genuine initial channel did not disconnect");
            check(live(Arrow.class).stream().noneMatch(s->s.getOwner()!=null&&s.getOwner().getUUID().equals(oldEchoId)),
                    "owner exit retained a live projectile");
            party.remove(a);joinA(server);echoReturned=true;rejoinedAt=now;return;
        }
        if(ea==null||eb==null){
            if(ea!=null&&r.waveSevenEchoCleared(ID_B)&&!MODE.equals("cold-echo-seed")&&elapsed>260)kill(a,ea);
            return;
        }
        if(!wrongOwnerRejected){
            approach(a,eb,2.2);float old=eb.getHealth();playerAttack(a,eb);
            check(eb.getHealth()==old,"a true foreign player attack damaged another owner's Echo");
            wrongOwnerRejected=true;
            approach(b,eb,2.2);playerAttack(b,eb);legalEchoAttack=eb.getHealth()<old;
            check(legalEchoAttack,"owner attack did not admit genuine damage");
        }
        if(quick()||five()){
            if(elapsed>=30)for(var candidate:live(RiftMobs.Echo.class)){
                if(candidate.duel==null)continue;
                var owner=party.stream().filter(p->p.id().equals(candidate.duel.owner())).findFirst().orElseThrow();
                kill(owner,candidate);
            }
            return;
        }
        if(MODE.equals("cold-echo-seed")&&live(Arrow.class).stream().anyMatch(s->s.getOwner()==ea)){
            kill(b,eb);
            check(r.waveSevenEchoCleared(ID_B)&&!r.waveSevenEchoCleared(ID_A),"partial owner completion not durable immediately");
            checkpoint(server,"partial",List.of(ea,eb));return;
        }
        if(MODE.equals("cold-echo-seed")){
            parkSupport(a,ea.position().add(0,0,7.2));
            return;
        }
        if(echoArrow(ea))return;
        if(!echoAbsence&&echoArrowOwnerHit&&live(Arrow.class).stream().anyMatch(s->s.getOwner()==ea)){
            oldEchoId=ea.getUUID();leave(a);echoAbsence=true;restoreJoinAt=now;return;
        }
        if(echoReturned&&now-rejoinedAt>=12)echoOwnerVerified=true;
        if(a.connection().isConnected())parkSupport(a,ea.position().add(0,0,echoOwnerVerified&&elapsed%145>=94?2.5:7.2));
        if(b.last()!=null&&b.last().mode()==ACTIVE){
            for(var c:b.last().casts())if(c.actorId()==eb.getId()&&(c.kind()==6||c.kind()==10)){
                if(c.phase()==WINDUP&&!c.traces().isEmpty()){
                    var t=c.traces().getFirst();
                    var start=from(t);var delta=end(t).subtract(start).multiply(1,0,1).normalize();
                    var at=delta.horizontalDistanceSqr()>.2?start.add(delta.scale(c.kind()==10?2.1:1.75)):eb.position().add(0,0,2.1);
                    parkSupport(b,at);
                }else if(c.phase()==LIVE){
                    boolean hit=actualHit(eb.getId(),b.id(),level.getGameTime()-Math.max(3,c.age()+1));
                    if(c.kind()==6)echoAxeContact|=hit;
                    if(c.kind()==10)echoBurstContact|=hit;
                }
            }
        }
        if(b.last()==null||b.last().casts().stream().noneMatch(c->c.actorId()==eb.getId()&&c.phase()==WINDUP))
            parkSupport(b,eb.position().add(0,0,elapsed%160<110?2.5:3.2));
        if(elapsed>165&&!has(1,10)&&eb.getHealth()>eb.getMaxHealth()*.26)chip(b,eb,.18);
        if(echoOwnerVerified&&echoArrowOwnerHit&&echoAxeContact&&echoBurstContact&&has(1,7)&&has(1,10)&&has(1,6)
                &&echoMoves.getOrDefault(ID_A,Set.of()).contains(7)&&echoMoves.getOrDefault(ID_B,Set.of()).contains(6)
                &&elapsed>240){
            kill(b,eb);kill(a,ea);
        }
    }

    private void checkGiantCue(WaveSevenCastFrame frame,WaveSevenCastFrame.Cast cast,Entity caster){
        check(frame.trial()==2,"Giant cue escaped the marksman trial");
        if(caster instanceof RiftMobs.Marksman mobile){
            check(owned(mobile)&&!mobile.defender,"wrong marksman attempted to summon the Giant");
            // The reservation is authored by the wounded marksman; its real spawn is the LIVE onset.
            if(cast.phase()==WINDUP){
                check(cast.duration()==40&&cast.traces().size()==1,"Giant summon lacked its signed 40t warning");
                check(giantCallId==0||giantCallId==cast.id(),"multiple defenders reserved for one cohort");
                if(giantCallId==0){
                    giantCallId=cast.id();
                    giantCalledAt=frame.tick()-cast.age();
                }
            }else if(cast.phase()==LIVE&&!giantSpawned){
                check(giantCallId==cast.id()&&Math.abs(frame.tick()-cast.age()-giantCalledAt-40)<=1,
                        "Giant release did not match the reserved 40t warning");
                var mouth=cast.traces().getFirst();
                var site=new Vec3(mouth.x(),mouth.y()-.04,mouth.z());
                var giant=live(RiftMobs.PortalGiant.class).stream().filter(this::owned)
                        .filter(e->e.entityTags().contains("copimine.wave7.defender"))
                        .filter(e->e.position().distanceToSqr(site)<2.25).findFirst().orElse(null);
                check(giant!=null&&giant.getCustomName()!=null&&"Великан Шпиля".equals(giant.getCustomName().getString()),
                        "Giant summon LIVE lacked the real separately named defender at the signed site");
                giantEntityId=giant.getId();
                giantSpawned=true;
                System.out.printf("COPIMINE_TRIAL_NATIVE GIANT caller=%d defender=%d delay=%d%n",
                        mobile.getId(),giantEntityId,frame.tick()-cast.age()-giantCalledAt);
            }
        }else if(caster instanceof RiftMobs.PortalGiant giant){
            check(owned(giant)&&giant.entityTags().contains("copimine.wave7.defender")
                    &&(giantEntityId==0||giant.getId()==giantEntityId),"Giant strike used a foreign actor");
        }else check(caster==null&&(cast.id()==giantCallId||cast.actorId()==giantEntityId),
                "Giant cue had no known native summoner or defender");
    }

    private void marksmen(int elapsed){
        var list=live(RiftMobs.Marksman.class);
        if(list.isEmpty())return;
        for(var m:list)cohort.add(m.getId());
        int count=five()?3:2;
        check(cohort.size()<=count,"marksman cohort duplicated or used wrong frozen scaling");
        if(quick()){if(elapsed>30)for(var m:list)kill(a,m);return;}
        var m=list.get((elapsed/155)%list.size());
        if(projectileProof(2))return;
        if(!shooterLow&&elapsed>=90){
            var mobile=list.stream().filter(s->!s.defender).findFirst().orElse(m);
            shooterLow=chip(a,mobile,.44);
        }
        else parkSupport(a,m.position().add(0,0,elapsed%350<155?9:elapsed%350<260?14:5.75));
        if(cohort.size()==count&&giantSpawned&&seen.getOrDefault(2,Set.of()).containsAll(Set.of(11,12,13,20,27))
                &&shotKinds.keySet().stream().filter(cohort::contains).count()==count&&elapsed>155
                &&projectileContact.contains(2)&&projectileCover.contains(2)){
            for(var enemy:list)kill(a,enemy);
        }
    }

    private void mage(int elapsed){
        var list=live(RiftMobs.Archmage.class);
        if(list.isEmpty())return;
        var m=list.getFirst();
        if(quick()||five()){if(elapsed>55)kill(a,m);return;}
        mageVexNative|=live(net.minecraft.world.entity.monster.Vex.class).stream().anyMatch(v->owned(v)
                &&v.entityTags().contains("copimine.w7_mage_vex"));
        finishProbe();
        if(probe==null&&projectileProof(3))return;
        var c=current(m.getId());
        if(c!=null&&probe==null)armProbe(c,3);
        if(c==null&&probe==null){
            if(!mageLow&&elapsed>560&&has(3,14)&&has(3,16))mageLow=chip(a,m,.42);
            else if(elapsed>=700&&(!projectileContact.contains(3)||!projectileCover.contains(3))){
                // Fixed mid-range band and an open inward lane. A stationary second peer can
                // otherwise become the nearest pawn and keep selecting the alternating melee menu.
                var towardCore=anchor.subtract(m.position()).multiply(1,0,1).normalize();
                if(towardCore.lengthSqr()<.5)towardCore=new Vec3(0,0,1);
                var along=towardCore.yRot((elapsed/225%3-1)*.52f);
                parkSupport(a,m.position().add(along.scale(9.4)));
                parkSupport(b,m.position().add(along.yRot(1.7f).scale(15.7)));
            }else parkSupport(a,m.position().add(0,0,elapsed%340<125?3.4:elapsed%340<240?8.3:12.4));
            if(seen.getOrDefault(3,Set.of()).containsAll(MAGE)&&mageFangsNative&&mageStepNative&&mageVexNative
                    &&actorsWithRealDamage.contains(m.getId())
                    &&shotKinds.getOrDefault(m.getId(),Set.of()).contains(16)
                    &&projectileContact.contains(3)&&projectileCover.contains(3))kill(a,m);
        }
    }

    private void checkpoint(MinecraftServer server,String mode,List<RiftMobs.Echo> known)throws Exception{
        var state=read(r.dir().resolve("event.properties"));
        check(Long.toString(generation).equals(state.getProperty("generation")),"wrong persisted practice generation");
        var p=new Properties();p.setProperty("generation",Long.toString(generation));p.setProperty("progress",Integer.toString(r.state().progress));
        p.setProperty("deadline",Long.toString(r.state().handoffAtMillis));
        p.setProperty("actors",String.join(";",known.stream().map(t->t.getUUID().toString()).toList()));
        p.setProperty("shots",String.join(";",live(Arrow.class).stream().filter(this::owned).map(t->t.getUUID().toString()).toList()));
        p.setProperty("nativeReceipt",state.getProperty("trial7.receipt",""));
        if(mode.equals("partial"))check(!p.getProperty("nativeReceipt").isEmpty(),"practice cold Echo lacks an actual durable owner receipt");
        try(var out=Files.newOutputStream(CHECKPOINT)){p.store(out,"fixture evidence only, not read by game");}
        System.out.printf("COPIMINE_TRIAL_NATIVE CHECKPOINT kind=%s generation=%d progress=%d deadline=%d%n",
                mode,generation,r.state().progress,r.state().handoffAtMillis);
        finish(server);
    }

    private void finish(MinecraftServer server){
        wall.clear();done=true;server.halt(false);
    }

    private void tick(MinecraftServer server){
        if(done||server.getTickCount()<25)return;
        try{
            if(start==0){prepare(server);return;}
            rememberShots();readFrames();int now=server.getTickCount();
            check(now-start<25000,"focused W7 watchdog "+r.statusLine()+" kinds="+seen+" shots="+shotKinds);
            if(coldRestore()&&r.phase().name().equals("RECOVERY_REQUIRED")&&now-start<180)return;
            check(!r.phase().name().equals("RECOVERY_REQUIRED"),"unexpected practice recovery "+r.statusLine());
            if(r.phase().name().equals("PRE_BOSS_COOLDOWN")){
                if(handoff==0)handoff=now;
                check(r.state().progress==4&&r.state().handoffAtMillis>0,"handoff before lawful clear");
                check(!Files.exists(r.dir().resolve("rewards.log")),"practice wrote official reward");
                if(MODE.equals("cold-handoff-seed")){checkpoint(server,"handoff",List.of());return;}
                if(MODE.equals("cold-handoff-restore")){
                    check(Long.toString(r.state().handoffAtMillis).equals(old.getProperty("deadline"))
                            &&Long.toString(generation).equals(old.getProperty("generation"))&&live(RiftMobs.Archmage.class).isEmpty(),
                            "cold complete handoff replayed full clock or resurrected Archmage");
                    System.out.printf("COPIMINE_TRIAL_NATIVE PASS mode=%s genuineHandoff=true unchangedDeadline=%d%n",MODE,r.state().handoffAtMillis);
                    finish(server);
                }
                return;
            }
            if(MODE.equals("cold-handoff-restore")&&r.wave()>=8
                    &&System.currentTimeMillis()>=Long.parseLong(old.getProperty("deadline"))){
                check(Long.toString(generation).equals(old.getProperty("generation"))
                        &&live(RiftMobs.Archmage.class).isEmpty()
                        &&(r.phase().name().equals("BOSS_CINEMATIC")||r.phase().name().equals("BOSS_ACTIVE")),
                        "expired cold handoff must enter only the Guardian without replaying Archmage");
                System.out.printf("COPIMINE_TRIAL_NATIVE PASS mode=%s elapsedDeadline=%s guardian=true%n",MODE,old.getProperty("deadline"));
                finish(server);return;
            }
            if(r.phase().name().equals("BOSS_ACTIVE")){
                check(handoff>0&&now-handoff>=790&&now-handoff<=810,"practice did not enter boss after the genuine existing 800 tick handoff");
                check(wrongOwnerRejected&&legalEchoAttack&&cohort.size()==(five()?3:2)&&giantSpawned&&scenes.size()>=4
                        &&!physicalShots.isEmpty()&&live(Arrow.class).stream().noneMatch(this::owned),"native W7 missing actual trial evidence");
                check(!SealSceneLocks.isLocked(a.player())&&!SealSceneLocks.isLocked(b.player())
                                &&!WaveSevenMovementLock.locked(a.player())&&!WaveSevenMovementLock.locked(b.player()),
                        "trial left a player control lease into Guardian");
                if(!five())check(echoOwnerVerified&&coveredSonic&&openSonic&&knockbackWitness
                        &&echoArrowOwnerHit&&echoAxeContact&&echoBurstContact&&mageFangsNative&&mageStepNative&&mageVexNative
                        &&sweepContact&&burstContact&&frontLocked&&frontRecovered,
                        "duo did not witness legal Echo melee, arrow and burst plus Warden cover/reach");
                System.out.printf("COPIMINE_TRIAL_NATIVE PASS mode=%s cohort=%d giant=true seen=%s released=%s shots=%d private=true "
                                +"echoArrowOwnerHit=%s echoAxeContact=%s echoBurstContact=%s sonicCover=%s nativePlayerAndWallImpacts=true boundedControlSamples=%d spearNativeTriad=%s boss=true%n",
                        MODE,cohort.size(),seen,released,physicalShots.size(),echoArrowOwnerHit,echoAxeContact,echoBurstContact,coveredSonic,knockbackLockObservations,mageThreeSpears);
                finish(server);return;
            }
            if(r.wave()!=7)return;
            int current=r.waveSevenTrialIndex();
            if(current!=stage){
                wall.clear();probe=null;projectile=null;offeredShot=null;if(stage>=0)check(current==stage+1,"skipped actual trial");
                stage=current;stageAt=now;
                if(echoRestore()&&current==2){
                    check(oldEchoAssetsClean&&r.waveSevenEchoCleared(ID_A)&&r.waveSevenEchoCleared(ID_B),
                            "unfinished Echo did not complete naturally after rebind");
                    System.out.printf("COPIMINE_TRIAL_NATIVE PASS mode=%s sameGeneration=%d remainingOnly=true noOldShots=true advanced=%d%n",MODE,generation,current);
                    finish(server);return;
                }
            }
            int elapsed=now-stageAt;
            if(elapsed>0&&elapsed%250==0)System.out.printf(
                    "COPIMINE_TRIAL_NATIVE TRACE mode=%s stage=%d age=%d seen=%s released=%s shots=%s near=%s covered=%s echo=%s/%s/%s FRONT=%s/%s%n",
                    MODE,stage,elapsed,seen.getOrDefault(stage,Set.of()),released.getOrDefault(stage,Set.of()),shotKinds,
                    projectileContact,projectileCover,echoArrowOwnerHit,echoAxeContact,echoBurstContact,frontLocked,frontRecovered);
            check(elapsed<6200,"fixture stalled in one trial after substages: "+stage+" kinds="+seen+" shots="+shotKinds);
            if (stage==0 && MODE.equals("front-cover")) frontCover(server, now);
            else if(stage==0)warden(elapsed);
            else if(stage==1)echoTrial(server,now,elapsed);
            else if(stage==2)marksmen(elapsed);
            else if(stage==3)mage(elapsed);
            for(var p:party)if(p.connection().isConnected()&&p.player().getHealth()<45){
                check(p.player().isAlive(),"a trial killed an idle synthetic member before the current witness finished");
                p.player().setHealth(p.player().getMaxHealth());
            }
        }catch(Throwable failure){
            System.err.printf("COPIMINE_TRIAL_NATIVE FAIL mode=%s stage=%d trial=%s kinds=%s released=%s shots=%s%n",
                    MODE,stage,r.statusLine(),seen,released,shotKinds);
            failure.printStackTrace();finish(server);
        }
    }
}
