package me.copimine.fabric.dungeon;
import com.mojang.brigadier.context.CommandContext;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import me.copimine.dungeon.domain.Cuboid;
import me.copimine.dungeon.domain.PhysicalGatePolicy;
import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.permissions.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import static net.minecraft.commands.Commands.*;
import static me.copimine.fabric.dungeon.DungeonLayout.Kind.*;
import static me.copimine.fabric.dungeon.DungeonPlanStore.*;

public final class DungeonProgression implements DedicatedServerModInitializer {
    static final String OWN="copimine.dungeon.progression.owned", GEN="copimine.dungeon.progression.attempt:";
    static final int MAX_PARTY=10;
    static final int PATH_BUDGET=1600, ATTEMPT_LIMIT=20*60*10, COOLDOWN=30, MAX_PENDING=32;
    private static final int FOREIGN_SPAWN_LIMIT=40, PARTY_SPAWN_LIMIT=20*9;
    static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger("CopiMine Dungeon Progression");
    static DungeonLayoutAccess editor;
    private static DungeonProgression current;
    private static CompletionPort port;
    private static final List<Consumer<ClearReceipt>> completion=new ArrayList<>();

    // The safe baseline releases doors independently of optional integrations.
    public record ClearReceipt(String roomId, UUID attemptId, String dimension, List<UUID> eligible, int waves, int kills){
        public ClearReceipt{
            name(roomId);Objects.requireNonNull(attemptId);Objects.requireNonNull(dimension);
            eligible=List.copyOf(eligible);
            if(eligible.isEmpty()||eligible.size()>MAX_PARTY||eligible.stream().distinct().count()!=eligible.size()
                ||waves<1||waves>8||kills<waves||kills>72)bad("Invalid completion");
        }
    }
    public record RewardRequest(ClearReceipt clear,String rewardKey,int x,int y,int z){
        public RewardRequest{Objects.requireNonNull(clear);new Reward(rewardKey,x,y,z);}
    }
    public interface CompletionPort {
        boolean validate(ServerLevel world,String rewardKey)throws IOException;
        boolean prepare(ServerLevel world,RewardRequest req)throws IOException;
        boolean release(ServerLevel world,RewardRequest req)throws IOException;
    }
    public static void bindCompletionPort(CompletionPort adapter){
        Objects.requireNonNull(adapter);
        if(port!=null&&port!=adapter)throw new IllegalStateException("reward adapter already installed");
        port=adapter;
    }
    public static void onCompletion(Consumer<ClearReceipt> listener){completion.add(Objects.requireNonNull(listener));}
    public static void attachEditor(DungeonLayoutAccess e){editor=e;}
    public static boolean claims(DungeonLayout.Kind k,String id){
        return current!=null&&current.published.values().stream().anyMatch(p->p.uses(k,id));
    }

