package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import me.copimine.endevent.domain.*;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.SiegePlan;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.RiftSounds;
import me.copimine.fabric.SiegeEncounter;
import me.copimine.fabric.SiegeVisualFrame;
import me.copimine.fabric.RiftMobs.*;
import me.copimine.fabric.world.WorldModule;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Authoritative End Rift runtime. All progress, damage, award and arena state
 * live here; the client only presents the snapshots it is sent.
 */
public final class RiftService {
    private static final RiftService INSTANCE=new RiftService();
    public static RiftService get(){return INSTANCE;}

    private final Path dir=FabricLoader.getInstance().getConfigDir().resolve("copimine");
    private final Path arenaFile=dir.resolve("arena.properties");
    private final Path runFile=dir.resolve("event.properties");
    private final Path journalFile=dir.resolve("arena.journal");
    private final Path rewardsFile=dir.resolve("rewards.log");

    private MinecraftServer server;
    private ArenaConfig arena;
    private RunState state;
    private EventPhase phase=EventPhase.UNCONFIGURED;
    private long generation;
    private long tick;
    private long phaseTicks;
    private ArenaLease lease, diagnostic;
    private boolean resumeRequested;
    private ArenaConfig diagnosticArena;
    private void releaseArena(){
        resumeRequested=false;
        if(lease!=null)lease.close();
        lease=null;
    }
    public void shutdown(){
        if(diagnostic!=null)diagnostic.close();
        diagnostic=null;
        try{
            if(phase==EventPhase.BOSS_ACTIVE && state!=null)save();
            cleanup(true);
        }finally{releaseArena();}
    }
    private long nextBroadcast;
    private RewardLedger ledger;
    private PendingRewards pendingRewards;
    private BlockJournal journal;

    private UUID coreId,ramId,bossId;
    private RiftArch arch;
    public boolean eventBlock(ServerLevel w,BlockPos p){return journal!=null && journal.owns(w,p);}
    private final List<UUID> portals=new ArrayList<>();
    private final List<UUID> obelisks=new ArrayList<>();
    private final List<UUID> trials=new ArrayList<>();
    private final Map<UUID,Long> trialArrows=new HashMap<>();
    private final List<UUID> guards=new ArrayList<>();
    private SiegeEncounter siege;
    private final List<Ring> rings=new ArrayList<>();
    private final Set<String> contacted=new HashSet<>();
    private int waveTwoSub,waveFiveCycle,waveFiveTicks;
    private int waveFiveTarget=5;
    private int waveFourTarget=3;
    private int waveTwoIntro;
    private UUID waveTwoMarked;
    private int waveTwoMarkTicks;
    private int waveTwoCursor;
    private boolean waveFiveFog;
    private int waveFiveStage;
    private static final int W5_COMBAT_BASE_SECONDS=40;
    private static final int W5_WARNING_SECONDS=8;
    private static final int W5_FOG_SECONDS=3;
    private static final int W5_SAFE_SECONDS=7;
    private static final int W5_TARGET_CYCLES=5;
    private double safeX,safeY,safeZ,safeHalf;
    private final Map<UUID,Long> obeliskTell=new HashMap<>();
    private final Set<String> issuedCharges=new HashSet<>();
    private final Set<UUID> waveTwoDefeated=new HashSet<>();
    private long nextWaveTwoGroup;
    private UUID portalElite;
    private int waveSevenTrial;
    private long waitForEchoSince=-1;
    private int runeHold;
    private final RiftMobs.Seal[] seals=new RiftMobs.Seal[3];
    private void retireSeals(){
        for(var seal:seals)if(seal!=null)seal.discard();
        Arrays.fill(seals,null);runeHold=0;
    }
    private final GuardianDirector director=new GuardianDirector();
    private final LastSealController lastSeal=new LastSealController(this);
    public boolean bossVulnerable(Guardian boss){
        return phase==EventPhase.BOSS_ACTIVE && director.transition(tick)==0 && boss==bossEntity();
    }
    public boolean bossShielded(Guardian boss){
        if(phase!=EventPhase.BOSS_ACTIVE||boss==null||boss.phase()!=3)return false;
        var world=level();
        if(world==null)return false;
        for(var id:guards){
            var e=world.getEntity(id);
            if(e instanceof Tentacle root && root.isAlive() && root.role()==24)return true;
        }
        return false;
    }
    public void shieldHit(Guardian boss,ServerPlayer p){
        fx(Protocol.Fx.SLASH,boss.getX(),boss.getY()+2.4,boss.getZ(),1,0,0,0xBF7DFF,10,"guardian_shield");
        sound(boss.getX(),boss.getY(),boss.getZ(),SoundEvents.SHIELD_BLOCK.value(),1.2f,1.25f);
    }
    private long lastHitFrame=Long.MIN_VALUE;
    public void guardianHit(Guardian boss,ServerPlayer attacker){
        director.hit(attacker.getUUID(),tick);
        if(state==null || state.defeated || boss.getHealth()<=0)return;
        state.bossHealth=boss.getHealth();
        if(tick==lastHitFrame)return;
        lastHitFrame=tick;
        broadcastState(false);
    }
    private float trialCapacity;
    private final Map<UUID,Long> absentSince=new HashMap<>();
    private SealVault vault;
    private boolean raiseVault(ServerLevel world,int form,int remaining){
        if(vault==null){
            vault=new SealVault();
            journal=new BlockJournal(journalFile);
            try{vault.install(world,arena,journal,crownHeight);}
            catch(IOException failure){recovery("Не удалось установить свод. Журнал сохранён.");return false;}
        }
        int count=state.bossDestruction10?16:state.bossDestruction20?12:form<3?0:Math.clamp((240-remaining)/26,0,8);
        return fracture(world,count,false);
    }
    private boolean fracture(ServerLevel world,int count,boolean cues){
        try{
            if(vault!=null)vault.breakTo(world,journal,count,cues?this:null);
            return true;
        }catch(IllegalStateException failure){recovery("Ошибка разборки свода");return false;}
    }
    private long crownStart;
    private double crownHeight;
    private void startCrown(ServerLevel world){
        crownStart=tick;
        crownHeight=30;
        var origin=BlockPos.containing(arena.x(),arena.y(),arena.z());
        for(int i=6;i<=34;i++)if(!world.getBlockState(origin.above(i)).isAir()){
            crownHeight=Math.max(6,i-1);break;
        }
    }
    private int bossPlayers=1;
    private net.minecraft.sounds.SoundEvent currentMusic;

    private record Ring(double x,double y,double z,long start,int ticks,double radius,double damage,
                        Set<UUID> hit){}

    private RiftService(){}

    public Path dir(){return dir;}
    public EventPhase phase(){return phase;}
    public int wave(){return state==null?0:state.wave;}
    public ArenaConfig arena(){return arena;}
    public RunState state(){return state;}
    public boolean active(){return state!=null && state.active();}
    public long bossGeneration(){return generation;}
    public long bossTick(){return tick;}
    public ArenaConfig bossArena(){return arena;}
    public ServerLevel bossWorld(){return level();}
    public RiftMobs.Guardian bossMob(){return bossEntity();}
    public ServerPlayer bossPlayer(UUID id){return player(id);}
    public boolean bossParticipant(ServerPlayer p){return participant(p);}
    public double bossGround(double x,double z){
        var world=level();
        return world==null?arena.y():ground(world,x,z,arena.y());
    }
    double bossHazardFloor(double x,double z,double near){
        var world=level();var mob=bossEntity();
        if(world==null || mob==null || !world.hasChunkAt(BlockPos.containing(x,near,z)))return Double.NaN;
        var hit=world.clip(new net.minecraft.world.level.ClipContext(new Vec3(x,near+1.15,z),new Vec3(x,near-2.65,z),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,mob));
        if(hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS || hit.getDirection()!=net.minecraft.core.Direction.UP)
            return Double.NaN;
        double y=hit.getLocation().y;
        var mouth=new AABB(x-.25,y+.025,z-.25,x+.25,y+1.3,z+.25);
        if(!world.getWorldBorder().isWithinBounds(mouth) || world.containsAnyLiquid(mouth)
                || world.getBlockCollisions(null,mouth).iterator().hasNext())return Double.NaN;
        return y;
    }
    public List<ServerPlayer> bossPlayers(){
        var result=new ArrayList<ServerPlayer>();
        for(var id:rosterPlayers()){
            var p=player(id);
            if(p!=null && p.isAlive() && !p.isSpectator() && participant(p))result.add(p);
        }
        return result;
    }
    public boolean bossDamage(ServerPlayer p,Entity source,double amount){return damage(p,source,amount);}
    boolean bossClear(Entity probe,Vec3 from,Vec3 to){
        return probe.level().clip(new net.minecraft.world.level.ClipContext(from,to,
            net.minecraft.world.level.ClipContext.Block.COLLIDER,
            net.minecraft.world.level.ClipContext.Fluid.NONE,probe)).getType()==net.minecraft.world.phys.HitResult.Type.MISS;
    }
    public void bossEffect(byte kind,double x,double y,double z,double a,double b,double c,
                           int color,int ticks,String label){
        fx(kind,x,y,z,a,b,c,color,ticks,label);
    }
    public void bossSound(double x,double y,double z,net.minecraft.sounds.SoundEvent event,
                          float volume,float pitch){
        sound(x,y,z,event,volume,pitch);
    }
    private final Set<UUID> deaths=new HashSet<>();
    boolean admittedInArena(ServerPlayer p){
        return me.copimine.fabric.auth.AuthModule.isAuthenticated(p) && active()
            && phase!=EventPhase.RECOVERY_REQUIRED && p.level()==level() && !p.isSpectator()
            && state.roster.contains(p.getUUID()) && arena.distanceSqr(p.getX(),p.getZ())<=arena.radius()*arena.radius();
    }
    public boolean participant(ServerPlayer p){
        return admittedInArena(p) && (!state.official || !state.partyDown.containsKey(p.getUUID()));
    }
    private boolean officialCombat(){
        if(state==null || !state.official || state.defeated || state.generation!=generation)return false;
        return switch(phase){
            case WAVE_1,WAVE_2,WAVE_3,WAVE_4,WAVE_5,WAVE_6,WAVE_7,BOSS_ACTIVE->true;
            default->false;
        };
    }
    private boolean reconcilePartyReturns(ServerPlayer justFell){
        if(state.partyDown.isEmpty() || state.partyWiped())return false;
        // A just-fallen living teammate still counts when a valid return
        // happened in the same server tick before their death callback.
        boolean survivor=justFell!=null && !state.partyDown.containsKey(justFell.getUUID());
        if(!survivor)for(var id:state.roster){
            if(state.partyDown.containsKey(id))continue;
            var p=player(id);
            if(p!=null && p.isAlive() && admittedInArena(p)){survivor=true;break;}
        }
        if(!survivor)return false;
        long now=System.currentTimeMillis();
        return state.partyDown.entrySet().removeIf(receipt->{
            var p=player(receipt.getKey());
            // A respawn/reconnect outside the arena is not a return and
            // never grants a new deadline. No heal, forced teleport or stat reset.
            return now<receipt.getValue() && p!=null && p.isAlive() && admittedInArena(p);
        });
    }
    public void recordParticipantDeath(ServerPlayer p){
        if(!officialCombat() || p.isAlive() || player(p.getUUID())!=p || !admittedInArena(p)
                || state.partyDown.containsKey(p.getUUID()))return;
        reconcilePartyReturns(p);
        state.partyDown.put(p.getUUID(),System.currentTimeMillis()+120_000L);
        // Keep the live phase until the normal tick/cleanup, not inside vanilla
        // death processing. Save first so restart cannot resurrect a lost attempt.
        save();
    }
    private void finishPartyWipe(){
        if(!cleanup(true)){
            recovery("Отряд погиб. Для завершения поражения нужно восстановить арену.");
            return;
        }
        try{Files.deleteIfExists(runFile);}
        catch(IOException failure){
            failure.printStackTrace();
            recovery("Отряд погиб. Не удалось завершить сохранение попытки.");
            return;
        }
        phase=EventPhase.UNCONFIGURED;state=null;phaseTicks=0;waveInit=false;
        stopMusic();broadcastReset();
        announce("Отряд погиб. Попытка завершена поражением.");
    }
    public void recordDeath(LivingEntity e,net.minecraft.world.damagesource.DamageSource source) {
        if(!active() || e.level()!=level() || !e.entityTags().contains("copimine.gen."+generation))return;
        UUID id=e.getUUID();
        if(e instanceof Tentacle root && phase==EventPhase.BOSS_ACTIVE && root.role()==24 && guards.remove(id)){
            nextRoot=Math.max(tick+ROOT_GRACE_TICKS,nextRoot);
            var boss=bossEntity();
            if(boss!=null && !bossShielded(boss)){
                rootGraceUntil=Math.max(rootGraceUntil,tick+ROOT_GRACE_TICKS);
                pendingRoot=null;lashReady=tick;
                lastSeal.opening();
                fx(Protocol.Fx.ARC,boss.getX(),boss.getY()+.1,boss.getZ(),
                        4,0,Math.PI,0xF5CA79,46,"guardian_root_opening");
                sound(boss.getX(),boss.getY(),boss.getZ(),SoundEvents.AMETHYST_BLOCK_CHIME,1.35f,1.4f);
            }else sound(root.getX(),root.getY(),root.getZ(),SoundEvents.AMETHYST_BLOCK_CHIME,1,.6f);
            checkpointSeal();
        }
        if(phase==EventPhase.BOSS_ACTIVE && id.equals(bossId)){
            // Only collapse() during an accepted participant hit can commit victory.
            recovery("Страж исчез вне подтверждённого боя. Победа не засчитана; доступно восстановление.");
        }else if(phase==EventPhase.WAVE_6 && id.equals(ramId) && state.ramPlate==0){
            if(source.getEntity() instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() && participant(p)){
                if(deaths.add(id)){state.ramDefeated=true;save();}
            }else recovery("Таран погиб вне подтверждённого боя; осада не засчитана.");
        }else if(phase==EventPhase.WAVE_7 && trials.contains(id)){
            if(source.getEntity() instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() && participant(p))deaths.add(id);
            else recovery("Участник испытания выбыл не от удара игрока. Победа не засчитана.");
        }
    }
    private void recovery(String reason){
        if(phase==EventPhase.BOSS_ACTIVE)haltGuardianHazards();
        if(phase==EventPhase.WAVE_6)haltWaveSix();
        retireSeals();
        releaseArena();
        phase=EventPhase.RECOVERY_REQUIRED;
        phaseTicks=0;
        stopMusic();
        save();
        broadcastState(true);
        announce("Разлом приостановлен • "+reason);
    }

    public void attach(MinecraftServer server){
        this.server=server;
        lease=diagnostic=null;resumeRequested=false;
        this.journal=null;vault=null;
        this.state=null;arena=null;phase=EventPhase.UNCONFIGURED;deaths.clear();waitForEchoSince=-1;
        coreId=null;ramId=null;bossId=null;
        portals.clear();obelisks.clear();trials.clear();trialArrows.clear();guards.clear();siege=null;rings.clear();
        currentMusic=null;
        try {
            ledger=new RewardLedger(rewardsFile);
            pendingRewards=new PendingRewards(dir.resolve("pending-rewards.tsv"));
            Files.createDirectories(dir);
            if(Files.exists(arenaFile)) arena=ArenaConfig.load(arenaFile);
            state=RunState.load(runFile);
            if(state!=null) {
                phase=parsePhase(state.phase);
                generation=state.generation;
                if(phase!=EventPhase.UNCONFIGURED && phase!=EventPhase.UNLOCKED){
                    phase=EventPhase.RECOVERY_REQUIRED;
                    state.phase=phase.name();
                    save();
                }
            }
        } catch(Exception e){
            throw new IllegalStateException("Rift state could not be loaded",e);
        }
    }

    private static EventPhase parsePhase(String name){
        try{return EventPhase.valueOf(name);}catch(RuntimeException e){return EventPhase.RECOVERY_REQUIRED;}
    }
    private ServerLevel level(){
        if(server==null||arena==null) return null;
        for(var w:server.getAllLevels())
            if(w.dimension().identifier().toString().equals(arena.world())) return w;
        return null;
    }
    void checkpointSeal(){
        if(phase==EventPhase.BOSS_ACTIVE && state!=null && state.bossPhase==3 && !save())haltGuardianHazards();
    }
    private boolean save(){
        if(state==null) return false;
        state.phase=phase.name();
        if(phase==EventPhase.BOSS_ACTIVE && state.bossPhase==3 && bossEntity()!=null){
            state.bossHealth=bossEntity().getHealth();
            state.cooldowns.put("transition",(long)director.transition(tick));
            state.cooldowns.put("rootGrace",Math.max(0,rootGraceUntil-tick));
            state.cooldowns.put("nextRoot",Math.max(0,nextRoot-tick));
            state.lastSealState=lastSeal.snapshot();
            state.liveRoots.clear();
            var world=level();
            for(var id:guards)if(world.getEntity(id) instanceof Tentacle t && t.isAlive() && t.role()==24)
                state.liveRoots.add(new RunState.LiveRoot(t.getX(),t.getY(),t.getZ(),t.getHealth(),t.variant(),
                     LastSealClock.ticks(Math.max(t.nextStrike,t.pending?tick+48:0)-tick)));
        }
        try{state.save(runFile);return true;}catch(IOException e){
            phase=EventPhase.RECOVERY_REQUIRED;
            state.phase=phase.name();
            releaseArena();
            stopMusic();
            e.printStackTrace();
            return false;
        }
    }

    // ---------------------------------------------------------------- commands

    public int setArena(ServerPlayer player,int radius){
        if(active() || Files.exists(journalFile)) return fail(player,"Арена заморожена активной попыткой");
        var pos=player.position();
        var look=player.getLookAngle();
        var core=pos.add(look.x==0&&look.z==0?new Vec3(0,0,8):new Vec3(look.x,0,look.z).normalize().scale(8));
        try {
            arena=new ArenaConfig(player.level().dimension().identifier().toString(),
                    pos.x,pos.y,pos.z,radius,core.x,pos.y,core.z);
            arena.save(arenaFile);
            player.sendSystemMessage(Component.literal("Арена: "+arena.world()+" • R="+radius
                    +" • ядро "+arena.core().toShortString()));
            return 1;
        } catch(IOException e){
            return fail(player,"Не удалось сохранить арену");
        }
    }
    public int setArenaAt(MinecraftServer server,double x,double y,double z,int radius){
        var world=server.overworld();
        if(active() || Files.exists(journalFile))return 0;
        try{
            arena=new ArenaConfig(world.dimension().identifier().toString(),x,y,z,radius,x+8,y,z);
            arena.save(arenaFile);
            return 1;
        }catch(IOException e){return 0;}
    }
    public int startEmpty(MinecraftServer server){
        if(active() || Files.exists(journalFile)) return 0;
        if(arena==null||level()==null) return 0;
        generation=System.currentTimeMillis();
        state=RunState.fresh(generation,List.of());
        state.official=false;
        state.wave=1;state.progress=0;state.target=targetFor(1);
        phase=EventPhase.WAVE_1;phaseTicks=0;tick=0;waveInit=false;contacted.clear();
        journal=new BlockJournal(journalFile);
        playMusic(RiftSounds.WAVE_1);save();broadcastState(true);
        me.copimine.fabric.PublicFeed.publishEvent("event.started",Map.of(
                "generation",generation,"wave",1));
        return 1;
    }
    public int start(ServerPlayer player){
        if(active() || Files.exists(journalFile)) return fail(player,"Попытка уже идёт: "+phase+" "+wave()+"/7");
        if(arena==null) return fail(player,"Сначала /cmrift arena set <радиус>");
        var world=level();
        if(world==null) return fail(player,"Мир арены не загружен");
        var roster=new ArrayList<UUID>();
        for(var p:world.getPlayers(p->p.isAlive()&&!p.isSpectator() && me.copimine.fabric.auth.AuthModule.isAuthenticated(p)
                && arena.distanceSqr(p.getX(),p.getZ())<=arena.radius()*arena.radius()))
            roster.add(p.getUUID());
        if(roster.isEmpty())return fail(player,"Внутри арены нет участников");
        generation=System.currentTimeMillis();
        if(generation<=0) generation=1;
        state=RunState.fresh(generation,roster);
        state.wave=1;state.progress=0;state.target=EndRiftObjective.REQUIRED_CARRIER_DELIVERIES;
        phase=EventPhase.WAVE_1;phaseTicks=0;tick=0;waveInit=false;contacted.clear();
        playMusic(RiftSounds.WAVE_1);
        journal=new BlockJournal(journalFile);
        save();
        broadcastState(true);
        player.sendSystemMessage(Component.literal("Разлом открыт. Волна 1: несите заряды к ядру."));
        return 1;
    }
    public int stop(ServerPlayer player){
        if(!cleanup(true))return fail(player,"Не удалось очистить арену. Журнал сохранён.");
        try{Files.deleteIfExists(runFile);}catch(IOException failure){
            failure.printStackTrace();
            if(state!=null)recovery("Не удалось удалить сохранение попытки.");
            return fail(player,"Остановка не записана. Проверьте права на файл состояния.");
        }
        phase=EventPhase.UNCONFIGURED;
        state=null;
        stopMusic();
        broadcastReset();
        player.sendSystemMessage(Component.literal("Ивент остановлен, арена очищена."));
        return 1;
    }
    public int resume(ServerPlayer player){
        if(level()==null || state==null||state.phase.equals("UNCONFIGURED")) return fail(player,"Нет сохранённой попытки");
        if(phase!=EventPhase.RECOVERY_REQUIRED) return fail(player,"Попытка уже активна");
        if(resumeEmpty(server)==0)return 0;
        player.sendSystemMessage(Component.literal("Восстановление поставлено в очередь. Загружаем арену."));
        return 1;
    }
    public int resumeEmpty(MinecraftServer server){
        var world=level();
        if(this.server!=server || world==null || state==null || phase!=EventPhase.RECOVERY_REQUIRED || resumeRequested)return 0;
        if(lease==null)lease=new ArenaLease(world,arena);
        resumeRequested=true;
        return 1;
    }
    private void resumeWhenArenaReady(){
        if(!lease.poll()){
            if(lease.expired())recovery("Не удалось загрузить арену для восстановления.");
            return;
        }
        resumeRequested=false;
        if(state.partyWiped()){finishPartyWipe();return;}
        if(!cleanup(true,true)){releaseArena();return;}
        phase=phaseForWave(Math.max(1,state.wave));phaseTicks=0;waveInit=false;
        journal=new BlockJournal(journalFile);
        if(state.wave==7 && state.progress>=4 && state.handoffAtMillis>0){
            resumeHandoff();
        }else if(state.shouldResumeVictory()){
            phase=EventPhase.BOSS_FINISH;phaseTicks=1;
        }else if(state.wave>=8){
            phase=EventPhase.BOSS_CINEMATIC;phaseTicks=1;
            spawnBossPreviewPhase=Math.clamp(state.bossPhase+1,1,4);
            resumeHealth=state.bossHealth;
        }
        if(!save()){releaseArena();return;}
        System.out.println("RIFT_RESUME generation="+state.generation+" phase="+phase);
        broadcastState(true);
    }
    public int wave(ServerPlayer player,int number){
        if(arena==null) return fail(player,"Сначала задайте арену");
        if(!active() && start(player)==0)return 0;
        if(number<1||number>7) return fail(player,"Волна 1..7");
        if(!cleanup(true))return 0;
        state.official=false;state.handoffAtMillis=0;waitForEchoSince=-1;state.ramPlate=7;state.ramDefeated=false;state.deliveries=0;state.deliveredCharges.clear();state.cycles=0;
        state.wave=number;state.progress=0;state.target=targetFor(number);
        Arrays.fill(state.obeliskHealth,-1);
        phase=phaseForWave(number);phaseTicks=0;waveInit=false;contacted.clear();
        playMusic(waveMusic(number));
        journal=new BlockJournal(journalFile);
        save();broadcastState(true);
        player.sendSystemMessage(Component.literal("Волна "+number+": "+EndRiftObjective.title(number)));
        return 1;
    }
    public int boss(ServerPlayer player,int phaseNo){
        if(arena==null) return fail(player,"Сначала задайте арену");
        if(!active()){
            var r=start(player);
            if(r==0)return 0;
        }
        if(!cleanup(true))return 0;
        state.official=false;
        beginBoss(Math.max(1,Math.min(4,phaseNo)));
        phaseTicks=20;
        return 1;
    }
    public int status(ServerPlayer player){
        player.sendSystemMessage(Component.literal(statusLine()));
        return 1;
    }
    public int music(ServerPlayer player,String key){
        var track=switch(key.toLowerCase(java.util.Locale.ROOT)){
            case "wave_1"->RiftSounds.WAVE_1;case "wave_2"->RiftSounds.WAVE_2;case "wave_3"->RiftSounds.WAVE_3;
            case "wave_4"->RiftSounds.WAVE_4;case "wave_5"->RiftSounds.WAVE_5;case "wave_6"->RiftSounds.WAVE_6;
            case "wave_7"->RiftSounds.WAVE_7;case "awakening"->RiftSounds.BOSS_AWAKENING;
            case "rift"->RiftSounds.BOSS_RIFT;case "overload"->RiftSounds.BOSS_OVERLOAD;
            case "last_seal"->RiftSounds.BOSS_LAST_SEAL;case "victory"->RiftSounds.VICTORY;
            case "finish"->RiftSounds.BOSS_FINISH;case "cinematic"->RiftSounds.BOSS_CINEMATIC;
            default->null;};
        if(track==null){player.sendSystemMessage(Component.literal("Треки: wave_1..wave_7, awakening, rift, overload, last_seal, victory, finish, cinematic"));return 0;}
        playMusic(track);return 1;
    }
    public int cinematic(ServerPlayer player,String key){
        fx(Protocol.Fx.CINEMATIC,player.getX(),player.getY(),player.getZ(),4,0,0,0xFFFFFF,240,key);
        if(key.contains("collapse"))fx(Protocol.Fx.SHAKE,player.getX(),player.getY(),player.getZ(),1,0,0,0xFFFFFF,120,key);
        return 1;
    }
    public String statusLine(){
        var text=new StringBuilder();
        if(arena==null) text.append("Арена не задана");
        else text.append("Арена ").append(arena.world()).append(" R=").append(arena.radius())
                .append(" центр ").append(BlockPos.containing(arena.x(),arena.y(),arena.z()).toShortString());
        if(state==null) text.append(" • попытка не запущена");
        else text.append(" • попытка ").append(state.generation).append(" • ").append(phase)
                .append(" • волна ").append(state.wave).append(" • ").append(state.progress)
                .append("/").append(state.target).append(" • игроков ").append(state.roster.size());
        if(resumeRequested)text.append(" • арена загружается для восстановления");
        return text.toString();
    }
    public String performanceLine(){
        var world=level();
        int entities=world==null?0:eventEntities(world).size();
        Runtime runtime=Runtime.getRuntime();
        long used=(runtime.totalMemory()-runtime.freeMemory())/1024/1024;
        return "Фаза "+phase+" • сущностей ивента "+entities+" • осада "+(siege!=null)
                +" • колец "+rings.size()+" • память "+used+" МБ";
    }

