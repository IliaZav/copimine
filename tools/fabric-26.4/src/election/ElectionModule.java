package me.copimine.fabric.election;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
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
    public enum Phase { IDLE, APPLICATIONS, REVIEW, DEBATES, VOTING, COUNTING, SECOND_ROUND, PRESIDENT }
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

    @Override public void onInitializeServer(){
        load();
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmelection").executes(c->status(c.getSource()));
            root.then(literal("status").executes(c->status(c.getSource())));
            root.then(literal("apply").then(argument("program",net.minecraft.commands.arguments.MessageArgument.message())
                .executes(c->apply(c.getSource(),net.minecraft.commands.arguments.MessageArgument.getMessage(c,"program").getString()))));
            root.then(literal("withdraw").executes(c->withdraw(c.getSource())));
            root.then(literal("vote").then(argument("candidate",EntityArgument.player()).executes(c->vote(c.getSource(),
                EntityArgument.getPlayer(c,"candidate").getUUID()))));
            root.then(literal("results").executes(c->results(c.getSource())));
            var admin=literal("admin").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                .then(literal("open").executes(c->setPhase(c.getSource(),Phase.APPLICATIONS)))
                .then(literal("review").executes(c->setPhase(c.getSource(),Phase.REVIEW)))
                .then(literal("debates").executes(c->setPhase(c.getSource(),Phase.DEBATES)))
                .then(literal("voting").executes(c->setPhase(c.getSource(),Phase.VOTING)))
                .then(literal("close").executes(c->close(c.getSource())))
                .then(literal("second").executes(c->setPhase(c.getSource(),Phase.SECOND_ROUND)))
                .then(literal("reset").executes(c->reset(c.getSource())))
                .then(literal("approve").then(argument("player",EntityArgument.player())
                    .executes(c->review(c.getSource(),EntityArgument.getPlayer(c,"player").getUUID(),true))))
                .then(literal("reject").then(argument("player",EntityArgument.player())
                    .executes(c->review(c.getSource(),EntityArgument.getPlayer(c,"player").getUUID(),false))));
            root.then(admin);
            dispatcher.register(root);
        });
    }

    private int status(CommandSourceStack src){
        src.sendSuccess(()->Component.literal("Выборы #"+cycle+" • "+phase
                +" • кандидатов "+candidates.size()+" • голосов "+votes.size()
                +(president==null?"":" • президент "+presidentName)),false);
        return 1;
    }
    private int apply(CommandSourceStack src,String program){
        if(phase!=Phase.APPLICATIONS){src.sendFailure(Component.literal("Приём заявок закрыт"));return 0;}
        var p=player(src);if(p==null)return 0;
        if(applications.containsKey(p.getUUID())){src.sendFailure(Component.literal("Заявка уже подана"));return 0;}
        if(program==null||program.isBlank()||program.length()>800){src.sendFailure(Component.literal("Программа 1..800 символов"));return 0;}
        applications.put(p.getUUID(),program);names.put(p.getUUID(),p.getName().getString());save();
        src.sendSuccess(()->Component.literal("Заявка принята. Ожидайте рассмотрения."),false);
        return 1;
    }
    private int withdraw(CommandSourceStack src){
        var p=player(src);if(p==null)return 0;
        if(applications.remove(p.getUUID())==null&&candidates.remove(p.getUUID())==null){
            src.sendFailure(Component.literal("Вы не участвуете"));return 0;
        }
        save();src.sendSuccess(()->Component.literal("Участие отменено."),false);return 1;
    }
    private int review(CommandSourceStack src,UUID id,boolean approve){
        if(phase!=Phase.REVIEW){src.sendFailure(Component.literal("Сейчас не этап рассмотрения"));return 0;}
        String program=applications.remove(id);
        if(program==null){src.sendFailure(Component.literal("Заявка не найдена"));return 0;}
        if(approve){candidates.put(id,program);rejected.remove(id);}
        else rejected.add(id);
        save();src.sendSuccess(()->Component.literal(approve?"Кандидат допущен":"Заявка отклонена"),false);
        return 1;
    }
    private int vote(CommandSourceStack src,UUID candidate){
        if(phase!=Phase.VOTING&&phase!=Phase.SECOND_ROUND){
            src.sendFailure(Component.literal("Голосование не открыто"));return 0;
        }
        var p=player(src);if(p==null)return 0;
        if(!secondRound.isEmpty()&&!secondRound.contains(candidate)){
            src.sendFailure(Component.literal("Во втором туре только два кандидата"));return 0;
        }
        if(!candidates.containsKey(candidate)){src.sendFailure(Component.literal("Этот игрок не кандидат"));return 0;}
        if(candidate.equals(p.getUUID())){src.sendFailure(Component.literal("Нельзя голосовать за себя"));return 0;}
        if(votes.containsKey(p.getUUID())){src.sendFailure(Component.literal("Голос уже учтён"));return 0;}
        names.put(p.getUUID(),p.getName().getString());
        votes.put(p.getUUID(),candidate);save();
        src.sendSuccess(()->Component.literal("Голос учтён."),false);
        return 1;
    }
    private int close(CommandSourceStack src){
        boolean wasSecond=phase==Phase.SECOND_ROUND;
        if(phase!=Phase.VOTING&&!wasSecond){src.sendFailure(Component.literal("Голосование не идёт"));return 0;}
        phase=Phase.COUNTING;
        var counts=new LinkedHashMap<UUID,Integer>();
        for(var v:votes.values())counts.merge(v,1,Integer::sum);
        if(counts.isEmpty()){
            src.sendSuccess(()->Component.literal("Голосов нет. Выборы отменены."),false);
            phase=Phase.IDLE;save();return 1;
        }
        int best=0,second=0;UUID winner=null;
        for(var e:counts.entrySet()){
            if(e.getValue()>best){second=best;best=e.getValue();winner=e.getKey();}
            else if(e.getValue()>second)second=e.getValue();
        }
        if(!wasSecond&&best*2<=votes.size()&&counts.size()>1){
            secondRound.clear();
            counts.entrySet().stream().sorted(Map.Entry.<UUID,Integer>comparingByValue().reversed())
                .limit(2).forEach(e->secondRound.add(e.getKey()));
            phase=Phase.SECOND_ROUND;votes.clear();save();
            src.sendSuccess(()->Component.literal("Второй тур: два кандидата."),false);
            return 1;
        }
        president=winner;presidentName=name(winner);termEnd=System.currentTimeMillis()+14L*24*3600*1000;
        phase=Phase.PRESIDENT;save();
        src.sendSuccess(()->Component.literal("Президент избран: "+presidentName),false);
        return 1;
    }
    private int results(CommandSourceStack src){
        var counts=new LinkedHashMap<UUID,Integer>();
        for(var v:votes.values())counts.merge(v,1,Integer::sum);
        src.sendSuccess(()->Component.literal("Фаза "+phase+" • голосов "+votes.size()
                +(president==null?"":" • президент "+presidentName)),false);
        counts.forEach((id,n)->src.sendSuccess(()->Component.literal(name(id)+": "+n),false));
        return 1;
    }
    private int setPhase(CommandSourceStack src,Phase next){
        if(next==Phase.VOTING&&candidates.isEmpty()){src.sendFailure(Component.literal("Нет кандидатов"));return 0;}
        phase=next;votes.clear();if(next!=Phase.SECOND_ROUND)secondRound.clear();
        save();src.sendSuccess(()->Component.literal("Фаза выборов: "+phase),false);return 1;
    }
    private int reset(CommandSourceStack src){
        phase=Phase.IDLE;cycle++;applications.clear();candidates.clear();rejected.clear();
        votes.clear();secondRound.clear();save();
        src.sendSuccess(()->Component.literal("Выборы сброшены. Цикл "+cycle),false);return 1;
    }
    private ServerPlayer player(CommandSourceStack src){
        try{return src.getPlayerOrException();}
        catch(Exception e){src.sendFailure(Component.literal("Нужен игрок"));return null;}
    }
    private String name(UUID id){
        return names.getOrDefault(id,id.toString());
    }
    private void save(){
        try{
            Files.createDirectories(FILE.getParent());
            var p=new Properties();
            p.setProperty("phase",phase.name());p.setProperty("cycle",Integer.toString(cycle));
            p.setProperty("termEnd",Long.toString(termEnd));
            p.setProperty("president",president==null?"":president.toString());
            p.setProperty("presidentName",presidentName);
            for(var e:applications.entrySet())p.setProperty("app."+e.getKey(),e.getValue());
            for(var e:candidates.entrySet())p.setProperty("cand."+e.getKey(),e.getValue());
            for(var e:votes.entrySet())p.setProperty("vote."+e.getKey(),e.getValue().toString());
            for(var e:names.entrySet())p.setProperty("name."+e.getKey(),e.getValue());
            p.setProperty("second",String.join(",",secondRound.stream().map(UUID::toString).toList()));
            var tmp=Files.createTempFile(FILE.getParent(),"election-",".tmp");
            try(var out=Files.newOutputStream(tmp)){p.store(out,"CopiMine election preview");}
            Files.move(tmp,FILE,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException e){e.printStackTrace();}
    }
    private void load(){
        if(Files.notExists(FILE))return;
        try{
            var p=new Properties();
            try(var in=Files.newInputStream(FILE)){p.load(in);}
            phase=Phase.valueOf(p.getProperty("phase","IDLE"));
            cycle=Integer.parseInt(p.getProperty("cycle","1"));
            termEnd=Long.parseLong(p.getProperty("termEnd","0"));
            var pres=p.getProperty("president","");if(!pres.isBlank())president=UUID.fromString(pres);
            presidentName=p.getProperty("presidentName","");
            for(var k:p.stringPropertyNames()){
                if(k.startsWith("app."))applications.put(UUID.fromString(k.substring(4)),p.getProperty(k));
                else if(k.startsWith("cand."))candidates.put(UUID.fromString(k.substring(5)),p.getProperty(k));
                else if(k.startsWith("vote."))votes.put(UUID.fromString(k.substring(5)),
                        UUID.fromString(p.getProperty(k)));
                else if(k.startsWith("name."))names.put(UUID.fromString(k.substring(5)),p.getProperty(k));
            }
            var second=p.getProperty("second","");
            if(!second.isBlank())for(var id:second.split(","))if(!id.isBlank())secondRound.add(UUID.fromString(id));
        }catch(Exception e){throw new IllegalStateException("Invalid election state",e);}
    }
}