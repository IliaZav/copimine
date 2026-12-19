package me.copimine.fabric.moderation;

import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.slf4j.LoggerFactory;
import static me.copimine.fabric.moderation.ModerationPolicy.*;
import static net.minecraft.commands.Commands.*;

public final class ModerationModule implements DedicatedServerModInitializer {
    private static final org.slf4j.Logger LOG=LoggerFactory.getLogger("CopiMine Moderation");
    private static final PermissionCheck ADMIN=new PermissionCheck.Require(Permissions.COMMANDS_ADMIN);
    private static volatile CaseAudit cases;

    static boolean admin(ServerPlayer player){
        return player!=null && !player.hasDisconnected()&&AuthModule.isAuthenticated(player)&&ADMIN.check(player.permissions());
    }
    @Override public void onInitializeServer(){
        ServerLifecycleEvents.SERVER_STARTING.register(ModerationModule::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(ModerationModule::stop);
        ServerTickEvents.END_SERVER_TICK.register(s->{var b=BlockAudit.live;if(b!=null)b.tick(s.getTickCount());});
        ServerPlayConnectionEvents.DISCONNECT.register((listener,s)->{var b=BlockAudit.live;if(b!=null)b.forget(listener.player.getUUID());});
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,selection)->{
            var node=literal("moderation").requires(hasPermission(ADMIN))
                .executes(c->{ModerationMenu.open(c.getSource().getPlayer());return 1;})
                .then(literal("look").executes(c->look(c.getSource().getPlayer())))
                .then(literal("inspect").then(argument("pos",BlockPosArgument.blockPos()).executes(c->
                    inspect(c.getSource().getPlayer(),BlockPosArgument.getBlockPos(c,"pos")))))
                .then(literal("preview").then(argument("pos",BlockPosArgument.blockPos())
                    .then(argument("radius",IntegerArgument.integer(0,MAX_RADIUS))
                    .then(argument("actor",StringArgument.word()).then(argument("minutes",IntegerArgument.integer(1,1440))
                    .executes(ModerationModule::preview))))))
                .then(literal("apply").then(argument("receipt",StringArgument.word()).executes(c->
                    apply(c.getSource().getPlayer(),StringArgument.getString(c,"receipt")))))
                .then(literal("cases").executes(c->history(c.getSource().getPlayer())));
            for(var p:Penalty.values())node.then(penalty(p));
            dispatcher.register(literal("cmadmin").requires(hasPermission(ADMIN)).then(node));
        });
    }
    private static void start(MinecraftServer server) {
        var dir=server.getWorldPath(LevelResource.ROOT).resolve("copimine-moderation");
        try {
            if(Files.getFileStore(dir.getParent()).supportsFileAttributeView("posix")){
                var privateMode=java.nio.file.attribute.PosixFilePermissions.fromString("rwx------");
                Files.createDirectories(dir,java.nio.file.attribute.PosixFilePermissions.asFileAttribute(privateMode));
                if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))throw new IOException("audit directory not regular");
                Files.setPosixFilePermissions(dir,privateMode);
            }else{
                Files.createDirectories(dir);
                if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))throw new IOException("audit directory not regular");
            }
        }catch(IOException e){LOG.error("Cannot initialize moderation; unavailable",e);return;}
        try{BlockAudit.live=new BlockAudit(server,dir.resolve("blocks.jsonl"));}
        catch(IOException e){LOG.error("Block audit cannot start; original log left unchanged",e);}
        try{cases=new CaseAudit(server,dir.resolve("cases.jsonl"));}
        catch(IOException e){LOG.error("Case audit cannot start; original log left unchanged",e);}
    }
    private static void stop(MinecraftServer server){
        var b=BlockAudit.live;BlockAudit.live=null;var c=cases;cases=null;
        if(b!=null)try{b.close();}catch(IOException e){LOG.error("Block journal close",e);}
        if(c!=null)try{c.close();}catch(IOException e){LOG.error("Case journal close",e);}
    }
    private static int send(ServerPlayer p,String s){if(admin(p))p.sendSystemMessage(Component.literal(s));return 1;}
    static int look(ServerPlayer p){
        if(!admin(p))return 0;
        return p.pick(8,0,false) instanceof BlockHitResult h && h.getType()==HitResult.Type.BLOCK
            ?inspect(p,h.getBlockPos()):send(p,"Посмотри на ближайший блок.");
    }
    static int inspect(ServerPlayer p,BlockPos pos) {
        if(!admin(p))return 0;
        var b=BlockAudit.live;
        if(b==null)return send(p,"Журнал блоков недоступен.");
        var rows=b.at(p.level(),pos);
        if(rows.isEmpty())return send(p,"У этой позиции нет записей. Журнал не восстанавливает прошлое до установки журнала.");
        send(p,"История "+pos.getX()+" "+pos.getY()+" "+pos.getZ()+":");
        for(var c:rows.stream().limit(8).toList()){
            var actor=c.name().isBlank()?"Нет подтверждённого игрока":c.name()+" / "+c.actor();
            send(p,"#"+c.seq()+" "+java.time.Instant.ofEpochMilli(c.time())+" "+edit(c.edit())+
                " • "+actor+" • "+c.before()+" → "+c.after());
        }
        return 1;
    }
    private static String edit(Edit e){return switch(e){
        case BREAK->"Сломал";case PLACE->"Поставил";case TOUCH->"Другое изменение";
        case RESTORE_PENDING->"Восстановление начато";case RESTORE_APPLIED->"Восстановлено";case RESTORE_FAILED->"Не восстановлено";
    };}
    private static int preview(CommandContext<CommandSourceStack> c) {
        var p=c.getSource().getPlayer();
        if(!admin(p))return 0;
        var b=BlockAudit.live;if(b==null||!b.healthy())return send(p,"Журнал блоков недоступен.");
        var level=p.level();
        var actor=StringArgument.getString(c,"actor");
        var target=level.getServer().getPlayerList().getPlayerByName(actor);
        if(target!=null)actor=target.getUUID().toString();
        else try{actor=UUID.fromString(actor).toString();}catch(IllegalArgumentException e){return send(p,"Нужен ник онлайн или UUID из журнала.");}
        var pos=BlockPosArgument.getBlockPos(c,"pos");
        var r=b.preview(p,level,pos,IntegerArgument.getInteger(c,"radius"),actor,
            System.currentTimeMillis()-IntegerArgument.getInteger(c,"minutes")*60_000L);
        if(r==null)return send(p,"Предпросмотр недоступен или затрагивает больше "+MAX_RESTORE+" блоков. Уменьши радиус.");
        send(p,"Предпросмотр: "+r.changes().size()+" к восстановлению, "+r.unsafe()+" пропущено. Мир ещё не изменён.");
        for(var x:r.changes().stream().limit(8).toList())send(p,
            x.key().x()+" "+x.key().y()+" "+x.key().z()+" • "+x.current()+" → "+x.original());
        if(!r.changes().isEmpty())suggest(p,"Подставить подтверждение (30 секунд)","/cmadmin moderation apply "+r.lease());
        return 1;
    }
    static int apply(ServerPlayer p,String token){
        if(!admin(p))return 0;
        var b=BlockAudit.live;if(b==null||!b.healthy())return send(p,"Журнал блоков недоступен, мир не изменён.");
        var pending=b.pending(p);
        int requested=pending==null?0:pending.changes().size();
        int n=b.restore(p,token);
        if(n<0)return send(p,"Предпросмотр просрочен или изменились блоки, измерение либо границы. Мир не изменён.");
        return send(p,n==requested?"Восстановлено: "+n+".":"Восстановлено "+n+" из "+requested+". Остановлено при несовпадении; смотри историю.");
    }
    static int history(ServerPlayer p) {
        if(!admin(p))return 0;
        var c=cases;if(c==null)return send(p,"Журнал дел недоступен.");
        send(p,"Последние дела: игрок, действие, результат, причина.");
        var rows=c.recent().stream().limit(10).toList();
        if(rows.isEmpty())return send(p,"Записей пока нет.");
        for(var row:rows)send(p,"#"+row.seq()+" "+row.subjectName()+" • "+row.penalty()+" • "+row.outcome()+" • "+row.reason());
        return 1;
    }
    private static LiteralArgumentBuilder<CommandSourceStack> penalty(Penalty p){
        var sub=argument("subject",StringArgument.word());
        if(p==Penalty.TEMPBAN)sub.then(argument("minutes",IntegerArgument.integer(5,43200))
            .then(argument("reason",StringArgument.greedyString()).executes(c->enforce(c,p,IntegerArgument.getInteger(c,"minutes")))));
        else sub.then(argument("reason",StringArgument.greedyString()).executes(c->enforce(c,p,0)));
        return literal(p.name().toLowerCase(Locale.ROOT)).then(sub);
    }
    private static int enforce(CommandContext<CommandSourceStack> c,Penalty type,int minutes){
        var p=c.getSource().getPlayer();if(!admin(p))return 0;
        var j=cases;if(j==null)return send(p,"Журнал дел недоступен.");
        try{return send(p,j.use(p,type,StringArgument.getString(c,"subject"),minutes,StringArgument.getString(c,"reason")));}
        catch(IllegalArgumentException e){return send(p,e.getMessage());}
    }
    static int suggest(ServerPlayer p,String label,String command) {
        if(!admin(p))return 0;
        p.sendSystemMessage(Component.literal(label).withStyle(s->s.withColor(ChatFormatting.AQUA)
            .withClickEvent(new ClickEvent.SuggestCommand(command))));
        return 1;
    }
}
