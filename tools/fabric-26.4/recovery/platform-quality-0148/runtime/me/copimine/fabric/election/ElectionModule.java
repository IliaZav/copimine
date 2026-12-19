package me.copimine.fabric.election;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.commands.arguments.IntegerArgument;
import me.copimine.fabric.PlayerMenu;
import net.minecraft.ChatFormatting;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import static net.minecraft.commands.Commands.*;

/**
 * Durable election state machine. It is deliberately server-only: a client
 * cannot set a phase, approve a candidate or cast a second vote. The store is
 * a separate preview file; production PostgreSQL remains untouched until the
 * migration is accepted.
 */
public final class ElectionModule implements DedicatedServerModInitializer {
    private static ElectionModule INSTANCE;
    public enum Phase { IDLE, APPLICATIONS, REVIEW, CAMPAIGN, DEBATES, VOTING, COUNTING, SECOND_ROUND, PRESIDENT }
    private static final Path FILE=FabricLoader.getInstance().getConfigDir().resolve("copimine/election.properties");
    private Phase phase=Phase.IDLE;
    private int cycle=1;
    private long termEnd;
    private UUID president;
    private String presidentName="";
    private final LinkedHashMap<UUID,String> applications=new LinkedHashMap<>();
    private final LinkedHashMap<UUID,String> candidates=new LinkedHashMap<>();
    private final LinkedHashSet<UUID> rejected=new LinkedHashSet<>();
    private final LinkedHashMap<UUID,UUID> votes=new LinkedHashMap<>();
    private final LinkedHashSet<UUID> secondRound=new LinkedHashSet<>();
    private final LinkedHashMap<UUID,String> names=new LinkedHashMap<>();
    private final List<History> history=new ArrayList<>();
    private Properties committed;
    public record History(int cycle,String president,long endedAt){}

    @Override public void onInitializeServer(){
        INSTANCE=this;
        PlayerMenu.register(PlayerMenu.Service.ELECTION,this::physicalAction);
        try{committed=ElectionStore.read(FILE);restore(committed);}
        catch(IOException e){throw new IllegalStateException("Cannot read election state",e);}
        publish();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server->{
            if(server.getTickCount()%200==0 && phase==Phase.PRESIDENT && System.currentTimeMillis()>=termEnd){
                clearCycle();commit(null);
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmelection").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                    .executes(c->status(c.getSource()));
            root.then(literal("menu").executes(c->menu(c.getSource(),0))
                .then(argument("index",net.minecraft.commands.arguments.IntegerArgument.integer(0,1000))
                .executes(c->menu(c.getSource(),net.minecraft.commands.arguments.IntegerArgument.getInteger(c,"index")))));
            root.then(literal("ballot").then(argument("key",net.minecraft.commands.arguments.StringArgument.word())
                .executes(c->{
                    String key=net.minecraft.commands.arguments.StringArgument.getString(c,"key");
                    for(UUID id:candidates.keySet())if(key.equals(ballotKey(id)))return vote(c.getSource(),id);
                    return electionFeedback(c.getSource(),"Бюллетень устарел. Проверьте текущий тур.",false);
                })));
            root.then(literal("status").executes(c->status(c.getSource())));
            root.then(literal("apply").then(argument("program",net.minecraft.commands.arguments.MessageArgument.message())
                .executes(c->apply(c.getSource(),net.minecraft.commands.arguments.MessageArgument.getMessage(c,"program").getString()))));
            root.then(literal("program").then(argument("program",net.minecraft.commands.arguments.MessageArgument.message())
                .executes(c->editProgram(c.getSource(),net.minecraft.commands.arguments.MessageArgument.getMessage(c,"program").getString()))));
            root.then(literal("withdraw").executes(c->withdraw(c.getSource())));
            root.then(literal("vote").then(argument("candidate",EntityArgument.player()).executes(c->vote(c.getSource(),
                EntityArgument.getPlayer(c,"candidate").getUUID()))));
            root.then(literal("results").executes(c->results(c.getSource())));
            var admin=literal("admin").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .executes(c->applications(c.getSource(),1))
                .then(literal("applications").executes(c->applications(c.getSource(),1))
                    .then(argument("page",IntegerArgument.integer(1))
                        .executes(c->applications(c.getSource(),IntegerArgument.getInteger(c,"page")))))
                .then(literal("application").then(argument("applicant",UuidArgument.uuid())
                    .executes(c->application(c.getSource(),UuidArgument.getUuid(c,"applicant")))))
                .then(literal("decide").then(argument("cycle",IntegerArgument.integer(1))
                    .then(argument("applicant",UuidArgument.uuid())
                        .then(literal("approve").executes(c->decide(c.getSource(),IntegerArgument.getInteger(c,"cycle"),UuidArgument.getUuid(c,"applicant"),true)))
                        .then(literal("reject").executes(c->decide(c.getSource(),IntegerArgument.getInteger(c,"cycle"),UuidArgument.getUuid(c,"applicant"),false))))))
                .then(literal("open").executes(c->setPhase(c.getSource(),Phase.APPLICATIONS)))
                .then(literal("review").executes(c->setPhase(c.getSource(),Phase.REVIEW)))
                .then(literal("campaign").executes(c->setPhase(c.getSource(),Phase.CAMPAIGN)))
                .then(literal("debates").executes(c->setPhase(c.getSource(),Phase.DEBATES)))
                .then(literal("voting").executes(c->setPhase(c.getSource(),Phase.VOTING)))
                .then(literal("close").executes(c->close(c.getSource())))
                .then(literal("reset").executes(c->reset(c.getSource())))
                .then(literal("approve").then(argument("applicant",StringArgument.word())
                    .executes(c->review(c.getSource(),StringArgument.getString(c,"applicant"),true))))
                .then(literal("reject").then(argument("applicant",StringArgument.word())
                    .executes(c->review(c.getSource(),StringArgument.getString(c,"applicant"),false))));
            root.then(admin);
            dispatcher.register(root);
        });
    }

