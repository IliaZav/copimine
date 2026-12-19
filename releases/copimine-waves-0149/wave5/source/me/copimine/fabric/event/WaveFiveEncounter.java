package me.copimine.fabric.event;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import me.copimine.fabric.RiftMobs.Riftling;
import me.copimine.fabric.WaveFiveFogFrame;
import me.copimine.fabric.WaveFiveFogFrame.Bank;
import me.copimine.fabric.WaveFiveFogFrame.Refuge;
import me.copimine.fabric.WaveFiveRules;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import static me.copimine.fabric.WaveFiveFogFrame.*;

/** Generation-owned live fog, physical pressure and durable settlement for Wave V only. */
final class WaveFiveEncounter {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("copimine-wave-five");
    private static final AtomicLong IDS=new AtomicLong(System.currentTimeMillis());
    private static final int CHECKPOINT_EVERY=20, FRAME_PULSE=5, REFILL_DELAY=100;
    private static final int SPAWN_FAILURE_LIMIT=4, UNANSWERED_LOSS_LIMIT=3;
    // The existing route warning includes 60 ticks of headroom. A receipt
    // in the first half leaves the evaluated route plus at least 30 ticks.
    private static final int WARNING_RECEIPT_WINDOW=30, WARNING_RECEIPT_LIMIT=128;
    private record WarningDelivery(ServerGamePacketListenerImpl connection,long generation,long sceneId) {}
    private final RiftService host;
    private final WaveFiveExposure exposure=new WaveFiveExposure(this::mayTickExposure);
    private final Map<Integer,Riftling> slots=new LinkedHashMap<>();
    private final Map<UUID,ServerPlayer> viewers=new LinkedHashMap<>();
    private final Map<UUID,ServerPlayer> knownViewers=new LinkedHashMap<>();
    private final Map<UUID,Integer> viewFlags=new LinkedHashMap<>();
    private final LinkedHashMap<UUID,WarningDelivery> warningReceipts=new LinkedHashMap<>();
    private final Map<Integer,Integer> lostSlots=new LinkedHashMap<>();
    private ServerLevel world;
    private ArenaConfig arena;
    private RunState durable;
    private WaveFiveReceipt receipt;
    private List<Bank> banks=List.of();
    private int frozen,target,remaining,activeSinceCheckpoint,spawnFailures;
    private long generation,sceneId,tick,nextFrame,respawnAt,refillAt,emptySince=-1;
    private boolean started,hazard,restoreWarning,advancing;

    WaveFiveEncounter(RiftService host){this.host=host;}

    void tick(ServerLevel w,ArenaConfig a,RunState state,long clock){
        tick=clock;
        if(!started&&!open(w,a,state))return;
        if(world!=w||!arena.equals(a)||durable!=state||generation!=state.generation){
            fail("Чёрный туман потерял арену или поколение попытки.");return;
        }
        if(receipt.stage()==WaveFiveReceipt.COMPLETE){advance();return;}
        List<ServerPlayer> present=host.bossPlayers().stream().filter(this::eligible).toList();
        if(present.isEmpty()){
            if(emptySince<0)emptySince=tick;
            hazard=false;
            exposure.clear(tick);
            hold(false);
            advertise(present);
            return;
        }
        if(present.stream().anyMatch(p->!canSend(p))){
            fail("Клиент участника не поддерживает сцену Чёрного тумана. Обновите мод CopiMine и продолжите попытку.");return;
        }
        if(emptySince>=0){
            if(receipt.stage()==LIVE&&tick-emptySince>=20)restoreWarning=true;
            emptySince=-1;
        }
        if(restoreWarning){
            if(tick<respawnAt||!restoreWarning(present))return;
            advertise(present); // age zero on the rebuilt warning, never a skipped cue tick
            return;
        }
        if(hasMarkedGeometry()&&!WaveFiveShelterTerrain.valid(world,arena,receipt.refuges())){
            fail("Опора или потолок отмеченных убежищ изменились. Туман приостановлен без урона.");return;
        }
        if(!fillSlots()){
            if(started&&host.waveFiveRunning()&&(receipt.stage()==LIVE||receipt.stage()==WARN)){
                if(receipt.stage()==LIVE)restoreWarning=true;
                hazard=false;exposure.clear(tick);hold(false);advertise(List.of());
            }
            return;
        }
        if(receipt.stage()==WARN||receipt.stage()==LIVE){
            if(!hold(true))return;
        }else moveAndFight(present);
        if(!started||!host.waveFiveRunning())return;

        switch(receipt.stage()){
            case COMBAT -> combat(present);
            case WARN -> warning(present);
            case LIVE -> fog(present);
            case RECOVER -> recoverStage();
            default -> {fail("Неизвестная стадия Чёрного тумана.");return;}
        }
        if(!started||!host.waveFiveRunning()||advancing)return;
        if(++activeSinceCheckpoint>=CHECKPOINT_EVERY&&!checkpoint())return;
        advertise(present);
    }