    private record WaveRef(Wave spec,DungeonLayout.Area region,DungeonLayout.Area spawn){}
    private record Bound(Plan plan,DungeonLayout.Area room,DungeonLayout.Area trigger,DungeonLayout.Area exit,
        List<DungeonLayout.Area> doors,List<WaveRef> waves){}
    private record Owner(Run run,int wave){}
    private static final class Door {
        final GateMotion motion;
        final List<BlockPos> mask;
        final int low;
        int row;
        Door(DungeonLayout.Area a){motion=new GateMotion(a.toggle(true));mask=cells(a);low=a.box().minY();row=a.box().maxY();}
        List<BlockPos> nextRow(){return mask.stream().filter(p->p.getY()==row).toList();}
    }
    private static final class Run {
        final UUID id=UUID.randomUUID();
        final ServerLevel level;
        final Bound b;
        final Map<UUID,ServerPlayer> party;
        final Collection<Door> closing;
        final List<BlockPos> panels;
        final Set<BlockPos> issuedPanels=new HashSet<>();
        final Set<UUID> live=new HashSet<>();
        final int started;
        int wave,issued,kills,next,ticksInClose,blockedSince=-1;
        boolean warnedSpawnBlock;
        Mob preparedBody;
        boolean closeDone=false;
        List<BlockPos> positions=List.of();
        Run(ServerLevel world,Bound b,Map<UUID,ServerPlayer> party,int now){
            this.level=world;this.b=b;this.party=Map.copyOf(party);started=now;next=now;
            panels=b.doors.stream().flatMap(d->cells(d).stream()).toList();
            var job=new ArrayList<Door>();for(var g:b.doors)job.add(new Door(g));closing=job;
        }
    }
    final Map<String,Plan> drafts=new LinkedHashMap<>(),published=new LinkedHashMap<>();
    private final Map<String,String> shapes=new HashMap<>();
    private DungeonLayout boundAgainst;
    private boolean reservationsDirty=true;
    private List<Bound> verifiedRoutes=List.of();
    private final LinkedHashMap<UUID,Debt> debts=new LinkedHashMap<>();
    private final Map<String,Run> running=new LinkedHashMap<>();
    private final Map<UUID,Owner> owners=new HashMap<>(),hazards=new HashMap<>();
    static final String HAZARD="copimine.dungeon.progression.hazard";
    private final Set<String> occupied=new HashSet<>();
    private final Map<String,Integer> rearm=new HashMap<>();
    private final Queue<Entity> stale=new ArrayDeque<>();
    private boolean ready, broken;
    private Path plans,journal;
    static String dim(ServerLevel l){return l.dimension().identifier().toString();}
    private static BlockPos min(Cuboid b){return new BlockPos(b.minX(),b.minY(),b.minZ());}
    private static BlockPos max(Cuboid b){return new BlockPos(b.maxX(),b.maxY(),b.maxZ());}
    static boolean inside(Cuboid b,BlockPos p){return b.contains(p.getX(),p.getY(),p.getZ());}
    private static List<BlockPos> cells(DungeonLayout.Area g){
        return PhysicalGatePolicy.doorMask(g.box()).stream().map(p->new BlockPos(p[0],p[1],p[2])).toList();
    }
    private static ServerLevel world(MinecraftServer server,String dim){
        for(var l:server.getAllLevels())if(dim(l).equals(dim))return l;return null;
    }
    private static boolean player(ServerPlayer p,ServerLevel l,Cuboid place){
        return p.level()==l&&p.isAlive()&&AuthModule.isAuthenticated(p)
          && (p.gameMode()==GameType.SURVIVAL||p.gameMode()==GameType.ADVENTURE)&&inside(place,p.blockPosition());
    }
    static boolean loaded(ServerLevel l,Cuboid b){
        if(!l.isInWorldBounds(min(b))||!l.isInWorldBounds(max(b)))return false;
        for(int x=b.minX()>>4;x<=b.maxX()>>4;x++)for(int z=b.minZ()>>4;z<=b.maxZ()>>4;z++)
            if(!l.hasChunkAt(new BlockPos(x<<4,b.minY(),z<<4)))return false;
        return true;
    }
    private static boolean air(ServerLevel l,BlockPos p){
        return l.isInWorldBounds(p)&&l.hasChunkAt(p)&&l.getFluidState(p).isEmpty()
            &&l.getBlockState(p).getCollisionShape(l,p).isEmpty();
    }
    static boolean deck(ServerLevel l,Cuboid b,BlockPos p){
        var floor=p.below();
        return inside(b,p)&&inside(b,p.above())&&air(l,p)&&air(l,p.above())&&
          l.isInWorldBounds(floor)&&l.hasChunkAt(floor)&&l.getFluidState(floor).isEmpty()
          &&l.getBlockState(floor).isFaceSturdy(l,floor,Direction.UP);
    }
    static Iterable<BlockPos> grid(Cuboid box){return BlockPos.betweenClosed(min(box),max(box));}
    private static Set<BlockPos> go(ServerLevel w,Cuboid b,Iterable<BlockPos> roots){
        var seen=new HashSet<BlockPos>();var todo=new ArrayDeque<BlockPos>();
        for(var p:roots)if(deck(w,b,p)&&seen.add(p.immutable()))todo.add(p.immutable());
        while(!todo.isEmpty()&&seen.size()<PATH_BUDGET){
            var from=todo.removeFirst();
            for(var d:Direction.Plane.HORIZONTAL){
                var cross=from.relative(d);
                for(int dy:new int[]{0,1,-1}){
                    var next=cross.offset(0,dy,0);
                    if(seen.contains(next)||!deck(w,b,next))continue;
                    if(dy>0&&!air(w,from.above(2))||dy<0&&!air(w,cross.above()))continue;
                    seen.add(next);todo.addLast(next);
                    break;
                }
            }
        }
        return seen;
    }
    private static boolean blocksSpawn(Entity actor){
        // Experience and loot are not bodies. Vanilla isAlive also returns true
        // for item/orb entities and would otherwise lock the only authored spawn.
        return actor instanceof LivingEntity&&actor.isAlive()&&!actor.isSpectator();
    }
    private static AABB hitbox(BlockPos p){return new AABB(p.getX()+.19,p.getY(),p.getZ()+.19,p.getX()+.81,p.getY()+1.99,p.getZ()+.81);}
    private static List<BlockPos> pick(ServerLevel w,WaveRef wr,Set<BlockPos> reachable,boolean dynamic){
        var out=new ArrayList<BlockPos>();
        for(var cursor:grid(wr.spawn.box())){
            var p=cursor.immutable();
            if(reachable.contains(p)&&DungeonMobRules.fits(w,wr.spec.mob(),p)&&(!dynamic||w.getEntities((Entity)null,DungeonMobRules.box(wr.spec.mob(),p).minmax(hitbox(p)),DungeonProgression::blocksSpawn).isEmpty()))out.add(p);
        }
        out.sort(Comparator.comparingLong(BlockPos::asLong));return List.copyOf(out);
    }
    private static DungeonLayout.Area want(DungeonLayout layout,DungeonLayout.Kind kind,String id){
        var a=layout.find(kind,id);
        if(a==null||kind!=GATE&&!a.enabled()||kind==GATE&&a.enabled())bad("Нет разрешённой области или ворота не в открытом состоянии: "+kind+"."+id);
        return a;
    }
    private static void sub(DungeonLayout.Area room,DungeonLayout.Area a,int volume){
        if(!room.dimension().equals(a.dimension())||!room.box().contains(a.box())||(long)a.box().sizeX()*a.box().sizeY()*a.box().sizeZ()>volume)
            bad("Неподходящий объём вне своей комнаты: "+a.key());
    }
    private static Bound bind(Plan p){
        if(editor==null||editor.copimineProgressionLayout()==null)bad("Редактор данжа не готов");
        return bind(p,editor.copimineProgressionLayout());
    }
    private static Bound bind(Plan p,DungeonLayout l){
        if(p.waves().isEmpty())bad("Сначала добавьте хотя бы одну волну");
        var room=want(l,ROOM,p.room());var t=want(l,TRIGGER,p.trigger());var exit=want(l,EXIT,p.exit());
        var rr=room.box();
        if(rr.sizeX()>32||rr.sizeY()>16||rr.sizeZ()>32)bad("Размер комнаты стенда до 32×16×32");
        if((long)rr.sizeX()*rr.sizeY()*rr.sizeZ()>32*12*32)bad("Объём комнаты стенда до 12 288 блоков");
        sub(room,t,128);sub(room,exit,128);
        if(t.box().intersects(exit.box()))bad("Триггер и выход пересекаются");
        var gates=new ArrayList<DungeonLayout.Area>();gates.add(want(l,GATE,p.entrance()));
        if(!p.exitGate().equals("-"))gates.add(want(l,GATE,p.exitGate()));
        for(var g:gates){sub(room,g,32);
            if(g.box().intersects(t.box())||g.box().intersects(exit.box()))bad("Оставьте отдельный проём между площадками");
        }
        if(gates.size()==2&&gates.get(0).box().intersects(gates.get(1).box()))bad("Проёмы пересекаются");
        var waves=new ArrayList<WaveRef>();
        for(var spec:p.waves()){
            var wz=want(l,WAVE,spec.area());var sp=want(l,SPAWN,spec.spawn());
            sub(room,wz,32*12*32);sub(room,sp,128);
            if(!wz.box().contains(sp.box())||sp.box().intersects(t.box())||sp.box().intersects(exit.box())||
                gates.stream().anyMatch(g->g.box().intersects(sp.box())))bad("SPAWN внутри своей WAVE, отдельно от входа, дверей и выхода");
            waves.add(new WaveRef(spec,wz,sp));
        }
        if(p.reward()!=null&&!inside(exit.box(),new BlockPos(p.reward().x(),p.reward().y(),p.reward().z())))
            bad("Якорь награды должен быть в указанном EXIT");
        return new Bound(p,room,t,exit,List.copyOf(gates),List.copyOf(waves));
    }
    private static void validate(Bound br,ServerLevel w,Iterable<BlockPos> roots,boolean dynamic)throws IOException{
        if(!br.room.dimension().equals(dim(w))||!loaded(w,br.room.box()))bad("Комната или её чанки не готовы");
        if(br.doors.stream().anyMatch(g->!new GateMotion(g).empty(w)||!new GateMotion(g.toggle(true)).safe(w)))bad("Ворота заняты; запуск не запирает игроков");
        var paths=go(w,br.room.box(),roots);
        boolean exit=false;for(var p:grid(br.exit.box()))if(paths.contains(p)){exit=true;break;}
        if(!exit)bad("Нет опоры или открытого пути к EXIT");
        for(var wave:br.waves)if(pick(w,wave,paths,dynamic).size()<Math.min(br.plan.liveCap(),wave.spec.count()))
            bad("Нет достаточно доступных площадок SPAWN для "+wave.spec.area());
        if(br.plan.reward()!=null&&(port==null||!port.validate(w,br.plan.reward().key())))
            bad("Не подключена проверенная персональная выдача");
    }
    private static String shape(Bound p){
        var rows=new ArrayList<DungeonLayout.Area>();
        rows.add(p.room);rows.add(p.trigger);rows.add(p.exit);rows.addAll(p.doors);
        p.waves.forEach(w->{rows.add(w.region);rows.add(w.spawn);});
        var result=new StringBuilder();for(var a:rows){
            var b=a.box();result.append(a.key()).append('|').append(a.dimension()).append('|').append(a.enabled()).append('|')
                .append(b.minX()).append(',').append(b.minY()).append(',').append(b.minZ()).append(':')
                .append(b.maxX()).append(',').append(b.maxY()).append(',').append(b.maxZ()).append('\n');
        }
        try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                 .digest(result.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    void savePlans()throws IOException{
        var fixed=published.values().stream().map(p->new Published(p,shapes.get(p.id()))).toList();
        write(plans,new Definitions(new ArrayList<>(drafts.values()),fixed));
    }
    private void saveDebt()throws IOException{write(journal,debts.values().toArray(Debt[]::new));}
    private void load(MinecraftServer server){
        try{
            if(editor==null)throw new IOException("Missing native DungeonModule link");
            var dir=server.getWorldPath(LevelResource.ROOT).resolve("data/copimine-dungeon-progression");
            plans=dir.resolve("plans.json");journal=dir.resolve("gate-journal.json");
            var rows=loadDebt();
            for(var d:rows){if(debts.putIfAbsent(d.attempt(),d)!=null)throw new IOException("Duplicate gate debt");}
            var data=DungeonPlanStore.load(plans,Definitions.class,new Definitions(List.of(),List.of()));
            for(var q:data.published()){
                var p=q.plan();
                if(published.putIfAbsent(p.id(),p)!=null)throw new IOException("Duplicate published");
                shapes.put(p.id(),q.shapeSha());
            }
            for(var p:data.drafts())if(drafts.putIfAbsent(p.id(),p)!=null)throw new IOException("Duplicate draft");
            // Do not let the old name-matching gate controller reconcile these runtime-owned doors.
            editor.copimineProgressionLayout().all().stream().filter(a->a.kind()==GATE&&claims(GATE,a.name()))
                .forEach(a->editor.copimineProgressionLegacyMoves().remove(a.name()));
            ready=true;
        }catch(IOException|RuntimeException e){broken=true;LOG.error("Dungeon progression unavailable; no new gates may be closed",e);}
    }
    private Debt[] loadDebt()throws IOException{
        var rows=DungeonPlanStore.load(journal,Debt[].class,new Debt[0]);
        if(rows.length>MAX_PENDING)throw new IOException("Excessive saved debt");
        return rows;
    }
    private void start(Bound b,ServerLevel w,Map<UUID,ServerPlayer> party,int now)throws IOException{
        if(party.isEmpty()||party.size()>MAX_PARTY||running.size()>=4||debts.size()>=MAX_PENDING
           ||debts.values().stream().anyMatch(d->d.room().equals(b.plan.id()))||
           running.values().stream().anyMatch(r->r.party.keySet().stream().anyMatch(party::containsKey)))return;
        if(b.doors.stream().anyMatch(a->editor.copimineProgressionLegacyMoves().containsKey(a.name())))
            bad("Дождитесь открытия прежней редакторской двери");
        validate(b,w,party.values().stream().map(ServerPlayer::blockPosition).toList(),true);
        var r=new Run(w,b,party,now);
        debts.put(r.id,new Debt(r.id,b.plan.id(),dim(w),List.of(),null,false));
        try{saveDebt();}catch(IOException e){debts.remove(r.id);throw e;}
        running.put(b.plan.id(),r);
        note(r,"Врата закрываются. Волна 1/"+b.waves.size());
    }
    private static void note(Run r,String s){r.party.values().forEach(p->p.sendSystemMessage(Component.literal(s)));}
    private boolean validPlayer(Run r,ServerPlayer p){
        return r.party.get(p.getUUID())==p&&player(p,r.level,r.b.room.box());
    }
    private boolean allow(LivingEntity who,DamageSource cause,float amount){
        if(!(who.level() instanceof ServerLevel))return true;
        Owner victim=owners.get(who.getUUID());
        if(victim!=null){
            return victim.wave==victim.run.wave&&victim.run.closeDone&&cause.getEntity() instanceof ServerPlayer p&&validPlayer(victim.run,p);
        }
        Owner attacker=cause.getEntity()==null?null:owners.get(cause.getEntity().getUUID());
        if(attacker==null&&cause.getDirectEntity()!=null)attacker=hazards.get(cause.getDirectEntity().getUUID());
        // Projectile/fang remains scoped even if the native body died before contact.
        if(attacker==null&&(cause.getDirectEntity()!=null&&cause.getDirectEntity().entityTags().contains(HAZARD)
             ||cause.getEntity()!=null&&cause.getEntity().entityTags().contains(OWN)))return false;
        if(attacker!=null)return who instanceof ServerPlayer p&&attacker.wave==attacker.run.wave&&validPlayer(attacker.run,p);
        return true;
    }
    private void death(LivingEntity body,DamageSource cause){
        var o=owners.get(body.getUUID());if(o==null)return;
        var r=o.run;
        if(o.wave==r.wave&&running.get(r.b.plan.id())==r&&body.entityTags().contains(GEN+r.id)&&cause.getEntity() instanceof ServerPlayer p&&validPlayer(r,p)
           &&r.live.remove(body.getUUID())){owners.remove(body.getUUID());r.kills++;}
    }
    private void spawned(ServerLevel w,Entity e){
        if(e instanceof net.minecraft.world.entity.TraceableEntity t&&t.getOwner()!=null){
            var o=owners.get(t.getOwner().getUUID());
            if(o!=null){e.addTag(HAZARD);e.addTag(GEN+o.run.id);hazards.put(e.getUUID(),o);}
        }
        if(e.entityTags().contains(OWN)&&!owners.containsKey(e.getUUID())||e.entityTags().contains(HAZARD)&&!hazards.containsKey(e.getUUID()))stale.add(e);
    }
    static boolean scopedMob(Entity e){return e!=null&&e.entityTags().contains(OWN);}
    public static boolean allowedDungeonTarget(Entity actor,Entity victim){
       if(!scopedMob(actor))return true;if(current==null)return false;var o=current.owners.get(actor.getUUID());
       return o!=null&&victim instanceof ServerPlayer p&&o.wave==o.run.wave&&current.validPlayer(o.run,p);
    }
    public static boolean allowedProjectile(Entity e,Entity victim){
        if(current==null||!e.entityTags().contains(HAZARD))return true;
        var o=current.hazards.get(e.getUUID());return o!=null&&victim instanceof ServerPlayer p&&o.wave==o.run.wave&&current.validPlayer(o.run,p);
    }
    public static float ownedDamage(LivingEntity victim,DamageSource cause,float raw){
       if(current==null||!(victim instanceof ServerPlayer p)||!Float.isFinite(raw)||raw<=0)return raw;
       Owner o=cause.getEntity()==null?null:current.owners.get(cause.getEntity().getUUID());
       if(o==null&&cause.getDirectEntity()!=null)o=current.hazards.get(cause.getDirectEntity().getUUID());
       if(o==null||o.wave!=o.run.wave||!current.validPlayer(o.run,p))return raw;
       double configured=o.run.b.waves.get(o.wave).spec.damage();
       return configured>0?(float)configured:raw;
    }
    public static void dungeonDarkness(Entity actor,net.minecraft.world.phys.Vec3 at,int range){
       if(current==null)return;var o=current.owners.get(actor.getUUID());if(o==null||o.wave!=o.run.wave)return;
       for(var p:o.run.party.values())if(current.validPlayer(o.run,p)&&p.position().distanceToSqr(at)<=range*range){
          var existing=p.getEffect(net.minecraft.world.effect.MobEffects.DARKNESS);
          if(existing==null||existing.getDuration()<=200)p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DARKNESS,260,0,false,false),actor);
       }
    }
    private void cleanHazards(Run r){
        for(var it=hazards.entrySet().iterator();it.hasNext();){var h=it.next();if(h.getValue().run!=r)continue;
            var e=r.level.getEntity(h.getKey());if(e!=null)e.discard();it.remove();}
    }
    private void progress(MinecraftServer s,Run r,int now)throws IOException{
        if(now-r.started>ATTEMPT_LIMIT||!loaded(r.level,r.b.room.box())||r.party.values().stream()
           .anyMatch(p->!validPlayer(r,p)||s.getPlayerList().getPlayer(p.getUUID())!=p)){
            end(r,"Участник ушёл, опора недоступна или срок истёк",false);return;
        }
        if(!r.closeDone){
            if(now<r.next)return;
            r.next=now+3;r.ticksInClose+=3;
            if(r.ticksInClose>80||r.closing.stream().anyMatch(g->!g.motion.safe(r.level))||
               r.panels.stream().anyMatch(p->!r.issuedPanels.contains(p)&&!r.level.getBlockState(p).isAir())){
                end(r,"В проёме помеха",false);return;
            }
            var old=debts.get(r.id);
            var proposed=new LinkedHashSet<>(old.cells());
            var rows=new ArrayList<BlockPos>();
            for(var g:r.closing)rows.addAll(g.nextRow());
            if(rows.isEmpty()||rows.stream().anyMatch(p->!r.level.getBlockState(p).isAir())){
                end(r,"Не удалось подтвердить собственный ряд ворот",false);return;
            }
            rows.forEach(p->proposed.add(p.asLong()));
            // The durable fence covers this actual next row, not any future row.
            // No other actor runs between this preflight/journal and GateMotion on the server thread.
            debts.put(r.id,old.withCells(List.copyOf(proposed)));
            try{saveDebt();}catch(IOException e){debts.put(r.id,old);throw e;}
            r.issuedPanels.addAll(rows);
            for(var i=r.closing.iterator();i.hasNext();){
                var g=i.next();var row=g.nextRow();
                boolean finished=g.motion.step(r.level);g.row--;
                if(row.stream().anyMatch(p->r.level.getBlockState(p).getBlock()!=RuneGate.PANEL)||finished!=(g.row<g.low)){
                    end(r,"Нативные ворота не подтвердили свой ряд",false);return;
                }
                if(finished)i.remove();
            }
            if(!r.closing.isEmpty())return;
            if(r.panels.stream().anyMatch(p->r.level.getBlockState(p).getBlock()!=RuneGate.PANEL)){end(r,"Не удалось закрыть проём",false);return;}
            r.closeDone=true;r.next=now+5;
        }
        if(r.panels.stream().anyMatch(p->r.level.getBlockState(p).getBlock()!=RuneGate.PANEL)){
            end(r,"Проём больше не принадлежит попытке",false);return;
        }
        for(var id:r.live){
            var mob=r.level.getEntity(id);
            if(!(mob instanceof Mob living)||!living.isAlive()||!living.entityTags().contains(GEN+r.id)||!inside(r.b.room.box(),living.blockPosition())){
                end(r,"Враг исчез без подтверждённой победы",false);return;
            }
            var p=r.party.values().stream().filter(x->validPlayer(r,x)).min(Comparator.comparingDouble(living::distanceToSqr)).orElseThrow();
            DungeonMobRules.target(living,p,r.b.room.box(),now);
        }
        var wave=r.b.waves.get(r.wave);
        if(r.issued==wave.spec.count()&&r.live.isEmpty()){
            if(r.wave+1==r.b.waves.size()){end(r,"Зачистка завершена. Выход открыт",true);return;}
            cleanHazards(r);r.wave++;r.issued=0;r.positions=List.of();r.next=now+COOLDOWN;resetSpawnWait(r);
            note(r,"Волна "+(r.wave+1)+"/"+r.b.waves.size());return;
        }
        if(now<r.next||r.live.size()>=r.b.plan.liveCap()||r.issued>=wave.spec.count())return;
        r.next=now+5;
        if(r.positions.isEmpty()){
            var paths=go(r.level,r.b.room.box(),r.party.values().stream().map(ServerPlayer::blockPosition).toList());
            r.positions=pick(r.level,wave,paths,false);
        }
        if(r.positions.isEmpty()){waitSpawn(r,now,false);return;}
        var body=r.preparedBody==null?DungeonMobRules.create(r.level,wave.spec):r.preparedBody;
        if(body==null){end(r,"Не удалось создать врага",false);return;}
        r.preparedBody=body;
        boolean anyPartyBlock=false, anyOtherBlock=false, found=false;
        for(var pos:r.positions){
            if(!deck(r.level,r.b.room.box(),pos)){anyOtherBlock=true;continue;}
            body.snapTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
            var bb=body.getBoundingBox();
            if(!DungeonMobRules.within(r.b.room.box(),bb)||!r.level.noBlockCollision(body,bb)||!r.level.noBorderCollision(body,bb)){
                anyOtherBlock=true;continue;
            }
            // Preserve the adult-Zombie body requirement and also notice native physical props
            // that a LivingEntity-only query would miss; loose loot/XP remain harmless.
            var occupied=r.level.getEntities(body,bb.minmax(hitbox(pos)).inflate(1.0E-7),
                e->!e.isSpectator()&&(blocksSpawn(e)||body.canCollideWith(e)));
            if(occupied.isEmpty()){
                if(r.level.noCollision(body,bb)){found=true;break;}
                anyOtherBlock=true;continue;
            }
            if(occupied.stream().allMatch(e->e instanceof ServerPlayer pl&&validPlayer(r,pl)))
                anyPartyBlock=true;
            else anyOtherBlock=true;
        }
        // Any viable signed cell is always preferred over waiting. An actual prop,
        // obstruction, invalid deck or stranger never upgrades the old failure budget.
        if(!found){waitSpawn(r,now,anyPartyBlock&&!anyOtherBlock);return;}
        // A Warden created directly from EntityType needs its native dig cooldown initialized.
        // EVENT is not TRIGGERED, so this does not add an unsolicited emerging cutscene.
        if(body instanceof net.minecraft.world.entity.monster.warden.Warden warden)
            warden.finalizeSpawn(r.level,r.level.getCurrentDifficultyAt(warden.blockPosition()),EntitySpawnReason.EVENT,null);
        body.addTag(OWN);body.addTag(GEN+r.id);body.setPersistenceRequired();body.setCanPickUpLoot(false);
        var id=body.getUUID();owners.put(id,new Owner(r,r.wave));
        if(!r.level.addFreshEntity(body)){owners.remove(id);end(r,"Враг не появился",false);return;}
        r.live.add(id);r.issued++;resetSpawnWait(r);
    }
    private static void resetSpawnWait(Run r){
        r.blockedSince=-1;r.warnedSpawnBlock=false;r.preparedBody=null;
    }
    private void waitSpawn(Run r,int now,boolean partyOnly)throws IOException{
        if(!r.live.isEmpty()){r.blockedSince=-1;r.warnedSpawnBlock=false;return;}
        if(r.blockedSince<0)r.blockedSince=now;
        if(partyOnly&&!r.warnedSpawnBlock){
            r.warnedSpawnBlock=true;
            note(r,"Отойдите с площадки появления врагов. Если она останется занята, ворота откроются.");
            LOG.info("DUN_PROGRESSION_SPAWN_WAIT room={} attempt={} wave={} partyOnly=true limitTicks={}",
                r.b.plan.id(),r.id,r.wave+1,PARTY_SPAWN_LIMIT);
        }
        // A switch in blocker type never renews the original absolute wait clock.
        int max=partyOnly?PARTY_SPAWN_LIMIT:FOREIGN_SPAWN_LIMIT;
        if(now-r.blockedSince>=max)end(r,partyOnly?"Площадка появления осталась занята, выход открыт"
            :"Подписанная зона спавна недоступна",false);
    }
    private boolean releasePanels(ServerLevel l,Debt d){
        boolean complete=true;
        for(long n:d.cells()){
            var p=BlockPos.of(n);
            if(!l.isInWorldBounds(p)||!l.hasChunkAt(p)){complete=false;continue;}
            if(l.getBlockState(p).getBlock()==RuneGate.PANEL){
                l.setBlock(p,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE);
                if(l.getBlockState(p).getBlock()==RuneGate.PANEL)complete=false;
            }
        }
        return complete;
    }
    private boolean settle(MinecraftServer server,Debt d)throws IOException{
        var l=world(server,d.dimension());if(l==null)return false;
        boolean prepared=false;
        if(d.reward()!=null&&port!=null){
            try{prepared=port.prepare(l,d.reward());}
            catch(IOException|RuntimeException e){LOG.warn("Dungeon reward remains pending for {}",d.attempt());}
        }
        // Do not leave a player locked behind a door because a mailbox is offline.
        if(!d.gateFlushed()){
            boolean open=releasePanels(l,d);if(!open)return false;
            // Do not erase recovery evidence or release a reward until the opened
            // native block state is flushed; an older saved closed chunk could return.
            if(!d.cells().isEmpty())l.getChunkSource().save(true);
            if(d.reward()!=null){
                var old=d;d=d.flushed();debts.put(d.attempt(),d);
                try{saveDebt();}catch(IOException e){debts.put(old.attempt(),old);throw e;}
            }
        }
        if(d.reward()!=null&&(!prepared||!port.release(l,d.reward())))return true;
        debts.remove(d.attempt());
        try{saveDebt();}catch(IOException e){debts.put(d.attempt(),d);throw e;}
        return true;
    }
    private void end(Run r,String text,boolean clear)throws IOException{
        if(running.remove(r.b.plan.id())!=r)return;
        LOG.info("DUN_PROGRESSION_END room={} clear={} wavesReached={} kills={} reason={}",r.b.plan.id(),clear,r.wave+1,r.kills,text);
        rearm.put(r.b.plan.id(),r.level.getServer().getTickCount()+60);
        for(var id:r.live){owners.remove(id);var e=r.level.getEntity(id);if(e!=null&&e.entityTags().contains(GEN+r.id))e.discard();}
        r.live.clear();cleanHazards(r);
        var debt=debts.get(r.id);
        ClearReceipt receipt=null;
        if(clear){
            var eligible=r.party.values().stream().filter(p->validPlayer(r,p)).map(ServerPlayer::getUUID).sorted().toList();
            if(!eligible.isEmpty()){
                receipt=new ClearReceipt(r.b.plan.id(),r.id,dim(r.level),eligible,r.b.waves.size(),r.kills);
                var prize=r.b.plan.reward();if(prize!=null){
                    var next=debt.withReward(new RewardRequest(receipt,prize.key(),prize.x(),prize.y(),prize.z()));
                    debts.put(r.id,next);
                    try{saveDebt();debt=next;}catch(IOException ex){
                        debts.put(r.id,debt);receipt=null;LOG.warn("Unable to persist dungeon completion {}; opening without paying",r.id);
                    }
                }
            }
        }
        boolean open=debt==null||settle(r.level.getServer(),debt);
        note(r,receipt!=null&&open?text:clear&&!open?"Выход восстанавливается":"Попытка остановлена: "+text);
        if(receipt!=null&&open)for(var cb:List.copyOf(completion)){try{cb.accept(receipt);}catch(RuntimeException e){LOG.warn("Completion listener failed",e);}}
    }
    private List<Bound> routes(){
        var layout=editor.copimineProgressionLayout();
        if(layout==boundAgainst&&!reservationsDirty)return verifiedRoutes;
        var valid=new ArrayList<Bound>();
        for(var plan:published.values()){
            try{
                var br=bind(plan);
                if(shape(br).equals(shapes.get(plan.id())))valid.add(br);
            }catch(RuntimeException invalid){LOG.debug("Published route {} invalidated on editor snapshot change",plan.id(),invalid);}
        }
        boundAgainst=layout;reservationsDirty=false;verifiedRoutes=List.copyOf(valid);
        var retained=valid.stream().map(x->x.plan.id()).collect(java.util.stream.Collectors.toSet());
        occupied.retainAll(retained);
        return verifiedRoutes;
    }
    private void tick(MinecraftServer s){
        for(int q=0;q<32&&!stale.isEmpty();q++){var e=stale.remove();if(e.entityTags().contains(OWN)&&!owners.containsKey(e.getUUID())||e.entityTags().contains(HAZARD)&&!hazards.containsKey(e.getUUID()))e.discard();}
        int now=s.getTickCount();
        for(var it=hazards.entrySet().iterator();it.hasNext();){var h=it.next();var o=h.getValue();var e=o.run.level.getEntity(h.getKey());
          if(e==null){it.remove();continue;}if(o.wave!=o.run.wave||!inside(o.run.b.room.box(),e.blockPosition())||!running.containsKey(o.run.b.plan.id())){e.discard();it.remove();}}
        studio.tick(now);
        for(var d:List.copyOf(debts.values()))if(now%40==0&&running.values().stream().noneMatch(r->r.id.equals(d.attempt())))
            try{settle(s,d);}catch(IOException|RuntimeException e){LOG.warn("Dungeon gate/reward recovery pending {}",d.attempt());}
        if(!ready||broken)return;
        for(var r:List.copyOf(running.values()))try{progress(s,r,now);}
            catch(IOException|RuntimeException e){try{end(r,"Сбой планировки",false);}catch(IOException|RuntimeException ignored){}LOG.warn("Dungeon progression failed for {}",r.b.plan.id(),e);}
        // Observe actual short trigger contact every native tick. Bounds and published
        // fingerprint verification are cached by immutable layout/explicit publication.
        for(var br:routes()){
            var p=br.plan;
            try{
                var w=world(s,br.room.dimension());if(w==null)continue;
                Map<UUID,ServerPlayer> present=new LinkedHashMap<>();
                for(var pl:w.players())if(player(pl,w,br.trigger.box()))present.put(pl.getUUID(),pl);
                if(present.isEmpty()){occupied.remove(p.id());continue;}
                if(running.containsKey(p.id())||now<rearm.getOrDefault(p.id(),0)||!occupied.add(p.id()))continue;
                try{start(br,w,present,now);}
                catch(IllegalArgumentException ex){present.values().forEach(pl->pl.sendSystemMessage(Component.literal(ex.getMessage())));}
            }catch(RuntimeException|IOException e){LOG.debug("Dungeon route {} unavailable",p.id(),e);}
        }
    }
    private void stop(MinecraftServer s){
        for(var r:List.copyOf(running.values()))try{end(r,"Остановка сервера",false);}catch(IOException|RuntimeException ignored){}
        ready=false;broken=false;boundAgainst=null;reservationsDirty=true;verifiedRoutes=List.of();owners.clear();hazards.clear();studio.reset();running.clear();drafts.clear();published.clear();shapes.clear();debts.clear();occupied.clear();rearm.clear();stale.clear();
    }
    Plan draft(String id){name(id);var p=drafts.get(id);if(p==null)bad("Черновик не найден");return p;}
    void persistDraft(Plan p)throws IOException{
        var old=drafts.put(p.id(),p);
        try{savePlans();}catch(IOException|RuntimeException e){if(old==null)drafts.remove(p.id());else drafts.put(p.id(),old);throw e;}
    }
    private void publish(Plan p,ServerLevel w,boolean verify)throws IOException{
        var b=bind(p);validate(b,w,grid(b.trigger.box()),false);
        if(published.containsKey(p.id()))bad("Сначала снимите предыдущую публикацию");
        for(var existing:published.values()){
            var ex=bind(existing);
            if(b.room.dimension().equals(ex.room.dimension())&&b.room.box().intersects(ex.room.box()))bad("Опубликованные комнаты не должны пересекаться");
        }
        if(b.doors.stream().anyMatch(a->editor.copimineProgressionLegacyMoves().containsKey(a.name())))bad("Сначала дождитесь открытия ворот");
        if(verify)return;
        published.put(p.id(),p);shapes.put(p.id(),shape(b));
        try{savePlans();}catch(IOException|RuntimeException e){published.remove(p.id());shapes.remove(p.id());throw e;}reservationsDirty=true;
    }
    final DungeonStudio studio=new DungeonStudio(this);
    boolean locked(String id){return published.containsKey(id)||running.containsKey(id)||debts.values().stream().anyMatch(d->d.room().equals(id));}
    boolean published(String id){return published.containsKey(id);}
    void studioValidate(Plan p,DungeonLayout l,ServerLevel w)throws IOException{
       var b=bind(p,l);validate(b,w,grid(b.trigger.box()),false);
       for(var existing:published.values()){var ex=bind(existing,l);
          if(ex.room.dimension().equals(b.room.dimension())&&ex.room.box().intersects(b.room.box()))bad("Пересечение с опубликованной комнатой");}
    }
    List<DungeonStudio.Mark> studioMarks(Plan p,DungeonLayout l,ServerLevel w){
       try{var b=bind(p,l);if(!b.room.dimension().equals(dim(w))||!loaded(w,b.room.box()))return List.of();
           var paths=go(w,b.room.box(),grid(b.trigger.box()));var marks=new ArrayList<DungeonStudio.Mark>();
           for(var wave:b.waves)for(var pos:pick(w,wave,paths,false)){if(marks.size()>=64)return List.copyOf(marks);marks.add(new DungeonStudio.Mark(wave.spec.mob(),pos.getX(),pos.getY(),pos.getZ()));}
           return List.copyOf(marks);
       }catch(IllegalArgumentException ex){return List.of();}
    }
    private int command(CommandContext<CommandSourceStack> c,String op,String argument)throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var src=c.getSource();var admin=src.getPlayerOrException();
        if(!AuthModule.isAuthenticated(admin)||!admin.permissions().hasPermission(Permissions.COMMANDS_ADMIN)){
            src.sendFailure(Component.literal("Нужен авторизованный администратор."));return 0;
        }
        if(!ready||broken){src.sendFailure(Component.literal("Данж ещё не готов."));return 0;}
        var a=argument.isBlank()?new String[0]:argument.trim().split("\\s+");String answer;
        try{
            switch(op){
                case "draft"->{arity(a,7);if(locked(a[0])||drafts.containsKey(a[0]))bad("Имя уже используется");persistDraft(new Plan(a[0],a[1],a[2],a[3],a[4],a[5],Integer.parseInt(a[6]),List.of(),null));answer="Черновик "+a[0]+" сохранён";}
                case "rebind"->{arity(a,7);if(locked(a[0]))bad("Снимите публикацию");
                    var q=draft(a[0]).rebind(a[1],a[2],a[3],a[4],a[5],Integer.parseInt(a[6]));
                    if(!q.waves().isEmpty())studioValidate(q,editor.copimineProgressionLayout(),admin.level());persistDraft(q);answer="Связи комнаты обновлены";}
                case "reward-at"->{arity(a,5);if(locked(a[0]))bad("Снимите публикацию");var q=draft(a[0]);
                    var pos=new BlockPos(Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]));
                    var exit=want(editor.copimineProgressionLayout(),EXIT,q.exit());
                    if(!exit.dimension().equals(dim(admin.level()))||!inside(exit.box(),pos)||!admin.level().hasChunkAt(pos))bad("Якорь награды внутри EXIT этой комнаты");
                    var reward=new Reward(a[1],pos.getX(),pos.getY(),pos.getZ());if(port==null||!port.validate(admin.level(),reward.key()))bad("Недоступная таблица добычи");
                    persistDraft(q.reward(reward));answer="Персональный якорь награды установлен";}
                case "wave","wave-replace"->{boolean replace=op.equals("wave-replace");int first=replace?1:0;
                    if(a.length!=5+first&&a.length!=8+first)bad("Укажите план / WAVE / SPAWN / моб / число [HP урон скорость]");
                    var p=draft(a[0]);if(locked(p.id()))bad("Снимите публикацию перед редактированием");
                    var wv=new Wave(a[1+first],a[2+first],a[3+first],Integer.parseInt(a[4+first]),
                         a.length==8+first?Double.parseDouble(a[5+first]):0,a.length==8+first?Double.parseDouble(a[6+first]):0,a.length==8+first?Double.parseDouble(a[7+first]):0);
                    persistDraft(replace?p.replace(Integer.parseInt(a[1]),wv):p.append(wv));answer=replace?"Волна изменена":"Волна добавлена в конец";}
                case "wave-remove","wave-move"->{arity(a,op.equals("wave-remove")?2:3);if(locked(a[0]))bad("Снимите публикацию");
                    var q=draft(a[0]);int i=Integer.parseInt(a[1]);persistDraft(op.equals("wave-remove")?q.remove(i):q.move(i,Integer.parseInt(a[2])));answer="Порядок волн обновлён";}
                case "delete-draft"->{arity(a,2);if(!a[1].equals("confirm")||locked(a[0]))bad("Подтвердите удаление неопубликованного плана");var q=draft(a[0]);drafts.remove(q.id());
                    try{savePlans();}catch(IOException e){drafts.put(q.id(),q);throw e;}answer="Черновик удалён, зоны и блоки сохранены";}
                case "clear-waves"->{arity(a,1);if(locked(a[0]))bad("Снимите публикацию");persistDraft(draft(a[0]).reset());answer="Волны черновика очищены";}
                case "reward"->{arity(a,2);if(locked(a[0]))bad("Снимите публикацию");var p=admin.blockPosition();persistDraft(draft(a[0]).reward("-".equals(a[1])?null:new Reward(a[1],p.getX(),p.getY(),p.getZ())));answer="Персональная награда черновика обновлена";}
                case "validate","publish"->{arity(a,1);publish(draft(a[0]),admin.level(),op.equals("validate"));answer=op.equals("publish")?"Опубликовано: "+a[0]:"Отмеченные зоны доступны; черновик не опубликован";}
                case "unpublish"->{arity(a,1);var id=a[0];if(running.containsKey(id)||debts.values().stream().anyMatch(d->d.room().equals(id)))bad("Сначала завершите активную попытку/восстановление");
                    var old=published.remove(id);if(old==null)bad("Публикация не найдена");
                    var sig=shapes.remove(id);
                    try{savePlans();}catch(IOException|RuntimeException e){published.put(id,old);shapes.put(id,sig);throw e;}occupied.remove(id);reservationsDirty=true;answer="Публикация снята";}
                case "abort"->{arity(a,1);var r=running.get(a[0]);if(r==null)bad("Активная попытка не найдена");end(r,"Остановлено администратором",false);answer="Остановка обработана";}
                case "status"->{arity(a,0);answer="Черновики: "+drafts.keySet()+" · опубликовали: "+published.keySet()+" · бой: "+running.keySet()+" · ожидают восстановления: "+debts.size();}
                default->{answer=studio.command(admin,op,a);}
            }
        }catch(IOException|IllegalArgumentException e){var msg=e instanceof IOException?"Не удалось безопасно сохранить действие":e.getMessage();src.sendFailure(Component.literal(msg));studio.error(admin,msg);return 0;}
        if(Set.of("draft","rebind","reward-at","wave","wave-replace","wave-remove","wave-move","delete-draft","reward","clear-waves","publish","unpublish","validate").contains(op))studio.refresh(admin);
        src.sendSuccess(()->Component.literal(answer),false);return 1;
    }
    private static void arity(String[] a,int n){if(a.length!=n)bad("Неправильное количество аргументов (нужно "+n+")");}
    @Override public void onInitializeServer(){
        current=this;
        DungeonLootAdapter.install(this);
        ServerLifecycleEvents.SERVER_STARTED.register(this::load);
        ServerLifecycleEvents.SERVER_STOPPING.register(this::stop);
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(this::allow);
        ServerLivingEntityEvents.AFTER_DEATH.register(this::death);
        ServerEntityEvents.ENTITY_LOAD.register((entity,l)->spawned(l,entity));
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var node=literal("dunencounter").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)));
            node.then(literal("status").executes(c->command(c,"status","")));
            node.then(literal("studio").executes(c->command(c,"studio","")));
            node.then(literal("undo-clone").executes(c->command(c,"undo-clone","")));
            node.then(literal("arena-review").executes(c->command(c,"arena-review","")));
            node.then(literal("chest-clear").executes(c->command(c,"chest-clear","")));
            for(var op:List.of("draft","rebind","reward-at","wave","wave-replace","wave-remove","wave-move","delete-draft","clear-waves","reward","validate","publish","unpublish","abort","studio-select","clone-preview","clone-commit","chest-preview","arena-role","arena-sign"))
                node.then(literal(op).then(argument("spec",StringArgument.greedyString()).executes(c->command(c,op,StringArgument.getString(c,"spec")))));
            dispatcher.register(node);
        });
    }
}