    private static final int REVIEW_PAGE_SIZE=6;
    private static final String REVIEW_COMMAND="/cmelection admin applications";
    private int round=1;
    public static void openTribune(ServerPlayer player){
        if(INSTANCE==null){me.copimine.fabric.Panel.show(player,"offline","Выборы ещё не инициализированы");return;}
        INSTANCE.menu(player.createCommandSourceStack(),0);
    }
    private void physicalAction(ServerPlayer p,PlayerMenu.Request req){
        if(PlayerMenu.anchor(p,PlayerMenu.Service.ELECTION)==null)return;
        var source=p.createCommandSourceStack();
        switch(req.action()){
            case ELECTION_OPEN -> showMenu(p,0,"",false);
            case ELECTION_BROWSE -> {
                if(req.args() instanceof PlayerMenu.Index i)showMenu(p,i.value(),"",false);
            }
            case ELECTION_APPLY,ELECTION_PROGRAM -> {
                if(!(req.args() instanceof PlayerMenu.Text text))return;
                if(!validProgram(text.value())){
                    electionFeedback(source,"Введите программу: от 1 до 800 символов.",false);
                    return;
                }
                if(req.action()==PlayerMenu.Action.ELECTION_APPLY)apply(source,text.value());
                else if(editProgram(source,text.value())==1)showMenu(p,0,"Программа обновлена.",false);
            }
            case ELECTION_WITHDRAW -> {
                if(!withdrawable(p.getUUID()))electionFeedback(source,"Ваше участие сейчас нельзя отменить.",false);
                else if(withdraw(source)==1)showMenu(p,0,"Участие отменено.",false);
                else showMenu(p,0,"Не удалось снять заявку. Проверьте участие.",false);
            }
            case ELECTION_BALLOT -> {
                if(!(req.args() instanceof PlayerMenu.Text key))return;
                for(var id:eligible())if(ballotKey(id).equals(key.value())){vote(source,id);return;}
                electionFeedback(source,"Бюллетень устарел. Проверьте текущий тур.",false);
            }
            case ELECTION_RESULTS -> showMenu(p,0,phase==Phase.PRESIDENT
                ?"Итоги: "+voteCount(votes.size())+(presidentName.isEmpty()?"":" · "+presidentName)
                :"Голосов: "+votes.size()+". Результаты по кандидатам после подсчёта.",false);
            default -> { }
        }
    }