    private boolean open(ServerLevel w,ArenaConfig a,RunState state){
        world=w;arena=a;durable=state;generation=state.generation;sceneId=IDS.incrementAndGet();
        frozen=state.roster.size();target=WaveFiveRules.cycles(frozen);
        if(frozen>WaveFiveRules.MAX_FROZEN){
            fail("Зафиксированный состав Волны V превышает вместимость поддерживаемой арены.");return false;
        }
        var saved=state.waveFive;
        if(saved==null&&state.progress!=0){
            fail("Старая незавершённая Волна V не содержит стадии, убежищ и квитанций отрядов; требуется восстановление.");return false;
        }
        if(saved!=null&&(!saved.certified(frozen,state.target,state.progress)
                ||saved.stage()==LIVE&&saved.remaining()==0)){
            fail("Квитанция Чёрного тумана не соответствует зафиксированному составу или циклу.");return false;
        }
        started=true;nextFrame=0;refillAt=tick+REFILL_DELAY;
        if(saved==null){
            int combat=WaveFiveRules.combatTicks(0);
            if(!commit(new WaveFiveReceipt(0,COMBAT,combat,combat,WaveFiveRules.pack(0,frozen,false),
                    0,0,List.of(),0),0))return false;
        }else{
            receipt=saved;remaining=saved.remaining();
            restoreWarning=saved.stage()==WARN||saved.stage()==LIVE;
            if(!restoreWarning&&!saved.refuges().isEmpty()&&saved.stage()==RECOVER&&remaining>0){
                // Fading scenery is best effort, never authorizes damage or a new protected cell.
                if(WaveFiveShelterTerrain.valid(world,arena,saved.refuges()))refreshBanks();
                else remaining=0;
            }
        }
        LOG.info("WAVE5_OPEN generation={} scene={} frozen={} target={} cycle={} stage={} remaining={} restored={}",
                generation,sceneId,frozen,target,receipt.cycle(),receipt.stage(),remaining,saved!=null);
        return true;
    }

    private boolean eligible(ServerPlayer p){
        return p!=null&&p.level()==world&&p.isAlive()&&!p.isSpectator()&&!p.isCreative()
                &&!p.hasDisconnected()&&host.participant(p)
                &&(sheltered(p)||WaveFiveShelterTerrain.inHazard(world,arena,p.position()));
    }

    private void combat(List<ServerPlayer> present){
        if(remaining>0)remaining--;
        if(remaining==0){
            int cycle=receipt.cycle();
            var plan=WaveFiveShelterTerrain.plan(world,arena,WaveFiveRules.zones(cycle,frozen),
                    WaveFiveRules.side(cycle,frozen),frozen,seed(0x5135L),present,WaveFiveRules.MAX_APPROACH_TICKS);
            if(plan==null||plan.refuges().isEmpty()||plan.capacity()<frozen||plan.requiredLeadTicks()<0
                    ||plan.requiredLeadTicks()>WaveFiveRules.MAX_APPROACH_TICKS){
                fail("Не найдено достаточно достижимых безопасных мест. Чёрный туман не запущен.");return;
            }
            int warn=WaveFiveRules.warnTicks(cycle,target,plan.requiredLeadTicks());
            if(!commit(new WaveFiveReceipt(cycle,WARN,warn,warn,receipt.packSize(),receipt.killedMask(),
                    receipt.refills(),plan.refuges(),0),cycle))return;
            refreshBanks();
            if(!hold(true))return;
            cueWarning();
            return;
        }
        if(allKilled()&&receipt.refills()<WaveFiveRules.MAX_REFILLS&&tick>=refillAt&&remaining>REFILL_DELAY){
            int cycle=receipt.cycle();
            var next=new WaveFiveReceipt(cycle,COMBAT,receipt.total(),remaining,
                    WaveFiveRules.pack(cycle,frozen,false),0,receipt.refills()+1,List.of(),0);
            if(!commit(next,cycle))return;
            retireSlots();
            LOG.info("WAVE5_REFILL generation={} cycle={} number={}",generation,cycle,receipt.refills());
        }
    }

