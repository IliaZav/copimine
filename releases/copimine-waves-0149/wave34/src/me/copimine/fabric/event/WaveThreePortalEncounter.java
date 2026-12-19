package me.copimine.fabric.event;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.RiftMobs.Portal;
import me.copimine.fabric.RiftMobs.PortalGiant;
import me.copimine.fabric.RiftMobs.Riftling;
import me.copimine.fabric.RiftSounds;
import me.copimine.fabric.SealSceneTimeline;
import me.copimine.fabric.WaveThreePortalFrame;
import me.copimine.fabric.WaveThreePortalProfile;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Owns one real gate and its combat leases, including the identities of paid and outstanding slots. */
final class WaveThreePortalEncounter {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("copimine-wave-three");
    private static final AtomicLong IDS=new AtomicLong(System.currentTimeMillis());
    private static final int HELPER_SLOT=32,SEARCH_LIMIT=144,RESTORE_INTERVAL=5;
    private final RiftService host;
    private final WaveThreeHold hold=new WaveThreeHold();
    private final WaveThreeGiantCombat combat=new WaveThreeGiantCombat();
    private final Map<Integer,UUID> living=new LinkedHashMap<>();
    private final Map<UUID,ServerPlayer> viewers=new LinkedHashMap<>();
    private final WaveThreeGiantCombat.Sink giantSink=new WaveThreeGiantCombat.Sink(){
        @Override public boolean damage(ServerPlayer p,PortalGiant source,float amount){
            return owns(source)&&ready(p)&&host.bossDamage(p,source,amount);
        }
        @Override public boolean summon(PortalGiant source,Vec3 feet,int slot){return admitHelper(source,feet,slot);}
        @Override public List<? extends Mob> allies(PortalGiant source){
            if(!owns(source))return List.of();
            var allies=new ArrayList<Mob>();
            for(var id:living.values())if(world.getEntity(id) instanceof Riftling r&&r.isAlive())allies.add(r);
            return List.copyOf(allies);
        }
        @Override public void event(PortalGiant actor,int cue){
            if(!owns(actor))return;
            var sound=switch(cue){
                case 1->RiftSounds.WAVE3_GIANT_SWING;
                case 2->RiftSounds.WAVE3_GIANT_HEAVY;
                case 3->RiftSounds.WAVE3_GIANT_CALL;
                case WaveThreeGiantCombat.LIGHT_CONTACT,WaveThreeGiantCombat.HEAVY_CONTACT->RiftSounds.WAVE3_GIANT_HIT;
                case WaveThreeGiantCombat.AURA_BREATHE->RiftSounds.WAVE3_GIANT_AURA;
                case WaveThreeGiantCombat.CALL_SPAWN->RiftSounds.WAVE3_EMERGE;
                default->null;
            };
            if(sound!=null)play(actor.position(),sound,cue==2?.98f:.79f,1f);
        }
    };
    private ServerLevel world;
    private ArenaConfig arena;
    private WaveThreePortalTerrain.Placement at;
    private WaveThreePortalReceipt receipt;
    private Portal marker;
    private PortalGiant giant;
    private long generation,sceneId,seed,stageAt,giantBornAt,nextSpawn,nextRepair,nextFrame,stuckSince,clock;
    private long nextTerrainCheck;
    private int rosterSize;
    private byte stage;
    private boolean restored;
    private List<ServerPlayer> audience=List.of();
    private ServerPlayer holderSession;

    WaveThreePortalEncounter(RiftService host){this.host=host;}