    static boolean validProgram(String value){
        return value!=null&&!value.isBlank()&&value.length()<=800
            && value.codePoints().noneMatch(Character::isISOControl);
    }
    private boolean withdrawable(UUID id){
        return (phase==Phase.APPLICATIONS||phase==Phase.REVIEW||phase==Phase.CAMPAIGN||phase==Phase.DEBATES)
            && (applications.containsKey(id)||candidates.containsKey(id));
    }
    static String publicTally(Phase phase,String name,UUID id,Collection<UUID> votes){
        if(phase!=Phase.PRESIDENT||id==null)return "";
        return name+": "+voteCount(votes.stream().filter(id::equals).count());
    }
    private static String voteCount(long n){
        long units=n%10,teens=n%100;
        return n+" "+(teens>=11&&teens<=14?"голосов":units==1?"голос":units>=2&&units<=4?"голоса":"голосов");
    }
    private String ballotKey(UUID id){return cycle+"-"+round+"-"+id;}
    private List<UUID> eligible(){
        return candidates.keySet().stream().filter(id->secondRound.isEmpty()||secondRound.contains(id))
            .sorted(Comparator.comparing(this::name).thenComparing(Comparator.naturalOrder())).toList();
    }
    private int menu(CommandSourceStack src,int index){
        var p=player(src);if(p==null)return 0;
        showMenu(p,index,"",true);
        return 1;
    }
    private void showMenu(ServerPlayer p,int index,String feedback,boolean legacy){
        var list=eligible();
        int i=Math.clamp(index,0,Math.max(0,list.size()-1));
        UUID id=list.isEmpty()?null:list.get(i);
        boolean canVote=id!=null && (phase==Phase.VOTING || phase==Phase.SECOND_ROUND)
                && !votes.containsKey(p.getUUID()) && !id.equals(p.getUUID());
        String stage=switch(phase){
            case IDLE->"Ожидание";case APPLICATIONS->"Регистрация";case REVIEW->"Рассмотрение";
            case CAMPAIGN->"Кампания";case DEBATES->"Дебаты";case VOTING,SECOND_ROUND->"Голосование";case COUNTING->"Подсчёт";
            case PRESIDENT->"Президент • "+presidentName;
        };
        var playerId=p.getUUID();
        String status=votes.containsKey(playerId)?"Ваш голос принят":applications.containsKey(playerId)
            ?"Ваша заявка на рассмотрении":rejected.contains(playerId)?"Ваша заявка отклонена":"";
        String mode=phase==Phase.APPLICATIONS&&!applications.containsKey(playerId)?"apply":
            phase==Phase.CAMPAIGN&&candidates.containsKey(playerId)?"edit":"browse";
        var fields=new String[]{stage+"  /  тур "+round+"  /  голосов "+votes.size(),
            ""+i,""+list.size(),id==null?"Нет кандидатов":name(id),id==null?"":candidates.get(id),
            canVote?ballotKey(id):"",status,phase.name(),mode,
            mode.equals("edit")?candidates.get(playerId):"",feedback,
            withdrawable(playerId)?"1":"0",id==null?"":publicTally(phase,name(id),id,votes.values())};
        if(!me.copimine.fabric.Panel.menu(p,"vote",fields)&&legacy)
            me.copimine.fabric.Panel.show(p,"vote",Arrays.copyOf(fields,8));
    }
    private int electionFeedback(CommandSourceStack src,String message,boolean success){
        if(src.getEntity() instanceof ServerPlayer p)showMenu(p,0,message,false);
        if(success)src.sendSuccess(()->Component.literal(message),false);
        else src.sendFailure(Component.literal(message));
        return success?1:0;
    }
    private void publish(){
        var results=new HashMap<UUID,Integer>();
        if(phase==Phase.PRESIDENT)votes.values().forEach(id->results.merge(id,1,Integer::sum));
        me.copimine.fabric.PublicFeed.publish("election",Map.of("phase",phase,"cycle",cycle,"round",round,
            "turnout",votes.size(),"president",presidentName,"termEnd",termEnd,
            "candidates",eligible().stream().map(id->Map.of("name",name(id),"program",candidates.get(id),
                "votes",results.getOrDefault(id,phase==Phase.PRESIDENT?0:-1))).toList()));
        me.copimine.fabric.PublicFeed.publish("elections/history",history);
    }
    private int status(CommandSourceStack src){
        src.sendSuccess(()->Component.literal("Выборы #"+cycle+" • "+phase
                +" • кандидатов "+candidates.size()+" • голосов "+votes.size()
                +(president==null?"":" • президент "+presidentName)),false);
        return 1;
    }
    private int apply(CommandSourceStack src,String program){
        if(phase!=Phase.APPLICATIONS){return electionFeedback(src,"Приём заявок закрыт",false);}
        var p=player(src);if(p==null)return 0;
        if(applications.containsKey(p.getUUID())){return electionFeedback(src,"Заявка уже подана",false);}
        if(program==null||program.isBlank()||program.length()>800){return electionFeedback(src,"Программа 1..800 символов",false);}
        applications.put(p.getUUID(),program);names.put(p.getUUID(),p.getName().getString());if(!commit(src))return electionFeedback(src,"Не удалось сохранить. Состояние не изменилось.",false);
        return electionFeedback(src,"Заявка принята. Ожидайте рассмотрения.",true);
    }
    private int editProgram(CommandSourceStack src,String program){
        if(phase!=Phase.CAMPAIGN){return electionFeedback(src,"Программу можно менять только в кампании",false);}
        var p=player(src);if(p==null||!candidates.containsKey(p.getUUID())){
            return electionFeedback(src,"Вы не зарегистрированный кандидат",false);
        }
        if(program==null||program.isBlank()||program.length()>800){
            return electionFeedback(src,"Программа 1..800 символов",false);
        }
        candidates.put(p.getUUID(),program);if(!commit(src))return electionFeedback(src,"Не удалось сохранить. Состояние не изменилось.",false);
        src.sendSuccess(()->Component.literal("Программа обновлена."),false);return 1;
    }
    private int withdraw(CommandSourceStack src){
        if(phase!=Phase.APPLICATIONS && phase!=Phase.REVIEW && phase!=Phase.CAMPAIGN && phase!=Phase.DEBATES){
            src.sendFailure(Component.literal("Список кандидатов уже зафиксирован"));return 0;
        }
        var p=player(src);if(p==null)return 0;
        if(applications.remove(p.getUUID())==null&&candidates.remove(p.getUUID())==null){
            src.sendFailure(Component.literal("Вы не участвуете"));return 0;
        }
        if(!commit(src))return 0;
        src.sendSuccess(()->Component.literal("Участие отменено."),false);return 1;
    }
    /** Reads only the operator's local moderation queue; never part of PublicFeed. */
    private int applications(CommandSourceStack src,int page){
        var queue=applications.keySet().stream()
            .sorted(Comparator.comparing(this::name,String.CASE_INSENSITIVE_ORDER).thenComparing(Comparator.naturalOrder()))
            .toList();
        int pages=Math.max(1,(queue.size()+REVIEW_PAGE_SIZE-1)/REVIEW_PAGE_SIZE);
        if(page>pages){
            src.sendFailure(Component.literal("Страницы "+page+" нет. Всего страниц: "+pages+"."));
            return 0;
        }
        src.sendSuccess(()->Component.literal("Заявки на выборы #"+cycle+" • "+phase+" • "+queue.size()
            +" • страница "+page+"/"+pages),false);
        if(queue.isEmpty()){
            src.sendSuccess(()->Component.literal("Заявок на рассмотрении нет."),false);
            return 1;
        }
        int start=(page-1)*REVIEW_PAGE_SIZE,end=Math.min(start+REVIEW_PAGE_SIZE,queue.size());
        for(var id:queue.subList(start,end)){
            src.sendSuccess(()->Component.literal(name(id)+" • "+id+"  ")
                .append(suggest("Открыть заявку","/cmelection admin application "+id,ChatFormatting.AQUA)),false);
        }
        if(pages>1)src.sendSuccess(()->Component.empty()
            .append(page>1?suggest("← Назад  ",REVIEW_COMMAND+" "+(page-1),ChatFormatting.GRAY):Component.empty())
            .append(page<pages?suggest("Вперёд →",REVIEW_COMMAND+" "+(page+1),ChatFormatting.GRAY):Component.empty()),false);
        return 1;
    }
    private int application(CommandSourceStack src,UUID id){
        String program=applications.get(id);
        if(program==null){
            src.sendFailure(Component.literal("Этой заявки больше нет. Откройте очередь заново."));
            return 0;
        }
        src.sendSuccess(()->Component.literal("Заявка на выборы #"+cycle+" • "+name(id)+" • "+id),false);
        src.sendSuccess(()->Component.literal(program),false);
        if(phase==Phase.REVIEW){
            String action="/cmelection admin decide "+cycle+" "+id+" ";
            src.sendSuccess(()->Component.empty().append(suggest("Допустить",action+"approve",ChatFormatting.GREEN))
                .append(Component.literal("  ·  ")).append(suggest("Отклонить",action+"reject",ChatFormatting.RED)),false);
        }
        return 1;
    }
    private int decide(CommandSourceStack src,int expectedCycle,UUID id,boolean approve){
        if(expectedCycle!=cycle||!applications.containsKey(id)){
            src.sendFailure(Component.literal("Заявка устарела. Откройте текущую очередь."));
            return 0;
        }
        return review(src,id.toString(),approve);
    }
    private static Component suggest(String text,String command,ChatFormatting color){
        return Component.literal(text).withStyle(style->style.withColor(color)
            .withClickEvent(new ClickEvent.SuggestCommand(command)));
    }
    private int review(CommandSourceStack src,String reference,boolean approve){
        if(phase!=Phase.REVIEW){src.sendFailure(Component.literal("Сейчас не этап рассмотрения"));return 0;}
        // Review the saved application identity, not the current online roster.
        UUID id=null;
        try{
            var supplied=UUID.fromString(reference);
            if(supplied.toString().equalsIgnoreCase(reference)&&applications.containsKey(supplied))id=supplied;
        }catch(IllegalArgumentException notUuid){}
        if(id==null){
            for(var applicant:applications.keySet()){
                var savedName=names.get(applicant);
                if(savedName==null||!savedName.equalsIgnoreCase(reference))continue;
                if(id!=null){src.sendFailure(Component.literal("Имя неоднозначно. Укажите UUID из заявки."));return 0;}
                id=applicant;
            }
        }
        if(id==null){src.sendFailure(Component.literal("Заявка не найдена. Укажите сохранённое имя или UUID."));return 0;}
        String program=applications.remove(id);
        if(approve){candidates.put(id,program);rejected.remove(id);}
        else rejected.add(id);
        if(!commit(src))return 0;
        src.sendSuccess(()->Component.literal(approve?"Кандидат допущен":"Заявка отклонена"),false);
        return 1;
    }
    private int vote(CommandSourceStack src,UUID candidate){
        if(phase!=Phase.VOTING&&phase!=Phase.SECOND_ROUND){
            return electionFeedback(src,"Голосование не открыто",false);
        }
        var p=player(src);if(p==null)return 0;
        if(!secondRound.isEmpty()&&!secondRound.contains(candidate)){
            return electionFeedback(src,"Кандидат не прошёл в текущий тур",false);
        }
        if(!candidates.containsKey(candidate)){return electionFeedback(src,"Этот игрок не кандидат",false);}
        if(candidate.equals(p.getUUID())){return electionFeedback(src,"Нельзя голосовать за себя",false);}
        if(votes.containsKey(p.getUUID())){return electionFeedback(src,"Голос уже учтён",false);}
        names.put(p.getUUID(),p.getName().getString());
        votes.put(p.getUUID(),candidate);if(!commit(src))return electionFeedback(src,"Не удалось сохранить. Голос не учтён.",false);
        return electionFeedback(src,"Голос учтён.",true);
    }
    private int close(CommandSourceStack src){
        boolean wasSecond=phase==Phase.SECOND_ROUND;
        if(phase!=Phase.VOTING&&!wasSecond){src.sendFailure(Component.literal("Голосование не идёт"));return 0;}
        phase=Phase.COUNTING;
        var counts=new LinkedHashMap<UUID,Integer>();
        for(var v:votes.values())counts.merge(v,1,Integer::sum);
        if(counts.isEmpty()){
            clearCycle();if(!commit(src))return 0;
            src.sendSuccess(()->Component.literal("Голосов нет. Выборы отменены."),false);
            return 1;
        }
        var result=Ballot.count(votes.values(),wasSecond);
        var winner=result.winner();
        if(winner==null){
            secondRound.clear();secondRound.addAll(result.finalists());round++;
            phase=Phase.SECOND_ROUND;votes.clear();if(!commit(src))return 0;
            src.sendSuccess(()->Component.literal("Назначен тур "+round+" • кандидатов "+secondRound.size()),false);
            return 1;
        }
        president=winner;presidentName=name(winner);termEnd=System.currentTimeMillis()+14L*24*3600*1000;
        phase=Phase.PRESIDENT;if(!commit(src))return 0;
        me.copimine.fabric.PublicFeed.publishEvent("election.finished",Map.of(
                "cycle",cycle,"round",round,"president",presidentName,"termEnd",termEnd));
        me.copimine.fabric.PublicFeed.publishEvent("president.changed",Map.of(
                "president",presidentName,"uuid",winner.toString(),"termEnd",termEnd));
        src.sendSuccess(()->Component.literal("Президент избран: "+presidentName),false);
        return 1;
    }
    private int results(CommandSourceStack src){
        var counts=new LinkedHashMap<UUID,Integer>();
        for(var v:votes.values())counts.merge(v,1,Integer::sum);
        src.sendSuccess(()->Component.literal("Фаза "+phase+" • голосов "+votes.size()
                +(president==null?"":" • президент "+presidentName)),false);
        if(phase==Phase.PRESIDENT)counts.forEach((id,n)->src.sendSuccess(()->Component.literal(name(id)+": "+n),false));
        return 1;
    }
    private int setPhase(CommandSourceStack src,Phase next){
        boolean allowed=switch(phase){
            case IDLE->next==Phase.APPLICATIONS;
            case APPLICATIONS->next==Phase.REVIEW;
            case REVIEW->(next==Phase.CAMPAIGN||next==Phase.DEBATES) && applications.isEmpty();
            case CAMPAIGN->next==Phase.DEBATES;
            case DEBATES->next==Phase.VOTING;
            default->false;
        };
        if(!allowed){src.sendFailure(Component.literal("Недопустимый этап или остались заявки"));return 0;}
        if(next==Phase.VOTING&&candidates.isEmpty()){src.sendFailure(Component.literal("Нет кандидатов"));return 0;}
        phase=next;votes.clear();if(next!=Phase.SECOND_ROUND)secondRound.clear();
        if(!commit(src))return 0;
        me.copimine.fabric.PublicFeed.publishEvent("election."+switch(next){
            case APPLICATIONS->"opened";case VOTING->"voting.started";default->"stage.changed";},Map.of(
                "cycle",cycle,"round",round,"phase",next.name()));
        src.sendSuccess(()->Component.literal("Фаза выборов: "+phase),false);return 1;
    }
    private void clearCycle(){
        if(president!=null)history.add(new History(cycle,presidentName,System.currentTimeMillis()));
        if(history.size()>50)history.subList(0,history.size()-50).clear();
        president=null;presidentName="";termEnd=0;names.clear();round=1;
        phase=Phase.IDLE;cycle++;applications.clear();candidates.clear();rejected.clear();
        votes.clear();secondRound.clear();
    }
    private int reset(CommandSourceStack src){
        clearCycle();if(!commit(src))return 0;
        src.sendSuccess(()->Component.literal("Выборы сброшены. Цикл "+cycle),false);return 1;
    }
    private ServerPlayer player(CommandSourceStack src){
        try{return src.getPlayerOrException();}
        catch(Exception e){src.sendFailure(Component.literal("Нужен игрок"));return null;}
    }
    private String name(UUID id){
        return names.getOrDefault(id,id.toString());
    }
    private boolean commit(CommandSourceStack src){
        var next=snapshot();
        try{
            ElectionStore.write(FILE,next);
        }catch(IOException e){
            restore(committed);
            if(src!=null)src.sendFailure(Component.literal("Изменения не сохранены. Состояние выборов не изменилось."));
            System.err.println("Election state not committed: "+e.getClass().getSimpleName());
            return false;
        }
        committed=next;
        publish();
        return true;
    }
    private Properties snapshot(){
        var p=new Properties();
        p.setProperty("round",""+round);
        rejected.forEach(id->p.setProperty("reject."+id,"true"));
        p.setProperty("phase",phase.name());p.setProperty("cycle",Integer.toString(cycle));
        p.setProperty("termEnd",Long.toString(termEnd));
        p.setProperty("president",president==null?"":president.toString());
        p.setProperty("presidentName",presidentName);
        for(var e:applications.entrySet())p.setProperty("app."+e.getKey(),e.getValue());
        for(var e:candidates.entrySet())p.setProperty("cand."+e.getKey(),e.getValue());
        for(var e:votes.entrySet())p.setProperty("vote."+e.getKey(),e.getValue().toString());
        for(var e:names.entrySet())p.setProperty("name."+e.getKey(),e.getValue());
        p.setProperty("second",String.join(",",secondRound.stream().map(UUID::toString).toList()));
        var h=history.stream().map(x->x.cycle()+"|"+x.president()+"|"+x.endedAt())
                .reduce("",(a,b)->a.isEmpty()?b:a+";"+b);
        p.setProperty("history",h);
        return p;
    }
    private void restore(Properties p){
        applications.clear();candidates.clear();votes.clear();names.clear();
        rejected.clear();secondRound.clear();history.clear();president=null;
        try{
            phase=Phase.valueOf(p.getProperty("phase","IDLE"));
            round=Integer.parseInt(p.getProperty("round",phase==Phase.SECOND_ROUND?"2":"1"));
            cycle=Integer.parseInt(p.getProperty("cycle","1"));
            termEnd=Long.parseLong(p.getProperty("termEnd","0"));
            var pres=p.getProperty("president","");if(!pres.isBlank())president=UUID.fromString(pres);
            presidentName=p.getProperty("presidentName","");
            for(var k:p.stringPropertyNames()){
                if(k.startsWith("reject."))rejected.add(UUID.fromString(k.substring(7)));
                if(k.startsWith("app."))applications.put(UUID.fromString(k.substring(4)),p.getProperty(k));
                else if(k.startsWith("cand."))candidates.put(UUID.fromString(k.substring(5)),p.getProperty(k));
                else if(k.startsWith("vote."))votes.put(UUID.fromString(k.substring(5)),
                        UUID.fromString(p.getProperty(k)));
                else if(k.startsWith("name."))names.put(UUID.fromString(k.substring(5)),p.getProperty(k));
            }
            var second=p.getProperty("second","");
            if(!second.isBlank())for(var id:second.split(","))if(!id.isBlank())secondRound.add(UUID.fromString(id));
            var h=p.getProperty("history","");
            if(!h.isBlank())for(var row:h.split(";")){
                var parts=row.split("\\|",3);
                if(parts.length==3)history.add(new History(Integer.parseInt(parts[0]),parts[1],Long.parseLong(parts[2])));
            }
        }catch(Exception e){throw new IllegalStateException("Invalid election state",e);}
    }
}