    private void warning(List<ServerPlayer> present){
        if(remaining>0&&--remaining>0)return;
        // A certified floor is not the same as a certified approach: walls and
        // doors outside the marked cells can change while the warning is running.
        if(!WaveFiveShelterTerrain.valid(world,arena,receipt.refuges())){
            fail("Отмеченное убежище стало непригодным до начала тумана.");return;
        }
        recheckWarningApproaches(present);
        int cycle=receipt.cycle(),full=WaveFiveRules.hazardTicks(cycle,target);
        int start=receipt.resumeLiveTicks()>0?receipt.resumeLiveTicks():full;
        if(!commit(new WaveFiveReceipt(cycle,LIVE,full,start,receipt.packSize(),receipt.killedMask(),
                receipt.refills(),receipt.refuges(),0),cycle))return;
        hazard=true;
        host.bossSound(arena.x(),arena.y(),arena.z(),SoundEvents.WARDEN_ROAR,0.82f,.55f);
        applyExposure(present); // age zero: no blind free or unavoidable delayed first second
        LOG.info("WAVE5_LIVE generation={} cycle={} full={} remaining={} refuges={}",
                generation,cycle,full,start,receipt.refuges().size());
    }

    private void fog(List<ServerPlayer> present){
        if(remaining>0)remaining--;
        if(remaining>0){
            hazard=true;applyExposure(present);return;
        }
        hazard=false;exposure.clear(tick);
        int cycle=receipt.cycle(),decor=WaveFiveRules.AFTERMATH_DECOR_TICKS;
        // All cycles, including the final cloud, reserve exactly one real aftermath pack.
        var next=new WaveFiveReceipt(cycle,RECOVER,decor,decor,WaveFiveRules.pack(cycle,frozen,true),
                0,receipt.refills(),receipt.refuges(),0);
        if(!commit(next,cycle))return;
        retireSlots();
        host.bossSound(arena.x(),arena.y(),arena.z(),SoundEvents.BEACON_DEACTIVATE,.67f,1.22f);
        LOG.info("WAVE5_AFTERMATH generation={} cycle={} mandatorySlots={}",generation,cycle,receipt.packSize());
    }

    private void recoverStage(){
        if(remaining>0&&--remaining>0)return;
        if(!allKilled())return;
        int settled=receipt.cycle()+1;
        if(settled>=target){
            if(!commit(new WaveFiveReceipt(target,WaveFiveReceipt.COMPLETE,0,0,0,0,0,List.of(),0),target))return;
            LOG.info("WAVE5_COMPLETE generation={} completed={} frozen={}",generation,target,frozen);
            advance();
            return;
        }
        int combat=WaveFiveRules.combatTicks(settled);
        if(!commit(new WaveFiveReceipt(settled,COMBAT,combat,combat,WaveFiveRules.pack(settled,frozen,false),
                0,0,List.of(),0),settled))return;
        retireSlots();
        banks=List.of();
        LOG.info("WAVE5_SETTLED generation={} cycle={} next={}",generation,settled,receipt.cycle());
    }

