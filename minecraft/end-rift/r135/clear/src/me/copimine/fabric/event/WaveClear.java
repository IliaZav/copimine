package me.copimine.fabric.event;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import me.copimine.endevent.domain.EventPhase;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.items.EventItems;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** Targeted, durable admin reset. Does not stop the event or recreate its attempt.
 * The private RiftService ABI is pinned by the overlay build to R134. The only
 * bytecode hooks are cmend registration and the scoped resume cleanup/save.
 */
public final class WaveClear {
    private static final String MARK="cmend.waveClear";
    private static final System.Logger LOG=System.getLogger("CopiMine/WaveClear");
    private WaveClear(){}

    private static Field field(Class<?> owner,String name) {
        try{var f=owner.getDeclaredField(name);f.setAccessible(true);return f;}
        catch(ReflectiveOperationException e){throw new IllegalStateException("R134 field "+name,e);}
    }
    private static Method method(Class<?> owner,String name,Class<?>...types){
        try{var m=owner.getDeclaredMethod(name,types);m.setAccessible(true);return m;}
        catch(ReflectiveOperationException e){throw new IllegalStateException("R134 method "+name,e);}
    }
    @SuppressWarnings("unchecked")
    private static <T> T get(Object target,String name){
        try{return (T)field(target.getClass(),name).get(target);}
        catch(IllegalAccessException e){throw new IllegalStateException(e);}
    }
    private static void set(Object target,String name,Object value){
        try{field(target.getClass(),name).set(target,value);}
        catch(IllegalAccessException e){throw new IllegalStateException(e);}
    }
    @SuppressWarnings("unchecked")
    private static <T> T call(Object target,String name,Class<?>[] types,Object...args){
        try{return (T)method(target.getClass(),name,types).invoke(target,args);}
        catch(InvocationTargetException e){
            if(e.getCause() instanceof RuntimeException x)throw x;
            if(e.getCause() instanceof Error x)throw x;
            throw new IllegalStateException(e.getCause());
        }catch(IllegalAccessException e){throw new IllegalStateException(e);}
    }
    private static <T>T call(Object target,String name){return call(target,name,new Class<?>[0]);}
    private static int fail(CommandSourceStack src,String message){src.sendFailure(Component.literal(message));return 0;}
    private static boolean authorized(CommandSourceStack src){
        return CmEndCommands.permission().test(src)&&CmEndCommands.authenticated(src);
    }
    private static boolean activeWave(RiftService r){
        if(r==null||r.state()==null||!r.active())return false;
        int n=r.state().wave;
        return n>=1&&n<=7&&r.phase()==EventPhase.valueOf("WAVE_"+n);
    }
    private static boolean marked(RiftService r){
        var s=r.state();
        return s!=null&&s.wave>=1&&s.wave<=7&&s.cooldowns.getOrDefault(MARK,0L)==s.wave;
    }
    private static boolean paused(RiftService r){return marked(r)&&r.phase()==EventPhase.RECOVERY_REQUIRED;}

    /** Registered after the normal guarded /cmend aliases exist. */
    static void register(CommandDispatcher<CommandSourceStack> d){
        var root=d.getRoot().getChild("cmend");
        var wave=root.getChild("wave");
        var number=wave.getChild("wave");
        var original=number.getCommand();
        if(original==null||wave.getChild("clear")!=null)throw new IllegalStateException("unexpected /cmend wave tree");
        wave.addChild(Commands.literal("clear").requires(CmEndCommands.permission())
            .executes(c->clear(c.getSource())).build());
        // Preserve the guarded original navigation to all other waves. For the
        // just-cleared wave use the existing resume path and its signed lease.
        wave.addChild(number.createBuilder().executes(c->{
            var r=RiftService.get();var src=c.getSource();
            if(r==null||!paused(r))return original.run(c);
            if(!authorized(src))return fail(src,"Требуется авторизация администратора.");
            int n=IntegerArgument.getInteger(c,"wave");
            if(n!=r.state().wave){
                if(r.state().official)
                    return fail(src,"Сначала возобновите сброшенную волну "+r.state().wave+" через /cmend resume.");
                // An explicitly different test wave keeps the legacy command semantics.
                var old=r.state();long marker=old.cooldowns.remove(MARK);
                int result=0;
                try{result=original.run(c);return result;}
                finally{if(result==0&&r.state()==old&&r.phase()==EventPhase.RECOVERY_REQUIRED)old.cooldowns.put(MARK,marker);}
            }
            if(!(src.getEntity() instanceof ServerPlayer p))return fail(src,"Выполни команду в игре.");
            if(!CmEndCommands.canStart(r,p))return 0;
            return r.resume(p);
        }).build());
    }