    /**
     * Headless smoke run used on the isolated stand. It exercises the real
     * spawn, tick, cleanup and persistence paths for all seven waves and the
     * boss without a player or a client. It never awards and always cleans up.
     */
    public int selftest(MinecraftServer server){
        if(this.server!=server || state!=null || server.getPlayerCount()!=0 ||
                Files.exists(runFile) || Files.exists(journalFile))return 0;
        if(diagnostic!=null || lease!=null)return 0;
        var world=server.overworld();
        var spawn=world.getRespawnData().pos();
        diagnosticArena=new ArenaConfig(world.dimension().identifier().toString(),
                spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5,40,
                spawn.getX()+8.5,spawn.getY(),spawn.getZ()+.5);
        diagnostic=new ArenaLease(world,diagnosticArena);
        return 1;
    }

    private boolean testing;
    private void pollDiagnostic(){
        if(state==null && server.getPlayerCount()==0 && !diagnostic.expired()
                && !Files.exists(runFile) && !Files.exists(journalFile)){
            if(!diagnostic.poll())return;
            lease=diagnostic;
            diagnostic=null;
            testing=true;
            try{
                runDiagnostic();
                System.out.println("SELFTEST OK: 7 waves, 4 Guardian forms, cleanup");
            }catch(RuntimeException failure){
                System.err.println("SELFTEST FAILED: "+failure);
                failure.printStackTrace();
            }finally{testing=false;releaseArena();}
        }else{
            diagnostic.close();diagnostic=null;
            System.err.println("SELFTEST cancelled: timeout, player or run present");
        }
    }

    private int runDiagnostic(){
        var savedArena=arena;
        var world=server.overworld();
        try{
            arena=diagnosticArena;
            generation=Math.max(1,server.getTickCount());
            for(int wave=1;wave<=7;wave++){
                state=RunState.fresh(generation,List.of());
                state.official=false;
                state.wave=wave;state.progress=0;state.target=targetFor(wave);
                phase=phaseForWave(wave);phaseTicks=0;waveInit=false;contacted.clear();
                state.phase=phase.name();
                for(int i=0;i<30;i++)tick(server);
                if(phase!=phaseForWave(wave) || !waveInit || eventEntities(world).isEmpty())
                    throw new IllegalStateException("Smoke failed wave "+wave+" phase "+phase);
                if(wave==3){
                    if(arch==null || !Files.exists(journalFile))throw new IllegalStateException("Missing physical arch");
                    var origin=arch.base;
                    if(!world.getBlockState(origin).is(me.copimine.fabric.platform.PlatformBlocks.RIFT_EW))
                        throw new IllegalStateException("Missing portal field");
                    for(int i=0;i<50;i++)arch.close(world,journal);
                    if(!world.getBlockState(origin).isAir())throw new IllegalStateException("Portal still occupied");
                }
                if(wave==6 && (ramEntity(world)==null || eventEntities(world).stream().noneMatch(e->e instanceof Tower)))
                    throw new IllegalStateException("Siege started without tower or ram");
                System.out.println("RIFT_SMOKE wave="+wave+" entities="+eventEntities(world).size());
                if(wave<7){
                    completeWave(world);
                    tick(server);
                    if(eventEntities(world).stream().filter(e->e instanceof RiftMobs.Seal).count()!=3)
                        throw new IllegalStateException("Three intermission seals expected");
                    afterIntermission(world);
                    if(eventEntities(world).stream().anyMatch(e->e instanceof RiftMobs.Seal))
                        throw new IllegalStateException("Combat seal leaked");
                    System.out.println("RIFT_SMOKE seals="+wave+" visible=3 combat=0");
                }
                if(!cleanup(true) || !eventEntities(world).isEmpty())throw new IllegalStateException("Wave cleanup failed");
            }
            for(int form=1;form<=4;form++){
                state=RunState.fresh(generation,List.of());
                state.official=false;
                journal=new BlockJournal(journalFile);
                beginBoss(form);
                spawnBoss(world);
                for(int i=0;i<20;i++)tick(server);
                var boss=bossEntity();
                if(form==4 && eventEntities(world).stream().anyMatch(e->e instanceof Tentacle))
                    throw new IllegalStateException("Temporary Kagune leaked with no players");
                if(phase!=EventPhase.BOSS_ACTIVE || boss==null || boss.phase()!=form-1)
                    throw new IllegalStateException("Smoke failed Guardian "+form);
                if(form==4){
                    plantRoot(world,0,10);
                    var root=eventEntities(world).stream().filter(e->e instanceof Tentacle)
                            .map(e->(Tentacle)e).findFirst().orElseThrow();
                    if(!activeArm(root)||!root.isNoAi()||root.getHealth()!=64||!root.isPickable())
                        throw new IllegalStateException("Root is not a live attackable mob");
                    root.prime(6,0);
                    if(!root.pending||root.dx()!=6)throw new IllegalStateException("Root strike not synchronized");
                    int before=vault.blocks();
                    boss.setHealth(boss.getMaxHealth()*.19f);applyBossDestruction(world,boss);
                    if(before<=vault.blocks()||vault.blocks()==0)throw new IllegalStateException("20% fracture");
                    boss.setHealth(boss.getMaxHealth()*.09f);applyBossDestruction(world,boss);
                    if(vault.blocks()!=0)throw new IllegalStateException("10% fracture");
                    if(!testing||state.official||!state.roster.isEmpty())
                        throw new IllegalStateException("Defeat clip smoke must be a training scene on an empty world");
                    // Diagnostic exercises presentation only. The dedicated
                    // continuous fixture exercises the live damage entry point.
                    bossDefeated(world);
                    if(phase!=EventPhase.BOSS_FINISH || boss.cast()!=Protocol.DEATH_CAST || !boss.isAlive())
                        throw new IllegalStateException("Defeat clip lost before finish");
                    System.out.println("RIFT_SMOKE root=live charge=armed previewCollapse=retained");
                }
                System.out.println("RIFT_SMOKE guardian="+form+" entities="+eventEntities(world).size());
                if(!cleanup(true) || !eventEntities(world).isEmpty())throw new IllegalStateException("Boss cleanup failed");
            }
            return 1;
        }finally{
            stopMusic();
            if(cleanup(true)){
                state=null;phase=EventPhase.UNCONFIGURED;arena=savedArena;
                try{Files.deleteIfExists(runFile);}catch(IOException e){throw new IllegalStateException(e);}
            }
        }
    }

    private int fail(ServerPlayer p,String message){p.sendSystemMessage(Component.literal(message));return 0;}

    /** Visual catalogue for the owner: one of each native actor, no gameplay. */
    public List<UUID> spawnPreview(ServerPlayer player){
        var world=player.level();
        var ids=new ArrayList<UUID>();
        var types=List.of(RiftMobs.CARRIER,RiftMobs.RIFT_ENDER,RiftMobs.RIFT_SPIDER,RiftMobs.RIFT_SKELETON,
                RiftMobs.WARDEN,RiftMobs.MARKSMAN,RiftMobs.ARCHMAGE,RiftMobs.HARBINGER,RiftMobs.SHADE);
        int i=0;
        for(var type:types){
            double a=Math.PI*2*i++/types.size();
            double x=player.getX()+Math.cos(a)*4,z=player.getZ()+Math.sin(a)*4;
            var e=type.create(world,EntitySpawnReason.COMMAND);
            if(e==null)continue;
            e.snapTo(x,ground(world,x,z,player.getY()),z,0,0);
            if(e instanceof net.minecraft.world.entity.Mob m){m.setNoAi(true);m.setPermanentlyInvulnerable(true);}
            else if(e instanceof LivingEntity l)l.setPermanentlyInvulnerable(true);
            e.addTag("copimine.preview");
            if(world.addFreshEntity(e))ids.add(e.getUUID());
        }
        return ids;
    }

    private static EventPhase phaseForWave(int wave){
        return switch(wave){
            case 1->EventPhase.WAVE_1;case 2->EventPhase.WAVE_2;case 3->EventPhase.WAVE_3;
            case 4->EventPhase.WAVE_4;case 5->EventPhase.WAVE_5;case 6->EventPhase.WAVE_6;
            case 7->EventPhase.WAVE_7;default->EventPhase.BOSS_ACTIVE;
        };
    }
    private static int targetFor(int wave){
        return switch(wave){
            case 1->3;case 2->3;case 3->3;case 4->3;case 5->5;case 6->7;case 7->4;default->1;
        };
    }

    // ---------------------------------------------------------------- lifecycle

    public void tick(MinecraftServer server){
        if(this.server!=server)return;
        if(diagnostic!=null)pollDiagnostic();
        if(state==null)return;
        var world=level();
        if(world==null){
            if(resumeRequested)recovery("Мир арены недоступен.");
            return;
        }
        tick++;
        if(phase==EventPhase.RECOVERY_REQUIRED){
            if(resumeRequested)resumeWhenArenaReady();
            if(phase==EventPhase.RECOVERY_REQUIRED && tick%20==0)broadcastReset();
            return;
        }
        if(phase==EventPhase.UNCONFIGURED||phase==EventPhase.UNLOCKED) return;
        if(lease==null)lease=new ArenaLease(world,arena);
        if(!lease.poll()){
            if(lease.expired())recovery("Arena load timeout");
            tick--;
            return;
        }
        if(state.partyWiped()){finishPartyWipe();return;}
        if(reconcilePartyReturns(null) && !save())return;
        if(!waveInit && phase==phaseForWave(state.wave) && state.waveObjectiveComplete()){
            completeWave(world);
            return;
        }
        if(phaseTicks>0){
            phaseTicks--;
            if(phase==EventPhase.PRE_BOSS_COOLDOWN && phaseTicks==280)showHandoff(280);
            if(phaseTicks==0){afterIntermission(world);return;}
        }
        switch(phase){
            case WAVE_1->tickWave1(world);
            case WAVE_2->tickWave2(world);
            case WAVE_3->tickWave3(world);
            case WAVE_4->tickWave4(world);
            case WAVE_5->tickWave5(world);
            case WAVE_6->tickWave6(world);
            case WAVE_7->tickWave7(world);
            case INTERMISSION_1,INTERMISSION_2,INTERMISSION_3,INTERMISSION_4,INTERMISSION_5,INTERMISSION_6->
                tickIntermission(world);
            case PRE_BOSS_COOLDOWN->{ }
            case BOSS_CINEMATIC->{ if(phaseTicks==0) spawnBoss(world); }
            case BOSS_ACTIVE->tickBoss(world);
            case BOSS_FINISH->tickBossFinish(world);
            default->{ }
        }
        tickRings(world);
        if(tick>=nextBroadcast){broadcastState(false);nextBroadcast=tick+10;}
    }

    private void afterIntermission(ServerLevel world){
        retireSeals();
        if(phase==EventPhase.BOSS_CINEMATIC){phase=EventPhase.BOSS_ACTIVE;spawnBoss(world);save();return;}
        if(phase==EventPhase.PRE_BOSS_COOLDOWN){beginBoss(1,true);return;}
        if(phase==EventPhase.BOSS_FINISH){finishVictory(world);return;}
        int next=state.wave+1;
        if(next>7){beginBoss(1);return;}
        state.wave=next;state.progress=0;state.target=targetFor(next);
        phase=phaseForWave(next);phaseTicks=0;waveInit=false;contacted.clear();
        playMusic(waveMusic(next));
        save();broadcastState(true);
        announce("Волна "+next+" • "+EndRiftObjective.title(next));
    }

    private void completeWave(ServerLevel world){
        state.progress=state.target;
        if(!save())return;
        me.copimine.fabric.PublicFeed.publishEvent("event.wave.changed",Map.of(
                "wave",state.wave,"phase",phase.name(),"generation",state.generation));
        if(state.official && !awardWave(state.wave)){recovery("Не удалось сохранить награды волны.");return;}
        if(arch!=null){
            if(!restoreArena(world))return;
            arch=null;journal=new BlockJournal(journalFile);
        }
        cleanupWave(world);
        if(state.wave>=7){
            if(state.handoffAtMillis>0){resumeHandoff();save();broadcastState(true);return;}
            state.handoffAtMillis=System.currentTimeMillis()+40_000L;
            phase=EventPhase.PRE_BOSS_COOLDOWN;
            phaseTicks=800;
            // Inventory repair is not idempotent. Persist the at-most-once intent
            // before touching any item. A crash here must not grant a second repair.
            if(!save())return;
            if(state.official)recoverParty();
            announce("Последний рубеж пройден. Печать Разлома открывается через 40 секунд.");
            broadcastState(true);
            return;
        }
        phase=EventPhase.valueOf("INTERMISSION_"+state.wave);
        phaseTicks=0;runeHold=0;
        playMusic(intermissionMusic(state.wave));
        announce("Волна "+state.wave+" завершена. 10 секунд на руны перехода.");
        save();broadcastState(true);
    }

