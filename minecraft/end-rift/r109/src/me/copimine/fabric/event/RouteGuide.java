package me.copimine.fabric.event;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import me.copimine.fabric.auth.AuthModule;

/** Navigation reads the live admission ledger. It cannot grant an admission or change a room. */
public final class RouteGuide {
    private RouteGuide(){}
    private static final Map<UUID,Integer> shown=new HashMap<>();
    private static final Set<UUID> quiet=new HashSet<>();
    private static final String[] compass={"Ю","ЮЗ","З","СЗ","С","СВ","В","ЮВ"};
    private static String direction(ServerPlayer p,BlockPos to){
        double dx=to.getX()+.5-p.getX(), dz=to.getZ()+.5-p.getZ();
        double len=Math.hypot(dx,dz);
        if(len<2)return "рядом";
        int dir=Math.floorMod((int)Math.round(Math.atan2(-dx,dz)*4/Math.PI),8);
        return compass[dir]+" · "+Math.round(len)+" м";
    }
    private static boolean ready(ServerPlayer p){
        return DungeonRiftEntry.mapped(p.level())&&DungeonRiftEntry.before()&&HallRun.enabled;
    }
    public static String next(ServerPlayer p,boolean details){
        var r=RiftService.get();
        if(r==null||r.arena()==null)return "Арена не настроена.";
        if(r.active())return "Бой уже идёт · волна "+r.wave();
        if("RECOVERY_REQUIRED".equals(r.phase().name()))return "Событие на паузе. Администратору нужно проверить восстановление.";
        if(!ready(p))return "Маршрут сейчас недоступен. Проверь мир и состояние ядра.";
        int stage=HallRun.stage(p);
        boolean lost=stage==2&&!HallRun.hasShard(p);
        int room=stage==0||stage==4?1:stage==1||lost?2:0;
        var plan=DungeonRiftEntry.plan;
        BlockPos dest;
        String line;
        if(room!=0){
            dest=new BlockPos(1945,72,room==1?2023:2074);
            String name=room==1?"1/4  Северная галерея":"2/4  Южная крипта";
            if(lost)line="Вернись в Крипту за своим осколком";
            else if(HallRun.hall==room&&HallRun.inside(p,room)){
                long alive=HallRun.sentries.stream().filter(m->m.isAlive()).count();
                line=name+(alive==0?" · приготовься":" · осталось стражей "+alive);
            }else line=name+" · войди в центр зала";
        }else if(stage==2){
            dest=plan.altar();line="3/4  Возьми свой осколок и нажми ПКМ по ядру";
        }else{
            dest=plan.seals().stream().min(Comparator.comparingDouble(a->a.distSqr(p.blockPosition()))).orElse(plan.altar());
            line="4/4  Встань на печать и не прыгай · "+Math.min(10,DungeonRiftEntry.charge/20)+" из 10 с";
        }
        return line+"  ·  "+direction(p,dest)+(details?"  ["+dest.toShortString()+"]":"");
    }
    public static int explain(ServerPlayer p,String mode){
        if(!AuthModule.isAuthenticated(p))return 0;
        if(!mode.isEmpty()){
            if(mode.equals("off"))quiet.add(p.getUUID());else quiet.remove(p.getUUID());
            p.sendSystemMessage(Component.literal(mode.equals("off")?"Подсказки отключены до выхода. /cmroute on":"Подсказки включены."));
        }else p.sendSystemMessage(Component.literal("§6Разлом Энда  §7Галерея → Крипта → Ядро → Печати\n§f"+next(p,true)+"\n§7Каждый сдаёт свой осколок. Вся группа держит печати одновременно. /cmroute off"));
        return 1;
    }
    public static void tick(MinecraftServer server){
        if(server.getTickCount()%20!=0)return;
        shown.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        quiet.removeIf(id->server.getPlayerList().getPlayer(id)==null);
        if(!HallRun.enabled||!DungeonRiftEntry.before()){shown.clear();return;}
        for(var p:server.getPlayerList().getPlayers()){
            if(quiet.contains(p.getUUID())||!DungeonRiftEntry.eligible(p)||!ready(p))continue;
            if(p.getX()<1925||p.getX()>2090||Math.abs(p.getZ()-2048)>42||Math.abs(p.getY()-72)>12)continue;
            int stage=HallRun.stage(p);
            if(Objects.equals(shown.put(p.getUUID(),stage),stage))continue;
            p.sendSystemMessage(Component.literal("§6Разлом §8› §f"+next(p,false)+"  §7/cmroute"));
        }
    }
}
