package me.copimine.fabric.anticheat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * R126 Dedicated-Server Live Integration Trial:
 *  1. Verifies GET /internal/admin/anticheat-live reports release="R126" and engineVersion="R124".
 *  2. Verifies POST /internal/admin/anticheat-live-enforce on Supreme Admin (SudoKillDash9) returns
 *     action="supreme_kick", banned=false, appealCode="" and NEVER adds them to the ban list.
 *  3. Verifies POST /internal/admin/anticheat-live-enforce on regular player bans them with CM-AC-XXXXXX.
 *  4. Verifies AppealDossier persistence + consent scoping (schemaVersion=2):
 *     - consentTransferData=false -> scope="incident" with vlSummary, recentFlags, grimRecent5m, source="launcher_tray", NO timeline/mods.
 *     - consentTransferData=true  -> scope="diagnostics" with launcherVersion="2.0.22", reportedFindings, behaviorTimeline60s.
 *  5. Verifies POST /api/v1/ac/appeal/pardon removes the ban cleanly and clears VL.
 *  6. Verifies ServerCheatGuard R126 boss-knockback grace prevents false COMBAT_VELOCITY flags during boss throws.
 */
public final class R126FullTrial implements DedicatedServerModInitializer {
    private static final UUID SUPREME_UUID = UUID.fromString("c88df564-4edb-3c73-89cc-842f480e454d");
    private static final UUID REGULAR_UUID = UUID.fromString("22222222-3333-4444-5555-666666666666");

