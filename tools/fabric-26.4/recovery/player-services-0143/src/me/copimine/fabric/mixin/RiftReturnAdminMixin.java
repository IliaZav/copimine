package me.copimine.fabric.mixin;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.copimine.fabric.RiftServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Authoritative gate only at the separately registered cmriftreturn literal in the pinned RiftServer. */
@Mixin(value=RiftServer.class, remap=false)
public abstract class RiftReturnAdminMixin {
    @Redirect(method="lambda$onInitializeServer$4", at=@At(value="INVOKE", target="Lnet/minecraft/commands/Commands;literal(Ljava/lang/String;)Lcom/mojang/brigadier/builder/LiteralArgumentBuilder;"), require=1)
    private static LiteralArgumentBuilder<CommandSourceStack> copimine$requireAdmin(String name) {
        if(!"cmriftreturn".equals(name)) throw new IllegalStateException("The pinned Rift return command changed");
        return Commands.literal(name).requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_ADMIN)));
    }
}
