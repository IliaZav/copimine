package me.copimine.fabric.election;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.BooleanSupplier;
import me.copimine.fabric.PlayerMenu;
import me.copimine.fabric.auth.AuthModule;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/** Vanilla chest pages: no custom registry slot, executable item or writable storage. */
final class ElectionMenus {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm 'UTC'").withZone(ZoneOffset.UTC);
    private record Tile(ItemStack item,Runnable select){}
    private ElectionMenus(){}
    static boolean operator(ServerPlayer p){
        return p!=null&&p.connection!=null&&!p.hasDisconnected()&&AuthModule.isAuthenticated(p)
                &&p.permissions().hasPermission(Permissions.COMMANDS_ADMIN);
    }
    private static boolean present(ServerPlayer p){return PlayerMenu.anchor(p,PlayerMenu.Service.ELECTION)!=null;}
    static void publicMenu(ElectionModule m,ServerPlayer p){
        if(!present(p))return;
        Map<String,Object> info=m.publicElection;
        var tiles=new LinkedHashMap<Integer,Tile>();
        var phase=String.valueOf(info.get("phase"));
        var stage=switch(phase){
            case "IDLE"->"Ожидание";case "APPLICATIONS"->"Регистрация";case "REVIEW"->"Рассмотрение заявок";
            case "CAMPAIGN"->"Кампания";case "DEBATES"->"Дебаты";case "VOTING"->"Голосование";
            case "COUNTING"->"Подсчёт";case "SECOND_ROUND"->"Повторный тур";case "PRESIDENT"->"Действующий срок";
            default->"Выборы";
        };
        tiles.put(4,tile(Items.LECTERN,stage,ChatFormatting.GOLD,null,
                "Цикл "+info.get("cycle")+" • тур "+info.get("round"),String.valueOf(info.get("notice"))));
        tiles.put(11,tile(Items.BOOK,"Заявки и бюллетень",ChatFormatting.WHITE,()->go(p,()->m.showMenu(p,0,"",false)),
                "Программы кандидатов, заявки и тайный голос"));
        if(m.votingOpen())tiles.put(20,tile(Items.HOPPER,"Избирательная урна",ChatFormatting.GREEN,
            ()->go(p,()->m.showMenu(p,0,"Урна • голос нельзя изменить после подтверждения.",false)),
            "Голосование в два шага. Быстрый доступ: Shift + ПКМ по трибуне.",
            "Принято голосов: "+info.get("turnout")));
        var president=String.valueOf(info.getOrDefault("president",""));
        var end=(Number)info.getOrDefault("termEnd",0);
        tiles.put(13,tile(Items.WRITABLE_BOOK,"Доска президента",ChatFormatting.GOLD,()->mandates(m,p),
                president.isBlank()?"Действующего президента нет":president+" • до "+DATE.format(Instant.ofEpochMilli(end.longValue())),
                "Публичные инициативы текущего срока"));
        tiles.put(15,tile(Items.MAP,"Архив итогов",ChatFormatting.WHITE,()->archive(m,p),"Итоги закрытых туров. Личные голоса скрыты."));
        if(CivicRoles.president(p))tiles.put(22,tile(Items.GOLDEN_HELMET,"Кабинет президента",ChatFormatting.GOLD,
            ()->cabinet(m,p),"Корона, проекты законов и доска публикаций."));
        open(p,"Трибуна • выборы",3,tiles,()->present(p));
    }
    static void cabinet(ElectionModule m,ServerPlayer p){
        if(!CivicRoles.president(p))return;
        var tiles=new LinkedHashMap<Integer,Tile>();
        var term=m.publicElection.get("termEnd");
        int cycle=((Number)m.publicElection.get("cycle")).intValue();
        tiles.put(4,tile(Items.CLOCK,"Срок полномочий",ChatFormatting.GOLD,null,
            "До "+DATE.format(Instant.ofEpochMilli(((Number)term).longValue()))));
        tiles.put(10,tile(Items.GOLDEN_HELMET,CivicRoles.enabled(p)?"Снять корону":"Надеть корону",ChatFormatting.YELLOW,
            ()->{CivicRoles.toggle(p);cabinet(m,p);},"Не занимает слот брони. Видна другим игрокам."));
        var drafts=m.ledger.view(cycle,"DRAFT");
        boolean canFile=m.ledger.canDraft(cycle);
        tiles.put(13,tile(Items.WRITABLE_BOOK,canFile?"Предложить закон":"Приём закрыт",ChatFormatting.GREEN,
            canFile?()->go(p,()->{
                if(present(p))m.showMenu(p,0,"Проект закона • заголовок | текст",false);
                else p.sendSystemMessage(Component.literal("Подойдите к трибуне для подачи проекта закона."));
            }):null,canFile?"У трибуны введите заголовок | текст. Публикация после решения комиссии.":
                drafts.isEmpty()?"Лимит на этот срок исчерпан.":"На рассмотрении: "+drafts.getFirst().title()));
        int slot=20;
        for(var row:m.ledger.view(cycle,"PUBLISHED"))
            tiles.put(slot++,tile(Items.PAPER,row.title(),ChatFormatting.GOLD,null,row.body()));
        tiles.put(16,tile(Items.OAK_DOOR,"Закрыть",ChatFormatting.WHITE,p::closeContainer));
        open(p,"Кабинет президента",3,tiles,()->CivicRoles.president(p)&&term.equals(m.publicElection.get("termEnd")));
    }
    private static void mandates(ElectionModule m,ServerPlayer p){
        var tiles=new LinkedHashMap<Integer,Tile>();
        var views=m.ledger.view(((Number)m.publicElection.get("cycle")).intValue(),"PUBLISHED");
        if(m.termActive())for(int i=0;i<views.size();i++){
            var row=views.get(i);
            tiles.put(10+i,tile(Items.PAPER,row.title(),ChatFormatting.GOLD,null,row.body()));
        }
        if(tiles.isEmpty())tiles.put(13,tile(Items.PAPER,"На доске пока пусто",ChatFormatting.GRAY,null));
        tiles.put(22,tile(Items.ARROW,"К трибуне",ChatFormatting.WHITE,()->publicMenu(m,p)));
        open(p,"Доска президента",3,tiles,()->present(p));
    }
    private static void archive(ElectionModule m,ServerPlayer p){
        var tiles=new LinkedHashMap<Integer,Tile>();
        var rows=m.ledger.recentRounds();
        for(int i=0;i<Math.min(18,rows.size());i++){
            var row=rows.get(i);
            var lore=new ArrayList<String>();
            lore.add(outcome(row.outcome())+" • "+DATE.format(Instant.ofEpochMilli(row.time())));
            lore.add("Голосов: "+row.turnout());
            row.totals().stream().limit(10).forEach(t->lore.add(t.name()+": "+t.votes()));
            tiles.put(i,tile(Items.PAPER,"Цикл "+row.cycle()+" • тур "+row.round(),ChatFormatting.GOLD,
                    null,lore.toArray(String[]::new)));
        }
        if(tiles.isEmpty())tiles.put(13,tile(Items.PAPER,"Нет подтверждённых туров",ChatFormatting.GRAY,null));
        tiles.put(22,tile(Items.ARROW,"К трибуне",ChatFormatting.WHITE,()->publicMenu(m,p)));
        open(p,"Архив результатов",3,tiles,()->present(p));
    }
    private static String outcome(String value){return switch(value){
        case "CONFIRMED"->"Подтверждён";case "RUNOFF"->"Назначен новый тур";
        case "ANNULLED"->"Аннулирован";case "NO_VOTES"->"Не состоялся";default->"Подсчёт";
    };}
    static int adminMenu(ElectionModule m,CommandSourceStack src){
        if(!(src.getEntity() instanceof ServerPlayer p))return m.applications(src,1);
        if(!operator(p)){src.sendFailure(Component.literal("Нужны игровой вход и права администратора."));return 0;}
        var view=m.adminState(0);
        var tiles=new LinkedHashMap<Integer,Tile>();
        tiles.put(4,tile(Items.LECTERN,"Комиссия выборов",ChatFormatting.GOLD,null,
                "Цикл "+view.get("cycle")+" • ревизия "+view.get("revision"),"Действия сохраняются в журнале. Бюллетени остаются тайными."));
        var ordered=List.of("open","review","campaign","debates","voting","count","confirm","annul");
        for(int i=0;i<ordered.size();i++){
            String action=ordered.get(i);
            if(m.actionPossible(action))tiles.put(9+i,option(p,m,action,null));
        }
        tiles.put(19,tile(Items.WRITABLE_BOOK,"Заявки",ChatFormatting.WHITE,()->queue(m,src,p,0)));
        tiles.put(22,tile(Items.BOOK,"Журнал и сигналы",ChatFormatting.WHITE,()->auditMenu(m,src,0)));
        tiles.put(25,tile(Items.FEATHER,"Инициативы президента",ChatFormatting.WHITE,()->moderation(m,src,p)));
        open(p,"Комиссия • управление",3,tiles,()->operator(p));return 1;
    }
    @SuppressWarnings("unchecked") private static void queue(ElectionModule m,CommandSourceStack src,ServerPlayer p,int page){
        var view=m.adminState(0);
        var rows=(List<Map<String,String>>)view.get("applications");
        var tiles=new LinkedHashMap<Integer,Tile>();
        int start=page*7;
        for(int i=start;i<Math.min(start+7,rows.size());i++){
            var row=rows.get(i);UUID id=UUID.fromString(row.get("uuid"));
            tiles.put(10+i-start,tile(Items.PAPER,row.get("name"),ChatFormatting.GOLD,
                    ()->review(m,src,p,row,id,page),row.get("program")));
        }
        if(rows.isEmpty())tiles.put(13,tile(Items.PAPER,"Нет ожидающих заявок",ChatFormatting.GRAY,null));
        if(page>0)tiles.put(18,tile(Items.ARROW,"Назад",ChatFormatting.WHITE,()->queue(m,src,p,page-1)));
        if(start+7<rows.size())tiles.put(26,tile(Items.ARROW,"Дальше",ChatFormatting.WHITE,()->queue(m,src,p,page+1)));
        tiles.put(22,tile(Items.ARROW,"К управлению",ChatFormatting.WHITE,()->adminMenu(m,src)));
        open(p,"Комиссия • заявки",3,tiles,()->operator(p));
    }
    private static void review(ElectionModule m,CommandSourceStack src,ServerPlayer p,Map<String,String> row,UUID id,int page){
        var tiles=new LinkedHashMap<Integer,Tile>();
        tiles.put(4,tile(Items.WRITABLE_BOOK,row.get("name"),ChatFormatting.GOLD,null,row.get("program")));
        if(m.actionPossible("approve"))tiles.put(11,option(p,m,"approve",id));
        if(m.actionPossible("reject"))tiles.put(15,option(p,m,"reject",id));
        tiles.put(22,tile(Items.ARROW,"К заявкам",ChatFormatting.WHITE,()->queue(m,src,p,page)));
        open(p,"Комиссия • решение",3,tiles,()->operator(p));
    }
    private static void moderation(ElectionModule m,CommandSourceStack src,ServerPlayer p){
        var tiles=new LinkedHashMap<Integer,Tile>();
        var rows=m.ledger.view(((Number)m.publicElection.get("cycle")).intValue(),"DRAFT");
        if(rows.isEmpty()||!m.termActive())tiles.put(13,tile(Items.PAPER,"Нет инициатив на проверку",ChatFormatting.GRAY,null));
        else{
            var row=rows.getFirst(); UUID id=UUID.fromString(row.id());
            tiles.put(4,tile(Items.WRITABLE_BOOK,row.title(),ChatFormatting.GOLD,null,row.body()));
            tiles.put(11,option(p,m,"publish_mandate",id));tiles.put(15,option(p,m,"dismiss_mandate",id));
        }
        tiles.put(22,tile(Items.ARROW,"К управлению",ChatFormatting.WHITE,()->adminMenu(m,src)));
        open(p,"Комиссия • инициативы",3,tiles,()->operator(p));
    }
    @SuppressWarnings("unchecked") static int auditMenu(ElectionModule m,CommandSourceStack src,long before){
        var rows=m.ledger.auditBefore(before);
        if(!(src.getEntity() instanceof ServerPlayer p)){
            rows.forEach(e->src.sendSuccess(()->Component.literal("#"+e.revision()+" "+e.actor()+" "+e.action()+" "+e.reason()),false));return 1;
        }
        if(!operator(p))return 0;
        var tiles=new LinkedHashMap<Integer,Tile>();
        var alerts=(List<Map<String,Object>>)m.adminState(before).get("alerts");
        var messages=alerts.stream().map(a->String.valueOf(a.get("detail"))).toArray(String[]::new);
        tiles.put(4,tile(Items.COMPASS,"Сигналы проверки",ChatFormatting.GOLD,null,messages.length==0?new String[]{"Активных сигналов нет"}:messages));
        int max=Math.min(27,rows.size());
        for(int i=0;i<max;i++){
            var e=rows.get(i);
            tiles.put(9+i,tile(Items.PAPER,"#"+e.revision()+" • "+e.action(),ChatFormatting.WHITE,null,
                    DATE.format(Instant.ofEpochMilli(e.time()))+" • "+e.source(),e.actor(),
                    e.subject().isBlank()?"":e.subject(),e.reason()));
        }
        tiles.put(40,tile(Items.ARROW,"К управлению",ChatFormatting.WHITE,()->adminMenu(m,src)));
        if(max>0&&rows.size()>=max&&m.ledger.auditBefore(rows.get(max-1).revision()).size()>0)
            tiles.put(44,tile(Items.ARROW,"Более ранние записи",ChatFormatting.WHITE,()->auditMenu(m,src,rows.get(max-1).revision())));
        open(p,"Комиссия • журнал",5,tiles,()->operator(p));return 1;
    }
    private static Tile option(ServerPlayer p,ElectionModule m,String action,UUID subject){
        boolean destructive=Set.of("annul","reject","dismiss_mandate").contains(action);
        // Freeze the authority revision when the operator opens the menu, not when they click a stale card.
        String command=m.suggestMutation(action,subject);
        return tile(destructive?Items.REDSTONE:Items.EMERALD,ElectionModule.label(action),
                destructive?ChatFormatting.RED:ChatFormatting.GREEN,
                ()->go(p,()->p.sendSystemMessage(ElectionModule.suggest("Введите причину и подтвердите",command,ChatFormatting.AQUA))),
                "Запрашивает причину. Один клик не меняет состояние.");
    }
    private static void go(ServerPlayer p,Runnable action){p.closeContainer();action.run();}
    private static Tile tile(Item item,String title,ChatFormatting color,Runnable click,String... lore){
        var stack=new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME,Component.literal(title).withStyle(color));
        var lines=new ArrayList<Component>();
        for(var s:lore){
            s=Objects.requireNonNullElse(s,"").strip();
            while(!s.isEmpty()&&lines.size()<18){
                int end=s.offsetByCodePoints(0,Math.min(56,s.codePointCount(0,s.length())));
                if(end<s.length()){
                    int space=s.lastIndexOf(' ',end);
                    if(space>10)end=space;
                }
                lines.add(Component.literal(s.substring(0,end)).withStyle(ChatFormatting.GRAY));
                s=s.substring(end).stripLeading();
            }
        }
        stack.set(DataComponents.LORE,new ItemLore(lines));
        return new Tile(stack,click);
    }
    private static void open(ServerPlayer p,String title,int rows,Map<Integer,Tile> tiles,BooleanSupplier authorization){
        if(!authorization.getAsBoolean())return;
        var copy=Map.copyOf(tiles);
        var chest=new SimpleContainer(rows*9);
        copy.forEach((slot,tile)->chest.setItem(slot,tile.item()));
        var type=rows==3?MenuType.GENERIC_9x3:MenuType.GENERIC_9x5;
        p.openMenu(new SimpleMenuProvider((id,inv,user)->new ChestMenu(type,id,inv,chest,rows){
            @Override public boolean stillValid(Player player){return player==p&&authorization.getAsBoolean();}
            @Override public ItemStack quickMoveStack(Player player,int index){return ItemStack.EMPTY;}
            @Override public void clicked(int slot,int button,ContainerInput click,Player player){
                if(!stillValid(player)||click!=ContainerInput.PICKUP||button!=0||!getCarried().isEmpty())return;
                var tile=copy.get(slot);
                if(tile!=null&&tile.select()!=null)tile.select().run();
            }
        },Component.literal(title)));
    }
}