    void tick(ServerLevel w,ArenaConfig a,RunState state,long tick,List<ServerPlayer> players){
        audience=players.stream().filter(p->p.level()==w&&p.isAlive()&&!p.isSpectator()&&canSend(p)).toList();
        clock=tick;
        if(marker==null){
            if(!open(w,a,state,tick))return;
        }
        if(!marker.isAlive()||world!=w||receipt.index()!=state.progress||generation!=state.generation){
            host.waveThreeRecover("Портал потерял свою опору или состояние. Прогресс сохранён.");return;
        }
        if(hasStage(WaveThreePortalFrame.CLOSING)){
            if(tick-stageAt>=WaveThreePortalProfile.CLOSE_TICKS){
                int completed=receipt.index();
                play(at.base(),RiftSounds.WAVE3_SETTLE,.84f,1f);
                LOG.info("WAVE3_GATE_CLOSED generation={} index={} scene={} elapsed={}",generation,completed,sceneId,tick-stageAt);
                clear();host.waveThreeAdvance(completed,w);
            }else advertise(false);
            return;
        }
        // Do not advance an old hold after the announced arch loses its real
        // footprint. Recheck before the final receipt as well as on a bounded cadence.
        if(tick>=nextTerrainCheck||(!receipt.captured()&&hold.progress()>=99)){
            nextTerrainCheck=tick+8;
            if(!WaveThreePortalTerrain.usable(w,a,at)){
                host.waveThreeRecover("Проём портала перекрыт или лишился опоры. Место и прогресс волны сохранены.");return;
            }
        }
        if(hasStage(WaveThreePortalFrame.OPENING)){
            if(tick-stageAt<WaveThreePortalProfile.OPEN_TICKS){advertise(false);return;}
            setStage(WaveThreePortalFrame.ACTIVE);
        }
        if(tick>=nextRepair){
            nextRepair=tick+RESTORE_INTERVAL;
            if(!restoreDebts(tick))return;
        }
        if(giant!=null&&!giant.isAlive()&&receipt.giantState()==WaveThreePortalReceipt.LIVE){
            host.waveThreeRecover("Гигант выбыл без подтверждённой победы. Его место сохранено.");return;
        }
        if(giant!=null&&giant.isAlive())combat.tick(giant,audience.stream().filter(this::ready).toList(),tick-giantBornAt,receipt.helperIssued(),giantSink);
        if(!host.waveThreeRunning()||!live())return;
        driveOrdinary(tick);
        if(!host.waveThreeRunning()||!live())return;
        if(!receipt.captured()){
            UUID old=hold.owner();
            int was=hold.progress();
            var eligible=new LinkedHashMap<UUID,ServerPlayer>();
            for(var p:audience)if(ready(p)&&WaveThreePortalTerrain.canHold(world,at,p))eligible.put(p.getUUID(),p);
            if(holderSession!=null&&eligible.get(old)!=holderSession){hold.forget();holderSession=null;}
            boolean captured=hold.tick(List.copyOf(eligible.keySet()));
            holderSession=eligible.get(hold.owner());
            marker.progress=hold.progress();
            if(!java.util.Objects.equals(old,hold.owner())||hold.progress()<was){
                if(hold.owner()!=null)play(at.base().add(0,.35,0),RiftSounds.WAVE3_HOLD,.56f,was==0?1.06f:.90f);
                nextFrame=0;
            }
            if(captured){
                if(!commit(receipt.capture()))return;
                LOG.info("WAVE3_GATE_CAPTURED generation={} index={} owner={} held={} giant={}",generation,receipt.index(),hold.owner(),hold.progress(),receipt.giantState());
                hold.forget();holderSession=null;
                play(at.base().add(0,1.3,0),RiftSounds.WAVE3_CAPTURE,.87f,.95f);
            }else if(hold.progress()==50)play(at.base().add(0,1,0),RiftSounds.WAVE3_HOLD,.61f,1.24f);
        }
        if(receipt.mayClose()){
            retireCombat();
            setStage(WaveThreePortalFrame.CLOSING);
            play(at.base().add(0,2.4,0),RiftSounds.WAVE3_COLLAPSE,.98f,1f);
        }else if(receipt.captured()&&!hasStage(WaveThreePortalFrame.SEALED_GUARD)){
            setStage(WaveThreePortalFrame.SEALED_GUARD);
        }else if(!receipt.captured()&&audience.stream().anyMatch(this::ready)&&tick>=nextSpawn){
            nextSpawn=tick+27;
            if(!admitNormal())return;
        }
        advertise(false);
    }

