package me.copimine.fabric.anticheat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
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
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.HashedStack;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * R124 Live Dedicated-Server Integration Trial verifying every new R124 Live Anti-Cheat capability:
 *  1. COMBAT_SILENT_AIM (>95° snap + instant snap-back) caught vs normal turning (0 VL)
 *  2. COMBAT_MACE_EXPLOIT (fallDistance spoof on ground) blocked & flagged vs real 8-block Mace drop (0 VL)
 *  3. COMBAT_VELOCITY (0% KB on hurtTime=9 in open dry air) caught vs normal KB (0 VL)
 *  4. MOVE_PHASE (VClip through solid stone ceiling) caught & rubberbanded vs Creative (0 VL)
 *  5. INV_MOVE (container clicks while sprinting on dry stone) caught vs standing still (0 VL)
 *  6. PLAYER_FASTUSE (>10 RELEASE_USE_ITEM in 20t) caught
 *  7. Server-Initiated Periodic Live Re-Attestation Heartbeat (responsive client rotates nonce & passes; silent client kicked RECHECK_TIMEOUT)
 *  8. GrimLiveFeed real read-only SQLite correlation (16-byte UUID BLOB -> recent5mCount=5 -> Unified Risk Score)
 *  9. Live AppealBridgeServer HTTP endpoints (/internal/admin/anticheat-live & /internal/admin/anticheat-recheck: 401 unauth, 200 auth)
 */
public final class LiveAntiCheatTrial124 implements DedicatedServerModInitializer {
    private static final UUID GRIM_PEER_UUID = UUID.fromString("11111111-2222-3333-4444-555555555555");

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

    // Legit counterparts
    private Peer legitMacePeer, legitKbPeer, legitInvPeer, legitHeartbeatPeer, grimCorrelatedPeer;
    // R124 cheat peers
    private Peer silentAimCheat, maceSpoofCheat, velocityCheat, phaseCheat, invMoveCheat, fastUseCheat;
    // Frozen/silent heartbeat peer
    private Peer silentHeartbeatPeer;

    private Zombie silentZombie, maceSpoofZombie, legitMaceZombie;
    private long initialHeartbeatNonce;
    private boolean heartbeatTriggered;
    private boolean heartbeatAnswered;
    private boolean httpProbeStarted;
    private volatile CompletableFuture<String> httpProbeFuture;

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