    private void resumeHandoff(){
        phase=EventPhase.PRE_BOSS_COOLDOWN;
        phaseTicks=state.handoffTicks(System.currentTimeMillis());
        if(phaseTicks<=280)showHandoff((int)phaseTicks);
    }
    private void showHandoff(int ticks){
        playMusic(RiftSounds.BOSS_CINEMATIC);
        fx(Protocol.Fx.CINEMATIC,arena.x(),arena.y(),arena.z(),14,0,0,0x9A62FF,ticks,"last_seal_transition");
    }
    private void recoverParty(){
        for(var id:state.roster){
            var p=player(id);if(p==null || !p.isAlive() || p.isSpectator() || !participant(p))continue;
            p.setHealth(p.getMaxHealth());
            Set<ItemStack> repaired=Collections.newSetFromMap(new IdentityHashMap<>());
            for(int i=0;i<p.getInventory().getContainerSize();i++){
                var item=p.getInventory().getItem(i);if(repaired.add(item))repair(item);
            }
            for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,
                    EquipmentSlot.FEET,EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND))
                if(repaired.add(p.getItemBySlot(slot)))repair(p.getItemBySlot(slot));
            p.sendSystemMessage(Component.literal("Восстановление после седьмой волны: здоровье и 30% прочности предметов."));
        }
    }
    private static void repair(ItemStack stack){
        if(stack==null||stack.isEmpty()||!stack.isDamaged())return;
        int repair=(int)Math.ceil(stack.getMaxDamage()*0.30);
        stack.setDamageValue(Math.max(0,stack.getDamageValue()-repair));
    }
    private boolean awardWave(int wave){
        int count=Math.max(1,state.roster.size());int index=0;
        for(var id:state.roster){
            var bundle=WaveRewardPolicy.bundle(wave,index++,count,rewardMap(wave));
            var stacks=new ArrayList<>(bundle.stacks().stream()
                    .filter(s->itemFor(s.material())!=null)
                    .map(s->new PendingRewards.Stack(s.material(),s.amount())).toList());
            if(!queueReward(id,state.generation+":"+id+":wave:"+wave,stacks,10*wave))return false;
        }
        return true;
    }
    private boolean queueReward(UUID id,String key,List<PendingRewards.Stack> stacks,int ar){
        try{
            // Base loot remains claimable while banking is unavailable. Queue the optional AR separately
            // before committing the legacy key, which may already represent an older completed award.
            if(!ledger.paid(key) && ar>0)
                pendingRewards.queueAward(ledger,id,key+":ar",List.of(new PendingRewards.Stack("AR",ar)));
            pendingRewards.queueAward(ledger,id,key,stacks);
        }catch(IOException failure){failure.printStackTrace();return false;}
        var p=player(id);
        if(p!=null)deliverPending(p);
        return true;
    }
    private static Map<String,Integer> rewardMap(int wave){
        return switch(wave){
            case 1->Map.of("EMERALD",8);
            case 2->Map.of("EMERALD",12,"EXPERIENCE_BOTTLE",4);
            case 3->Map.of("DIAMOND",4,"EMERALD",16);
            case 4->Map.of("DIAMOND",8,"GOLD_INGOT",8);
            case 5->Map.of("DIAMOND",10,"EXPERIENCE_BOTTLE",8);
            case 6->Map.of("NETHERITE_SCRAP",2,"DIAMOND",12);
            default->Map.of("NETHERITE_SCRAP",4,"DIAMOND",16,"EMERALD",24);
        };
    }
    private static net.minecraft.world.item.Item itemFor(String material){
        return switch(material){
            case "EMERALD"->Items.EMERALD;case "DIAMOND"->Items.DIAMOND;
            case "NETHERITE_SCRAP"->Items.NETHERITE_SCRAP;case "GOLD_INGOT"->Items.GOLD_INGOT;
            case "IRON_INGOT"->Items.IRON_INGOT;case "EXPERIENCE_BOTTLE"->Items.EXPERIENCE_BOTTLE;
            default->null;
        };
    }
    private void clearCharges(){
        if(state==null)return;
        for(var id:state.roster){
            var p=player(id);if(p==null)continue;
            for(int i=0;i<p.getInventory().getContainerSize();i++){
                var item=p.getInventory().getItem(i);
                if(item.is(me.copimine.fabric.items.EventItems.CHARGE)){
                    var data=item.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                    if(data!=null && data.copyTag().getLongOr("copimine_attempt",-1)==generation)item.shrink(item.getCount());
                }
            }
        }
        chargeHold.clear();
    }
    private void cleanupWave(ServerLevel world){
        haltWaveSix();
        clearCharges();
        for(var e:eventEntities(world)) {
            if(e instanceof Guardian) continue;
            e.discard();
        }
        chargeHold.clear();deaths.clear();
        issuedCharges.clear();waveTwoDefeated.clear();nextWaveTwoGroup=0;obeliskTell.clear();portalElite=null;

        portals.clear();obelisks.clear();trials.clear();trialArrows.clear();guards.clear();siege=null;rings.clear();
    }

    private boolean restoreArena(ServerLevel world){
        try {
            if(journal!=null)journal.restore(world);
            else BlockJournal.recoverAir(world,journalFile);
            vault=null;
            return true;
        }catch(IllegalStateException failure){
            failure.printStackTrace();
            if(state!=null)recovery("Не удалось восстановить арену. Журнал сохранён.");
            return false;
        }
    }
    public boolean cleanup(boolean includingBoss){return cleanup(includingBoss,false);}
    private boolean cleanup(boolean includingBoss,boolean keepLease){
        haltWaveSix();
        retireSeals();clearCharges();
        var world=level();
        if(world!=null){
            for(var e:eventEntities(world)){
                if(!includingBoss && (e instanceof Guardian)) continue;
                if(e instanceof Statue) continue;
                e.discard();
            }
            if(!restoreArena(world))return false;
        }else if(Files.exists(journalFile))return false;
        arch=null;
        if(!testing && !keepLease)releaseArena();
        pendingRoot=null;lastSeal.cleanup();
        if(waveFiveFog)sendFog(false,0,0);
        waveFiveFog=false;
        nextBroadcast=0;
        chargeHold.clear();deaths.clear();resumeHealth=0;
        coreId=ramId=bossId=null;
        portals.clear();obelisks.clear();trials.clear();trialArrows.clear();guards.clear();siege=null;rings.clear();
        return true;
    }

    private List<Entity> eventEntities(ServerLevel world){
        var c=arena==null?world.getRespawnData().pos():BlockPos.containing(arena.x(),arena.y(),arena.z());
        double r=(arena==null?64:arena.radius())+64;
        var box=new AABB(c.getX()-r,c.getY()-48,c.getZ()-r,c.getX()+r,c.getY()+96,c.getZ()+r);
        return new ArrayList<>(world.getEntities((Entity)null,box,e->e.isAlive()&&e.entityTags().contains("copimine.event")));
    }

    private <T extends Entity> T spawn(ServerLevel world,EntityType<T> type,double x,double y,double z){
        var e=type.create(world,EntitySpawnReason.EVENT);
        if(e==null) return null;
        e.snapTo(x,y,z,java.util.concurrent.ThreadLocalRandom.current().nextFloat()*360,0);
        e.addTag("copimine.event");
        e.addTag("copimine.gen."+generation);
        if(!world.addFreshEntity(e)) return null;
        return e;
    }
    private double ground(ServerLevel world,double x,double z,double nearY){
        for(int dy=6;dy>=-10;dy--){
            var pos=BlockPos.containing(x,nearY+dy,z);
            if(!world.getBlockState(pos).isAir()&&world.getBlockState(pos.above()).isAir()
                    &&world.getBlockState(pos.above(2)).isAir()) return pos.getY()+1;
        }
        return nearY;
    }
    private Vec3 ring(double angle,double fraction){
        return new Vec3(arena.x()+Math.cos(angle)*arena.radius()*fraction,arena.y(),
                arena.z()+Math.sin(angle)*arena.radius()*fraction);
    }
    private List<UUID> rosterPlayers(){
        var result=new ArrayList<UUID>();
        for(var id:state.roster){
            var p=server.getPlayerList().getPlayer(id);
            if(p!=null&&p.isAlive()&&!p.isSpectator()&&participant(p))result.add(id);
        }
        return result;
    }
    private ServerPlayer player(UUID id){return server.getPlayerList().getPlayer(id);}
    private ServerPlayer nearest(ServerLevel world,double x,double y,double z){
        ServerPlayer best=null;double distance=Double.MAX_VALUE;
        for(var id:rosterPlayers()){
            var p=player(id);if(p==null||p.level()!=world)continue;
            double d=p.distanceToSqr(x,y,z);
            if(d<distance){distance=d;best=p;}
        }
        return best;
    }
    private boolean damage(ServerPlayer p,Entity source,double amount){
        if(p==null || !p.isAlive() || p.isSpectator() || !participant(p))return false;
        var sources=p.level().damageSources();
        var hit=source instanceof LivingEntity mob?sources.mobAttack(mob):sources.magic();
        return p.hurtServer(p.level(),hit,(float)amount);
    }
    private void move(Mob mob,double x,double y,double z,double speed){
        if(mob.horizontalCollision || !mob.getNavigation().isDone()){
            if((tick+mob.getId())%14==0)mob.getNavigation().moveTo(x,y,z,speed);
        }else mob.getMoveControl().setWantedPosition(x,y,z,speed);
        mob.getLookControl().setLookAt(x,y,z);
    }
    private void face(Entity e,double x,double z){
        double dx=x-e.getX(),dz=z-e.getZ();
        float yaw=(float)(Math.toDegrees(Math.atan2(dz,dx))-90);
        e.setYRot(yaw);e.setYHeadRot(yaw);
        if(e instanceof LivingEntity l) l.setYBodyRot(yaw);
    }
    private void state(ServerPlayer p,boolean force){
        if(p==null||!ServerPlayNetworking.canSend(p,Protocol.State.ID)) return;
        var boss=bossEntity();
        float hp=boss==null?0:(float)Math.clamp(boss.getHealth()/Math.max(1,boss.getMaxHealth()),0,1);
        int flags=0;
        if(boss!=null) flags|=Protocol.State.FLAG_BOSS;
        if(boss!=null && boss.phase()>=2 && participant(p) && (force || tick%40<10)
                && ServerPlayNetworking.canSend(p,Protocol.Fx.ID))
            ServerPlayNetworking.send(p,new Protocol.Fx(Protocol.Fx.CROWN,arena.x(),arena.y(),arena.z(),
                    Math.min(64,arena.radius()),crownHeight,Math.max(0,tick-crownStart),0,65,boss.phase()==3?"abyss":"inferno"));
        if(phase==EventPhase.WAVE_5 && waveFiveFog) flags|=Protocol.State.FLAG_FOG;
        if(phase==EventPhase.BOSS_CINEMATIC) flags|=Protocol.State.FLAG_CINEMATIC;
        if(state.wave>0&&state.wave<=7) flags|=Protocol.State.FLAG_WAVE;
        var title=state.wave>0 && state.wave<=7?EndRiftObjective.title(state.wave):"Разлом";
        String bossPhase="",bossTitle="";
        if(boss!=null){
            var form=BossPhase.values()[boss.phase()];
            bossPhase=form.name();bossTitle=form.bossBarTitle();
        }else if(phase==EventPhase.WAVE_6 && ramEntity(level())!=null){
            flags|=Protocol.State.FLAG_BOSS;
            var ram=ramEntity(level());bossPhase="RAM";bossTitle="Таран Разлома";
            hp=ram.getHealth()/ram.getMaxHealth();
        }else if(phase==EventPhase.WAVE_7 && waveSevenTrial!=1){
            float health=0,max=0;
            for(var id:trials)if(level().getEntity(id) instanceof LivingEntity mob && mob.isAlive()){
                health+=mob.getHealth();max+=mob.getMaxHealth();
            }
            if(max>0){
                flags|=Protocol.State.FLAG_BOSS;
                hp=health/Math.max(max,trialCapacity);
                bossPhase=switch(waveSevenTrial){case 0->"WARDEN";case 2->"MARKSMEN";default->"ARCHMAGE";};
                bossTitle=switch(waveSevenTrial){case 0->"Варден Разлома";case 2->"Стрелки Шпиля";default->"Архимаг";};
            }
        }
        ServerPlayNetworking.send(p,new Protocol.State(generation,phase.name(),state.wave,title,
                objectiveText(),state.progress,state.target,hp,bossPhase,bossTitle,flags,server.getTickCount()));
    }
    private String objectiveText(){
        if(phase==EventPhase.WAVE_3&&!portals.isEmpty()&&level().getEntity(portals.getFirst()) instanceof Portal p)
            return (portalElite!=null&&p.progress>=100?"Победите хранителя":"Стойте в арке • "+p.progress+"%")+"   "+state.progress+"/3";
        if(phase.name().startsWith("INTERMISSION"))return "Руны перехода: "+Math.min(10,runeHold/20)+"/10 секунд";
        return switch(state.wave){
            case 1->"Заряд у ядра • удерживайте ПКМ   "+state.deliveries+"/3";
            case 2->waveTwoIntro>0?"Смотрите за тенями":("Отряд "+(waveTwoSub+1)+"/3  •  осталось "+guards.size());
            case 3->"Порталов закрыто: "+state.progress+"/3";
            case 4->"Отбейте снаряд ударом • "+state.progress+"/"+state.target;
            case 5->(waveFiveFog?"Держитесь в укрытии":waveFiveStage==1?"Ищите зелёные огни":waveFiveStage==3?"Передышка":"Сдерживайте врагов")
                    +" • "+Math.max(0,(waveFiveTicks+19)/20)+" с   "+state.progress+"/"+state.target;
            case 6->siege==null?"Заманите тарана в башню":siege.objective();
            case 7->switch(waveSevenTrial){case 0->"Уходите поперёк звукового удара";case 1->"Победите своё Эхо";case 2->"Стрелки • осталось "+(trials.size()-deaths.size());default->"Архимаг • проходите между сферами";};
            default->phase==EventPhase.BOSS_ACTIVE?"Страж Разлома":"";
        };
    }
    private void broadcastState(boolean force){
        if(server==null||state==null) return;
        for(var p:server.getPlayerList().getPlayers()){
            if(!state.roster.contains(p.getUUID()))continue;
            if(participant(p)){
                state(p,force);
                if(phase==EventPhase.WAVE_5 && waveFiveFog && ServerPlayNetworking.canSend(p,Protocol.Fog.ID))
                    ServerPlayNetworking.send(p,new Protocol.Fog(true,safeX,safeZ,safeHalf,waveFiveCycle,waveFiveTicks,inFogShelter(p)));
            }else if(ServerPlayNetworking.canSend(p,Protocol.State.ID)){
                ServerPlayNetworking.send(p,new Protocol.State(0,"UNCONFIGURED",0,"","",0,0,0,"","",0,server.getTickCount()));
            }
        }
    }
    private void broadcastReset(){
        if(server==null)return;
        var packet=new Protocol.State(0,"UNCONFIGURED",0,"","",0,0,0,"","",0,server.getTickCount());
        var fog=new Protocol.Fog(false,0,0,0,0,0,false);
        for(var p:server.getPlayerList().getPlayers()){
            if(state!=null && !state.roster.contains(p.getUUID()))continue;
            if(ServerPlayNetworking.canSend(p,Protocol.State.ID))ServerPlayNetworking.send(p,packet);
            if(ServerPlayNetworking.canSend(p,Protocol.Fog.ID))ServerPlayNetworking.send(p,fog);
        }
    }
    private void announce(String text){
        if(server==null)return;
        for(var p:server.getPlayerList().getPlayers()) p.sendSystemMessage(Component.literal(text));
    }
    private void fx(byte kind,double x,double y,double z,double a,double b,double c,int color,int ticks,String label){
        if(server==null)return;
        var packet=new Protocol.Fx(kind,x,y,z,a,b,c,color,ticks,label);
        for(var p:server.getPlayerList().getPlayers())
            if((participant(p) || state==null && p.level()==level() && p.distanceToSqr(x,y,z)<96*96) && ServerPlayNetworking.canSend(p,Protocol.Fx.ID)) ServerPlayNetworking.send(p,packet);
    }
    private void fxTo(ServerPlayer p,byte kind,double x,double y,double z,double a,double b,double c,int color,int ticks,String label){
        if(p==null||!ServerPlayNetworking.canSend(p,Protocol.Fx.ID))return;
        ServerPlayNetworking.send(p,new Protocol.Fx(kind,x,y,z,a,b,c,color,ticks,label));
    }
    private void sound(double x,double y,double z,net.minecraft.sounds.SoundEvent event,float volume,float pitch){
        var w=level();if(w!=null)w.playSound(null,x,y,z,event,SoundSource.HOSTILE,volume,pitch);
    }
    private net.minecraft.sounds.SoundEvent waveMusic(int wave){
        return switch(wave){case 1->RiftSounds.WAVE_1;case 2->RiftSounds.WAVE_2;case 3->RiftSounds.WAVE_3;
            case 4->RiftSounds.WAVE_4;case 5->RiftSounds.WAVE_5;case 6->RiftSounds.WAVE_6;
            case 7->RiftSounds.WAVE_7;default->RiftSounds.RITUAL_WAIT;};
    }
    private net.minecraft.sounds.SoundEvent intermissionMusic(int wave){
        return switch(wave){case 1->RiftSounds.INTERMISSION_1;case 2->RiftSounds.INTERMISSION_2;
            case 3->RiftSounds.INTERMISSION_3;case 4->RiftSounds.INTERMISSION_4;
            case 5->RiftSounds.INTERMISSION_5;default->RiftSounds.INTERMISSION_6;};
    }
    private net.minecraft.sounds.SoundEvent bossMusic(BossPhase phase){
        return switch(phase){case AWAKENING->RiftSounds.BOSS_AWAKENING;case RIFT->RiftSounds.BOSS_RIFT;
            case OVERLOAD->RiftSounds.BOSS_OVERLOAD;case LAST_SEAL->RiftSounds.BOSS_LAST_SEAL;};
    }
    private void stopMusic(){
        if(currentMusic==null||server==null)return;
        for(var p:server.getPlayerList().getPlayers()){
            try{p.connection.send(new net.minecraft.network.protocol.game.ClientboundStopSoundPacket(
                    currentMusic.location(),SoundSource.MUSIC));}catch(RuntimeException ignored){}
        }
        currentMusic=null;
    }
    private void playMusic(net.minecraft.sounds.SoundEvent next){
        if(next==null||next==currentMusic)return;
        stopMusic();
        currentMusic=next;
        var world=level();
        if(world!=null&&arena!=null)world.playSound(null,arena.x(),arena.y(),arena.z(),next,SoundSource.MUSIC,1f,1f);
    }
    private void particles(double x,double y,double z,int count){
        var w=level();if(w!=null)w.sendParticles(ParticleTypes.PORTAL,x,y,z,count,.8,.8,.8,.05);
    }

    private Guardian bossEntity(){
        if(bossId==null||level()==null) return null;
        var e=level().getEntity(bossId);
        return e instanceof Guardian g && g.isAlive()?g:null;
    }

    // ------------------------------------------------------------------ wave 1
    private boolean waveInit;
    private int waveOneMissing;
    private final ChargeChannel chargeHold=new ChargeChannel();
    private void tickWave1(ServerLevel world){
        if(!waveInit){waveInit=true;issuedCharges.clear();waveOneMissing=60;spawnCore(world);spawnCarriers(world,Math.max(1,3-state.deliveries));}
        if(coreId==null||!(world.getEntity(coreId) instanceof Core)){spawnCore(world);}
        tickChargeDeliveries(world);
        if(phase!=EventPhase.WAVE_1)return;
        long live=guards.stream().map(world::getEntity).filter(e->e instanceof Carrier c&&c.isAlive()).count();
        if(live==0&&state.deliveries<3 && tick%10==0){
            Set<String> present=new HashSet<>();
            for(var p:bossPlayers())for(int i=0;i<p.getInventory().getContainerSize();i++)
                present.add(chargeOrigin(p.getInventory().getItem(i)));
            for(var item:world.getEntitiesOfClass(ItemEntity.class,new AABB(arena.core()).inflate(arena.radius(),16,arena.radius()),
                    drop->arena.distanceSqr(drop.getX(),drop.getZ())<=arena.radius()*arena.radius()))
                present.add(chargeOrigin(item.getItem()));
            present.remove("");
            if(present.size()+state.deliveries<3 && (waveOneMissing-=10)<=0){
                if(issuedCharges.size()>=24){recovery("Заряды слишком часто покидали арену. Проверьте проходы и продолжите попытку.");return;}
                waveOneMissing=60;spawnCarriers(world,1);
            }else if(present.size()+state.deliveries>=3)waveOneMissing=60;
        }
        for(var id:new ArrayList<>(guards)){
            var e=world.getEntity(id);
            if(!(e instanceof Carrier c)||!c.isAlive()){guards.remove(id);continue;}
            var target=nearest(world,c.getX(),c.getY(),c.getZ());
            var core=world.getEntity(coreId);
            double tx=core==null?arena.coreX():core.getX(),tz=core==null?arena.coreZ():core.getZ();
            if(target!=null){tx=target.getX();tz=target.getZ();}
            if(target!=null && c.distanceToSqr(target)<36 && c.distanceToSqr(target)>8){
                double side=(c.getId()%2==0?1:-1)*.34;
                tx+=(target.getZ()-c.getZ())*side;tz-=(target.getX()-c.getX())*side;
            }
            move(c,tx,c.getY(),tz,.83);
            if(target!=null && c.distanceToSqr(target)<6 && (tick+c.getId())%25==0 && c.hasLineOfSight(target))damage(target,c,4);

        }
    }
    private void spawnCore(ServerLevel world){
        var old=coreId==null?null:world.getEntity(coreId);
        if(old!=null)old.discard();
        var core=spawn(world,RiftMobs.CORE,arena.coreX(),arena.coreY()+1,arena.coreZ());
        if(core!=null){core.setup(generation,3);core.hp(state.deliveries);coreId=core.getUUID();}
    }
    private void spawnCarriers(ServerLevel world,int count){
        double start=Math.random()*Math.PI*2;
        for(int i=0;i<count;i++){
            Carrier carrier=null;
            for(int probe=0;probe<10 && carrier==null;probe++){
                double a=start+i*2.35+probe*.26;
                var at=ring(a,.68-(probe/4)*.1);
                var y=ground(world,at.x,at.z,arena.y());
                var pos=BlockPos.containing(at.x,y,at.z);
                if(!world.hasChunkAt(pos)||!world.getBlockState(pos.below()).isFaceSturdy(world,pos.below(),net.minecraft.core.Direction.UP)
                        ||!world.noCollision(new AABB(at.x-.45,y,at.z-.45,at.x+.45,y+2.55,at.z+.45)))continue;
                carrier=spawn(world,RiftMobs.CARRIER,at.x,y,at.z);
            }
            if(carrier==null){recovery("Не удалось поставить носителя на свободной земле.");return;}
            carrier.bind(generation,1,0);
            carrier.getAttribute(Attributes.MAX_HEALTH).setBaseValue(132);
            carrier.setHealth(132);guards.add(carrier.getUUID());
        }
    }
    public void carrierDied(Carrier carrier,net.minecraft.world.damagesource.DamageSource source){
        if(phase!=EventPhase.WAVE_1||carrier.generation()!=generation || !guards.remove(carrier.getUUID()))return;
        if(!(source.getEntity() instanceof ServerPlayer p)||!p.isAlive()||p.isSpectator()||!participant(p))return;
        var stack=new ItemStack(me.copimine.fabric.items.EventItems.CHARGE,1);
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                stack,tag->{
                    tag.putLong("copimine_attempt",generation);
                    tag.putString("copimine_origin",carrier.getUUID().toString());
                });
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                Component.literal("Заряд Разлома"));
        var drop=new ItemEntity(level(),carrier.getX(),carrier.getY()+1,carrier.getZ(),stack);
        drop.setNoPickUpDelay();
        drop.addTag("copimine.event");
        if(!level().addFreshEntity(drop))return;
        issuedCharges.add(carrier.getUUID().toString());
        fx(Protocol.Fx.DEBRIS,drop.getX(),drop.getY(),drop.getZ(),0,0,0,0xBB82EA,21,"elite_carrier_drop");
        sound(carrier.getX(),carrier.getY(),carrier.getZ(),SoundEvents.ENDERMAN_DEATH,1,.7f);
    }
    private String chargeOrigin(ItemStack stack){
        if(stack==null || !stack.is(me.copimine.fabric.items.EventItems.CHARGE))return "";
        var data=stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if(data==null)return "";
        var tag=data.copyTag();
        if(tag.getLongOr("copimine_attempt",-1)!=generation)return "";
        String origin=tag.getStringOr("copimine_origin","");
        if(origin.length()!=36||state==null||state.deliveredCharges.contains(origin)||!issuedCharges.contains(origin))return "";
        try{return UUID.fromString(origin).toString().equals(origin)?origin:"";}
        catch(IllegalArgumentException invalid){return "";}
    }
    public int beginChargeDelivery(ServerPlayer player,net.minecraft.world.InteractionHand hand){
        if(phase!=EventPhase.WAVE_1||state==null)return 0;
        if(!participant(player) || player.isSpectator() || coreId==null ||
                !(player.level().getEntity(coreId) instanceof Core activeCore) ||
                activeCore.generation()!=generation || !ChargeChannel.inRange(player.distanceToSqr(activeCore)))
            return fail(player,"Подойдите к ядру с зарядом Разлома");
        var origin=chargeOrigin(player.getItemInHand(hand));
        if(!player.isAlive() || origin.isEmpty())return fail(player,"Возьмите заряд этой волны в руку");
        chargeHold.start(player.getUUID(),origin);
        return 1;
    }
    public void cancelChargeDelivery(ServerPlayer player){
        if(player!=null)chargeHold.remove(player.getUUID());
    }
    public void interruptChargeDelivery(ServerPlayer player){
        if(chargeHold.remove(player.getUUID()) && player.isUsingItem())player.stopUsingItem();
    }
    private void tickChargeDeliveries(ServerLevel world){
        if(state==null)return;
        for(var id:chargeHold.players()){
            var p=player(id);
            var used=p==null?null:p.getUseItem();
            if(p==null||!participant(p)||!p.isAlive()||p.isSpectator()||!p.isUsingItem()
                    ||used==null||!used.is(me.copimine.fabric.items.EventItems.CHARGE)
                    ||coreId==null
                    ||!(world.getEntity(coreId) instanceof Core core)
                    ||core.generation()!=generation||!ChargeChannel.inRange(p.distanceToSqr(core))){
                chargeHold.remove(id);
                if(p!=null&&p.isUsingItem()&&p.getUseItem().is(me.copimine.fabric.items.EventItems.CHARGE))p.stopUsingItem();
                continue;
            }
            var result=chargeHold.advance(id,chargeOrigin(used));
            if(result==ChargeChannel.Progress.COMPLETE){
                completeChargeDelivery(p);
                if(phase!=EventPhase.WAVE_1)return;
            }else if(result==ChargeChannel.Progress.CANCELLED){
                p.stopUsingItem();
            }else if(tick%8==0){
                var to=core.position().add(0,.8,0).subtract(p.getEyePosition());
                for(int i=1;i<=4;i++){
                    var at=p.getEyePosition().add(to.scale((i+(tick%32)/32.0)/5));
                    world.sendParticles(p,ParticleTypes.END_ROD,false,false,at.x,at.y,at.z,1,0,0,0,0);
                }
            }
        }
        for(var p:bossPlayers()){
            if(chargeStack(p)!=null){
                if(tick%8==0)p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,12,1,false,false));
                if(tick%10==0&&coreId!=null&&world.getEntity(coreId) instanceof Core core)
                    fxTo(p,Protocol.Fx.BEAM,core.getX(),core.getY()+1.5,core.getZ(),
                            p.getX(),p.getY()+1.0,p.getZ(),0xC77DFF,10,"charge_owner");
            }
        }
    }
    private ItemStack chargeStack(ServerPlayer player){
        var inventory=player.getInventory();
        for(int slot=0;slot<inventory.getContainerSize();slot++){
            var stack=inventory.getItem(slot);
            if(!chargeOrigin(stack).isEmpty())return stack;
        }
        return null;
    }
    private void completeChargeDelivery(ServerPlayer player){
        if(phase!=EventPhase.WAVE_1||state==null||coreId==null)return;
        var stack=player.getUseItem();
        String origin=chargeOrigin(stack);
        if(origin.isEmpty()||!state.deliveredCharges.add(origin))return;
        state.deliveries++;state.progress=state.deliveries;
        if(!save()){
            state.deliveredCharges.remove(origin);state.progress=--state.deliveries;
            player.stopUsingItem();chargeHold.remove(player.getUUID());return;
        }
        player.stopUsingItem();stack.shrink(1);chargeHold.remove(player.getUUID());
        var core=level().getEntity(coreId);
        if(core instanceof Core c)c.hp(state.deliveries);
        // Keep the act of charging intimate; the Core model shows the three persistent visible receipts.
        sound(arena.coreX(),arena.coreY(),arena.coreZ(),SoundEvents.AMETHYST_BLOCK_CHIME,1f,.68f+.18f*state.deliveries);
        if(state.deliveries>=3)completeWave(level());
        else broadcastState(true);
    }

    // ------------------------------------------------------------------ wave 2
    private void tickWave2(ServerLevel world){
        if(!waveInit){
            waveInit=true;waveTwoSub=Math.min(2,state.progress);
            waveTwoMarked=null;waveTwoMarkTicks=0;waveTwoCursor=0;nextWaveTwoGroup=0;waveTwoDefeated.clear();
            waveTwoIntro=state.official?360:0;
            if(waveTwoIntro<=0)spawnWaveTwoGroup(world,waveTwoSub);
            else{
                announce("Взгляд Разлома: совет наблюдателей пробуждается.");
                fx(Protocol.Fx.CINEMATIC,arena.x(),arena.y()+2,arena.z(),18,0,0,0xCB7DFF,360,"wave2_intro");
            }
        }
        if(waveTwoIntro>0){
            waveTwoIntro--;
            if(waveTwoIntro==0)spawnWaveTwoGroup(world,waveTwoSub);
            return;
        }
        waveTwoMarkTicks++;
        if(waveTwoMarked==null || waveTwoMarkTicks>=400 || player(waveTwoMarked)==null
                || !player(waveTwoMarked).isAlive() || player(waveTwoMarked).isSpectator() || !participant(player(waveTwoMarked))){
            rotateWaveTwoMark();
            waveTwoMarkTicks=0;
        }
        var marked=waveTwoMarked==null?null:player(waveTwoMarked);
        if(marked!=null&&marked.isAlive()&&!marked.isSpectator()&&tick%20==0)
            marked.addEffect(new MobEffectInstance(MobEffects.DARKNESS,22,0,false,false));
        if(nextWaveTwoGroup>0){
            if(tick<nextWaveTwoGroup)return;
            nextWaveTwoGroup=0;spawnWaveTwoGroup(world,waveTwoSub);
            if(phase!=EventPhase.WAVE_2)return;
        }
        for(var id:new ArrayList<>(guards)){
            if(waveTwoDefeated.remove(id)){guards.remove(id);continue;}
            if(!(world.getEntity(id) instanceof Riftling r)||!r.isAlive()){
                recovery("Пропал противник отряда. Продолжение восстановит текущий отряд.");return;
            }else {
                var target=marked!=null && r.variant()==1 && (r.getId()&1)==0 && r.hasLineOfSight(marked)
                    ?marked:nearest(world,r.getX(),r.getY(),r.getZ());
                if(target!=null){
                    double distance=r.distanceToSqr(target);
                    long clock=tick+13L*r.getId();
                    if(r.variant()==2 && distance<400 && r.hasLineOfSight(target)){
                        face(r,target.getX(),target.getZ());
                        if(distance<49)move(r,2*r.getX()-target.getX(),r.getY(),2*r.getZ()-target.getZ(),.8);
                        if(clock%72==0)volley(r,target,1,0,1.4);
                    }else{
                        move(r,target.getX(),target.getY(),target.getZ(),r.variant()==0?1.05:.86);
                        if(r.variant()==1 && r.onGround() && distance>6 && distance<49 && clock%45==0){
                            var leap=target.position().subtract(r.position()).normalize().scale(.53);
                            r.setDeltaMovement(leap.x,.38,leap.z);
                            fx(Protocol.Fx.DEBRIS,r.getX(),r.getY()+.20,r.getZ(),leap.x,0,leap.z,0xA276CE,12,"elite_hunt_leap");
                        }
                    }
                    if(r.distanceToSqr(target)<5 && r.hasLineOfSight(target) && (tick+r.getId())%20==0)damage(target,r,4);
                }
            }
        }
        if(guards.isEmpty()){
            waveTwoSub++;state.progress=waveTwoSub;
            if(waveTwoSub>=3){completeWave(world);return;}
            nextWaveTwoGroup=tick+60;
            if(save())broadcastState(true);
        }
    }
    private void rotateWaveTwoMark(){
        var candidates=state.roster.stream().map(this::player)
                .filter(p->p!=null&&p.isAlive()&&!p.isSpectator()&&participant(p))
                .toList();
        if(candidates.isEmpty()){waveTwoMarked=null;return;}
        for(int i=0;i<candidates.size();i++){
            waveTwoCursor=Math.floorMod(waveTwoCursor,candidates.size());
            var p=candidates.get(waveTwoCursor++);
            if(!p.getUUID().equals(waveTwoMarked)){waveTwoMarked=p.getUUID();return;}
        }
        waveTwoMarked=candidates.getFirst().getUUID();
    }
    private void spawnWaveTwoGroup(ServerLevel world,int sub){
        int count=Math.clamp(6+state.roster.size()+sub*2,8,18);
        for(int i=0;i<count;i++){
            var type=switch(sub){case 0->RiftMobs.RIFT_ENDER;case 1->RiftMobs.RIFT_SPIDER;default->RiftMobs.RIFT_SKELETON;};
            var r=spawnRiftling(world,type,Math.PI*2*i/count,.56,2,sub);
            if(r==null){
                recovery("Не удалось собрать полный отряд на свободной земле.");return;
            }
            guards.add(r.getUUID());
        }
        fx(Protocol.Fx.SPAWN,arena.x(),arena.y()+1,arena.z(),count,0,0,0xCB7DFF,40,"wave2");
        sound(arena.x(),arena.y(),arena.z(),SoundEvents.PHANTOM_AMBIENT,1,.6f);
    }

    /** Annulments never equal kills. Forward only an accepted death from an eligible combatant. */
    public void waveActorDefeated(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source){
        if(!active() || victim.level()!=level() || !victim.entityTags().contains("copimine.gen."+generation))return;
        if(!(source.getEntity() instanceof ServerPlayer player) || !participant(player) || !player.isAlive() || player.isSpectator())return;
        var id=victim.getUUID();
        if(phase==EventPhase.WAVE_2 && guards.contains(id))waveTwoDefeated.add(id);
        if(phase==EventPhase.WAVE_3 && id.equals(portalElite))portalElite=null;
    }

    private Riftling spawnRiftling(ServerLevel world,EntityType<Riftling> type,double angle,double radius,int role,int variant){
        for(int n=0;n<10;n++){
            double a=angle+((n+1)/2)*(n%2==0?1:-1)*.19;
            var at=ring(a,Math.clamp(radius-(n/4)*.1,.26,.88));
            double y=ground(world,at.x,at.z,arena.y());
            var foot=BlockPos.containing(at.x,y,at.z);
            if(!world.hasChunkAt(foot)||!world.getBlockState(foot.below()).isFaceSturdy(world,foot.below(),net.minecraft.core.Direction.UP))continue;
            if(!world.noCollision(new AABB(at.x-.35,y,at.z-.35,at.x+.35,y+2,at.z+.35)))continue;
            var r=spawn(world,type,at.x,y,at.z);
            if(r==null)continue;
            r.bind(generation,role,variant);return r;
        }
        return null;
    }

    // ------------------------------------------------------------------ wave 3
    private void tickWave3(ServerLevel world){
        if(!waveInit){
            waveInit=true;
            spawnWaveThreePortal(world,state.progress);
        }
        for(int i=0;i<portals.size();i++){
            var id=portals.get(i);var e=world.getEntity(id);
            if(!(e instanceof Portal portal)||!portal.isAlive()){recovery("Портал недоступен");return;}
            if(portalElite!=null && (!(world.getEntity(portalElite) instanceof Riftling elite) || !elite.isAlive())){
                recovery("У второго портала пропал хранитель. Закрытие не засчитано.");return;
            }
            if(portal.progress>=100 && portalElite==null){
                if(!arch.closing())fx(Protocol.Fx.SPAWN,portal.getX(),portal.getY(),portal.getZ(),
                        arch.alongX?1:0,1,0,0xB986F4,50,"elite_portal_close");
                try{if(!arch.close(world,journal))continue;}
                catch(IllegalStateException failure){recovery("Не удалось закрыть арку");return;}
                if(!restoreArena(world))return;
                arch=null;journal=new BlockJournal(journalFile);
                portals.remove(i--);portal.discard();state.progress++;
                sound(portal.getX(),portal.getY(),portal.getZ(),SoundEvents.AMETHYST_BLOCK_CHIME,1.3f,.6f);
                if(state.progress>=3){completeWave(world);return;}
                spawnWaveThreePortal(world,state.progress);
                save();broadcastState(true);return;
            }
            boolean occupied=false;
            for(var pid:rosterPlayers()){
                var p=player(pid);
                if(p!=null&&p.isAlive()&&!p.isSpectator()&&p.level()==world&&p.distanceToSqr(portal.getX(),portal.getY(),portal.getZ())<12){
                    if(occupied)break;
                    occupied=true;portal.progress=Math.min(100,portal.progress+1);
                    if(portal.progress%50==0 && (portal.progress<100 || portalElite==null))fx(Protocol.Fx.SPAWN,portal.getX(),portal.getY(),portal.getZ(),
                            arch.alongX?1:0,portal.progress/100.0,0,0xBF7DFF,14,"elite_portal_pulse");
                }
            }
            if(!occupied&&portal.progress>0)portal.progress=Math.max(0,portal.progress-2);
            if(portal.progress>=100 && portalElite==null){
                sound(portal.getX(),portal.getY(),portal.getZ(),SoundEvents.END_PORTAL_SPAWN,.7f,1.4f);
                continue;
            }
            if(tick%100==0&&portal.progress<100){
                long live=world.getEntities((Entity)null,portal.getBoundingBox().inflate(20),x->x instanceof Riftling&&x.isAlive()).size();
                if(live<6 && guards.size()<18){double a=java.util.concurrent.ThreadLocalRandom.current().nextDouble()*Math.PI*2;
                    var r=spawn(world,RiftMobs.RIFT_ENDER,portal.getX()+Math.cos(a)*4,portal.getY()+1,portal.getZ()+Math.sin(a)*4);
                    if(r!=null){r.bind(generation,3,portal.index);guards.add(r.getUUID());}}
            }
        }
        for(var id:new ArrayList<>(guards)){
            if(!(world.getEntity(id) instanceof Riftling r)||!r.isAlive()){guards.remove(id);continue;}
            var target=nearest(world,r.getX(),r.getY(),r.getZ());
            if(target!=null){
                if(!r.hasLineOfSight(target)){
                    if((tick+r.getId())%16==0)r.getNavigation().moveTo(target,1);
                    continue;
                }
                move(r,target.getX(),target.getY(),target.getZ(),.85);
                if(r.distanceToSqr(target)<5 && r.hasLineOfSight(target) && (tick+r.getId())%20==0)damage(target,r,4);}
        }
    }
    private void spawnWaveThreePortal(ServerLevel world,int index){
        if(index>=3)return;
        arch=null;
        for(int n=0;n<21 && arch==null;n++){
            double a=Math.PI*2*index/3+((n+1)/2)*(n%2==0?1:-1)*.075;
            var at=ring(a,.58);
            var pos=BlockPos.containing(at.x,ground(world,at.x,at.z,arena.y()),at.z);
            var candidate=new RiftArch(pos,Math.abs(Math.sin(a))>Math.abs(Math.cos(a)));
            if(candidate.fits(world))arch=candidate;
        }
        if(arch==null){recovery("Недостаточно места для арки");return;}
        journal=new BlockJournal(journalFile);
        try{arch.install(world,journal);}catch(IOException error){recovery("Не удалось поставить арку");return;}
        var at=Vec3.atBottomCenterOf(arch.base);
        var portal=spawn(world,RiftMobs.PORTAL,at.x,at.y,at.z);
        if(portal==null){recovery("Не удалось создать портал");return;}
        portal.setup(generation,1);portal.index=index;portal.progress=0;
        portals.add(portal.getUUID());
        portalElite=null;
        if(index==1){
            var elite=spawnRiftling(world,RiftMobs.RIFT_ENDER,Math.PI*2/3-.17,.48,3,3);
            if(elite==null){recovery("Не удалось безопасно поставить хранителя второго портала.");return;}
            var hp=elite.getAttribute(Attributes.MAX_HEALTH);
            hp.setBaseValue(elite.getMaxHealth()*3);elite.setHealth(elite.getMaxHealth());
            var scale=elite.getAttribute(Attributes.SCALE);
            if(scale!=null)scale.setBaseValue(1.48);
            guards.add(elite.getUUID());portalElite=elite.getUUID();
            fx(Protocol.Fx.SPAWN,elite.getX(),elite.getY(),elite.getZ(),0,0,0,0xCE91F8,27,"elite_portal_guard");
        }
        fx(Protocol.Fx.SPAWN,at.x,at.y,at.z,arch.alongX?1:0,1,0,0xBF7DFF,40,"elite_portal_open");
    }

    // ------------------------------------------------------------------ wave 4
    private void tickWave4(ServerLevel world){
        if(!waveInit){
            waveInit=true;
            waveFourTarget=Math.clamp(3+(state.roster.size()-4)/3,3,6);
            state.target=waveFourTarget;
            int restored=0;
            for(int i=0;i<waveFourTarget;i++){
                if(state.obeliskHealth[i]<0)state.obeliskHealth[i]=i<state.progress?0:3; // legacy progress-only snapshot
                if(state.obeliskHealth[i]==0){restored++;continue;}
                var at=ring(Math.PI*2*i/waveFourTarget,.62);
                var ob=spawn(world,RiftMobs.OBELISK,at.x,ground(world,at.x,at.z,arena.y())+2.5,at.z);
                if(ob==null){recovery("Не удалось создать обелиск");return;}
                ob.setup(generation,3);ob.hp(state.obeliskHealth[i]);ob.index=i;
                ob.nextFire=tick+40+i*14;obelisks.add(ob.getUUID());
            }
            state.progress=restored;
            if(restored>=waveFourTarget){completeWave(world);return;}
        }
        for(var id:new ArrayList<>(obelisks)){
            var e=world.getEntity(id);
            if(!(e instanceof Obelisk ob)||!ob.isAlive()){recovery("Обелиск недоступен");return;}
            if(ob.hp()>0 && tick>=ob.nextFire){
                long committed=obeliskTell.getOrDefault(id,0L);
                if(committed==0 && nearest(world,ob.getX(),ob.getY(),ob.getZ())!=null){
                    obeliskTell.put(id,tick+16);
                    sound(ob.getX(),ob.getY(),ob.getZ(),SoundEvents.BLAZE_AMBIENT,.65f,.7f);
                    fx(Protocol.Fx.SPAWN,ob.getX(),ob.getY()+2,ob.getZ(),0,0,0,0xFFBB66,16,"elite_obelisk_charge");
                }else if(committed>0 && tick>=committed){
                    obeliskTell.remove(id);ob.nextFire=tick+52+ob.index*7;
                    var target=nearest(world,ob.getX(),ob.getY(),ob.getZ());
                    if(target!=null){
                        var fb=spawn(world,RiftMobs.FIREBALL,ob.getX(),ob.getY()+2,ob.getZ());
                        if(fb!=null){
                            fb.fire(ob.getId(),target.getId(),0);fb.birth=tick;
                            var aim=target.getEyePosition().add(0,-.52,0).subtract(fb.position()).normalize();
                            fb.setDeltaMovement(aim.scale(.47));
                            sound(ob.getX(),ob.getY(),ob.getZ(),SoundEvents.BLAZE_SHOOT.value(),.72f,.81f);
                        }
                    }
                }
            }

            if(ob.hp()<=0){
                obelisks.remove(id);obeliskTell.remove(id);ob.discard();state.progress++;
                fx(Protocol.Fx.DEBRIS,ob.getX(),ob.getY()+2,ob.getZ(),0,0,0,0xFFBB66,38,"elite_obelisk_break");
                sound(ob.getX(),ob.getY(),ob.getZ(),SoundEvents.ARMOR_STAND_BREAK,1.4f,.8f);
                if(state.progress>=waveFourTarget){completeWave(world);return;}
                if(save())broadcastState(true);
            }
        }
    }

    private void waveFourHit(Fireball fb, Vec3 from, Vec3 to){
        var world=level();
        if(!(world.getEntity(fb.owner()) instanceof Obelisk ob) || !obelisks.contains(ob.getUUID()) || ob.hp()<=0){
            fb.discard();return;
        }
        if(fb.reflected){
            Vec3 mouth=ob.position().add(0,2,0);
            var socket=new AABB(mouth,mouth).inflate(.68,.75,.68);
            if(fb.target()==fb.owner() && (socket.contains(to)||socket.clip(from,to).isPresent())){
                fb.discard();
                int remaining=ob.hp()-1;
                state.obeliskHealth[ob.index]=remaining;
                if(!save()){state.obeliskHealth[ob.index]=ob.hp();return;}
                ob.hp(remaining);
                fx(Protocol.Fx.DEBRIS,ob.getX(),ob.getY()+2,ob.getZ(),0,0,0,0xF5BA8B,14,"elite_obelisk_reflect");
                sound(ob.getX(),ob.getY(),ob.getZ(),SoundEvents.AMETHYST_BLOCK_CHIME,1f,1.55f-.3f*remaining);
            }
            return;
        }
        ServerPlayer struck=null;
        double first=Double.POSITIVE_INFINITY;
        for(var playerId:rosterPlayers()){
            var p=player(playerId);if(p==null)continue;
            var box=p.getBoundingBox().inflate(.26);
            var contact=box.contains(from)?java.util.Optional.of(from):box.clip(from,to);
            if(contact.isEmpty())continue;
            double distance=contact.get().distanceToSqr(from);
            if(distance<first){first=distance;struck=p;}
        }
        if(struck!=null){damage(struck,fb,8);fb.discard();}
    }
    public void tickFireball(Fireball fb){
        if(phase!=EventPhase.WAVE_4&&phase!=EventPhase.WAVE_7&&phase!=EventPhase.WAVE_6&&phase!=EventPhase.BOSS_ACTIVE){fb.discard();return;}
        if(tick-fb.birth>GuardianProjectilePattern.TIME_TO_LIVE){fb.discard();return;}
        var world=level();if(world==null)return;
        if(phase==EventPhase.WAVE_4 && !(world.getEntity(fb.owner()) instanceof Obelisk)){
            fb.discard();return;
        }
        var previous=fb.position();
        var next=previous.add(fb.getDeltaMovement());
        if(arena.distanceSqr(next.x,next.z)>Math.pow(arena.radius()+2,2) ||
                !world.hasChunkAt(BlockPos.containing(next)) || world.clip(new net.minecraft.world.level.ClipContext(previous,next,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,fb))
                    .getType()!=net.minecraft.world.phys.HitResult.Type.MISS){
            fb.discard();return;
        }
        fb.setPos(next);
        if(phase==EventPhase.WAVE_4){waveFourHit(fb,previous,next);return;}
        if((phase==EventPhase.WAVE_7 || fb.entityTags().contains("copimine.trial_spear"))
                && (!(world.getEntity(fb.owner()) instanceof Archmage mage) || !trialActive(mage))){
            fb.discard();return;
        }
        if(fb.straight){
            if(fb.entityTags().contains("copimine.trial_spear")){
                if(tick-fb.birth>45){fb.discard();return;}
                ServerPlayer target=null;Vec3 struckAt=null;double least=Double.POSITIVE_INFINITY;
                for(var id:rosterPlayers()){
                    var p=player(id);var box=p.getBoundingBox().inflate(.27);
                    var hit=box.contains(previous)?Optional.of(previous):box.clip(previous,next);
                    if(hit.isPresent() && hit.get().distanceToSqr(previous)<least){
                        target=p;struckAt=hit.get();least=hit.get().distanceToSqr(previous);
                    }
                }
                if(target!=null){
                    damage(target,fb,8);fb.discard();
                    fx(Protocol.Fx.DEBRIS,struckAt.x,struckAt.y,struckAt.z,0,0,0,0xF5AD86,12,"elite_spear_impact");
                }
            }else for(var id:rosterPlayers()){
                var p=player(id);
                if(p.getBoundingBox().inflate(.32).contains(next) || p.getBoundingBox().inflate(.32).clip(previous,next).isPresent()){damage(p,fb,8);fb.discard();break;}
            }
            return;
        }
        var p=world.getEntity(fb.target());
        if(p instanceof ServerPlayer target && participant(target) && target.isAlive() && !target.isSpectator()){
            if(target.getBoundingBox().inflate(.32).contains(next) || target.getBoundingBox().inflate(.32).clip(previous,next).isPresent()){damage(target,fb,8);fb.discard();}
            else {var d=target.position().add(0,1,0).subtract(fb.position()).normalize().scale(.42);fb.setDeltaMovement(d);}
        } else {
            var near=nearest(world,fb.getX(),fb.getY(),fb.getZ());
            if(near!=null&&fb.distanceToSqr(near)<2.5){damage(near,fb,8);fb.discard();}
        }
    }
    public boolean reflectFireball(Fireball fb,net.minecraft.world.damagesource.DamageSource source){
        if(fb.reflected || phase!=EventPhase.WAVE_4)return false;
        if(!(source.getEntity() instanceof ServerPlayer p))return false;
        if(fb.owner()<0 || !participant(p) || p.isSpectator() || p.distanceToSqr(fb)>25)return false;
        if(!p.isAlive() || !(level().getEntity(fb.owner()) instanceof Obelisk owner) || !obelisks.contains(owner.getUUID())
            || !p.hasLineOfSight(fb))return false;
        fb.setDeltaMovement(owner.position().add(0,2,0).subtract(fb.position()).normalize().scale(.61));
        fb.birth=tick;
        fb.reflected=true;
        fb.reflectedTo(fb.owner());
        fx(Protocol.Fx.DEBRIS,fb.getX(),fb.getY(),fb.getZ(),0,0,0,0xFFEDB1,12,"elite_obelisk_reflect");
        sound(fb.getX(),fb.getY(),fb.getZ(),SoundEvents.SHIELD_BLOCK.value(),1,1.4f);
        return true;
    }
    // ------------------------------------------------------------------ wave 5
    private void tickWave5(ServerLevel world){
        if(!waveInit){
            waveInit=true;
            waveFiveTarget=state.progress>0 && state.target>=W5_TARGET_CYCLES && state.target<=BlackFogTimingPolicy.CYCLE_COUNT
                    ?state.target:W5_TARGET_CYCLES;
            state.target=waveFiveTarget;
            waveFiveCycle=Math.min(waveFiveTarget-1,state.progress);
            waveFiveStage=0;waveFiveTicks=W5_COMBAT_BASE_SECONDS*20;waveFiveFog=false;
            spawnWaveFiveAdds(world,3);
            announce("Чёрный туман: переживите "+waveFiveTarget+" циклов.");
        }
        waveFiveTicks--;
        switch(waveFiveStage){
            case 0->{
                if(waveFiveTicks<=0){
                    if(!findFogShelter(world)){recovery("В пределах арены нет безопасного укрытия. Туман не запущен.");return;}
                    waveFiveStage=1;waveFiveTicks=W5_WARNING_SECONDS*20;waveFiveFog=false;
                    markFogShelter();
                    announce("Туман поднимается. Укрытие отмечено зелёным светом.");
                    sound(arena.x(),arena.y(),arena.z(),SoundEvents.WARDEN_AMBIENT,1,.45f);
                }
            }
            case 1->{
                if(waveFiveTicks<=0){
                    if(!validShelter(world,safeX,safeY,safeZ,safeHalf)){recovery("Укрытие перестало быть безопасным. Туман отменён.");return;}
                    waveFiveStage=2;waveFiveTicks=W5_FOG_SECONDS*20;waveFiveFog=true;
                    sendFog(true,waveFiveTicks,waveFiveCycle);
                    for(var id:guards)if(world.getEntity(id) instanceof Riftling mob){
                        mob.getNavigation().stop();mob.setDeltaMovement(mob.getDeltaMovement().multiply(0,1,0));
                    }
                    sound(arena.x(),arena.y(),arena.z(),SoundEvents.WARDEN_ROAR,1,.5f);
                }
            }
            case 2->{
                var exposedRoster=rosterPlayers();
                for(var id:exposedRoster){
                    var p=player(id);if(p==null||p.level()!=world)continue;
                    if(!inFogShelter(p)&&waveFiveTicks>0&&waveFiveTicks%20==0){
                        int amplifier=state.roster.size()>=11?2:1;
                        p.addEffect(new MobEffectInstance(MobEffects.WITHER,25,amplifier,false,false));
                        p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,60,1,false,false));
                    }
                }
                if(waveFiveTicks<=0){
                    waveFiveStage=3;waveFiveTicks=W5_SAFE_SECONDS*20;waveFiveFog=false;
                    waveFiveCycle++;state.progress=waveFiveCycle;sendFog(false,0,waveFiveCycle);
                    save();broadcastState(true);
                    if(waveFiveCycle>=waveFiveTarget){sendFog(false,0,waveFiveTarget);completeWave(world);return;}
                    spawnWaveFiveAdds(world,Math.min(5,2+waveFiveCycle));
                    announce("Цикл "+waveFiveCycle+"/"+waveFiveTarget+" пережит. Вернитесь в бой.");
                }
            }
            default->{
                if(waveFiveTicks<=0){
                    waveFiveStage=0;waveFiveTicks=(W5_COMBAT_BASE_SECONDS+Math.min(waveFiveCycle,2)*10)*20;
                    spawnWaveFiveAdds(world,3);
                }
            }
        }
        if((waveFiveStage==1||waveFiveFog) && tick%12==0)markFogShelter();
        if(waveFiveFog)return;
        for(var id:new ArrayList<>(guards)){
            var e=world.getEntity(id);
            if(!(e instanceof net.minecraft.world.entity.LivingEntity mob)||!mob.isAlive()){guards.remove(id);continue;}
            if(mob instanceof RiftMobs.Riftling r){
                var target=nearest(world,r.getX(),r.getY(),r.getZ());
                if(target!=null){
                    if(!r.hasLineOfSight(target)){if((tick+r.getId())%16==0)r.getNavigation().moveTo(target,1);continue;}
                    move(r,target.getX(),target.getY(),target.getZ(),.95);
                    if(r.distanceToSqr(target)<5 && (tick+r.getId())%24==0)damage(target,r,4);
                }
            }
        }
    }
    private void spawnWaveFiveAdds(ServerLevel world,int count){
        int cap=Math.min(12,4+Math.max(1,rosterPlayers().size()));
        for(int i=0;i<count && guards.size()<cap;i++){
            double a=java.util.concurrent.ThreadLocalRandom.current().nextDouble()*Math.PI*2;
            var at=ring(a,.5+java.util.concurrent.ThreadLocalRandom.current().nextDouble()*.35);
            var r=spawn(world,RiftMobs.RIFT_ENDER,at.x,ground(world,at.x,at.z,arena.y()),at.z);
            if(r!=null){r.bind(generation,5,0);r.setHealth(r.getMaxHealth());guards.add(r.getUUID());}
        }
    }
    private boolean findFogShelter(ServerLevel world){
        int count=Math.max(1,state.roster.size());
        int side=BlackFogSafeZonePolicy.sideForCycleAndPlayers(waveFiveCycle,count);
        double width=Math.max(Math.sqrt(count)*.65,side/2.0);
        double radius=waveFiveCycle==0?0:Math.max(0,Math.min(arena.radius()*.25,arena.radius()-width*1.42-2));
        for(int n=0;n<13;n++){
            double angle=waveFiveCycle*2.4+((n+1)/2)*(n%2==0?1:-1)*.36;
            double range=n==0?radius:Math.max(4,radius)+(n/5)*2;
            double x=arena.x()+range*Math.cos(angle),z=arena.z()+range*Math.sin(angle);
            double y=ground(world,x,z,arena.y());
            if(validShelter(world,x,y,z,width)){safeX=x;safeY=y;safeZ=z;safeHalf=width;return true;}
        }
        return false;
    }

    private boolean validShelter(ServerLevel world,double x,double y,double z,double width){
        if(Math.hypot(x-arena.x(),z-arena.z())+width*1.42+1>arena.radius())return false;
        int available=0;
        for(int gx=(int)Math.floor(x-width);gx<=Math.floor(x+width);gx++)
            for(int gz=(int)Math.floor(z-width);gz<=Math.floor(z+width);gz++){
                var foot=BlockPos.containing(gx,y,gz);var floor=foot.below();
                if(!world.hasChunkAt(foot))return false;
                var surface=world.getBlockState(floor);
                if(surface.isFaceSturdy(world,floor,net.minecraft.core.Direction.UP)
                        &&!surface.is(Blocks.MAGMA_BLOCK)&&!surface.is(Blocks.CAMPFIRE)&&!surface.is(Blocks.SOUL_CAMPFIRE)
                        &&world.getBlockState(foot).getCollisionShape(world,foot).isEmpty()
                        &&world.getBlockState(foot.above()).getCollisionShape(world,foot.above()).isEmpty()
                        &&world.getFluidState(foot).isEmpty()&&world.getFluidState(foot.above()).isEmpty())available++;
            }
        return available>=Math.max(1,state.roster.size());
    }

    public record FogShelter(double x,double y,double z,double half){
        public boolean contains(double px,double py,double pz){
            return Math.abs(px-x)<=half&&Math.abs(pz-z)<=half&&py>=y-.60&&py<=y+2.35;
        }
    }

    /** The currently marked safe volume (warning + live hazard), never a client prediction. */
    public FogShelter fogShelter(){
        return phase==EventPhase.WAVE_5 && (waveFiveStage==1||waveFiveFog)?new FogShelter(safeX,safeY,safeZ,safeHalf):null;
    }

    private boolean inFogShelter(ServerPlayer player){
        var zone=fogShelter();
        return zone!=null&&zone.contains(player.getX(),player.getY(),player.getZ());
    }

    private void markFogShelter(){
        fx(Protocol.Fx.SPAWN,safeX,safeY,safeZ,safeHalf,0,0,0x65E3A0,12,"elite_fog_shelter");
    }

    private void sendFog(boolean active,int ticks,int cycle){
        if(server==null)return;
        for(var p:server.getPlayerList().getPlayers())
            if(participant(p) && ServerPlayNetworking.canSend(p,Protocol.Fog.ID))
                ServerPlayNetworking.send(p,new Protocol.Fog(active,safeX,safeZ,safeHalf,cycle,ticks,active&&inFogShelter(p)));
    }

    // ------------------------------------------------------------------ wave 6
    private void haltWaveSix(){
        if(siege==null)return;
        siege.end();siege=null;
        if(level()!=null)for(var id:guards){
            if(level().getEntity(id) instanceof Riftling mob && mob.role()==6)mob.discard();
        }
    }
    private void tickWave6(ServerLevel world){
        if(!waveInit){
            waveInit=true;
            spawnRam(world);
            var ram=ramEntity(world);
            if(ram==null){recovery("Не удалось создать тарана");return;}
            siege=new SiegeEncounter(world,ram,arena);
        }
        var ram=ramEntity(world);
        if(ram==null || siege==null){
            if(ramId!=null && deaths.remove(ramId) && state.ramPlate==0){
                ramId=null;state.progress=7;completeWave(world);
            }else recovery("Таран недоступен без подтверждения гибели");
            return;
        }
        if(!siege.advance(rosterPlayers().stream().map(this::player).toList())){
            recovery("Нет безопасной опоры и полосы для башни либо потерян объект осады");return;
        }
        tickGarrison(world);
        if(state.ramPlate!=ram.armour()){
            state.ramPlate=ram.armour();
            state.progress=7-state.ramPlate;
            state.target=7;
            save();broadcastState(true);
        }
    }
    private void tickGarrison(ServerLevel world){
        guards.removeIf(id->!(world.getEntity(id) instanceof Riftling mob && mob.isAlive()));
        var tower=siege.reinforcement();
        if(tower!=null){
            var stage=SiegePlan.values()[tower.form()];
            int count=Math.min(stage.squad.length+Math.min(3,state.roster.size()/4),12-guards.size());
            for(int attempt=0,placed=0;attempt<16 && placed<count;attempt++){
                int role=stage.squad[placed%stage.squad.length];
                var type=role==0?RiftMobs.RIFT_ENDER:role==1?RiftMobs.RIFT_SPIDER:RiftMobs.RIFT_SKELETON;
                double a=attempt*2.39996;
                double x=tower.getX()+Math.cos(a)*5,z=tower.getZ()+Math.sin(a)*5;
                double y=ground(world,x,z,tower.getY());
                var box=type.getSpawnAABB(x,y,z);
                if(arena.distanceSqr(x,z)>Math.pow(arena.radius()-1,2) || !world.noCollision(null,box)
                    || world.containsAnyLiquid(box) || world.noCollision(null,box.move(0,-.1,0))
                    || !world.getEntities((Entity)null,box,e->e instanceof LivingEntity).isEmpty())continue;
                var r=spawn(world,type,x,y,z);
                if(r!=null){
                    r.bind(generation,6,role);r.setHealth(r.getMaxHealth());guards.add(r.getUUID());placed++;
                    fx(Protocol.Fx.SPAWN,x,y+.05,z,.95,a,role,0xBB90DB,20,SiegeVisualFrame.REINFORCE);
                }
            }
        }
        for(var id:guards){
            if(!(world.getEntity(id) instanceof Riftling r))continue;
            var target=nearest(world,r.getX(),r.getY(),r.getZ());
            if(target==null)continue;
            long clock=tick+13L*r.getId();
            double d=r.distanceToSqr(target);
            boolean sight=r.hasLineOfSight(target);
            if(r.variant()==2 && d<360 && sight){
                face(r,target.getX(),target.getZ());
                if(clock%76==0)siege.shot(r,target.position().add(0,1,0),1,0,1.35);
            }else if(!sight || r.horizontalCollision){
                if(clock%16==0)r.getNavigation().moveTo(target,1);
            }else{
                move(r,target.getX(),target.getY(),target.getZ(),r.variant()==1?1.18:.95);
                if(r.variant()==1 && r.onGround() && d>6 && d<36 && clock%45==0){
                    var motion=target.position().subtract(r.position()).normalize().scale(.48).add(0,.35,0);
                    r.setDeltaMovement(motion);
                    fx(Protocol.Fx.DEBRIS,r.getX(),r.getY()+.10,r.getZ(),.83,Math.atan2(motion.z,motion.x),0,0xAC86BA,13,SiegeVisualFrame.SPIDER);
                }
            }
            if(sight && d<5 && clock%26==0)damage(target,r,4);
        }
    }
    private Ram ramEntity(ServerLevel world){
        var e=ramId==null?null:world.getEntity(ramId);
        return e instanceof Ram r&&r.isAlive()?r:null;
    }
    private void spawnRam(ServerLevel world){
        var at=ring(Math.PI*.5,.72);
        var ram=spawn(world,RiftMobs.RAM,at.x,ground(world,at.x,at.z,arena.y()),at.z);
        if(ram==null)return;
        ram.bind(generation,6,0);ram.armour(Math.max(0,Math.min(7,state.ramPlate)));ram.mode(0);ramId=ram.getUUID();
        ram.setHealth(ram.getMaxHealth());
        ram.setCustomName(Component.literal("Таран Разлома"));ram.setCustomNameVisible(false);
        sound(at.x,at.y,at.z,SoundEvents.RAVAGER_ROAR,1.5f,.55f);
        fx(Protocol.Fx.SPAWN,ram.getX(),ram.getY()+.04,ram.getZ(),1.92,0,0,0xBA90D4,36,SiegeVisualFrame.RISE);
    }
    // ------------------------------------------------------------------ wave 7
    private void tickIntermission(ServerLevel world){
        for(int i=0;i<seals.length;i++){
            if(seals[i]!=null && seals[i].isAlive())continue;
            var at=rune(i);
            var seal=spawn(world,RiftMobs.SEAL,at.x,at.y,at.z);
            if(seal==null){recovery("Не удалось создать печати перехода");return;}
            seal.setup(generation,200);seal.hp(0);seals[i]=seal;
        }
        int occupied=0;
        var players=rosterPlayers();
        boolean valid=!players.isEmpty();
        for(var id:players){
            var p=player(id);if(p==null||p.level()!=world||!p.isAlive()){valid=false;break;}
            boolean near=false;
            for(int i=0;i<3;i++){
                if(p.distanceToSqr(seals[i])<9){near=true;occupied|=1<<i;break;}
            }
            if(!near){valid=false;break;}
        }
        if(valid){
            runeHold++;
            if(runeHold%40==0){
                var r=seals[Integer.numberOfTrailingZeros(occupied)];
                sound(r.getX(),r.getY(),r.getZ(),SoundEvents.AMETHYST_BLOCK_CHIME,1,.6f+runeHold/180f);
            }
            if(runeHold>=200){afterIntermission(world);return;}
        } else {
            if(runeHold>0)announce("Руны перехода освободились. Отсчёт начат заново.");
            runeHold=0;
        }
        for(int i=0;i<3;i++)seals[i].hp((occupied&(1<<i))==0?0:Math.max(1,runeHold/10*10));
    }
    private Vec3 rune(int index){
        double a=-Math.PI/2+Math.PI*2*index/3;
        double x=arena.x()+Math.cos(a)*arena.radius()*.32,z=arena.z()+Math.sin(a)*arena.radius()*.32;
        return new Vec3(x,ground(level(),x,z,arena.y())+.0,z);
    }
    private void tickWave7(ServerLevel world){
        if(!waveInit){
            waveSevenTrial=Math.clamp(state.progress,0,3);
            if(waveSevenTrial==1 && rosterPlayers().size()!=state.roster.size()){
                if(waitForEchoSince<0){waitForEchoSince=tick;announce("Эхо ждёт всех участников на арене");}
                if(tick-waitForEchoSince>=1200)recovery("Не все владельцы Эха вернулись в арену");
                return;
            }
            waitForEchoSince=-1;
            waveInit=true;spawnWaveSevenTrial(world,waveSevenTrial);
        }
        if(phase!=EventPhase.WAVE_7)return;
        trialArrows.entrySet().removeIf(entry->{
            if(!(world.getEntity(entry.getKey()) instanceof Arrow arrow) || !arrow.isAlive())return true;
            if(tick<entry.getValue() && arrow.getOwner() instanceof Mob owner && trialActive(owner)
                    && arena.distanceSqr(arrow.getX(),arrow.getZ())<=arena.radius()*arena.radius())return false;
            arrow.discard();return true;
        });
        for(var id:trials){
            if(deaths.contains(id))continue;
            if(!(world.getEntity(id) instanceof LivingEntity mob) || !mob.isAlive()){
                recovery("Противник исчез без подтверждённой гибели");return;
            }
            if(mob instanceof Echo echo && echo.duel!=null){
                var owner=player(echo.duel.owner());
                if(owner!=null && owner.isAlive() && !owner.hasDisconnected() && !owner.isSpectator() && participant(owner)){
                    absentSince.remove(id);
                }else if(tick-absentSince.computeIfAbsent(id,key->(long)tick)>=1200){
                    recovery("Владелец Эха отсутствует более минуты. Возобновите испытание после возвращения.");
                    return;
                }
            }
        }
        if(!trials.isEmpty() && deaths.containsAll(trials)){
            deaths.removeAll(trials);
            for(var id:trialArrows.keySet())if(world.getEntity(id) instanceof Arrow arrow)arrow.discard();
            trialArrows.clear();
            waveSevenTrial++;state.progress=waveSevenTrial;
            if(waveSevenTrial>=4){completeWave(world);return;}
            // The next trial is reserved before spawning anything, including the
            // complete Echo roster after a teammate reconnects.
            waveInit=false;waitForEchoSince=-1;save();broadcastState(true);
        }
    }
    private void spawnWaveSevenTrial(ServerLevel world,int index){
        trials.clear();trialArrows.clear();guards.clear();absentSince.clear();trialCapacity=0;
        var at=ring(Math.PI*.5,.35);
        switch(index){
            case 0->{var w=trialSpawn(world,RiftMobs.WARDEN,new Vec3(arena.x(),arena.y(),arena.z()));
                if(w!=null){trials.add(w.getUUID());guards.add(w.getUUID());w.setHealth(w.getMaxHealth());w.setCustomName(Component.literal("Варден Разлома"));}}
            case 1->{
                for(var id:rosterPlayers()){
                    var p=player(id);
                    Echo echo=null;
                    for(int i=0;i<8;i++){
                        double a=i*Math.PI/4;
                        double x=p.getX()+3.6*Math.cos(a),z=p.getZ()+3.6*Math.sin(a);
                        if(arena.distanceSqr(x,z)>Math.pow(arena.radius()-1,2))continue;
                        echo=trialSpawnAt(world,RiftMobs.ECHO,x,p.getY(),z);
                        if(echo!=null)break;
                    }
                    if(echo==null){recovery("Нет свободного места для личного Эха");return;}
                    echo.bind(generation,7,0);
                    echo.duel=new EchoDuel(p,echo);
                    trials.add(echo.getUUID());guards.add(echo.getUUID());
                    echo.setCustomName(Component.literal("Личное Эхо"));
                }
            }
            case 2->{
                int count=state.roster.size()>=5?3:2;
                for(int i=0;i<count;i++){
                    double angle=Math.PI*.5+(i-count/2)*.35;
                    double x=at.x+Math.cos(angle)*3.0*(i+1);
                    double z=at.z+Math.sin(angle)*3.0*(i+1);
                    if(arena.distanceSqr(x,z)>Math.pow(arena.radius()-2,2)){
                        x=at.x+i*3;z=at.z;
                    }
                    var m=trialSpawn(world,RiftMobs.MARKSMAN,new Vec3(x,arena.y(),z));
                    if(m!=null){
                        trials.add(m.getUUID());guards.add(m.getUUID());m.setHealth(m.getMaxHealth());m.defender=i==count-1;
                        m.nextShot=tick+13+i*19L;
                        m.shots=i;
                        m.setCustomName(Component.literal(m.defender?"Страж Шпиля":i==0?"Стрелок Шпиля":"Дозорный Шпиля"));
                        m.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.BOW));
                        m.setDropChance(EquipmentSlot.MAINHAND,0);
                    }
                }
            }
            case 3->{var a=trialSpawn(world,RiftMobs.ARCHMAGE,new Vec3(arena.x(),arena.y(),arena.z()));
                if(a!=null){trials.add(a.getUUID());guards.add(a.getUUID());a.setHealth(a.getMaxHealth());}}
        }
        int marksmen=state.roster.size()>=5?3:2;
        int expected=index==1?state.roster.size():index==2?marksmen:1;
        for(var id:trials)if(world.getEntity(id) instanceof LivingEntity mob)trialCapacity+=mob.getMaxHealth();
        if(expected==0 || trials.size()!=expected){recovery("Неполный состав испытания");return;}
        announce("Испытание "+(index+1)+"/4 • "+switch(index){case 0->"Варден";case 1->"Личное Эхо";case 2->"Стрелки";default->"Архимаг";});
        fx(Protocol.Fx.SPAWN,arena.x(),arena.y()+1,arena.z(),1,0,0,0xCE7DFF,50,"trial");
    }
    private <T extends Mob> T trialSpawn(ServerLevel world,EntityType<T> type,Vec3 pos){
        var exact=trialSpawnAt(world,type,pos.x,pos.y,pos.z);
        if(exact!=null)return exact;
        for(int ring=1;ring<=3;ring++)for(int i=0;i<8;i++){
            double angle=i*Math.PI/4;
            var at=pos.add(Math.cos(angle)*ring*2.0,0,Math.sin(angle)*ring*2.0);
            var mob=trialSpawnAt(world,type,at.x,pos.y,at.z);
            if(mob!=null)return mob;
        }
        return null;
    }
    private <T extends Mob> T trialSpawnAt(ServerLevel world,EntityType<T> type,double x,double y,double z){
        double width=type.getWidth()*.5;
        if(!world.hasChunkAt(BlockPos.containing(x,y,z)) || arena.distanceSqr(x,z)>Math.pow(arena.radius()-width-1,2))
            return null;
        double floor=ground(world,x,z,y);
        var box=new AABB(x-width,floor,z-width,x+width,floor+type.getHeight(),z+width);
        var below=BlockPos.containing(x,floor-.05,z);
        var footing=world.getBlockState(below);
        if(!footing.isFaceSturdy(world,below,net.minecraft.core.Direction.UP)
                || footing.is(Blocks.MAGMA_BLOCK) || footing.is(Blocks.CAMPFIRE) || footing.is(Blocks.SOUL_CAMPFIRE)
                || !world.getWorldBorder().isWithinBounds(box) || !world.noCollision(null,box)
                || world.containsAnyLiquid(box)
                || !world.getEntities((Entity)null,box,e->e instanceof LivingEntity).isEmpty())return null;
        return spawn(world,type,x,floor,z);
    }

    public boolean spawnTrialArrow(ServerLevel world,Mob owner,Arrow arrow){
        if(!trialActive(owner) || trialArrows.size()>=96)return false;
        // Wave projectiles are not loot and cannot live into another trial.
        arrow.pickup=net.minecraft.world.entity.projectile.arrow.AbstractArrow.Pickup.DISALLOWED;
        if(!world.addFreshEntity(arrow))return false;
        trialArrows.put(arrow.getUUID(),tick+85);
        return true;
    }

    private Vec3 clipTrial(ServerLevel world,Mob mob,Vec3 from,Vec3 to){
        var clipped=world.clip(new net.minecraft.world.level.ClipContext(from,to,
            net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,mob)).getLocation();
        // Keep visuals, contact and arrows within the encounter even at the edge.
        var axis=clipped.subtract(from);
        if(arena.distanceSqr(clipped.x,clipped.z)<=arena.radius()*arena.radius())return clipped;
        double low=0,high=1;
        for(int i=0;i<12;i++){
            double mid=(low+high)*.5;
            var at=from.add(axis.scale(mid));
            if(arena.distanceSqr(at.x,at.z)<=arena.radius()*arena.radius())low=mid;else high=mid;
        }
        return from.add(axis.scale(low));
    }
    private void freezeTrial(Mob mob,Vec3 aim){
        mob.getNavigation().stop();
        mob.getMoveControl().setWantedPosition(mob.getX(),mob.getY(),mob.getZ(),0);
        mob.setDeltaMovement(mob.getDeltaMovement().multiply(.22,1,.22));
        face(mob,aim.x,aim.z);
    }
    private TrialTelegraph prepareTrial(Mob mob,TrialTelegraph.Move move,Vec3 from,Vec3 to,int ticks,
                                       int color,SoundEvent cue,float pitch,boolean beam){
        freezeTrial(mob,to);
        if(beam){
            var end=clipTrial((ServerLevel)mob.level(),mob,from,to);
            String label=switch(move){
                case FANGS->"elite_fangs_warn";case SPEARS->"elite_spears_warn";default->"trial_warning";
            };
            fx(Protocol.Fx.BEAM,from.x,from.y,from.z,end.x,end.y,end.z,color,ticks,label);
        }else fx(Protocol.Fx.RING,to.x,to.y-.9,to.z,1.35,0,0,color,ticks,
                move==TrialTelegraph.Move.STEP?"elite_step_warn":"trial_warning");
        sound(from.x,from.y,from.z,cue,.95f,pitch);
        return new TrialTelegraph(move,from,to,tick+ticks);
    }
    private void trialLine(ServerLevel world,Mob mob,TrialTelegraph cast,double width,double amount,int color){
        var end=clipTrial(world,mob,cast.from(),cast.to());
        for(var id:rosterPlayers()){
            var p=player(id);
            if(mob.hasLineOfSight(p) && TrialTelegraph.inLine(cast.from(),end,p.position().add(0,.9,0),width))
                damage(p,mob,amount);
        }
        var from=cast.from();
        fx(Protocol.Fx.BEAM,from.x,from.y,from.z,end.x,end.y,end.z,color,13,mob instanceof Warden?"trial_contact_warden":"trial_contact_mage");
        fx(Protocol.Fx.DEBRIS,end.x,end.y,end.z,0,0,0,color,14,"trial_contact");
    }
    private boolean trialInterrupted(Mob mob, TrialTelegraph prep,double eyeOffset){
        return mob.position().add(0,eyeOffset,0).distanceToSqr(prep.from())>1.45*1.45;
    }
    private boolean trialHit(ServerPlayer player,Mob source,double damage,double impulse,Vec3 origin){
        float before=player.getHealth()+player.getAbsorptionAmount();
        boolean accepted=damage(player,source,damage);
        if(accepted && player.getHealth()+player.getAbsorptionAmount()<before && impulse>0 && player.isAlive()){
            var direction=player.position().subtract(origin).multiply(1,0,1).normalize();
            player.knockback(impulse,-direction.x,-direction.z,player.damageSources().mobAttack(source),6);
        }
        return accepted;
    }
    /** Emits one fixed-floor warning, private to the Echo owner where applicable. */
    private void trialBurstFx(Mob mob,ServerPlayer owner,Vec3 origin,boolean warning,int ticks){
        String label=warning?"trial_burst_warning":"trial_burst_contact";
        int color=owner==null?0xF5BA78:0xBE8FFA;
        if(owner==null)fx(Protocol.Fx.RING,origin.x,origin.y+.12,origin.z,6,0,0,color,ticks,label);
        else fxTo(owner,Protocol.Fx.RING,origin.x,origin.y+.12,origin.z,6,0,0,color,ticks,label);
        sound(origin.x,origin.y,origin.z,warning?SoundEvents.WARDEN_SONIC_CHARGE:SoundEvents.GENERIC_EXPLODE.value(),
                warning?.82f:1.04f,owner==null?.76f:1.24f);
    }
    private TrialTelegraph beginTrialBurst(Mob mob,ServerPlayer owner,Vec3 aim,int duration){
        var pos=mob.position();
        freezeTrial(mob,aim);
        trialBurstFx(mob,owner,pos,true,duration);
        return new TrialTelegraph(owner==null?TrialTelegraph.Move.WARDEN_LAST_STAND:TrialTelegraph.Move.ECHO_LAST_STAND,
                pos,aim,tick+duration);
    }
    private void finishTrialBurst(Mob mob,ServerPlayer owner,TrialTelegraph cast){
        if(!trialActive(mob) || trialInterrupted(mob,cast,0)
                || (owner!=null && (!owner.isAlive() || owner.hasDisconnected() || !participant(owner))))return;
        if(owner!=null){
            if(TrialTelegraph.inBurst(cast.from(),owner.position()) && mob.hasLineOfSight(owner))
                trialHit(owner,mob,7,.55,cast.from());
        }else for(var id:rosterPlayers()){
            var player=player(id);
            if(TrialTelegraph.inBurst(cast.from(),player.position()) && mob.hasLineOfSight(player))
                trialHit(player,mob,12,1.05,cast.from());
        }
        // Physical pulse, no vanilla Explosion, grief, duplicate knockback or
        // objective progress from the actor's own damage.
        mob.setHealth(Math.max(1,mob.getHealth()-(owner==null?7:3)));
        trialBurstFx(mob,owner,cast.from(),false,15);
    }
    private void heavyOutline(Warden w,Vec3 from,Vec3 to,int ticks){
        var world=(ServerLevel)w.level();
        var end=clipTrial(world,w,from,to);
        var direction=end.subtract(from).multiply(1,0,1).normalize();
        if(direction.lengthSqr()<.1)return;
        var sideways=new Vec3(-direction.z,0,direction.x).scale(1.6);
        for(double sign:new double[]{-1,1}){
            var a=from.add(sideways.scale(sign)).add(0,-1.08,0);
            var b=clipTrial(world,w,a,end.add(sideways.scale(sign)).add(0,-1.08,0));
            fx(Protocol.Fx.BEAM,a.x,a.y,a.z,b.x,b.y,b.z,0xF6A85F,ticks,"trial_warning");
        }
    }

    public void tickWarden(Warden w){
        if(!trialActive(w))return;
        var world=(ServerLevel)w.level();
        boolean fast=w.getHealth()<w.getMaxHealth()*.5;
        if(w.prepared!=null){
            var cast=w.prepared;
            freezeTrial(w,cast.to());
            if(tick<cast.due())return;
            w.prepared=null;w.nextStrike=tick+(fast?28:40);
            if(cast.move()==TrialTelegraph.Move.WARDEN_LAST_STAND){
                finishTrialBurst(w,null,cast);w.nextStrike=tick+58;return;
            }
            if(trialInterrupted(w,cast,1.2))return;
            if(cast.move()!=TrialTelegraph.Move.WARDEN_SONIC)world.broadcastEntityEvent(w,Warden.CONTACT);
            switch(cast.move()){
                case WARDEN_SONIC->{
                    trialLine(world,w,cast,1.05,fast?12:9,0x84EFFF);
                    sound(w.getX(),w.getY(),w.getZ(),SoundEvents.WARDEN_SONIC_BOOM,1.2f,.86f);
                }
                case WARDEN_THRUST->{
                    var end=clipTrial(world,w,cast.from(),cast.to());
                    for(var id:rosterPlayers()){
                        var p=player(id);
                        if(w.hasLineOfSight(p) && TrialTelegraph.inHeavy(cast.from(),end,p.position().add(0,.9,0),1.6))
                            trialHit(p,w,fast?16:13,1.18,cast.from());
                    }
                    var origin=cast.from();
                    fx(Protocol.Fx.DEBRIS,end.x,end.y-.7,end.z,0,0,0,0xF6B975,16,"trial_contact");
                    sound(w.getX(),w.getY(),w.getZ(),SoundEvents.WARDEN_ATTACK_IMPACT,1.33f,.71f);
                }
                case WARDEN_SWEEP->{
                    for(var id:rosterPlayers()){
                        var p=player(id);
                        if(w.hasLineOfSight(p) && TrialTelegraph.inArc(cast.from(),cast.to(),p.position().add(0,.9,0),4.6,-.15))
                            trialHit(p,w,fast?10:7,.75,cast.from());
                    }
                    var origin=cast.from();
                    var heading=cast.to().subtract(origin);
                    fx(Protocol.Fx.ARC,origin.x,origin.y-1.05,origin.z,4.6,Math.atan2(heading.z,heading.x),
                            Math.acos(-.15),0x85D8B8,14,"hit");
                    sound(w.getX(),w.getY(),w.getZ(),SoundEvents.WARDEN_ATTACK_IMPACT,1.2f,.76f);
                }
                default->{}
            }
            return;
        }
        var target=nearest(world,w.getX(),w.getY(),w.getZ());
        if(target==null)return;
        if(!w.hasLineOfSight(target)){
            if(tick%12==0)w.getNavigation().moveTo(target,1);
            return;
        }
        double d=w.distanceToSqr(target);
        if(!w.lastStand && w.getHealth()<=w.getMaxHealth()*.23 && d<=49 && tick>=w.nextStrike){
            w.lastStand=true;
            world.broadcastEntityEvent(w,Warden.LAST_STAND);
            w.prepared=beginTrialBurst(w,null,target.position(),40);
            return;
        }
        // Keep recovery as a genuine opportunity to retaliate.
        if(tick<w.nextStrike && d<21)return;
        if(tick>=w.nextStrike && d<22*22){
            var from=w.position().add(0,1.2,0);
            var toward=target.position().add(0,.9,0).subtract(from);
            var forward=toward.multiply(1,0,1).normalize();
            if(forward.lengthSqr()<.5)forward=w.getLookAngle().multiply(1,0,1).normalize();
            if(forward.lengthSqr()<.5)return;
            var move=d>5.6*5.6 || (w.strikes>0 && w.strikes%4==0)
                ? TrialTelegraph.Move.WARDEN_SONIC
                : w.strikes%2==0?TrialTelegraph.Move.WARDEN_THRUST:TrialTelegraph.Move.WARDEN_SWEEP;
            w.strikes++;
            double length=move==TrialTelegraph.Move.WARDEN_SONIC?18:move==TrialTelegraph.Move.WARDEN_THRUST?4.7:4.25;
            int tell=move==TrialTelegraph.Move.WARDEN_SONIC?30:move==TrialTelegraph.Move.WARDEN_SWEEP?25:22;
            var to=from.add(forward.scale(length));
            world.broadcastEntityEvent(w,move==TrialTelegraph.Move.WARDEN_SONIC?Warden.SONIC:
                    move==TrialTelegraph.Move.WARDEN_SWEEP?Warden.SWEEP:Warden.THRUST);
            if(move==TrialTelegraph.Move.WARDEN_SWEEP){
                var floor=w.position();
                fx(Protocol.Fx.ARC,floor.x,floor.y+.12,floor.z,4.6,Math.atan2(forward.z,forward.x),
                        Math.acos(-.15),0x4AA391,tell,"trial_warning");
                freezeTrial(w,to);
                sound(from.x,from.y,from.z,SoundEvents.WARDEN_ROAR,.92f,.74f);
                w.prepared=new TrialTelegraph(move,from,to,tick+tell);
            }else if(move==TrialTelegraph.Move.WARDEN_THRUST){
                freezeTrial(w,to);
                sound(from.x,from.y,from.z,SoundEvents.WARDEN_ATTACK_IMPACT,.85f,.62f);
                w.prepared=new TrialTelegraph(move,from,to,tick+tell);
                heavyOutline(w,from,to,tell);
            }else w.prepared=prepareTrial(w,move,from,to,tell,0x62B7AE,SoundEvents.WARDEN_SONIC_CHARGE,.95f,true);
            return;
        }
        move(w,target.getX(),target.getY(),target.getZ(),fast?1.12:.9);
    }
    public void tickMarksman(Marksman m){
        if(!trialActive(m))return;
        var world=(ServerLevel)m.level();
        if(m.prepared!=null){
            var cast=m.prepared;
            freezeTrial(m,cast.to());
            if(tick<cast.due())return;
            m.prepared=null;
            m.stopUsingItem();m.setAggressive(false);
            boolean alone=trials.stream().filter(id->!deaths.contains(id)).count()==1;
            m.nextShot=tick+(alone?27:m.defender?49:37);
            if(trialInterrupted(m,cast,m.getEyeY()-m.getY()))return;
            boolean fan=cast.move()==TrialTelegraph.Move.ARROW_FAN;
            boolean heavy=cast.move()==TrialTelegraph.Move.HEAVY_ARROW;
            if(clipTrial(world,m,cast.from(),cast.to()).distanceToSqr(cast.from())<1)return;
            double speed=heavy?1.48:fan?1.74:2.22;
            var delta=cast.to().subtract(cast.from());
            double flight=Math.min(24,delta.length()/speed);
            var aim=delta.add(0,.025*flight*flight,0).normalize();
            int arrows=fan?3:1;
            for(int i=0;i<arrows;i++){
                var arrow=new Arrow(world,m,new ItemStack(Items.ARROW),new ItemStack(Items.BOW));
                arrow.setPos(cast.from());arrow.setOwner(m);
                if(heavy)arrow.setBaseDamage(4.5);
                arrow.setDeltaMovement(aim.yRot((float)((i-arrows/2)*.14)).scale(speed));
                arrow.addTag("copimine.event");arrow.addTag("copimine.gen."+generation);
                arrow.addTag("copimine.trial_arrow");
                spawnTrialArrow(world,m,arrow);
            }
            sound(m.getX(),m.getY(),m.getZ(),SoundEvents.SKELETON_SHOOT,1.2f,heavy?.68f:fan?.93f:1.2f);
            return;
        }
        var target=nearest(world,m.getX(),m.getY(),m.getZ());
        if(target==null)return;
        double d=Math.sqrt(m.distanceToSqr(target));
        if(!m.hasLineOfSight(target) || arena.distanceSqr(m.getX(),m.getZ())>Math.pow(arena.radius()-3,2)){
            if((tick+m.getId())%12==0)m.getNavigation().moveTo(target,1);
            return;
        }
        if(tick>=m.nextShot && d<=23){
            int cycle=m.shots++%3;
            var move=cycle==0?TrialTelegraph.Move.QUICK_ARROW:cycle==1?TrialTelegraph.Move.HEAVY_ARROW:TrialTelegraph.Move.ARROW_FAN;
            if(d<6 && cycle!=1)move=TrialTelegraph.Move.ARROW_FAN;
            boolean allyDrawing=trials.stream().filter(id->!id.equals(m.getUUID())).anyMatch(id->
                    world.getEntity(id) instanceof Marksman ally && ally.isAlive()
                            && ally.prepared!=null && ally.prepared.due()-tick>4);
            if(allyDrawing){m.shots--;return;}
            int windup=move==TrialTelegraph.Move.HEAVY_ARROW?27:move==TrialTelegraph.Move.ARROW_FAN?19:12;
            m.setAggressive(true);
            m.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
            m.prepared=prepareTrial(m,move,m.getEyePosition(),target.position().add(0,1,0),windup,
                    move==TrialTelegraph.Move.HEAVY_ARROW?0xDE9F55:move==TrialTelegraph.Move.ARROW_FAN?0xA6BDEC:0x9CC8AA,
                    SoundEvents.CROSSBOW_LOADING_START.value(),
                    move==TrialTelegraph.Move.HEAVY_ARROW?.8f:move==TrialTelegraph.Move.ARROW_FAN?1.06f:1.35f,false);
            return;
        }
        if(d>15){
            if((tick+m.getId())%12==0)m.getNavigation().moveTo(target,.65);
        }else if((tick+m.getId())%10==0){
            var toward=target.position().subtract(m.position()).multiply(1,0,1).normalize();
            var across=new Vec3(-toward.z,0,toward.x).scale(m.defender?1:-1);
            // The defender backs off under contact; the other marksmen walk
            // to side angles. Neither may abandon safe footing for a strafe.
            var step=d<7?toward.scale(-2.2).add(across.scale(m.defender?.7:1.55)):across.scale(3.2);
            var point=m.position().add(step);
            var at=new Vec3(point.x,ground(world,point.x,point.z,m.getY()),point.z);
            if(stepTrial(world,m,at))m.getNavigation().moveTo(at.x,at.y,at.z,m.defender?.59:.72);
            else m.getNavigation().stop();
        }
        face(m,target.getX(),target.getZ());
    }
    private boolean stepTrial(ServerLevel world,Mob mob,Vec3 pos){
        var box=mob.getBoundingBox().move(pos.subtract(mob.position()));
        var path=mob.getBoundingBox().expandTowards(pos.subtract(mob.position()));
        return arena.distanceSqr(pos.x,pos.z)<=Math.pow(arena.radius()-2,2)
            && world.getWorldBorder().isWithinBounds(box) && world.noCollision(mob,box)
            && !world.containsAnyLiquid(box) && !world.noCollision(null,box.move(0,-.08,0))
            && world.getEntities(mob,box.inflate(.4),e->e instanceof LivingEntity).isEmpty()
            && world.noCollision(mob,path);
    }
    private Vec3 mageStep(ServerLevel world,Archmage a,ServerPlayer target){
        var forward=target.position().subtract(a.position()).multiply(1,0,1).normalize();
        for(int i=0;i<8;i++){
            var side=forward.yRot((float)(Math.PI*.75+i*Math.PI/4)).scale(5);
            var at=a.position().add(side);
            var pos=new Vec3(at.x,ground(world,at.x,at.z,a.getY()),at.z);
            if(stepTrial(world,a,pos))return pos;
        }
        return null;
    }
    public void tickArchmage(Archmage a){
        if(!trialActive(a))return;
        var world=(ServerLevel)a.level();
        if(a.prepared!=null){
            var cast=a.prepared;
            freezeTrial(a,cast.to());
            if(tick<cast.due())return;
            a.prepared=null;a.setAggressive(false);
            a.nextCast=tick+(a.getHealth()<a.getMaxHealth()*.5?35:48);
            if(trialInterrupted(a,cast,1.1))return;
            switch(cast.move()){
                case FANGS->{
                    // The lane is locked, clipped and rendered before the bite. Only
                    // near-ground players are eligible; visual teeth deal no damage.
                    var end=clipTrial(world,a,cast.from(),cast.to());
                    var origin=cast.from();
                    fx(Protocol.Fx.BEAM,origin.x,origin.y,origin.z,end.x,end.y,end.z,0xE2A899,15,"elite_fangs_hit");
                    for(var id:rosterPlayers()){
                        var p=player(id);
                        if(a.hasLineOfSight(p) && Math.abs(p.getY()-(cast.from().y-1.1))<.8
                                && TrialTelegraph.inLine(cast.from(),end,p.position().add(0,.9,0),.9))
                            damage(p,a,8);
                    }
                    sound(a.getX(),a.getY(),a.getZ(),SoundEvents.EVOKER_FANGS_ATTACK,1.25f,.9f);
                }
                case SPEARS->{
                    var delta=cast.to().subtract(cast.from()).normalize();
                    for(int i=-1;i<=1;i++){
                        var from=cast.from();
                        var dir=delta.yRot(i*.135f);
                        var fb=spawn(world,RiftMobs.FIREBALL,from.x,from.y,from.z);
                        if(fb!=null){
                            fb.fire(a.getId(),0,0);fb.birth=tick;fb.addTag("copimine.trial_spear");
                            fb.straight=true;fb.setDeltaMovement(dir.scale(.61));
                            var near=from.add(dir.scale(1.35));
                            fx(Protocol.Fx.BEAM,from.x,from.y,from.z,near.x,near.y,near.z,0xF2B883,9,"elite_spear_launch");
                        }
                    }
                    sound(a.getX(),a.getY(),a.getZ(),SoundEvents.EVOKER_CAST_SPELL,1.2f,1.18f);
                }
                case STEP->{
                    var pos=cast.to();
                    if(!stepTrial(world,a,pos))return;
                    fx(Protocol.Fx.SPAWN,a.getX(),a.getY(),a.getZ(),0,0,0,0xB06CFF,16,"elite_step_out");
                    a.snapTo(pos.x,pos.y,pos.z,a.getYRot(),0);a.setDeltaMovement(Vec3.ZERO);
                    fx(Protocol.Fx.SPAWN,pos.x,pos.y,pos.z,0,0,0,0xB06CFF,20,"elite_step_in");
                    sound(pos.x,pos.y,pos.z,SoundEvents.ENDERMAN_TELEPORT,1.0f,.9f);
                }
                case BEAM->{
                    trialLine(world,a,cast,1.15,10,0xDFC3FF);
                    sound(a.getX(),a.getY(),a.getZ(),SoundEvents.AMETHYST_BLOCK_CHIME,1.5f,.66f);
                }
                default->{}
            }
            return;
        }
        var target=nearest(world,a.getX(),a.getY(),a.getZ());
        if(target==null)return;
        if(a.distanceToSqr(target)>20*20 || !a.hasLineOfSight(target)){
            if((tick+a.getId())%12==0)a.getNavigation().moveTo(target,.82);
            return;
        }
        if(tick<a.nextCast)return;
        var from=a.position().add(0,1.1,0);
        var aim=target.position().add(0,.9,0);
        var flat=aim.subtract(from).multiply(1,0,1).normalize();
        if(flat.lengthSqr()<.5)flat=a.getLookAngle().multiply(1,0,1).normalize();
        switch(a.spells++%4){
            case 0->a.prepared=prepareTrial(a,TrialTelegraph.Move.FANGS,from,from.add(flat.scale(11)),
                    25,0xA97A78,SoundEvents.EVOKER_PREPARE_ATTACK,.77f,true);
            case 1->a.prepared=prepareTrial(a,TrialTelegraph.Move.SPEARS,from,aim,
                    23,0xDFA77B,SoundEvents.EVOKER_PREPARE_ATTACK,1.35f,true);
            case 2->{
                var step=mageStep(world,a,target);
                if(step!=null)a.prepared=prepareTrial(a,TrialTelegraph.Move.STEP,from,step.add(0,.9,0),
                        21,0xAB6CC8,SoundEvents.EVOKER_PREPARE_ATTACK,1.52f,false);
                else a.nextCast=tick+17;
                if(a.prepared!=null)a.prepared=new TrialTelegraph(a.prepared.move(),from,step,a.prepared.due());
            }
            case 3->a.prepared=prepareTrial(a,TrialTelegraph.Move.BEAM,from,
                    from.add(aim.subtract(from).normalize().scale(24)),35,0xA38ECB,SoundEvents.EVOKER_PREPARE_ATTACK,.62f,true);
        }
        if(a.prepared!=null){
            a.setAggressive(true);
            world.broadcastEntityEvent(a,switch(a.prepared.move()){
                case FANGS->Archmage.FANGS;case SPEARS->Archmage.SPEARS;case STEP->Archmage.STEP;default->Archmage.BEAM;
            });
        }

    }
    public void tickShade(Shade s){
        if(phase!=EventPhase.WAVE_5 || !s.isAlive() || !guards.contains(s.getUUID()))return;
        if(!waveFiveFog){s.getNavigation().stop();return;}
        var p=nearest((ServerLevel)s.level(),s.getX(),s.getY(),s.getZ());
        if(p==null)return;
        boolean inside=Math.abs(p.getX()-safeX)<=safeHalf && Math.abs(p.getZ()-safeZ)<=safeHalf;
        if(inside){
            double angle=(s.getId()%10)*.628+tick*.013;
            double radius=safeHalf*1.42+1.5;
            move(s,safeX+Math.cos(angle)*radius,arena.y(),safeZ+Math.sin(angle)*radius,.88);
        }else{
            move(s,p.getX(),p.getY(),p.getZ(),1.1);
            if(s.distanceToSqr(p)<5 && tick>=s.nextHit && s.hasLineOfSight(p)){
                damage(p,s,3);s.nextHit=tick+30;
                fx(Protocol.Fx.DEBRIS,p.getX(),p.getY()+.78,p.getZ(),0,0,0,0x7967B9,12,"elite_shade_contact");
                sound(s.getX(),s.getY(),s.getZ(),SoundEvents.PHANTOM_AMBIENT,.5f,.65f);
            }
        }
    }

    // ------------------------------------------------------------------ boss
    private void beginBoss(int forcedPhase){beginBoss(forcedPhase,false);}
    private void beginBoss(int forcedPhase,boolean handoffShown){
        var world=level();if(world==null)return;
        state.cooldowns.clear();state.lastSealState="";state.liveRoots.clear();state.defeated=false;
        state.bossHealth=0;state.bossPhase=Math.clamp(forcedPhase-1,0,3);
        state.bossDestruction20=state.bossDestruction10=state.bossRepelDone=false;
        state.wave=8;state.progress=0;state.target=1;
        phase=EventPhase.BOSS_CINEMATIC;phaseTicks=handoffShown?0:280;waveInit=false;
        bossPlayers=Math.max(1,rosterPlayers().size());
        if(!handoffShown){
            showHandoff(280);
            announce("Печать Разлома: арена перестраивается. Приготовьтесь.");
        }
        spawnBossPreviewPhase=forcedPhase;
        if(!save())return;
        if(handoffShown)spawnBoss(world);
        broadcastState(true);
    }
    private double resumeHealth;
    private int spawnBossPreviewPhase=1;
    private void spawnBoss(ServerLevel world){
        if(bossEntity()!=null)return;
        if(state.defeated){phase=EventPhase.BOSS_FINISH;phaseTicks=1;return;}
        var at=arena.core();
        var boss=spawn(world,RiftMobs.GUARDIAN,at.getX()+.5,ground(world,at.getX()+.5,at.getZ()+.5,arena.y()),at.getZ()+.5);
        if(boss==null){recovery("Не удалось создать Стража");return;}
        bossPlayers=Math.max(1,state.roster.size());
        double health=BossScalingPolicy.maxHealthForPlayers(bossPlayers);
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        boss.healthScale=health/boss.getMaxHealth();
        boss.setHealth(boss.getMaxHealth());
        if(resumeHealth>0)boss.setHealth((float)resumeHealth);
        resumeHealth=0;
        boss.bind(generation,8,Math.max(0,Math.min(3,spawnBossPreviewPhase-1)));
        boss.phase(spawnBossPreviewPhase-1);
        if(!state.official && boss.phase()>0 && boss.getHealth()==boss.getMaxHealth())
            boss.setHealth(Math.nextDown((float)(boss.getMaxHealth()*BossPhase.values()[boss.phase()-1].lowerInclusive())));
        lastHitFrame=Long.MIN_VALUE;nextRoot=tick+20;lashReady=0;rootGraceUntil=tick;rootSlot=0;pendingRoot=null;
        boss.setCustomName(Component.literal("Страж Разлома"));boss.setCustomNameVisible(false);
        bossId=boss.getUUID();
        if(boss.phase()>=2)startCrown(world);
        int gap=state.cooldowns.getOrDefault("transition",0L).intValue();
        if(boss.phase()>=2 && !raiseVault(world,boss.phase(),gap))return;
        director.enter(boss.phase(),tick,gap);
        lastSeal.cleanup();
        if(boss.phase()==3){
            if(state.lastSealState.isBlank())lastSeal.restore(state.cooldowns);
            else lastSeal.restore(state.lastSealState);
            rootGraceUntil=tick+LastSealClock.ticks(state.cooldowns.getOrDefault("rootGrace",0L));
            nextRoot=Math.max(nextRoot,tick+LastSealClock.ticks(state.cooldowns.getOrDefault("nextRoot",0L)));
            if(!restoreRoots(world)){
                haltGuardianHazards();
                recovery("Не удалось восстановить живой корень на его сохранённом месте.");
                return;
            }
            if(gap>0)boss.cast(12,gap);
        }

        state.bossHealth=boss.getHealth();state.bossPhase=boss.phase();
        phase=EventPhase.BOSS_ACTIVE;phaseTicks=0;
        playMusic(bossMusic(BossPhase.values()[Math.max(0,Math.min(3,boss.phase()))]));
        fx(Protocol.Fx.SPAWN,at.getX(),at.getY(),at.getZ(),4,0,0,0x9A62FF,80,"guardian");
        sound(at.getX(),at.getY(),at.getZ(),SoundEvents.WARDEN_ROAR,1.6f,.5f);
        save();broadcastState(true);
    }
    private long nextRoot,lashReady;
    // Once the last actual root falls, buy a full vulnerability window, not
    // merely the interval until a different already-queued root appears.
    private long rootGraceUntil;
    private static final long ROOT_GRACE_TICKS=300;
    private static final int ROOT_WARNING=32, ROOT_STAGGER=48;
    private record RootWarning(Vec3 point,long release) {}
    private RootWarning pendingRoot;
    private int rootSlot;
    private ServerPlayer selectTarget(Guardian boss){
        var id=director.focus();
        var previous=id==null?null:player(id);
        if(!director.reassess(tick)&&previous!=null&&previous.isAlive()&&!previous.isSpectator()
                && participant(previous) && boss.hasLineOfSight(previous))return previous;
        ServerPlayer best=null;
        double score=Double.POSITIVE_INFINITY;
        for(var p:bossPlayers()){
            double value=director.score(p.getUUID(),tick,Math.sqrt(boss.distanceToSqr(p)),boss.hasLineOfSight(p));
            if(value<score){score=value;best=p;}
        }
        director.select(best==null?null:best.getUUID(),tick);
        return best;
    }
    private void approach(Guardian boss,ServerPlayer target){
        var delta=target.position().subtract(boss.position());
        double d=delta.horizontalDistance();
        if(d<=3.1){boss.getNavigation().stop();return;}
        var aim=target.position();
        if(boss.phase()>0 && d>5){
            var drift=target.getDeltaMovement().multiply(1,0,1);
            if(drift.lengthSqr()>.16)drift=drift.normalize().scale(.4);
            var side=new Vec3(-delta.z,0,delta.x).normalize();
            double flank=switch(boss.phase()){case 1->2.8;case 2->.9;default->1.5;};
            var next=aim.add(drift.scale(boss.phase()==2?8:4)).add(side.scale(((target.getUUID().getLeastSignificantBits()&1)==0?1:-1)*flank));
            if(arena.distanceSqr(next.x,next.z)<Math.pow(arena.radius()-3,2))aim=next;
        }
        move(boss,aim.x,aim.y,aim.z,.96+boss.phase()*.105);
    }
    /** A root never materializes from an invisible timer or within the earned opening. */
    private void tendRoots(ServerLevel world){
        if(tick<rootGraceUntil)return;
        if(pendingRoot!=null){
            if(tick<pendingRoot.release())return;
            var at=pendingRoot.point();pendingRoot=null;
            if(legalRoot(world,at,true) && spawnRoot(world,at,rootSlot%3,64,45)){
                nextRoot=tick+130;
                sound(at.x,at.y,at.z,SoundEvents.WARDEN_AMBIENT,.95f,.6f);
                checkpointSeal();
                return;
            }
            nextRoot=tick+24;
            return;
        }
        if(tick<nextRoot || lastSeal.active())return;
        nextRoot=tick+24;
        var party=bossPlayers();
        if(party.isEmpty())return;
        guards.removeIf(id->!(world.getEntity(id) instanceof Tentacle t && t.isAlive()));
        if(guards.size()>=Math.min(4,2+party.size()/5))return;
        var target=party.get(rootSlot%party.size());
        double direction=Math.atan2(target.getZ()-arena.z(),target.getX()-arena.x());
        double radius=Math.clamp(Math.sqrt(arena.distanceSqr(target.getX(),target.getZ()))+6,7,Math.max(7,arena.radius()*.78));
        for(int i=0;i<12;i++){
            double a=direction+((i+1)/2)*(i%2==0?1:-1)*Math.PI/6;
            double x=arena.x()+radius*Math.cos(a),z=arena.z()+radius*Math.sin(a);
            double y=bossHazardFloor(x,z,ground(world,x,z,arena.y()));
            if(!Double.isFinite(y))continue;
            var at=new Vec3(x,y,z);
            if(!legalRoot(world,at,true))continue;
            pendingRoot=new RootWarning(at,tick+ROOT_WARNING);
            nextRoot=tick+ROOT_WARNING;
            fx(Protocol.Fx.ARC,x,y+.05,z,1.65,0,Math.PI,0xC994EE,ROOT_WARNING,"guardian_root_rise");
            sound(x,y,z,SoundEvents.AMETHYST_BLOCK_CHIME,1.15f,.52f);
            return;
        }
    }
    private boolean legalRoot(ServerLevel world,Vec3 at,boolean checkPlayers){
        var box=new AABB(at.x-.8,at.y,at.z-.8,at.x+.8,at.y+4.2,at.z+.8);
        double surface=bossHazardFloor(at.x,at.z,at.y);
        return arena.distanceSqr(at.x,at.z) < Math.pow(arena.radius()-1,2)
             && Double.isFinite(surface)&&Math.abs(surface-at.y)<.26
             && !world.getBlockCollisions(null,box).iterator().hasNext()&&!world.containsAnyLiquid(box)
             && world.getWorldBorder().isWithinBounds(box)
             && (!checkPlayers || world.getEntities((Entity)null,box.inflate(1.35),e->e instanceof LivingEntity).isEmpty());
    }
    private boolean spawnRoot(ServerLevel world,Vec3 at,int variant,float hp,long delay){
        var root=spawn(world,RiftMobs.TENTACLE,at.x,at.y,at.z);
        if(root==null)return false;
        root.bind(generation,24,variant);root.setHealth(Math.min(hp,root.getMaxHealth()));root.setNoAi(true);
        root.nextStrike=tick+Math.max(24,delay);
        guards.add(root.getUUID());rootSlot++;
        return true;
    }
    private boolean restoreRoots(ServerLevel world){
        for(var saved:state.liveRoots){
            var at=new Vec3(saved.x(),saved.y(),saved.z());
            if(!legalRoot(world,at,false) || !spawnRoot(world,at,saved.variant(),saved.hp(),saved.delay()))return false;
        }
        return true;
    }
    private void plantRoot(ServerLevel world,double a,double r){
        // Diagnostic selftest only. Production roots always go through tendRoots.
        double x=arena.x()+r*Math.cos(a),z=arena.z()+r*Math.sin(a);
        double y=bossHazardFloor(x,z,ground(world,x,z,arena.y()));
        if(Double.isFinite(y) && legalRoot(world,new Vec3(x,y,z),true))
            spawnRoot(world,new Vec3(x,y,z),rootSlot%3,64,45);
    }
    private void haltGuardianHazards(){
        pendingRoot=null;lastSeal.cleanup();
        rings.clear();
        var world=level();
        if(world!=null){
            for(var entity:eventEntities(world))
                if(entity instanceof Tentacle || entity instanceof Fireball)entity.discard();
        }
        if(arena!=null)fx(Protocol.Fx.ARC,arena.x(),arena.y(),arena.z(),0,0,0,0,0,"guardian_clear");
    }
    private void tickBoss(ServerLevel world){
        var boss=bossEntity();
        if(boss==null){
            recovery("Страж недоступен без подтверждённого последнего удара");
            return;
        }

        if(tick%20==0){state.bossHealth=boss.getHealth();state.bossPhase=boss.phase();if(tick%100==0)save();}
        int bossTransition=director.transition(tick);
        if(bossTransition>0){
            holdBoss(boss);
            if(boss.phase()==3 && !fracture(world,Math.clamp((240-bossTransition)/26,0,8),true))return;
            if(bossTransition==210)for(int i=0;i<4;i++){
                double a=Math.PI*2*i/4;fx(Protocol.Fx.GEYSER,arena.x()+Math.cos(a)*arena.radius()*.55,
                        arena.y(),arena.z()+Math.sin(a)*arena.radius()*.55,1.4,8,0,0xFF7A32,80,"collapse");}
            if(bossTransition==160)sound(arena.x(),arena.y(),arena.z(),SoundEvents.GENERIC_EXPLODE.value(),1.1f,.52f);
            if(bossTransition==140)fx(Protocol.Fx.BEAM,arena.x(),arena.y()+30,arena.z(),
                    arena.x(),arena.y(),arena.z(),0xFFE7FF,60,"roof_core");
            if(bossTransition==60)fx(Protocol.Fx.DEBRIS,boss.getX(),boss.getY()+2,boss.getZ(),1,0,0,0xFFFFCC,60,"armor");
            if(bossTransition==1)boss.cast(0,0);
            if(bossTransition==1)fx(Protocol.Fx.SPAWN,boss.getX(),boss.getY()+3,boss.getZ(),1,0,0,0xFFFFFF,40,"last_seal_ready");
            face(boss,arena.x(),arena.z());
            return;
        }
        var phaseNow=BossPhase.values()[Math.clamp(BossPhasePolicy.phaseFor(boss.getHealth(),boss.getMaxHealth()).rank(),boss.phase(),Math.min(3,boss.phase()+1))];
        if(phaseNow.rank()>boss.phase()){
            boss.phase(phaseNow.rank());
            if(boss.phase()>=2)startCrown(world);
            me.copimine.fabric.PublicFeed.publishEvent("event.boss.phase.changed",Map.of(
                    "phase",phaseNow.name(),"health",boss.getHealth(),"generation",generation));
            playMusic(bossMusic(phaseNow));
            if(phaseNow==BossPhase.LAST_SEAL){
                bossTransition=240;
                lastSeal.cleanup();
                nextRoot=tick+bossTransition;
                rootGraceUntil=tick;pendingRoot=null;
                fx(Protocol.Fx.CINEMATIC,arena.x(),arena.y()+2,arena.z(),12,0,0,0xFFFFFF,240,"last_seal_reveal");
            } else bossTransition=80;
            if(boss.phase()>=2 && !raiseVault(world,boss.phase(),bossTransition))return;
            if(phaseNow==BossPhase.OVERLOAD)for(int i=0;i<6;i++){
                double a=Math.PI*2*i/6;fx(Protocol.Fx.GEYSER,arena.x()+Math.cos(a)*arena.radius()*.45,arena.y(),
                        arena.z()+Math.sin(a)*arena.radius()*.45,1.2,5,0,0xFF7A32,70,"inferno");
            }
            if(phaseNow==BossPhase.OVERLOAD && !state.bossRepelDone){
                state.bossPhase=boss.phase();state.bossHealth=boss.getHealth();
                applyBossRepel(world,boss);
                if(phase==EventPhase.RECOVERY_REQUIRED)return;
            }
            var cinematic=BossPhaseTransitionCinematicPolicy.forPhase(phaseNow);
            fx(Protocol.Fx.CINEMATIC,boss.getX(),boss.getY(),boss.getZ(),
                    cinematic.durationMillis()/1000.0,0,0,cinematic.rgb(),(int)(cinematic.durationMillis()/50),cinematic.poseAnimation());
            announce(cinematic.title());
            sound(boss.getX(),boss.getY(),boss.getZ(),SoundEvents.WARDEN_ROAR,1.6f,.6f);
            director.enter(boss.phase(),tick,bossTransition);
            boss.cast(12,bossTransition);
            rings.clear();
            fx(Protocol.Fx.ARC,boss.getX(),boss.getY(),boss.getZ(),0,0,0,0,0,"guardian_clear");
            for(var e:eventEntities(world))if(e instanceof Fireball)e.discard();
            state.bossPhase=boss.phase();state.bossHealth=boss.getHealth();
            save();broadcastState(true);
            return;
        }
        if(boss.phase()==3){
            if(tick%20==0)applyBossDestruction(world,boss);
            if(phase!=EventPhase.BOSS_ACTIVE)return;
            tendRoots(world);
            if(phase!=EventPhase.BOSS_ACTIVE)return;
            long recovery=rootGraceUntil-tick-(ROOT_GRACE_TICKS-ROOT_STAGGER);
            if(recovery>0 && !lastSeal.active() && director.active()==null){
                holdBoss(boss);
                if(boss.cast()!=18)boss.cast(18,(int)recovery);
                return;
            }
            if(boss.cast()==18)boss.cast(0,0);
        }
        var cast=director.active();
        if(cast!=null){
            if(cast.left(tick)<=0){
                boss.cast(0,0);director.recover(tick);return;
            }
            // A committed physical frame does not follow a target or vanish when
            // that target ducks out. Others may still enter the warned volume.
            holdBoss(boss);
            strikes.faceLocked(boss);
            castBossAbility(world,boss,cast);
            return;
        }
        if(boss.phase()==3 && (lastSeal.active() || (tick>=lashReady-28 && pendingRoot==null
                && rootGraceUntil-tick<=ROOT_GRACE_TICKS-108)) && lastSeal.tick(world,boss))return;
        var target=selectTarget(boss);
        if(target==null){move(boss,arena.x(),arena.y(),arena.z(),.1);return;}
        face(boss,target.getX(),target.getZ());
        if(!boss.hasLineOfSight(target)){
            if(tick%10==0)boss.getNavigation().moveTo(target,1.1);
            return;
        }
        if(tick<lashReady-28){approach(boss,target);return;}
        var start=director.begin(tick,target.getUUID(),target.getX(),target.getY()+1,target.getZ(),
                Math.sqrt(boss.distanceToSqr(target)),(int)bossPlayers().stream().filter(p->p.distanceToSqr(boss)<36).count());
        if(start!=null){

            holdBoss(boss);
            boss.cast(start.skill().id,start.skill().ticks);
            strikes.lock(boss,start,arena);
            if(start.skill().physical())return;
            sound(boss.getX(),boss.getY(),boss.getZ(),SoundEvents.WARDEN_SONIC_CHARGE,1.3f,.8f);
            return;
        }
        approach(boss,target);
    }
    void holdBoss(Guardian boss){
        boss.getNavigation().stop();
        boss.getMoveControl().setWantedPosition(boss.getX(),boss.getY(),boss.getZ(),0);
        // Keep vanilla gravity and terrain collision, but no residual stride
        // or player knockback across a telegraph anchored to this frame.
        boss.setDeltaMovement(0,boss.getDeltaMovement().y,0);
        boss.setSpeed(0);
    }
    private final GuardianStrikes strikes=new GuardianStrikes(this);
    private void strikeLine(ServerLevel world,Mob source,Vec3 start,Vec3 end,double radius,double amount,int color){
        var clip=world.clip(new net.minecraft.world.level.ClipContext(start,end,
            net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,source));
        var stop=clip.getLocation();
        var axis=stop.subtract(start);
        if(axis.lengthSqr()<.001)return;
        for(var id:rosterPlayers()){
            var p=player(id);
            var rel=p.position().add(0,1,0).subtract(start);
            double t=rel.dot(axis)/axis.lengthSqr();
            if(t>=0 && t<=1 && rel.subtract(axis.scale(t)).lengthSqr()<=radius*radius
                    && bossClear(source,start,p.position().add(0,1,0)))
                damage(p,source,amount);
        }
        fx(Protocol.Fx.BEAM,start.x,start.y,start.z,stop.x,stop.y,stop.z,color,14,"impact_guardian_beam");
        fx(Protocol.Fx.DEBRIS,stop.x,stop.y,stop.z,0,0,0,color,17,"impact");
    }
    private void castBossAbility(ServerLevel world,Guardian boss,GuardianDirector.Cast cast){
        int left=cast.left(tick);
        var aim=new Vec3(cast.x(),cast.y(),cast.z());
        var frame=strikes.origin();
        var muzzle=strikes.muzzle();
        switch(cast.skill()){
            case BEAM->{
                if(left==cast.skill().ticks-cast.skill().impact){
                    var origin=muzzle;
                    var end=origin.add(aim.subtract(origin).normalize().scale(Math.min(64,arena.radius()*1.5)));
                    strikeLine(world,boss,origin,end,1.45,14,0xC7B3FF);
                    sound(origin.x,origin.y,origin.z,SoundEvents.WARDEN_SONIC_BOOM,1.4f,.55f);
                }
            }
            case SLAM->{ // ground slam
                if(left==cast.skill().ticks-cast.skill().impact){
                    rings.add(new Ring(frame.x,frame.y,frame.z,tick,40,14,10,new HashSet<>()));
                    fx(Protocol.Fx.RING,frame.x,frame.y+.12,frame.z,14,0,0,0xFF9A55,40,"slam");
                    sound(boss.getX(),boss.getY(),boss.getZ(),SoundEvents.GENERIC_EXPLODE.value(),1.5f,.6f);
                }
            }
            case FAN,CHEST->{
                if(left==cast.skill().ticks-cast.skill().impact){
                    for(var direction:strikes.shots()){
                        var shot=spawn(world,RiftMobs.FIREBALL,muzzle.x,muzzle.y,muzzle.z);
                        if(shot==null)continue;
                        shot.fire(boss.getId(),-1,0);shot.birth=tick;shot.straight=true;
                        shot.setDeltaMovement(direction);
                    }
                    boolean fan=cast.skill()==GuardianDirector.Skill.FAN;
                    fx(Protocol.Fx.DEBRIS,muzzle.x,muzzle.y,muzzle.z,0,0,0,fan?0xD5A9F6:0xEADDFF,12,
                            fan?"guardian_fan_release":"guardian_chest_release");
                    sound(muzzle.x,muzzle.y,muzzle.z,fan?SoundEvents.ARROW_SHOOT:SoundEvents.WARDEN_SONIC_BOOM,
                            fan?1.05f:1.2f,fan?.78f:.85f);
                }
            }
            case FURNACE->strikes.resolve(boss,cast,tick);
            case SWIPE,CLEAVE,CRUSH,SHOVE->strikes.resolve(boss,cast,tick);
        }
    }
    private void applyBossRepel(ServerLevel world,RiftMobs.Guardian boss){
        state.bossRepelDone=true;
        if(!save()){state.bossRepelDone=false;return;}
        for(var p:bossPlayers()){
            var dir=p.position().subtract(boss.position()).multiply(1,0,1);
            if(dir.lengthSqr()<.01)dir=new Vec3(1,0,0);
            dir=dir.normalize();
            var impulse=dir.scale(BossRepelPolicy.IMPULSE).add(0,BossRepelPolicy.LIFT,0);
            var landing=p.position().add(impulse.multiply(5,1,5));
            var body=p.getBoundingBox();
            if(arena.distanceSqr(landing.x,landing.z)<Math.pow(arena.radius()-2,2)
                    && world.noCollision(p,body.expandTowards(impulse))
                    && !world.noCollision(null,body.move(impulse.x*5,0,impulse.z*5).expandTowards(0,-2,0))){
                p.setDeltaMovement(impulse);p.syncVelocity=true;
            }
            p.addEffect(new MobEffectInstance(MobEffects.DARKNESS,BossRepelPolicy.DARKNESS_TICKS,0,false,false));
            p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,BossRepelPolicy.SLOWNESS_TICKS,
                    BossRepelPolicy.SLOWNESS_AMPLIFIER,false,false));
        }
        fx(Protocol.Fx.RING,boss.getX(),boss.getY()+1,boss.getZ(),24,0,0,0xBF65FF,30,"repel");
        fx(Protocol.Fx.SHAKE,boss.getX(),boss.getY(),boss.getZ(),1,0,0,0xFFFFFF,50,"repel");
        sound(boss.getX(),boss.getY(),boss.getZ(),SoundEvents.WARDEN_ROAR,1.8f,.45f);
        announce("Страж высвобождает силу Разлома.");
        save();
    }
    private void applyBossDestruction(ServerLevel world,RiftMobs.Guardian boss){
        if(state==null)return;
        double fraction=boss.getHealth()/Math.max(1,boss.getMaxHealth());
        if(!state.bossDestruction20 && fraction<=.20){
            if(!fracture(world,12,true))return;
            state.bossDestruction20=true;
            fx(Protocol.Fx.DEBRIS,arena.x(),arena.y()+2,arena.z(),8,0,0,0xFFFFFF,50,"destruction_20");
            fx(Protocol.Fx.SHAKE,arena.x(),arena.y(),arena.z(),1,0,0,0x9B5EFF,60,"destruction_20");
            announce("Печать трескается: 20%.");
            save();
        }
        if(!state.bossDestruction10 && fraction<=.10){
            if(!fracture(world,16,true))return;
            state.bossDestruction10=true;
            fx(Protocol.Fx.DEBRIS,arena.x(),arena.y()+2,arena.z(),12,0,0,0xFFFFFF,60,"destruction_10");
            announce("Печать рассыпается: 10%.");
            save();
        }
    }
    public boolean collapse(Guardian candidate,ServerPlayer attacker){
        if(phase!=EventPhase.BOSS_ACTIVE || !candidate.getUUID().equals(bossId) || candidate.phase()!=3
                || director.transition(tick)>0 || !participant(attacker) || !attacker.isAlive() || attacker.isSpectator())return false;
        candidate.setHealth(1);
        state.defeated=true;state.bossHealth=0;
        bossDefeated(level());
        return true;
    }
    private void bossDefeated(ServerLevel world){
        if(phase==EventPhase.BOSS_FINISH)return;
        state.defeated=true;
        phase=EventPhase.BOSS_FINISH;phaseTicks=400;
        if(!save()){haltGuardianHazards();return;}
        var boss=bossEntity();
        if(boss!=null){boss.getNavigation().stop();boss.setNoAi(true);boss.setPermanentlyInvulnerable(true);
            boss.setDeltaMovement(Vec3.ZERO);}
        director.enter(0,tick,0);
        haltGuardianHazards();
        if(boss!=null)boss.cast(me.copimine.fabric.Protocol.DEATH_CAST,400);
        playMusic(RiftSounds.BOSS_FINISH);
        fx(Protocol.Fx.CINEMATIC,arena.x(),arena.y()+2,arena.z(),14,0,0,0xFFFFFF,400,"guardian_death");
        fx(Protocol.Fx.SHAKE,boss==null?arena.x():boss.getX(),boss==null?arena.y():boss.getY(),
                boss==null?arena.z():boss.getZ(),1,0,0,0xFFFFFF,80,"guardian_death");
        announce("Страж Разлома повержен. Последняя Печать гаснет.");
        save();broadcastState(true);
    }
    private void tickBossFinish(ServerLevel world){
        var boss=bossEntity();
        if(boss!=null){
            boss.getNavigation().stop();
            if(phaseTicks==300)fx(Protocol.Fx.DEBRIS,boss.getX(),boss.getY()+2,boss.getZ(),
                    8,0,0,0xFFFFFF,50,"guardian_death_armor");
            if(phaseTicks==200)fx(Protocol.Fx.SHAKE,arena.x(),arena.y(),arena.z(),
                    1,0,0,0x9B5EFF,60,"guardian_death_core");
            if(phaseTicks==100)fx(Protocol.Fx.BEAM,arena.x(),arena.y()+30,arena.z(),
                    arena.x(),arena.y()+1,arena.z(),0xFFFFFF,40,"guardian_death_soul");
        }
        if(phaseTicks<=0 && state!=null)finishVictory(world);
    }
    private void finishVictory(ServerLevel world){
        if(!state.official || state.roster.isEmpty()){
            if(!cleanup(true))return;
            stopMusic();
            phase=EventPhase.UNCONFIGURED;
            save();
            broadcastReset();
            announce("Тренировка завершена. Награды и открытие Энда отключены.");
            return;
        }
        phase=EventPhase.VICTORY_PROCESSING;
        if(!save() || !restoreArena(world))return;
        journal=new BlockJournal(journalFile);
        var bundle=List.of(new PendingRewards.Stack("NETHERITE_SCRAP",4),
                new PendingRewards.Stack("DIAMOND",16),new PendingRewards.Stack("EMERALD",24),
                new PendingRewards.Stack("SEAL",1));
        for(var id:state.roster){
            if(!queueReward(id,state.generation+":"+id+":boss",bundle,250)){
                recovery("Не удалось сохранить награды за Стража.");return;
            }
        }
        try{
            buildMonument(world);
            Files.deleteIfExists(journalFile);
            WorldModule.openEnd(server);
        }catch(IOException | java.io.UncheckedIOException e){
            e.printStackTrace();recovery("Не удалось завершить открытие Энда.");return;
        }
        int statueIndex=0;
        for(var id:state.roster){
            var p=player(id);if(p==null)continue;
            var pos=BlockPos.containing(arena.x()-3+statueIndex++*2,arena.y(),arena.z()+4);
            String ownerTag="copimine.winner."+id;
            if(eventEntities(world).stream().anyMatch(entity->entity instanceof Statue
                    && entity.entityTags().contains("copimine.gen."+generation)
                    && entity.entityTags().contains(ownerTag))) continue;
            var statue=spawn(world,RiftMobs.STATUE,pos.getX()+.5,ground(world,pos.getX()+.5,pos.getZ()+.5,arena.y()),pos.getZ()+.5);
            if(statue!=null){statue.bind(generation,9,0);statue.owner(p.getId());statue.addTag(ownerTag);
                statue.setCustomName(Component.literal(p.getName().getString()));statue.setCustomNameVisible(true);}
        }
        journal=null;
        if(!cleanup(true))return;
        phase=EventPhase.UNLOCKED;state.phase=phase.name();state.progress=state.target;
        if(!save())return;
        playMusic(RiftSounds.VICTORY);
        broadcastState(true);
        announce("Энд открыт. Победители увековечены у монумента.");
        me.copimine.fabric.PublicFeed.publishEvent("event.completed",Map.of(
                "generation",state.generation,"wave",state.wave));
        me.copimine.fabric.PublicFeed.publish("event/leaderboard",
                state.roster.stream().map(id->Map.of("uuid",id.toString(),
                        "name",player(id)==null?id.toString():player(id).getName().getString())).toList());
    }
    private void buildMonument(ServerLevel world) throws IOException {
        var c=arena.core();
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++)for(int dy=0;dy<3;dy++){
            var pos=c.offset(dx,dy,dz);
            if(world.getBlockState(pos).isAir()){
                var block=dy==2?Blocks.CRYING_OBSIDIAN:Blocks.POLISHED_BLACKSTONE_BRICKS;
                journal.place(world,pos,block.defaultBlockState());
            }
        }
        for(int i=0;i<Math.min(6,state.roster.size());i++){
            var pos=c.offset(-4+i*2,0,4);
            if(world.getBlockState(pos).isAir())journal.place(world,pos,Blocks.POLISHED_BLACKSTONE.defaultBlockState());
            if(world.getBlockState(pos.above()).isAir())journal.place(world,pos.above(),Blocks.TINTED_GLASS.defaultBlockState());
        }
        journal.save();
    }

    // ------------------------------------------------------------------ shared ticking
    private void tickRings(ServerLevel world){
        var it=rings.iterator();
        while(it.hasNext()){
            var r=it.next();int age=(int)(tick-r.start);
            if(age<0||age>r.ticks){it.remove();continue;}
            double radius=r.radius()*Math.min(1,age/(double)r.ticks());
            for(var id:rosterPlayers()){
                var p=player(id);if(p==null||p.level()!=world)continue;
                double d=Math.hypot(p.getX()-r.x,p.getZ()-r.z);
                var boss=bossEntity();
                if(boss!=null && Math.abs(p.getY()-r.y)<.85 && d<=radius+.6 && d>=radius-1.2
                        && !r.hit.contains(id) && bossClear(boss,new Vec3(r.x,r.y+.45,r.z),p.position().add(0,.45,0))
                        && damage(p,boss,r.damage()))r.hit.add(id);
            }
        }
    }
    public void tickActor(RiftMobs.Actor actor){
        if(actor instanceof Tentacle arm){tickArm(arm);return;}
        if(actor instanceof Echo echo && echo.duel!=null && trialActive(echo)){
            var p=player(echo.duel.owner());
            echo.duel.tick(echo,p!=null && participant(p) && !p.hasDisconnected()?p:null);
        }
    }
    public TrialTelegraph echoBurst(Echo echo,ServerPlayer owner){
        return beginTrialBurst(echo,owner,owner.position(),36);
    }
    public boolean echoBurstTick(Echo echo,ServerPlayer owner,TrialTelegraph cast){
        freezeTrial(echo,cast.to());
        if(tick<cast.due())return false;
        finishTrialBurst(echo,owner,cast);
        return true;
    }
    public void echoStrikePrepare(Echo echo,ServerPlayer owner,Vec3 origin,Vec3 aim,int duration){
        freezeTrial(echo,aim);
        fxTo(owner,Protocol.Fx.ARC,origin.x,origin.y+.09,origin.z,2.85,
                Math.atan2(aim.z-origin.z,aim.x-origin.x),Math.acos(.5),0xCF9CFE,duration,"trial_warning");
        sound(origin.x,origin.y,origin.z,SoundEvents.AMETHYST_BLOCK_CHIME,.53f,.73f);
    }
    public void echoStrikeContact(Echo echo,ServerPlayer owner,Vec3 origin,Vec3 aim,double damage){
        if(!trialActive(echo) || !participant(owner) || !owner.isAlive() || owner.hasDisconnected()
                || !echo.duel.owner().equals(owner.getUUID()) || echo.position().distanceToSqr(origin)>1.25
                || !echo.hasLineOfSight(owner) || !TrialTelegraph.inArc(origin.add(0,.9,0),aim,owner.position().add(0,.9,0),2.85,.5))return;
        trialHit(owner,echo,damage,.38,origin);
    }

    private boolean activeArm(Tentacle arm){
        var boss=bossEntity();
        return phase==EventPhase.BOSS_ACTIVE && director.transition(tick)==0 && boss!=null && boss.phase()==3
            && arm.isAlive() && arm.generation()==generation && guards.contains(arm.getUUID());
    }
    public boolean canSever(Tentacle arm,ServerPlayer p){
        return (activeArm(arm)||lastSeal.gripping(arm)) && participant(p) && p.isAlive() && !p.isSpectator()
            && bossClear(arm,arm.position().add(0,1.0,0),p.getEyePosition()) && phase==EventPhase.BOSS_ACTIVE;
    }
    private void tickArm(Tentacle arm){
        if(arm.role()!=24 || !activeArm(arm))return;
        arm.setDeltaMovement(Vec3.ZERO);
        if(arm.pending){
            if(arm.elapsed()<24)return;
            arm.pending=false;
            var origin=arm.position();
            var reach=new Vec3(arm.dx(),0,arm.dz());
            var tip=origin.add(reach);
            for(var id:rosterPlayers()){
                var p=player(id);
                var rel=p.position().subtract(origin);
                double along=Math.clamp(rel.dot(reach)/Math.max(.001,reach.lengthSqr()),0,1);
                if(rel.subtract(reach.scale(along)).horizontalDistanceSqr()<2.25
                        && Math.abs(rel.y)<1.1 && bossClear(arm,origin.add(0,.65,0),p.position().add(0,.65,0))){
                    if(damage(p,arm,8)){p.push(0,.35,0);p.syncVelocity=true;}
                }
            }
            fx(Protocol.Fx.DEBRIS,tip.x,tip.y+.3,tip.z,0,0,0,0xB680FF,16,"lash");
            sound(tip.x,tip.y,tip.z,SoundEvents.ANVIL_LAND,.8f,.55f);
        }else if(tick>=arm.nextStrike && tick>=lashReady && !lastSeal.active() && director.active()==null){
            arm.nextStrike=tick+19;
            var p=nearest((ServerLevel)arm.level(),arm.getX(),arm.getY(),arm.getZ());
            if(p==null || arm.distanceToSqr(p)>144 || !arm.hasLineOfSight(p))return;
            arm.setTarget(p);
            var aim=p.position().add(p.getDeltaMovement().multiply(4,0,4)).subtract(arm.position());
            var line=new Vec3(aim.x,0,aim.z).normalize().scale(12);
            var from=arm.position().add(0,.65,0);
            line=arm.level().clip(new net.minecraft.world.level.ClipContext(from,from.add(line),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,arm))
                .getLocation().subtract(from);
            if(line.horizontalDistanceSqr()<1)return;
            lashReady=tick+58;
            arm.prime(line.x,line.z);arm.nextStrike=tick+116+arm.variant()*3;
            fx(Protocol.Fx.BEAM,from.x,from.y,from.z,from.x+line.x,from.y,from.z+line.z,0xAA70D2,24,"guardian_root_lash_warning");
            sound(arm.getX(),arm.getY(),arm.getZ(),SoundEvents.WARDEN_AMBIENT,.8f,1.3f);
        }
    }
    public boolean trialHurtAllowed(Mob mob,net.minecraft.world.damagesource.DamageSource source){
        if(!mob.entityTags().contains("copimine.event"))return true;
        return trialActive(mob) && source.getEntity() instanceof ServerPlayer player && !player.isSpectator()
            && player.isAlive() && !player.hasDisconnected() && participant(player)
            && (source.getDirectEntity()!=player || mob.hasLineOfSight(player));
    }
    public boolean trialArrowAllowed(Arrow arrow,ServerPlayer player,boolean echo){
        if(!player.isAlive() || player.hasDisconnected() || player.isSpectator() || !participant(player)
                || tick>=trialArrows.getOrDefault(arrow.getUUID(),0L)
                || !arrow.entityTags().contains("copimine.gen."+generation)
                || !(arrow.getOwner() instanceof Mob owner) || !trialActive(owner))return false;
        if(!echo)return owner instanceof Marksman;
        return owner instanceof Echo echoOwner && echoOwner.duel!=null && echoOwner.duel.owner().equals(player.getUUID());
    }
    private boolean trialActive(LivingEntity e){
        return phase==EventPhase.WAVE_7 && e.isAlive() && e.level()==level() && trials.contains(e.getUUID())
            && e.entityTags().contains("copimine.gen."+generation);
    }
    public void tickStructure(Structure structure){
        if(structure instanceof RiftMobs.Seal && (!phase.name().startsWith("INTERMISSION_")
            || structure.generation()!=generation))structure.discard();
    }
    public void tickHarbinger(Harbinger h){
        if(phase!=EventPhase.WAVE_6 || siege==null || !siege.owns(h) || !h.isAlive())return;
        siege.tickSentinel(h,nearest((ServerLevel)h.level(),h.getX(),h.getY(),h.getZ()));
    }
    private void volley(Mob shooter,ServerPlayer target,int count,double spread,double speed){
        var world=(ServerLevel)shooter.level();
        var origin=shooter.getEyePosition();
        var delta=target.position().add(0,1,0).subtract(origin);
        double flight=Math.min(24,delta.length()/speed);
        var aim=delta.add(target.getDeltaMovement().scale(flight*.55)).add(0,.025*flight*flight,0).normalize();
        for(int i=0;i<count;i++){
            var arrow=new Arrow(world,shooter,new ItemStack(Items.ARROW),new ItemStack(Items.BOW));
            arrow.setPos(origin);arrow.setOwner(shooter);
            arrow.setDeltaMovement(aim.yRot((float)((i-count/2)*spread)).scale(speed));
            arrow.addTag("copimine.event");arrow.addTag("copimine.gen."+generation);
            world.addFreshEntity(arrow);
        }
        sound(origin.x,origin.y,origin.z,SoundEvents.SKELETON_SHOOT,1.3f,count>1?.75f:1.15f);
    }
    private void dropItem(ServerPlayer p,ItemStack stack){
        if(p.getInventory().add(stack))return;
        if(p.level()!=null){
            var drop=new ItemEntity(p.level(),p.getX(),p.getY()+.5,p.getZ(),stack);
            drop.setNoPickUpDelay();
            drop.setTarget(p.getUUID());
            p.level().addFreshEntity(drop);
        }
    }
    /** Reserve before granting. Leave uncertain grants in the review queue. */
    public void deliverPending(ServerPlayer p){
        if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(p))return;
        if(pendingRewards==null)return;
        var entries=pendingRewards.forPlayer(p.getUUID());
        if(entries.isEmpty())return;
        int delivered=0;
        for(var entry:entries){
            if(pendingRewards.needsReview(entry.key())){
                p.sendSystemMessage(Component.literal("Отложенная награда Разлома ожидает ручной проверки."));
                continue;
            }
            List<ItemStack> stacks=new ArrayList<>();
            boolean complete=true,bankUnavailable=false;
            for(var pending:entry.stacks()){
                if("AR".equals(pending.material())){
                    var note=me.copimine.fabric.economy.ArNote.mint(pending.count());
                    if(note.isEmpty()){bankUnavailable=true;break;}
                    stacks.add(note);
                    continue;
                }
                if("SEAL".equals(pending.material())){
                    var seal=new ItemStack(me.copimine.fabric.items.EventItems.SEAL,pending.count());
                    seal.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                            Component.literal("Печать Разлома"));
                    stacks.add(seal);
                    continue;
                }
                var item=itemFor(pending.material());
                if(item==null){complete=false;break;}
                stacks.add(new ItemStack(item,pending.count()));
            }
            if(bankUnavailable)continue;
            if(!complete){
                p.sendSystemMessage(Component.literal("Отложенная награда Разлома ожидает ручной проверки."));
                continue;
            }
            try{
                if(!ledger.paid(entry.key()))ledger.commit(entry.key());
                if(!pendingRewards.reserve(entry.key()))continue;
                for(var stack:stacks)dropItem(p,stack);
                if(pendingRewards.complete(entry.key()))delivered++;
            }catch(IOException e){e.printStackTrace();}
        }
        if(delivered>0){
            p.sendSystemMessage(Component.literal("Получено отложенных наград Разлома: "+delivered+"."));
            p.sendSystemMessage(Component.literal("Награда Разлома получена."));
        }
    }
}