    /** Same truthful geometry, a visible full re-warning, then only unpaid live time. */
    private boolean restoreWarning(List<ServerPlayer> present){
        var refuges=receipt.refuges();
        int approach=WaveFiveShelterTerrain.approachTicks(world,arena,refuges,present,WaveFiveRules.MAX_APPROACH_TICKS);
        if(approach<0||approach>WaveFiveRules.MAX_APPROACH_TICKS){
            fail("Нельзя безопасно продолжить: прежние убежища недоступны. Урон и прогресс приостановлены.");return false;
        }
        int cycle=receipt.cycle(),full=WaveFiveRules.warnTicks(cycle,target,approach);
        boolean returningFromLive=receipt.stage()==LIVE;
        int owed=returningFromLive?remaining:receipt.resumeLiveTicks();
        // Preserve a saved WARN remainder when it still allows a safe approach.
        // If a former LIVE cloud must be rebuilt, it always gets a fresh full warning.
        int warn=receipt.stage()==WARN&&remaining>=approach+WaveFiveRules.TELEGRAPH_TICKS?remaining:full;
        int total=receipt.stage()==WARN&&warn==remaining?receipt.total():full;
        if(!commit(new WaveFiveReceipt(cycle,WARN,total,warn,receipt.packSize(),
                receipt.killedMask(),receipt.refills(),refuges,owed),cycle))return false;
        restoreWarning=false;
        hazard=false;
        // A live scene's stage order may never run backwards on a viewer,
        // including a listener that did not receive the previous SUSPEND.
        if(returningFromLive){sceneId=IDS.incrementAndGet();nextFrame=0;}
        refreshBanks();
        cueWarning();
        LOG.info("WAVE5_REWARNING generation={} cycle={} warn={} resumeLiveTicks={}",generation,cycle,warn,owed);
        return true;
    }

    private void cueWarning(){
        warningReceipts.clear();
        host.bossSound(arena.x(),arena.y(),arena.z(),SoundEvents.BEACON_POWER_SELECT,.77f,.81f);
        LOG.info("WAVE5_WARNING generation={} cycle={} ticks={} refuges={}",generation,receipt.cycle(),remaining,receipt.refuges().size());
    }

    /** Late terrain edits must not turn a fair warning into an unavoidable hit.
     * Prove the existing slots together, then salvage players with valid paths
     * if one witness got cut off. Never move a refuge, rewind or pause LIVE. */
    private void recheckWarningApproaches(List<ServerPlayer> present){
        var warned=present.stream().filter(this::sawCurrentWarning).toList();
        if(warned.isEmpty()||routeTicks(warned)>=0)return;
        int withheld=0;
        var reachable=new ArrayList<ServerPlayer>(warned.size());
        // This exceptional fallback is bounded. An ordinary LIVE crossing does
        // one group graph at most, the same search budget used for recovery.
        for(var p:warned){
            if(sheltered(p)||(warned.size()<=8&&routeTicks(List.of(p))>=0))reachable.add(p);
            else {warningReceipts.remove(p.getUUID());withheld++;}
        }
        // Individually reachable does not prove that there are enough distinct
        // refuge cells. If that still cannot be shown, keep this cloud harmless
        // to those outside rather than assigning a fictitious seat.
        if(!reachable.isEmpty()&&routeTicks(reachable)<0){
            for(var p:reachable)if(!sheltered(p)){
                warningReceipts.remove(p.getUUID());withheld++;
            }
        }
        if(withheld>0)LOG.info("WAVE5_ROUTE_WITHHELD generation={} cycle={} players={}",generation,receipt.cycle(),withheld);
    }

    private int routeTicks(List<ServerPlayer> players){
        return WaveFiveShelterTerrain.approachTicks(world,arena,receipt.refuges(),players,WaveFiveRules.MAX_APPROACH_TICKS);
    }

    private boolean sawCurrentWarning(ServerPlayer player){
        var seen=warningReceipts.get(player.getUUID());
        return seen!=null&&seen.connection()==player.connection&&seen.generation()==generation&&seen.sceneId()==sceneId
                &&player.connection!=null&&player.connection.hasClientLoaded()&&canSend(player);
    }

