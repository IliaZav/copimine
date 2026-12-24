package me.copimine.fabric.dungeon;
import java.io.*;import java.nio.file.*;import java.util.*;
import me.copimine.dungeon.domain.Cuboid;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.storage.LevelResource;
import static me.copimine.fabric.dungeon.DungeonLayout.Kind.*;
import static me.copimine.fabric.dungeon.DungeonPlanStore.*;
/** Studio is an editor of metadata, never a world cloner or a new geometry authority. */
final class DungeonStudio {
 final DungeonProgression progression;
 record Mark(String mob,int x,int y,int z){}
 private record Clone(DungeonLayout original,DungeonLayout result,Plan source,Plan plan,List<DungeonLayout.Area> areas,UUID nonce,int expires){}
 private record Undo(Plan plan,List<DungeonLayout.Area> areas,DungeonLayout result){}
 private static final class Session{String dimension,selected="",chest="",arenaProof="";int expires;Clone preview;Undo undo;List<StudioFrame.Item> items=List.of();}
 private final Map<UUID,Session> editors=new HashMap<>();
 private static final Set<String> ROLES=Set.of("SMALL","OUTER","ENTRY_CORRIDOR","DESTROY_SECTION","SAFE_APPROACH","PROTECTED_ROUTE","VICTORY_ROUTE");
 record Role(String areaKey,String dimension,String role,int x1,int y1,int z1,int x2,int y2,int z2){}
 private final Map<String,Role> roles=new LinkedHashMap<>();
 private Path roleFile;
 DungeonStudio(DungeonProgression p){progression=p;}
 void tick(int now){editors.values().removeIf(s->s.expires<now);}
 void reset(){editors.clear();roles.clear();roleFile=null;}
 private Session session(ServerPlayer admin,boolean create)throws IOException{
    var dim=DungeonProgression.dim(admin.level());var now=admin.level().getServer().getTickCount();
    var s=editors.get(admin.getUUID());
    if(s==null||!dim.equals(s.dimension)||s.expires<now){if(!create)bad("Откройте редактор маршрутов");s=new Session();s.dimension=dim;editors.put(admin.getUUID(),s);}
    s.expires=now+1200;
    if(roleFile==null){roleFile=admin.level().getServer().getWorldPath(LevelResource.ROOT).resolve("data/copimine-dungeon-progression/arena-role-preview.json");
      var r=DungeonPlanStore.load(roleFile,Role[].class,new Role[0]);if(r.length>128)throw new IOException("Oversized role list");for(var k:r)roles.put(k.areaKey,k);}
    return s;
 }
 private static void argc(String[] a,int n){if(a.length!=n)bad("Нужно аргументов: "+n);}
 private static Cuboid moved(Cuboid b,int dx,int dy,int dz){return new Cuboid(Math.addExact(b.minX(),dx),Math.addExact(b.minY(),dy),Math.addExact(b.minZ(),dz),Math.addExact(b.maxX(),dx),Math.addExact(b.maxY(),dy),Math.addExact(b.maxZ(),dz));}
 private static String renamed(String dest,String src){var n=dest+"_"+src;name(n);return n;}
 private static DungeonLayout.Area want(DungeonLayout l,DungeonLayout.Kind kind,String id){
    var a=l.find(kind,id);if(a==null)bad("Не найдена зона "+kind+"."+id);return a;
 }
 private static void save(DungeonLayout l){DungeonProgression.editor.copimineStudioSave(l);}
 private Clone planClone(ServerPlayer p,String source,String dest,int dx,int dy,int dz){
    name(dest);if(dest.length()>18||Math.abs((long)dx)>512||Math.abs((long)dy)>512||Math.abs((long)dz)>512||(dx==0&&dy==0&&dz==0))bad("Имя копии до 18 знаков, сдвиг 1–512 блоков");
    var old=progression.draft(source);if(progression.drafts.containsKey(dest)||progression.locked(dest)||progression.locked(source))bad("Снимите публикацию исходной комнаты; имя копии должно быть новым");
    var l=DungeonProgression.editor.copimineProgressionLayout();var room=want(l,ROOM,old.room());
    if(!room.dimension().equals(DungeonProgression.dim(p.level())))bad("Комната в другом мире");
    var box=moved(room.box(),dx,dy,dz);if(!DungeonProgression.loaded(p.level(),box))bad("Чанки цели не загружены");
    var toCopy=new LinkedHashMap<String,DungeonLayout.Area>();
    toCopy.put(room.key(),room);
    for(var a:l.all())if(a.dimension().equals(room.dimension())&&!a.key().equals(room.key())&&room.box().intersects(a.box())){
       if(!room.box().contains(a.box()))bad("Общая или пересекающая границу зона: "+a.key());
       if(a.kind()==ROOM||a.kind()==ENTRY||a.kind()==GATE&&a.enabled())bad("Вложенная комната, старый ENTRY или закрытые ворота: "+a.key());
       toCopy.put(a.key(),a);
    }
    if(toCopy.size()>32)bad("До 32 зон в копии");
    for(var a:l.all())if(a.dimension().equals(room.dimension())&&box.intersects(a.box()))bad("Цель пересекает "+a.key());
    // Copy only records, not blocks, entities, inventory or their NBT.
    var result=l;var created=new ArrayList<DungeonLayout.Area>();
    for(var a:toCopy.values()){
       var n=renamed(dest,a.name());if(l.find(a.kind(),n)!=null)bad("Имя занято: "+n);
       var b=new DungeonLayout.Area(n,a.dimension(),a.kind(),moved(a.box(),dx,dy,dz),a.enabled());result=result.put(b);created.add(b);
    }
    var waves=old.waves().stream().map(w->new Wave(renamed(dest,w.area()),renamed(dest,w.spawn()),w.mob(),w.count(),w.hp(),w.damage(),w.speed())).toList();
    var reward=old.reward();var prize=reward==null?null:new Reward(reward.key(),Math.addExact(reward.x(),dx),Math.addExact(reward.y(),dy),Math.addExact(reward.z(),dz));
    var draft=new Plan(dest,renamed(dest,old.room()),renamed(dest,old.trigger()),renamed(dest,old.entrance()),renamed(dest,old.exit()),old.exitGate().equals("-")?"-":renamed(dest,old.exitGate()),old.liveCap(),waves,prize);
    return new Clone(l,result,old,draft,List.copyOf(created),UUID.randomUUID(),p.level().getServer().getTickCount()+1200);
 }
 private void commit(ServerPlayer admin,Session s,String nonce)throws IOException{
    var c=s.preview;if(c==null||!c.nonce().toString().equals(nonce)||c.expires()<admin.level().getServer().getTickCount()
       ||c.original()!=DungeonProgression.editor.copimineProgressionLayout()||!c.source().equals(progression.drafts.get(c.source().id()))||progression.locked(c.source().id())||progression.drafts.containsKey(c.plan().id()))bad("Предпросмотр устарел; создайте новый");
    progression.studioValidate(c.plan(),c.result(),admin.level());
    // First persist an inert draft. Power loss before geometry save cannot publish it.
    if(progression.drafts.size()>=24)bad("Лимит черновиков");
    progression.persistDraft(c.plan());
    try{save(c.result());}catch(RuntimeException ex){progression.drafts.remove(c.plan().id());progression.savePlans();throw ex;}
    s.undo=new Undo(c.plan(),c.areas(),c.result());s.preview=null;s.selected=c.plan().id();
 }
 private void undo(ServerPlayer p,Session s)throws IOException{
    var u=s.undo;var l=DungeonProgression.editor.copimineProgressionLayout();
    if(u==null||l!=u.result()||!u.plan().equals(progression.drafts.get(u.plan().id()))||progression.locked(u.plan().id()))bad("Копия изменилась или опубликована; отмена недоступна");
    var next=l;
    for(var a:u.areas()){if(!a.equals(l.find(a.kind(),a.name())))bad("Зона изменилась");
        if(a.kind()==GATE&&(DungeonProgression.editor.copimineProgressionLegacyMoves().containsKey(a.name())||!new GateMotion(a).empty(p.level())))bad("Ворота заняты");
        next=next.remove(a);
    }
    save(next);progression.drafts.remove(u.plan().id());
    try{progression.savePlans();}catch(IOException ex){save(l);progression.drafts.put(u.plan().id(),u.plan());throw ex;}
    s.undo=null;s.selected="";
 }
 private String chest(ServerPlayer p,Session s,BlockPos pos){
    if(s.selected.isEmpty())bad("Сначала выберите комнату");
    var room=want(DungeonProgression.editor.copimineProgressionLayout(),ROOM,progression.draft(s.selected).room());
    if(!room.dimension().equals(s.dimension)||!p.level().hasChunkAt(pos)||!DungeonProgression.inside(room.box(),pos)||p.blockPosition().distSqr(pos)>256)bad("Сундук в выбранной комнате, не далее 16 блоков");
    var be=p.level().getBlockEntity(pos);
    if(!(be instanceof RandomizableContainerBlockEntity c)||!(be instanceof ChestBlockEntity||be instanceof BarrelBlockEntity))bad("Только сундук или бочка");
    var c=(RandomizableContainerBlockEntity)be;
    if(c.getLootTable()!=null){s.items=List.of();s.chest="Таблица: "+c.getLootTable().identifier().toString();return "Нераспечатана. Добыча не генерировалась.";}
    var items=new ArrayList<StudioFrame.Item>();
    for(int i=0;i<Math.min(c.getContainerSize(),54);i++){var k=c.getItem(i);if(!k.isEmpty())items.add(new StudioFrame.Item(i,BuiltInRegistries.ITEM.getKey(k.getItem()).toString(),k.getCount()));}
    s.items=List.copyOf(items);s.chest=pos.toShortString();return "Фиксированное содержимое; только просмотр.";
 }
 private static Cuboid box(Role r){return new Cuboid(r.x1(),r.y1(),r.z1(),r.x2(),r.y2(),r.z2());}
 private static boolean protectedRole(String s){return Set.of("SAFE_APPROACH","PROTECTED_ROUTE","VICTORY_ROUTE").contains(s);}
 private void role(ServerPlayer p,String[] a)throws IOException{
    argc(a,3);var kind=DungeonLayout.Kind.valueOf(a[0].toUpperCase(Locale.ROOT));var area=want(DungeonProgression.editor.copimineProgressionLayout(),kind,a[1]);var r=a[2].toUpperCase(Locale.ROOT);
    if(!area.dimension().equals(DungeonProgression.dim(p.level()))||!(ROLES.contains(r)||r.equals("NONE")))bad("Неверная роль или мир");
    var b=area.box();var candidate=new Role(area.key(),area.dimension(),r,b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ());
    var next=new LinkedHashMap<>(roles);if(r.equals("NONE"))next.remove(area.key());else next.put(area.key(),candidate);if(next.size()>128)bad("Лимит ролей");
    for(var q:next.values())if(q.role().equals("DESTROY_SECTION")){
       if(next.values().stream().noneMatch(z->z.dimension().equals(q.dimension())&&Set.of("SMALL","ENTRY_CORRIDOR").contains(z.role())&&box(z).contains(box(q))))bad("Секция разрушения обязана лежать внутри SMALL или ENTRY_CORRIDOR");
       if(next.values().stream().anyMatch(z->z.dimension().equals(q.dimension())&&protectedRole(z.role())&&box(z).intersects(box(q))))bad("Секция разрушения пересекает защищённый маршрут");
    }
    DungeonPlanStore.write(roleFile,next.values().toArray(Role[]::new));roles.clear();roles.putAll(next);
 }
 private StudioFrame.Area area(DungeonLayout.Area a){var b=a.box();var role=roles.get(a.key());var label=role!=null&&role.dimension().equals(a.dimension())&&box(role).equals(a.box())?role.role():"";
    return new StudioFrame.Area(a.name(),a.kind().name(),b.minX(),b.minY(),b.minZ(),b.maxX(),b.maxY(),b.maxZ(),a.enabled(),label);}
 private void emit(ServerPlayer p,Session s,boolean open,String notice){
    if(!ServerPlayNetworking.canSend(p,StudioFrame.ID))return;
    var l=DungeonProgression.editor.copimineProgressionLayout();var areas=l.all().stream().filter(a->a.dimension().equals(s.dimension)).sorted(Comparator.comparing(DungeonLayout.Area::key)).limit(160).map(this::area).toList();
    var rooms=progression.drafts.values().stream().filter(q->{var room=l.find(ROOM,q.room());return room!=null&&room.dimension().equals(s.dimension);}).map(q->new StudioFrame.Room(q.id(),q.room(),q.trigger(),q.entrance(),q.exit(),q.exitGate(),q.liveCap(),q.waves().stream().map(w->new StudioFrame.MobWave(w.area(),w.spawn(),w.mob(),w.count(),w.hp(),w.damage(),w.speed())).toList(),q.reward()==null?"":q.reward().key(),q.reward()==null?0:q.reward().x(),q.reward()==null?0:q.reward().y(),q.reward()==null?0:q.reward().z(),progression.published(q.id()))).toList();
    var plan=progression.drafts.get(s.selected);
    var marks=plan==null?List.<StudioFrame.Spawn>of():progression.studioMarks(plan,l,p.level()).stream().map(m->new StudioFrame.Spawn(m.mob(),m.x(),m.y(),m.z())).toList();
    var preview=s.preview==null?List.<StudioFrame.Area>of():s.preview.areas().stream().map(this::area).toList();String nonce=s.preview==null?"":s.preview.nonce().toString();
    var d=new StudioFrame.Data(s.dimension,areas,rooms,s.selected,preview,nonce,s.undo!=null,marks,s.items,s.chest,notice,open);
    // Trim unrelated geometry if a large existing layout would overflow the bounded snapshot.
    // Always retain selected plan + clone; do not make a committed edit look failed.
    try{ServerPlayNetworking.send(p,StudioFrame.encode(d));}
    catch(IllegalArgumentException oversized){
      var few=areas.stream().filter(a->plan!=null&&(a.name().equals(plan.room())||a.name().equals(plan.trigger())||a.name().equals(plan.exit())||a.name().equals(plan.entrance())||a.name().equals(plan.exitGate())||plan.waves().stream().anyMatch(w->w.area().equals(a.name())||w.spawn().equals(a.name())))).toList();
      ServerPlayNetworking.send(p,StudioFrame.encode(new StudioFrame.Data(s.dimension,few,rooms.stream().filter(q->q.id().equals(s.selected)).toList(),s.selected,preview,nonce,s.undo!=null,marks,s.items,s.chest,notice+" · список зон ограничен",open)));
    }
 }
 String command(ServerPlayer p,String op,String[] a)throws IOException{
    var s=session(p,op.equals("studio"));String notice="Готово";
    switch(op){
       case "studio"->{argc(a,0);notice="Режим редактора; блоки не меняются";}
       case "studio-select"->{argc(a,1);var q=progression.draft(a[0]);var room=want(DungeonProgression.editor.copimineProgressionLayout(),ROOM,q.room());if(!room.dimension().equals(s.dimension))bad("Другой мир");s.selected=a[0];s.chest="";s.items=List.of();}
       case "clone-preview"->{argc(a,5);try{s.preview=planClone(p,a[0],a[1],Integer.parseInt(a[2]),Integer.parseInt(a[3]),Integer.parseInt(a[4]));progression.studioValidate(s.preview.plan(),s.preview.result(),p.level());notice="Цель проверена. Сохраняются только зоны, не блоки.";}catch(RuntimeException|IOException e){s.preview=null;throw e;}}
       case "clone-commit"->{argc(a,1);commit(p,s,a[0]);notice="Копия — черновик. Не запущена.";}
       case "undo-clone"->{argc(a,0);undo(p,s);notice="Удалены только записи последней копии";}
       case "chest-preview"->{argc(a,3);notice=chest(p,s,new BlockPos(Integer.parseInt(a[0]),Integer.parseInt(a[1]),Integer.parseInt(a[2])));}
       case "chest-clear"->{argc(a,0);s.items=List.of();s.chest="";notice="Предпросмотр закрыт; контейнер не менялся";}
       case "arena-role"->{role(p,a);s.arenaProof="";notice="Роль отмечена в проекте. Босс и блоки НЕ изменены.";}
       case "arena-review"->{argc(a,0);var proof=ArenaRolePlan.review(p.level(),DungeonProgression.editor.copimineProgressionLayout(),roles.values());s.arenaProof=proof.sha256();notice="Маски проверены: "+proof.destroyCells()+" ячеек; SHA "+proof.sha256().substring(0,12);}
       case "arena-sign"->{argc(a,1);if(!a[0].equals("confirm")||s.arenaProof.isEmpty())bad("Сначала проверьте маски");var proof=ArenaRolePlan.review(p.level(),DungeonProgression.editor.copimineProgressionLayout(),roles.values());
          if(!proof.sha256().equals(s.arenaProof))bad("Геометрия изменилась; выполните проверку снова");
          DungeonPlanStore.write(roleFile.resolveSibling("arena-roles-signed.json"),proof);notice="Сертификат сохранён. Не активирует разрушение.";}
       default->bad("Неизвестная операция");
    }
    emit(p,s,op.equals("studio"),notice);return notice;
 }
 void error(ServerPlayer p,String msg){var s=editors.get(p.getUUID());if(s==null||!s.dimension.equals(DungeonProgression.dim(p.level())))return;try{emit(p,s,false,"Ошибка: "+msg);}catch(RuntimeException ignored){}}
 void refresh(ServerPlayer p){var s=editors.get(p.getUUID());if(s==null||!s.dimension.equals(DungeonProgression.dim(p.level())))return;try{emit(p,s,false,"Настройки обновлены");}catch(RuntimeException ignored){}}
}
