package me.copimine.fabric.admin;
import com.google.gson.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import me.copimine.fabric.anticheat.SupremeAdmins;

/** Website peers are service-authenticated at loopback; a registered actor binding and role are checked again here.
 * No general-purpose console operation or client-supplied identity/permission is supported. Server-thread only. */
public final class AdminBridgeOps {
    private AdminBridgeOps(){}
    public record Reply(int status,JsonObject body){}
    private record Principal(String site,UUID uuid,String rank){}
    private record Op(String id,String label,String group,int rank,boolean self,boolean target,boolean text,String options){}
    private record Plan(String nonce,String binding,String operation,String target,String value,String text,Object before,long expires){}
    private static final Map<String,Op> OPS=new LinkedHashMap<>();
    private static final Map<String,Plan> PLANS=new HashMap<>();
    static void op(String id,String label,String group,int rank,boolean self,boolean target,boolean text,String options){
        OPS.put(id,new Op(id,label,group,rank,self,target,text,options));
    }
    static {
        op("save_all","Сохранить мир","Сервер",3,false,false,false,"");
        op("whitelist_toggle","Переключить белый список","Сервер",3,false,false,false,"");
        op("broadcast","Объявление","Сервер",3,false,false,true,"");
        op("title_all","Заголовок всем игрокам","Сервер",3,false,false,true,"");
        op("tp_to","Перенестись к игроку","Игроки",2,true,true,false,""); op("tp_here","Перенести игрока к себе","Игроки",2,true,true,false,"");
        op("spectate","Наблюдать за игроком","Игроки",2,true,true,false,"");
        op("heal","Вылечить","Игроки",2,false,true,false,"");op("feed","Накормить","Игроки",2,false,true,false,"");
        op("full_restore","Полный сброс (HP, трип, приколы, физика)","Игроки",2,false,true,false,"");
        op("clear_effects","Снять эффекты","Игроки",2,false,true,false,"");op("fly","Переключить полёт","Игроки",2,false,true,false,"");
        op("vanish","Переключить невидимость","Игроки",2,false,true,false,"");op("gamemode","Режим игры","Игроки",2,false,true,false,"survival|creative|adventure|spectator");
        op("open_inv","Открыть инвентарь в игре","Игроки",2,true,true,false,"");op("open_ec","Открыть эндер-сундук в игре","Игроки",2,true,true,false,"");
        op("freeze","Переключить заморозку","Модерация",1,false,true,false,"");op("mute","Переключить мут","Модерация",1,false,true,true,"");
        op("warn","Предупредить","Модерация",1,false,true,true,"");op("kick","Отключить","Модерация",1,false,true,true,"");
        op("ban","Постоянный бан","Модерация",2,false,true,true,"");op("tempban","Временный бан","Модерация",2,false,true,true,"1..365");
        op("pardon","Снять выбранный бан по UUID","Модерация",2,false,true,false,"");
        op("ac_recheck","Живая HMAC-перепроверка AC","Модерация",1,false,true,false,"");
        op("ac_exempt","Льгота полёта AC (секунды)","Модерация",2,false,true,false,"30..3600");
        op("ac_reset","Сбросить счётчики античита","Модерация",2,false,true,false,"");
        op("grief_inspect","Сводка грифа (блоки/время/инструмент)","Модерация",1,false,true,false,"15..10080");
        op("grief_rollback","Умный откат постройки (минуты)","Модерация",2,false,true,false,"15..10080");
        op("grief_rollback_hazards","Убрать лаву/огонь/TNT (минуты)","Модерация",2,false,true,false,"15..10080");
        op("chat_mute_toggle","Переключить общий чат","Модерация",2,false,false,false,"");op("chat_clear","Очистить чат","Модерация",2,false,false,false,"");
        op("difficulty","Сложность мира","Мир",3,false,false,false,"peaceful|easy|normal|hard");
        op("time_set","Время суток","Мир",3,false,false,false,"day|noon|sunset|night");op("weather_set","Погода","Мир",3,false,false,false,"clear|rain|thunder");
        op("nether_toggle","Переключить доступ в Незер","Мир",3,false,false,false,"");op("end_toggle","Переключить доступ в Энд","Мир",3,false,false,false,"");
        op("border_set","Радиус границы мира","Мир",3,false,false,false,"1000..100000");
        op("gamerule_toggle","Переключить правило","Мир",3,false,false,false,"keep_inv|mob_grief|mob_spawn|pvp|daylight|weather");
        op("purge_drops","Удалить лежащие предметы во всех мирах","Мир",3,false,false,false,"");
        op("purge_hostiles","Удалить обычных враждебных мобов во всех мирах","Мир",3,false,false,false,"");
        op("ev_tp_arena","Перенестись на арену","Ивент",2,true,false,false,"");op("event_control","Управление ивентом","Ивент",3,false,false,false,"status|start|resume|stop|despawn|cinematic 3|cinematic 4|damage 150|damage 1000");
        op("event_wave","Волна ивента","Ивент",3,false,false,false,"1..7");op("event_phase","Фаза босса","Ивент",3,false,false,false,"1..4");
        op("event_music","Музыка ивента","Ивент",3,false,false,false,"boss_awakening|boss_rift|boss_overload|boss_last_seal|victory|stop");
        op("brew_manage","Производство","Варка",3,false,false,false,"status|cool|wash");op("brew_kit","Выдать себе комплект","Варка",2,true,false,false,"");
        op("brew_blueprint","Получить чертёж в игре","Варка",2,true,false,false,"0..3");op("brew_tp_nearest","Перенестись к заводу","Варка",2,true,false,false,"");
        op("plugin_view","Инструменты модулей","Модули",2,true,false,false,"spark tps|spark health|bluemap|cmelection status|cmshop|cmeco status|cmmap list|cmadmin blocks|grim alerts");
        op("plugin_manage","Управление модулями","Модули",3,true,false,false,"cmnarcotics reload|lp editor|lp sync");
    }
    private static int rank(String r){return switch(r){case "owner"->3;case "admin"->2;case "moderator"->1;default->0;};}
    private static Map<String,Principal> bindings(){
        var out=new HashMap<String,Principal>();var ids=new HashSet<UUID>();
        String config=System.getenv("COPIMINE_BRIDGE_PRINCIPALS");
        if(config==null||config.length()>8192||config.isBlank())return Map.of();
        try{for(String row:config.split(",",-1)){
            String[] a=row.split(":",-1);
            if(a.length!=3||!a[0].matches("[A-Za-z0-9_-]{1,100}")||rank(a[2])==0)return Map.of();
            var uid=UUID.fromString(a[1]);if(!SupremeAdmins.validProvisionedUuid(uid)||!uid.toString().equalsIgnoreCase(a[1])||!ids.add(uid)||out.putIfAbsent(a[0],new Principal(a[0],uid,a[2]))!=null)return Map.of();
        }}catch(IllegalArgumentException ex){return Map.of();}
        return Map.copyOf(out);
    }
    private static final Map<String,Principal> ACL=bindings();
    private static String str(JsonObject j,String k){var e=j.get(k);return e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString()?e.getAsString():"";}
    private static Reply out(int code,String message){JsonObject x=new JsonObject();x.addProperty("ok",code<300);x.addProperty("message",message);return new Reply(code,x);}
    private static boolean valid(Op o,String v){
        if(o.options.isEmpty())return v.isEmpty();
        if(o.options.contains("..")){
            if(!v.matches("0|[1-9][0-9]{0,5}"))return false;
            String[] range=o.options.split("[.][.]");return Integer.parseInt(v)>=Integer.parseInt(range[0])&&Integer.parseInt(v)<=Integer.parseInt(range[1]);
        }
        return Arrays.asList(o.options.split("[|]")).contains(v);
    }
    /** Capture the actual record/state to which a confirmation applies. Never unban a replacement record. */
    private static Object before(MinecraftServer mc,Op o,UUID tid,ServerPlayer target,String value){
        var gr=mc.overworld().getGameRules();
        return switch(o.id) {
            case "pardon"->mc.getPlayerList().getBans().getEntries().stream().filter(e->e.getUser()!=null && e.getUser().id().equals(tid)).findFirst().orElse(null);
            case "whitelist_toggle"->mc.getPlayerList().isUsingWhitelist();
            case "mute"->AdminHubServer.isMuted(tid);case "freeze"->AdminHubServer.isFrozen(tid);
            case "vanish"->AdminHubServer.isVanished(tid);case "fly"->target.getAbilities().mayfly;
            case "chat_mute_toggle"->AdminHubServer.chatPaused();
            case "nether_toggle"->me.copimine.fabric.world.WorldModule.netherOpen();
            case "end_toggle"->me.copimine.fabric.world.WorldModule.endOpen();
            case "gamerule_toggle"->switch(value){
                case "keep_inv"->gr.get(net.minecraft.world.level.gamerules.GameRules.KEEP_INVENTORY);
                case "mob_grief"->gr.get(net.minecraft.world.level.gamerules.GameRules.MOB_GRIEFING);
                case "mob_spawn"->gr.get(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS);
                case "pvp"->gr.get(net.minecraft.world.level.gamerules.GameRules.PVP);
                case "daylight"->gr.get(net.minecraft.world.level.gamerules.GameRules.ADVANCE_TIME);
                case "weather"->gr.get(net.minecraft.world.level.gamerules.GameRules.ADVANCE_WEATHER);default->null;};
            default->target==null?o.id:target.connection;
        };
    }
    public static Reply handle(MinecraftServer mc,JsonObject req){
        if(!mc.isSameThread())return out(503,"Main server thread required");
        var p=ACL.get(str(req,"siteId")); String uuid=str(req,"actorUuid"),reportedRole=str(req,"role");
        if(p==null||(p.rank.equals("owner")&&!SupremeAdmins.isSupremeUuid(p.uuid))||!p.uuid.toString().equalsIgnoreCase(uuid)||!p.rank.equals(reportedRole))return out(403,"Нет подтверждённой серверной привязки и роли.");
        var phase=str(req,"phase");var self=mc.getPlayerList().getPlayer(p.uuid);
        boolean hasSelf=self!=null&&AdminHubServer.isAdmin(mc,self);
        if("catalog".equals(phase)){
            var res=out(200,"OK");var arr=new JsonArray();for(var o:OPS.values())if(rank(p.rank)>=o.rank){
                var x=new JsonObject();x.addProperty("id",o.id);x.addProperty("label",o.label);x.addProperty("group",o.group);x.addProperty("needsGameSession",o.self);
                x.addProperty("available",(!o.self||hasSelf)&&SupremeAdmins.UUIDS.size()==2);x.addProperty("permission",o.rank==3?"server.manage":o.id.equals("open_inv")||o.id.equals("open_ec")?"inventory.manage":"players.moderate");x.addProperty("target",o.target);x.addProperty("text",o.text);x.addProperty("options",o.options);arr.add(x);
            }
            res.body.add("operations",arr);var players=new JsonArray();
            for(var who:mc.getPlayerList().getPlayers())if(SupremeAdmins.hasVerifiedSession(who)){var row=new JsonObject();row.addProperty("uuid",who.getUUID().toString());row.addProperty("name",who.getGameProfile().name());players.add(row);}
            res.body.add("players",players);return res;
        }
        if(!"prepare".equals(phase)&&!"apply".equals(phase))return out(400,"Неизвестный шаг");
        if(SupremeAdmins.UUIDS.size()!=2)return out(503,"Перед включением операций подтвердите обе учётные записи владельцев на сервере.");
        var o=OPS.get(str(req,"operation"));if(o==null||rank(p.rank)<o.rank)return out(403,"Действие не разрешено.");
        if(o.self&&!hasSelf)return out(409,"Этой операции нужен ваш авторизованный игровой персонаж.");
        String v=str(req,"value"),target=str(req,"targetUuid"),note=str(req,"note").trim();
        if(!valid(o,v)||note.length()>180||note.chars().anyMatch(Character::isISOControl)||(!o.text&&!note.isEmpty())||(o.text&&note.isEmpty()))
            return out(400,"Проверьте параметры действия.");
        UUID tid=null;ServerPlayer victim=null;
        if(o.target){
            try{tid=UUID.fromString(target);if(!tid.toString().equalsIgnoreCase(target))throw new IllegalArgumentException();}catch(IllegalArgumentException e){return out(400,"Выберите игрока по UUID.");}
            victim=mc.getPlayerList().getPlayer(tid);
            if(!"pardon".equals(o.id)&&(victim==null||!SupremeAdmins.hasVerifiedSession(victim)))return out(409,"Цель не авторизована в игре.");
            boolean own=p.uuid.equals(tid),staff=SupremeAdmins.isSupremeUuid(tid);
            for(var candidate:ACL.values())if(candidate.uuid.equals(tid)&&rank(candidate.rank)>=rank(p.rank))staff=true;
            if(victim!=null&&mc.getPlayerList().isOp(victim.nameAndId()))staff=true;
            if(staff&&!own || own&&Set.of("freeze","mute","kick","ban","tempban","ac_reset","pardon","warn").contains(o.id))return out(403,"Роль защищает эту цель.");
        }else if(!target.isEmpty())return out(400,"Цель не требуется.");
        // Do not remove live event mobs with an unrelated world clean-up operation.
        if(o.id.startsWith("purge_")){
            var r=me.copimine.fabric.event.RiftService.get();if(r!=null&&r.active())return out(409,"Сначала завершите активный ивент.");
        }
        long now=System.nanoTime();PLANS.values().removeIf(x->x.expires<now);
        Object before=before(mc,o,tid,victim,v); if(before==null)return out(409,"Эта запись больше не существует.");
        if(phase.equals("prepare")){
            var nonce=UUID.randomUUID().toString();PLANS.put(p.site,new Plan(nonce,p.site,o.id,target,v,note,before,now+45_000_000_000L));
            var x=out(200,"Подтвердите: "+o.label+(victim==null?"":" · "+victim.getGameProfile().name())+(v.isEmpty()?"":" · "+v));
            if(before instanceof Boolean b)x.body.addProperty("message",x.body.get("message").getAsString()+" · "+(b?"вкл → выкл":"выкл → вкл"));
            x.body.addProperty("confirmation",nonce);x.body.addProperty("expiresInSeconds",45);return x;
        }
        var plan=PLANS.remove(p.site);if(plan==null||!plan.nonce.equals(str(req,"confirmation"))||!plan.operation.equals(o.id)||!plan.target.equals(target)||!plan.value.equals(v)||!plan.text.equals(note)||!java.util.Objects.equals(plan.before,before))return out(409,"Подтверждение устарело или параметры изменились.");
        String targetName=victim==null?"":victim.getGameProfile().name();
        String action=o.id,a1=o.text?note:v,a2="";
        // Scope/parameter validation completes before selecting a specific pre-existing action.
        switch(o.id){
            case "pardon"->{for(var e:List.copyOf(mc.getPlayerList().getBans().getEntries()))if(e.getUser()!=null&&tid.equals(e.getUser().id())){
                    mc.getPlayerList().getBans().remove(e.getUser());return audit(p,o,out(200,"Выбранный бан снят на игровом сервере."));}
                return audit(p,o,out(404,"На игровом сервере нет этой блокировки."));}
            case "tempban"->a2=v;
            case "event_control"->{action="ev_cmd";a1=v;}
            case "event_wave"->{action="ev_cmd";a1="wave "+v;}
            case "event_phase"->{action="ev_cmd";a1="phase "+v;}
            case "event_music"->{action="ev_cmd";a1="music "+v;}
            case "brew_manage"->{action="brew_cmd";a1=v;}
            case "brew_blueprint"->{action="brew_cmd";a1="blueprint "+v;}
            case "plugin_view","plugin_manage"->{action="server_cmd";a1=v;}
        }
        var result=AdminHubServer.performApproved(mc,o.self?self:null,"website:"+p.site,action,targetName,a1,a2);
        return audit(p,o,out(result.ok()?200:409,result.message()));
    }
    private static Reply audit(Principal p,Op o,Reply r){
        System.getLogger("CopiMineAdminBridge").log(System.Logger.Level.INFO,"Web action: site="+p.site+" operation="+o.id+" status="+r.status);return r;
    }
}