    private static int clear(CommandSourceStack src){
        if(!authorized(src))return fail(src,"Требуется авторизация администратора.");
        var r=RiftService.get();
        if(!activeWave(r))return fail(src,"Нет активной волны. Ничего не изменено.");
        if((Boolean)get(r,"damagedCheckpoint"))return fail(src,"Контрольная точка повреждена; сброс отменён.");
        var s=r.state();
        ServerLevel world=r.bossWorld();
        if(world==null||world.getServer()!=src.getServer()||r.arena()==null)
            return fail(src,"Арена недоступна; сброс отменён.");
        int n=s.wave;
        try{
            // The durable intent is written BEFORE despawning world actors. A
            // crash here leaves a paused, recoverable checkpoint, not a live wave
            // with a half-cleared objective. No generation or reward change.
            set(r,"phase",EventPhase.RECOVERY_REQUIRED);
            set(r,"phaseTicks",0L);
            set(r,"resumeRequested",false);
            s.cooldowns.put(MARK,(long)n);
            if(!((Boolean)call(r,"save")))return fail(src,"Не удалось записать остановку; проверь сохранение ивента.");
            cleanupScoped(r,world,n);
            resetCurrent(r,n);
            if(!((Boolean)call(r,"save")))return fail(src,"Волна остановлена, но запись сброса не завершена.");
            src.sendSuccess(()->Component.literal("Волна "+n+" сброшена. /cmend wave "+n+" или /cmend resume — запустить снова."),true);
            return 1;
        }catch(RuntimeException e){
            LOG.log(System.Logger.Level.ERROR,"Wave reset did not finish, attempt paused",e);
            return fail(src,"Волна остановлена, очистка не завершена; /cmend resume повторит безопасную проверку.");
        }finally{
            // Do not touch boss mechanics, world journal, admissions, reward
            // ledger, player inventory except the active-generation wave I charge.
            call(r,"stopMusic");
            EventMusicServer.stopNow(src.getServer());
            call(r,"broadcastReset");
            call(r,"releaseArena");
        }
    }

    private static void resetCurrent(RiftService r,int n){
        var s=r.state();
        s.progress=0;
        s.target=call(r,"targetFor",new Class<?>[]{int.class},n);
        switch(n){
            case 1 -> {s.deliveries=0;s.cycles=0;s.deliveredCharges.clear();}
            case 2 -> s.cooldowns.keySet().removeIf(k->k.equals("w2_intro_seen")||k.startsWith("w2."));
            case 3 -> s.waveThreePortal=null;
            case 4 -> {Arrays.fill(s.obeliskHealth,-1);Arrays.fill(s.obeliskSites,null);}
            case 5 -> s.waveFive=null;
            case 6 -> {s.ramPlate=7;s.ramDefeated=false;}
            case 7 -> {s.waveSeven=null;s.handoffAtMillis=0;}
            default -> throw new IllegalArgumentException("wave "+n);
        }
        set(r,"waveInit",false);
        set(r,"phaseTicks",0L);
        set(r,"nextBroadcast",0L);
    }

