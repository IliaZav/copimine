package me.copimine.fabric.anticheat;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import me.copimine.fabric.artifacts.Artifacts;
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
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * R113 Dedicated-Server Comprehensive Anti-Cheat & Flight-Exemption Integration Trial.
 *
 * Proves on live Fabric 26.4:
 *  A. Legitimate flight & mobility NEVER false-flag:
 *     - Custom item «Крылья ангела» (copimine:artifact_angel_wings) active flight + expiry descent!
 *     - Creative mode flight + switching Creative -> Survival mid-air + falling to ground!
 *     - Spectator mode flight + switching Spectator -> Survival mid-air + falling to ground!
 *     - Vanilla Elytra gliding + landing!
 *     - Server-side multi-block mining (ShopTools 3x3 style destroyBlock)!
 *     - Legitimate forward PvP combat!
 *  B. Real cheats ARE caught & auto-banned with CM-AC-XXXXXX appeal dossiers:
 *     - Cheat Fly / Hover (MOVE_FLY)
 *     - Cheat Glide / SlowFall hack (MOVE_GLIDE)
 *     - Cheat Ability Fly Spoof (BADPACKET_ABILITY_FLY)
 *     - Cheat BoatFly (MOVE_VEHICLE_FLY)
 *     - Cheat Fake-Elytra without glider (MOVE_ELYTRA_SPOOF)
 *     - Cheat NoFall GroundSpoof (MOVE_NOFALL)
 *     - Cheat Jesus / WaterWalk (MOVE_JESUS)
 *     - Cheat Timer / MorePackets (MOVE_TIMER)
 *     - Cheat WallHit KillAura through solid stone wall (COMBAT_WALLHIT)
 *     - Cheat Scaffold AirPlace (WORLD_AIRPLACE)
 *     - Cheat Nuker 4 hard blocks in 1 tick (WORLD_NUKER)
 *     - Cheat ChestStealer 16 clicks in 1 tick (INV_FASTLOOT)
 *  C. Supreme Admins (SudoKillDash9, Alvarez_227):
 *     - Strictly UNBANNABLE (UserBanList + ServerAntiCheat)
 *     - Owner-attested Freecam ALLOWED (R113 fix!)
 *     - Impersonator using Supreme nick without owner ticket + Freecam KICKED
 *     - Supreme Admin using Cheat Fly in Survival -> KICKED with anticheat alert, NEVER BANNED!
 */
public final class WatchlistTrial116 implements DedicatedServerModInitializer {
    private static final Pattern APPEAL_RE = Pattern.compile("CM-AC-[A-Z0-9]{6}");
    private static final UUID SUDO_UUID = UUID.fromString("c88df564-4edb-3c73-89cc-842f480e454d");
    private static final UUID ALV_UUID = UUID.fromString("39b7b919-c93e-310f-ae41-177d9536d862");

