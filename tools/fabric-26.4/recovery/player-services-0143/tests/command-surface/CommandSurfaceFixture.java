package me.copimine.fabric.test;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.permissions.LevelBasedPermissionSet;

public final class CommandSurfaceFixture implements DedicatedServerModInitializer {
    private record Row(String path, boolean player, boolean moderator, boolean admin, boolean console, boolean executable, String redirect) {}
    private static final Set<String> ALIASES = Set.of("login", "register", "authstatus", "sit", "stand", "spawn", "setspawn", "clearlag", "admin", "dun");
    private static final int ALL = 15;
    private CommandDispatcher<CommandSourceStack> dispatcher;
    private boolean ran;

    @Override public void onInitializeServer() {
        if (!Boolean.getBoolean("copimine.command.surface.fixture")) throw new IllegalStateException("Fixture only");
        CommandRegistrationCallback.EVENT.register((d, r, e) -> dispatcher = d);
        ServerTickEvents.END_SERVER_TICK.register(this::run);
    }

    private void run(MinecraftServer server) {
        if (ran) return;
        ran = true;
        EmbeddedChannel channel = null;
        try {
            if (dispatcher == null) throw new AssertionError("Brigadier callback not registered");
            var profile = new GameProfile(UUID.fromString("fbd354b4-9f31-46ad-98b2-0fc267bb1791"), "MenuWitness");
            var cookie = CommonListenerCookie.createInitial(profile, false);
            var p = new ServerPlayer(server, server.overworld(), profile, cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            server.getPlayerList().placeNewPlayer(connection, p, cookie);
            var player = p.createCommandSourceStack();
            var moderator = player.withPermission(LevelBasedPermissionSet.MODERATOR);
            var admin = player.withPermission(LevelBasedPermissionSet.ADMIN);
            var sources = List.of(player, moderator, admin, server.createCommandSourceStack());
            Map<String,Row> rows = new TreeMap<>();
            for (var n : dispatcher.getRoot().getChildren().stream().sorted(Comparator.comparing(CommandNode::getName)).toList()) {
                String root = n.getName();
                if (root.startsWith("cm") || ALIASES.contains(root)) walk(n, "/" + root, ALL, sources, rows);
            }
            rows.values().stream().filter(r -> r.executable || !r.redirect.isEmpty()).forEach(r ->
                System.out.printf("CM_SURFACE|%s|%s|%s|%s|%s|%s%n", r.path, r.player?"Y":"N", r.moderator?"Y":"N",
                    r.admin?"Y":"N", r.console?"Y":"N", r.redirect));
            for (String required : List.of("/cmadmin gui", "/cmrift", "/cmshop", "/cmeco", "/cmelection", "/cmlab", "/spawn", "/sit", "/cmmap", "/cmartifacts claim")) {
                var row = rows.get(required);
                if (row == null || !row.admin || !row.executable) throw new AssertionError("Expected admin path missing: " + required);
            }
            if (rows.get("/cmadmin gui").player || rows.get("/cmadmin gui").moderator) throw new AssertionError("Admin entry incorrectly callable by regular users");
            String expectation=System.getProperty("copimine.command.surface.expectClosed", "false");
            if (expectation.equals("true") || expectation.equals("gameplay")) {
                var publicPaths = rows.values().stream().filter(r -> r.player && (r.executable || !r.redirect.isEmpty())).map(Row::path).toList();
                // No legacy custom gameplay or password commands can be reachable for ordinary players.
                var expected = expectation.equals("gameplay") ? List.of("/authstatus","/login <password>","/register <password> <confirm>") : List.of();
                if (!publicPaths.equals(expected)) throw new AssertionError("Still-public CopiMine routes: " + publicPaths + "; expected only: " + expected);
                for (String root : List.of("cmeco","cmshop","cmlab","cmelection","cmriftreturn","cmartifacts","cmmap","spawn","sit","stand")) {
                    var n=dispatcher.getRoot().getChild(root);
                    if (n==null || n.canUse(player) || !n.canUse(admin)) throw new AssertionError("Missing staff fallback or public root: "+root);
                }
                if (!dispatcher.getRoot().getChild("help").canUse(player) || !dispatcher.getRoot().getChild("msg").canUse(player))
                    throw new AssertionError("Vanilla chat commands changed");
            }
            long executable = rows.values().stream().filter(r -> r.executable || !r.redirect.isEmpty()).count();
            long playerCount = rows.values().stream().filter(r -> r.player && (r.executable || !r.redirect.isEmpty())).count();
            System.out.printf("COMMAND_SURFACE_PASS branches=%d runnable=%d public=%d authRequired=%s%n", rows.size(), executable,
                playerCount, me.copimine.fabric.auth.AuthModule.required());
        } catch (Throwable t) {
            t.printStackTrace(); System.err.println("COMMAND_SURFACE_FAIL");
        } finally {
            if (channel != null) channel.finishAndReleaseAll();
            server.halt(false);
        }
    }

    private void walk(CommandNode<CommandSourceStack> node, String path, int parentMask, List<CommandSourceStack> sources, Map<String,Row> rows) {
        int mask = 0;
        for (int i = 0; i < sources.size(); i++) if ((parentMask & (1 << i)) != 0 && node.canUse(sources.get(i))) mask |= 1 << i;
        rows.put(path, new Row(path, (mask & 1)!=0, (mask & 2)!=0, (mask & 4)!=0, (mask & 8)!=0, node.getCommand()!=null,
                node.getRedirect() == null ? "" : node.getRedirect().getName()));
        for (var child : node.getChildren()) {
            String suffix = child instanceof ArgumentCommandNode<?,?> ? "<" + child.getName() + ">" : child.getName();
            walk(child, path + " " + suffix, mask, sources, rows);
        }
    }
}
