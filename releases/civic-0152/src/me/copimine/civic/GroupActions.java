package me.copimine.civic;

import static net.minecraft.commands.Commands.*;
import me.copimine.fabric.auth.AuthModule;
import me.copimine.fabric.event.RiftService;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

/** Only non-destructive actions are available in the group section. */
public final class GroupActions implements DedicatedServerModInitializer {
    @Override public void onInitializeServer(){
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var group=literal("cmgroup").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)));
            for(String op:new String[]{"heal","feed"}){
                group.then(literal(op).then(literal("confirm").executes(c->apply(c.getSource(),op))));
            }
            dispatcher.register(group);
        });
    }

    private static int apply(CommandSourceStack src,String op){
        var actor=src.getPlayer();
        if(actor!=null&&!AuthModule.isAuthenticated(actor))return 0;
        int changed=0,skipped=0;
        for(var p:src.getServer().getPlayerList().getPlayers()){
            if(p.hasDisconnected()||!p.isAlive()||p.isSpectator()||!AuthModule.isAuthenticated(p)
                    ||RiftService.get().participant(p)){
                skipped++;
                continue;
            }
            if(op.equals("heal")){
                if(p.getHealth()>=p.getMaxHealth())continue;
                p.setHealth(p.getMaxHealth());
            }else{
                var food=p.getFoodData();
                if(food.getFoodLevel()>=20&&food.getSaturationLevel()>=5)continue;
                food.setFoodLevel(20);
                food.setSaturation(Math.max(5,food.getSaturationLevel()));
            }
            changed++;
        }
        var result=Component.literal((op.equals("heal")?"Вылечено":"Накормлено")+" игроков: "+changed+
            ". Вне действия: "+skipped+". Остальным помощь не нужна.");
        src.sendSuccess(()->result,true);
        return changed;
    }
}