    /** Player.doTick runs before END_SERVER_TICK; the lease must consult current feet
     * before its actual vanilla tick, not rely on the previous tick's audience. */
    private boolean mayTickExposure(ServerPlayer player){
        return live()&&eligible(player)&&!sheltered(player)&&sawCurrentWarning(player);
    }

    private void applyExposure(List<ServerPlayer> present){
        var exposed=new HashSet<UUID>();
        for(var p:present)if(!sheltered(p))exposed.add(p.getUUID());
        exposure.retain(exposed,tick);
        for(var p:present)if(exposed.contains(p.getUUID()))exposure.apply(p,WaveFiveRules.witherAmplifier(frozen),tick);
    }

    private boolean allKilled(){return receipt.killedMask()==(1<<receipt.packSize())-1;}
    private boolean hasMarkedGeometry(){
        return receipt!=null&&(receipt.stage()==WARN||receipt.stage()==LIVE||receipt.stage()==RECOVER&&remaining>0);
    }
    private int bit(int slot){return 1<<slot;}

    /** Reserve logical slots before any actor appears; retire partial materializations on failure. */
    private boolean fillSlots(){
        if(allKilled())return true;
        var missing=new ArrayList<Integer>();
        for(int slot=0;slot<receipt.packSize();slot++){
            if((receipt.killedMask()&bit(slot))!=0)continue;
            var actor=slots.get(slot);
            if(actor!=null&&actor.isAlive()&&!actor.isRemoved()&&actor.level()==world)continue;
            if(actor!=null){
                slots.remove(slot);
                cancel(actor);
                if(lostSlots.merge(slot,1,Integer::sum)>UNANSWERED_LOSS_LIMIT){
                    fail("Боевой слот Волны V исчез повторно без законного поражения.");return false;
                }
            }
            missing.add(slot);
        }
        if(missing.isEmpty())return true;
        if(tick<respawnAt)return false;
        var provisional=new LinkedHashMap<Integer,Riftling>();
        List<Refuge> forbidden=hasMarkedGeometry()?receipt.refuges():List.of();
        for(int slot:missing){
            Vec3 feet=spawnFeet(slot,forbidden,provisional);
            var mob=feet==null?null:host.waveFiveSpawn(world,feet,slot==0);
            if(mob==null||!mob.isAlive()||mob.level()!=world||mob.generation()!=generation||mob.role()!=5
                    ||WaveFiveShelterTerrain.mobOverlaps(forbidden,mob.getBoundingBox())){
                if(mob!=null)mob.discard();
                provisional.values().forEach(Riftling::discard);
                if(++spawnFailures>=SPAWN_FAILURE_LIMIT){
                    fail("Не удалось собрать конечный отряд Волны V на безопасной опоре.");return false;
                }
                respawnAt=tick+Math.min(80,10L<<spawnFailures);
                LOG.info("WAVE5_PACK_RETRY generation={} cycle={} stage={} attempt={}",
                        generation,receipt.cycle(),receipt.stage(),spawnFailures);
                return false;
            }
            provisional.put(slot,mob);
        }
        slots.putAll(provisional);
        spawnFailures=0;respawnAt=0;nextFrame=0;
        LOG.info("WAVE5_PACK generation={} cycle={} stage={} materialized={} killedMask={} refill={}",
                generation,receipt.cycle(),receipt.stage(),provisional.keySet(),receipt.killedMask(),receipt.refills());
        return true;
    }

    private Vec3 spawnFeet(int slot,List<Refuge> forbidden,Map<Integer,Riftling> provisional){
        for(int attempt=0;attempt<5;attempt++){
            var mixed=seed(0x723L+slot*53L+attempt*773L+spawnFailures*99L+lostSlots.getOrDefault(slot,0)*617L
                    +receipt.refills()*113L+receipt.stage()*251L);
            double angle=2*Math.PI*(slot/(double)receipt.packSize()+(mixed>>>48)/65536.0*.28+attempt*.133);
            double radius=arena.radius()*(.52+((mixed>>>40)&255)/255.0*.23);
            var near=new Vec3(arena.x()+Math.cos(angle)*radius,arena.y(),arena.z()+Math.sin(angle)*radius);
            var feet=WaveFiveShelterTerrain.spawnPoint(world,arena,forbidden,near);
            if(feet==null)continue;
            boolean overlap=slots.values().stream().anyMatch(mob->mob.isAlive()&&mob.position().distanceToSqr(feet)<1.50*1.50)
                    ||provisional.values().stream().anyMatch(mob->mob.position().distanceToSqr(feet)<1.50*1.50);
            if(!overlap)return feet;
        }
        return null;
    }