    private boolean open(ServerLevel w,ArenaConfig a,RunState state,long tick){
        world=w;arena=a;generation=state.generation;rosterSize=state.roster.size();
        sceneId=IDS.incrementAndGet();seed=SealSceneTimeline.seed(generation,state.progress+0x475445L);
        receipt=state.waveThreePortal;
        restored=receipt!=null;
        if(restored){
            at=new WaveThreePortalTerrain.Placement(new Vec3(receipt.x(),receipt.y(),receipt.z()),receipt.yaw());
            if(receipt.index()!=state.progress||!WaveThreePortalTerrain.usable(w,a,at)){
                host.waveThreeRecover("Сохранённое место портала недоступно. Разлом не перенесён и не закрыт.");return false;
            }
        }else{
            at=WaveThreePortalTerrain.choose(w,a,state.progress,seed);
            if(at==null){host.waveThreeRecover("Нет свободной арки высотой 7,2 блока и опоры для портала.");return false;}
            var p=at.base();
            if(!commit(WaveThreePortalReceipt.create(state.progress,p.x,p.y,p.z,at.yaw(),rosterSize)))return false;
        }
        Vec3 base=at.base();
        marker=host.spawn(w,RiftMobs.PORTAL,base.x,base.y,base.z);
        if(marker==null){host.waveThreeRecover("Не удалось создать портальный якорь.");return false;}
        marker.setup(generation,1);marker.setYRot(at.yaw());marker.index=receipt.index();marker.progress=receipt.captured()?100:0;
        giantBornAt=tick;nextSpawn=nextRepair=nextFrame=0;stuckSince=-1;
        nextTerrainCheck=tick;
        if(restored&&receipt.mayClose())setStage(WaveThreePortalFrame.CLOSING);
        else if(restored&&receipt.captured())setStage(WaveThreePortalFrame.SEALED_GUARD);
        else if(restored)setStage(WaveThreePortalFrame.ACTIVE);
        else{
            setStage(WaveThreePortalFrame.OPENING);
            play(base.add(0,1.8,0),RiftSounds.WAVE3_OPEN,1.03f,1f-receipt.index()*.07f);
        }
        LOG.info("WAVE3_GATE_OPEN generation={} index={} scene={} restored={} normal={} anchor={} yaw={}",
                generation,receipt.index(),sceneId,restored,receipt.normalBudget(),base,at.yaw());
        return true;
    }

    private boolean commit(WaveThreePortalReceipt wanted){
        receipt=wanted;
        return host.waveThreeCheckpoint(wanted);
    }
    private boolean restoreDebts(long tick){
        // Existing actors stay in their slots. Restoring debt never spends a second finite admission.
        int restoredSlots=0;
        if(receipt.index()==1&&receipt.giantState()!=WaveThreePortalReceipt.DEFEATED&&giant==null){
            var p=WaveThreePortalTerrain.emergence(world,arena,at,103,1.18,3.65);
            if(p!=null){
                giant=host.spawn(world,RiftMobs.PORTAL_GIANT,p.x,p.y,p.z);
                if(giant!=null){
                    giant.bind(generation,3,receipt.index());
                    giant.addTag("copimine.wave3.giant");
                    var hp=giant.getAttribute(Attributes.MAX_HEALTH);
                    if(hp!=null)hp.setBaseValue(Math.clamp(132+12*(Math.max(1,rosterSize)-2),120,240));
                    boolean first=receipt.giantState()==WaveThreePortalReceipt.RESERVED;
                    giant.setHealth(first?giant.getMaxHealth():Math.min(receipt.giantHp(),giant.getMaxHealth()));
                    if(first&&!commit(receipt.giantHealth(giant.getHealth())))return false;
                    giantBornAt=tick;nextFrame=0;
                    if(first)play(p.add(0,1.55,0),RiftSounds.WAVE3_GIANT,1.03f,.89f);
                    LOG.info("WAVE3_GIANT_BOUND generation={} scene={} actor={} existingDebt={} hp={}",
                            generation,sceneId,giant.getUUID(),!first,giant.getHealth());
                }
            }
            if(giant==null){
                if(stuckSince<0)stuckSince=tick;
                if(tick-stuckSince>=SEARCH_LIMIT){
                    host.waveThreeRecover("Нет безопасного выхода Гиганта. Его обязательное место сохранено.");return false;
                }
            }else stuckSince=-1;
        }
        if(!restored)return true;
        // Pace reconstruction to one prior ordinary/helper slot per pass; no recreated entrance sounds.
        for(int i=0;i<receipt.normalIssued();i++)if((receipt.normalLiveMask()&(1<<i))!=0&&!living.containsKey(i)){
            if(spawnOrdinary(i,null))++restoredSlots;
            break;
        }
        if(restoredSlots==0)for(int i=0;i<receipt.helperIssued();i++)if((receipt.helperLiveMask()&(1<<i))!=0&&!living.containsKey(HELPER_SLOT+i)){
            spawnOrdinary(HELPER_SLOT+i,null);break;
        }
        return true;
    }

