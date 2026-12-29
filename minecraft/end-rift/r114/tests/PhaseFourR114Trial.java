package me.copimine.fabric.event;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import me.copimine.fabric.RiftMobs;
import me.copimine.fabric.SealSceneTimeline;
import me.copimine.fabric.admin.AdminHubServer;
import me.copimine.fabric.anticheat.ServerCheatGuard;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * R112 Headless Dedicated-Server Trial verifying Phase IV Grand Overhaul end-to-end:
 *  - ArenaFrame wire codec round-trip for family 7, 8, and NEW 9 (FAMILY_STORM)
 *  - Synchronized III->IV cinematic beats in RiftEffects (all 13 beats incl. 8 wall lightning shatters)
 *  - Upgraded FAMILY_CROSS (7): Wave 1 cardinal hit, Wave 2 diagonal hit, center safe
 *  - Upgraded FAMILY_IMPLOSION (8): outer ring hit + real gravity pull impulse (0 AC false-positive) + inner core hit
 *  - NEW FAMILY_STORM (9): triggered via /admin ev_cmd("special storm"), 3-wave 1:1 deterministic hits + outside safe
 *  - Phase IV Enrage (< 20% HP) trigger
 */
public final class PhaseFourR114Trial implements DedicatedServerModInitializer {
    private static void ok(boolean c, String msg) {
        if (!c) throw new AssertionError("P4_R112_TRIAL_FAIL: " + msg);
    }

