package me.copimine.fabric.event;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.builder.ArgumentBuilder;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.Properties;
import java.util.List;
import java.util.function.Predicate;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import me.copimine.endevent.domain.EventPhase;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Unified command namespace, preserving the original command handlers and arena dimensions. */
public final class CmEndCommands implements DedicatedServerModInitializer {
    private static final String TAG = "copimine.cmend.idle_core";
    private static final System.Logger LOG = System.getLogger("CopiMine/CmEnd");
    private record Setup(boolean enabled, int players, boolean explicit) {}
    private static final Setup LEGACY = new Setup(true, 0, false);
    private static final Setup CLOSED = new Setup(false, 0, true);
    private static RiftService cachedService;
    private static Setup cached;
    private static Field arenaField, arenaFileField, journalFileField, phaseField;

    @Override public void onInitializeServer() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> register(dispatcher));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> { cachedService = null; cached = null; });
        ServerTickEvents.END_SERVER_TICK.register(server -> { if ((server.getTickCount() % 20) == 0) maintain(server); });
    }
    @SuppressWarnings({"rawtypes", "unchecked"})
    static Predicate<CommandSourceStack> permission() {
        // Minecraft 26.4 serializes the declared permission requirement into the
        // client command tree; an arbitrary Predicate crashes command registration.
        return (Predicate) Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN));
    }
    static boolean authenticated(CommandSourceStack src){
        return !(src.getEntity() instanceof ServerPlayer p) || AuthModule.isAuthenticated(p);
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    static CommandNode<CommandSourceStack> guarded(CommandNode<CommandSourceStack> node,boolean needsCore){
        ArgumentBuilder<CommandSourceStack,?> builder=node.createBuilder();
        var original=node.getCommand();
        if(original!=null)builder.executes(c -> {
            var source=c.getSource();
            if(!authenticated(source))return fail(source,"Требуется авторизация.");
            if(needsCore&&!setup(RiftService.get()).enabled)return fail(source,"Ядро удалено. Сначала /cmend core set <игроки>.");
            return original.run(c);
        });
        for(var child:node.getChildren())builder.then(guarded(child,needsCore));
        return builder.build();
    }
    static void register(CommandDispatcher<CommandSourceStack> d) {
        var root = Commands.literal("cmend").requires(permission()).executes(c -> help(c.getSource()));
        var built = d.register(root.then(Commands.literal("help").executes(c -> help(c.getSource())))
                .then(Commands.literal("core").executes(c -> info(c.getSource()))
                    .then(Commands.literal("set").then(Commands.argument("players", IntegerArgument.integer(1,64))
                        .executes(c -> set(c.getSource(), IntegerArgument.getInteger(c,"players")))))
                    .then(Commands.literal("delete").executes(c -> delete(c.getSource())))
                    .then(Commands.literal("status").executes(c -> info(c.getSource())))));
        // Share the registered nodes, not a string/console dispatch: permissions and exact existing handlers remain intact.
        for (String legacy : List.of("cmevent", "cmrift", "riftadmin")) {
            CommandNode<CommandSourceStack> node = d.getRoot().getChild(legacy);
            if (node == null) throw new IllegalStateException("Missing event command root: " + legacy);
            for (var child : node.getChildren()) if (built.getChild(child.getName()) == null) built.addChild(guarded(child, List.of("start","wave","phase","boss","cinematic","resume").contains(child.getName())));
        }
        LOG.log(System.Logger.Level.INFO,"CMEND_READY children="+built.getChildren().size());
    }
    private static int help(CommandSourceStack src) {
        if(!authenticated(src))return fail(src,"Требуется авторизация.");
        src.sendSuccess(() -> Component.literal("/cmend core set <1..64> — ядро на блоке под прицелом; сложность.\n/cmend core delete — удалить ядро и остановить/восстановить ивент.\n/cmend core status — позиция, размер, группа.\n/cmend start | stop | reset | resume | status\n/cmend wave <1..7> | phase <1..4> | cinematic <3|4> | special <тип>\n/cmend damage <урон> | hp <проценты> | heal [проценты] | clearmobs | despawn\n/cmend music <трек> | animation <имя> | editor | arena | selftest"),false);return 1;
    }
    private static int info(CommandSourceStack src) {
        if(!authenticated(src))return fail(src,"Требуется авторизация.");
        RiftService r=RiftService.get(); if(r==null||r.arena()==null)return fail(src,"Арена ещё не настроена.");
        Setup s=setup(r); ArenaConfig a=r.arena();
        src.sendSuccess(() -> Component.literal("Ядро: "+(s.enabled?a.core().toShortString():"удалено")+" | игроки: "+(s.players>0?s.players:"авто")+" | радиус: "+a.radius()+" | "+r.statusLine()),false);return 1;
    }
    private static int fail(CommandSourceStack src,String message) { src.sendFailure(Component.literal(message));return 0; }
    private static Field field(String n) throws ReflectiveOperationException { Field f=RiftService.class.getDeclaredField(n);f.setAccessible(true);return f; }
    private static Field arenaField() throws ReflectiveOperationException {return arenaField==null?(arenaField=field("arena")):arenaField;}
    private static Path arenaFile(RiftService r) throws ReflectiveOperationException {if(arenaFileField==null)arenaFileField=field("arenaFile");return (Path)arenaFileField.get(r);}
    private static boolean journalExists(RiftService r) throws ReflectiveOperationException {if(journalFileField==null)journalFileField=field("journalFile");return Files.exists((Path)journalFileField.get(r),LinkOption.NOFOLLOW_LINKS);}
    private static Path setupFile(RiftService r) throws ReflectiveOperationException {return arenaFile(r).resolveSibling("cmend-core.properties");}
    private static Setup setup(RiftService r) {
        if(r==null)return LEGACY;
        if(cachedService==r && cached!=null)return cached;
        Setup result=LEGACY;
        try { Path f=setupFile(r);if(Files.exists(f,LinkOption.NOFOLLOW_LINKS)) {
            if(!Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)) throw new IOException("not a regular file");
            Properties p=new Properties();try(var in=Files.newInputStream(f)){p.load(in);}
            String enabled=p.getProperty("enabled");if(!"true".equals(enabled)&&!"false".equals(enabled))throw new IOException("bad enabled");
            int players=Integer.parseInt(p.getProperty("players"));if(players<0||players>64||("true".equals(enabled)&&players<1))throw new IOException("bad count");
            result=new Setup(Boolean.parseBoolean(enabled),players,true);
        }}catch(Exception ex){LOG.log(System.Logger.Level.WARNING,"CMEND invalid settings: "+ex.getClass().getSimpleName());result=CLOSED;}
        cachedService=r;cached=result;return result;
    }
    private static void save(RiftService r,Setup settings) throws IOException,ReflectiveOperationException {
        Path target=setupFile(r);Files.createDirectories(target.getParent());Path temp=Files.createTempFile(target.getParent(),"cmend-",".tmp");
        try{Properties p=new Properties();p.setProperty("enabled",Boolean.toString(settings.enabled));p.setProperty("players",Integer.toString(settings.players));try(var out=Files.newOutputStream(temp)){p.store(out,"CopiMine /cmend");}
            Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);cachedService=r;cached=settings;
        }finally{Files.deleteIfExists(temp);}
    }
    /** Used only at difficulty formula call sites. Real roster, rewards and individual duels remain real. */
    public static int planned(int actual) {Setup s=setup(RiftService.get());return s.enabled?Math.max(actual,s.players):actual;}
    /** The signed outer arena's normal lease is asynchronous. A direct IV preview
     * reaches the cinematic immediately; let the unchanged lease finish first.
     * The original timeout, receipt and physical drift checks remain in force. */
    public static boolean bridgeMayTick(boolean ready,RiftService r) {
        return ready;
    }
    public static boolean canStart(RiftService r,ServerPlayer p) {
        if(setup(r).enabled)return true;
        if(p!=null)p.sendSystemMessage(Component.literal("Ядро удалено. Сначала /cmend core set <игроки>."));return false;
    }
    private static int set(CommandSourceStack src,int players) {
        if(!authenticated(src))return fail(src,"Требуется авторизация.");
        if(!(src.getEntity() instanceof ServerPlayer p))return fail(src,"Выполни команду в игре, глядя на блок.");
        RiftService r=RiftService.get();if(r==null||r.arena()==null)return fail(src,"Сначала настрой постоянную арену через редактор.");
        ArenaConfig old=r.arena();
        try {
            if(r.active()||journalExists(r)||!ArenaPhaseBridge.canNewAttempt(r))return fail(src,"Сначала /cmend stop: активная или незавершённая попытка.");
            if(!(p.pick(12.0,1.0f,false) instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK)return fail(src,"Посмотри на блок пола в пределах 12 блоков.");
            ServerLevel level=p.level();BlockPos hitBlock=hit.getBlockPos();
            if(hit.getDirection()!=Direction.UP && !level.getBlockState(hitBlock).is(Blocks.LODESTONE))return fail(src,"Смотри на верхнюю грань пола или блока ядра.");
            BlockPos b=level.getBlockState(hitBlock).is(Blocks.LODESTONE)?hitBlock:hitBlock.above();
            if(!old.world().equals(level.dimension().identifier().toString())||old.distanceSqr(b.getX()+0.5,b.getZ()+0.5)>Math.pow(old.radius()-2.0,2)||Math.abs(b.getY()-old.y())>4.0)return fail(src,"Блок должен быть на полу существующей малой арены.");
            if(!level.hasChunkAt(b)||(!level.getBlockState(b).isAir()&&!level.getBlockState(b).is(Blocks.LODESTONE))||!level.getBlockState(b.above()).isAir()||!level.getBlockState(b.above(2)).isAir())return fail(src,"Над блоком должно быть свободное место для ядра.");
            ArenaConfig next=new ArenaConfig(old.world(),old.x(),old.y(),old.z(),old.radius(),b.getX()+0.5,b.getY(),b.getZ()+0.5);
            // Validate existing signed map without changing its center/radius, then atomically replace configuration.
            FurnaceLease.load(FurnaceLease.dir(r),next);
            if(DungeonRiftEntry.plan==null)return fail(src,"Не настроены вход из данжа и руны; нужен действующий план арены.");
            if(DungeonRiftEntry.plan.seals().contains(b))return fail(src,"Нельзя размещать ядро поверх руны.");
            // Keep the builder's existing rune positions and the signed physical arena.
            // Every rune must remain within the original ritual envelope and have a solid support.
            for(BlockPos q:DungeonRiftEntry.plan.seals()){
                if(Math.abs(q.getY()-b.getY())>1 || q.distSqr(b)>64)
                    return fail(src,"Ядро должно находиться рядом с существующими рунами.");
                if(!level.hasChunkAt(q) || !level.getBlockState(q.below()).isFaceSturdy(level,q.below(),Direction.UP)
                    || (!level.getBlockState(q).isAir()&&!level.getBlockState(q).is(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE)))
                    return fail(src,"Одна из рун заблокирована; чужие блоки не изменены.");
            }

            Path file=arenaFile(r);
            next.save(file);arenaField().set(r,next);
            try{save(r,new Setup(true,players,true));}catch(Exception ex){old.save(file);arenaField().set(r,old);throw ex;}
            removeAt(level,old);
            if(!old.core().equals(next.core()) && level.getBlockState(old.core()).is(Blocks.LODESTONE))level.removeBlock(old.core(),false);
            syncRoute(r); if(phaseField==null)phaseField=field("phase"); phaseField.set(r,EventPhase.COLLECTING);
            DungeonRiftEntry.held=java.util.Set.of();DungeonRiftEntry.charge=0;
            DungeonRiftEntry.restore(level);maintain(src.getServer());
            src.sendSuccess(() -> Component.literal("Ядро установлено: "+b.toShortString()+". Сложность: "+players+" игроков. Сбор ресурсов; затем руны. /cmend wave 1 — админский тест."),true);return 1;
        }catch(Exception ex){LOG.log(System.Logger.Level.WARNING,"CMEND set refused: "+ex.getClass().getSimpleName());return fail(src,"Не удалось установить ядро: проверь подписанную арену и состояние события.");}
    }
    private static int delete(CommandSourceStack src) {
        if(!authenticated(src))return fail(src,"Требуется авторизация.");
        if(!(src.getEntity() instanceof ServerPlayer p))return fail(src,"Выполни команду в игре.");
        RiftService r=RiftService.get();if(r==null||r.arena()==null)return fail(src,"Арена не настроена.");
        try {
            ArenaConfig old=r.arena();
            if(r.stop(p)==0 || r.active() || journalExists(r) || !ArenaPhaseBridge.canNewAttempt(r))return fail(src,"Восстановление не завершено. Ядро не удалено.");
            save(r,CLOSED);
            resetRouteLedger();
            for(ServerLevel level:src.getServer().getAllLevels())if(old.world().equals(level.dimension().identifier().toString())){removeAt(level,old);if(DungeonRiftEntry.plan!=null)DungeonRiftEntry.removeConfirmed(level);}
            src.sendSuccess(() -> Component.literal("Ядро удалено, попытка сброшена. Геометрия арены сохранена."),true);return 1;
        }catch(Exception ex){LOG.log(System.Logger.Level.WARNING,"CMEND delete refused: "+ex.getClass().getSimpleName());return fail(src,"Удаление не завершилось; проверь /cmend status.");}
    }
    /** Reset only the event's admission attempt and hall sentries, not map plans,
     * inventories, reward history or unrelated dungeon data. No old pledge can auto-start. */
    private static void resetRouteLedger() throws IOException {
        Path ledger=DungeonRiftEntry.journal;
        if(ledger!=null){
            Files.createDirectories(ledger.getParent());
            if(Files.exists(ledger,LinkOption.NOFOLLOW_LINKS)&&!Files.isRegularFile(ledger,LinkOption.NOFOLLOW_LINKS))
                throw new IOException("unexpected admission ledger");
            Path tmp=Files.createTempFile(ledger.getParent(),"cmend-admission-",".tmp");
            try{
                Properties empty=new Properties();
                try(var out=Files.newOutputStream(tmp)){empty.store(out,"CopiMine route: reset by /cmend core delete");}
                Files.move(tmp,ledger,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(tmp);}
        }
        DungeonRiftEntry.stages.clear();DungeonRiftEntry.noticeTick.clear();
        DungeonRiftEntry.held=java.util.Set.of();DungeonRiftEntry.charge=0;DungeonRiftEntry.quiet=0;
        HallRun.resetRun();
    }
    private static List<net.minecraft.world.entity.Entity> idleAt(ServerLevel w,ArenaConfig a){return w.getEntities((net.minecraft.world.entity.Entity)null,new AABB(a.core()).inflate(4),e->e instanceof RiftMobs.Core && e.entityTags().contains(TAG));}
    private static void removeAt(ServerLevel w,ArenaConfig a){if(w.hasChunkAt(a.core()))for(var e:idleAt(w,a))e.discard();}
    private static void maintain(MinecraftServer server){
        RiftService r=RiftService.get();if(r==null||r.arena()==null)return;Setup s=setup(r);if(!s.explicit)return;
        ArenaConfig a=r.arena();for(ServerLevel w:server.getAllLevels())if(a.world().equals(w.dimension().identifier().toString())&&w.hasChunkAt(a.core())){
            if(!s.enabled||r.active()||!DungeonRiftEntry.before()){removeAt(w,a);return;}
            var existing=idleAt(w,a);if(!existing.isEmpty()){for(int i=1;i<existing.size();i++)existing.get(i).discard();return;}
            if(!w.getBlockState(a.core().above()).isAir()||!w.getBlockState(a.core().above(2)).isAir())return;
            RiftMobs.Core c=RiftMobs.CORE.create(w,EntitySpawnReason.COMMAND);if(c!=null){c.setup(0L,3);c.hp(0);c.addTag(TAG);c.setNoGravity(true);c.setPos(a.coreX(),a.coreY()+1,a.coreZ());w.addFreshEntity(c);}return;
        }
    }
    /** A tagged idle core is purely the actual placed model; it can never survive a move, delete or start. */
    public static void idleTick(RiftService r,RiftMobs.Structure e){
        if(!(e instanceof RiftMobs.Core)||!e.entityTags().contains(TAG))return;Setup s=setup(r);ArenaConfig a=r.arena();
        if(!s.explicit||!s.enabled||r.active()||!DungeonRiftEntry.before()||a==null||!a.world().equals(e.level().dimension().identifier().toString())||e.distanceToSqr(a.coreX(),a.coreY()+1,a.coreZ())>0.1)e.discard();
    }
    static void syncRoute(RiftService r){
        Setup s=setup(r);ArenaConfig a=r.arena();var plan=DungeonRiftEntry.plan;
        if(!s.explicit||!s.enabled||r.active()||a==null||plan==null)return;
        if(!plan.altar().equals(a.core()))DungeonRiftEntry.plan=new DungeonRiftEntry.Plan(plan.dimension(),plan.first(),plan.last(),a.core(),plan.seals(),plan.radius(),plan.x(),plan.y(),plan.z());
        if(r.state()==null&&r.phase()==EventPhase.UNCONFIGURED){try{if(phaseField==null)phaseField=field("phase");phaseField.set(r,EventPhase.COLLECTING);}catch(ReflectiveOperationException ex){throw new IllegalStateException(ex);}}
    }
    public static boolean routeEnabled(){RiftService r=RiftService.get();if(r==null)return true;syncRoute(r);return setup(r).enabled;}
    public static int onStartReturn(int result,RiftService r){if(result==1)onStarted(r);return result;}
    public static void onStarted(RiftService r){
        Setup s=setup(r);if(!s.explicit||!s.enabled||r.arena()==null)return;ServerLevel w=r.bossWorld();
        if(w!=null){removeAt(w,r.arena());if(DungeonRiftEntry.plan!=null)DungeonRiftEntry.removeConfirmed(w);}
    }
    public static InteractionResult idleInteract(RiftMobs.Core core,Player player,InteractionHand hand){
        if(core.level().isClientSide()||!core.entityTags().contains(TAG))return null;
        RiftService r=RiftService.get();if(r==null||!setup(r).enabled||r.active()||r.arena()==null||!DungeonRiftEntry.before())return InteractionResult.FAIL;
        if(player.level().isClientSide())return InteractionResult.SUCCESS;
        if(!(player instanceof ServerPlayer p)||!AuthModule.isAuthenticated(p))return InteractionResult.FAIL;
        BlockPos b=r.arena().core();return UseBlockCallback.EVENT.invoker().interact(player,player.level(),hand,new BlockHitResult(Vec3.atCenterOf(b),Direction.UP,b,false));
    }
}