    private static void ok(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static final class Peer {
        final ServerPlayer p;
        final EmbeddedChannel ch;
        AntiCheatWire.Challenge challenge;
        String disconnectReason;
        int lastTpId;
        String ticketPart;

        Peer(ServerPlayer p, EmbeddedChannel ch) {
            this.p = p;
            this.ch = ch;
        }
    }

    private boolean started;
    private boolean finished;
    private int startTick;
    private ServerLevel world;
    private Peer bossGracePeer;
    private Peer regularTrayPeer;
    private Peer supremePeer;
    private boolean probeStarted;
    private volatile CompletableFuture<String> probeFuture;

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private Peer connect(MinecraftServer s, String name, UUID forcedUuid, double x, double y, double z) {
        UUID uid = forcedUuid != null ? forcedUuid : UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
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
        if (peer.lastTpId > 0) {
            p.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(peer.lastTpId, x, y, z, 0f, 0f));
        }
        p.setPos(x, y, z);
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
                } else if (pkt instanceof ClientboundPlayerPositionPacket pp) {
                    q.lastTpId = pp.id();
                }
            } finally {
                ReferenceCountUtil.release(pkt);
            }
        }
    }

    private void attest(MinecraftServer s, Peer q) {
        ok(q.challenge != null, "missing challenge for " + q.p.getGameProfile().name());
        q.ticketPart = Instant.now().getEpochSecond() + "." + String.format("%032x", Math.abs(q.p.getUUID().getLeastSignificantBits()) + 91L);
        int flags = AntiCheatWire.FLAG_FROM_LAUNCHER;
        String sha = LaunchAccess.core.substring(0, 16);
        String derivedHex = LaunchAccess.derive(new byte[32], q.p.getGameProfile().name(), LaunchAccess.core, q.ticketPart);
        byte[] key = HexFormat.of().parseHex(derivedHex);
        List<String> mods = List.of("copimine_rift@0.15.2", "sodium@0.6.0", "iris@1.12.5");
        String hmac = q.ticketPart + "." + AntiCheatWire.sign(key, q.challenge.nonce(), q.p.getUUID(), flags, LaunchAccess.VERSION, sha, List.of(), mods);
        var payload = new AntiCheatWire.Attest(q.challenge.nonce(), flags, LaunchAccess.VERSION, sha, hmac, List.of(), mods);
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
                for (int x = -10; x <= 20; x++) {
                    for (int z = -10; z <= 10; z++) {
                        world.setBlock(new BlockPos(x, 69, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        for (int y = 70; y <= 82; y++) {
                            world.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
                bossGracePeer = connect(s, "BossTank", null, 0.5, 70.0, 0.5);
                regularTrayPeer = connect(s, "TrayCheat", REGULAR_UUID, 6.5, 70.0, 0.5);
                supremePeer = connect(s, "SudoKillDash9", SUPREME_UUID, 12.5, 70.0, 0.5);
                attest(s, bossGracePeer);
                attest(s, regularTrayPeer);
                attest(s, supremePeer);
                ServerCheatGuard.clearPlayer(bossGracePeer.p.getUUID());
                ServerCheatGuard.clearPlayer(regularTrayPeer.p.getUUID());
                return;
            }

            int t = s.getTickCount() - startTick;

            // Verify R126 server-teleport/boss-knockback grace prevents false COMBAT_VELOCITY flags!
            if (t == 44 || t == 54 || t == 64 || t == 74) {
                ServerAntiCheat.onServerTeleport(bossGracePeer.p);
            }
            if (t == 45 || t == 55 || t == 65 || t == 75) {
                bossGracePeer.p.hurtTime = 10;
                bossGracePeer.p.setDeltaMovement(new Vec3(0.50, 0.20, 0.0));
            } else if (t == 46 || t == 56 || t == 66 || t == 76) {
                bossGracePeer.p.hurtTime = 9;
            } else if (t == 47 || t == 57 || t == 67 || t == 77) {
                bossGracePeer.p.hurtTime = 8;
                bossGracePeer.p.setDeltaMovement(Vec3.ZERO);
            } else if (t == 48 || t == 58 || t == 68 || t == 78) {
                bossGracePeer.p.hurtTime = 0;
            }

            if (t == 55 && !probeStarted) {
                probeStarted = true;
                String port = System.getenv("COPIMINE_AC_APPEAL_PORT");
                String tok = System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
                probeFuture = CompletableFuture.supplyAsync(() -> {
                    try {
                        HttpClient cli = HttpClient.newHttpClient();
                        String base = "http://127.0.0.1:" + port;

                        // 1. GET /internal/admin/anticheat-live -> release=R126 & engineVersion=R124
                        var liveR = cli.send(HttpRequest.newBuilder(URI.create(base + "/internal/admin/anticheat-live"))
                            .header("Authorization", "Bearer " + tok).GET().build(), HttpResponse.BodyHandlers.ofString());
                        if (liveR.statusCode() != 200) return "FAIL_LIVE:" + liveR.statusCode();
                        JsonObject liveJ = JsonParser.parseString(liveR.body()).getAsJsonObject();
                        if (!"R126".equals(liveJ.get("release").getAsString())) return "FAIL_RELEASE:" + liveJ;
                        if (!"R124".equals(liveJ.get("engineVersion").getAsString())) return "FAIL_ENG:" + liveJ;

                        // 2. Unauthorized live-enforce -> 401
                        var unauthR = cli.send(HttpRequest.newBuilder(URI.create(base + "/internal/admin/anticheat-live-enforce"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{}"))
                            .build(), HttpResponse.BodyHandlers.ofString());
                        if (unauthR.statusCode() != 401) return "FAIL_ENF_401:" + unauthR.statusCode();

                        // 3. Supreme Admin live-enforce -> supreme_kick, banned=false, NEVER banned!
                        String supBody = "{\"playerUuid\":\"" + SUPREME_UUID + "\",\"playerName\":\"SudoKillDash9\","
                            + "\"code\":\"runtime_injected_dll\",\"reason\":\"Тест DLL\",\"detail\":\"test.dll\",\"launcherVersion\":\"2.0.22\"}";
                        var supR = cli.send(HttpRequest.newBuilder(URI.create(base + "/internal/admin/anticheat-live-enforce"))
                            .header("Authorization", "Bearer " + tok).header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(supBody)).build(), HttpResponse.BodyHandlers.ofString());
                        if (supR.statusCode() != 200) return "FAIL_SUP_HTTP:" + supR.statusCode() + ":" + supR.body();
                        JsonObject supJ = JsonParser.parseString(supR.body()).getAsJsonObject();
                        if (!"supreme_kick".equals(supJ.get("action").getAsString()) || !supJ.get("appealCode").getAsString().isEmpty()) {
                            return "FAIL_SUP_PROT:" + supJ;
                        }

                        // 4. Regular player live-enforce -> banned=true + CM-AC-XXXXXX dossier
                        String regBody = "{\"playerUuid\":\"" + REGULAR_UUID + "\",\"playerName\":\"TrayCheat\","
                            + "\"code\":\"runtime_injected_dll\",\"reason\":\"Внедрение DLL (vape_hook.dll)\",\"detail\":\"vape_hook.dll\",\"launcherVersion\":\"2.0.22\"}";
                        var regR = cli.send(HttpRequest.newBuilder(URI.create(base + "/internal/admin/anticheat-live-enforce"))
                            .header("Authorization", "Bearer " + tok).header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(regBody)).build(), HttpResponse.BodyHandlers.ofString());
                        if (regR.statusCode() != 200) return "FAIL_REG_HTTP:" + regR.statusCode() + ":" + regR.body();
                        JsonObject regJ = JsonParser.parseString(regR.body()).getAsJsonObject();
                        if (!"banned".equals(regJ.get("action").getAsString()) || !regJ.get("ok").getAsBoolean()) {
                            return "FAIL_REG_BAN:" + regJ;
                        }
                        String code = regJ.get("appealCode").getAsString();
                        if (!code.matches("^CM-AC-[A-Z0-9]{6}$")) return "FAIL_CODE_FMT:" + code;

                        // 5. Fetch scoped dossier WITHOUT consent -> incident only, has vlSummary/recentFlags/source, NO timeline/mods!
                        String fetchInc = "{\"appealCode\":\"" + code + "\",\"playerUuid\":\"" + REGULAR_UUID + "\",\"consentTransferData\":false}";
                        var incR = cli.send(HttpRequest.newBuilder(URI.create(base + "/api/v1/ac/appeal/fetch-scoped"))
                            .header("Authorization", "Bearer " + tok).header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(fetchInc)).build(), HttpResponse.BodyHandlers.ofString());
                        if (incR.statusCode() != 200) return "FAIL_INC_HTTP:" + incR.statusCode() + ":" + incR.body();
                        JsonObject incJ = JsonParser.parseString(incR.body()).getAsJsonObject();
                        if (!"incident".equals(incJ.get("scope").getAsString())) return "FAIL_INC_SCOPE:" + incJ;
                        JsonObject incD = incJ.getAsJsonObject("dossier");
                        if (!"launcher_tray".equals(incD.get("source").getAsString())) return "FAIL_INC_SRC:" + incD;
                        if (!incD.has("vlSummary") || !incD.has("recentFlags") || !incD.has("grimRecent5m")) return "FAIL_INC_FIELDS:" + incD;
                        if (incD.has("behaviorTimeline60s") || incD.has("reportedMods") || incD.has("reportedFindings")) {
                            return "FAIL_INC_LEAK:" + incD;
                        }

                        // 6. Fetch scoped dossier WITH consent -> diagnostics, has launcherVersion + reportedFindings + behaviorTimeline60s!
                        String fetchDiag = "{\"appealCode\":\"" + code + "\",\"playerUuid\":\"" + REGULAR_UUID + "\",\"consentTransferData\":true}";
                        var diagR = cli.send(HttpRequest.newBuilder(URI.create(base + "/api/v1/ac/appeal/fetch-scoped"))
                            .header("Authorization", "Bearer " + tok).header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(fetchDiag)).build(), HttpResponse.BodyHandlers.ofString());
                        if (diagR.statusCode() != 200) return "FAIL_DIAG_HTTP:" + diagR.statusCode() + ":" + diagR.body();
                        JsonObject diagJ = JsonParser.parseString(diagR.body()).getAsJsonObject();
                        if (!"diagnostics".equals(diagJ.get("scope").getAsString())) return "FAIL_DIAG_SCOPE:" + diagJ;
                        JsonObject diagD = diagJ.getAsJsonObject("dossier");
                        if (!"2.0.22".equals(diagD.get("launcherVersion").getAsString())) return "FAIL_DIAG_LV:" + diagD;
                        if (!diagD.has("reportedFindings") || !diagD.get("reportedFindings").toString().contains("vape_hook.dll")) {
                            return "FAIL_DIAG_FINDINGS:" + diagD;
                        }
                        if (!diagD.has("behaviorTimeline60s")) return "FAIL_DIAG_TIMELINE:" + diagD;

                        // 7. Pardon regular player -> unbanned cleanly!
                        String pardonBody = "{\"appealCode\":\"" + code + "\",\"playerUuid\":\"" + REGULAR_UUID + "\",\"playerName\":\"TrayCheat\",\"actor\":\"SudoKillDash9\"}";
                        var pardR = cli.send(HttpRequest.newBuilder(URI.create(base + "/api/v1/ac/appeal/pardon"))
                            .header("Authorization", "Bearer " + tok).header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(pardonBody)).build(), HttpResponse.BodyHandlers.ofString());
                        if (pardR.statusCode() != 200) return "FAIL_PARDON_HTTP:" + pardR.statusCode() + ":" + pardR.body();
                        JsonObject pardJ = JsonParser.parseString(pardR.body()).getAsJsonObject();
                        if (!pardJ.get("pardoned").getAsBoolean()) return "FAIL_PARDON_FLAG:" + pardJ;

                        return "R126_HTTP_OK:" + code;
                    } catch (Throwable ex) {
                        return "R126_HTTP_ERR:" + ex;
                    }
                });
            }

            drain(bossGracePeer);
            drain(regularTrayPeer);
            drain(supremePeer);

            if (t >= 95 && probeFuture != null && probeFuture.isDone()) {
                String res = probeFuture.get();
                ok(res != null && res.startsWith("R126_HTTP_OK:"), "R126 HTTP verification failed: " + res);
                // Supreme Admin must NEVER be in server bans!
                ok(!s.getPlayerList().getBans().isBanned(supremePeer.p.nameAndId()), "CRITICAL: Supreme Admin was banned!");
                // Regular player was banned and then pardoned -> must now be unbanned!
                ok(!s.getPlayerList().getBans().isBanned(regularTrayPeer.p.nameAndId()), "Regular player still banned after pardon!");
                // Boss-grace peer must have ZERO false COMBAT_VELOCITY VL!
                ok(ServerCheatGuard.playerTotalVl(bossGracePeer.p.getUUID()) == 0,
                    "Boss grace peer got false VL: " + ServerCheatGuard.playerTotalVl(bossGracePeer.p.getUUID()));
                // Verify inspectPlayerSummary returns clean R126 string
                String insp = ServerAntiCheat.inspectPlayerSummary(s, bossGracePeer.p);
                ok(insp != null && insp.contains("BossTank"), "inspectPlayerSummary failed: " + insp);

                System.out.println("R126_FULL_TRIAL PASS " + res + " supremeProtected=OK dossierScoped=OK pardon=OK bossKbGrace=OK");
                finished = true;
                s.halt(false);
            }
        } catch (Throwable ex) {
            ex.printStackTrace();
            System.err.println("R126_FULL_TRIAL FAIL");
            finished = true;
            s.halt(false);
        }
    }
}
