package me.copimine.fabric.dungeon;
import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.*;import java.security.*;import java.util.*;
import me.copimine.dungeon.domain.Cuboid;import net.minecraft.core.BlockPos;import net.minecraft.server.level.ServerLevel;import net.minecraft.core.registries.BuiltInRegistries;
import static me.copimine.fabric.dungeon.DungeonPlanStore.bad;
/** Immutable author proof of registered masks. Inert until the event's journalled
 * collapse controller explicitly consumes the exact signed plan. No world writes. */
final class ArenaRolePlan {
 record Proof(String dimension,String sha256,int examined,int destroyCells,List<DungeonStudio.Role> roles){Proof{roles=List.copyOf(roles);}}
 static Cuboid box(DungeonStudio.Role r){return new Cuboid(r.x1(),r.y1(),r.z1(),r.x2(),r.y2(),r.z2());}
 static long volume(Cuboid b){return (long)b.sizeX()*b.sizeY()*b.sizeZ();}
 static boolean protectedRole(String r){return Set.of("SAFE_APPROACH","PROTECTED_ROUTE","VICTORY_ROUTE").contains(r);}
 static Proof review(ServerLevel w,DungeonLayout layout,Collection<DungeonStudio.Role> supplied){
    String dim=DungeonProgression.dim(w);var roles=supplied.stream().filter(r->r.dimension().equals(dim)).sorted(Comparator.comparing(DungeonStudio.Role::areaKey)).toList();
    var small=roles.stream().filter(r->r.role().equals("SMALL")).toList();var outer=roles.stream().filter(r->r.role().equals("OUTER")).toList();
    if(small.size()!=1||outer.size()!=1||!box(outer.getFirst()).contains(box(small.getFirst()))||box(small.getFirst()).equals(box(outer.getFirst())))bad("Нужны отдельные SMALL внутри OUTER");
    if(roles.stream().noneMatch(r->r.role().equals("ENTRY_CORRIDOR"))||roles.stream().noneMatch(r->r.role().equals("SAFE_APPROACH"))||roles.stream().noneMatch(r->r.role().equals("VICTORY_ROUTE")))bad("Отметьте входной коридор, безопасный подход и победный выход");
    var sections=roles.stream().filter(r->r.role().equals("DESTROY_SECTION")).toList();if(sections.isEmpty())bad("Нет секций разрушения");
    int examined=0,destroy=0;
    MessageDigest h;try{h=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    for(var r:roles){
       var a=layout.all().stream().filter(q->q.key().equals(r.areaKey())).findFirst().orElse(null);
       if(a==null||!a.dimension().equals(dim)||!a.box().equals(box(r)))bad("Зона изменилась: "+r.areaKey());
       var b=box(r);if(!DungeonProgression.loaded(w,b))bad("Чанки роли не загружены");
       h.update((r.toString()+"\n").getBytes(StandardCharsets.UTF_8));
       if(r.role().equals("DESTROY_SECTION")){
          var owner=roles.stream().filter(q->Set.of("SMALL","ENTRY_CORRIDOR").contains(q.role())&&box(q).contains(b)).findFirst().orElse(null);
          if(owner==null||b.minY()<=box(owner).minY())bad("Секция не может затронуть несущий нижний слой");
          if(sections.stream().anyMatch(q->q!=r&&box(q).intersects(b)))bad("Секции разрушения пересекаются");
          if(roles.stream().anyMatch(q->protectedRole(q.role())&&box(q).intersects(b)))bad("Секция пересекает защищённый путь");
          if(volume(b)>24000||destroy+volume(b)>96000)bad("Слишком большая секция разрушения");
          destroy+=(int)volume(b);
       }
       if(r.role().equals("DESTROY_SECTION")||protectedRole(r.role())){
          if(examined+volume(b)>180000)bad("Слишком большой объём сертификата");
          for(var p:DungeonProgression.grid(b)){
             var state=w.getBlockState(p);
             if(r.role().equals("DESTROY_SECTION")&&(w.getBlockEntity(p)!=null||!w.getFluidState(p).isEmpty()
                 ||state.is(net.minecraft.world.level.block.Blocks.BEDROCK)))bad("Защищённый блок/жидкость внутри секции: "+p.toShortString());
             h.update((p.asLong()+"|"+BuiltInRegistries.BLOCK.getKey(state.getBlock())+"|"+state+"\n").getBytes(StandardCharsets.UTF_8));examined++;
          }
       }
    }
    return new Proof(dim,HexFormat.of().formatHex(h.digest()),examined,destroy,roles);
 }
}
