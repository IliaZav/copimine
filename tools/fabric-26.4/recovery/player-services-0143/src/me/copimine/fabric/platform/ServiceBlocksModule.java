package me.copimine.fabric.platform;

import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;
import static net.minecraft.commands.Commands.*;

/** Operator-only distribution of the physical service blocks. */
public final class ServiceBlocksModule implements DedicatedServerModInitializer {
    @Override public void onInitializeServer(){
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("cmblocks").requires(hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)))
                    .executes(c->{
                        c.getSource().sendSuccess(()->Component.literal("Блоки: "+String.join(", ",
                                PlatformBlocks.items().keySet())),false);
                        return 1;
                    });
            root.then(literal("list").executes(c->{
                c.getSource().sendSuccess(()->Component.literal("Блоки: "+String.join(", ",
                        PlatformBlocks.items().keySet())),false);
                return 1;
            }));
            // The admin menu uses the inventory-only operation; the existing explicit give command remains an admin fallback.
            root.then(literal("supply")
                    .then(argument("id",StringArgument.word()).executes(c->{
                        var p=c.getSource().getPlayerOrException();
                        var item=PlatformBlocks.item(StringArgument.getString(c,"id"));
                        if(item==null){c.getSource().sendFailure(Component.literal("Неизвестный блок"));return 0;}
                        var stack=new ItemStack(item);
                        var inventory=p.getInventory();
                        if((inventory.getFreeSlot()<0&&inventory.getSlotWithRemainingSpace(stack)<0)||!inventory.add(stack)||!stack.isEmpty()){
                            c.getSource().sendFailure(Component.literal("Нет места в инвентаре. Блок не выдан."));
                            return 0;
                        }
                        c.getSource().sendSuccess(()->Component.literal("Блок в инвентаре: ").append(item.getName(new ItemStack(item))),false);
                        return 1;
                    })));
            root.then(literal("give")
                    .then(argument("player",EntityArgument.player())
                    .then(argument("id",StringArgument.word()).executes(c->{
                        var p=EntityArgument.getPlayer(c,"player");
                        var item=PlatformBlocks.item(StringArgument.getString(c,"id"));
                        if(item==null){
                            c.getSource().sendFailure(Component.literal("Неизвестный блок"));
                            return 0;
                        }
                        var stack=new ItemStack(item);
                        if(!p.getInventory().add(stack))
                            p.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(
                                    p.level(),p.getX(),p.getY()+.5,p.getZ(),stack));
                        c.getSource().sendSuccess(()->Component.literal("Выдан "+StringArgument.getString(c,"id")),false);
                        return 1;
                    }))));
            dispatcher.register(root);
        });
    }
}