    private boolean admitNormal(){
        if(receipt.captured()||receipt.normalIssued()>=receipt.normalBudget())return true;
        // Count entrenched debt as well as physically present actors; recovery cannot evade a cap.
        if(Integer.bitCount(receipt.normalLiveMask())>=WaveThreePortalProfile.normalCap(rosterSize))return true;
        int slot=receipt.normalIssued();
        if(!spawnOrdinary(slot,null)){nextSpawn=clock+11;return true;}
        if(!commit(receipt.issueNormal()))return false;
        var r=world.getEntity(living.get(slot));
        if(r!=null)play(r.position().add(0,.7,0),RiftSounds.WAVE3_EMERGE,.68f,.97f+receipt.index()*.08f);
        nextFrame=0;
        return true;
    }

    private boolean spawnOrdinary(int slot,Vec3 approved){
        boolean helper=slot>=HELPER_SLOT;
        boolean spider=!helper&&(receipt.index()==1?slot%3!=0:receipt.index()==2&&slot%3==1);
        var type=helper?RiftMobs.RIFT_SKELETON:spider?RiftMobs.RIFT_SPIDER:RiftMobs.RIFT_ENDER;
        double width=helper?.65:spider?1.20:.65,height=helper?2:spider?1:2.60;
        Vec3 p=approved==null?WaveThreePortalTerrain.emergence(world,arena,at,slot,width,height):approved;
        if(p==null||!inside(p,width)||!fitsActor(p,width,height))return false;
        var actor=host.spawn(world,type,p.x,p.y,p.z);
        if(actor==null)return false;
        int variant=helper?16+slot-HELPER_SLOT:receipt.index();
        if(!helper&&slot==0&&(receipt.index()==0||receipt.index()==2))variant=EliteWaveCombat.CASTER;
        else if(!helper&&slot==1&&receipt.index()==1)variant=EliteWaveCombat.WEAVER;
        actor.bind(generation,3,variant);
        actor.addTag(helper?"copimine.wave3.helper":"copimine.wave3.guard");
        if(variant==EliteWaveCombat.CASTER||variant==EliteWaveCombat.WEAVER){
            actor.addTag(variant==EliteWaveCombat.CASTER?"copimine.wave3.elite_caster":"copimine.wave3.elite_weaver");
            RiftService.eliteHealth(actor);
        }
        living.put(slot,actor.getUUID());
        return true;
    }

    private boolean inside(Vec3 p,double width){
        return arena.distanceSqr(p.x,p.z)<=Math.pow(Math.max(0,arena.radius()-width),2);
    }

    private boolean fitsActor(Vec3 p,double width,double height){
        // Checked again with the actual type dimensions, especially the Giant's suggested helper transform.
        double r=width*.51;
        var box=new AABB(p.x-r,p.y+.006,p.z-r,p.x+r,p.y+height,p.z+r);
        return world.hasChunkAt(BlockPos.containing(box.minX,p.y,box.minZ))&&world.hasChunkAt(BlockPos.containing(box.maxX,p.y,box.maxZ))
                &&world.hasChunkAt(BlockPos.containing(box.maxX,p.y,box.minZ))&&world.hasChunkAt(BlockPos.containing(box.minX,p.y,box.maxZ))
                &&world.getWorldBorder().isWithinBounds(box)&&!world.containsAnyLiquid(box)
                &&world.noCollision(null,box)&&world.getEntities((net.minecraft.world.entity.Entity)null,box,e->e instanceof LivingEntity living&&living.isAlive()).isEmpty();
    }

