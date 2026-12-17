package me.copimine.fabric.event;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import me.copimine.endevent.domain.*;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.RiftSounds;
import me.copimine.fabric.RamMotion;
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
    private long nextBroadcast;
    private RewardLedger ledger;
    private BlockJournal journal;

    private UUID coreId,ramId,bossId;
    private final List<UUID> portals=new ArrayList<>();
    private final List<UUID> obelisks=new ArrayList<>();
    private final List<UUID> trials=new ArrayList<>();
    private final List<UUID> guards=new ArrayList<>();
    private final List<Front> fronts=new ArrayList<>();
    private final List<Ring> rings=new ArrayList<>();
    private final List<Pillar> pillars=new ArrayList<>();
    private final Set<String> contacted=new HashSet<>();
    private int waveTwoSub,waveTwoDelay,waveFiveCycle,waveFiveTicks;
    private boolean waveFiveFog;
    private double safeX,safeZ,safeHalf;
    private int waveSevenTrial;
    private int runeHold;
    private int bossCastEnd;
    private long bossNextCast;
    private int bossTransition;
    private int bossCast;
    private int bossPlayers=1;
    private boolean bossFinale;
    private net.minecraft.sounds.SoundEvent currentMusic;

    private record Front(int beat,double x,double z,long start,double damage){}
    private record Ring(double x,double y,double z,long start,int ticks,double radius,double damage,
                        int color,boolean finale){}
    private record Pillar(double x,double z,float height,int hits,int max){}

    private RiftService(){}

    public Path dir(){return dir;}
    public EventPhase phase(){return phase;}
    public int wave(){return state==null?0:state.wave;}
    public ArenaConfig arena(){return arena;}
    public RunState state(){return state;}
    public boolean active(){return state!=null && state.active() && level()!=null;}

    public void attach(MinecraftServer server){
        this.server=server;
        this.journal=null;
        coreId=null;ramId=null;bossId=null;
        portals.clear();obelisks.clear();trials.clear();guards.clear();fronts.clear();rings.clear();pillars.clear();
        currentMusic=null;
        try {
            ledger=new RewardLedger(rewardsFile);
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
            e.printStackTrace();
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
    private void save(){
        if(state==null) return;
        state.phase=phase.name();
        try{state.save(runFile);}catch(IOException e){e.printStackTrace();}
    }

    // ---------------------------------------------------------------- commands

    public int setArena(ServerPlayer player,int radius){
        if(active()) return fail(player,"Арена заморожена активной попыткой");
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
        if(active())return 0;
        try{
            arena=new ArenaConfig(world.dimension().identifier().toString(),x,y,z,radius,x+8,y,z);
            arena.save(arenaFile);
            return 1;
        }catch(IOException e){return 0;}
    }
    public int startEmpty(MinecraftServer server){
        if(active()) return 0;
        if(arena==null||level()==null) return 0;
        generation=System.currentTimeMillis();
        state=RunState.fresh(generation,List.of());
        state.wave=1;state.progress=0;state.target=targetFor(1);
        phase=EventPhase.WAVE_1;phaseTicks=0;tick=0;waveInit=false;contacted.clear();
        journal=new BlockJournal(journalFile);
        try{journal.save();}catch(IOException ignored){}
        playMusic(RiftSounds.WAVE_1);save();broadcastState(true);
        return 1;
    }
    public int start(ServerPlayer player){
        if(active()) return fail(player,"Попытка уже идёт: "+phase+" "+wave()+"/7");
        if(arena==null) return fail(player,"Сначала /cmrift arena set <радиус>");
        var world=level();
        if(world==null) return fail(player,"Мир арены не загружен");
        var roster=new ArrayList<UUID>();
        for(var p:world.getPlayers(p->p.isAlive()&&!p.isSpectator()
                && arena.distanceSqr(p.getX(),p.getZ())<=arena.radius()*arena.radius()))
            roster.add(p.getUUID());
        if(roster.isEmpty()) roster.add(player.getUUID());
        generation=System.currentTimeMillis();
        if(generation<=0) generation=1;
        state=RunState.fresh(generation,roster);
        state.wave=1;state.progress=0;state.target=EndRiftObjective.REQUIRED_CARRIER_DELIVERIES;
        phase=EventPhase.WAVE_1;phaseTicks=0;tick=0;waveInit=false;contacted.clear();
        playMusic(RiftSounds.WAVE_1);
        journal=new BlockJournal(journalFile);
        try{journal.save();}catch(IOException ignored){}
        save();
        broadcastState(true);
        player.sendSystemMessage(Component.literal("Разлом открыт. Волна 1: несите заряды к ядру."));
        return 1;
    }
    public int stop(ServerPlayer player){
        cleanup(true);
        phase=EventPhase.UNCONFIGURED;
        state=null;
        stopMusic();
        try{Files.deleteIfExists(runFile);}catch(IOException ignored){}
        broadcastReset();
        player.sendSystemMessage(Component.literal("Ивент остановлен, арена очищена."));
        return 1;
    }
    public int resume(ServerPlayer player){
        if(state==null||state.phase.equals("UNCONFIGURED")) return fail(player,"Нет сохранённой попытки");
        if(phase!=EventPhase.RECOVERY_REQUIRED) return fail(player,"Попытка уже активна");
        cleanup(false);
        phase=phaseForWave(Math.max(1,state.wave));
        phaseTicks=0;
        waveInit=false;
        journal=new BlockJournal(journalFile);
        state.official=true;
        if(state.wave>=8) {
            var world=level();
            if(world!=null){phase=EventPhase.BOSS_ACTIVE;spawnBossPreviewPhase=Math.max(1,Math.min(4,state.bossPhase+1));
                spawnBoss(world);var boss=bossEntity();
                if(boss!=null&&state.bossHealth>0)boss.setHealth((float)state.bossHealth);}
        }
        save();
        broadcastState(true);
        player.sendSystemMessage(Component.literal("Попытка восстановлена: "+phase+" "+state.wave+"/7"));
        return 1;
    }
    public int resumeEmpty(MinecraftServer server){
        if(state==null||phase!=EventPhase.RECOVERY_REQUIRED)return 0;
        cleanup(false);
        phase=phaseForWave(Math.max(1,state.wave));phaseTicks=0;waveInit=false;
        journal=new BlockJournal(journalFile);state.official=true;
        if(state.wave>=8){var world=level();if(world!=null){phase=EventPhase.BOSS_ACTIVE;
            spawnBossPreviewPhase=Math.max(1,Math.min(4,state.bossPhase+1));spawnBoss(world);
            var boss=bossEntity();if(boss!=null&&state.bossHealth>0)boss.setHealth((float)state.bossHealth);}}
        save();broadcastState(true);return 1;
    }
    public int wave(ServerPlayer player,int number){
        if(arena==null) return fail(player,"Сначала задайте арену");
        if(state==null) return start(player);
        if(number<1||number>7) return fail(player,"Волна 1..7");
        cleanup(false);
        state.wave=number;state.progress=0;state.target=targetFor(number);
        phase=phaseForWave(number);phaseTicks=0;waveInit=false;contacted.clear();
        playMusic(waveMusic(number));
        journal=new BlockJournal(journalFile);
        save();broadcastState(true);
        player.sendSystemMessage(Component.literal("Волна "+number+": "+EndRiftObjective.title(number)));
        return 1;
    }
    public int boss(ServerPlayer player,int phaseNo){
        if(arena==null) return fail(player,"Сначала задайте арену");
        if(state==null){
            var r=start(player);
            if(r==0)return 0;
        }
        cleanup(false);
        state.wave=8;state.progress=0;state.target=1;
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
        return text.toString();
    }
    public String performanceLine(){
        var world=level();
        int entities=world==null?0:eventEntities(world).size();
        Runtime runtime=Runtime.getRuntime();
        long used=(runtime.totalMemory()-runtime.freeMemory())/1024/1024;
        return "Фаза "+phase+" • сущностей ивента "+entities+" • фронтов "+fronts.size()
                +" • колец "+rings.size()+" • память "+used+" МБ";
    }

    /**
     * Headless smoke run used on the isolated stand. It exercises the real
     * spawn, tick, cleanup and persistence paths for all seven waves and the
     * boss without a player or a client. It never awards and always cleans up.
     */
    public int selftest(MinecraftServer server){
        if(state!=null&&state.official)return 0;
        var savedArena=arena;
        var world=server.overworld();
        var spawn=world.getRespawnData().pos();
        if(this.server==null)attach(server);
        try{
            arena=new ArenaConfig(world.dimension().identifier().toString(),
                    spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5,40,
                    spawn.getX()+8.5,spawn.getY(),spawn.getZ()+.5);
            generation=Math.max(1,server.getTickCount());
            phase=EventPhase.UNCONFIGURED;state=null;waveInit=false;
            journal=new BlockJournal(journalFile);
            for(int wave=1;wave<=7;wave++){
                state=RunState.fresh(generation,List.of());
                state.wave=wave;state.progress=0;state.target=targetFor(wave);
                phase=phaseForWave(wave);phaseTicks=0;waveInit=false;contacted.clear();
                for(int i=0;i<30;i++)tick(server);
                cleanup(true);state=null;
            }
            state=RunState.fresh(generation,List.of());
            beginBoss(1);
            for(int i=0;i<30;i++)tick(server);
            spawnBoss(world);
            for(int i=0;i<20;i++)tick(server);
            var statue=spawn(world,RiftMobs.STATUE,spawn.getX()+2.5,spawn.getY(),spawn.getZ()+.5);
            if(statue!=null)statue.discard();
        }catch(RuntimeException e){
            e.printStackTrace();
            cleanup(true);state=null;phase=EventPhase.UNCONFIGURED;
            throw e;
        }
        cleanup(true);state=null;phase=EventPhase.UNCONFIGURED;
        try{Files.deleteIfExists(runFile);Files.deleteIfExists(journalFile);}catch(IOException ignored){}
        arena=savedArena;
        if(arena!=null){try{arena.save(arenaFile);}catch(IOException ignored){}}
        return 1;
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
        if(this.server!=server||state==null) return;
        var world=level();
        if(world==null) return;
        tick++;
        if(phase==EventPhase.RECOVERY_REQUIRED){
            if(tick%20==0) broadcastState(false);
            return;
        }
        if(phase==EventPhase.UNCONFIGURED||phase==EventPhase.UNLOCKED) return;
        if(phaseTicks>0){
            phaseTicks--;
            if(phaseTicks==0) afterIntermission(world);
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
            case BOSS_FINISH->{ if(phaseTicks==0) finishVictory(world); }
            default->{ }
        }
        tickFronts(world);
        tickRings(world);
        if(tick>=nextBroadcast){broadcastState(false);nextBroadcast=tick+10;}
    }

    private void afterIntermission(ServerLevel world){
        if(phase==EventPhase.BOSS_CINEMATIC){phase=EventPhase.BOSS_ACTIVE;spawnBoss(world);save();return;}
        if(phase==EventPhase.PRE_BOSS_COOLDOWN){phase=EventPhase.BOSS_CINEMATIC;phaseTicks=0;spawnBoss(world);return;}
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
        awardWave(world,state.wave);
        cleanupWave(world);
        if(state.wave>=7){
            recoverParty();
            phase=EventPhase.PRE_BOSS_COOLDOWN;
            phaseTicks=800;
            announce("Последний рубеж пройден. Печать Разлома открывается через 40 секунд.");
            save();broadcastState(true);
            return;
        }
        phase=EventPhase.valueOf("INTERMISSION_"+state.wave);
        phaseTicks=0;runeHold=0;
        playMusic(intermissionMusic(state.wave));
        announce("Волна "+state.wave+" завершена. 10 секунд на руны перехода.");
        save();broadcastState(true);
    }

    private void recoverParty(){
        for(var id:state.roster){
            var p=player(id);if(p==null)continue;
            p.setHealth(p.getMaxHealth());
            for(int i=0;i<p.getInventory().getContainerSize();i++)repair(p.getInventory().getItem(i));
            for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,
                    EquipmentSlot.FEET,EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND))
                repair(p.getItemBySlot(slot));
            p.sendSystemMessage(Component.literal("Восстановление после седьмой волны: здоровье и 30% прочности предметов."));
        }
    }
    private static void repair(ItemStack stack){
        if(stack==null||stack.isEmpty()||!stack.isDamaged())return;
        int repair=(int)Math.ceil(stack.getMaxDamage()*0.30);
        stack.setDamageValue(Math.max(0,stack.getDamageValue()-repair));
    }
    private void awardWave(ServerLevel world,int wave){
        int count=Math.max(1,state.roster.size());int index=0;
        for(var id:state.roster){
            var p=player(id);if(p==null){index++;continue;}
            String key=state.generation+":"+id+":wave:"+wave;
            if(ledger!=null&&!ledger.paid(key)){
                try{
                    if(ledger.commit(key)){
                        var bundle=WaveRewardPolicy.bundle(wave,index,count,rewardMap(wave));
                        for(var stack:bundle.stacks()){
                            var item=itemFor(stack.material());
                            if(item==null)continue;
                            var value=new ItemStack(item,stack.amount());
                            if(!p.getInventory().add(value))dropItem(p,value);
                        }
                    }
                }catch(IOException e){e.printStackTrace();}
            }
            index++;
        }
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
    private void cleanupWave(ServerLevel world){
        for(var e:eventEntities(world)) {
            if(e instanceof Guardian) continue;
            e.discard();
        }
        if(state.wave==6&&journal!=null){journal.restore(world);journal=new BlockJournal(journalFile);}
        portals.clear();obelisks.clear();trials.clear();guards.clear();fronts.clear();rings.clear();
    }

    public void cleanup(boolean includingBoss){
        var world=level();
        if(world!=null){
            for(var e:eventEntities(world)){
                if(!includingBoss && (e instanceof Guardian)) continue;
                if(e instanceof Statue) continue;
                e.discard();
            }
            if(journal!=null) journal.restore(world);
            BlockJournal.recoverAir(world,journalFile);
        }
        coreId=ramId=bossId=null;
        portals.clear();obelisks.clear();trials.clear();guards.clear();fronts.clear();rings.clear();pillars.clear();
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
            if(p!=null&&p.isAlive()&&!p.isSpectator()) result.add(id);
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
    private void damage(ServerPlayer p,Entity source,double amount){
        if(p==null||!p.isAlive()) return;
        p.hurtServer((ServerLevel)p.level(),source==null?p.level().damageSources().magic()
                :p.level().damageSources().mobAttack((LivingEntity)source),(float)amount);
    }
    private void move(Mob mob,double x,double y,double z,double speed){
        mob.getMoveControl().setWantedPosition(x,y,z,speed);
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
        if(waveFiveFog) flags|=Protocol.State.FLAG_FOG;
        if(phase==EventPhase.BOSS_CINEMATIC) flags|=Protocol.State.FLAG_CINEMATIC;
        if(state.wave>0&&state.wave<=7) flags|=Protocol.State.FLAG_WAVE;
        var title=boss!=null?BossPhasePolicy.phaseFor(boss.getHealth(),boss.getMaxHealth()).bossBarTitle()
                :state.wave>0?EndRiftObjective.title(state.wave):"Разлом";
        var bossPhase=boss==null?"":BossPhasePolicy.phaseFor(boss.getHealth(),boss.getMaxHealth()).name();
        ServerPlayNetworking.send(p,new Protocol.State(generation,phase.name(),state.wave,title,
                objectiveText(),state.progress,state.target,hp,bossPhase,title,flags,server.getTickCount()));
    }
    private String objectiveText(){
        if(phase.name().startsWith("INTERMISSION"))return "Руны перехода: "+Math.min(10,runeHold/20)+"/10 секунд";
        return switch(state.wave){
            case 1->"Зарядов доставлено: "+state.deliveries+"/3";
            case 2->"Подволн очищено: "+state.progress+"/3";
            case 3->"Порталов закрыто: "+state.progress+"/3";
            case 4->"Обелисков уничтожено: "+state.progress+"/3";
            case 5->"Циклов тумана: "+state.progress+"/5";
            case 6->"Плит брони: "+state.ramPlate+"/7";
            case 7->"Испытаний: "+state.progress+"/4";
            default->phase==EventPhase.BOSS_ACTIVE?"Страж Разлома":"";
        };
    }
    private void broadcastState(boolean force){
        if(server==null||state==null) return;
        for(var p:server.getPlayerList().getPlayers()) state(p,force);
    }
    private void broadcastReset(){
        if(server==null)return;
        var packet=new Protocol.State(0,"UNCONFIGURED",0,"","",0,0,0,"","",0,server.getTickCount());
        var fog=new Protocol.Fog(false,0,0,0,0,0,false);
        for(var p:server.getPlayerList().getPlayers()){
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
            if(p.level()==level()&&ServerPlayNetworking.canSend(p,Protocol.Fx.ID)) ServerPlayNetworking.send(p,packet);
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
    private void tickWave1(ServerLevel world){
        if(!waveInit){waveInit=true;spawnCore(world);spawnCarriers(world,3);}
        if(coreId==null||!(world.getEntity(coreId) instanceof Core)){spawnCore(world);}
        long live=guards.stream().map(world::getEntity).filter(e->e instanceof Carrier c&&c.isAlive()).count();
        if(live==0&&state.deliveries<3){
            if(--waveOneMissing<=0){waveOneMissing=40;spawnCarriers(world,1);}
        }
        for(var id:new ArrayList<>(guards)){
            var e=world.getEntity(id);
            if(!(e instanceof Carrier c)||!c.isAlive()){guards.remove(id);continue;}
            var target=nearest(world,c.getX(),c.getY(),c.getZ());
            var core=world.getEntity(coreId);
            double tx=core==null?arena.coreX():core.getX(),tz=core==null?arena.coreZ():core.getZ();
            if(target!=null){tx=target.getX();tz=target.getZ();}
            move(c,tx,c.getY(),tz,.65);
            if(target!=null&&c.distanceToSqr(target)<6&&tick%25==0)damage(target,c,4);
            if(tick%20==0)world.sendParticles(ParticleTypes.PORTAL,c.getX(),c.getY()+1.5,c.getZ(),3,.3,.6,.3,.02);
        }
    }
    private void spawnCore(ServerLevel world){
        var old=coreId==null?null:world.getEntity(coreId);
        if(old!=null)old.discard();
        var core=spawn(world,RiftMobs.CORE,arena.coreX(),arena.coreY()+1,arena.coreZ());
        if(core!=null){core.setup(generation,3);core.delivered=state.deliveries;coreId=core.getUUID();}
    }
    private void spawnCarriers(ServerLevel world,int count){
        for(int i=0;i<count;i++){
            double a=java.util.concurrent.ThreadLocalRandom.current().nextDouble()*Math.PI*2;
            var at=ring(a,.62+java.util.concurrent.ThreadLocalRandom.current().nextDouble()*.2);
            var c=spawn(world,RiftMobs.CARRIER,at.x,ground(world,at.x,at.z,arena.y()),at.z);
            if(c==null)continue;
            c.bind(generation,1,0);
            c.getAttribute(Attributes.MAX_HEALTH).setBaseValue(132);
            c.setHealth(132);guards.add(c.getUUID());
        }
    }
    public void carrierDied(Carrier carrier){
        if(phase!=EventPhase.WAVE_1||carrier.generation()!=generation)return;
        guards.remove(carrier.getUUID());
        var p=nearest(level(),carrier.getX(),carrier.getY(),carrier.getZ());
        if(p!=null){var stack=new ItemStack(me.copimine.fabric.items.EventItems.CHARGE,1);stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                Component.literal("Заряд Разлома"));if(!p.getInventory().add(stack))dropItem(p,stack);}
        particles(carrier.getX(),carrier.getY()+1,carrier.getZ(),24);
        sound(carrier.getX(),carrier.getY(),carrier.getZ(),SoundEvents.ENDERMAN_DEATH,1,.7f);
    }
    public int deliver(ServerPlayer player){
        if(phase!=EventPhase.WAVE_1||state==null)return 0;
        if(!state.roster.contains(player.getUUID()))return fail(player,"Вы не участник попытки");
        if(!player.getMainHandItem().is(me.copimine.fabric.items.EventItems.CHARGE))return fail(player,"Возьмите заряд Разлома в руку");
        player.getMainHandItem().shrink(1);
        state.deliveries++;state.progress=state.deliveries;
        var core=level().getEntity(coreId);
        if(core instanceof Core c)c.delivered=state.deliveries;
        fx(Protocol.Fx.GEYSER,arena.coreX(),arena.coreY()+1,arena.coreZ(),2,3,0,0xC77DFF,40,"core");
        sound(arena.coreX(),arena.coreY(),arena.coreZ(),SoundEvents.END_PORTAL_SPAWN,1.1f,1.2f);
        announce("Заряд принят ядром: "+state.deliveries+"/3");
        if(state.deliveries>=3)completeWave(level());
        else save();
        return 1;
    }

    // ------------------------------------------------------------------ wave 2
    private void tickWave2(ServerLevel world){
        if(!waveInit){
            waveInit=true;waveTwoSub=Math.min(2,state.progress);spawnWaveTwoGroup(world,waveTwoSub);
        }
        long live=guards.stream().map(world::getEntity).filter(e->e instanceof Riftling r&&r.isAlive()).count();
        for(var id:new ArrayList<>(guards)){
            if(!(world.getEntity(id) instanceof Riftling r)||!r.isAlive())guards.remove(id);
            else {
                var target=nearest(world,r.getX(),r.getY(),r.getZ());
                if(target!=null){
                    move(r,target.getX(),target.getY(),target.getZ(),.55);
                    if(r.distanceToSqr(target)<5&&tick%20==0)damage(target,r,4);
                }
            }
        }
        for(var id:rosterPlayers()){
            var p=player(id);if(p!=null&&tick%80==0)
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS,120,0,false,false));
        }
        if(live==0){
            if(waveTwoDelay++>=20){
                waveTwoDelay=0;waveTwoSub++;state.progress=waveTwoSub;
                if(waveTwoSub>=3){completeWave(world);return;}
                spawnWaveTwoGroup(world,waveTwoSub);save();broadcastState(true);
            }
        }
    }
    private void spawnWaveTwoGroup(ServerLevel world,int sub){
        int count=8+sub*2;
        for(int i=0;i<count;i++){
            double a=java.util.concurrent.ThreadLocalRandom.current().nextDouble()*Math.PI*2;
            var at=ring(a,.45+java.util.concurrent.ThreadLocalRandom.current().nextDouble()*.35);
            var type=switch(sub){case 0->RiftMobs.RIFT_ENDER;case 1->RiftMobs.RIFT_SPIDER;default->RiftMobs.RIFT_SKELETON;};
            var r=spawn(world,type,at.x,ground(world,at.x,at.z,arena.y()),at.z);
            if(r==null)continue;
            r.bind(generation,2,sub);r.setHealth(r.getMaxHealth());guards.add(r.getUUID());
        }
        fx(Protocol.Fx.SPAWN,arena.x(),arena.y()+1,arena.z(),count,0,0,0xCB7DFF,40,"wave2");
        sound(arena.x(),arena.y(),arena.z(),SoundEvents.PHANTOM_AMBIENT,1,.6f);
    }

    // ------------------------------------------------------------------ wave 3
    private void tickWave3(ServerLevel world){
        if(!waveInit){
            waveInit=true;
            for(int i=0;i<3;i++){
                var at=ring(Math.PI*2*i/3, .58);
                var portal=spawn(world,RiftMobs.PORTAL,at.x,ground(world,at.x,at.z,arena.y())+2,at.z);
                if(portal!=null){portal.setup(generation,1);portal.index=i;portal.progress=0;portals.add(portal.getUUID());}
            }
        }
        for(int i=0;i<portals.size();i++){
            var id=portals.get(i);var e=world.getEntity(id);
            if(!(e instanceof Portal portal)||!portal.isAlive())continue;
            if(portal.progress>=100)continue;
            boolean occupied=false;
            for(var pid:rosterPlayers()){
                var p=player(pid);
                if(p!=null&&p.level()==world&&p.distanceToSqr(portal.getX(),portal.getY(),portal.getZ())<12){
                    occupied=true;portal.progress=Math.min(100,portal.progress+1);
                    if(portal.progress%10==0)fx(Protocol.Fx.RING,portal.getX(),portal.getY()+1,portal.getZ(),
                            portal.progress/100.0,0,0,0xBF7DFF,14,"portal");
                }
            }
            if(!occupied&&portal.progress>0)portal.progress=Math.max(0,portal.progress-2);
            if(portal.progress>=100){
                portal.discard();state.progress++;fx(Protocol.Fx.GEYSER,portal.getX(),portal.getY(),portal.getZ(),
                        3,5,0,0xF0B3FF,40,"portal_close");
                sound(portal.getX(),portal.getY(),portal.getZ(),SoundEvents.END_PORTAL_SPAWN,1,1.4f);
                if(state.progress>=3){completeWave(world);return;}
                save();broadcastState(true);
            }
            if(tick%100==0&&portal.progress<100){
                long live=world.getEntities((Entity)null,portal.getBoundingBox().inflate(20),x->x instanceof Riftling&&x.isAlive()).size();
                if(live<6){double a=java.util.concurrent.ThreadLocalRandom.current().nextDouble()*Math.PI*2;
                    var r=spawn(world,RiftMobs.RIFT_ENDER,portal.getX()+Math.cos(a)*4,portal.getY()+1,portal.getZ()+Math.sin(a)*4);
                    if(r!=null){r.bind(generation,3,i);guards.add(r.getUUID());}}
            }
        }
        for(var id:new ArrayList<>(guards)){
            if(!(world.getEntity(id) instanceof Riftling r)||!r.isAlive()){guards.remove(id);continue;}
            var target=nearest(world,r.getX(),r.getY(),r.getZ());
            if(target!=null){move(r,target.getX(),target.getY(),target.getZ(),.6);
                if(r.distanceToSqr(target)<5&&tick%20==0)damage(target,r,4);}
        }
    }

    // ------------------------------------------------------------------ wave 4
    private void tickWave4(ServerLevel world){
        if(!waveInit){
            waveInit=true;
            for(int i=0;i<3;i++){
                var at=ring(Math.PI*2*i/3,.62);
                var ob=spawn(world,RiftMobs.OBELISK,at.x,ground(world,at.x,at.z,arena.y())+2.5,at.z);
                if(ob!=null){ob.setup(generation,3);ob.index=i;ob.nextFire=tick+40;obelisks.add(ob.getUUID());}
            }
        }
        for(var id:new ArrayList<>(obelisks)){
            var e=world.getEntity(id);
            if(!(e instanceof Obelisk ob)||!ob.isAlive()){obelisks.remove(id);continue;}
            if(tick>=ob.nextFire){
                ob.nextFire=tick+50+ob.index*7;
                var target=nearest(world,ob.getX(),ob.getY(),ob.getZ());
                if(target!=null){
                    var fb=spawn(world,RiftMobs.FIREBALL,ob.getX(),ob.getY()+2,ob.getZ());
                    if(fb!=null){fb.fire(ob.getId(),target.getId(),0);fb.birth=tick;
                        var d=target.position().add(0,1,0).subtract(fb.position()).normalize().scale(.42);
                        fb.setDeltaMovement(d);fx(Protocol.Fx.PROJECTILE,fb.getX(),fb.getY(),fb.getZ(),ob.getId(),0,0,0xFF9A55,60,"fireball");}
                }
            }
            if(tick%20==0)world.sendParticles(ParticleTypes.END_ROD,ob.getX(),ob.getY()+2,ob.getZ(),2,1.2,2.2,1.2,0);
            if(ob.hp()<=0){ob.discard();state.progress++;fx(Protocol.Fx.DEBRIS,ob.getX(),ob.getY()+2,ob.getZ(),3,0,0,0xFFBB66,50,"obelisk");
                sound(ob.getX(),ob.getY(),ob.getZ(),SoundEvents.ARMOR_STAND_BREAK,1.4f,.8f);
                if(state.progress>=3){completeWave(world);return;}save();broadcastState(true);}
        }
    }
    public void tickFireball(Fireball fb){
        if(phase!=EventPhase.WAVE_4&&phase!=EventPhase.WAVE_6&&phase!=EventPhase.BOSS_ACTIVE){fb.discard();return;}
        if(tick-fb.birth>160){fb.discard();return;}
        var world=level();if(world==null)return;
        fb.setPos(fb.getX()+fb.getDeltaMovement().x,fb.getY()+fb.getDeltaMovement().y,fb.getZ()+fb.getDeltaMovement().z);
        if(!fb.getDeltaMovement().equals(Vec3.ZERO)&&tick%3==0)
            world.sendParticles(ParticleTypes.FLAME,fb.getX(),fb.getY(),fb.getZ(),2,.2,.2,.2,.01);
        if(fb.reflected){
            var ob=world.getEntity(fb.target());
            if(ob instanceof Obelisk o){
                if(fb.distanceToSqr(o)<9){
                    o.hp(o.hp()-1);
                    fx(Protocol.Fx.SLASH,o.getX(),o.getY()+2,o.getZ(),1,0,0,0x9B7CFF,10,"reflect");
                    fb.discard();
                } else {
                    var d=o.position().add(0,2,0).subtract(fb.position()).normalize().scale(.5);
                    fb.setDeltaMovement(d);
                }
            } else fb.discard();
            return;
        }
        var p=world.getEntity(fb.target());
        if(p instanceof ServerPlayer target){
            if(fb.distanceToSqr(target)<2.5){damage(target,fb,8);fb.discard();}
            else {var d=target.position().add(0,1,0).subtract(fb.position()).normalize().scale(.42);fb.setDeltaMovement(d);}
        } else {
            var near=nearest(world,fb.getX(),fb.getY(),fb.getZ());
            if(near!=null&&fb.distanceToSqr(near)<2.5){damage(near,fb,8);fb.discard();}
        }
    }
    public boolean reflectFireball(Fireball fb,net.minecraft.world.damagesource.DamageSource source){
        if(fb.reflected)return false;
        if(!(source.getEntity() instanceof ServerPlayer p))return false;
        if(fb.owner()<0)return false;
        fb.reflected=true;
        fb.reflectedTo(fb.owner());
        fx(Protocol.Fx.SLASH,fb.getX(),fb.getY(),fb.getZ(),1,0,0,0xFFFFFF,8,"deflect");
        sound(fb.getX(),fb.getY(),fb.getZ(),SoundEvents.SHIELD_BLOCK.value(),1,1.4f);
        return true;
    }
    // ------------------------------------------------------------------ wave 5
    private void tickWave5(ServerLevel world){
        if(!waveInit){waveInit=true;waveFiveCycle=Math.min(4,state.progress);waveFiveTicks=0;waveFiveFog=false;}
        waveFiveTicks--;
        if(!waveFiveFog){
            if(waveFiveTicks<=0){waveFiveFog=true;waveFiveTicks=BlackFogTimingPolicy.FOG_SECONDS*20;
                int side=BlackFogSafeZonePolicy.sideForCycleAndPlayers(waveFiveCycle,Math.max(1,rosterPlayers().size()));
                safeHalf=Math.max(4,side/2.0);safeX=arena.x();safeZ=arena.z();
                sendFog(true,360,waveFiveCycle);sound(arena.x(),arena.y(),arena.z(),SoundEvents.WARDEN_AMBIENT,1,.5f);
                for(int i=0;i<5;i++){double a=java.util.concurrent.ThreadLocalRandom.current().nextDouble()*Math.PI*2;var at=ring(a,.5+java.util.concurrent.ThreadLocalRandom.current().nextDouble()*.35);
                    var s=spawn(world,RiftMobs.SHADE,at.x,ground(world,at.x,at.z,arena.y()),at.z);
                    if(s!=null){guards.add(s.getUUID());}}
            }
        } else {
            for(var id:rosterPlayers()){
                var p=player(id);if(p==null||p.level()!=world)continue;
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS,40,0,false,false));
                boolean safe=Math.abs(p.getX()-safeX)<=safeHalf&&Math.abs(p.getZ()-safeZ)<=safeHalf;
                if(!safe&&tick%20==0)damage(p,null,BlackFogDamagePolicy.damageFor(p.getHealth()));
            }
            if(waveFiveTicks<=0){
                waveFiveFog=false;waveFiveTicks=BlackFogTimingPolicy.SAFE_ZONE_SECONDS*20;
                waveFiveCycle++;state.progress=waveFiveCycle;sendFog(false,140,waveFiveCycle);
                broadcastState(true);
                if(waveFiveCycle>=5){sendFog(false,0,5);completeWave(world);return;}
            }
        }
        for(var id:new ArrayList<>(guards)){
            if(!(world.getEntity(id) instanceof Shade s)||!s.isAlive()){guards.remove(id);continue;}
            var target=nearest(world,s.getX(),s.getY(),s.getZ());
            if(target!=null&&s.distanceToSqr(target)<64){move(s,target.getX(),target.getY(),target.getZ(),.45);
                if(s.distanceToSqr(target)<4&&tick%20==0)damage(target,s,3);}
        }
    }
    private void sendFog(boolean active,int ticks,int cycle){
        if(server==null)return;
        var packet=new Protocol.Fog(active,safeX,safeZ,safeHalf,cycle,ticks,true);
        for(var p:server.getPlayerList().getPlayers())
            if(ServerPlayNetworking.canSend(p,Protocol.Fog.ID))ServerPlayNetworking.send(p,packet);
    }

    // ------------------------------------------------------------------ wave 6
    private void tickWave6(ServerLevel world){
        if(!waveInit){waveInit=true;buildSiege(world);spawnRam(world);}
        var ram=ramEntity(world);
        if(ram==null){
            if(ramId!=null){ramId=null;state.progress=7;completeWave(world);return;}
            if(tick%40==0)spawnRam(world);
            return;
        }
        boolean charging=ram.mode()==1;
        var target=nearest(world,ram.getX(),ram.getY(),ram.getZ());
        if(!charging&&target!=null){
            move(ram,target.getX(),target.getY(),target.getZ(),.32);
            if(tick%160==0&&ram.distanceTo(target)<28){
                ram.mode(1);ram.form(1);ram.stopStomp();
                var dir=target.position().subtract(ram.position()).multiply(1,0,1).normalize().scale(1.05);
                ram.setDeltaMovement(dir.x,0,dir.z);face(ram,target.getX(),target.getZ());
                fx(Protocol.Fx.SHAKE,ram.getX(),ram.getY(),ram.getZ(),1,0,0,0xFF6B3D,30,"charge");
                sound(ram.getX(),ram.getY(),ram.getZ(),SoundEvents.RAVAGER_ROAR,1.3f,.7f);
            }
            if(tick%240==0)ram.beginStomp(tick,Math.max(5,rosterPlayers().size()));
        }
        if(ram.mode()==1){
            var move=ram.getDeltaMovement();
            var next=ram.getBoundingBox().move(move.x,0,move.z);
            if(world.noCollision(ram,next))ram.move(MoverType.SELF,new Vec3(move.x,0,move.z));
            else ram.mode(0);
            if(tick%10==0)fx(Protocol.Fx.TENTACLE,ram.getX(),ram.getY(),ram.getZ(),ram.getYRot(),0,0,0xFF6B3D,10,"ram_charge");
            if(tick%80==0)ram.mode(0);
            for(var pid:rosterPlayers()){
                var p=player(pid);
                if(p!=null&&p.distanceToSqr(ram)<3.5){damage(p,ram,RiftRamPolicy.CHARGE_DAMAGE);
                    p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,RiftRamPolicy.CHARGE_STUN_TICKS,6,false,true));
                    ram.mode(0);break;}
            }
            for(var pillar:pillars){
                if(Math.hypot(ram.getX()-pillar.x,ram.getZ()-pillar.z)<3.2&&ram.armour()>0){
                    ram.mode(0);ram.armour(ram.armour()-1);state.ramPlate=ram.armour();state.progress=7-ram.armour();
                    state.target=7;
                    fx(Protocol.Fx.DEBRIS,pillar.x,arena.y()+2,pillar.z,3,0,0,0xFFB066,60,"ram_impact");
                    sound(pillar.x,arena.y()+2,pillar.z,SoundEvents.GENERIC_EXPLODE.value(),1.4f,.6f);
                    ram.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,100,5,false,false));
                    save();broadcastState(true);break;
                }
            }
            if(tick%10==0)fx(Protocol.Fx.TENTACLE,ram.getX(),ram.getY(),ram.getZ(),ram.getYRot(),0,0,0xFF6B3D,10,"ram_charge");
        }
        tickRamStomp(world,ram);
        if(!ram.isAlive()||ram.getHealth()<=0){ram.discard();state.progress=7;completeWave(world);}
    }
    private Ram ramEntity(ServerLevel world){
        var e=ramId==null?null:world.getEntity(ramId);
        return e instanceof Ram r&&r.isAlive()?r:null;
    }
    private void spawnRam(ServerLevel world){
        var at=ring(Math.PI*.5,.72);
        var ram=spawn(world,RiftMobs.RAM,at.x,ground(world,at.x,at.z,arena.y()),at.z);
        if(ram==null)return;
        ram.bind(generation,6,7);ram.armour(Math.max(0,Math.min(7,state.ramPlate)));ram.mode(0);ramId=ram.getUUID();
        ram.setHealth(ram.getMaxHealth());
        ram.setCustomName(Component.literal("Таран Разлома"));ram.setCustomNameVisible(true);
        sound(at.x,at.y,at.z,SoundEvents.RAVAGER_ROAR,1.5f,.55f);
        fx(Protocol.Fx.SPAWN,at.x,at.y,at.z,1,0,0,0xFF6B3D,40,"ram");
    }
    private void buildSiege(ServerLevel world){
        pillars.clear();
        if(journal==null)journal=new BlockJournal(journalFile);
        int n=5;
        for(int i=0;i<n;i++){
            double a=Math.PI*2*i/n+.4;
            double px=arena.x()+Math.cos(a)*arena.radius()*.52,pz=arena.z()+Math.sin(a)*arena.radius()*.52;
            int height=i==n-1?14:9;
            var base=BlockPos.containing(px,ground(world,px,pz,arena.y()),pz);
            boolean built=true;
            for(int dy=0;dy<height&&built;dy++)for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
                var pos=base.offset(dx,dy,dz);
                if(world.getBlockState(pos).isAir()){
                    var block=(dy==height-1?Blocks.CRYING_OBSIDIAN:dy%3==0?Blocks.END_ROD:Blocks.PURPUR_PILLAR);
                    if(!journal.place(world,pos,block.defaultBlockState())){built=false;break;}
                }
            }
            if(built)pillars.add(new Pillar(px,pz,height,0,i==n-1?3:1));
            else pillars.add(new Pillar(px,pz,height,0,i==n-1?3:1));
        }
        try{journal.save();}catch(IOException ignored){}
    }
    private void tickRamStomp(ServerLevel world,Ram ram){
        float elapsed=ram.stompTime(0);
        if(elapsed<0)return;
        int beats=ram.beats();
        for(int i=0;i<beats;i++){
            int age=TrampleAge.intoFront(i,(int)elapsed);
            if(age==1){
                var contact=RamMotion.hoof(ram.getX(),ram.getZ(),ram.getYRot(),i,beats);
                fronts.add(new Front(i,contact.x(),contact.z(),tick,RamMovingEarthquakePolicy.damageFor(i,beats)));
                fx(Protocol.Fx.RING,contact.x(),arena.y(),contact.z(),0,0,0,0xFF9A55,40,i==beats-1?"final":"stomp");
                sound(contact.x(),arena.y(),contact.z(),SoundEvents.RAVAGER_STEP,1.2f,.6f);
            }
        }
        if(elapsed>RamMovingEarthquakePolicy.totalTicks(beats))ram.stopStomp();
    }
    private static final class TrampleAge{
        static int intoFront(int beat,int elapsed){return RamMovingEarthquakePolicy.intoFront(beat,elapsed);}
    }

    // ------------------------------------------------------------------ wave 7
    private void tickIntermission(ServerLevel world){
        var players=rosterPlayers();
        boolean valid=!players.isEmpty();
        for(var id:players){
            var p=player(id);if(p==null||p.level()!=world||!p.isAlive()){valid=false;break;}
            boolean near=false;
            for(int i=0;i<3;i++){
                var r=rune(i);
                if(p.distanceToSqr(r.x,r.y,r.z)<9){near=true;break;}
            }
            if(!near){valid=false;break;}
        }
        if(valid){
            runeHold++;
            if(runeHold%20==0)for(int i=0;i<3;i++){
                var r=rune(i);fx(Protocol.Fx.RING,r.x,r.y+.1,r.z,0,0,0,0x69E5D6,25,"rune");
            }
            if(runeHold>=200){runeHold=0;afterIntermission(world);}
        } else {
            if(runeHold>0)announce("Руны перехода освободились. Отсчёт начат заново.");
            runeHold=0;
        }
    }
    private Vec3 rune(int index){
        double a=-Math.PI/2+Math.PI*2*index/3;
        double x=arena.x()+Math.cos(a)*arena.radius()*.32,z=arena.z()+Math.sin(a)*arena.radius()*.32;
        return new Vec3(x,ground(level(),x,z,arena.y())+.0,z);
    }
    private void tickWave7(ServerLevel world){
        if(!waveInit){waveInit=true;waveSevenTrial=Math.min(3,state.progress);spawnWaveSevenTrial(world,waveSevenTrial);}
        boolean any=false;
        for(var id:trials)if(world.getEntity(id) instanceof LivingEntity l&&l.isAlive())any=true;
        for(var id:new ArrayList<>(guards)){
            var e=world.getEntity(id);
            if(e instanceof LivingEntity l&&l.isAlive()){
                // Warden/Marksman/Archmage/Echo run their own server tick; this
                // loop only owns the sequential-trial lifecycle.
            } else guards.remove(id);
        }
        if(!any){
            waveSevenTrial++;state.progress=waveSevenTrial;
            if(waveSevenTrial>=4){completeWave(world);return;}
            spawnWaveSevenTrial(world,waveSevenTrial);save();broadcastState(true);
        }
    }
    private void spawnWaveSevenTrial(ServerLevel world,int index){
        trials.clear();guards.clear();
        var at=ring(Math.PI*.5,.35);
        switch(index){
            case 0->{var w=spawn(world,RiftMobs.WARDEN,arena.x(),ground(world,arena.x(),arena.z(),arena.y()),arena.z());
                if(w!=null){trials.add(w.getUUID());guards.add(w.getUUID());w.setHealth(w.getMaxHealth());w.setCustomName(Component.literal("Варден Разлома"));}}
            case 1->{for(int i=0;i<2;i++){var m=spawn(world,RiftMobs.MARKSMAN,at.x+i*3,ground(world,at.x+i*3,at.z,arena.y()),at.z);
                if(m!=null){trials.add(m.getUUID());guards.add(m.getUUID());m.setHealth(m.getMaxHealth());m.defender=i==1;}}}
            case 2->{var a=spawn(world,RiftMobs.ARCHMAGE,arena.x(),ground(world,arena.x(),arena.z(),arena.y())+1,arena.z());
                if(a!=null){trials.add(a.getUUID());guards.add(a.getUUID());a.setHealth(a.getMaxHealth());}}
            case 3->{for(var id:rosterPlayers()){var p=player(id);if(p==null)continue;
                var e=spawn(world,RiftMobs.ECHO,p.getX()+2,ground(world,p.getX()+2,p.getZ(),p.getY()),p.getZ()+2);
                if(e!=null){e.bind(generation,7,0);e.owner(p.getId());e.setHealth(Math.max(40,e.getMaxHealth()));
                    for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET,
                            EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND)){
                        e.setItemSlot(slot,p.getItemBySlot(slot).copy());e.setDropChance(slot,0);}
                    trials.add(e.getUUID());guards.add(e.getUUID());e.setCustomName(Component.literal("Личное Эхо"));}}
                for(var id:rosterPlayers()){var p=player(id);if(p!=null)p.sendSystemMessage(Component.literal("Ваше Эхо вышло на арену."));}
            }
        }
        announce("Испытание "+(index+1)+"/4");
        fx(Protocol.Fx.SPAWN,arena.x(),arena.y()+1,arena.z(),1,0,0,0xCE7DFF,50,"trial");
    }
    public void tickWarden(Warden w){
        var world=(ServerLevel)w.level();
        var target=nearest(world,w.getX(),w.getY(),w.getZ());
        if(target==null)return;
        move(w,target.getX(),target.getY(),target.getZ(),w.enraged?.42:.3);
        w.setYHeadRot((float)(Math.toDegrees(Math.atan2(target.getZ()-w.getZ(),target.getX()-w.getX()))-90));
        if(w.getHealth()<w.getMaxHealth()*.5)w.enraged=true;
        if(tick%80==0){
            var dir=target.position().subtract(w.position()).normalize();
            for(int step=1;step<=12;step++){
                var p=w.position().add(dir.scale(step));
                world.sendParticles(ParticleTypes.SONIC_BOOM,p.x,p.y+1,p.z,1,0,0,0,0);
                for(var id:rosterPlayers()){var pl=player(id);if(pl!=null&&pl.distanceToSqr(p)<3)damage(pl,w,w.enraged?12:8);}
            }
            fx(Protocol.Fx.BEAM,w.getX(),w.getY()+1.5,w.getZ(),target.getX(),target.getY(),target.getZ(),0x66E0FF,20,"sonic");
            sound(w.getX(),w.getY(),w.getZ(),SoundEvents.WARDEN_SONIC_BOOM,1.4f,.8f);
        }
        if(w.distanceToSqr(target)<5&&tick%20==0)damage(target,w,10);
    }
    public void tickMarksman(Marksman m){
        var world=(ServerLevel)m.level();
        var target=nearest(world,m.getX(),m.getY(),m.getZ());
        if(target==null)return;
        double d=Math.sqrt(m.distanceToSqr(target));
        if(d<7)move(m,m.getX()-(target.getX()-m.getX())*.4,m.getY(),m.getZ()-(target.getZ()-m.getZ())*.4,.55);
        else if(d>15)move(m,target.getX(),target.getY(),target.getZ(),.45);
        else {var side=new Vec3(-(target.getZ()-m.getZ()),0,target.getX()-m.getX()).normalize().scale(m.defender?1:-1);
            move(m,m.getX()+side.x*4,m.getY(),m.getZ()+side.z*4,.4);}
        face(m,target.getX(),target.getZ());
        if(tick>=m.nextShot){
            m.nextShot=tick+45;
            var arrow=new Arrow(world,m,ItemStack.EMPTY,new ItemStack(Items.ARROW));
            arrow.setPos(m.getX(),m.getY()+1.6,m.getZ());
            var aim=target.position().add(0,1,0).subtract(arrow.position()).normalize().scale(1.6);
            arrow.setDeltaMovement(aim);
            arrow.setOwner(m);
            world.addFreshEntity(arrow);
            sound(m.getX(),m.getY(),m.getZ(),SoundEvents.SKELETON_SHOOT,1,1.1f);
        }
    }
    public void tickArchmage(Archmage a){
        var world=(ServerLevel)a.level();
        var target=nearest(world,a.getX(),a.getY(),a.getZ());
        if(target==null)return;
        face(a,target.getX(),target.getZ());
        if(tick>=a.nextCast){
            a.nextCast=tick+90;a.spell=(a.spell+1)%3;
            switch(a.spell){
                case 0->{for(int i=0;i<8;i++){double ang=Math.PI*2*i/8;
                    var fb=spawn(world,RiftMobs.FIREBALL,a.getX(),a.getY()+2,a.getZ());
                    if(fb!=null){fb.fire(a.getId(),target.getId(),0);fb.birth=tick;
                        fb.setDeltaMovement(new Vec3(Math.cos(ang)*.3,0,Math.sin(ang)*.3));}}
                    fx(Protocol.Fx.RING,a.getX(),a.getY()+1,a.getZ(),0,0,0,0xB06CFF,30,"archmage");}
                case 1->{var behind=target.position().add(target.getLookAngle().scale(-5));
                    a.snapTo(behind.x,behind.y,behind.z,a.getYRot(),0);
                    fx(Protocol.Fx.SPAWN,a.getX(),a.getY(),a.getZ(),1,0,0,0xB06CFF,20,"blink");}
                default->{var fb=spawn(world,RiftMobs.FIREBALL,a.getX(),a.getY()+2,a.getZ());
                    if(fb!=null){fb.fire(a.getId(),target.getId(),0);fb.birth=tick;
                        fb.setDeltaMovement(target.position().add(0,1,0).subtract(fb.position()).normalize().scale(.5));}}
            }
            sound(a.getX(),a.getY(),a.getZ(),SoundEvents.EVOKER_CAST_SPELL,1.2f,1.2f);
        }
    }
    public void tickEcho(ServerLevel world,Echo e){
        var owner=world.getEntity(e.form());
        ServerPlayer p = owner instanceof ServerPlayer sp ? sp : nearest(world,e.getX(),e.getY(),e.getZ());
        if(p==null) return;
        double d=Math.sqrt(e.distanceToSqr(p));
        if(d<2.4){
            if(tick%20==0){damage(p,e,7);p.knockback(.35,Math.sin(Math.toRadians(e.getYRot())),-Math.cos(Math.toRadians(e.getYRot())),p.level().damageSources().mobAttack(e),4);}
            if(tick%50==0){var side=new Vec3(-(p.getZ()-e.getZ()),0,p.getX()-e.getX()).normalize().scale(1.4);
                e.setDeltaMovement(side.x,.0,side.z);}
        } else if(d>3.4){
            var side=Math.sin(tick*.23)*.55;
            move(e,p.getX()+(-(p.getZ()-e.getZ())*side),p.getY(),p.getZ()+((p.getX()-e.getX())*side),.42);
        }
        face(e,p.getX(),p.getZ());
        if(tick%100==0&&d<8){p.addEffect(new MobEffectInstance(MobEffects.GLOWING,80,0,false,false));}
        if(e.getHealth()<e.getMaxHealth()*.5&&tick%60==0){
            var side=new Vec3(-(p.getZ()-e.getZ()),0,p.getX()-e.getX()).normalize().scale(3);
            e.move(MoverType.SELF,side);
            fx(Protocol.Fx.SPAWN,e.getX(),e.getY(),e.getZ(),1,0,0,0xB07DFF,15,"echo_step");
        }
    }
    public void tickShade(Shade s){}

    // ------------------------------------------------------------------ boss
    private void beginBoss(int forcedPhase){
        var world=level();if(world==null)return;
        state.wave=8;state.progress=0;state.target=1;
        phase=EventPhase.BOSS_CINEMATIC;phaseTicks=800;waveInit=false;
        playMusic(RiftSounds.BOSS_CINEMATIC);
        bossPlayers=Math.max(1,rosterPlayers().size());
        fx(Protocol.Fx.CINEMATIC,arena.x(),arena.y(),arena.z(),24,0,0,0x9A62FF,480,"last_seal_transition");
        announce("Печать Разлома: арена перестраивается. Приготовьтесь.");
        spawnBossPreviewPhase=forcedPhase;
        save();broadcastState(true);
    }
    private int spawnBossPreviewPhase=1;
    private void spawnBoss(ServerLevel world){
        if(bossEntity()!=null)return;
        var at=arena.core();
        var boss=spawn(world,RiftMobs.GUARDIAN,at.getX()+.5,ground(world,at.getX()+.5,at.getZ()+.5,arena.y()),at.getZ()+.5);
        if(boss==null){announce("Не удалось создать Стража");return;}
        double health=(900+300.0*Math.max(0,bossPlayers-1));
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        boss.setHealth((float)health);
        boss.bind(generation,8,Math.max(0,Math.min(3,spawnBossPreviewPhase-1)));
        boss.phase(spawnBossPreviewPhase-1);
        boss.setCustomName(Component.literal("Страж Разлома"));boss.setCustomNameVisible(true);
        bossId=boss.getUUID();
        bossNextCast=tick+80;bossCast=0;bossCastEnd=0;bossFinale=false;bossTransition=0;
        phase=EventPhase.BOSS_ACTIVE;phaseTicks=0;
        playMusic(bossMusic(BossPhase.values()[Math.max(0,Math.min(3,boss.phase()))]));
        fx(Protocol.Fx.SPAWN,at.getX(),at.getY(),at.getZ(),4,0,0,0x9A62FF,80,"guardian");
        sound(at.getX(),at.getY(),at.getZ(),SoundEvents.WARDEN_ROAR,1.6f,.5f);
        save();broadcastState(true);
    }
    private void tickBoss(ServerLevel world){
        var boss=bossEntity();
        if(boss==null){
            if(bossId!=null){bossId=null;bossDefeated(world);}
            return;
        }
        if(boss.getHealth()<=0){bossDefeated(world);return;}
        if(tick%20==0){state.bossHealth=boss.getHealth();state.bossPhase=boss.phase();if(tick%100==0)save();}
        if(bossTransition>0){
            bossTransition--;
            if(bossTransition==400)for(int i=0;i<8;i++){
                double a=Math.PI*2*i/8;fx(Protocol.Fx.GEYSER,arena.x()+Math.cos(a)*arena.radius()*.55,
                        arena.y(),arena.z()+Math.sin(a)*arena.radius()*.55,1.4,8,0,0xFF7A32,80,"collapse");}
            if(bossTransition==260){spawnTentacles(world);fx(Protocol.Fx.SHAKE,boss.getX(),boss.getY(),boss.getZ(),1,0,0,0x9B5EFF,80,"collapse");}
            if(bossTransition==140)fx(Protocol.Fx.BEAM,arena.x(),arena.y()+30,arena.z(),
                    arena.x(),arena.y(),arena.z(),0xFFE7FF,60,"roof_core");
            if(bossTransition==60)fx(Protocol.Fx.DEBRIS,boss.getX(),boss.getY()+2,boss.getZ(),1,0,0,0xFFFFCC,60,"armor");
            if(bossTransition==0)fx(Protocol.Fx.SPAWN,boss.getX(),boss.getY()+3,boss.getZ(),1,0,0,0xFFFFFF,40,"last_seal_ready");
            face(boss,arena.x(),arena.z());
            return;
        }
        var target=nearest(world,boss.getX(),boss.getY(),boss.getZ());
        var phaseNow=BossPhase.values()[Math.max(boss.phase(),BossPhasePolicy.phaseFor(boss.getHealth(),boss.getMaxHealth()).rank())];
        if(phaseNow.rank()>boss.phase()){
            boss.phase(phaseNow.rank());
            playMusic(bossMusic(phaseNow));
            if(phaseNow==BossPhase.LAST_SEAL){bossTransition=480;fx(Protocol.Fx.CINEMATIC,arena.x(),arena.y()+2,arena.z(),24,0,0,0xFFFFFF,480,"last_seal");}
            else bossTransition=80;
            if(phaseNow==BossPhase.OVERLOAD)for(int i=0;i<12;i++){
                double a=Math.PI*2*i/12;fx(Protocol.Fx.GEYSER,arena.x()+Math.cos(a)*arena.radius()*.45,arena.y(),
                        arena.z()+Math.sin(a)*arena.radius()*.45,1.2,5,0,0xFF7A32,70,"inferno");
            }
            var cinematic=BossPhaseTransitionCinematicPolicy.forPhase(phaseNow);
            fx(Protocol.Fx.CINEMATIC,boss.getX(),boss.getY(),boss.getZ(),
                    cinematic.durationMillis()/1000.0,0,0,cinematic.rgb(),(int)(cinematic.durationMillis()/50),cinematic.poseAnimation());
            announce(cinematic.title());
            sound(boss.getX(),boss.getY(),boss.getZ(),SoundEvents.WARDEN_ROAR,1.6f,.6f);
            if(phaseNow==BossPhase.LAST_SEAL)spawnTentacles(world);
            save();broadcastState(true);
        }
        if(target==null){move(boss,arena.x(),arena.y(),arena.z(),.1);return;}
        move(boss,target.getX(),target.getY(),target.getZ(),BossPhasePolicy.movementSpeed(phaseNow)*.34);
        face(boss,target.getX(),target.getZ());
        if(boss.distanceToSqr(target)<10&&tick%25==0){damage(target,boss,12);fx(Protocol.Fx.SLASH,
                target.getX(),target.getY()+1,target.getZ(),1,0,0,0xC7B3FF,8,"swipe");}
        if(bossCast>0){
            bossCastEnd--;
            if(bossCastEnd<=0){bossCast=0;bossNextCast=tick+60+java.util.concurrent.ThreadLocalRandom.current().nextInt(60);}
            else castBossAbility(world,boss,target);
            return;
        }
        if(tick>=bossNextCast){
            bossCast=chooseBossAbility(phaseNow);
            bossCastEnd=switch(bossCast){case 1->30;case 2->40;case 3->50;case 4->60;case 5->90;default->30;};
            boss.cast(bossCast,bossCastEnd);
            sound(boss.getX(),boss.getY(),boss.getZ(),SoundEvents.WARDEN_SONIC_CHARGE,1.3f,.8f);
        }
    }
    private int chooseBossAbility(BossPhase phase){
        return switch(phase){
            case AWAKENING->1+(int)(tick/80)%2;
            case RIFT->2+(int)(tick/60)%3;
            case OVERLOAD->3+(int)(tick/50)%4;
            case LAST_SEAL->4+(int)(tick/40)%4;
        };
    }
    private void castBossAbility(ServerLevel world,Guardian boss,ServerPlayer target){
        int left=Math.max(1,bossCastEnd);
        switch(bossCast){
            case 1->{ // chest beam
                if(left==20){
                    var dir=target.position().add(0,1,0).subtract(boss.position().add(0,2.5,0)).normalize();
                    for(int i=1;i<=18;i++){
                        var p=boss.position().add(0,2.5,0).add(dir.scale(i));
                        world.sendParticles(ParticleTypes.END_ROD,p.x,p.y,p.z,2,.1,.1,.1,0);
                        for(var id:rosterPlayers()){var pl=player(id);if(pl!=null&&pl.distanceToSqr(p)<3.5)damage(pl,boss,14);}
                    }
                    fx(Protocol.Fx.BEAM,boss.getX(),boss.getY()+2.5,boss.getZ(),target.getX(),target.getY()+1,target.getZ(),0xC7B3FF,20,"chest_beam");
                }
            }
            case 2->{ // ground slam
                if(left==25){
                    rings.add(new Ring(boss.getX(),arena.y(),boss.getZ(),tick,40,14,10,0xFF9A55,true));
                    fx(Protocol.Fx.RING,boss.getX(),arena.y(),boss.getZ(),0,0,0,0xFF9A55,45,"slam");
                    sound(boss.getX(),boss.getY(),boss.getZ(),SoundEvents.GENERIC_EXPLODE.value(),1.5f,.6f);
                }
            }
            case 3->{ // arrow volley / projectile fan
                if(left==25){
                    for(int i=0;i<10;i++){
                        double a=Math.PI*2*i/10;
                        var fb=spawn(world,RiftMobs.FIREBALL,boss.getX(),boss.getY()+3,boss.getZ());
                        if(fb!=null){fb.fire(boss.getId(),target.getId(),0);fb.birth=tick;
                            fb.setDeltaMovement(new Vec3(Math.cos(a)*.38,0,Math.sin(a)*.38));}
                    }
                    fx(Protocol.Fx.RING,boss.getX(),boss.getY()+3,boss.getZ(),0,0,0,0xFF6B9A,30,"volley");
                }
            }
            case 4->{ // inferno
                if(left==35){
                    for(var id:rosterPlayers()){var pl=player(id);if(pl!=null)
                        pl.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,40,0,false,false));}
                    for(int i=0;i<10;i++){
                        double a=Math.PI*2*i/10;double x=boss.getX()+Math.cos(a)*8,z=boss.getZ()+Math.sin(a)*8;
                        fx(Protocol.Fx.GEYSER,x,arena.y(),z,1.2,6,0,0xFF7A32,60,"geyser");
                        for(var id:rosterPlayers()){var pl=player(id);if(pl!=null&&pl.distanceToSqr(x,arena.y(),z)<9)damage(pl,boss,9);}
                    }
                }
            }
            case 5->{ // grab
                if(left==30&&boss.distanceToSqr(target)<144){
                    target.addEffect(new MobEffectInstance(MobEffects.LEVITATION,25,1,false,false));
                    fx(Protocol.Fx.TENTACLE,target.getX(),target.getY(),target.getZ(),1,0,0,0xD36BFF,30,"grab");
                    target.setDeltaMovement(target.getDeltaMovement().add(0,.6,0));
                }
                if(left==10)target.hurtServer(world,world.damageSources().mobAttack(boss),16);
            }
            case 6->{ // 360 sweep
                if(left==30){
                    for(var id:rosterPlayers()){var pl=player(id);
                        if(pl!=null&&pl.distanceToSqr(boss)<225){damage(pl,boss,12);
                            pl.knockback(.8,boss.getX()-pl.getX(),boss.getZ()-pl.getZ(),world.damageSources().mobAttack(boss),6);}}
                    fx(Protocol.Fx.SWEEP,boss.getX(),boss.getY()+1,boss.getZ(),14,0,0,0xE7C6FF,30,"sweep");
                }
            }
            case 7->{ // final strike lane
                if(left==40){
                    var dir=target.position().subtract(boss.position()).multiply(1,0,1).normalize();
                    for(int i=1;i<=24;i++){var p=boss.position().add(dir.scale(i));
                        fx(Protocol.Fx.SLASH,p.x,arena.y()+.2,p.z,1,0,0,0xFFFFFF,20,"final_lane");
                        for(var id:rosterPlayers()){var pl=player(id);if(pl!=null&&pl.distanceToSqr(p)<4)damage(pl,boss,18);}}
                }
            }
            default->{}
        }
    }
    private void spawnTentacles(ServerLevel world){
        for(int i=0;i<6;i++){
            double a=Math.PI*2*i/6;double x=arena.x()+Math.cos(a)*arena.radius()*.62,z=arena.z()+Math.sin(a)*arena.radius()*.62;
            var t=spawn(world,RiftMobs.TENTACLE,x,ground(world,x,z,arena.y()),z);
            if(t!=null){t.setup(generation,1);t.slot=i;t.kind=0;guards.add(t.getUUID());
                fx(Protocol.Fx.TENTACLE,x,arena.y(),z,a,0,0,0x9B5EFF,60,"tentacle");}
        }
        // The Last Seal physically changes the floor. Only air is replaced and
        // the whole journal is restored before the victory monument is built.
        if(journal!=null){
            int r=(int)Math.min(28,arena.radius()*.72);
            for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
                double d=Math.hypot(dx,dz);
                if(d<r-1||d>r+1)continue;
                var pos=BlockPos.containing(arena.x()+dx,arena.y()-1,arena.z()+dz);
                if(world.getBlockState(pos).isAir()==false&&world.getBlockState(pos.above()).isAir())
                    journal.place(world,pos.above(),Blocks.MAGMA_BLOCK.defaultBlockState());
            }
            try{journal.save();}catch(IOException ignored){}
        }
    }
    private void bossDefeated(ServerLevel world){
        if(phase==EventPhase.BOSS_FINISH)return;
        phase=EventPhase.BOSS_FINISH;phaseTicks=400;bossId=null;bossCast=0;bossTransition=0;
        playMusic(RiftSounds.BOSS_FINISH);
        fx(Protocol.Fx.CINEMATIC,arena.x(),arena.y()+2,arena.z(),8,0,0,0xFFFFFF,400,"guardian_death");
        for(var e:eventEntities(world))if(e instanceof Tentacle)e.discard();
        announce("Страж Разлома повержен. Последняя Печать гаснет.");
        save();broadcastState(true);
    }
    private void finishVictory(ServerLevel world){
        phase=EventPhase.VICTORY_PROCESSING;
        if(journal!=null){journal.restore(world);journal=new BlockJournal(journalFile);}
        int index=0;int count=state.roster.size();
        for(var id:state.roster){
            var p=player(id);if(p==null)continue;
            String key=state.generation+":"+id+":boss";
            if(ledger!=null&&!ledger.paid(key)){
                try{
                    if(ledger.commit(key)){
                        p.getInventory().add(new ItemStack(Items.NETHERITE_SCRAP,4));
                        p.getInventory().add(new ItemStack(Items.DIAMOND,16));
                        p.getInventory().add(new ItemStack(Items.EMERALD,24));
                        var seal=new ItemStack(me.copimine.fabric.items.EventItems.SEAL,1);
                        seal.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                                Component.literal("Печать Разлома"));
                        if(!p.getInventory().add(seal))dropItem(p,seal);
                        p.sendSystemMessage(Component.literal("Награда Разлома получена."));
                    }
                }catch(IOException e){e.printStackTrace();}
            }
            index++;
        }
        buildMonument(world);
        int statueIndex=0;
        for(var id:state.roster){
            var p=player(id);if(p==null)continue;
            var pos=BlockPos.containing(arena.x()-3+statueIndex*2,arena.y(),arena.z()+4);
            var statue=spawn(world,RiftMobs.STATUE,pos.getX()+.5,ground(world,pos.getX()+.5,pos.getZ()+.5,arena.y()),pos.getZ()+.5);
            if(statue!=null){statue.bind(generation,9,0);statue.owner(p.getId());
                statue.setCustomName(Component.literal(p.getName().getString()));statue.setCustomNameVisible(true);}
            statueIndex++;
        }
        try{java.nio.file.Files.deleteIfExists(journalFile);}catch(IOException ignored){}
        journal=null;
        WorldModule.openEnd(server);
        phase=EventPhase.UNLOCKED;state.phase=phase.name();state.progress=state.target;
        playMusic(RiftSounds.VICTORY);
        save();broadcastState(true);
        announce("Энд открыт. Победители увековечены у монумента.");
    }
    private void buildMonument(ServerLevel world){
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
        try{journal.save();}catch(IOException ignored){}
    }

    // ------------------------------------------------------------------ shared ticking
    private void tickFronts(ServerLevel world){
        var it=fronts.iterator();
        while(it.hasNext()){
            var f=it.next();
            int age=(int)(tick-f.start);
            if(age<1||age>RamMovingEarthquakePolicy.BEAT_FRONT_TICKS){if(age>RamMovingEarthquakePolicy.BEAT_FRONT_TICKS)it.remove();continue;}
            double prev=RamMovingEarthquakePolicy.frontRadius(age-1),radius=RamMovingEarthquakePolicy.frontRadius(age);
            for(var id:rosterPlayers()){
                var p=player(id);if(p==null||p.level()!=world)continue;
                double d=Math.hypot(p.getX()-f.x,p.getZ()-f.z);
                double h=p.getY()-arena.y();
                String key=f.start+":"+id+":"+f.beat;
                if(contacted.add(key)&&RamMovingEarthquakePolicy.frontHits(d,h,p.onGround(),prev,radius,false))
                    damage(p,ramEntity(world),f.damage);
            }
        }
    }
    private void tickRings(ServerLevel world){
        var it=rings.iterator();
        while(it.hasNext()){
            var r=it.next();int age=(int)(tick-r.start);
            if(age<0||age>r.ticks){it.remove();continue;}
            double radius=r.radius()*Math.min(1,age/(double)r.ticks());
            for(var id:rosterPlayers()){
                var p=player(id);if(p==null||p.level()!=world)continue;
                double d=Math.hypot(p.getX()-r.x,p.getZ()-r.z);
                String key="ring:"+r.start+":"+id;
                if(d<=radius+.6&&d>=radius-1.2&&contacted.add(key))damage(p,bossEntity(),r.damage());
            }
        }
    }
    public void tickActor(RiftMobs.Actor actor){}
    public void tickStructure(Structure structure){}
    public void tickHarbinger(Harbinger h){}
    private void dropItem(ServerPlayer p,ItemStack stack){
        if(p.getInventory().add(stack))return;
        if(level()!=null){
            var drop=new ItemEntity(level(),p.getX(),p.getY()+.5,p.getZ(),stack);
            drop.setNoPickUpDelay();
            level().addFreshEntity(drop);
        }
    }
}