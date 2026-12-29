package me.copimine.fabric.anticheat;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import net.minecraft.server.players.IpBanListEntry;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;

/**
 * R106 Dedicated-server integration trial:
 *  - Verifies clean/timeout/utility/severe/forge/reach/legit rules for Launcher 2.0.15
 *  - Verifies Supreme Admins (SudoKillDash9 & Alvarez_227):
 *      * Strictly UNBANNABLE (UserBanList & IpBanList mixins + ServerAntiCheat)
 *      * Allowed utility mods (Freecam)
 *      * KICKED (never banned!) on SEVERE_CHEAT and behavioral Reach/BadPackets
 *  - Verifies Opt-In Appeal Dossier JSON generation with appeal code CM-AC-XXXXXX
 */
public final class AntiCheatTrial106 implements DedicatedServerModInitializer {
    private static final Pattern APPEAL_RE = Pattern.compile("CM-AC-[A-Z0-9]{6}");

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
    private Peer supremeFreecam, supremeSevere, supremeReach;
    private Zombie reachTarget, legitTarget, supremeReachTarget;
    private float legitInitialHp;
    private int reachAttempts;
    private java.util.concurrent.CompletableFuture<Integer> pardonFuture;

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private Peer connect(MinecraftServer s, String name, UUID forcedUuid, double x, double y, double z) {
        UUID uid = forcedUuid != null ? forcedUuid : UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        var profile = new GameProfile(uid, name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var p = new ServerPlayer(s, world, profile, cookie.clientInformation());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        var ch = new EmbeddedChannel(conn);
        s.getPlayerList().placeNewPlayer(conn, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        p.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        p.connection.teleport(x, y, z, 0, 0);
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

    private void sendAttest(MinecraftServer s, Peer q, int flags, String lv, List<String> findings, List<String> mods, boolean forge) {
        ok(q.challenge != null, "missing challenge for " + q.p.getGameProfile().name());
        String part = java.time.Instant.now().getEpochSecond() + "." + "a".repeat(32);
        String sha = LaunchAccess.core.substring(0, 16);
        byte[] key = java.util.HexFormat.of().parseHex(LaunchAccess.derive(new byte[32], q.p.getGameProfile().name(), LaunchAccess.core, part));
        String hmac = part + "." + AntiCheatWire.sign(key, q.challenge.nonce(), q.p.getUUID(), flags, lv, sha, findings, mods);
        if (forge) hmac = "0".repeat(64);
        var payload = new AntiCheatWire.Attest(q.challenge.nonce(), flags, lv, sha, hmac, findings, mods);
        ServerAntiCheat.handleAttest(s, q.p, payload);
        drain(q);
    }

    private static String verifyAppealFile(MinecraftServer s, String disconnectReason, String expectedPlayer) throws Exception {
        ok(disconnectReason != null, "null disconnect reason for " + expectedPlayer);
        Matcher m = APPEAL_RE.matcher(disconnectReason);
        ok(m.find(), "missing CM-AC-XXXXXX appeal code in ban reason: " + disconnectReason);
        String code = m.group();
        Path file = AppealDossier.appealsDir(s).resolve(code + ".json");
        ok(Files.isRegularFile(file), "missing appeal dossier file: " + file);
        String json = Files.readString(file, StandardCharsets.UTF_8);
        ok(json.contains(code) && json.contains(expectedPlayer) && json.contains("behaviorTimeline60s"),
            "incomplete appeal dossier JSON: " + json);
        return code;
    }

    private String severeAppealCode;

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
                clean = connect(s, "AcClean", null, 0.5, 70, 0.5);
                timeoutPeer = connect(s, "AcTimeout", null, 2.5, 70, 0.5);
                utilPeer = connect(s, "AcUtility", null, 4.5, 70, 0.5);
                severePeer = connect(s, "AcSevere", null, 6.5, 70, 0.5);
                forgePeer = connect(s, "AcForge", null, 8.5, 70, 0.5);
                reachPeer = connect(s, "AcReach", null, 0.5, 70, 5.5);
                legitPeer = connect(s, "AcLegit", null, 0.5, 70, -5.5);

                // Supreme Admins (SudoKillDash9 & Alvarez_227)
                UUID sudoUuid = UUID.fromString("c88df564-4edb-3c73-89cc-842f480e454d");
                UUID alvUuid = UUID.fromString("39b7b919-c93e-310f-ae41-177d9536d862");
                supremeFreecam = connect(s, "SudoKillDash9", sudoUuid, 10.5, 70, 0.5);
                supremeSevere = connect(s, "Alvarez_227", alvUuid, 12.5, 70, 0.5);

                // 0. Direct UserBanList & IpBanList unbannability checks
                SupremeAdmins.recordIp("203.0.113.77");
                s.getPlayerList().getBans().add(new UserBanListEntry(supremeFreecam.p.nameAndId(), null, "test", null, "attempt"));
                s.getPlayerList().getBans().add(new UserBanListEntry(supremeSevere.p.nameAndId(), null, "test", null, "attempt"));
                s.getPlayerList().getIpBans().add(new IpBanListEntry("203.0.113.77", null, "test", null, "attempt"));
                ok(!s.getPlayerList().getBans().isBanned(supremeFreecam.p.nameAndId()), "SudoKillDash9 MUST be unbannable");
                ok(!s.getPlayerList().getBans().isBanned(supremeSevere.p.nameAndId()), "Alvarez_227 MUST be unbannable");
                ok(!s.getPlayerList().getIpBans().isBanned(new InetSocketAddress("203.0.113.77", 25565)), "Supreme IP MUST be unbannable");

                // 1. Clean signed attestation (2.0.15)
                sendAttest(s, clean, AntiCheatWire.FLAG_FROM_LAUNCHER, "2.0.15",
                    List.of(), List.of("copimine_rift@0.15.2", "sodium@0.6.0"), false);
                ok(clean.disconnectReason == null && !s.getPlayerList().getBans().isBanned(clean.p.nameAndId()),
                    "clean peer was kicked/banned: " + clean.disconnectReason);

                // 2. Utility X-Ray mod for normal player -> kick, NOT banned
                sendAttest(s, utilPeer, AntiCheatWire.FLAG_HAS_BLOCKED | AntiCheatWire.FLAG_FROM_LAUNCHER,
                    "2.0.15", List.of("BLOCKED|RP_XRAY_MODEL|cute.zip|assets/minecraft/models/block/stone.json"),
                    List.of("copimine_rift@0.15.2"), false);
                ok(utilPeer.disconnectReason != null && utilPeer.disconnectReason.contains("Вход запрещён"),
                    "utility peer not kicked properly: " + utilPeer.disconnectReason);
                ok(!s.getPlayerList().getBans().isBanned(utilPeer.p.nameAndId()), "utility peer must NOT be banned");

                // 3. Supreme Admin with Freecam (BLOCKED_MOD) -> ALLOWED!
                sendAttest(s, supremeFreecam, AntiCheatWire.FLAG_HAS_BLOCKED | AntiCheatWire.FLAG_FROM_LAUNCHER,
                    "2.0.15", List.of("BLOCKED|CLASS_PKG|freecam.jar|net/xolt/freecam"),
                    List.of("copimine_rift@0.15.2", "freecam@1.3.0"), false);
                ok(supremeFreecam.disconnectReason == null && !s.getPlayerList().getBans().isBanned(supremeFreecam.p.nameAndId()),
                    "Supreme Admin with Freecam must be allowed: " + supremeFreecam.disconnectReason);

                // 4. Supreme Admin with SEVERE_CHEAT -> KICKED with anticheat message, NEVER BANNED!
                sendAttest(s, supremeSevere, AntiCheatWire.FLAG_HAS_SEVERE | AntiCheatWire.FLAG_FROM_LAUNCHER,
                    "2.0.15", List.of("SEVERE|CLASS_PKG|fps.jar|ru/nursultan"),
                    List.of("copimine_rift@0.15.2"), false);
                ok(supremeSevere.disconnectReason != null && supremeSevere.disconnectReason.contains("Сработал античит"),
                    "Supreme Admin with severe cheat must be kicked with anticheat alert: " + supremeSevere.disconnectReason);
                ok(!s.getPlayerList().getBans().isBanned(supremeSevere.p.nameAndId()),
                    "Supreme Admin must NEVER be banned on severe cheat");

                // 5. Normal player with SEVERE_CHEAT -> auto-ban + AppealDossier JSON
                sendAttest(s, severePeer, AntiCheatWire.FLAG_HAS_SEVERE | AntiCheatWire.FLAG_FROM_LAUNCHER,
                    "2.0.15", List.of("SEVERE|CLASS_PKG|fps-boost.jar|ru/nursultan"),
                    List.of("copimine_rift@0.15.2"), false);
                ok(severePeer.disconnectReason != null && severePeer.disconnectReason.contains("автоматически заблокированы"),
                    "severe peer missing Russian ban message: " + severePeer.disconnectReason);
                ok(s.getPlayerList().getBans().isBanned(severePeer.p.nameAndId()), "severe peer must be auto-banned");
                severeAppealCode = verifyAppealFile(s, severePeer.disconnectReason, "AcSevere");

                // 6. Invalid proof -> kick without ban
                sendAttest(s, forgePeer, AntiCheatWire.FLAG_FROM_LAUNCHER,
                    "2.0.15", List.of(), List.of("copimine_rift@0.15.2"), true);
                ok(forgePeer.disconnectReason != null && !s.getPlayerList().getBans().isBanned(forgePeer.p.nameAndId()),
                    "invalid proof must kick without a ban");

                // 7. Reach & Legit attest clean first
                sendAttest(s, reachPeer, AntiCheatWire.FLAG_FROM_LAUNCHER, "2.0.15", List.of(), List.of("copimine_rift@0.15.2"), false);
                sendAttest(s, legitPeer, AntiCheatWire.FLAG_FROM_LAUNCHER, "2.0.15", List.of(), List.of("copimine_rift@0.15.2"), false);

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
                legitPeer.p.setYRot(0f); legitPeer.p.setXRot(0f);
                reachPeer.p.setYRot(-90f); reachPeer.p.setXRot(0f);

                // Also test behavioral Reach on Supreme Admin (SudoKillDash9) -> MUST KICK, NEVER BAN!
                supremeReach = supremeFreecam;
                supremeReachTarget = EntityTypes.ZOMBIE.create(world, EntitySpawnReason.EVENT);
                ok(supremeReachTarget != null, "supreme target zombie failed");
                supremeReachTarget.setNoAi(true);
                supremeReachTarget.snapTo(19.5, 70, 0.5, 0, 0);
                world.addFreshEntity(supremeReachTarget);
                supremeReach.p.setYRot(-90f); supremeReach.p.setXRot(0f);

                step = 1;
                return;
            }

            int elapsed = s.getTickCount() - startTick;
            drain(clean); drain(timeoutPeer); drain(reachPeer); drain(legitPeer); drain(supremeReach);

            if (step == 1 && elapsed >= 15) {
                if (reachAttempts < 4) {
                    if (!s.getPlayerList().getBans().isBanned(reachPeer.p.nameAndId())) {
                        reachPeer.p.connection.handleAttack(new ServerboundAttackPacket(reachTarget.getId()));
                        drain(reachPeer);
                    }
                    if (supremeReach.disconnectReason == null) {
                        supremeReach.p.connection.handleAttack(new ServerboundAttackPacket(supremeReachTarget.getId()));
                        drain(supremeReach);
                    }
                    reachAttempts++;
                }
                if (reachAttempts == 1) {
                    legitPeer.p.connection.handleAttack(new ServerboundAttackPacket(legitTarget.getId()));
                    drain(legitPeer);
                }
                if (elapsed >= 50) {
                    ok(timeoutPeer.disconnectReason != null && timeoutPeer.disconnectReason.contains("Вход только через лаунчер CopiMine"),
                        "timeout peer was not kicked: " + timeoutPeer.disconnectReason);
                    ok(!s.getPlayerList().getBans().isBanned(timeoutPeer.p.nameAndId()), "timeout peer must NOT be banned");
                    ok(s.getPlayerList().getBans().isBanned(reachPeer.p.nameAndId()), "reach cheater must be auto-banned");
                    verifyAppealFile(s, reachPeer.disconnectReason, "AcReach");
                    ok(reachTarget.getHealth() == reachTarget.getMaxHealth(), "impossible reach attack was not cancelled");
                    ok(supremeReach.disconnectReason != null && supremeReach.disconnectReason.contains("Сработал античит"),
                        "Supreme Admin behavioral Reach must KICK with anticheat alert: " + supremeReach.disconnectReason);
                    ok(!s.getPlayerList().getBans().isBanned(supremeReach.p.nameAndId()),
                        "Supreme Admin behavioral Reach must NEVER BAN");
                    ok(supremeReachTarget.getHealth() == supremeReachTarget.getMaxHealth(),
                        "Supreme Admin impossible reach hit must still be cancelled");
                    ok(legitTarget.getHealth() < legitInitialHp, "legitimate 2.3-block forward hit was falsely cancelled");
                    ok(!s.getPlayerList().getBans().isBanned(legitPeer.p.nameAndId()) && legitPeer.disconnectReason == null,
                        "legitimate peer was falsely punished");
                    ok(clean.disconnectReason == null && !s.getPlayerList().getBans().isBanned(clean.p.nameAndId()),
                        "clean peer was disconnected");

                    Path log = s.getWorldPath(LevelResource.ROOT).resolve("copimine-anticheat").resolve("incidents.jsonl");
                    ok(Files.isRegularFile(log) && Files.size(log) > 0, "missing incidents.jsonl audit log");

                    // 8. Verify live loopback AppealBridgeServer fetch (401 unauth + 200 auth) and live pardon!
                    String bridgePort = System.getenv("COPIMINE_AC_APPEAL_PORT");
                    String bridgeTok = System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
                    if (bridgePort != null && bridgeTok != null && !bridgeTok.isBlank()) {
                        var http = java.net.http.HttpClient.newHttpClient();
                        String base = "http://127.0.0.1:" + bridgePort;
                        String fetchBody = "{\"appealCode\":\"" + severeAppealCode + "\",\"playerName\":\"AcSevere\"}";
                        var unauth = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/v1/ac/appeal/fetch"))
                            .header("Content-Type", "application/json")
                            .POST(java.net.http.HttpRequest.BodyPublishers.ofString(fetchBody)).build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
                        ok(unauth.statusCode() == 401, "bridge unauth expected 401 got " + unauth.statusCode());

                        var authFetch = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/v1/ac/appeal/fetch"))
                            .header("Authorization", "Bearer " + bridgeTok)
                            .header("Content-Type", "application/json")
                            .POST(java.net.http.HttpRequest.BodyPublishers.ofString(fetchBody)).build(),
                            java.net.http.HttpResponse.BodyHandlers.ofString());
                        ok(authFetch.statusCode() == 200 && authFetch.body().contains(severeAppealCode) && authFetch.body().contains("behaviorTimeline60s"),
                            "bridge fetch failed: " + authFetch.statusCode() + " " + authFetch.body());

                        // Schedule pardon from a helper thread because handlePardon calls server.execute() and waits on server thread!
                        java.util.concurrent.CompletableFuture<Integer> pardonStatus = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                            try {
                                String pardonBody = "{\"playerName\":\"AcSevere\",\"playerUuid\":\"" + severePeer.p.getUUID() + "\",\"actor\":\"SudoKillDash9\"}";
                                var r = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/api/v1/ac/appeal/pardon"))
                                    .header("Authorization", "Bearer " + bridgeTok)
                                    .header("Content-Type", "application/json")
                                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(pardonBody)).build(),
                                    java.net.http.HttpResponse.BodyHandlers.ofString());
                                return r.statusCode();
                            } catch (Exception e) {
                                return -1;
                            }
                        });
                        // Give server one tick to run mc.execute(...) in step 2
                        this.pardonFuture = pardonStatus;
                        step = 2;
                        return;
                    }

                    System.out.println("ANTICHEAT_TRIAL_106 PASS clean=OK timeoutKick=OK utilKick=OK severeBan=OK appealDossier=OK supremeUnbannable=OK supremeFreecamAllow=OK supremeCheatKick=OK reachBan=OK legitHit=OK auditLog=OK");
                    finished = true;
                    s.halt(false);
                }
            } else if (step == 2 && pardonFuture != null && pardonFuture.isDone()) {
                int st = pardonFuture.get();
                ok(st == 200, "bridge pardon failed status=" + st);
                ok(!s.getPlayerList().getBans().isBanned(severePeer.p.nameAndId()), "AcSevere must be unbanned live after bridge pardon");
                System.out.println("ANTICHEAT_TRIAL_106 PASS clean=OK timeoutKick=OK utilKick=OK severeBan=OK appealDossier=OK appealBridgeFetch=OK appealBridgePardon=OK supremeUnbannable=OK supremeFreecamAllow=OK supremeCheatKick=OK reachBan=OK legitHit=OK auditLog=OK");
                finished = true;
                s.halt(false);
            }
        } catch (Throwable ex) {
            ex.printStackTrace();
            System.err.println("ANTICHEAT_TRIAL_106 FAIL");
            finished = true;
            s.halt(false);
        }
    }
}