    private boolean admitHelper(PortalGiant source,Vec3 feet,int slot){
        if(!owns(source)||receipt.giantState()!=WaveThreePortalReceipt.LIVE||slot!=receipt.helperIssued()
                ||slot>=WaveThreePortalProfile.MAX_HELPERS||!spawnOrdinary(HELPER_SLOT+slot,feet))return false;
        if(!commit(receipt.issueHelper()))return false;
        LOG.info("WAVE3_GIANT_HELPER generation={} scene={} slot={}",generation,sceneId,slot);
        nextFrame=0;
        return true;
    }

    private void driveOrdinary(long tick){
        for(var e:new ArrayList<>(living.entrySet())){
            if(!(world.getEntity(e.getValue()) instanceof Riftling r)||!r.isAlive()){
                // A failed/missing ordinary body is not another finite spawn. Its originally issued slot was spent.
                loseOrdinary(e.getKey());
                if(!host.waveThreeRunning())return;
                continue;
            }
            var target=audience.stream().filter(p->ready(p)&&!p.isCreative())
                    .min(Comparator.comparingDouble(p->p.distanceToSqr(r))).orElse(null);
            if((r.variant()==EliteWaveCombat.CASTER||r.variant()==EliteWaveCombat.WEAVER)&&host.elitePortalTick(r,target))continue;
            if(target==null){r.getNavigation().stop();continue;}
            double distance=r.distanceToSqr(target);
            if(!r.hasLineOfSight(target)){
                if((tick+r.getId())%14==0)r.getNavigation().moveTo(target,1);
                continue;
            }
            boolean spider=r.getType()==RiftMobs.RIFT_SPIDER;
            host.waveThreeMove(r,target,spider?1.14:.96);
            if(distance<4.2&&Math.abs(r.getY()-target.getY())<1.6&&(tick+r.getId())%24==0)
                host.bossDamage(target,r,spider?3.5:4.5);
        }
    }

    private void loseOrdinary(int slot){
        living.remove(slot);
        commit(slot>=HELPER_SLOT?receipt.closeHelper(slot-HELPER_SLOT):receipt.closeOrdinary(slot));
    }

    boolean owns(PortalGiant mob){return mob!=null&&giant==mob&&realOwner(mob)&&mob.generation()==generation;}
    boolean owns(Riftling mob){return mob!=null&&realOwner(mob)&&mob.generation()==generation&&living.containsValue(mob.getUUID());}
    private boolean realOwner(LivingEntity source){
        return live()&&source.level()==world&&host.waveThreeRunning()&&!hasStage(WaveThreePortalFrame.CLOSING);
    }

    void hit(PortalGiant mob){
        if(owns(mob)&&mob.isAlive()&&receipt.giantState()==WaveThreePortalReceipt.LIVE&&Math.abs(receipt.giantHp()-mob.getHealth())>.001f)
            commit(receipt.giantHealth(mob.getHealth()));
    }
    void killed(LivingEntity victim,DamageSource source){
        if(victim instanceof PortalGiant g&&owns(g)){
            if(!(source.getEntity() instanceof ServerPlayer p)||!p.isAlive()||p.hasDisconnected()||!host.participant(p)){
                host.waveThreeRecover("Гигант погиб без участника. Его место сохранено.");return;
            }
            if(receipt.giantState()!=WaveThreePortalReceipt.LIVE)return;
            if(!commit(receipt.defeatGiant()))return;
            combat.forget(g);giant=null;nextFrame=0;
            LOG.info("WAVE3_GIANT_DEFEATED generation={} scene={} player={} captured={}",generation,sceneId,p.getUUID(),receipt.captured());
        }else if(victim instanceof Riftling r&&owns(r)){
            int slot=living.entrySet().stream().filter(e->e.getValue().equals(r.getUUID())).findFirst().orElseThrow().getKey();
            loseOrdinary(slot);
        }
    }