    /** No external NoAI is changed. All motion writes below target actual owned slots only. */
    private boolean hold(boolean validate){
        if(receipt==null)return true;
        for(var mob:slots.values())if(mob.isAlive()&&mob.level()==world){
            cancel(mob);
            mob.getNavigation().stop();
            if(validate&&!evacuate(mob))return false;
            mob.setDeltaMovement(mob.getDeltaMovement().multiply(0,1,0));
        }
        return true;
    }

    private boolean evacuate(Riftling mob){
        if(!hasMarkedGeometry()||!WaveFiveShelterTerrain.mobOverlaps(receipt.refuges(),mob.getBoundingBox()))return true;
        Vec3 exit=WaveFiveShelterTerrain.mobExit(world,arena,receipt.refuges(),mob);
        if(exit==null){
            fail("Из убежища Волны V не найден безопасный выход для боевого существа. Туман остановлен.");return false;
        }
        // Only this owned monster is relocated; its UUID/HP and slot do not change.
        mob.snapTo(exit.x,exit.y,exit.z,mob.getYRot(),mob.getXRot());
        mob.setDeltaMovement(Vec3.ZERO);
        if(WaveFiveShelterTerrain.mobOverlaps(receipt.refuges(),mob.getBoundingBox())){
            fail("Не удалось вывести боевое существо из убежища Чёрного тумана.");return false;
        }
        LOG.info("WAVE5_EVICT generation={} cycle={} mob={}",generation,receipt.cycle(),mob.getUUID());
        return true;
    }

    private void moveAndFight(List<ServerPlayer> players){
        for(var mob:slots.values()){
            if(!mob.isAlive())continue;
            if(!evacuate(mob))return;
            if(mob.isNoAi())continue;
            ServerPlayer target=null;double best=Double.POSITIVE_INFINITY;
            for(var p:players)if(!sheltered(p)){
                double d=mob.distanceToSqr(p);
                if(d<best){best=d;target=p;}
            }
            if(target==null){cancel(mob);mob.getNavigation().stop();continue;}
            if(mob.variant()==EliteWaveCombat.FOG_SHADE){
                if(!host.waveFiveSpell(mob,target))host.waveFiveMove(mob,target.getX(),target.getY(),target.getZ(),.92);
            }else{
                host.waveFiveMove(mob,target.getX(),target.getY(),target.getZ(),.95);
                if(best<5&&(tick+mob.getId())%24==0&&mob.hasLineOfSight(target)&&!sheltered(target))
                    host.waveFiveHurt(target,mob,4);
            }
        }
    }

    boolean owns(Riftling mob){
        return started&&host.waveFiveRunning()&&mob!=null&&mob.level()==world&&mob.generation()==generation
                &&mob.role()==5&&mob.entityTags().contains("copimine.gen."+generation)&&slots.containsValue(mob);
    }

    boolean acceptedAttack(Riftling mob,ServerPlayer p){
        return owns(mob)&&mob.isAlive()&&eligible(p);
    }

    void killed(LivingEntity victim,DamageSource source){
        if(!(victim instanceof Riftling mob)||!owns(mob)||mob.isAlive()
                ||!(source.getEntity() instanceof ServerPlayer player)||!eligible(player))return;
        int slot=slots.entrySet().stream().filter(e->e.getValue()==mob).mapToInt(Map.Entry::getKey).findFirst().orElse(-1);
        if(slot<0||(receipt.killedMask()&bit(slot))!=0)return;
        int cycle=receipt.cycle();
        var next=new WaveFiveReceipt(cycle,receipt.stage(),receipt.total(),remaining,receipt.packSize(),
                receipt.killedMask()|bit(slot),receipt.refills(),receipt.refuges(),receipt.resumeLiveTicks());
        if(!commit(next,cycle))return;
        slots.remove(slot);
        cancel(mob);
        if(allKilled())refillAt=tick+REFILL_DELAY;
        LOG.info("WAVE5_GUARD_CREDIT generation={} cycle={} stage={} slot={} mask={} player={}",
                generation,cycle,receipt.stage(),slot,receipt.killedMask(),player.getUUID());
    }

