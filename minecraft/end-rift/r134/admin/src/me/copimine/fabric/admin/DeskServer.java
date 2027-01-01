package me.copimine.fabric.admin;

import com.mojang.brigadier.*;
import com.mojang.brigadier.tree.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.*;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.economy.*;

public final class DeskServer implements DedicatedServerModInitializer {
    private static final java.util.regex.Pattern PRIVATE=java.util.regex.Pattern.compile("(?i)login|register|passwd|password|auth|token|secret|receipt");
    private static final PermissionCheck ADMIN=new PermissionCheck.Require(Permissions.COMMANDS_ADMIN);
    private final Map<ServerPlayer,Long> reports=new WeakHashMap<>();

    public void onInitializeServer(){
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,selection)->{
            var root=dispatcher.getRoot();
            var help=root.getChild("admin").getCommand();
            Command<CommandSourceStack> open=ctx->{
                var src=ctx.getSource();
                ServerPlayer user=src.getPlayer();
                if(user==null)return help.run(ctx);
                return AdminHubRoute.open(src,0);
            };
            dispatcher.register(Commands.literal("admin").requires(Commands.hasPermission(ADMIN)).executes(open));
            dispatcher.register(Commands.literal("cmadmin").requires(Commands.hasPermission(ADMIN)).executes(open)
                .then(Commands.literal("gui").executes(open))
                .then(Commands.literal("classic").executes(open))
                .then(Commands.literal("help").executes(help))
                .then(Commands.literal("finance").then(Commands.argument("request",IntegerArgument.integer(1))
                    .executes(ctx->finance(ctx.getSource(),IntegerArgument.getInteger(ctx,"request"),null))
                    .then(Commands.argument("player",EntityArgument.player()).executes(ctx->finance(ctx.getSource(),
                        IntegerArgument.getInteger(ctx,"request"),EntityArgument.getPlayer(ctx,"player").getUUID()))))));
            if(root.getChild("cmadmin").getCommand()!=open || root.getChild("admin").getCommand()!=open
                || root.getChild("cmadmin").getChild("gui").getCommand()!=open
                || root.getChild("cmadmin").getChild("classic").getCommand()!=open)
                throw new IllegalStateException("CopiMine desk registration failed");
        });
    }
    private static boolean allowed(CommandSourceStack src,ServerPlayer p){
        return p!=null && p.connection!=null && !p.hasDisconnected() && ADMIN.check(src.permissions()) &&
            ADMIN.check(p.permissions()) && src.getServer().getPlayerList().getPlayer(p.getUUID())==p && AuthModule.isAuthenticated(p);
    }
    private static int denied(CommandSourceStack src){
        src.sendFailure(Component.literal("Войдите под учётной записью администратора."));
        return 0;
    }
    private int finance(CommandSourceStack src,int request,UUID id){
        var user=src.getPlayer();
        if(!allowed(src,user)||!ServerPlayNetworking.canSend(user,DeskFrame.ID))return denied(src);
        long now=System.nanoTime();
        long last=reports.getOrDefault(user,now-TimeUnit.SECONDS.toNanos(1));
        if(now-last<TimeUnit.MILLISECONDS.toNanos(600)){
            ServerPlayNetworking.send(user,new DeskFrame(request,"","Дождитесь обновления и повторите запрос."));
            return 0;
        }
        reports.put(user,now);
        var connection=user.connection;
        if(!BankReports.request(src,id,text->{
            if(allowed(src,user) && user.connection==connection && ServerPlayNetworking.canSend(user,DeskFrame.ID))
                ServerPlayNetworking.send(user,new DeskFrame(request,id==null?"":id.toString(),text));
        })){
            ServerPlayNetworking.send(user,new DeskFrame(request,"","Банк недоступен или очередь занята."));
            return 0;
        }
        return 1;
    }

    // Only public command syntax. No command execution, suggestions or argument values on this channel.
    static String catalog(CommandNode<CommandSourceStack> root,CommandSourceStack src){
        StringBuilder text=new StringBuilder();
        var nodes=new ArrayList<>(root.getChildren());
        nodes.sort(Comparator.comparing(n->!n.getName().startsWith("cm")));
        for(var n:nodes){
            if(PRIVATE.matcher(n.getName()).find())continue;
            if(!n.canUse(src) || n.getName().length()>240)continue;
            text.append(n.getName()).append('\n');
            if(text.length()>12000)break;
        }
        for(var n:nodes){
            if(text.length()>64500)break;
            if(PRIVATE.matcher(n.getName()).find()||!n.canUse(src))continue;
            collect(n,src,"",text,0,Math.min(64500,text.length()+5000));
        }
        return text.toString();
    }
    static void collect(CommandNode<CommandSourceStack> n,CommandSourceStack src,String prefix,StringBuilder out,int depth,int budget){
        String path=prefix+n.getUsageText();
        if(path.length()>240 || depth>12 || out.length()>=budget || PRIVATE.matcher(n.getName()).find())return;
        if(n.getCommand()!=null)out.append("=").append(path).append('\n');
        var branch=n.getRedirect()==null?n:n.getRedirect();
        if(branch instanceof RootCommandNode<?> || !branch.canUse(src))return;
        for(var child:branch.getChildren()){
            if(out.length()>=budget)break;
            if(child.canUse(src))collect(child,src,path+" ",out,depth+1,budget);
        }
    }
}