    private static void ok(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static final class Peer {
        final ServerPlayer p;
        final EmbeddedChannel ch;
        AntiCheatWire.Challenge challenge;
        String disconnectReason;
        int lastTpId;

        Peer(ServerPlayer p, EmbeddedChannel ch) {
            this.p = p;
            this.ch = ch;
        }
    }

    private boolean started;
    private boolean finished;
    private int startTick;
    private ServerLevel world;

    // Legit exemption peers
    private Peer angelPeer, creativePeer, spectatorPeer, elytraLegitPeer, legitCombatPeer, shopMiningPeer;
    // Cheater peers
    private Peer flyCheat, glideCheat, abilityFlyCheat, boatFlyCheat, fakeElytraCheat, nofallCheat, jesusCheat;
    private Peer timerCheat, wallHitCheat, airPlaceCheat, nukerCheat, chestStealerCheat;
    // Supreme peers
    private Peer supremeOwnerFreecam, supremeFlyCheat, fakeOwnerFreecam;

    private Boat cheatBoat;
    private Zombie legitZombie, wallZombie;
    private float legitZombieInitHp;
    private boolean angelActivated, angelRevoked, creativeSwitched, spectatorSwitched;
    private int packetBurstStep;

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

    private void attest(MinecraftServer s, Peer q, int flags, List<String> findings, List<String> mods, String ownerPrincipal) {
        ok(q.challenge != null, "missing challenge for " + q.p.getGameProfile().name());
        String part = Instant.now().getEpochSecond() + "." + "a".repeat(32);
        String sha = LaunchAccess.core.substring(0, 16);
        String derivedHex = ownerPrincipal != null
            ? LaunchAccess.deriveOwner(new byte[32], q.p.getGameProfile().name(), q.p.getUUID(), ownerPrincipal, LaunchAccess.core, part)
            : LaunchAccess.derive(new byte[32], q.p.getGameProfile().name(), LaunchAccess.core, part);
        byte[] key = HexFormat.of().parseHex(derivedHex);
        String hmac = part + "." + AntiCheatWire.sign(key, q.challenge.nonce(), q.p.getUUID(), flags, LaunchAccess.VERSION, sha, findings, mods);
        var payload = new AntiCheatWire.Attest(q.challenge.nonce(), flags, LaunchAccess.VERSION, sha, hmac, findings, mods);
        ServerAntiCheat.handleAttest(s, q.p, payload);
        drain(q);
    }

    private void attestClean(MinecraftServer s, Peer q) {
        attest(s, q, AntiCheatWire.FLAG_FROM_LAUNCHER, List.of(), List.of("copimine_rift@0.15.2", "sodium@0.6.0"), null);
        ok(q.disconnectReason == null, "clean peer kicked: " + q.p.getGameProfile().name() + " -> " + q.disconnectReason);
    }

    private static void verifyDossier(MinecraftServer s, Peer q, String label) throws Exception {
        ok(s.getPlayerList().getBans().isBanned(q.p.nameAndId()), label + " MUST be auto-banned! reason=" + q.disconnectReason + " vl=" + ServerCheatGuard.playerTotalVl(q.p.getUUID()));
        ok(q.disconnectReason != null, label + " missing disconnect message");
        Matcher m = APPEAL_RE.matcher(q.disconnectReason);
        ok(m.find(), label + " missing CM-AC-XXXXXX code in: " + q.disconnectReason);
        Path f = AppealDossier.appealsDir(s).resolve(m.group() + ".json");
        ok(Files.isRegularFile(f), label + " missing dossier file: " + f);
    }

    private void tick(MinecraftServer s) {
        if (finished || s.getTickCount() < 10) return;
        try {
            if (!started) {
                started = true;
                startTick = s.getTickCount();
                world = s.overworld();

                // Build clean flat stone floor y=69, open sky y=70..160
                for (int x = -40; x <= 60; x++) {
                    for (int z = -30; z <= 50; z++) {
                        world.setBlock(new BlockPos(x, 69, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        for (int y = 70; y <= 75; y++) {
                            world.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                        }
                    }
                }
                // Build open water pool for Jesus test at x=20..36, z=20..36, y=68..69
                for (int x = 20; x <= 36; x++) {
                    for (int z = 20; z <= 36; z++) {
                        world.setBlock(new BlockPos(x, 68, z), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
                        world.setBlock(new BlockPos(x, 69, z), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
                // Build solid 2-thick stone wall + shade roof over wallZombie so daylight doesn't burn it!
                for (int wx = -23; wx <= -17; wx++) {
                    for (int wy = 70; wy <= 73; wy++) {
                        world.setBlock(new BlockPos(wx, wy, 12), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        world.setBlock(new BlockPos(wx, wy, 13), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                    for (int wz = 13; wz <= 16; wz++) {
                        world.setBlock(new BlockPos(wx, 74, wz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
                // Shade roof over legitZombie too
                for (int lx = -12; lx <= -9; lx++) {
                    for (int lz = 1; lz <= 4; lz++) {
                        world.setBlock(new BlockPos(lx, 74, lz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
                // Build stone blocks for Nuker & ShopTools 3x3 test
                for (int x = -35; x <= -28; x++) {
                    for (int y = 70; y <= 72; y++) {
                        world.setBlock(new BlockPos(x, y, -10), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        world.setBlock(new BlockPos(x, y, -16), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }

                // === A. LEGITIMATE PEERS ===
                angelPeer = connect(s, "LegitAngel", null, 0.5, 70, 0.5);
                creativePeer = connect(s, "LegitCreat", null, 4.5, 70, 0.5);
                spectatorPeer = connect(s, "LegitSpect", null, 8.5, 70, 0.5);
                elytraLegitPeer = connect(s, "LegitElyt", null, 12.5, 110, -25.0);
                legitCombatPeer = connect(s, "LegitPvp", null, -10.5, 70, 0.5);
                shopMiningPeer = connect(s, "LegitMine", null, -31.5, 70, -14.5);

                // === B. CHEATER PEERS ===
                flyCheat = connect(s, "CheatFly", null, 0.5, 95, -15.5);
                glideCheat = connect(s, "CheatGlide", null, 6.5, 130, -15.5);
                abilityFlyCheat = connect(s, "CheatAbil", null, 12.5, 70, -15.5);
                boatFlyCheat = connect(s, "CheatBoat", null, 18.5, 95, -15.5);
                fakeElytraCheat = connect(s, "CheatElyt", null, 24.5, 95, -15.5);
                nofallCheat = connect(s, "CheatNoFl", null, 30.5, 120, -15.5);
                jesusCheat = connect(s, "CheatJesu", null, 22.5, 70.0, 28.5);
                timerCheat = connect(s, "CheatTimr", null, 36.5, 70, -15.5);
                wallHitCheat = connect(s, "CheatWall", null, -20.5, 70, 10.8);
                airPlaceCheat = connect(s, "CheatScaf", null, 42.5, 70, -15.5);
                nukerCheat = connect(s, "CheatNukr", null, -31.5, 70, -8.5);
                chestStealerCheat = connect(s, "CheatLoot", null, 48.5, 70, -15.5);

                // === C. SUPREME ADMIN PEERS ===
                supremeOwnerFreecam = connect(s, "SudoKillDash9", SUDO_UUID, -5.5, 70, -20.5);
                supremeFlyCheat = connect(s, "Alvarez_227", ALV_UUID, 5.5, 95, -25.5);
                fakeOwnerFreecam = connect(s, "FakeOwner", null, -15.5, 70, -20.5);

                // Direct UserBanList unbannability verification
                s.getPlayerList().getBans().add(new UserBanListEntry(supremeOwnerFreecam.p.nameAndId(), null, "test", null, "attempt"));
                s.getPlayerList().getBans().add(new UserBanListEntry(supremeFlyCheat.p.nameAndId(), null, "test", null, "attempt"));
                ok(!s.getPlayerList().getBans().isBanned(supremeOwnerFreecam.p.nameAndId()), "SudoKillDash9 MUST be unbannable");
                ok(!s.getPlayerList().getBans().isBanned(supremeFlyCheat.p.nameAndId()), "Alvarez_227 MUST be unbannable");

                // Attest all clean peers
                for (Peer p : List.of(angelPeer, creativePeer, spectatorPeer, elytraLegitPeer, legitCombatPeer, shopMiningPeer,
                        flyCheat, glideCheat, abilityFlyCheat, boatFlyCheat, fakeElytraCheat, nofallCheat, jesusCheat,
                        timerCheat, wallHitCheat, airPlaceCheat, nukerCheat, chestStealerCheat)) {
                    attestClean(s, p);
                }

                // Supreme Admin (ownerAttested=true!) with Freecam -> ALLOWED!
                attest(s, supremeOwnerFreecam, AntiCheatWire.FLAG_HAS_BLOCKED | AntiCheatWire.FLAG_FROM_LAUNCHER,
                    List.of("BLOCKED|CLASS_PKG|freecam.jar|net/xolt/freecam"),
                    List.of("copimine_rift@0.15.2", "freecam@1.3.0"), "owner_sudo");
                ok(supremeOwnerFreecam.disconnectReason == null,
                    "Owner-attested Supreme Admin with Freecam MUST be allowed: " + supremeOwnerFreecam.disconnectReason);

                // Non-owner player with Freecam -> KICKED!
                attest(s, fakeOwnerFreecam, AntiCheatWire.FLAG_HAS_BLOCKED | AntiCheatWire.FLAG_FROM_LAUNCHER,
                    List.of("BLOCKED|CLASS_PKG|freecam.jar|net/xolt/freecam"),
                    List.of("copimine_rift@0.15.2", "freecam@1.3.0"), null);
                ok(fakeOwnerFreecam.disconnectReason != null && fakeOwnerFreecam.disconnectReason.contains("Вход запрещён"),
                    "Normal player with Freecam must be kicked: " + fakeOwnerFreecam.disconnectReason);

                // Supreme Admin Alvarez_227 clean attest (will test behavioral Cheat Fly -> MUST KICK, NEVER BAN!)
                attest(s, supremeFlyCheat, AntiCheatWire.FLAG_FROM_LAUNCHER, List.of(), List.of("copimine_rift@0.15.2"), "owner_alv");
                ok(supremeFlyCheat.disconnectReason == null, "Alvarez clean attest failed: " + supremeFlyCheat.disconnectReason);

                // Equip LegitElyt with real Elytra + start fall flying
                elytraLegitPeer.p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
                elytraLegitPeer.p.startFallFlying();

                // Mount CheatBoat into a real oak Boat in empty air at y=95
                cheatBoat = EntityTypes.OAK_BOAT.create(world, EntitySpawnReason.EVENT);
                ok(cheatBoat != null, "boat create failed");
                cheatBoat.setPos(18.5, 95.0, -15.5);
                world.addFreshEntity(cheatBoat);
                boatFlyCheat.p.startRiding(cheatBoat);

                // Equip AirPlace cheater with cobblestone
                airPlaceCheat.p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COBBLESTONE, 64));

                // Spawn combat zombies
                legitZombie = EntityTypes.ZOMBIE.create(world, EntitySpawnReason.EVENT);
                legitZombie.setNoAi(true);
                legitZombie.snapTo(-10.5, 70, 2.8, 0, 0);
                world.addFreshEntity(legitZombie);
                legitZombieInitHp = legitZombie.getHealth();
                legitCombatPeer.p.setYRot(0f);
                legitCombatPeer.p.setXRot(0f);

                wallZombie = EntityTypes.ZOMBIE.create(world, EntitySpawnReason.EVENT);
                wallZombie.setNoAi(true);
                wallZombie.snapTo(-20.5, 70, 14.5, 0, 0);
                world.addFreshEntity(wallZombie);
                wallHitCheat.p.setYRot(0f);
                wallHitCheat.p.setXRot(0f);

                // Clear initial join grace for cheaters so tests run crisply within ~200 ticks
                for (Peer c : List.of(flyCheat, glideCheat, abilityFlyCheat, boatFlyCheat, fakeElytraCheat,
                        nofallCheat, jesusCheat, timerCheat, wallHitCheat, airPlaceCheat, nukerCheat, chestStealerCheat, supremeFlyCheat)) {
                    ServerCheatGuard.clearPlayer(c.p.getUUID());
                }
                return;
            }

            int t = s.getTickCount() - startTick;

            // ===== 1. DRIVE LEGITIMATE EXEMPTION SCENARIOS =====
            // 1A. Angel Wings («Крылья ангела»): activate at t=2, fly high up to y=130, expire at t=60, descend smoothly!
            if (!angelActivated && t == 2) {
                angelActivated = true;
                var wingsItem = Artifacts.ITEMS.get("angel_wings");
                ok(wingsItem != null, "artifact_angel_wings not registered!");
                angelPeer.p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(wingsItem, 1));
                // Activate via real item use (sets mayfly=true, flying=true, registers in ShopPowers.flight!)
                // Note: auth.properties enabled=false -> ShopPowers.eligible checks AuthModule.isAuthenticated -> true when auth disabled
                wingsItem.use(world, angelPeer.p, InteractionHand.MAIN_HAND);
                ok(angelPeer.p.getAbilities().mayfly, "Angel Wings did not grant mayfly!");
                ok(FlightExemptionTracker.hasAngelWingsFlight(angelPeer.p.getUUID()), "ShopPowers.flight missing Angel Wings entry!");
            }
            if (t >= 3 && t < 60) {
                // Fly UP & hover across the sky using Angel Wings
                double targetY = Math.min(130.0, 70.0 + (t - 2) * 1.1);
                angelPeer.p.setPos(0.5 + (t - 2) * 0.45, targetY, 0.5);
                angelPeer.p.setOnGround(false);
            } else if (t == 60 && !angelRevoked) {
                angelRevoked = true;
                // Simulate Angel Wings expiring mid-air at Y=130 (removes mayfly/flying + onUpdateAbilities!)
                angelPeer.p.getAbilities().mayfly = false;
                angelPeer.p.getAbilities().flying = false;
                angelPeer.p.onUpdateAbilities();
                // Even WITHOUT Slow Falling, genuine downward gravity descent MUST NOT flag!
            } else if (t > 60 && angelPeer.p.getY() > 70.0) {
                double nextY = Math.max(70.0, angelPeer.p.getY() - 0.55);
                angelPeer.p.setPos(angelPeer.p.getX(), nextY, angelPeer.p.getZ());
                angelPeer.p.setOnGround(nextY <= 70.01);
            }

            // 1B. Creative Mode -> fly up & hover -> switch back to Survival mid-air -> fall safely!
            if (t == 2) {
                creativePeer.p.setGameMode(GameType.CREATIVE);
            } else if (t >= 3 && t < 50) {
                creativePeer.p.setPos(4.5 + (t - 2) * 0.5, Math.min(125.0, 70.0 + (t - 2) * 1.2), 0.5);
                creativePeer.p.setOnGround(false);
            } else if (t == 50 && !creativeSwitched) {
                creativeSwitched = true;
                creativePeer.p.setGameMode(GameType.SURVIVAL);
            } else if (t > 50 && creativePeer.p.getY() > 70.0) {
                double nextY = Math.max(70.0, creativePeer.p.getY() - 0.65);
                creativePeer.p.setPos(creativePeer.p.getX(), nextY, creativePeer.p.getZ());
                creativePeer.p.setOnGround(nextY <= 70.01);
            }

            // 1C. Spectator Mode -> fly through air -> switch back to Survival mid-air -> fall safely!
            if (t == 2) {
                spectatorPeer.p.setGameMode(GameType.SPECTATOR);
            } else if (t >= 3 && t < 50) {
                spectatorPeer.p.setPos(8.5, Math.min(120.0, 70.0 + (t - 2) * 1.0), 0.5 + (t - 2) * 0.4);
                spectatorPeer.p.setOnGround(false);
            } else if (t == 50 && !spectatorSwitched) {
                spectatorSwitched = true;
                spectatorPeer.p.setGameMode(GameType.SURVIVAL);
            } else if (t > 50 && spectatorPeer.p.getY() > 70.0) {
                double nextY = Math.max(70.0, spectatorPeer.p.getY() - 0.65);
                spectatorPeer.p.setPos(spectatorPeer.p.getX(), nextY, spectatorPeer.p.getZ());
                spectatorPeer.p.setOnGround(nextY <= 70.01);
            }

            // 1D. Legit Elytra glide forward & descend gently onto the z=-30..50 stone floor
            if (t >= 2 && t < 80) {
                elytraLegitPeer.p.setPos(12.5 + t * 0.12, Math.max(70.0, 110.0 - t * 0.45), -25.0 + t * 0.85);
                elytraLegitPeer.p.setOnGround(false);
            } else if (t == 80) {
                elytraLegitPeer.p.stopFallFlying();
                elytraLegitPeer.p.setPos(elytraLegitPeer.p.getX(), 70.0, elytraLegitPeer.p.getZ());
                elytraLegitPeer.p.setOnGround(true);
            }

            // 1E. Legit forward combat hit + ShopTools 3x3 server-side multi-block break
            if (t == 20) {
                legitCombatPeer.p.connection.handleAttack(new ServerboundAttackPacket(legitZombie.getId()));
                // Break 9 stone blocks in 1 tick via server-side gameMode.destroyBlock (ShopTools WIDE)
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = 0; dy <= 2; dy++) {
                        shopMiningPeer.p.gameMode.destroyBlock(new BlockPos(-31 + dx, 70 + dy, -16));
                    }
                }
            }

            // ===== 2. DRIVE CHEATER SCENARIOS (starting after initial tick 45 to pass grace!) =====
            if (t >= 45) {
                // 2A. Cheat Fly (Survival hovers & flies upward at y=95)
                if (!s.getPlayerList().getBans().isBanned(flyCheat.p.nameAndId())) {
                    flyCheat.p.setPos(flyCheat.p.getX() + 0.35, 95.0 + (t - 45) * 0.72, flyCheat.p.getZ());
                    flyCheat.p.setOnGround(false);
                }
                // 2B. Supreme Admin Cheat Fly in Survival (MUST KICK, NEVER BAN!)
                if (supremeFlyCheat.disconnectReason == null) {
                    supremeFlyCheat.p.setPos(supremeFlyCheat.p.getX() + 0.35, 95.0 + (t - 45) * 0.72, supremeFlyCheat.p.getZ());
                    supremeFlyCheat.p.setOnGround(false);
                }
                // 2C. Cheat Glide (falls at constant unnatural -0.05/tick violating gravity!)
                if (!s.getPlayerList().getBans().isBanned(glideCheat.p.nameAndId())) {
                    glideCheat.p.setPos(glideCheat.p.getX() + 0.25, Math.max(82.0, glideCheat.p.getY() - 0.05), glideCheat.p.getZ());
                    glideCheat.p.setOnGround(false);
                }
                // 2D. Cheat Ability Fly Spoof (sends ServerboundPlayerAbilitiesPacket(flying=true) in Survival!)
                if (t <= 52 && !s.getPlayerList().getBans().isBanned(abilityFlyCheat.p.nameAndId())) {
                    Abilities spoof = new Abilities();
                    spoof.flying = true;
                    abilityFlyCheat.p.connection.handlePlayerAbilities(new ServerboundPlayerAbilitiesPacket(spoof));
                }
                // 2E. Cheat BoatFly (Boat hovers & climbs at y=95 in empty air!)
                if (cheatBoat != null && !s.getPlayerList().getBans().isBanned(boatFlyCheat.p.nameAndId())) {
                    if (!boatFlyCheat.p.isPassenger()) boatFlyCheat.p.startRiding(cheatBoat);
                    cheatBoat.setPos(cheatBoat.getX() + 0.25, 95.0 + (t - 45) * 0.12, cheatBoat.getZ());
                    cheatBoat.setOnGround(false);
                    boatFlyCheat.p.setPos(cheatBoat.getX(), cheatBoat.getY(), cheatBoat.getZ());
                }
                // 2F. Cheat Fake-Elytra (fall-flying with empty chestplate slot!)
                if (!s.getPlayerList().getBans().isBanned(fakeElytraCheat.p.nameAndId())) {
                    fakeElytraCheat.p.startFallFlying();
                    fakeElytraCheat.p.setPos(fakeElytraCheat.p.getX() + 0.5, 95.0, fakeElytraCheat.p.getZ());
                    fakeElytraCheat.p.setOnGround(false);
                }
                // 2G. Cheat NoFall (falling in empty air while spoofing onGround=true!)
                if (!s.getPlayerList().getBans().isBanned(nofallCheat.p.nameAndId())) {
                    double nextY = Math.max(82.0, nofallCheat.p.getY() - 0.45);
                    nofallCheat.p.setPos(nofallCheat.p.getX(), nextY, nofallCheat.p.getZ());
                    nofallCheat.p.setOnGround(t % 2 == 0); // even 1-tick flicker caught!
                }
                // 2H. Cheat Jesus / WaterWalk (walking flat at speed 0.34 directly over open water!)
                if (!s.getPlayerList().getBans().isBanned(jesusCheat.p.nameAndId())) {
                    double xOsc = 22.5 + ((t - 45) % 28) * 0.34;
                    jesusCheat.p.setPos(xOsc, 70.0, 28.5);
                    jesusCheat.p.setOnGround(false);
                }
                // 2I. Cheat Timer / MorePackets (sends 3 move packets every single server tick -> 60/20t!)
                if (!s.getPlayerList().getBans().isBanned(timerCheat.p.nameAndId())) {
                    for (int k = 0; k < 3; k++) {
                        if (s.getPlayerList().getBans().isBanned(timerCheat.p.nameAndId())) break;
                        timerCheat.p.connection.handleMovePlayer(
                            new ServerboundMovePlayerPacket.StatusOnly(true, false));
                    }
                }
                // 2J. Instant packet cheats (WallHit, AirPlace, Nuker, ChestStealer) driven across 5 ticks
                if (packetBurstStep < 6) {
                    packetBurstStep++;
                    if (!s.getPlayerList().getBans().isBanned(wallHitCheat.p.nameAndId())) {
                        wallHitCheat.p.connection.handleAttack(new ServerboundAttackPacket(wallZombie.getId()));
                    }
                    if (!s.getPlayerList().getBans().isBanned(airPlaceCheat.p.nameAndId())) {
                        BlockHitResult airHit = new BlockHitResult(
                            new Vec3(42.5, 73.5, -15.5), Direction.UP, new BlockPos(42, 73, -15), false);
                        airPlaceCheat.p.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, airHit, packetBurstStep));
                    }
                    if (!s.getPlayerList().getBans().isBanned(nukerCheat.p.nameAndId())) {
                        for (int bx = -33; bx <= -30; bx++) {
                            if (s.getPlayerList().getBans().isBanned(nukerCheat.p.nameAndId())) break;
                            nukerCheat.p.connection.handlePlayerAction(new ServerboundPlayerActionPacket(
                                ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                                new BlockPos(bx, 71, -10), Direction.SOUTH));
                        }
                    }
                    if (!s.getPlayerList().getBans().isBanned(chestStealerCheat.p.nameAndId())) {
                        for (int c = 0; c < 16; c++) {
                            if (s.getPlayerList().getBans().isBanned(chestStealerCheat.p.nameAndId())) break;
                            chestStealerCheat.p.connection.handleContainerClick(new ServerboundContainerClickPacket(
                                0, 0, (short) (c % 9), (byte) 0, ContainerInput.PICKUP, Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
                        }
                    }
                }
            }

            // Drain outbound disconnect packets
            for (Peer p : List.of(angelPeer, creativePeer, spectatorPeer, elytraLegitPeer, legitCombatPeer, shopMiningPeer,
                    flyCheat, glideCheat, abilityFlyCheat, boatFlyCheat, fakeElytraCheat, nofallCheat, jesusCheat,
                    timerCheat, wallHitCheat, airPlaceCheat, nukerCheat, chestStealerCheat, supremeOwnerFreecam, supremeFlyCheat)) {
                drain(p);
            }

            // ===== 3. FINAL ASSERTIONS AT t == 250 =====
            if (t >= 250) {
                // Verify ALL legitimate peers have ZERO VL, ZERO disconnect, ZERO ban!
                for (Peer legit : List.of(angelPeer, creativePeer, spectatorPeer, elytraLegitPeer, legitCombatPeer, shopMiningPeer, supremeOwnerFreecam)) {
                    String n = legit.p.getGameProfile().name();
                    ok(legit.disconnectReason == null, "LEGIT FALSE KICK on " + n + ": " + legit.disconnectReason);
                    ok(!s.getPlayerList().getBans().isBanned(legit.p.nameAndId()), "LEGIT FALSE BAN on " + n);
                    ok(ServerCheatGuard.playerTotalVl(legit.p.getUUID()) == 0,
                        "LEGIT FALSE VL on " + n + ": vl=" + ServerCheatGuard.playerTotalVl(legit.p.getUUID()));
                }
                ok(legitZombie.getHealth() < legitZombieInitHp, "Legit forward hit was falsely cancelled!");
                ok(wallZombie.getHealth() == wallZombie.getMaxHealth(), "WallHit through solid stone wall was NOT cancelled!");

                // Verify ALL 12 cheat types were auto-banned with CM-AC-XXXXXX dossiers!
                verifyDossier(s, flyCheat, "MOVE_FLY");
                verifyDossier(s, glideCheat, "MOVE_GLIDE");
                verifyDossier(s, abilityFlyCheat, "BADPACKET_ABILITY_FLY");
                verifyDossier(s, boatFlyCheat, "MOVE_VEHICLE_FLY");
                verifyDossier(s, fakeElytraCheat, "MOVE_ELYTRA_SPOOF");
                verifyDossier(s, nofallCheat, "MOVE_NOFALL");
                verifyDossier(s, jesusCheat, "MOVE_JESUS");
                verifyDossier(s, timerCheat, "MOVE_TIMER");
                verifyDossier(s, wallHitCheat, "COMBAT_WALLHIT");
                verifyDossier(s, airPlaceCheat, "WORLD_AIRPLACE");
                verifyDossier(s, nukerCheat, "WORLD_NUKER");
                verifyDossier(s, chestStealerCheat, "INV_FASTLOOT");

                // Verify Supreme Admin Cheat Fly: KICKED with anticheat alert, NEVER BANNED!
                ok(supremeFlyCheat.disconnectReason != null && supremeFlyCheat.disconnectReason.contains("Сработал античит"),
                    "Supreme Admin cheat fly MUST KICK with anticheat alert: " + supremeFlyCheat.disconnectReason);
                ok(!s.getPlayerList().getBans().isBanned(supremeFlyCheat.p.nameAndId()),
                    "Supreme Admin Alvarez_227 MUST NEVER BE BANNED!");

                WatchlistStore watch=ServerAntiCheat.watchlist();
                for (Peer legit : List.of(angelPeer,creativePeer,spectatorPeer,elytraLegitPeer,legitCombatPeer,shopMiningPeer,supremeOwnerFreecam))
                    ok(!watch.active(legit.p.getUUID()),"legitimate peer watchlisted");
                for (Peer cheat : List.of(flyCheat,glideCheat,abilityFlyCheat,boatFlyCheat,fakeElytraCheat,nofallCheat,jesusCheat,timerCheat,wallHitCheat,airPlaceCheat,nukerCheat,chestStealerCheat,supremeFlyCheat)) {
                    var subject=watch.dossier(cheat.p.getUUID(),System.currentTimeMillis()).getAsJsonObject("watch");
                    ok(subject!=null && subject.get("active").getAsBoolean() && !subject.getAsJsonArray("flags").isEmpty(),"missing trusted server flag");
                    ok(!subject.toString().contains("\"x\"")&&!subject.toString().contains("password"),"private data leaked");
                }
                ok(!watch.active(fakeOwnerFreecam.p.getUUID()),"prelaunch rejected identity attributed to owner");
                var watchStatus=watch.list(System.currentTimeMillis());ok(watchStatus.getAsJsonArray("players").size()==13,"incorrect watch count");
                var http=java.net.http.HttpClient.newHttpClient();
                String base="http://127.0.0.1:"+System.getenv("COPIMINE_AC_APPEAL_PORT")+"/internal/admin/anticheat-watchlist";
                var uri=java.net.URI.create(base);
                var token=System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
                var unauth=http.send(java.net.http.HttpRequest.newBuilder(uri).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
                ok(unauth.statusCode()==401,"bridge exposed without token");
                var list=http.send(java.net.http.HttpRequest.newBuilder(uri).header("Authorization","Bearer "+token).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
                ok(list.statusCode()==200&&com.google.gson.JsonParser.parseString(list.body()).getAsJsonObject().getAsJsonArray("players").size()==13,"bridge list");
                var suspectId=flyCheat.p.getUUID();
                var detail=http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base+"?uuid="+suspectId)).header("Authorization","Bearer "+token).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
                var record=com.google.gson.JsonParser.parseString(detail.body()).getAsJsonObject().getAsJsonObject("watch");
                long rev=record.get("revision").getAsLong();
                ok(detail.statusCode()==200&&record.get("active").getAsBoolean(),"bridge detail");
                String body="{\"uuid\":\""+suspectId+"\",\"revision\":"+rev+"}";
                var clear=http.send(java.net.http.HttpRequest.newBuilder(uri).header("Authorization","Bearer "+token).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).build(),java.net.http.HttpResponse.BodyHandlers.ofString());
                ok(clear.statusCode()==200&&!watch.active(suspectId),"bridge clear");
                var stale=http.send(java.net.http.HttpRequest.newBuilder(uri).header("Authorization","Bearer "+token).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).build(),java.net.http.HttpResponse.BodyHandlers.ofString());
                ok(stale.statusCode()==409,"replay clear not rejected");
                ok(s.getPlayerList().getBans().isBanned(flyCheat.p.nameAndId()),"watch clear changed sanctions");
                System.out.println("WATCHLIST_BRIDGE PASS auth/dossier/list/clear/replay; sanctions unchanged");
                System.out.println("WATCHLIST_NATIVE PASS 7 legit unlisted, 13 authenticated flagged subjects, prelogin rejection unlisted");
                System.out.println("ANTICHEAT_TRIAL_113 PASS legit=7/7(angelWings+creative+spectator+elytra+pvp+shopTools+supremeFreecam) cheatsBanned=12/12(fly+glide+abilFly+boatFly+fakeElytra+nofall+jesus+timer+wallHit+airPlace+nuker+chestStealer) supremeUnbannable=OK supremeCheatKick=OK");
                finished = true;
                s.halt(false);
            }
        } catch (Throwable ex) {
            ex.printStackTrace();
            System.err.println("ANTICHEAT_TRIAL_113 FAIL");
            finished = true;
            s.halt(false);
        }
    }
}