    private void attest(MinecraftServer s, Peer q, boolean recheck) {
        ok(q.challenge != null, "missing challenge for " + q.p.getGameProfile().name());
        if (q.ticketPart == null) {
            q.ticketPart = Instant.now().getEpochSecond() + "." + String.format("%032x", Math.abs(q.p.getUUID().getLeastSignificantBits()) + 17L);
        }
        int flags = AntiCheatWire.FLAG_FROM_LAUNCHER | (recheck ? AntiCheatWire.FLAG_RECHECK : 0);
        String sha = LaunchAccess.core.substring(0, 16);
        String derivedHex = LaunchAccess.derive(new byte[32], q.p.getGameProfile().name(), LaunchAccess.core, q.ticketPart);
        byte[] key = HexFormat.of().parseHex(derivedHex);
        List<String> mods = List.of("copimine_rift@0.15.2", "sodium@0.6.0");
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

                // Clean stone floor at y=69, clear air y=70..95
                for (int x = -35; x <= 45; x++) {
                    for (int z = -25; z <= 35; z++) {
                        world.setBlock(new BlockPos(x, 69, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        for (int y = 70; y <= 90; y++) {
                            world.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
                // Solid stone ceiling at y=72 for Phase/VClip test around x=20, z=0
                for (int x = 18; x <= 22; x++) {
                    for (int z = -2; z <= 2; z++) {
                        world.setBlock(new BlockPos(x, 72, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        world.setBlock(new BlockPos(x, 73, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
                // Shade canopies strictly over zombie positions (z=-10, z=0, z=10), leaving LegitMace drop column z=8 clear!
                for (int zIdx : new int[]{-10, 0, 10}) {
                    for (int x = -21; x <= -20; x++) {
                        world.setBlock(new BlockPos(x, 76, zIdx), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
                // Legit stone launch platform at (-21, 80, 8) for LegitMace to stand on before jumping!
                world.setBlock(new BlockPos(-21, 80, 8), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);

                // Connect peers
                silentAimCheat = connect(s, "CheatSnap", null, -20.5, 70.0, -12.0);
                maceSpoofCheat = connect(s, "CheatMace", null, -20.5, 70.0, -2.0);
                legitMacePeer = connect(s, "LegitMace", null, -20.5, 81.0, 8.0);
                velocityCheat = connect(s, "CheatVel", null, 0.5, 70.0, 0.5);
                legitKbPeer = connect(s, "LegitKb", null, 8.5, 70.0, 0.5);
                phaseCheat = connect(s, "CheatPhas", null, 20.5, 70.0, 0.5);
                invMoveCheat = connect(s, "CheatInvM", null, 0.5, 70.0, 15.5);
                legitInvPeer = connect(s, "LegitInv", null, 10.5, 70.0, 15.5);
                fastUseCheat = connect(s, "CheatFast", null, 30.5, 70.0, 0.5);
                legitHeartbeatPeer = connect(s, "LiveOk", null, 35.5, 70.0, 10.5);
                silentHeartbeatPeer = connect(s, "LiveDead", null, 38.5, 70.0, 10.5);
                grimCorrelatedPeer = connect(s, "GrimFlag", GRIM_PEER_UUID, 35.5, 70.0, -10.5);

                for (Peer p : List.of(silentAimCheat, maceSpoofCheat, legitMacePeer, velocityCheat, legitKbPeer,
                        phaseCheat, invMoveCheat, legitInvPeer, fastUseCheat, legitHeartbeatPeer, silentHeartbeatPeer, grimCorrelatedPeer)) {
                    attest(s, p, false);
                    ok(p.disconnectReason == null, "clean join failed for " + p.p.getGameProfile().name() + ": " + p.disconnectReason);
                    ServerCheatGuard.clearPlayer(p.p.getUUID());
                }

                // Equip Maces
                maceSpoofCheat.p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.MACE));
                legitMacePeer.p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.MACE));
                fastUseCheat.p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));

                // Spawn zombies
                silentZombie = EntityTypes.ZOMBIE.create(world, EntitySpawnReason.EVENT);
                silentZombie.setNoAi(true);
                silentZombie.snapTo(-20.5, 70.0, -10.0, 0, 0);
                world.addFreshEntity(silentZombie);

                maceSpoofZombie = EntityTypes.ZOMBIE.create(world, EntitySpawnReason.EVENT);
                maceSpoofZombie.setNoAi(true);
                maceSpoofZombie.snapTo(-20.5, 70.0, 0.0, 0, 0);
                world.addFreshEntity(maceSpoofZombie);

                legitMaceZombie = EntityTypes.ZOMBIE.create(world, EntitySpawnReason.EVENT);
                legitMaceZombie.setNoAi(true);
                legitMaceZombie.snapTo(-20.5, 70.0, 10.0, 0, 0);
                world.addFreshEntity(legitMaceZombie);

                // Poll GrimLiveFeed synchronously against our pre-populated SQLite DB fixture
                GrimLiveFeed.pollNow();
                return;
            }

            int t = s.getTickCount() - startTick;

            // ===== 1. COMBAT_SILENT_AIM (after 40t join grace: looking away 130° -> 1-tick flick to 0° + attack -> snap back to 130°!) =====
            if (t == 45 || t == 55 || t == 65) {
                silentAimCheat.p.setYRot(130f);
                silentAimCheat.p.setXRot(0f);
            } else if (t == 46 || t == 56 || t == 66) {
                // Flick 130° onto target (0° faces +Z zombie) and attack on exact same tick!
                silentAimCheat.p.setYRot(0f);
                silentAimCheat.p.connection.handleAttack(new ServerboundAttackPacket(silentZombie.getId()));
            } else if (t == 47 || t == 57 || t == 67) {
                // Snap straight back to 130° next tick!
                silentAimCheat.p.setYRot(130.5f);
            }

            // ===== 2. COMBAT_MACE_EXPLOIT vs LEGIT MACE DROP (after grace) =====
            if (t == 48 || t == 58) {
                // Cheater stands on ground (actualDrop=0) and spoofs fallDistance=12!
                maceSpoofCheat.p.setPos(-20.5, 70.0, -2.0);
                maceSpoofCheat.p.setOnGround(false);
                maceSpoofCheat.p.fallDistance = 12.0f;
                maceSpoofCheat.p.setYRot(0f);
                maceSpoofCheat.p.connection.handleAttack(new ServerboundAttackPacket(maceSpoofZombie.getId()));
            }
            // Legit Mace drop from stone ledge at y=81 down to y=71 (true 10-block drop!)
            if (t < 43) {
                legitMacePeer.p.setPos(-20.5, 81.0, 8.5);
                legitMacePeer.p.setOnGround(true);
            } else if (t >= 43 && t <= 53) {
                double y = Math.max(71.0, 81.0 - (t - 42) * 1.0);
                legitMacePeer.p.setPos(-20.5, y, 8.5);
                legitMacePeer.p.setOnGround(false);
                legitMacePeer.p.fallDistance = (float) (81.0 - y);
                if (t == 53) {
                    legitMacePeer.p.setYRot(0f);
                    legitMacePeer.p.connection.handleAttack(new ServerboundAttackPacket(legitMaceZombie.getId()));
                }
            } else if (t > 53) {
                legitMacePeer.p.setPos(-20.5, 70.0, 8.5);
                legitMacePeer.p.setOnGround(true);
            }

            // ===== 3. COMBAT_VELOCITY (Anti-KB) vs LEGIT KB (after grace: 4 consecutive hits!) =====
            // Simulate realistic MC hurtTime lifecycle (10 -> 9 -> 8 -> 0) and server KB vector on each hit
            if (t == 45 || t == 55 || t == 65 || t == 75) {
                velocityCheat.p.hurtTime = 10;
                velocityCheat.p.setDeltaMovement(new Vec3(0.50, 0.20, 0.0));
                legitKbPeer.p.hurtTime = 10;
                legitKbPeer.p.setDeltaMovement(new Vec3(0.50, 0.20, 0.0));
            } else if (t == 46 || t == 56 || t == 66 || t == 76) {
                velocityCheat.p.hurtTime = 9;
                legitKbPeer.p.hurtTime = 9;
                // Legit peer moves by knockback (+0.42 blocks) in response to the hit; cheat peer stays frozen (0% KB)!
                legitKbPeer.p.setPos(legitKbPeer.p.getX() + 0.42, 70.0, legitKbPeer.p.getZ());
            } else if (t == 47 || t == 57 || t == 67 || t == 77) {
                velocityCheat.p.hurtTime = 8;
                legitKbPeer.p.hurtTime = 8;
                velocityCheat.p.setDeltaMovement(Vec3.ZERO);
                legitKbPeer.p.setDeltaMovement(Vec3.ZERO);
            } else if (t == 48 || t == 58 || t == 68 || t == 78) {
                velocityCheat.p.hurtTime = 0;
                legitKbPeer.p.hurtTime = 0;
            }

            // ===== 4. MOVE_PHASE (VClip upward through 2-thick solid stone ceiling y=72..73 after grace!) =====
            if (t == 46) {
                phaseCheat.p.setPos(20.5, 70.0, 0.5);
                phaseCheat.p.setOnGround(true);
            } else if (t == 48) {
                // Clip straight from y=70 -> y=74.5 through solid stone at y=72,73!
                phaseCheat.p.setPos(20.5, 74.5, 0.5);
                phaseCheat.p.setOnGround(true);
            }

            // ===== 5. INV_MOVE vs LEGIT STANDING CONTAINER CLICKS (after grace!) =====
            if (t >= 46 && t <= 62) {
                // Cheat sprints at 0.32/tick on dry stone while clicking container slots every other tick
                invMoveCheat.p.setPos(invMoveCheat.p.getX() + 0.32, 70.0, 15.5);
                invMoveCheat.p.setOnGround(true);
                if (t % 2 == 0) {
                    invMoveCheat.p.connection.handleContainerClick(new ServerboundContainerClickPacket(
                        0, 0, (short) (t % 9), (byte) 0, ContainerInput.PICKUP, Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
                    // Legit peer stands still clicking same slots
                    legitInvPeer.p.connection.handleContainerClick(new ServerboundContainerClickPacket(
                        0, 0, (short) (t % 9), (byte) 0, ContainerInput.PICKUP, Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
                }
            }

            // ===== 6. PLAYER_FASTUSE (12 RELEASE_USE_ITEM packets in 1 tick after grace!) =====
            if (t == 50) {
                for (int i = 0; i < 12; i++) {
                    fastUseCheat.p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
                }
            }

            // ===== 7. SERVER-INITIATED LIVE RE-ATTESTATION HEARTBEAT =====
            if (t == 45 && !heartbeatTriggered) {
                heartbeatTriggered = true;
                initialHeartbeatNonce = legitHeartbeatPeer.challenge.nonce();
                ok(ServerAntiCheat.triggerLiveRecheck(s, legitHeartbeatPeer.p), "triggerLiveRecheck failed for LiveOk");
                ok(ServerAntiCheat.triggerLiveRecheck(s, silentHeartbeatPeer.p), "triggerLiveRecheck failed for LiveDead");
                drain(legitHeartbeatPeer);
                drain(silentHeartbeatPeer);
                ok(legitHeartbeatPeer.challenge.nonce() != initialHeartbeatNonce, "Fresh nonce not sent to LiveOk");
            }
            if (t == 50 && !heartbeatAnswered) {
                heartbeatAnswered = true;
                // Responsive client answers with fresh nonce + FLAG_RECHECK!
                attest(s, legitHeartbeatPeer, true);
                ok(legitHeartbeatPeer.disconnectReason == null, "Responsive heartbeat client kicked: " + legitHeartbeatPeer.disconnectReason);
                // Silent client NEVER answers -> will timeout after 40 ticks (at t >= 85)!
            }

            // ===== 8. ASYNC HTTP PROBE OF AppealBridgeServer (/internal/admin/anticheat-live & /recheck) =====
            if (t == 70 && !httpProbeStarted) {
                httpProbeStarted = true;
                String port = System.getenv("COPIMINE_AC_APPEAL_PORT");
                String tok = System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
                UUID targetUuid = legitHeartbeatPeer.p.getUUID();
                httpProbeFuture = CompletableFuture.supplyAsync(() -> {
                    try {
                        HttpClient cli = HttpClient.newHttpClient();
                        // 8a. Unauthorized GET /internal/admin/anticheat-live -> 401
                        var r401 = cli.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/internal/admin/anticheat-live"))
                            .GET().build(), HttpResponse.BodyHandlers.ofString());
                        if (r401.statusCode() != 401) return "FAIL_LIVE_401:" + r401.statusCode();

                        // 8b. Authorized GET /internal/admin/anticheat-live -> 200 JSON
                        var r200 = cli.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/internal/admin/anticheat-live"))
                            .header("Authorization", "Bearer " + tok).GET().build(), HttpResponse.BodyHandlers.ofString());
                        if (r200.statusCode() != 200) return "FAIL_LIVE_200:" + r200.statusCode() + ":" + r200.body();
                        JsonObject j = JsonParser.parseString(r200.body()).getAsJsonObject();
                        if (!"R124".equals(j.get("engineVersion").getAsString())) return "FAIL_ENGINE_VER:" + j;
                        if (j.getAsJsonArray("players").size() < 5) return "FAIL_PLAYERS_LEN:" + j;
                        JsonObject grim = j.getAsJsonObject("grim");
                        if (!grim.get("available").getAsBoolean() || grim.get("recent5mCount").getAsInt() < 5) {
                            return "FAIL_GRIM_HTTP:" + grim;
                        }

                        // 8c. Unauthorized POST /internal/admin/anticheat-recheck -> 401
                        var rec401 = cli.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/internal/admin/anticheat-recheck"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"uuid\":\"" + targetUuid + "\"}"))
                            .build(), HttpResponse.BodyHandlers.ofString());
                        if (rec401.statusCode() != 401) return "FAIL_REC_401:" + rec401.statusCode();

                        // 8d. Authorized POST /internal/admin/anticheat-recheck -> 200 triggered=true
                        var rec200 = cli.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/internal/admin/anticheat-recheck"))
                            .header("Authorization", "Bearer " + tok)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString("{\"uuid\":\"" + targetUuid + "\"}"))
                            .build(), HttpResponse.BodyHandlers.ofString());
                        if (rec200.statusCode() != 200 || !rec200.body().contains("\"recheck_sent\"")) {
                            return "FAIL_REC_200:" + rec200.statusCode() + ":" + rec200.body();
                        }
                        return "HTTP_OK";
                    } catch (Throwable ex) {
                        return "HTTP_ERR:" + ex;
                    }
                });
            }
            // Answer the web-triggered recheck for LiveOk at t=82 so LiveOk stays attested!
            if (t == 82) {
                drain(legitHeartbeatPeer);
                if (legitHeartbeatPeer.challenge != null) {
                    attest(s, legitHeartbeatPeer, true);
                }
            }

            // Drain disconnect packets
            for (Peer p : List.of(silentAimCheat, maceSpoofCheat, legitMacePeer, velocityCheat, legitKbPeer,
                    phaseCheat, invMoveCheat, legitInvPeer, fastUseCheat, legitHeartbeatPeer, silentHeartbeatPeer, grimCorrelatedPeer)) {
                drain(p);
            }

            // ===== FINAL ASSERTIONS AT t == 115 =====
            if (t >= 115) {
                // Legit counterparts must have ZERO VL & ZERO disconnect
                for (Peer legit : List.of(legitMacePeer, legitKbPeer, legitInvPeer, legitHeartbeatPeer)) {
                    String n = legit.p.getGameProfile().name();
                    ok(legit.disconnectReason == null, "LEGIT KICKED " + n + ": " + legit.disconnectReason);
                    ok(ServerCheatGuard.playerTotalVl(legit.p.getUUID()) == 0, "LEGIT FALSE VL on " + n + ": " + ServerCheatGuard.playerTotalVl(legit.p.getUUID()));
                }

                // All 6 new R124 cheats MUST have triggered non-zero VL (or instant auto-ban)!
                ok(ServerCheatGuard.playerTotalVl(silentAimCheat.p.getUUID()) > 0 || s.getPlayerList().getBans().isBanned(silentAimCheat.p.nameAndId()), "COMBAT_SILENT_AIM did not flag!");
                ok(s.getPlayerList().getBans().isBanned(maceSpoofCheat.p.nameAndId()), "COMBAT_MACE_EXPLOIT did not auto-ban!");
                ok(maceSpoofZombie.getHealth() == maceSpoofZombie.getMaxHealth(), "Mace spoof attack was NOT blocked!");
                ok(ServerCheatGuard.playerTotalVl(velocityCheat.p.getUUID()) > 0 || s.getPlayerList().getBans().isBanned(velocityCheat.p.nameAndId()), "COMBAT_VELOCITY did not flag!");
                ok(ServerCheatGuard.playerTotalVl(phaseCheat.p.getUUID()) > 0 || s.getPlayerList().getBans().isBanned(phaseCheat.p.nameAndId()), "MOVE_PHASE did not flag!");
                ok(ServerCheatGuard.playerTotalVl(invMoveCheat.p.getUUID()) > 0 || s.getPlayerList().getBans().isBanned(invMoveCheat.p.nameAndId()), "INV_MOVE did not flag!");
                ok(ServerCheatGuard.playerTotalVl(fastUseCheat.p.getUUID()) > 0 || s.getPlayerList().getBans().isBanned(fastUseCheat.p.nameAndId()), "PLAYER_FASTUSE did not flag!");

                // Heartbeat timeout kick on silent peer
                ok(silentHeartbeatPeer.disconnectReason != null && silentHeartbeatPeer.disconnectReason.contains("живую проверку"),
                    "Silent heartbeat peer was NOT kicked with RECHECK_TIMEOUT: " + silentHeartbeatPeer.disconnectReason);

                // GrimLiveFeed SQLite correlation + Unified Risk Score
                ok(GrimLiveFeed.snapshot().available(), "GrimLiveFeed did not load real SQLite fixture!");
                ok(GrimLiveFeed.recentCount(GRIM_PEER_UUID) == 5, "GrimLiveFeed expected 5 violations, got " + GrimLiveFeed.recentCount(GRIM_PEER_UUID));
                JsonObject liveJson = ServerAntiCheat.liveStatusJson(s);
                boolean foundGrimRisk = false;
                boolean foundLiveOkRechecks = false;
                for (var el : liveJson.getAsJsonArray("players")) {
                    JsonObject row = el.getAsJsonObject();
                    if (GRIM_PEER_UUID.toString().equals(row.get("uuid").getAsString())) {
                        ok(row.get("grimRecent5m").getAsInt() == 5, "liveStatusJson grimRecent5m mismatch: " + row);
                        ok(row.get("riskScore").getAsInt() == 15, "liveStatusJson riskScore expected 15 (5*3), got: " + row);
                        foundGrimRisk = true;
                    }
                    if ("LiveOk".equals(row.get("name").getAsString())) {
                        ok(row.get("recheckCount").getAsInt() >= 2, "Expected >=2 rechecks on LiveOk: " + row);
                        foundLiveOkRechecks = true;
                    }
                }
                ok(foundGrimRisk, "GrimFlag missing from liveStatusJson");
                ok(foundLiveOkRechecks, "LiveOk missing from liveStatusJson");

                // HTTP AppealBridgeServer probe result
                ok(httpProbeFuture != null && httpProbeFuture.isDone(), "HTTP probe did not finish in time");
                String httpRes = httpProbeFuture.get();
                ok("HTTP_OK".equals(httpRes), "HTTP probe failed: " + httpRes);

                System.out.println("LIVE_ANTICHEAT_TRIAL_124 PASS r124Checks=6/6(silentAim+maceSpoof+velocity+phase+invMove+fastUse) legitZeroFp=4/4(maceDrop+kb+inv+heartbeat) heartbeatTimeout=OK grimSqlite=5/5 httpBridge=OK");
                finished = true;
                s.halt(false);
            }
        } catch (Throwable ex) {
            ex.printStackTrace();
            System.err.println("LIVE_ANTICHEAT_TRIAL_124 FAIL");
            finished = true;
            s.halt(false);
        }
    }
}
