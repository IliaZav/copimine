package me.copimine.fabric.anticheat;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Headless dedicated-server integration trial for ServerAntiCheat + AntiCheatWire + ServerCheatGuard.
 * Run with -Dcopimine.ac.testMode=true -Dcopimine.ac.attestTimeoutTicks=40.
 */
public final class AntiCheatTrial implements DedicatedServerModInitializer {
    private static void ok(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static final class Peer {
        final ServerPlayer p;
        final EmbeddedChannel ch;
        AntiCheatWire.Challenge challenge;
        String disconnectReason;

        Peer(ServerPlayer p, EmbeddedChannel ch) {
            this.p = p;
            this.ch = ch;
        }
    }

    private boolean started;
    private boolean finished;
    private int startTick;
    private int step;
    private ServerLevel world;
    private Peer clean, timeoutPeer, utilPeer, severePeer, forgePeer, reachPeer, legitPeer;
    private Zombie reachTarget, legitTarget;
    private float legitInitialHp;
    private int reachAttempts;

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private Peer connect(MinecraftServer s, String name, double x, double y, double z) {
        var profile = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var p = new ServerPlayer(s, world, profile, cookie.clientInformation());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        var ch = new EmbeddedChannel(conn);
        s.getPlayerList().placeNewPlayer(conn, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        p.connection.teleport(x, y, z, 0, 0);
        // Register client's ability to receive Challenge, then trigger join challenge.
        p.connection.handleCustomPayload(new ServerboundCustomPayloadPacket(
            new RegistrationPayload(RegistrationPayload.REGISTER, List.of(AntiCheatWire.Challenge.ID.id()))));
        Peer peer = new Peer(p, ch);
        drain(peer);
        ServerAntiCheat.onJoin(s, p);
        drain(peer);
        return peer;
    }

    private void drain(Peer q) {
        if (q == null) return;
        Object pkt;
        while ((pkt = q.ch.readOutbound()) != null) {
            try {
                if (pkt instanceof ClientboundCustomPayloadPacket cp && cp.payload() instanceof AntiCheatWire.Challenge c) {
                    q.challenge = c;
                } else if (pkt instanceof ClientboundDisconnectPacket dc) {
                    q.disconnectReason = dc.reason().getString();
                }
            } finally {
                ReferenceCountUtil.release(pkt);
            }
        }
    }

    private void sendAttest(MinecraftServer s, Peer q, int flags, String lv, String sha, List<String> findings, List<String> mods, boolean forge) {
        ok(q.challenge != null, "missing challenge for " + q.p.getGameProfile().name());
        String part = java.time.Instant.now().getEpochSecond() + "." + "a".repeat(32);
        sha = LaunchAccess.core.substring(0,16);
        byte[] key = java.util.HexFormat.of().parseHex(LaunchAccess.derive(new byte[32], q.p.getGameProfile().name(), LaunchAccess.core, part));
        String hmac = part + "." + AntiCheatWire.sign(key, q.challenge.nonce(), q.p.getUUID(), flags, lv, sha, findings, mods);
        if (forge) hmac = "0".repeat(64);
        var payload = new AntiCheatWire.Attest(q.challenge.nonce(), flags, lv, sha, hmac, findings, mods);
        ServerAntiCheat.handleAttest(s, q.p, payload);
        drain(q);
    }

    private void tick(MinecraftServer s) {
        if (finished || s.getTickCount() < 10) return;
        try {
            if (!started) {
                started = true;
                startTick = s.getTickCount();
                world = s.overworld();
                for (int x = -12; x <= 20; x++) {
                    for (int z = -12; z <= 12; z++) {
                        world.setBlock(new BlockPos(x, 69, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        for (int y = 70; y <= 73; y++) {
                            world.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                        world.setBlock(new BlockPos(x, 74, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
                clean = connect(s, "AcClean", 0.5, 70, 0.5);
                timeoutPeer = connect(s, "AcTimeout", 2.5, 70, 0.5);
                utilPeer = connect(s, "AcUtility", 4.5, 70, 0.5);
                severePeer = connect(s, "AcSevere", 6.5, 70, 0.5);
                forgePeer = connect(s, "AcForge", 8.5, 70, 0.5);
                reachPeer = connect(s, "AcReach", 0.5, 70, 5.5);
                legitPeer = connect(s, "AcLegit", 0.5, 70, -5.5);

                // 1. Clean signed attestation
                sendAttest(s, clean, AntiCheatWire.FLAG_FROM_LAUNCHER, "2.0.14", "0123456789abcdef",
                    List.of(), List.of("copimine_rift@0.15.2", "sodium@0.6.0"), false);
                ok(clean.disconnectReason == null && !s.getPlayerList().getBans().isBanned(clean.p.nameAndId()),
                    "clean peer was kicked/banned: " + clean.disconnectReason);

                // 2. Utility X-Ray mod -> kick with Russian message, NOT banned
                sendAttest(s, utilPeer, AntiCheatWire.FLAG_HAS_BLOCKED | AntiCheatWire.FLAG_FROM_LAUNCHER,
                    "2.0.14", "0123456789abcdef",
                    List.of("BLOCKED|RP_XRAY_MODEL|cute.zip|assets/minecraft/models/block/stone.json"),
                    List.of("copimine_rift@0.15.2"), false);
                ok(utilPeer.disconnectReason != null && utilPeer.disconnectReason.contains("Вход запрещён"),
                    "utility peer not kicked properly: " + utilPeer.disconnectReason);
                ok(!s.getPlayerList().getBans().isBanned(utilPeer.p.nameAndId()),
                    "utility peer must NOT be banned");

                // 3. Severe cheat mod -> auto-ban + Russian message
                sendAttest(s, severePeer, AntiCheatWire.FLAG_HAS_SEVERE | AntiCheatWire.FLAG_FROM_LAUNCHER,
                    "2.0.14", "0123456789abcdef",
                    List.of("SEVERE|CLASS_PKG|fps-boost.jar|ru/nursultan"),
                    List.of("copimine_rift@0.15.2"), false);
                ok(severePeer.disconnectReason != null && severePeer.disconnectReason.contains("автоматически заблокированы"),
                    "severe peer missing Russian ban message: " + severePeer.disconnectReason);
                ok(s.getPlayerList().getBans().isBanned(severePeer.p.nameAndId()),
                    "severe peer must be auto-banned in UserBanList");

                // 4. Unauthenticated name cannot incur a ban
                sendAttest(s, forgePeer, AntiCheatWire.FLAG_FROM_LAUNCHER,
                    "2.0.14", "0123456789abcdef", List.of(), List.of("copimine_rift@0.15.2"), true);
                ok(forgePeer.disconnectReason != null && !s.getPlayerList().getBans().isBanned(forgePeer.p.nameAndId()),
                    "invalid proof must kick without a ban");

                // 5. Reach & Legit attest clean first
                sendAttest(s, reachPeer, AntiCheatWire.FLAG_FROM_LAUNCHER, "2.0.14", "0123456789abcdef",
                    List.of(), List.of("copimine_rift@0.15.2"), false);
                sendAttest(s, legitPeer, AntiCheatWire.FLAG_FROM_LAUNCHER, "2.0.14", "0123456789abcdef",
                    List.of(), List.of("copimine_rift@0.15.2"), false);

                reachTarget = EntityTypes.ZOMBIE.create(world, EntitySpawnReason.EVENT);
                ok(reachTarget != null, "zombie create failed");
                reachTarget.setNoAi(true);
                reachTarget.snapTo(9.5, 70, 5.5, 0, 0);
                world.addFreshEntity(reachTarget);

                legitTarget = EntityTypes.ZOMBIE.create(world, EntitySpawnReason.EVENT);
                ok(legitTarget != null, "legit zombie create failed");
                legitTarget.setNoAi(true);
                legitTarget.snapTo(0.5, 70, -3.2, 0, 0);
                world.addFreshEntity(legitTarget);
                legitInitialHp = legitTarget.getHealth();
                // Face legitTarget (+Z, yaw=0)
                legitPeer.p.setYRot(0f);
                legitPeer.p.setXRot(0f);
                // Face reachTarget (+X, yaw=-90)
                reachPeer.p.setYRot(-90f);
                reachPeer.p.setXRot(0f);
                step = 1;
                return;
            }

            int elapsed = s.getTickCount() - startTick;
            drain(clean);
            drain(timeoutPeer);
            drain(reachPeer);
            drain(legitPeer);

            if (step == 1 && elapsed >= 15) {
                // Blatant 9-block Reach attack -> cancelled and accumulates VL -> auto-ban
                if (reachAttempts < 4 && !s.getPlayerList().getBans().isBanned(reachPeer.p.nameAndId())) {
                    reachPeer.p.connection.handleAttack(new ServerboundAttackPacket(reachTarget.getId()));
                    reachAttempts++;
                    drain(reachPeer);
                }
                // Legitimate 2.3-block forward attack
                if (reachAttempts == 1) {
                    legitPeer.p.connection.handleAttack(new ServerboundAttackPacket(legitTarget.getId()));
                    drain(legitPeer);
                }
                if (elapsed >= 50) {
                    ok(timeoutPeer.disconnectReason != null && timeoutPeer.disconnectReason.contains("Вход только через лаунчер CopiMine"),
                        "timeout peer was not kicked: " + timeoutPeer.disconnectReason);
                    ok(!s.getPlayerList().getBans().isBanned(timeoutPeer.p.nameAndId()),
                        "timeout peer must NOT be banned");
                    ok(s.getPlayerList().getBans().isBanned(reachPeer.p.nameAndId()),
                        "reach cheater must be auto-banned after repeated 9-block hits");
                    ok(reachTarget.getHealth() == reachTarget.getMaxHealth(),
                        "impossible reach attack was not cancelled");
                    ok(legitTarget.getHealth() < legitInitialHp,
                        "legitimate 2.3-block forward hit was falsely cancelled");
                    ok(!s.getPlayerList().getBans().isBanned(legitPeer.p.nameAndId()) && legitPeer.disconnectReason == null,
                        "legitimate peer was falsely punished");
                    ok(clean.disconnectReason == null && !s.getPlayerList().getBans().isBanned(clean.p.nameAndId()),
                        "clean peer was disconnected");

                    Path log = s.getWorldPath(LevelResource.ROOT).resolve("copimine-anticheat").resolve("incidents.jsonl");
                    ok(Files.isRegularFile(log) && Files.size(log) > 0, "missing incidents.jsonl audit log");

                    System.out.println("ANTICHEAT_TRIAL PASS clean=OK timeoutKick=OK utilKick=OK severeBan=OK forgeKick=OK reachBan=OK legitHit=OK auditLog=OK");
                    finished = true;
                    s.halt(false);
                }
            }
        } catch (Throwable ex) {
            ex.printStackTrace();
            System.err.println("ANTICHEAT_TRIAL FAIL");
            finished = true;
            s.halt(false);
        }
    }
}
