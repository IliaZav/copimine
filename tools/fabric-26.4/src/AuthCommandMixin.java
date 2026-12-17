package me.copimine.fabric.mixin;

import me.copimine.fabric.auth.AuthModule;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fail closed for player commands before login; console is never affected. */
@Mixin(Commands.class)
abstract class AuthCommandMixin {
    @Inject(method="performCommand",at=@At("HEAD"),cancellable=true)
    private static void copimine$parsed(CommandSourceStack source,net.minecraft.commands.ParseBox.Result parsed,
            String command,CallbackInfo ci){
        if(!AuthModule.allowsCommand(source,command))ci.cancel();
    }
    @Inject(method="performPrefixedCommand",at=@At("HEAD"),cancellable=true)
    private void copimine$authCommand(CommandSourceStack source,String command,CallbackInfo ci){
        if(!AuthModule.allowsCommand(source,command))ci.cancel();
    }
}