    private static boolean attemptCharge(ItemStack stack,long gen){
        if(stack==null||stack.isEmpty()||!stack.is(EventItems.CHARGE))return false;
        CustomData tag=stack.get(DataComponents.CUSTOM_DATA);
        if(tag==null)return false;
        var data=tag.copyTag();
        if(data.getLongOr("copimine_attempt",-1L)!=gen)return false;
        String origin=data.getStringOr("copimine_origin","");
        try{return UUID.fromString(origin).toString().equals(origin);}
        catch(IllegalArgumentException ex){return false;}
    }
    private static void clearCharge(ItemStack stack,long gen){
        if(attemptCharge(stack,gen))stack.shrink(stack.getCount());
    }
    /** Current-generation ritual tasks are independently ticked; do not wait
     * for the next client tick or let an immediate resume see the old scene. */
    @SuppressWarnings("unchecked")
    private static void clearRitual(ServerLevel world,long gen){
        try{
            var scenes=(Map<UUID,Object>)field(WaveOneRitual.class,"scenes").get(null);
            for(var e:new ArrayList<>(scenes.entrySet())){
                Object scene=e.getValue();
                if((Long)get(scene,"generation")!=gen||get(scene,"world")!=world)continue;
                method(WaveOneRitual.class,"cleanup",scene.getClass()).invoke(null,scene);
                scenes.remove(e.getKey(),scene);
            }
        }catch(ReflectiveOperationException e){throw new IllegalStateException("wave I ritual cleanup",e);}
    }

    private static void cleanupScoped(RiftService r,ServerLevel world,int n){
        long gen=r.state().generation;
        // These controllers already own and retire their exact temporary
        // actors, packet scenes, per-player visibility/fog and pending tasks.
        switch(n){
            case 1 -> {
                clearRitual(world,gen);
                ((ChargeChannel)get(r,"chargeHold")).clear();
                for(var id:r.state().roster){
                    var p=world.getServer().getPlayerList().getPlayer(id);if(p==null)continue;
                    for(int i=0;i<p.getInventory().getContainerSize();i++)clearCharge(p.getInventory().getItem(i),gen);
                    clearCharge(p.getOffhandItem(),gen);
                    clearCharge(p.containerMenu.getCarried(),gen);
                    p.containerMenu.broadcastChanges();
                }
                ((Set<?>)get(r,"issuedCharges")).clear();
                set(r,"coreId",null);set(r,"waveOneMissing",0);
            }
            case 2 -> {
                WaveTwoPersonal.clear();
                ((WaveTwoSpectres)get(r,"waveTwo")).clear();
                ((Set<?>)get(r,"waveTwoDefeated")).clear();
                set(r,"nextWaveTwoGroup",0L);set(r,"waveTwoMarked",null);
                set(r,"waveTwoLive",false);set(r,"waveTwoCursor",0);
            }
            case 3 -> ((WaveThreePortalEncounter)get(r,"waveThree")).clear();
            case 4 -> ((WaveFourEncounter)get(r,"waveFour")).clear();
            case 5 -> ((WaveFiveEncounter)get(r,"waveFive")).clear();
            case 6 -> {call(r,"haltWaveSix");set(r,"ramId",null);}
            case 7 -> call(r,"haltWaveSeven");
            default -> throw new IllegalArgumentException("wave "+n);
        }
        ((EliteWaveCombat)get(r,"elite")).clear();
        RiftRhythm.clear();
        // Keep boss, victory statues, non-event entities and entities from
        // any other attempt. A physical charge uses its own attempt receipt,
        // because the legacy ItemEntity did not get the generation entity tag.
        List<Entity> entities=call(r,"eventEntities",new Class<?>[]{ServerLevel.class},world);
        String generationTag="copimine.gen."+gen;
        for(var e:entities){
            if(e instanceof ServerPlayer||e instanceof RiftMobs.Guardian||e instanceof RiftMobs.Statue)continue;
            if(e.entityTags().contains(generationTag)||(n==1&&e instanceof ItemEntity item&&attemptCharge(item.getItem(),gen)))e.discard();
        }
        ((List<?>)get(r,"guards")).clear();
        ((List<?>)get(r,"rings")).clear();
        ((Set<?>)get(r,"contacted")).clear();
        ((Set<?>)get(r,"deaths")).clear();
        // No BlockJournal.restore/cleanup(true), no broad mob purge, no
        // player potion removal, no edits to the signed authored arena.
    }