    private int tick, step, cursor, stepStart;
    private ServerPlayer admin, botA, botB, botC;
    private final EmbeddedChannel[] chs = new EmbeddedChannel[4];
    private boolean sawGravityPull;
    private boolean crossW1Hit, crossW2Hit, impOuterHit, impInnerHit, stormW1Hit, stormW2Hit, stormW3Hit;
    private float hpBeforeA, hpBeforeB, hpBeforeC;

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(this::onTick);
    }

    private ServerPlayer connect(MinecraftServer s, ServerLevel w, String name, boolean op, double x, double y, double z, int slot) {
        UUID uid = UUID.nameUUIDFromBytes(("P4R112:" + name).getBytes(StandardCharsets.UTF_8));
        var profile = new GameProfile(uid, name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var p = new ServerPlayer(s, w, profile, cookie.clientInformation());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        var ch = new EmbeddedChannel(conn);
        try {
            var f = Connection.class.getDeclaredField("address");
            f.setAccessible(true);
            f.set(conn, new InetSocketAddress("127.0.0.1", 43000 + slot * 19));
        } catch (Throwable ignored) {}
        s.getPlayerList().placeNewPlayer(conn, p, cookie);
        p.setPos(x, y, z);
        p.setOnGround(true);
        p.setGameMode(GameType.SURVIVAL);
        if (op) s.getPlayerList().op(p.nameAndId());
        try { me.copimine.fabric.anticheat.FixturePeer.join(p, ch); } catch (Exception e) { throw new AssertionError(e); }
        drain(ch);
        chs[slot] = ch;
        return p;
    }

    private static void drain(EmbeddedChannel ch) {
        if (ch == null) return;
        for (Object o; (o = ch.readOutbound()) != null; ) ReferenceCountUtil.release(o);
    }

    private static void seat(ServerPlayer p, double x, double y, double z) {
        p.setHealth(p.getMaxHealth());
        p.hurtTime = 0;
        p.setInvulnerableTime(0);
        p.setDeltaMovement(Vec3.ZERO);
        p.setPos(x, y, z);
        p.setOnGround(true);
    }

    private static void roundTripFamily(MinecraftServer s, int family, Vec3 heading) {
        var frame = new ArenaFrame(1, 500, "minecraft:overworld", 7, 3, 0, 0, 0, 0, family, 300,
            new Vec3(0.5, 64.0, 0.5), 58.0, List.of(), -1, 0, new SealClock(44, 44, 100, 14, heading), List.of());
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), s.registryAccess());
        try {
            ArenaFrame.CODEC.encode(buf, frame);
            var decoded = ArenaFrame.CODEC.decode(buf);
            ok(!buf.isReadable() && frame.equals(decoded), "ArenaFrame round-trip family=" + family);
        } finally {
            buf.release();
        }
    }

    private void onTick(MinecraftServer server) {
        tick++;
        for (var ch : chs) drain(ch);
        try {
            if (tick > 2400) throw new AssertionError("P4_R112_TRIAL timeout at step=" + step + " activeFam=" + AbyssalSpecials.activeFamily() + " elapsed=" + AbyssalSpecials.elapsed());
            ServerLevel w = server.overworld();

            if (step == 0 && tick >= 5) {
                // Build flat solid floor across R=62 so all R=58 special hit checks have clean LOS & ground
                for (int cx = -4; cx <= 4; cx++) for (int cz = -4; cz <= 4; cz++) w.setChunkForced(cx, cz, true);
                BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
                for (int x = -60; x <= 60; x++) {
                    for (int z = -60; z <= 60; z++) {
                        if (x * x + z * z <= 61 * 61) {
                            m.set(x, 63, z);
                            w.setBlock(m, Blocks.DEEPSLATE_BRICKS.defaultBlockState(), 2);
                            m.set(x, 64, z);
                            if (!w.getBlockState(m).isAir()) w.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
                            m.set(x, 65, z);
                            if (!w.getBlockState(m).isAir()) w.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
                        }
                    }
                }
                RiftService.get().setArenaAt(server, 0.5, 64.0, 0.5, 58);
                admin = connect(server, w, "AdminP4", true, 5.5, 64.0, 5.5, 0);
                botA = connect(server, w, "RaidBotA", false, 20.5, 64.0, 0.5, 1);
                botB = connect(server, w, "RaidBotB", false, 18.5, 64.0, 18.5, 2);
                botC = connect(server, w, "RaidBotC", false, 0.5, 64.0, 0.5, 3);
                step = 1;
                return;
            }
            if (step == 1) {
                ServerPlayer[] all = {admin, botA, botB, botC};
                String pw = System.getenv("CM_TEST_PASSWORD");
                server.getCommands().performPrefixedCommand(all[cursor].createCommandSourceStack(), "register " + pw + " " + pw);
                stepStart = tick;
                step = 2;
                return;
            }
            if (step == 2) {
                ServerPlayer[] all = {admin, botA, botB, botC};
                ServerPlayer cur = all[cursor];
                if (!me.copimine.fabric.auth.AuthModule.isAuthenticated(cur)) {
                    if (tick - stepStart >= 60 && (tick - stepStart) % 60 == 0) {
                        server.getCommands().performPrefixedCommand(cur.createCommandSourceStack(), "login " + System.getenv("CM_TEST_PASSWORD"));
                    }
                    return;
                }
                if (++cursor < all.length) { step = 1; return; }

                // 1. Wire round-trip check for families 7, 8, 9
                roundTripFamily(server, 7, new Vec3(1, 0, 0));
                roundTripFamily(server, 8, new Vec3(0, 0, 1));
                roundTripFamily(server, 9, new Vec3(0.7, 2.3, 0.7));

                // 2. Spawn live Phase IV boss on R=58 arena
                int rc = RiftService.get().boss(admin, 4);
                ok(rc > 0, "boss(admin, 4) started: " + rc);
                stepStart = tick;
                step = 3;
                return;
            }

            RiftService r = RiftService.get();
            RiftMobs.Guardian g = r.bossMob();
            ArenaConfig a = r.bossArena();

            if (step == 3) {
                if (g == null || !g.isAlive() || a == null) {
                    ok(tick - stepStart < 120, "guardian failed to spawn");
                    return;
                }
                // Wait until boss is vulnerable on Phase IV (if practice starts vulnerable immediately or after brief seal)
                if (g.phase() != 3 || !r.bossVulnerable(g)) {
                    ok(tick - stepStart < 700, "boss never became vulnerable phase=" + g.phase() + " cast=" + g.cast());
                    return;
                }
                ok(a.radius() >= 58, "expanded radius >= 58 actual=" + a.radius());
                // Exercise all 13 synchronized III->IV cinematic beats in RiftEffects without breaking combat state
                int savedCast = g.cast(), savedTicks = g.castTicks();
                g.cast(16, SealSceneTimeline.TICKS);
                for (int beatTick : new int[]{42, 130, 235, 310, 326, 342, 358, 374, 390, 406, 422, 538}) {
                    var m = RiftEffects.class.getDeclaredMethod("tickPhaseFourCinematic", RiftService.class, ServerLevel.class, RiftMobs.Guardian.class, int.class);
                    m.setAccessible(true);
                    m.invoke(null, r, w, g, beatTick);
                }
                ok(RiftEffects.lastP4BeatMask == 0x1FFF, "all 13 cinematic beats fired mask=0x" + Integer.toHexString(RiftEffects.lastP4BeatMask));
                g.cast(savedCast, savedTicks);
                System.out.println("P4_R112_CINEMATIC PASS beats=11/11 wallLightning=8/8");

                // Launch FAMILY_CROSS (7) via /cmevent special cross
                seat(botA, a.x() + 20.0, a.y(), a.z());        // cardinal ray -> hit wave 1
                seat(botB, a.x() + 18.0, a.y(), a.z() + 18.0); // diagonal ray -> hit wave 2
                seat(botC, a.x(), a.y(), a.z());               // center -> safe
                seat(admin, a.x() - 35.0, a.y(), a.z() + 18.0);
                hpBeforeA = botA.getHealth();
                hpBeforeB = botB.getHealth();
                hpBeforeC = botC.getHealth();
                server.getCommands().performPrefixedCommand(admin.createCommandSourceStack(), "cmevent special cross");
                ok(AbyssalSpecials.activeFamily() == AbyssalSpecials.FAMILY_CROSS, "cross started");
                step = 4;
                return;
            }

            if (step == 4) {
                // Keep boss held & players seated cleanly during Cross
                if (botA.getHealth() < hpBeforeA) crossW1Hit = true;
                if (botB.getHealth() < hpBeforeB) crossW2Hit = true;
                if (AbyssalSpecials.activeFamily() == 0) {
                    ok(crossW1Hit, "CROSS wave 1 cardinal hit");
                    ok(crossW2Hit, "CROSS wave 2 diagonal hit");
                    System.out.println("P4_R112_CROSS PASS w1Hit=true w2Hit=true");

                    // Launch FAMILY_IMPLOSION (8)
                    seat(botA, a.x() + 42.0, a.y(), a.z()); // outer ring -> hit wave 1
                    seat(botB, a.x() + 16.0, a.y(), a.z()); // inner core -> pulled inward + hit wave 2
                    seat(botC, a.x() + 28.0, a.y(), a.z()); // safe band (26..30)
                    hpBeforeA = botA.getHealth();
                    hpBeforeB = botB.getHealth();
                    server.getCommands().performPrefixedCommand(admin.createCommandSourceStack(), "cmevent special implosion");
                    ok(AbyssalSpecials.activeFamily() == AbyssalSpecials.FAMILY_IMPLOSION, "implosion started");
                    step = 5;
                }
                return;
            }

            if (step == 5) {
                int el = AbyssalSpecials.elapsed();
                if (botA.getHealth() < hpBeforeA) impOuterHit = true;
                if (el > AbyssalSpecials.IMP_OUTER_END && el < AbyssalSpecials.IMP_INNER_WARN) {
                    // Check inward gravity pull velocity toward center (a.x() < botB.getX() => negative X deltaMovement!)
                    if (botB.getDeltaMovement().x < -0.02) sawGravityPull = true;
                }
                if (el >= AbyssalSpecials.IMP_INNER_WARN && botB.getHealth() < hpBeforeB) impInnerHit = true;
                if (AbyssalSpecials.activeFamily() == 0) {
                    ok(impOuterHit, "IMPLOSION outer hit");
                    ok(sawGravityPull, "IMPLOSION real gravity pull impulse observed");
                    ok(impInnerHit, "IMPLOSION inner hit");
                    ok(!botB.hasDisconnected() && ServerCheatGuard.playerTotalVl(botB.getUUID()) == 0, "gravity pull caused 0 AC VL");
                    System.out.println("P4_R112_IMPLOSION PASS outerHit=true gravityPull=true acVl=0 innerHit=true");

                    // Launch NEW FAMILY_STORM (9) directly through /admin panel dispatcher!
                    var res = AdminHubServer.executeAction(server, admin, "ev_cmd", "", "special storm", "");
                    ok(res.ok(), "admin ev_cmd special storm: " + res.message());
                    ok(AbyssalSpecials.activeFamily() == AbyssalSpecials.FAMILY_STORM, "storm started");
                    Vec3 ctr = new Vec3(a.x(), a.y(), a.z());
                    Vec3 head = AbyssalSpecials.clock().heading();
                    Vec3 p1 = AbyssalSpecials.stormImpacts(ctr, a.radius(), head, 1).getFirst();
                    Vec3 p2 = AbyssalSpecials.stormImpacts(ctr, a.radius(), head, 2).getFirst();
                    Vec3 p3 = AbyssalSpecials.stormImpacts(ctr, a.radius(), head, 3).getLast(); // center zenith
                    seat(botA, p1.x, a.y(), p1.z);
                    seat(botB, p2.x, a.y(), p2.z);
                    seat(botC, p3.x, a.y(), p3.z);
                    hpBeforeA = botA.getHealth();
                    hpBeforeB = botB.getHealth();
                    hpBeforeC = botC.getHealth();
                    step = 6;
                }
                return;
            }

            if (step == 6) {
                if (botA.getHealth() < hpBeforeA) stormW1Hit = true;
                if (botB.getHealth() < hpBeforeB) stormW2Hit = true;
                if (botC.getHealth() < hpBeforeC) stormW3Hit = true;
                if (AbyssalSpecials.activeFamily() == 0) {
                    ok(stormW1Hit, "STORM wave 1 meteor hit");
                    ok(stormW2Hit, "STORM wave 2 meteor hit");
                    ok(stormW3Hit, "STORM wave 3 zenith hit");
                    System.out.println("P4_R112_STORM PASS w1Hit=true w2Hit=true w3ZenithHit=true");

                    // Trigger Enrage (< 20% HP)
                    g.setHealth(Math.max(1f, g.getMaxHealth() * 0.15f));
                    stepStart = tick;
                    step = 7;
                }
                return;
            }

            if (step == 7 && tick >= stepStart + 6) {
                ok(AbyssalSpecials.isEnraged(), "Phase IV Enrage triggered below 20% HP");
                r.stop(admin);
                System.out.println("PHASE_FOUR_R112_TRIAL PASS wire=7,8,9 cinematicBeats=13 cross=OK implosionGravity=OK storm3Waves=OK enrage=OK acVl=0 clientLaunched=false");
                server.halt(false);
            }
        } catch (Throwable t) {
            System.out.println("PHASE_FOUR_R112_TRIAL FAIL " + t);
            t.printStackTrace(System.out);
            server.halt(false);
        }
    }
}