    boolean live(){return marker!=null&&receipt!=null&&at!=null;}
    Vec3 origin(){return at==null?null:at.base();}
    private boolean hasStage(byte value){return stage==value;}
    private void setStage(byte value){stage=value;stageAt=clock;nextFrame=0;}
    String objective(int completed){
        String s=switch(stage){
            case WaveThreePortalFrame.OPENING->"Портал раскрывается";
            case WaveThreePortalFrame.CLOSING->"Печать сомкнулась";
            case WaveThreePortalFrame.SEALED_GUARD->"Одолейте Гиганта";
            default->"Удерживайте площадку у рамки • "+hold.progress()+"%";
        };
        return s+"   "+completed+"/3";
    }

    private WaveThreePortalFrame frame(byte mode){return frame(mode,false);}
    private WaveThreePortalFrame frame(byte mode,boolean suspend){
        var p=at.base();
        int age=mode==WaveThreePortalFrame.CLEAR?0:(int)Math.clamp(clock-stageAt,0,WaveThreePortalFrame.MAX_AGE);
        int flags=mode==WaveThreePortalFrame.CLEAR?(suspend?WaveThreePortalFrame.SUSPEND_VIEW:0):(hold.owner()!=null?WaveThreePortalFrame.HAS_HOLDER:0)|
                (giant!=null&&giant.isAlive()?WaveThreePortalFrame.GIANT_ACTIVE:0);
        return new WaveThreePortalFrame(sceneId,generation,mode,receipt.index(),age,receipt.captured()?100:hold.progress(),
                p.x,p.y,p.z,at.yaw(),seed,receipt.serial(),flags);
    }
    private void advertise(boolean force){
        if(!live())return;
        boolean pulse=force||clock>=nextFrame;
        if(pulse)nextFrame=clock+7;
        Map<UUID,ServerPlayer> current=new LinkedHashMap<>();
        for(var p:audience)if(p.level()==world&&p.distanceToSqr(at.base())<=112*112&&canSend(p)){
            current.put(p.getUUID(),p);
            if(pulse||viewers.get(p.getUUID())!=p)ServerPlayNetworking.send(p,frame(stage));
        }
        for(var e:viewers.entrySet())if(current.get(e.getKey())!=e.getValue())sendClear(e.getValue(),true);
        viewers.clear();viewers.putAll(current);
    }
    private boolean canSend(ServerPlayer p){return !p.hasDisconnected()&&p.connection.hasClientLoaded()&&ServerPlayNetworking.canSend(p,WaveThreePortalFrame.ID);}
    private boolean ready(ServerPlayer p){
        return p.level()==world&&p.isAlive()&&!p.isSpectator()&&canSend(p)&&viewers.get(p.getUUID())==p;
    }
    private void sendClear(ServerPlayer p,boolean suspend){
        if(live()&&canSend(p))ServerPlayNetworking.send(p,frame(WaveThreePortalFrame.CLEAR,suspend));
    }
    void leave(ServerPlayer p){
        if(viewers.remove(p.getUUID(),p))sendClear(p,true);
        if(holderSession==p){hold.forget();holderSession=null;nextFrame=0;}
    }
    private void play(Vec3 point,SoundEvent sound,float volume,float pitch){
        host.bossSound(point.x,point.y,point.z,sound,volume,pitch);
    }
    private void retireCombat(){
        combat.reset();
        if(world!=null)for(var id:living.values()){
            var e=world.getEntity(id);
            if(e!=null)e.discard();
        }
        living.clear();
        if(giant!=null){giant.discard();giant=null;}
        hold.forget();holderSession=null;
    }
    void clear(){
        for(var p:viewers.values())sendClear(p,false);
        viewers.clear();retireCombat();
        if(marker!=null){marker.discard();marker=null;}
        stage=WaveThreePortalFrame.CLEAR;world=null;arena=null;receipt=null;at=null;audience=List.of();
    }
}