    boolean live(){return started&&hazard&&receipt!=null&&receipt.stage()==LIVE;}

    boolean sheltered(ServerPlayer p){
        return p!=null&&started&&p.level()==world&&hasMarkedGeometry()
                &&WaveFiveShelterTerrain.inRefuge(receipt.refuges(),p.position());
    }

    List<Refuge> refuges(){return started&&hasMarkedGeometry()?receipt.refuges():List.of();}

    String objective(){
        if(!started||receipt==null)return "Сдерживайте врагов";
        if(receipt.stage()==WaveFiveReceipt.COMPLETE)return "Все циклы завершены";
        String phase=switch(receipt.stage()){
            case COMBAT->"Сдерживайте врагов";
            case WARN->"Дойдите до зелёного убежища";
            case LIVE->"Держитесь в убежище";
            case RECOVER->"Одолейте отряд после тумана: "+(receipt.packSize()-Integer.bitCount(receipt.killedMask()));
            default->"Чёрный туман";
        };
        return phase+(receipt.stage()==RECOVER?"":" • "+((remaining+19)/20)+" с")+" • "+(receipt.cycle()+1)+"/"+target;
    }

    private boolean checkpoint(){
        return commit(new WaveFiveReceipt(receipt.cycle(),receipt.stage(),receipt.total(),remaining,
                receipt.packSize(),receipt.killedMask(),receipt.refills(),receipt.refuges(),receipt.resumeLiveTicks()),durable.progress);
    }

    private boolean commit(WaveFiveReceipt next,int progress){
        if(!host.waveFiveRunning()||durable==null)return false;
        // Hold the exact object: host save failure is permitted to synchronously
        // close the encounter and discard its ephemeral state.
        var s=durable;
        var old=s.waveFive;
        int previousProgress=s.progress,previousTarget=s.target;
        s.waveFive=next;s.progress=progress;s.target=target;
        if(!host.waveFiveCheckpoint()){
            s.waveFive=old;s.progress=previousProgress;s.target=previousTarget;
            clear();
            return false;
        }
        receipt=next;remaining=next.remaining();activeSinceCheckpoint=0;nextFrame=0;
        return true;
    }

    private void refreshBanks(){
        banks=List.copyOf(WaveFiveShelterTerrain.banks(world,arena,receipt.refuges(),seed(0xbab5L)));
    }

    private long seed(long salt){
        long cycle=receipt==null?0:receipt.cycle();
        long z=(generation+0x9e3779b97f4a7c15L*(cycle+1))^salt;
        z=(z^(z>>>30))*0xbf58476d1ce4e5b9L;
        z=(z^(z>>>27))*0x94d049bb133111ebL;
        return z^(z>>>31);
    }

    private int fixed(double blocks){return (int)Math.round(blocks*16.0);}

    private WaveFiveFogFrame frame(byte phase,int flags){
        boolean inactive=phase<=SUSPEND;
        var zones=!inactive&&hasMarkedGeometry()?receipt.refuges():List.<Refuge>of();
        var fogBanks=zones.isEmpty()?List.<Bank>of():banks;
        int age=inactive?0:Math.clamp(receipt.total()-remaining,0,receipt.total());
        return new WaveFiveFogFrame(generation,sceneId,tick,phase,
                receipt==null?0:Math.min(target-1,receipt.cycle()),target,age,inactive?0:receipt.total(),
                fixed(arena.x()),fixed(arena.y()),fixed(arena.z()),arena.radius(),flags,seed(0x5ca1L),zones,fogBanks,arena.world());
    }

    private static boolean canSend(ServerPlayer p){
        return !p.hasDisconnected()&&ServerPlayNetworking.canSend(p,WaveFiveFogFrame.ID);
    }

