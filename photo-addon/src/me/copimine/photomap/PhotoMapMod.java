package me.copimine.photomap;

import java.util.UUID;
import java.util.HashMap;
import java.util.HashSet;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.Optional;
import java.util.regex.Pattern;
import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.PatternStringArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class PhotoMapMod implements DedicatedServerModInitializer {
    PhotoService service;
    private ThreadPoolExecutor io;
    private final HashSet<UUID> fetching=new HashSet<>();
    private final HashMap<UUID,Long> open=new HashMap<>();
    @Override public void onInitializeServer(){
        String token=System.getenv("COPIMINE_PHOTO_MAP_TOKEN");
        try{service=new PhotoService(token,Integer.parseInt(System.getenv().getOrDefault("COPIMINE_PHOTO_MAP_PORT","25847")));}
        catch(IllegalArgumentException ex){return;}
        io=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(12),r->{
            var t=new Thread(r,"copimine-photo-read");t.setDaemon(true);return t;
        },new ThreadPoolExecutor.AbortPolicy());
        io.allowCoreThreadTimeOut(true);
        ServerLifecycleEvents.SERVER_STOPPING.register(s->{io.shutdownNow();open.clear();fetching.clear();});
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server)->open.remove(handler.player.getUUID()));
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,env)->dispatcher.register(
            literal("cmphoto")
                .executes(ctx->{help(ctx.getSource());return 1;})
                .then(literal("list").executes(ctx->{list(ctx.getSource());return 1;}))
                .then(argument("code",new PatternStringArgument(Pattern.compile("[a-f0-9]{8,32}"),Optional.empty()).toBrigadier()).executes(ctx->{
                    issue(ctx.getSource(),ctx.getArgument("code",String.class));return 1;
                }))));
        UseBlockCallback.EVENT.register((p,world,hand,hit)->{
            if(hand!=InteractionHand.MAIN_HAND || !(p instanceof ServerPlayer player) || !(world instanceof ServerLevel level)
                || !p.isShiftKeyDown() || !(p.getMainHandItem().isEmpty() || p.getMainHandItem().is(Items.MAP))
                || !near(player,level,hit.getBlockPos()) || !ready(player))return InteractionResult.PASS;
            if(player.containerMenu instanceof PhotoMenu m && m.current())return InteractionResult.SUCCESS;
            long now=System.nanoTime();
            Long last=open.get(player.getUUID());
            if(last!=null && now-last<300_000_000L)return InteractionResult.SUCCESS;
            open.put(player.getUUID(),now);
            player.openMenu(new SimpleMenuProvider((id,inventory,u)->new PhotoMenu(id,player,hit.getBlockPos(),this),
                Component.literal("Стол картографа · Фотокарты")));
            if(player.containerMenu instanceof PhotoMenu m && !fetch(player,()->service.list(player.getUUID()),m::list))m.list(null);
            return InteractionResult.SUCCESS;
        });
    }



    private static void help(CommandSourceStack src){
        src.sendSuccess(()->Component.literal("/cmphoto <код> — напечатать всю картину за пустые карты. /cmphoto list — показать коды. Коды есть на copimine.ru/photo-maps."),false);
    }

    private void list(CommandSourceStack src){
        ServerPlayer p=src.getPlayer();
        if(p==null){src.sendFailure(Component.literal("Команда доступна только игроку."));return;}
        if(!ready(p)){src.sendFailure(Component.literal("Войдите в игру и авторизуйтесь."));return;}
        if(!fetch(p,()->service.list(p.getUUID()),assets->{
            if(assets==null){p.sendSystemMessage(Component.literal("Список недоступен. Откройте copimine.ru/photo-maps."));return;}
            if(assets.isEmpty()){p.sendSystemMessage(Component.literal("Нет одобренных фотокарт."));return;}
            for(var a:assets){
                var code=a.id().substring(0,8);
                p.sendSystemMessage(Component.literal("• ").withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal(code).withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent.SuggestCommand("/cmphoto "+a.id()))))
                    .append(Component.literal(" — "+a.title()+" · карт: "+a.count()).withStyle(ChatFormatting.GRAY)));
            }
        })) src.sendFailure(Component.literal("Мастерская занята. Попробуйте через секунду."));
    }

    private void issue(CommandSourceStack src,String code){
        ServerPlayer p=src.getPlayer();
        if(p==null){src.sendFailure(Component.literal("Команда доступна только игроку."));return;}
        if(!ready(p)){src.sendFailure(Component.literal("Войдите в игру и авторизуйтесь."));return;}
        if(!code.matches("[a-f0-9]{8,32}")){src.sendFailure(Component.literal("Код: от 8 до 32 знаков 0-9 и a-f."));return;}
        UUID uuid=p.getUUID();
        if(!fetch(p,()->service.project(uuid,code),job->{
            if(p.containerMenu!=p.inventoryMenu){
                p.sendSystemMessage(Component.literal("Закройте открытое меню и повторите команду."));return;
            }
            p.sendSystemMessage(Component.literal(PhotoPrinter.deliver(p,job)));
        })) src.sendFailure(Component.literal("Мастерская занята. Попробуйте через секунду."));
    }

    static boolean ready(ServerPlayer p) {
        // Never derive ownership from an offline, unauthenticated nickname.
        return p.connection!=null && !p.hasDisconnected() && p.isAlive() && !p.isSpectator()
            && (p.level().getServer().usesAuthentication()||AuthModule.required()) && AuthModule.isAuthenticated(p);
    }
    static boolean near(ServerPlayer player,ServerLevel level,BlockPos pos){
        return player.level()==level && player.isWithinBlockInteractionRange(pos,0)
            && level.hasChunk(pos.getX()>>4,pos.getZ()>>4) && level.getBlockState(pos).is(Blocks.CARTOGRAPHY_TABLE);
    }
    <T> boolean fetch(ServerPlayer p,Callable<T> read,Consumer<T> finish){
        var uuid=p.getUUID();var server=p.level().getServer();
        if(!fetching.add(uuid))return false;
        try{
            io.execute(()->{
                T result=null;
                try{result=read.call();}catch(Exception ignored){}
                final T value=result;
                if(!server.isRunning())return;
                server.execute(()->{
                    fetching.remove(uuid);
                    if(server.getPlayerList().getPlayer(uuid)==p && ready(p))finish.accept(value);
                });
            });
            return true;
        }catch(RejectedExecutionException ex){fetching.remove(uuid);return false;}
    }
}