    /** Called at the exact original native resume cleanup site, AFTER
     * ArenaPhaseBridge.beforeResume and the arena lease poll have succeeded. */
    public static boolean resumeCleanup(RiftService r,boolean full,boolean keepLease){
        if(!paused(r))return call(r,"cleanup",new Class<?>[]{boolean.class,boolean.class},full,keepLease);
        try{
            var world=r.bossWorld();if(world==null)return false;
            // Keep the original attempt's exact event-owned journal (native
            // resume normally restores then creates a new one; wave clear must
            // not erase earlier wave geometry or discard its ownership record).
            preserveJournal(r,world);
            cleanupScoped(r,world,r.state().wave);
            resetCurrent(r,r.state().wave);
            return call(r,"save");
        }catch(RuntimeException e){LOG.log(System.Logger.Level.ERROR,"Scoped wave resume refused",e);return false;}
    }

    /** Rehydrate only the native V2 journal's certified cells, without
     * placing/removing ANY block. Reject ambiguous records and foreign states.
     * Live resumes keep the same journal instance; cold recovery reattaches
     * the persisted ownership map after the native lease has loaded chunks. */
    @SuppressWarnings("unchecked")
    private static void preserveJournal(RiftService r,ServerLevel world){
        Path path=get(r,"journalFile");
        BlockJournal existing=get(r,"journal");
        Map<BlockPos,String> live=existing==null?Map.of():get(existing,"plan");
        if(Files.notExists(path,LinkOption.NOFOLLOW_LINKS)){
            if(!live.isEmpty())throw new IllegalStateException("unpersisted arena journal");
            return;
        }
        try {
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>512*1024)
                throw new IOException("unexpected arena journal file");
            var lines=Files.readAllLines(path);
            if(lines.isEmpty()||lines.size()>4097||!lines.getFirst().equals("V2 "+world.dimension().identifier()))
                throw new IOException("foreign or malformed arena journal");
            Map<String,Block> allowed=(Map<String,Block>)field(BlockJournal.class,"ALLOWED").get(null);
            Map<BlockPos,String> disk=new LinkedHashMap<>();
            for(int i=1;i<lines.size();i++){
                String[] row=lines.get(i).split(" ");
                if(row.length!=4||!allowed.containsKey(row[3]))throw new IOException("unknown arena journal entry");
                BlockPos pos=new BlockPos(Integer.parseInt(row[0]),Integer.parseInt(row[1]),Integer.parseInt(row[2]));
                if(!world.hasChunkAt(pos)||disk.putIfAbsent(pos,row[3])!=null)throw new IOException("unavailable/duplicate arena cell");
                var current=world.getBlockState(pos);
                if(!current.isAir()&&current!=allowed.get(row[3]).defaultBlockState())
                    throw new IOException("arena cell changed since ownership receipt");
            }
            if(!live.isEmpty()){
                if(!live.equals(disk)||get(existing,"level")!=world)throw new IOException("live/disk arena journal mismatch");
                return;
            }
            if(existing==null)existing=new BlockJournal(path);
            ((Map<BlockPos,String>)get(existing,"plan")).putAll(disk);
            set(existing,"level",world);set(r,"journal",existing);
        }catch(IOException|ReflectiveOperationException|NumberFormatException e){throw new IllegalStateException("arena journal preserved; scoped restart refused",e);}
    }

    /** At the original native journal assignment: do not replace a retained
     * ownership map after scoped recovery. The freshly allocated empty
     * BlockJournal has no side effects and is used only if none exists. */
    public static BlockJournal resumeJournal(BlockJournal fresh,RiftService r){
        if(!marked(r))return fresh;
        BlockJournal retained=get(r,"journal");
        return retained==null?fresh:retained;
    }

    /** Explicit legacy wave jumps keep their earlier behavior; only discard
     * the paused marker after the original full cleanup actually succeeds. */
    public static boolean manualWaveCleanup(RiftService r,boolean full){
        boolean ok=call(r,"cleanup",new Class<?>[]{boolean.class},full);
        if(ok&&r.state()!=null)r.state().cooldowns.remove(MARK);
        return ok;
    }

    /** Atomically retire the pause marker with the successful native restart
     * checkpoint. If persistence fails restore the marker in memory; disk
     * already contains the paused checkpoint. */
    public static boolean resumeSave(RiftService r){
        if(!marked(r))return call(r,"save");
        var s=r.state();long marker=s.cooldowns.remove(MARK);
        boolean saved=false;
        try{saved=call(r,"save");return saved;}
        finally{if(!saved)s.cooldowns.put(MARK,marker);}
    }
}