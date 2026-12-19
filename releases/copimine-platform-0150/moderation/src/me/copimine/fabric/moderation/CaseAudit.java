package me.copimine.fabric.moderation;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;
import static me.copimine.fabric.moderation.ModerationPolicy.*;

final class CaseAudit implements AutoCloseable {
    private static final org.slf4j.Logger LOG=LoggerFactory.getLogger("CopiMine Moderation");
    private final MinecraftServer server;
    private final AppendLog<Case> log;
    private final ArrayDeque<Case> recent=new ArrayDeque<>();
    private boolean failed;
    CaseAudit(MinecraftServer server,Path path)throws IOException{
        this.server=server;
        log=new AppendLog<>(path,Case.class,Case::seq,Case::valid,8L*1024*1024,this::index);
    }
    private void index(Case row){recent.addFirst(row);if(recent.size()>64)recent.removeLast();}
    private void error(Exception e){if(!failed){failed=true;LOG.error("Moderation audit disabled: {}",e.toString());}}
    boolean healthy(){return !failed&&log.healthy();}
    List<Case> recent(){return List.copyOf(recent);}
    private NameAndId resolve(String subject) {
        var p=server.getPlayerList().getPlayerByName(subject);
        if(p!=null)return new NameAndId(p.getGameProfile());
        UUID uuid;
        try{uuid=UUID.fromString(subject);}catch(IllegalArgumentException ex){return null;}
        if(!uuid.toString().equalsIgnoreCase(subject))return null;
        p=server.getPlayerList().getPlayer(uuid);
        if(p!=null)return new NameAndId(p.getGameProfile());
        var probe=new NameAndId(uuid,"offline-"+uuid.toString().substring(0,8));
        var existing=server.getPlayerList().getBans().get(probe);
        if(existing!=null)return existing.getUser();
        var data=server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(uuid+".dat");
        return Files.isRegularFile(data,LinkOption.NOFOLLOW_LINKS)?probe:null;
    }
    String use(ServerPlayer admin,Penalty type,String subject,int minutes,String rationale){
        if(!ModerationModule.admin(admin)||!healthy())return "Нет доступа или журнал недоступен. Действие отменено.";
        final String reason=reason(rationale);
        var target=resolve(subject);
        if(target==null)return "Укажи ник игрока онлайн или точный UUID игрока, который уже был на сервере.";
        if(admin.getUUID().equals(target.id())||server.getPlayerList().isOp(target))
            return "Действия против себя или другого оператора запрещены здесь.";
        var live=server.getPlayerList().getPlayer(target.id());
        if(live==null&&(type==Penalty.WARN||type==Penalty.KICK))return "Игрок должен быть онлайн.";
        var bans=server.getPlayerList().getBans();
        var before=bans.get(target);
        if((type==Penalty.BAN||type==Penalty.TEMPBAN)&&before!=null)return "Уже заблокирован. Старое решение сохранено.";
        if(type==Penalty.UNBAN&&before==null)return "Активной блокировки нет.";
        if(type==Penalty.TEMPBAN&&(minutes<5||minutes>43200))return "Допустимый срок: от 5 до 43 200 минут.";
        long now=System.currentTimeMillis();long expires=type==Penalty.TEMPBAN?now+minutes*60_000L:0;
        var id=UUID.randomUUID().toString();var actor=admin.getUUID().toString();
        if(!write(id,actor,target,type,Outcome.INTENT,expires,reason))return "Журнал недоступен: действие не начато.";
        boolean ok=false, dirty=false;
        try{
            switch(type){
                case WARN->live.sendSystemMessage(Component.literal("Предупреждение модератора: "+reason));
                case KICK->live.connection.disconnect(Component.literal("Исключён с сервера: "+reason));
                case BAN,TEMPBAN->{
                    dirty=true;
                    if(!bans.add(new UserBanListEntry(target,new Date(now),admin.getGameProfile().name(),
                            expires>0?new Date(expires):null,reason)))throw new IOException("native ban rejected");
                    bans.save();
                }
                case UNBAN->{
                    dirty=true;
                    if(!bans.remove(target))throw new IOException("native unban rejected");
                    bans.save();
                }
            }
            ok=true;
        }catch(IOException|RuntimeException e){
            if(dirty)try{
                if(before==null)bans.remove(target);else bans.add(before);
                bans.save();
            }catch(IOException|RuntimeException restore){
                e.addSuppressed(restore);LOG.error("Native ban readback needs operator review for audit case {}",id); 
            }
            LOG.error("Native moderation operation rejected for audit case {}",id,e);
        }
        boolean sealed=write(id,actor,target,type,ok?Outcome.APPLIED:Outcome.FAILED,expires,reason);
        if(ok&&sealed&&(type==Penalty.BAN||type==Penalty.TEMPBAN)&&live!=null)
            live.connection.disconnect(Component.literal("Доступ к серверу ограничен: "+reason));
        if(!sealed)return "Нет подтверждения записи результата. Не повторяй вслепую. Дело: "+id;
        return ok?"Готово. Дело: "+id:"Действие не подтверждено. Дело: "+id;
    }
    private boolean write(String id,String actor,NameAndId target,Penalty type,Outcome outcome,long expires,String reason) {
        try{
            index(log.add(seq->new Case(seq,System.currentTimeMillis(),id,actor,target.id().toString(),target.name(),
                type,outcome,expires,reason),true));return true;
        }catch(IOException|RuntimeException e){error(e);return false;}
    }
    public void close()throws IOException{log.close();}
}
