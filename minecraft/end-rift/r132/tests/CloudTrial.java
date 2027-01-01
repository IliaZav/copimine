package me.copimine.trial;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.PermissionSet;

public final class CloudTrial implements DedicatedServerModInitializer {
    private CommandDispatcher<CommandSourceStack> dispatcher;
    private int ticks;

    @Override public void onInitializeServer() {
        CommandRegistrationCallback.EVENT.register((d, ctx, env) -> dispatcher = d);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks != 80) return;
            try {
                var admin = server.createCommandSourceStack();
                var profile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "CloudGuest");
                var player = new net.minecraft.server.level.ServerPlayer(server,server.overworld(),profile,
                        net.minecraft.server.level.ClientInformation.createDefault());
                var guest = player.createCommandSourceStack().withPermission(PermissionSet.NO_PERMISSIONS);
                var grim = dispatcher.getRoot().getChild("grim");
                if (grim == null) throw new AssertionError("no grim command");
                if (grim.getChildren().size() != 18) throw new AssertionError("command count");
                for (var c : grim.getChildren()) {
                    if (!c.canUse(admin) || c.canUse(guest)) throw new AssertionError(c.getName());
                    System.out.println("GRIM_NODE " + c.getName() + " " + c.canUse(admin) + " " + c.canUse(guest));
                }
                var parse = dispatcher.parse("grim history CloudGuest page 2", admin);
                if (parse.getReader().canRead() || parse.getContext().getCommand() == null)
                    throw new AssertionError("history parse");
                if (!dispatcher.parse("grim reload", guest).getReader().canRead())
                    throw new AssertionError("guest can parse reload");
                for (var cmd : new String[]{"grim help", "grim version", "cmac status"})
                    server.getCommands().performPrefixedCommand(admin,cmd);
                var reload = grim.getChild("reload");
                if (reload == null || !grim.canUse(admin) || !reload.canUse(admin)
                        || (grim.canUse(guest) && reload.canUse(guest)))
                    throw new AssertionError("reload permission");
                // Exercise actual player command packet path, not just console command parsing.
                var guestPacket = server.getCommands().suggestionBox().toPacket(player);
                var opProfile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "CloudOperator");
                var opPlayer = new net.minecraft.server.level.ServerPlayer(server,server.overworld(),opProfile,
                        net.minecraft.server.level.ClientInformation.createDefault());
                server.getPlayerList().op(new net.minecraft.server.players.NameAndId(opProfile));
                var op = opPlayer.createCommandSourceStack();
                if (!reload.canUse(op)) throw new AssertionError("op player command rejected");
                var opPacket = server.getCommands().suggestionBox().toPacket(opPlayer);
                var codec = net.minecraft.network.protocol.game.ClientboundCommandsPacket.STREAM_CODEC;
                var nodeBuilder = new net.minecraft.network.protocol.game.ClientboundCommandsPacket.NodeBuilder<Object>() {
                    public com.mojang.brigadier.builder.ArgumentBuilder<Object, ?> createLiteral(String n) {
                        return com.mojang.brigadier.builder.LiteralArgumentBuilder.<Object>literal(n);
                    }
                    @SuppressWarnings("unchecked")
                    public com.mojang.brigadier.builder.ArgumentBuilder<Object, ?> createArgument(String n,
                          com.mojang.brigadier.arguments.ArgumentType<?> t, net.minecraft.commands.suggestions.CustomSuggestion s) {
                        return com.mojang.brigadier.builder.RequiredArgumentBuilder.<Object,Object>argument(n,
                                (com.mojang.brigadier.arguments.ArgumentType<Object>)t);
                    }
                    public com.mojang.brigadier.builder.ArgumentBuilder<Object, ?> configure(
                          com.mojang.brigadier.builder.ArgumentBuilder<Object, ?> b, boolean exec, boolean restricted) {
                        if (exec) b.executes(c -> 1);
                        return b;
                    }
                };
                var guestBuf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), server.registryAccess());
                var opBuf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), server.registryAccess());
                try {
                    codec.encode(guestBuf,guestPacket);
                    codec.encode(opBuf,opPacket);
                    var guestRoot = codec.decode(guestBuf).getRoot(nodeBuilder);
                    var opRoot = codec.decode(opBuf).getRoot(nodeBuilder);
                    var guestGrim = guestRoot.getChild("grim");
                    var opGrim = opRoot.getChild("grim");
                    if (guestGrim != null && guestGrim.getChild("reload") != null)
                        throw new AssertionError("guest packet exposes reload");
                    if (opGrim == null || opGrim.getChildren().size() != 18)
                        throw new AssertionError("op packet missing Grim commands " + opGrim);
                    System.out.println("R132_CLOUD_PLAYER_PACKET_PASS");
                } finally { guestBuf.release(); opBuf.release(); }
                System.out.println("R132_CLOUD_PASS");
            } catch (Throwable t) {
                System.out.println("TRIAL_FAIL " + t);
                t.printStackTrace();
            } finally { server.halt(false); }
        });
    }
}