    private void advertise(List<ServerPlayer> present){
        if(!started||receipt==null||receipt.stage()==WaveFiveReceipt.COMPLETE)return;
        var now=new LinkedHashMap<UUID,ServerPlayer>();
        boolean pulse=tick>=nextFrame;
        if(pulse)nextFrame=tick+FRAME_PULSE;
        var frames=new WaveFiveFogFrame[3];
        for(var p:present)if(canSend(p)){
            UUID id=p.getUUID();
            now.put(id,p);knownViewers.put(id,p);
            // Keep the physical cloud visible without falsely flagging a protected local player.
            int flags=sheltered(p)?IN_REFUGE:live()&&sawCurrentWarning(p)?EXPOSED:0;
            Integer old=viewFlags.put(id,flags);
            if(pulse||viewers.get(id)!=p||old==null||old!=flags){
                if(frames[flags]==null)frames[flags]=frame(receipt.stage(),flags);
                var shown=frames[flags];
                ServerPlayNetworking.send(p,shown);
                if(shown.stage()==WARN&&shown.stageAge()<=WARNING_RECEIPT_WINDOW&&!shown.refuges().isEmpty()
                        &&p.connection!=null&&p.connection.hasClientLoaded()&&!p.hasDisconnected()){
                    warningReceipts.put(id,new WarningDelivery(p.connection,shown.generation(),shown.sceneId()));
                    if(warningReceipts.size()>WARNING_RECEIPT_LIMIT)warningReceipts.pollFirstEntry();
                }
            }
        }
        WaveFiveFogFrame suspend=null;
        for(var entry:viewers.entrySet())if(!now.containsKey(entry.getKey())){
            viewFlags.remove(entry.getKey());
            if(!canSend(entry.getValue()))continue;
            if(suspend==null)suspend=frame(SUSPEND,0);
            ServerPlayNetworking.send(entry.getValue(),suspend);
        }
        viewers.clear();viewers.putAll(now);
    }

    void leave(ServerPlayer player){
        exposure.remove(player,tick);
        var seen=warningReceipts.get(player.getUUID());
        if(seen!=null&&seen.connection()==player.connection)warningReceipts.remove(player.getUUID());
        viewFlags.remove(player.getUUID());
        if(viewers.remove(player.getUUID())!=null&&started&&canSend(player))
            ServerPlayNetworking.send(player,frame(SUSPEND,0));
    }

    private void cancel(Riftling mob){host.waveFiveCancelSpell(mob);}

    private void retireSlots(){
        for(var mob:slots.values()){cancel(mob);mob.discard();}
        slots.clear();lostSlots.clear();
        spawnFailures=0;respawnAt=0;refillAt=tick+REFILL_DELAY;
    }

    private void advance(){
        if(advancing||!started)return;
        advancing=true;
        var w=world;
        clear();
        host.waveFiveAdvance(w);
    }

    private void fail(String reason){
        LOG.warn("WAVE5_RECOVERY generation={} cycle={} stage={} reason={}",generation,
                receipt==null?-1:receipt.cycle(),receipt==null?-1:receipt.stage(),reason);
        clear();host.waveFiveRecover(reason);
    }

    void shutdown(){
        if(started&&receipt!=null&&host.waveFiveRunning()&&receipt.stage()!=WaveFiveReceipt.COMPLETE)checkpoint();
        clear();
    }

    void clear(){
        exposure.clear(tick);
        warningReceipts.clear();
        if(started&&arena!=null&&!knownViewers.isEmpty()){
            var end=frame(CLEAR,0);
            for(var p:knownViewers.values())if(canSend(p))ServerPlayNetworking.send(p,end);
        }
        viewers.clear();knownViewers.clear();viewFlags.clear();
        retireSlots();
        world=null;arena=null;durable=null;receipt=null;banks=List.of();
        started=hazard=restoreWarning=advancing=false;
        emptySince=-1;activeSinceCheckpoint=remaining=frozen=target=0;
        generation=sceneId=nextFrame=0;
    }
}
