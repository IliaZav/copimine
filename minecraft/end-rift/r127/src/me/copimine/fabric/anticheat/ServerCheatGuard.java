package me.copimine.fabric.anticheat;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * R113 Comprehensive Low-CPU (O(1) per player/packet) Behavioral & Packet Anti-Cheat Engine.
 *
 * Full cheat detection coverage:
 *  - Flight & Aerial: Fly, AirHover, JetPack/Ascend, Glide/SlowFall hack, AirJump/DoubleJump,
 *                     Ability-Fly packet spoof, Elytra+ (NoGlider Spoof / Hover / Extreme Speed),
 *                     Vehicle/BoatFly & VehicleSpeed
 *  - Ground & Fluid:  NoFall / 1-tick GroundSpoof flicker, Jesus / WaterWalk / LavaWalk,
 *                     Spider / WallClimb, HighStep, Extreme SpeedHack, Blink / TP-Burst, NoSlow
 *  - Timing & Packet: Timer / MorePackets, BadPackets (Pitch/NaN/Coords/SelfHit/InvalidSlot/Flood)
 *  - Combat:          Reach, BackHit, Hitbox Expander (Ray-vs-AABB), 3-Ray WallHit,
 *                     MultiAura, Attack Flood CPS, Robotic AutoClicker, MultiAction (Attack-while-Using),
 *                     Packet Criticals
 *  - World & Inv:     Scaffold (AirPlace / FarPlace / Sprint-Pitch Scaffold),
 *                     Nuker / FarBreak (100% immune to CopiMine ShopTools server-side 3x3/Vein/Forest/Farm!),
 *                     ChestStealer / FastLoot
 *
 * Full Zero-FP Legitimate Mobility Immunity (via FlightExemptionTracker):
 *  - Creative & Spectator modes + safe landing grace when switched back to Survival mid-air
 *  - Custom item «Крылья ангела» (copimine:artifact_angel_wings / ShopPowers.flight) + safe descent grace
 *  - Custom items «Печать ангела», «Вечный разгон II», «Лук телепортации», «Камень возвращения», «Контракт могильщика»
 *  - Vanilla Elytra + Fireworks, Riptide, Wind Charge, Slime, Bubble columns, Boats, Shulkers, Low Gravity / Admin Attributes
 *  - Admin Pranks (space_launch, moon_gravity, boing_trampoline, dejavu) & End Rift Boss fights
 *  - Server TPS lag spikes & high latency players
 */
public final class ServerCheatGuard {
    private static final int REACH_BAN_VL = 22;
    private static final int KILLAURA_BAN_VL = 26;
    private static final int FLY_BAN_VL = 24;
    private static final int SPEED_BAN_VL = 24;
    private static final int NOFALL_BAN_VL = 24;
    private static final int WORLD_BAN_VL = 24;
    private static final int PHASE_BAN_VL = 20;
    private static final int BADPACKET_BAN_VL = 12;
    private static final int ABILITY_FLY_BAN_VL = 20;
    private static final int TIMELINE_CAPACITY = 60;
    private static final int MAX_FLAG_LOG = 48;

    public record BehaviorSample(
        int tick, String dimension, double x, double y, double z,
        float yaw, float pitch, double speedBps, double dyBps,
        boolean onGround, int airTicks, int pingMs, int attacks20t, String gameMode
    ) {}

    private static volatile ServerCheatGuard active;
    private static final ThreadLocal<Boolean> INTERNAL_RUBBERBAND = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private final Map<UUID, PlayerState> states = new ConcurrentHashMap<>();
    private final FlightExemptionTracker exemptions = new FlightExemptionTracker();

    public static boolean isInternalRubberband() {
        return Boolean.TRUE.equals(INTERNAL_RUBBERBAND.get());
    }

    public ServerCheatGuard() {
        active = this;
    }

    public FlightExemptionTracker exemptions() {
        return exemptions;
    }

    public static void clearPlayer(UUID id) {
        ServerCheatGuard g = active;
        if (g != null && id != null) g.reset(id);
    }

    public static void grantManualExemption(UUID id, int untilTick) {
        ServerCheatGuard g = active;
        if (g != null && id != null) g.exemptions.grantManualExemption(id, untilTick);
    }

    public static int playerTotalVl(UUID id) {
        ServerCheatGuard g = active;
        if (g == null || id == null) return 0;
        PlayerState st = g.states.get(id);
        return st == null ? 0 : st.totalVl();
    }

    static final class PlayerState {
        Vec3 lastPos;
        Vec3 lastSafeGround;
        Object lastLevel;
        int lastTick = -1;
        int graceUntilTick = 40;
        double prevDy;
        int airTicks;
        double airStartY;
        double recentPeakY;
        double lastDropHeight;
        int lastDropTick = -100;
        double predictedAirDy;
        int hoverTicks;
        int ascendTicks;
        int glideTicks;
        int airJumpCount;
        int speedBurstTicks;
        int noSlowTicks;
        int jesusTicks;
        int spiderTicks;
        int spoofGroundCount;
        int blinkBurstCount;
        int elytraHoverTicks;
        int elytraSpeedTicks;

        // Vehicle tracking (BoatFly / HorseFly)
        Vec3 vehLastPos;
        Vec3 vehSafeGround;
        int vehAirTicks;
        int vehHoverTicks;
        int vehSpeedTicks;

        // Packet rate / Timer / World / Inventory counters
        int moveWindowStartTick = -1;
        int movePacketsInWindow;
        int timerStreak;
        int blatantTimerStreak;
        int fastUseStreak;
        int pktWindowStartTick = -1;
        int totalPktsInWindow;
        int lastBreakTick = -1;
        final Set<Long> sameTickBreaks = new HashSet<>();
        int scaffoldStreak;
        int lastContainerTick = -1;
        int clicksInTick;
        final Deque<Integer> recentContainerClicks = new ArrayDeque<>();

        // Combat tracking
        int lastAttackTick = -1;
        int prevAttackTick = -1;
        final Set<Integer> sameTickTargets = new HashSet<>();
        final Deque<Integer> recentAttacks = new ArrayDeque<>();
        final Deque<Integer> recentAttackIntervals = new ArrayDeque<>(32);
        int lastFloodPenaltyTick = -100;
        int critSpoofCount;

        // R124 Live detection tracking (Silent-Aim, Velocity, Phase, InvMove, FastUse)
        float lastYaw;
        boolean hasLastYaw;
        boolean pendingSnapReturn;
        float snapOriginYaw;
        float snapDeltaDeg;
        int snapTick = -100;
        int silentAimStreak;
        int kbCheckTicks;
        int lastKbArmTick = -100;
        double kbExpectedHoriz;
        double kbMaxObserved;
        int velocityStreak;
        int phaseStreak;
        double lastHoriz;
        int invMoveStreak;
        final Deque<Integer> recentReleaseUse = new ArrayDeque<>();

        // Violation levels
        int reachVl;
        int killauraVl;
        int flyVl;
        int speedVl;
        int nofallVl;
        int worldVl;
        int badPacketVl;
        int abilityFlyVl;
        int phaseVl;
        int velocityVl;
        int aimVl;
        int fastUseVl;

        final Deque<BehaviorSample> timeline = new ArrayDeque<>(TIMELINE_CAPACITY);
        final Deque<String> flagLog = new ArrayDeque<>(MAX_FLAG_LOG);

        int totalVl() {
            return reachVl + killauraVl + flyVl + speedVl + nofallVl + worldVl + badPacketVl + abilityFlyVl
                + phaseVl + velocityVl + aimVl + fastUseVl;
        }

        void resetMovementCounters() {
            airTicks = 0;
            hoverTicks = 0;
            ascendTicks = 0;
            glideTicks = 0;
            airJumpCount = 0;
            speedBurstTicks = 0;
            noSlowTicks = 0;
            jesusTicks = 0;
            spiderTicks = 0;
            spoofGroundCount = 0;
            blinkBurstCount = 0;
            elytraHoverTicks = 0;
            elytraSpeedTicks = 0;
            vehAirTicks = 0;
            vehHoverTicks = 0;
            vehSpeedTicks = 0;
            predictedAirDy = 0.0;
            kbCheckTicks = 0;
            kbExpectedHoriz = 0.0;
            kbMaxObserved = 0.0;
            phaseStreak = 0;
            invMoveStreak = 0;
        }

        void recordFlag(int tick, String code, String detail) {
            if (flagLog.size() >= MAX_FLAG_LOG) flagLog.pollFirst();
            flagLog.addLast("t=" + tick + " [" + code + "] " + detail);
        }

        String summary() {
            return "reach=" + reachVl + " aura=" + killauraVl + " fly=" + flyVl
                + " speed=" + speedVl + " nofall=" + nofallVl + " world=" + worldVl
                + " abilFly=" + abilityFlyVl + " badpkt=" + badPacketVl
                + " phase=" + phaseVl + " vel=" + velocityVl + " aim=" + aimVl + " fastuse=" + fastUseVl;
        }
    }

    public void reset(UUID id) {
        if (id != null) {
            states.remove(id);
            exemptions.reset(id);
        }
    }

    public void grantGrace(UUID id, int untilTick) {
        PlayerState st = states.computeIfAbsent(id, k -> new PlayerState());
        if (untilTick > st.graceUntilTick) st.graceUntilTick = untilTick;
        st.resetMovementCounters();
    }

    public void onGameModeChanged(ServerPlayer p, GameType oldMode, GameType newMode, int tick) {
        if (p == null) return;
        exemptions.onGameModeChanged(p, oldMode, newMode, tick);
        PlayerState st = states.computeIfAbsent(p.getUUID(), k -> new PlayerState());
        st.resetMovementCounters();
        st.lastPos = p.position();
        st.lastSafeGround = p.position();
        st.graceUntilTick = Math.max(st.graceUntilTick, tick + 40);
        // Clear any stray flight VLs accumulated in the tick leading up to an admin mode switch
        st.flyVl = 0;
        st.nofallVl = 0;
        st.abilityFlyVl = 0;
    }

    public void onAbilitiesUpdated(ServerPlayer p, int tick) {
        if (p == null) return;
        exemptions.onAbilitiesUpdated(p, tick);
        PlayerState st = states.computeIfAbsent(p.getUUID(), k -> new PlayerState());
        st.resetMovementCounters();
        if (p.getAbilities().mayfly || FlightExemptionTracker.hasAngelWingsFlight(p.getUUID())) {
            st.flyVl = 0;
            st.nofallVl = 0;
            st.abilityFlyVl = 0;
        }
    }

    public void onServerTeleport(ServerPlayer p, int tick) {
        if (p == null) return;
        exemptions.onServerTeleport(p, tick);
        PlayerState st = states.computeIfAbsent(p.getUUID(), k -> new PlayerState());
        st.lastPos = p.position();
        st.lastSafeGround = p.position();
        st.resetMovementCounters();
        st.graceUntilTick = Math.max(st.graceUntilTick, tick + 45);
        st.moveWindowStartTick = -1;
        st.movePacketsInWindow = 0;
        st.timerStreak = 0;
    }

    public String inspectVl(UUID id) {
        PlayerState st = states.get(id);
        return st == null ? "none" : st.summary();
    }

    public String inspectExemptions(ServerPlayer p, int tick) {
        return exemptions.describeExemptions(p, tick);
    }

    /** R124 Unified Live Risk Score (0..100) blending CopiMine VLs, GrimAC 5m correlation, and Watchlist state. */
    public int computeRiskScore(UUID id, int grimRecent5m, boolean watchlistActive) {
        PlayerState st = id == null ? null : states.get(id);
        int score = 0;
        if (st != null) {
            score += st.reachVl * 4;
            score += st.killauraVl * 4;
            score += st.flyVl * 3;
            score += st.speedVl * 3;
            score += st.nofallVl * 3;
            score += st.worldVl * 3;
            score += st.badPacketVl * 5;
            score += st.abilityFlyVl * 4;
            score += st.phaseVl * 4;
            score += st.velocityVl * 4;
            score += st.aimVl * 4;
            score += st.fastUseVl * 3;
        }
        if (grimRecent5m > 0) {
            score += Math.min(35, grimRecent5m * 3);
        }
        if (watchlistActive) {
            score += 18;
        }
        return Math.max(0, Math.min(100, score));
    }

    public static String riskTier(int score) {
        if (score >= 75) return "CRITICAL";
        if (score >= 45) return "ELEVATED";
        if (score >= 20) return "WATCH";
        return "CLEAN";
    }

    public List<BehaviorSample> snapshotTimeline(UUID id) {
        PlayerState st = states.get(id);
        if (st == null) return List.of();
        synchronized (st.timeline) {
            return new ArrayList<>(st.timeline);
        }
    }

    public List<String> snapshotFlags(UUID id) {
        PlayerState st = states.get(id);
        if (st == null) return List.of();
        synchronized (st.flagLog) {
            return new ArrayList<>(st.flagLog);
        }
    }

    public void recordExternalFlag(UUID id, int tick, String code, String detail) {
        if (id == null) return;
        PlayerState st = states.computeIfAbsent(id, k -> new PlayerState());
        synchronized (st.flagLog) {
            st.recordFlag(tick, code, detail);
        }
    }

    public void clearAll() {
        states.clear();
        exemptions.clearAll();
    }

    private static boolean skipOp(MinecraftServer server, ServerPlayer player, AntiCheatConfig cfg) {
        // Supreme Admins deliberately run through behavioral cheat detection (kick-only, NEVER ban!) for live testing.
        if (SupremeAdmins.isSupreme(player)) return false;
        return ServerAntiCheat.isOpExempt(server, player, cfg);
    }

    private static boolean trackPacketFlood(PlayerState st, int tick, ServerPlayer player, ServerAntiCheat.PenaltySink sink) {
        if (st.pktWindowStartTick < 0 || tick - st.pktWindowStartTick >= 20) {
            st.pktWindowStartTick = tick;
            st.totalPktsInWindow = 0;
        }
        st.totalPktsInWindow++;
        if (st.totalPktsInWindow > 190) {
            st.badPacketVl += 6;
            st.totalPktsInWindow = 100;
            String det = "pkts20t>190 vl=" + st.badPacketVl;
            synchronized (st.flagLog) { st.recordFlag(tick, "BADPACKET_FLOOD", det); }
            sink.onViolation(player, "BADPACKET_FLOOD", det);
            if (st.badPacketVl >= BADPACKET_BAN_VL) {
                sink.onAutoBan(player, "BADPACKET_FLOOD", "Пакетный флуд / крашер (PacketFlood)");
            }
            return true;
        }
        return false;
    }

    // ==================== PACKET-LEVEL HOOKS ====================

    /** Intercepts ServerboundPlayerAbilitiesPacket: blocks & flags Ability-Fly spoofing while protecting Creative/Spectator/Angel Wings. */
    public InteractionResult onPlayerAbilities(
            MinecraftServer server, ServerPlayer player, boolean clientWantsFlying,
            AntiCheatConfig cfg, ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled || player == null) return InteractionResult.PASS;
        if (skipOp(server, player, cfg)) return InteractionResult.PASS;
        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());
        if (trackPacketFlood(st, tick, player, sink)) return InteractionResult.FAIL;

        if (clientWantsFlying && !exemptions.tolerateAbilityFlyPacket(player, tick)) {
            st.abilityFlyVl += 10;
            String det = "spoofFlying=true mayfly=false mode=" + player.gameMode.getGameModeForPlayer().getName()
                + " vl=" + st.abilityFlyVl;
            synchronized (st.flagLog) { st.recordFlag(tick, "BADPACKET_ABILITY_FLY", det); }
            sink.onViolation(player, "BADPACKET_ABILITY_FLY", det);
            // Force-resync authoritative server abilities (mayfly=false, flying=false)
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
            if (st.abilityFlyVl >= ABILITY_FLY_BAN_VL) {
                sink.onAutoBan(player, "BADPACKET_ABILITY_FLY", "Чит на полёт (Ability Fly Spoof)");
            }
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    /** Intercepts ServerboundMovePlayerPacket: Timer / MorePackets + NaN/Infinity/Invalid Pitch/Coords. */
    public InteractionResult onMovePlayer(
            MinecraftServer server, ServerPlayer player,
            double x, double y, double z, float xRot, boolean hasPos, boolean hasRot,
            AntiCheatConfig cfg, ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled || player == null) return InteractionResult.PASS;
        if (skipOp(server, player, cfg)) return InteractionResult.PASS;
        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());
        if (trackPacketFlood(st, tick, player, sink)) return InteractionResult.FAIL;

        // 1. Immediate BadPackets validation (impossible pitch or non-finite / out-of-world coords)
        if ((hasRot && (!Float.isFinite(xRot) || Math.abs(xRot) > 90.05f))
                || (hasPos && (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                    || Math.abs(x) > 3.0e7 || Math.abs(z) > 3.0e7 || Math.abs(y) > 3.0e7))) {
            st.badPacketVl += 6;
            String det = String.format(Locale.ROOT, "badMove rot=%.2f pos=(%.1f,%.1f,%.1f) vl=%d", xRot, x, y, z, st.badPacketVl);
            synchronized (st.flagLog) { st.recordFlag(tick, "BADPACKET_MOVE", det); }
            sink.onViolation(player, "BADPACKET_MOVE", det);
            if (st.badPacketVl >= BADPACKET_BAN_VL) {
                sink.onAutoBan(player, "BADPACKET_MOVE", "Некорректные пакеты движения (BadPackets / Crash)");
            }
            return InteractionResult.FAIL;
        }

        // 2. Timer / MorePackets leaky-window check (vanilla sends 20 move packets / 20 ticks = 40 / 40 ticks)
        if (exemptions.isFlightAuthorized(player, tick) || tick < st.graceUntilTick
                || FlightExemptionTracker.isServerLagging(server)) {
            st.moveWindowStartTick = -1;
            st.movePacketsInWindow = 0;
            st.timerStreak = 0;
            return InteractionResult.PASS;
        }
        int ping = player.connection == null ? 0 : player.connection.latency();
        if (ping > 200) {
            st.moveWindowStartTick = -1;
            st.movePacketsInWindow = 0;
            st.timerStreak = 0;
            st.blatantTimerStreak = 0;
            return InteractionResult.PASS;
        }
        if (st.moveWindowStartTick < 0) {
            st.moveWindowStartTick = tick;
            st.movePacketsInWindow = 0;
        }
        st.movePacketsInWindow++;
        int span = tick - st.moveWindowStartTick;
        if (span >= 20) {
            // R127 Low-FP Timer: TCP WiFi hiccups can burst ~30 packets in one window.
            // Require >= 60/20t (3.0x) across 2 windows OR > 34/20t (1.7x) across 3 consecutive windows!
            double rate = st.movePacketsInWindow * 20.0 / Math.max(1, span);
            if (rate > 60.0) {
                st.blatantTimerStreak++;
                if (st.blatantTimerStreak >= 2) {
                    st.speedVl += 14;
                    st.blatantTimerStreak = 0;
                    st.timerStreak = 0;
                    String det = String.format(Locale.ROOT, "moveRate=%.1f/20t blatant ping=%d vl=%d", rate, ping, st.speedVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_TIMER", det); }
                    sink.onViolation(player, "MOVE_TIMER", det);
                    if (st.speedVl >= SPEED_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_TIMER", "Ускорение тиков клиента (Timer / MorePackets)");
                    }
                }
            } else if (rate > 34.0) {
                st.blatantTimerStreak = 0;
                st.timerStreak++;
                if (st.timerStreak >= 3) {
                    st.speedVl += 9;
                    st.timerStreak = 0;
                    String det = String.format(Locale.ROOT, "moveRate=%.1f/20t ping=%d vl=%d", rate, ping, st.speedVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_TIMER", det); }
                    sink.onViolation(player, "MOVE_TIMER", det);
                    if (st.speedVl >= SPEED_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_TIMER", "Ускорение тиков клиента (Timer / MorePackets)");
                    }
                }
            } else {
                st.blatantTimerStreak = 0;
                st.timerStreak = Math.max(0, st.timerStreak - 1);
            }
            st.moveWindowStartTick = tick;
            st.movePacketsInWindow = 0;
        }
        return InteractionResult.PASS;
    }

    /** Intercepts ServerboundMoveVehiclePacket: NaN/out-of-bounds coords validation. */
    public InteractionResult onMoveVehicle(
            MinecraftServer server, ServerPlayer player, Vec3 to,
            AntiCheatConfig cfg, ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled || player == null || to == null) return InteractionResult.PASS;
        if (skipOp(server, player, cfg)) return InteractionResult.PASS;
        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());
        if (trackPacketFlood(st, tick, player, sink)) return InteractionResult.FAIL;

        if (!Double.isFinite(to.x) || !Double.isFinite(to.y) || !Double.isFinite(to.z)
                || Math.abs(to.x) > 3.0e7 || Math.abs(to.z) > 3.0e7 || Math.abs(to.y) > 3.0e7) {
            st.badPacketVl += 6;
            String det = "badVehicleCoords vl=" + st.badPacketVl;
            synchronized (st.flagLog) { st.recordFlag(tick, "BADPACKET_VEHICLE", det); }
            sink.onViolation(player, "BADPACKET_VEHICLE", det);
            if (st.badPacketVl >= BADPACKET_BAN_VL) {
                sink.onAutoBan(player, "BADPACKET_VEHICLE", "Некорректные пакеты транспорта (BoatCrash / BadPackets)");
            }
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    /** Intercepts ServerboundUseItemOnPacket: FarPlace, AirPlace, and Sprint-Scaffold. */
    public InteractionResult onUseItemOn(
            MinecraftServer server, ServerPlayer player, ItemStack held, BlockHitResult hit,
            AntiCheatConfig cfg, ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled || player == null || hit == null) return InteractionResult.PASS;
        if (exemptions.isFlightAuthorized(player, server.getTickCount()) || skipOp(server, player, cfg)) return InteractionResult.PASS;
        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());
        if (trackPacketFlood(st, tick, player, sink)) return InteractionResult.FAIL;

        BlockPos clicked = hit.getBlockPos();
        if (clicked == null) return InteractionResult.PASS;
        ServerLevel level = player.level();
        if (!level.hasChunkAt(clicked)) return InteractionResult.PASS;

        // 1. FarPlace / FarInteract
        double blockRange = 4.5;
        try {
            blockRange = Math.max(blockRange, player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE));
        } catch (Throwable ignored) {
        }
        int ping = player.connection == null ? 0 : player.connection.latency();
        double maxDist = blockRange + 1.85 + Math.min(1.2, ping / 320.0);
        double dist = Math.sqrt(player.getEyePosition().distanceToSqr(Vec3.atCenterOf(clicked)));
        if (dist > maxDist) {
            st.worldVl += 6;
            String det = String.format(Locale.ROOT, "farPlace=%.2f max=%.2f vl=%d", dist, maxDist, st.worldVl);
            synchronized (st.flagLog) { st.recordFlag(tick, "WORLD_FARPLACE", det); }
            sink.onViolation(player, "WORLD_FARPLACE", det);
            if (st.worldVl >= WORLD_BAN_VL) {
                sink.onAutoBan(player, "WORLD_FARPLACE", "Чит на дальность взаимодействия (FarPlace / Reach)");
            }
            return InteractionResult.FAIL;
        }

        // Only run Scaffold / AirPlace heuristics when actively placing a block
        if (held == null || held.isEmpty() || !(held.getItem() instanceof BlockItem)) {
            return InteractionResult.PASS;
        }

        // 2. AirPlace: attempting to place a block against pure AIR with zero solid/fluid neighbor around target
        BlockState clickedState = level.getBlockState(clicked);
        if (clickedState.isAir() && clickedState.getFluidState().isEmpty()) {
            BlockPos placed = clicked.relative(hit.getDirection());
            boolean hasAnyAnchor = false;
            for (Direction dir : Direction.values()) {
                BlockState nb = level.getBlockState(placed.relative(dir));
                if (!nb.isAir() || !nb.getFluidState().isEmpty()) {
                    hasAnyAnchor = true;
                    break;
                }
            }
            if (!hasAnyAnchor) {
                st.worldVl += 6;
                String det = "airPlace pos=" + clicked.toShortString() + " vl=" + st.worldVl;
                synchronized (st.flagLog) { st.recordFlag(tick, "WORLD_AIRPLACE", det); }
                sink.onViolation(player, "WORLD_AIRPLACE", det);
                if (st.worldVl >= WORLD_BAN_VL) {
                    sink.onAutoBan(player, "WORLD_AIRPLACE", "Чит на строительство в воздухе (AirPlace / Scaffold)");
                }
                return InteractionResult.FAIL;
            }
        }

        // 3. Impossible Sprint-Scaffold: placing blocks directly beneath feet while sprinting fast & looking straight ahead/up (pitch < 18°)
        BlockPos placed = clicked.relative(hit.getDirection());
        BlockPos underFeet = BlockPos.containing(player.getX(), player.getY() - 0.5, player.getZ());
        if (placed.getY() == underFeet.getY()
                && Math.abs(placed.getX() - underFeet.getX()) <= 1
                && Math.abs(placed.getZ() - underFeet.getZ()) <= 1
                && player.isSprinting() && player.getXRot() < 18.0f) {
            st.scaffoldStreak++;
            if (st.scaffoldStreak >= 8) {
                st.worldVl += 6;
                st.scaffoldStreak = 0;
                String det = String.format(Locale.ROOT, "scaffoldPitch=%.1f vl=%d", player.getXRot(), st.worldVl);
                synchronized (st.flagLog) { st.recordFlag(tick, "WORLD_SCAFFOLD", det); }
                sink.onViolation(player, "WORLD_SCAFFOLD", det);
                if (st.worldVl >= WORLD_BAN_VL) {
                    sink.onAutoBan(player, "WORLD_SCAFFOLD", "Чит на автостроительство (Scaffold)");
                }
                return InteractionResult.FAIL;
            }
        } else {
            st.scaffoldStreak = Math.max(0, st.scaffoldStreak - 1);
        }

        return InteractionResult.PASS;
    }

    /**
     * Intercepts ServerboundPlayerActionPacket: FarBreak & Nuker (multi-hard-block break in 1 tick).
     * 100% immune to CopiMine ShopTools (3x3 WIDE / VEIN / FOREST / FARM) because ShopTools runs
     * server-side via gameMode.destroyBlock() without sending client PlayerAction packets!
     */
    public InteractionResult onPlayerAction(
            MinecraftServer server, ServerPlayer player, BlockPos pos, boolean isBreakAction,
            AntiCheatConfig cfg, ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled || player == null) return InteractionResult.PASS;
        if (exemptions.isFlightAuthorized(player, server.getTickCount()) || skipOp(server, player, cfg)) return InteractionResult.PASS;
        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());
        if (trackPacketFlood(st, tick, player, sink)) return InteractionResult.FAIL;

        if (!isBreakAction || pos == null) return InteractionResult.PASS;
        ServerLevel level = player.level();
        if (!level.hasChunkAt(pos)) return InteractionResult.PASS;

        // 1. FarBreak
        double blockRange = 4.5;
        try {
            blockRange = Math.max(blockRange, player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE));
        } catch (Throwable ignored) {
        }
        int ping = player.connection == null ? 0 : player.connection.latency();
        double maxDist = blockRange + 1.9 + Math.min(1.2, ping / 320.0);
        double dist = Math.sqrt(player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)));
        if (dist > maxDist) {
            st.worldVl += 6;
            String det = String.format(Locale.ROOT, "farBreak=%.2f max=%.2f vl=%d", dist, maxDist, st.worldVl);
            synchronized (st.flagLog) { st.recordFlag(tick, "WORLD_FARBREAK", det); }
            sink.onViolation(player, "WORLD_FARBREAK", det);
            if (st.worldVl >= WORLD_BAN_VL) {
                sink.onAutoBan(player, "WORLD_FARBREAK", "Чит на дальность копания (FarBreak / Nuker)");
            }
            return InteractionResult.FAIL;
        }

        // 2. Nuker: >= 4 distinct non-instamine hard blocks (destroySpeed >= 1.5) broken via client packets in exact same tick
        //    Exempts legitimate Haste II + Efficiency V instamining & server lag bursts!
        BlockState state = level.getBlockState(pos);
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness >= 1.5f && ping <= 200 && !FlightExemptionTracker.isServerLagging(server)
                && !FlightExemptionTracker.hasLegitInstamine(player, level, pos)) {
            if (st.lastBreakTick != tick) {
                st.lastBreakTick = tick;
                st.sameTickBreaks.clear();
            }
            st.sameTickBreaks.add(pos.asLong());
            if (st.sameTickBreaks.size() >= 4) {
                st.worldVl += 8;
                String det = "nukerSameTick=" + st.sameTickBreaks.size() + " hardness=" + hardness + " vl=" + st.worldVl;
                synchronized (st.flagLog) { st.recordFlag(tick, "WORLD_NUKER", det); }
                sink.onViolation(player, "WORLD_NUKER", det);
                if (st.worldVl >= WORLD_BAN_VL) {
                    sink.onAutoBan(player, "WORLD_NUKER", "Чит на массовое ломание блоков (Nuker / FastBreak)");
                }
                return InteractionResult.FAIL;
            }
        }
        return InteractionResult.PASS;
    }

    /** R124 Intercepts ServerboundPlayerActionPacket RELEASE_USE_ITEM: catches FastBow / FastUse bursts. */
    public InteractionResult onReleaseUseItem(
            MinecraftServer server, ServerPlayer player,
            AntiCheatConfig cfg, ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled || player == null) return InteractionResult.PASS;
        if (player.isCreative() || player.isSpectator() || skipOp(server, player, cfg)) return InteractionResult.PASS;
        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());
        if (trackPacketFlood(st, tick, player, sink)) return InteractionResult.FAIL;

        int ping = player.connection == null ? 0 : player.connection.latency();
        if (ping > 200 || FlightExemptionTracker.isServerLagging(server)) return InteractionResult.PASS;
        st.recentReleaseUse.addLast(tick);
        while (!st.recentReleaseUse.isEmpty() && tick - st.recentReleaseUse.peekFirst() > 20) {
            st.recentReleaseUse.pollFirst();
        }
        // R127 Low-FP FastUse: flag blatant impossible single-tick burst (>=10 in 1 tick / 50ms) OR >15/20t across 2 windows;
        // cancels + Watchlist alert, auto-bans ONLY on sustained abuse (fastUseVl >= 24) so lag spikes never auto-ban!
        int sameTick = 0;
        for (int ts : st.recentReleaseUse) {
            if (ts == tick) sameTick++;
        }
        if (sameTick >= 10) {
            st.fastUseVl += 6;
            st.recentReleaseUse.clear();
            String det = "releasesInTick=" + sameTick + " fastUseVl=" + st.fastUseVl;
            synchronized (st.flagLog) { st.recordFlag(tick, "PLAYER_FASTUSE", det); }
            sink.onViolation(player, "PLAYER_FASTUSE", det);
            if (st.fastUseVl >= 24) {
                sink.onAutoBan(player, "PLAYER_FASTUSE", "Чит ускорения использования предметов (FastBow / FastUse)");
            }
            return InteractionResult.FAIL;
        }
        if (st.recentReleaseUse.size() > 15) {
            st.fastUseStreak++;
            st.recentReleaseUse.clear();
            if (st.fastUseStreak >= 2) {
                st.fastUseVl += 6;
                st.fastUseStreak = 0;
                String det = "releases20t>15 fastUseVl=" + st.fastUseVl;
                synchronized (st.flagLog) { st.recordFlag(tick, "PLAYER_FASTUSE", det); }
                sink.onViolation(player, "PLAYER_FASTUSE", det);
                if (st.fastUseVl >= 24) {
                    sink.onAutoBan(player, "PLAYER_FASTUSE", "Чит ускорения использования предметов (FastBow / FastUse)");
                }
                return InteractionResult.FAIL;
            }
        }
        return InteractionResult.PASS;
    }

    /** Intercepts ServerboundContainerClickPacket: ChestStealer / FastLoot / AutoArmor burst + InvMove / GuiMove. */
    public InteractionResult onContainerClick(
            MinecraftServer server, ServerPlayer player,
            AntiCheatConfig cfg, ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled || player == null) return InteractionResult.PASS;
        if (player.isCreative() || player.isSpectator() || skipOp(server, player, cfg)) return InteractionResult.PASS;
        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());
        if (trackPacketFlood(st, tick, player, sink)) return InteractionResult.FAIL;

        // 1. R127 Low-FP InvMove / GuiMove: exclude sprint-coasting momentum, knockback, high ping & server lag!
        //    Cancels container click + alerts Watchlist/admins without triggering brittle standalone auto-bans.
        int ping = player.connection == null ? 0 : player.connection.latency();
        if (tick >= st.graceUntilTick && ping <= 200 && !FlightExemptionTracker.isServerLagging(server)
                && player.hurtTime == 0 && !exemptions.isHorizontalMovementExempt(player, tick)
                && !player.isInWater() && !player.isInLava() && !player.isPassenger()
                && player.onGround() && !onSlipperyBlock(player.level(), player.position())
                && st.lastTick >= tick - 2 && st.lastHoriz > 0.30) {
            st.invMoveStreak++;
            if (st.invMoveStreak >= 6) {
                st.worldVl += 4;
                st.invMoveStreak = 0;
                String det = String.format(Locale.ROOT, "invSpeed=%.2f vl=%d (watchlist)", st.lastHoriz, st.worldVl);
                synchronized (st.flagLog) { st.recordFlag(tick, "INV_MOVE", det); }
                sink.onViolation(player, "INV_MOVE", det);
                return InteractionResult.FAIL;
            }
        } else if (st.lastHoriz < 0.12) {
            st.invMoveStreak = Math.max(0, st.invMoveStreak - 1);
        }

        if (st.lastContainerTick != tick) {
            st.lastContainerTick = tick;
            st.clicksInTick = 0;
        }
        st.clicksInTick++;
        st.recentContainerClicks.addLast(tick);
        while (!st.recentContainerClicks.isEmpty() && tick - st.recentContainerClicks.peekFirst() > 10) {
            st.recentContainerClicks.pollFirst();
        }
        if (st.clicksInTick > 14 || st.recentContainerClicks.size() > 48) {
            st.worldVl += 8;
            st.clicksInTick = 0;
            st.recentContainerClicks.clear();
            String det = "chestStealerBurst vl=" + st.worldVl;
            synchronized (st.flagLog) { st.recordFlag(tick, "INV_FASTLOOT", det); }
            sink.onViolation(player, "INV_FASTLOOT", det);
            if (st.worldVl >= WORLD_BAN_VL) {
                sink.onAutoBan(player, "INV_FASTLOOT", "Чит на инвентарь (ChestStealer / FastLoot)");
            }
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    /** Intercepts ServerboundSetCarriedItemPacket: impossible hotbar slot index (<0 or >8). */
    public InteractionResult onSetCarriedItem(
            MinecraftServer server, ServerPlayer player, int slot,
            AntiCheatConfig cfg, ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled || player == null) return InteractionResult.PASS;
        if (skipOp(server, player, cfg)) return InteractionResult.PASS;
        if (slot < 0 || slot > 8) {
            int tick = server.getTickCount();
            PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());
            st.badPacketVl += 6;
            String det = "invalidSlot=" + slot + " vl=" + st.badPacketVl;
            synchronized (st.flagLog) { st.recordFlag(tick, "BADPACKET_SLOT", det); }
            sink.onViolation(player, "BADPACKET_SLOT", det);
            if (st.badPacketVl >= BADPACKET_BAN_VL) {
                sink.onAutoBan(player, "BADPACKET_SLOT", "Некорректные пакеты слота (BadPackets)");
            }
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    // ==================== COMBAT CHECKS ====================

    public InteractionResult onAttack(
            MinecraftServer server,
            ServerPlayer player,
            Entity target,
            AntiCheatConfig cfg,
            ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled) return InteractionResult.PASS;
        if (player == null || target == null) return InteractionResult.PASS;
        if (player.isCreative() || player.isSpectator() || !player.isAlive() || player.isSleeping()) return InteractionResult.PASS;
        if (skipOp(server, player, cfg)) return InteractionResult.PASS;

        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());

        // 0. Impossible self-attack
        if (target == player || target.getId() == player.getId()) {
            st.badPacketVl += 6;
            String det = "self-attack vl=" + st.badPacketVl;
            synchronized (st.flagLog) { st.recordFlag(tick, "BADPACKET_SELF_HIT", det); }
            sink.onViolation(player, "BADPACKET_SELF_HIT", det);
            if (st.badPacketVl >= BADPACKET_BAN_VL) {
                sink.onAutoBan(player, "BADPACKET_SELF_HIT", "Читерские пакеты (Self-Hit BadPackets)");
            }
            return InteractionResult.FAIL;
        }

        if (!(target instanceof LivingEntity)) return InteractionResult.PASS;

        // 1. MultiAction: attacking while actively eating/drinking/blocking/drawing bow for >= 6 ticks (vanilla impossible!)
        if (player.isUsingItem() && player.getTicksUsingItem() >= 6) {
            st.killauraVl += 6;
            String det = "attackWhileUsing ticks=" + player.getTicksUsingItem() + " vl=" + st.killauraVl;
            synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_MULTIACTION", det); }
            sink.onViolation(player, "COMBAT_MULTIACTION", det);
            if (st.killauraVl >= KILLAURA_BAN_VL) {
                sink.onAutoBan(player, "COMBAT_MULTIACTION", "Боевой чит (KillAura / MultiAction)");
            }
            return InteractionResult.FAIL;
        }

        // 2. Multi-Aura: >= 3 distinct living targets in the exact same tick
        if (st.lastAttackTick != tick) {
            if (st.prevAttackTick >= 0) {
                int delta = tick - st.prevAttackTick;
                if (delta > 0 && delta <= 6) {
                    if (st.recentAttackIntervals.size() >= 28) st.recentAttackIntervals.pollFirst();
                    st.recentAttackIntervals.addLast(delta);
                } else if (delta > 20) {
                    st.recentAttackIntervals.clear();
                }
            }
            st.prevAttackTick = tick;
            st.lastAttackTick = tick;
            st.sameTickTargets.clear();
        }
        st.sameTickTargets.add(target.getId());
        if (st.sameTickTargets.size() >= 3) {
            st.killauraVl += 8;
            String det = "killauraVl=" + st.killauraVl + " targets=" + st.sameTickTargets.size();
            synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_MULTIAURA", det); }
            sink.onViolation(player, "COMBAT_MULTIAURA", det);
            if (st.killauraVl >= KILLAURA_BAN_VL) {
                sink.onAutoBan(player, "COMBAT_MULTIAURA", "Боевой чит (MultiAura / KillAura)");
            }
            return InteractionResult.FAIL;
        }

        // 3. Attack Flood (> 22 attacks in rolling 20 ticks) + Robotic AutoClicker (26+ rapid clicks with zero variance)
        st.recentAttacks.addLast(tick);
        while (!st.recentAttacks.isEmpty() && tick - st.recentAttacks.peekFirst() > 20) {
            st.recentAttacks.pollFirst();
        }
        if (st.recentAttacks.size() > 22 && tick - st.lastFloodPenaltyTick >= 10) {
            st.lastFloodPenaltyTick = tick;
            st.killauraVl += 6;
            String det = "killauraVl=" + st.killauraVl + " hits20t=" + st.recentAttacks.size();
            synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_CPS", det); }
            sink.onViolation(player, "COMBAT_CPS", det);
            if (st.killauraVl >= KILLAURA_BAN_VL) {
                sink.onAutoBan(player, "COMBAT_CPS", "Боевой чит (KillAura / AutoClicker Flood)");
            }
            return InteractionResult.FAIL;
        }
        if (st.recentAttackIntervals.size() >= 26 && st.recentAttacks.size() >= 11 && tick - st.lastFloodPenaltyTick >= 20) {
            int first = st.recentAttackIntervals.peekFirst();
            int same = 0;
            for (int iv : st.recentAttackIntervals) if (iv == first) same++;
            if (first <= 2 && same >= st.recentAttackIntervals.size()) {
                st.lastFloodPenaltyTick = tick;
                st.recentAttackIntervals.clear();
                st.killauraVl += 6;
                String det = "roboticClicker interval=" + first + "t vl=" + st.killauraVl;
                synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_AUTOCLICK", det); }
                sink.onViolation(player, "COMBAT_AUTOCLICK", det);
                if (st.killauraVl >= KILLAURA_BAN_VL) {
                    sink.onAutoBan(player, "COMBAT_AUTOCLICK", "Боевой чит (AutoClicker / Macro)");
                }
                return InteractionResult.FAIL;
            }
        }

        // 4. Reach check (respects Attributes.ENTITY_INTERACTION_RANGE + latency)
        Vec3 eye = player.getEyePosition();
        AABB box = target.getBoundingBox();
        double cx = clamp(eye.x, box.minX, box.maxX);
        double cy = clamp(eye.y, box.minY, box.maxY);
        double cz = clamp(eye.z, box.minZ, box.maxZ);
        double dist = Math.sqrt(eye.distanceToSqr(cx, cy, cz));

        double baseRange = 3.0;
        try {
            baseRange = Math.max(baseRange, player.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE));
        } catch (Throwable ignored) {
        }
        int latencyMs = Math.max(0, player.connection == null ? 0 : player.connection.latency());
        double latencyBuffer = Math.min(1.40, latencyMs / 300.0);
        double motionBuffer = Math.min(0.65, player.getDeltaMovement().horizontalDistance() * 1.4
            + target.getDeltaMovement().horizontalDistance() * 1.4);
        double maxReach = baseRange + 1.55 + latencyBuffer + motionBuffer;
        if (dist > maxReach) {
            st.reachVl += 5;
            String det = String.format(Locale.ROOT, "dist=%.2f max=%.2f vl=%d", dist, maxReach, st.reachVl);
            synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_REACH", det); }
            sink.onViolation(player, "COMBAT_REACH", det);
            if (st.reachVl >= REACH_BAN_VL) {
                sink.onAutoBan(player, "COMBAT_REACH", "Читы на дистанцию удара (Reach)");
            }
            return InteractionResult.FAIL;
        }

        // 5. Back-Hit KillAura & Hitbox Expander (Ray-vs-Inflated-AABB)
        if (dist > 1.55 && tick >= st.graceUntilTick) {
            Vec3 toTarget = box.getCenter().subtract(eye);
            double len = toTarget.length();
            Vec3 look = player.getLookAngle();
            double lookLen = look.length();
            if (len > 1e-4 && lookLen > 1e-4) {
                double dot = look.dot(toTarget) / (lookLen * len);
                if (dot < -0.25) {
                    st.killauraVl += 6;
                    String det = String.format(Locale.ROOT, "dot=%.2f dist=%.2f vl=%d", dot, dist, st.killauraVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_BACKHIT", det); }
                    sink.onViolation(player, "COMBAT_BACKHIT", det);
                    if (st.killauraVl >= KILLAURA_BAN_VL) {
                        sink.onAutoBan(player, "COMBAT_BACKHIT", "Боевой чит (KillAura / BackHit)");
                    }
                    return InteractionResult.FAIL;
                }
                if (dist > 2.05 && latencyMs < 200) {
                    double pad = 0.80 + Math.min(0.50, latencyMs / 400.0) + target.getDeltaMovement().horizontalDistance() * 1.8;
                    AABB inflated = box.inflate(pad);
                    Vec3 rayEnd = eye.add(look.normalize().scale(maxReach + 1.0));
                    if (!inflated.contains(eye) && inflated.clip(eye, rayEnd).isEmpty()) {
                        st.killauraVl += 5;
                        String det = String.format(Locale.ROOT, "hitboxMiss dot=%.2f dist=%.2f vl=%d", dot, dist, st.killauraVl);
                        synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_HITBOX", det); }
                        sink.onViolation(player, "COMBAT_HITBOX", det);
                        if (st.killauraVl >= KILLAURA_BAN_VL) {
                            sink.onAutoBan(player, "COMBAT_HITBOX", "Боевой чит (Hitbox / Silent KillAura)");
                        }
                        return InteractionResult.FAIL;
                    }
                }
            }
        }

        // 6. 3-Ray Through-Wall KillAura check (eyes + torso + knees must ALL be blocked by full solid opaque cubes)
        if (dist > 1.6 && tick >= st.graceUntilTick) {
            ServerLevel level = player.level();
            if (isFullyBlockedBySolidWall(level, player, eye, target)) {
                st.killauraVl += 6;
                String det = String.format(Locale.ROOT, "wallHit dist=%.2f vl=%d", dist, st.killauraVl);
                synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_WALLHIT", det); }
                sink.onViolation(player, "COMBAT_WALLHIT", det);
                if (st.killauraVl >= KILLAURA_BAN_VL) {
                    sink.onAutoBan(player, "COMBAT_WALLHIT", "Удар сквозь стены (WallHit / KillAura)");
                }
                return InteractionResult.FAIL;
            }
        }

        // 7. Packet Criticals (repeated micro-hop dy in (0.002..0.11) on flat solid floor right on attack tick)
        if (st.lastPos != null && !player.onGround() && !player.isInWater() && !player.onClimbable()
                && !exemptions.isVerticalMovementExempt(player, tick, st.prevDy)) {
            double curDy = player.getY() - st.lastPos.y;
            if (curDy > 0.002 && curDy < 0.11 && isFlatSolidFloorDirectlyBelow(player.level(), player.position())) {
                st.critSpoofCount++;
                if (st.critSpoofCount >= 5) {
                    st.killauraVl += 6;
                    st.critSpoofCount = 0;
                    String det = String.format(Locale.ROOT, "packetCrits dy=%.4f vl=%d", curDy, st.killauraVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_CRITS", det); }
                    sink.onViolation(player, "COMBAT_CRITS", det);
                    if (st.killauraVl >= KILLAURA_BAN_VL) {
                        sink.onAutoBan(player, "COMBAT_CRITS", "Боевой чит (Packet Criticals)");
                    }
                    return InteractionResult.FAIL;
                }
            } else if (curDy >= 0.25 || player.onGround()) {
                st.critSpoofCount = Math.max(0, st.critSpoofCount - 1);
            }
        }

        // 8. R124 MaceKill / Mace Fall-Distance Spoof (blocks 1-shot fake-fall exploits; tracks unconditional recentPeakY
        //    + 4-tick landing grace so Wind Charges, Elytra dives, and landing-tick Mace smashes NEVER false-flag!)
        if (player.getMainHandItem().is(Items.MACE) && tick >= st.graceUntilTick
                && !exemptions.isVerticalMovementExempt(player, tick, st.prevDy)) {
            double reportedFall = player.fallDistance;
            double airDrop = st.airTicks > 0 ? Math.max(0.0, st.recentPeakY - player.getY()) : 0.0;
            double landingDrop = (tick - st.lastDropTick <= 4) ? st.lastDropHeight : 0.0;
            double actualDrop = Math.max(airDrop, landingDrop);
            if (reportedFall > 4.5 && reportedFall > actualDrop + 3.5) {
                player.fallDistance = actualDrop;
                st.killauraVl += 14;
                String det = String.format(Locale.ROOT, "maceFall=%.2f actualDrop=%.2f vl=%d", reportedFall, actualDrop, st.killauraVl);
                synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_MACE_EXPLOIT", det); }
                sink.onViolation(player, "COMBAT_MACE_EXPLOIT", det);
                if (st.killauraVl >= KILLAURA_BAN_VL) {
                    sink.onAutoBan(player, "COMBAT_MACE_EXPLOIT", "Эксплойт булавы (MaceKill / FallSpoof)");
                }
                return InteractionResult.FAIL;
            }
        }

        // 9. R127 Low-FP Silent-Aim Snap-Back KillAura arming (>110° 1-tick flick onto target followed by instant snap-back)
        if (st.hasLastYaw && tick >= st.graceUntilTick && latencyMs < 180) {
            float yawJump = Math.abs(wrapDegrees(player.getYRot() - st.lastYaw));
            if (yawJump > 110.0f) {
                st.pendingSnapReturn = true;
                st.snapOriginYaw = st.lastYaw;
                st.snapDeltaDeg = yawJump;
                st.snapTick = tick;
            }
        }

        return InteractionResult.PASS;
    }

    // ==================== PER-TICK MOVEMENT & PHYSICS CHECKS ====================

    public void onTick(
            MinecraftServer server,
            ServerPlayer player,
            AntiCheatConfig cfg,
            ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled || player == null) return;

        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());

        // R127 Faster clean VL decay every 3 seconds (60 ticks) so isolated lag spikes fade quickly;
        // streak counters decay only after 4 seconds (80 ticks) of quiet so active cheat combos aren't masked.
        if (tick % 60 == 0) {
            if (st.reachVl > 0) st.reachVl--;
            if (st.killauraVl > 0) st.killauraVl--;
            if (st.flyVl > 0) st.flyVl--;
            if (st.speedVl > 0) st.speedVl--;
            if (st.nofallVl > 0) st.nofallVl--;
            if (st.worldVl > 0) st.worldVl--;
            if (st.badPacketVl > 0) st.badPacketVl--;
            if (st.abilityFlyVl > 0) st.abilityFlyVl--;
            if (st.phaseVl > 0) st.phaseVl--;
            if (st.velocityVl > 0) st.velocityVl--;
            if (st.aimVl > 0) st.aimVl--;
            if (st.fastUseVl > 0) st.fastUseVl--;
            if (st.blinkBurstCount > 0) st.blinkBurstCount--;
            if (st.spoofGroundCount > 0) st.spoofGroundCount--;
            if (st.airJumpCount > 0) st.airJumpCount--;
            if (st.silentAimStreak > 0 && tick - st.snapTick > 80) st.silentAimStreak--;
            if (st.velocityStreak > 0 && tick - st.lastKbArmTick > 80) st.velocityStreak--;
            if (st.fastUseStreak > 0) st.fastUseStreak--;
        }

        Vec3 pos = player.position();
        ServerLevel level = player.level();

        if (st.lastPos == null || st.lastLevel != level) {
            st.lastPos = pos;
            st.lastSafeGround = pos;
            st.lastLevel = level;
            st.lastTick = tick;
            st.graceUntilTick = Math.max(st.graceUntilTick, tick + 40);
            st.resetMovementCounters();
            exemptions.syncTick(player, tick, true, 0.0);
            return;
        }

        double dx = pos.x - st.lastPos.x;
        double dy = pos.y - st.lastPos.y;
        double dz = pos.z - st.lastPos.z;
        double horiz = Math.hypot(dx, dz);
        double totalDist = Math.sqrt(dx * dx + dy * dy + dz * dz);

        // O(1) 1-Hz circular behavior sample for opt-in auto-ban appeals (60s rolling window)
        if (tick % 20 == 0) {
            while (!st.recentAttacks.isEmpty() && tick - st.recentAttacks.peekFirst() > 20) {
                st.recentAttacks.pollFirst();
            }
            int ping = player.connection == null ? -1 : player.connection.latency();
            BehaviorSample sample = new BehaviorSample(
                tick,
                level.dimension().identifier().toString(),
                pos.x, pos.y, pos.z,
                player.getYRot(), player.getXRot(),
                horiz * 20.0, dy * 20.0,
                player.onGround(), st.airTicks, ping,
                st.recentAttacks.size(),
                player.gameMode.getGameModeForPlayer().getName()
            );
            synchronized (st.timeline) {
                if (st.timeline.size() >= TIMELINE_CAPACITY) st.timeline.pollFirst();
                st.timeline.addLast(sample);
            }
        }

        // Detect environmental bounce/bubble blocks proactively
        checkSpecialSupportBlocks(level, pos, player.getUUID(), tick);
        boolean supported = hasSupportAround(level, pos);

        // Sync authoritative gamemode / Angel Wings / Elytra / Dismount / Prank / Boss state transitions
        exemptions.syncTick(player, tick, supported, dy);

        // Skip if operator-exempt (non-Supreme) or fully authorized flight (Creative, Spectator, Angel Wings, mayfly, dead, sleeping)
        if (skipOp(server, player, cfg) || exemptions.isFlightAuthorized(player, tick)) {
            st.lastPos = pos;
            st.lastSafeGround = pos;
            st.lastTick = tick;
            st.prevDy = dy;
            st.resetMovementCounters();
            return;
        }

        // Skip strict physics checks during server lag spikes (MSPT > 75ms)
        if (FlightExemptionTracker.isServerLagging(server)) {
            st.lastPos = pos;
            st.lastTick = tick;
            st.prevDy = dy;
            return;
        }

        // 0. BadPackets rotation/NaN safeguard
        float pitch = player.getXRot();
        if (!Float.isFinite(pitch) || Math.abs(pitch) > 90.05f
                || !Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z)) {
            st.badPacketVl += 6;
            String det = String.format(Locale.ROOT, "pitch=%.2f vl=%d", pitch, st.badPacketVl);
            synchronized (st.flagLog) { st.recordFlag(tick, "BADPACKET_ROT", det); }
            sink.onViolation(player, "BADPACKET_ROT", det);
            if (st.badPacketVl >= BADPACKET_BAN_VL) {
                sink.onAutoBan(player, "BADPACKET_ROT", "Некорректные пакеты вращения (BadPackets / Derp)");
            }
            st.lastPos = st.lastSafeGround != null ? st.lastSafeGround : pos;
            st.lastTick = tick;
            return;
        }

        // Large jump = server teleport / portal / respawn / Blink arrow
        if (totalDist > 10.0) {
            st.lastPos = pos;
            st.lastSafeGround = pos;
            st.lastTick = tick;
            st.prevDy = 0.0;
            st.graceUntilTick = Math.max(st.graceUntilTick, tick + 40);
            st.resetMovementCounters();
            return;
        }

        // ===== VEHICLE / BOATFLY CHECK =====
        if (player.isPassenger()) {
            checkVehicleMovement(player, st, level, tick, sink);
            st.lastPos = pos;
            st.lastSafeGround = pos;
            st.lastTick = tick;
            st.prevDy = dy;
            return;
        } else {
            st.vehLastPos = null;
            st.vehAirTicks = 0;
            st.vehHoverTicks = 0;
            st.vehSpeedTicks = 0;
        }

        // ===== ELYTRA+ CHECK (Allows legit Elytra + Fireworks + CopiMine BOOST; catches FakeElytra / Creative-Elytra Hover / Speed) =====
        if (player.isFallFlying()) {
            checkElytraMovement(player, st, level, pos, horiz, dy, supported, tick, sink);
            st.lastPos = pos;
            if (supported) st.lastSafeGround = pos;
            st.lastTick = tick;
            st.prevDy = dy;
            return;
        } else {
            st.elytraHoverTicks = 0;
            st.elytraSpeedTicks = 0;
        }

        boolean vertExempt = tick < st.graceUntilTick || exemptions.isVerticalMovementExempt(player, tick, dy);
        boolean horizExempt = tick < st.graceUntilTick || exemptions.isHorizontalMovementExempt(player, tick);

        // Unconditional apex & landing-drop tracker (tracks Wind Charge / Elytra / legit drops accurately for Mace check)
        if (!supported) {
            if (st.airTicks == 0) {
                st.recentPeakY = Math.max(st.lastPos.y, pos.y);
            } else if (pos.y > st.recentPeakY) {
                st.recentPeakY = pos.y;
            }
        } else {
            if (st.airTicks > 0 || st.recentPeakY > pos.y + 0.5) {
                st.lastDropHeight = Math.max(0.0, st.recentPeakY - pos.y);
                st.lastDropTick = tick;
            }
            st.recentPeakY = pos.y;
        }

        // ===== R127 LOW-FP SILENT-AIM SNAP-BACK VERIFICATION =====
        if (st.pendingSnapReturn) {
            int dtSnap = tick - st.snapTick;
            if (dtSnap >= 1 && dtSnap <= 2) {
                float retErr = Math.abs(wrapDegrees(player.getYRot() - st.snapOriginYaw));
                if (retErr <= 5.0f) {
                    st.pendingSnapReturn = false;
                    st.silentAimStreak++;
                    if (st.silentAimStreak >= 3) {
                        st.aimVl += 6;
                        st.killauraVl += 6;
                        st.silentAimStreak = 0;
                        String det = String.format(Locale.ROOT, "snapDeg=%.1f returnDeg=%.1f vl=%d", st.snapDeltaDeg, retErr, st.killauraVl);
                        synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_SILENT_AIM", det); }
                        sink.onViolation(player, "COMBAT_SILENT_AIM", det);
                        if (st.killauraVl >= KILLAURA_BAN_VL) {
                            sink.onAutoBan(player, "COMBAT_SILENT_AIM", "Боевой чит (Silent KillAura / AimSnap)");
                        }
                    }
                }
            } else if (dtSnap > 2) {
                st.pendingSnapReturn = false;
            }
        }

        // ===== R127 LOW-FP VELOCITY / ANTI-KNOCKBACK CHECK =====
        // Exempts Netherite Knockback Resistance armor, high ping (>180ms), walls/stairs/cobwebs, boss/pranks!
        // Escalates to Watchlist + Admin Alert (Risk Score) rather than risky standalone auto-bans.
        int pingNow = player.connection == null ? 0 : player.connection.latency();
        FlightExemptionTracker.Track exTrack = exemptions.get(player.getUUID());
        boolean kbExempt = tick < st.graceUntilTick
                || exemptions.isFlightAuthorized(player, tick)
                || FlightExemptionTracker.knockbackResistance(player) >= 0.15
                || tick < exTrack.bossGraceUntilTick
                || tick < exTrack.prankGraceUntilTick
                || tick < exTrack.serverTeleportGraceUntilTick
                || player.isPassenger() || player.isFallFlying()
                || player.isInWater() || player.isInLava() || player.onClimbable()
                || isAdjacentToSolidWall(level, pos) || onStairOrSlab(level, pos) || pingNow > 180;
        if (st.kbCheckTicks > 0) {
            if (kbExempt) {
                st.kbCheckTicks = 0;
            } else {
                st.kbMaxObserved = Math.max(st.kbMaxObserved, horiz);
                st.kbCheckTicks--;
                if (st.kbCheckTicks == 0) {
                    double ratio = st.kbExpectedHoriz > 1e-4 ? (st.kbMaxObserved / st.kbExpectedHoriz) : 1.0;
                    if (ratio < 0.12) {
                        st.velocityStreak++;
                        if (st.velocityStreak >= 4) {
                            st.velocityVl += 5;
                            st.velocityStreak = 0;
                            String det = String.format(Locale.ROOT, "kbRatio=%.2f expKb=%.2f obsKb=%.2f velVl=%d (watchlist)",
                                ratio, st.kbExpectedHoriz, st.kbMaxObserved, st.velocityVl);
                            synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_VELOCITY", det); }
                            sink.onViolation(player, "COMBAT_VELOCITY", det);
                        }
                    } else {
                        st.velocityStreak = Math.max(0, st.velocityStreak - 1);
                    }
                }
            }
        } else if ((player.hurtTime == 10 || player.hurtTime == 9) && tick - st.lastKbArmTick > 6 && !kbExempt) {
            Vec3 dm = player.getDeltaMovement();
            double expKb = Math.hypot(dm.x, dm.z);
            if (expKb >= 0.36 && expKb <= 1.80) {
                st.lastKbArmTick = tick;
                st.kbCheckTicks = 3;
                st.kbExpectedHoriz = expKb;
                st.kbMaxObserved = 0.0;
            }
        }

        // ===== R127 LOW-FP PHASE / VCLIP SOLID-BLOCK CLIP CHECK =====
        if (!vertExempt && !horizExempt && pingNow <= 200 && totalDist > 0.85 && totalDist <= 10.0) {
            boolean vclip = Math.abs(dy) > 2.0 && clippedThroughOpaqueSolid(level, st.lastPos, pos);
            boolean hphase = !vclip && horiz > 0.95 && clippedThroughOpaqueSolid(level, st.lastPos, pos)
                && isInsideOpaqueSolid(level, pos);
            if (vclip || hphase) {
                st.phaseStreak += vclip ? 3 : 1;
                if (st.phaseStreak >= 3) {
                    st.phaseVl += 6;
                    st.phaseStreak = 0;
                    String det = String.format(Locale.ROOT, "phaseDist=%.2f dy=%.2f phaseVl=%d", totalDist, dy, st.phaseVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_PHASE", det); }
                    sink.onViolation(player, "MOVE_PHASE", det);
                    pos = rubberband(player, st, pos);
                    if (st.phaseVl >= PHASE_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_PHASE", "Чит прохода сквозь блоки (Phase / VClip)");
                    }
                }
            } else {
                st.phaseStreak = Math.max(0, st.phaseStreak - 1);
            }
        }

        // ===== BLINK / TP-BURST CHECK =====
        if (!horizExempt && horiz > 3.50 && horiz <= 10.0 && st.lastTick != tick) {
            if (pingNow < 200) {
                st.blinkBurstCount++;
                if (st.blinkBurstCount >= 4) {
                    st.speedVl += 6;
                    st.blinkBurstCount = 0;
                    String det = String.format(Locale.ROOT, "blinkJump=%.2f ping=%d vl=%d", horiz, pingNow, st.speedVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_BLINK", det); }
                    sink.onViolation(player, "MOVE_BLINK", det);
                    pos = rubberband(player, st, pos);
                    if (st.speedVl >= SPEED_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_BLINK", "Чит на телепорт/ускорение (Blink / Timer)");
                    }
                }
            }
        }

        // ===== VERTICAL PHYSICS: FLY, JETPACK, GLIDE, AIRJUMP, NOFALL, SPIDER, HIGHSTEP =====
        if (supported) {
            // Check HighStep: instant step up > stepHeight + 0.72 while remaining onGround
            if (!vertExempt && player.onGround() && !onStairOrSlab(level, pos)) {
                double stepAttr = readAttr(player, Attributes.STEP_HEIGHT, 0.6);
                double jumpBonus = jumpBoostLevel(player) * 0.18;
                double maxStep = Math.max(1.25, stepAttr + 0.72) + jumpBonus;
                if (dy > maxStep && dy < 4.0) {
                    st.flyVl += 6;
                    String det = String.format(Locale.ROOT, "highStep dy=%.2f max=%.2f vl=%d", dy, maxStep, st.flyVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_STEP", det); }
                    sink.onViolation(player, "MOVE_STEP", det);
                    pos = rubberband(player, st, pos);
                    if (st.flyVl >= FLY_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_STEP", "Чит на высоту шага (Step / HighJump)");
                    }
                }
            }
            st.lastSafeGround = pos;
            st.airTicks = 0;
            st.hoverTicks = 0;
            st.ascendTicks = 0;
            st.glideTicks = 0;
            st.spiderTicks = 0;
            st.predictedAirDy = 0.0;
        } else if (!vertExempt) {
            if (st.airTicks == 0) {
                st.airStartY = Math.max(st.lastPos.y, pos.y);
                st.predictedAirDy = dy;
            } else {
                if (pos.y > st.airStartY) st.airStartY = pos.y;
                st.predictedAirDy = (st.predictedAirDy - 0.08) * 0.98;
            }
            st.airTicks++;

            int jumpAmp = jumpBoostLevel(player);
            double jumpStrength = readAttr(player, Attributes.JUMP_STRENGTH, 0.42);
            int maxJumpAir = 17 + jumpAmp * 7 + (int) Math.max(0, (jumpStrength - 0.42) * 30.0);
            double maxAscendDy = 0.54 + jumpAmp * 0.15 + Math.max(0.0, jumpStrength - 0.42) * 1.35;

            // 1A. Fly / AirHover (flat hover or climbing after normal jump arc ends)
            if (st.airTicks > maxJumpAir && dy >= -0.02) {
                st.hoverTicks++;
                if (st.hoverTicks >= 10) {
                    st.flyVl += 6;
                    st.hoverTicks = 0;
                    String det = String.format(Locale.ROOT, "airTicks=%d dy=%.3f vl=%d", st.airTicks, dy, st.flyVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_FLY", det); }
                    sink.onViolation(player, "MOVE_FLY", det);
                    pos = rubberband(player, st, pos);
                    if (st.flyVl >= FLY_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_FLY", "Чит на полёт (Fly / AirHover)");
                    }
                }
            } else if (dy < -0.15) {
                st.hoverTicks = Math.max(0, st.hoverTicks - 1);
            }

            // 1B. JetPack / Rapid Ascend Fly (climbing faster than max jump velocity mid-air)
            if (st.airTicks > 5 && dy > maxAscendDy) {
                st.ascendTicks++;
                if (st.ascendTicks >= 4) {
                    st.flyVl += 8;
                    st.ascendTicks = 0;
                    String det = String.format(Locale.ROOT, "ascend dy=%.3f max=%.3f air=%d vl=%d", dy, maxAscendDy, st.airTicks, st.flyVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_FLY_ASCEND", det); }
                    sink.onViolation(player, "MOVE_FLY_ASCEND", det);
                    pos = rubberband(player, st, pos);
                    if (st.flyVl >= FLY_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_FLY_ASCEND", "Чит на полёт вверх (Fly / JetPack)");
                    }
                }
            } else {
                st.ascendTicks = Math.max(0, st.ascendTicks - 1);
            }

            // 1C. Glide / Slow-Fall Hack (unnatural constant slow descent violating vanilla gravity -0.08/tick)
            if (st.airTicks > 16 && dy < -0.015 && dy > -0.22 && st.predictedAirDy < -0.58) {
                st.glideTicks++;
                if (st.glideTicks >= 12) {
                    st.flyVl += 6;
                    st.glideTicks = 0;
                    String det = String.format(Locale.ROOT, "glide dy=%.3f pred=%.3f air=%d vl=%d", dy, st.predictedAirDy, st.airTicks, st.flyVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_GLIDE", det); }
                    sink.onViolation(player, "MOVE_GLIDE", det);
                    pos = rubberband(player, st, pos);
                    if (st.flyVl >= FLY_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_GLIDE", "Чит на планирование / полёт (Glide / Fly)");
                    }
                }
            } else if (dy <= -0.35) {
                st.glideTicks = Math.max(0, st.glideTicks - 1);
            }

            // 1D. AirJump / DoubleJump Fly bypass (falling cleanly, then suddenly launching upward mid-air!)
            if (st.airTicks > 6 && st.prevDy < -0.18 && dy > 0.22) {
                st.airJumpCount++;
                if (st.airJumpCount >= 3) {
                    st.flyVl += 8;
                    st.airJumpCount = 0;
                    String det = String.format(Locale.ROOT, "airJump prevDy=%.3f dy=%.3f air=%d vl=%d", st.prevDy, dy, st.airTicks, st.flyVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_AIRJUMP", det); }
                    sink.onViolation(player, "MOVE_AIRJUMP", det);
                    pos = rubberband(player, st, pos);
                    if (st.flyVl >= FLY_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_AIRJUMP", "Чит на прыжки в воздухе (AirJump / Fly)");
                    }
                }
            }

            // 1E. Spider / WallClimb (steady upward crawl on smooth vertical wall with zero ladder/vine)
            if (st.airTicks > 6 && dy > 0.14 && dy < 0.45 && isAdjacentToSolidWall(level, pos)) {
                st.spiderTicks++;
                if (st.spiderTicks >= 10) {
                    st.flyVl += 6;
                    st.spiderTicks = 0;
                    String det = String.format(Locale.ROOT, "spider dy=%.3f air=%d vl=%d", dy, st.airTicks, st.flyVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_SPIDER", det); }
                    sink.onViolation(player, "MOVE_SPIDER", det);
                    pos = rubberband(player, st, pos);
                    if (st.flyVl >= FLY_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_SPIDER", "Чит на лазание по стенам (Spider)");
                    }
                }
            } else {
                st.spiderTicks = Math.max(0, st.spiderTicks - 1);
            }

            // 2. R127 Low-FP NoFall / GroundSpoof (require meaningful drop >4.0b + airTicks>=10 + descending)
            double fallen = st.airStartY - pos.y;
            if (fallen > 4.0 && st.airTicks >= 10 && dy < -0.20 && player.onGround() && !hasAnySupportNearby(level, pos)) {
                st.spoofGroundCount++;
                if (st.spoofGroundCount >= 4) {
                    st.nofallVl += 8;
                    st.spoofGroundCount = 0;
                    String det = String.format(Locale.ROOT, "fallen=%.2f vl=%d", fallen, st.nofallVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_NOFALL", det); }
                    sink.onViolation(player, "MOVE_NOFALL", det);
                    if (st.nofallVl >= NOFALL_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_NOFALL", "Чит NoFall / GroundSpoof");
                    }
                }
            }
        } else {
            // Vertical-exempt tick (e.g. Slow Falling, Levitation, Post-Angel-Wings landing grace)
            st.hoverTicks = 0;
            st.ascendTicks = 0;
            st.glideTicks = 0;
            st.spiderTicks = 0;
        }

        // ===== JESUS / WATERWALK CHECK =====
        if (!vertExempt && !horizExempt && !player.hasEffect(MobEffects.DOLPHINS_GRACE)
                && Math.abs(dy) < 0.035 && horiz > 0.23 && isWalkingOnLiquidSurfaceOnly(level, pos)) {
            st.jesusTicks++;
            if (st.jesusTicks >= 14) {
                st.flyVl += 6;
                st.jesusTicks = 0;
                String det = String.format(Locale.ROOT, "jesus h=%.2f dy=%.3f vl=%d", horiz, dy, st.flyVl);
                synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_JESUS", det); }
                sink.onViolation(player, "MOVE_JESUS", det);
                pos = rubberband(player, st, pos);
                if (st.flyVl >= FLY_BAN_VL) {
                    sink.onAutoBan(player, "MOVE_JESUS", "Чит хождения по воде/лаве (Jesus / WaterWalk)");
                }
            }
        } else {
            st.jesusTicks = Math.max(0, st.jesusTicks - 1);
        }

        // ===== SPEEDHACK & NOSLOW CHECKS =====
        if (!horizExempt && st.lastTick != tick) {
            double moveAttr = Math.max(0.10, readAttr(player, Attributes.MOVEMENT_SPEED, 0.10));
            double scaleAttr = Math.max(1.0, readAttr(player, Attributes.SCALE, 1.0));
            double speedMult = 1.0;
            MobEffectInstance eff = player.getEffect(MobEffects.SPEED);
            if (eff != null) speedMult += 0.25 * (eff.getAmplifier() + 1);
            if (player.hasEffect(MobEffects.DOLPHINS_GRACE)) speedMult += 0.85;
            double maxAllowed = Math.max(0.62, (moveAttr / 0.10) * 0.62) * speedMult * Math.min(1.6, scaleAttr);
            boolean slippery = onSlipperyBlock(level, pos);
            if (slippery) maxAllowed *= 1.85; // covers Blue Ice + Soul Speed + 2-block headhitter sprint
            if (pingNow > 180) maxAllowed += 0.25;
            BlockPos aboveHead = BlockPos.containing(pos.x, pos.y + 2.05, pos.z);
            if (slippery && !level.getBlockState(aboveHead).getCollisionShape(level, aboveHead).isEmpty()) {
                maxAllowed *= 1.30; // ice tunnel sprint-jumping
            }

            if (horiz > maxAllowed * 1.95) {
                st.speedBurstTicks++;
                if (st.speedBurstTicks >= 6) {
                    st.speedVl += 5;
                    st.speedBurstTicks = 0;
                    String det = String.format(Locale.ROOT, "h=%.2f max=%.2f vl=%d", horiz, maxAllowed, st.speedVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_SPEED", det); }
                    sink.onViolation(player, "MOVE_SPEED", det);
                    pos = rubberband(player, st, pos);
                    if (st.speedVl >= SPEED_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_SPEED", "Чит на скорость (SpeedHack)");
                    }
                }
            } else {
                st.speedBurstTicks = Math.max(0, st.speedBurstTicks - 1);
            }

            // NoSlow: sustained sprint speed while eating/drinking/blocking/bow for >= 8 ticks
            if (player.isUsingItem() && player.getTicksUsingItem() >= 8 && !slippery
                    && !player.isInWater() && !player.isInLava() && player.onGround()) {
                double maxUseSpeed = Math.max(0.24, (moveAttr / 0.10) * 0.24) * speedMult;
                if (horiz > maxUseSpeed) {
                    st.noSlowTicks++;
                    if (st.noSlowTicks >= 10) {
                        st.speedVl += 5;
                        st.noSlowTicks = 0;
                        String det = String.format(Locale.ROOT, "noSlow h=%.2f max=%.2f vl=%d", horiz, maxUseSpeed, st.speedVl);
                        synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_NOSLOW", det); }
                        sink.onViolation(player, "MOVE_NOSLOW", det);
                        if (st.speedVl >= SPEED_BAN_VL) {
                            sink.onAutoBan(player, "MOVE_NOSLOW", "Чит NoSlow (бег при использовании предметов)");
                        }
                    }
                } else {
                    st.noSlowTicks = Math.max(0, st.noSlowTicks - 1);
                }
            } else {
                st.noSlowTicks = 0;
            }
        }

        st.prevDy = dy;
        st.lastHoriz = horiz;
        st.lastYaw = player.getYRot();
        st.hasLastYaw = true;
        st.lastPos = pos;
        st.lastTick = tick;
    }

    // ==================== VEHICLE & ELYTRA SPECIALIZED CHECKS ====================

    private void checkVehicleMovement(
            ServerPlayer player, PlayerState st, ServerLevel level, int tick,
            ServerAntiCheat.PenaltySink sink) {
        Entity veh = player.getVehicle();
        if (veh == null || FlightExemptionTracker.isFlyingVehicle(veh) || tick < st.graceUntilTick) {
            st.vehLastPos = veh == null ? null : veh.position();
            st.vehAirTicks = 0;
            st.vehHoverTicks = 0;
            st.vehSpeedTicks = 0;
            return;
        }
        Vec3 vPos = veh.position();
        if (st.vehLastPos == null) {
            st.vehLastPos = vPos;
            st.vehSafeGround = vPos;
            return;
        }
        double vDx = vPos.x - st.vehLastPos.x;
        double vDy = vPos.y - st.vehLastPos.y;
        double vDz = vPos.z - st.vehLastPos.z;
        double vHoriz = Math.hypot(vDx, vDz);

        if (Math.sqrt(vDx * vDx + vDy * vDy + vDz * vDz) > 12.0) {
            st.vehLastPos = vPos;
            st.vehSafeGround = vPos;
            st.vehAirTicks = 0;
            st.vehHoverTicks = 0;
            return;
        }

        boolean vSupported = hasSupportAround(level, vPos, false) || veh.isInWater() || veh.isInLava() || veh.onGround();
        if (vSupported) {
            st.vehSafeGround = vPos;
            st.vehAirTicks = 0;
            st.vehHoverTicks = 0;
        } else {
            st.vehAirTicks++;
            if (st.vehAirTicks > 18 && vDy >= -0.02) {
                st.vehHoverTicks++;
                if (st.vehHoverTicks >= 10) {
                    st.flyVl += 9;
                    st.vehHoverTicks = 0;
                    String det = String.format(Locale.ROOT, "veh=%s air=%d dy=%.3f vl=%d",
                        veh.getClass().getSimpleName(), st.vehAirTicks, vDy, st.flyVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_VEHICLE_FLY", det); }
                    sink.onViolation(player, "MOVE_VEHICLE_FLY", det);
                    player.stopRiding();
                    if (st.vehSafeGround != null) {
                        INTERNAL_RUBBERBAND.set(Boolean.TRUE);
                        try {
                            veh.setPos(st.vehSafeGround.x, st.vehSafeGround.y, st.vehSafeGround.z);
                            player.teleportTo(st.vehSafeGround.x, st.vehSafeGround.y, st.vehSafeGround.z);
                        } finally {
                            INTERNAL_RUBBERBAND.set(Boolean.FALSE);
                        }
                    }
                    if (st.flyVl >= FLY_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_VEHICLE_FLY", "Чит на полёт транспортом (BoatFly / EntityFly)");
                    }
                }
            }
        }

        double maxVehSpeed = onSlipperyBlock(level, vPos) ? 6.8 : 4.4;
        if (vHoriz > maxVehSpeed) {
            st.vehSpeedTicks++;
            if (st.vehSpeedTicks >= 6) {
                st.speedVl += 6;
                st.vehSpeedTicks = 0;
                String det = String.format(Locale.ROOT, "vehSpeed=%.2f max=%.2f vl=%d", vHoriz, maxVehSpeed, st.speedVl);
                synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_VEHICLE_SPEED", det); }
                sink.onViolation(player, "MOVE_VEHICLE_SPEED", det);
                if (st.speedVl >= SPEED_BAN_VL) {
                    sink.onAutoBan(player, "MOVE_VEHICLE_SPEED", "Чит на скорость транспорта (BoatSpeed / EntitySpeed)");
                }
            }
        } else {
            st.vehSpeedTicks = Math.max(0, st.vehSpeedTicks - 1);
        }
        st.vehLastPos = vPos;
    }

    private void checkElytraMovement(
            ServerPlayer player, PlayerState st, ServerLevel level, Vec3 pos,
            double horiz, double dy, boolean supported, int tick,
            ServerAntiCheat.PenaltySink sink) {
        // 1. Fake-Elytra Spoof: player is fall-flying with NO unbroken Elytra/Glider in chestplate slot!
        if (!FlightExemptionTracker.hasValidGliderEquipped(player)) {
            st.flyVl += 8;
            String det = "elytraWithoutGlider vl=" + st.flyVl;
            synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_ELYTRA_SPOOF", det); }
            sink.onViolation(player, "MOVE_ELYTRA_SPOOF", det);
            player.stopFallFlying();
            if (st.flyVl >= FLY_BAN_VL) {
                sink.onAutoBan(player, "MOVE_ELYTRA_SPOOF", "Чит полёта на элитрах без элитр (ElytraSpoof)");
            }
            return;
        }

        if (tick < st.graceUntilTick || exemptions.isVerticalMovementExempt(player, tick, dy)) {
            st.elytraHoverTicks = 0;
            st.elytraSpeedTicks = 0;
            return;
        }

        // 2. Creative-Elytra Hover: motionless in mid-air while fall-flying (vanilla Elytra MUST descend when stalled!)
        if (!supported && horiz < 0.08 && dy >= -0.02) {
            st.elytraHoverTicks++;
            if (st.elytraHoverTicks >= 24) {
                st.flyVl += 6;
                st.elytraHoverTicks = 0;
                String det = String.format(Locale.ROOT, "elytraHover h=%.3f dy=%.3f vl=%d", horiz, dy, st.flyVl);
                synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_ELYTRA_FLY", det); }
                sink.onViolation(player, "MOVE_ELYTRA_FLY", det);
                player.stopFallFlying();
                if (st.flyVl >= FLY_BAN_VL) {
                    sink.onAutoBan(player, "MOVE_ELYTRA_FLY", "Чит на зависание/полёт на элитрах (ElytraFly)");
                }
            }
        } else {
            st.elytraHoverTicks = Math.max(0, st.elytraHoverTicks - 1);
        }

        // 3. Extreme Elytra Speed (> 4.6 blocks/tick sustained — well above firework & CopiMine BOOST ceiling ~2.6)
        if (!exemptions.isHorizontalMovementExempt(player, tick) && horiz > 4.6) {
            st.elytraSpeedTicks++;
            if (st.elytraSpeedTicks >= 6) {
                st.speedVl += 6;
                st.elytraSpeedTicks = 0;
                String det = String.format(Locale.ROOT, "elytraSpeed=%.2f vl=%d", horiz, st.speedVl);
                synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_ELYTRA_SPEED", det); }
                sink.onViolation(player, "MOVE_ELYTRA_SPEED", det);
                if (st.speedVl >= SPEED_BAN_VL) {
                    sink.onAutoBan(player, "MOVE_ELYTRA_SPEED", "Чит ускорения элитр (ElytraSpeed / Elytra+)");
                }
            }
        } else {
            st.elytraSpeedTicks = Math.max(0, st.elytraSpeedTicks - 1);
        }
    }

    // ==================== WORLD / GEOMETRY HELPERS ====================

    private Vec3 rubberband(ServerPlayer player, PlayerState st, Vec3 currentPos) {
        if (st.lastSafeGround != null) {
            INTERNAL_RUBBERBAND.set(Boolean.TRUE);
            try {
                player.teleportTo(st.lastSafeGround.x, st.lastSafeGround.y, st.lastSafeGround.z);
            } finally {
                INTERNAL_RUBBERBAND.set(Boolean.FALSE);
            }
            return st.lastSafeGround;
        }
        return currentPos;
    }

    private void checkSpecialSupportBlocks(ServerLevel level, Vec3 pos, UUID id, int tick) {
        BlockPos bp = BlockPos.containing(pos.x, pos.y - 0.35, pos.z);
        BlockState bs = level.getBlockState(bp);
        if (bs.is(Blocks.SLIME_BLOCK)) exemptions.markSlime(id, tick);
        else if (bs.is(Blocks.BUBBLE_COLUMN)) exemptions.markBubble(id, tick);
        else if (bs.is(Blocks.PISTON_HEAD) || bs.is(Blocks.MOVING_PISTON) || bs.getBlock() instanceof ShulkerBoxBlock) {
            exemptions.markPiston(id, tick);
        }
        BlockState atFeet = level.getBlockState(BlockPos.containing(pos.x, pos.y + 0.1, pos.z));
        if (atFeet.is(Blocks.BUBBLE_COLUMN)) exemptions.markBubble(id, tick);
        else if (atFeet.is(Blocks.PISTON_HEAD) || atFeet.is(Blocks.MOVING_PISTON)) exemptions.markPiston(id, tick);
    }

    private static boolean hasSupportAround(ServerLevel level, Vec3 pos) {
        return hasSupportAround(level, pos, true);
    }

    private static boolean hasSupportAround(ServerLevel level, Vec3 pos, boolean allowBoatSupport) {
        int baseX = (int) Math.floor(pos.x);
        int baseZ = (int) Math.floor(pos.z);
        int y0 = (int) Math.floor(pos.y - 0.05);
        int y1 = (int) Math.floor(pos.y - 1.5);
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int y = y0; y >= y1; y--) {
                    mp.set(baseX + dx, y, baseZ + dz);
                    BlockState bs = level.getBlockState(mp);
                    if (bs.isAir()) continue;
                    if (!bs.getFluidState().isEmpty()) return true;
                    if (!bs.getCollisionShape(level, mp).isEmpty()) return true;
                    if (bs.is(Blocks.COBWEB) || bs.is(Blocks.SCAFFOLDING) || bs.is(Blocks.HONEY_BLOCK)
                            || bs.is(Blocks.SLIME_BLOCK) || bs.is(Blocks.LADDER) || bs.is(Blocks.VINE)
                            || bs.is(Blocks.TWISTING_VINES) || bs.is(Blocks.WEEPING_VINES)
                            || bs.is(Blocks.SWEET_BERRY_BUSH) || bs.is(Blocks.POWDER_SNOW)
                            || bs.getBlock() instanceof ShulkerBoxBlock) {
                        return true;
                    }
                }
            }
        }
        if (!allowBoatSupport) return false;
        // Standing on top of a Boat entity also counts as legitimate ground support!
        AABB feetBox = new AABB(pos.x - 0.8, pos.y - 1.2, pos.z - 0.8, pos.x + 0.8, pos.y + 0.2, pos.z + 0.8);
        return !level.getEntitiesOfClass(AbstractBoat.class, feetBox).isEmpty();
    }

    private static boolean hasAnySupportNearby(ServerLevel level, Vec3 pos) {
        return hasSupportAround(level, pos);
    }

    private static boolean isWalkingOnLiquidSurfaceOnly(ServerLevel level, Vec3 pos) {
        int baseX = (int) Math.floor(pos.x);
        int baseZ = (int) Math.floor(pos.z);
        int yBelow = (int) Math.floor(pos.y - 0.15);
        int yFeet = (int) Math.floor(pos.y + 0.05);
        boolean foundLiquid = false;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                mp.set(baseX + dx, yBelow, baseZ + dz);
                BlockState below = level.getBlockState(mp);
                if (!below.getCollisionShape(level, mp).isEmpty() || below.is(Blocks.FROSTED_ICE) || below.is(Blocks.LILY_PAD)) {
                    return false;
                }
                if (!below.getFluidState().isEmpty() || below.getBlock() instanceof LiquidBlock) {
                    foundLiquid = true;
                }
                mp.set(baseX + dx, yFeet, baseZ + dz);
                BlockState at = level.getBlockState(mp);
                if (!at.getCollisionShape(level, mp).isEmpty() || at.is(Blocks.LILY_PAD)) {
                    return false;
                }
            }
        }
        if (!foundLiquid) return false;
        AABB boatBox = new AABB(pos.x - 1.4, pos.y - 1.2, pos.z - 1.4, pos.x + 1.4, pos.y + 0.5, pos.z + 1.4);
        return level.getEntitiesOfClass(AbstractBoat.class, boatBox).isEmpty();
    }

    private static boolean isAdjacentToSolidWall(ServerLevel level, Vec3 pos) {
        BlockPos center = BlockPos.containing(pos.x, pos.y + 0.5, pos.z);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos adj = center.relative(d);
            BlockState bs = level.getBlockState(adj);
            if (!bs.isAir() && !bs.getCollisionShape(level, adj).isEmpty()
                    && !(bs.getBlock() instanceof StairBlock) && !(bs.getBlock() instanceof SlabBlock)) {
                return true;
            }
        }
        return false;
    }

    private static boolean onStairOrSlab(ServerLevel level, Vec3 pos) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int bx = (int) Math.floor(pos.x);
        int by = (int) Math.floor(pos.y);
        int bz = (int) Math.floor(pos.z);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 0; dy++) {
                    mp.set(bx + dx, by + dy, bz + dz);
                    BlockState bs = level.getBlockState(mp);
                    if (bs.getBlock() instanceof StairBlock || bs.getBlock() instanceof SlabBlock
                            || bs.is(Blocks.PISTON_HEAD) || bs.is(Blocks.MOVING_PISTON)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isFlatSolidFloorDirectlyBelow(ServerLevel level, Vec3 pos) {
        BlockPos bp = BlockPos.containing(pos.x, pos.y - 0.12, pos.z);
        BlockState bs = level.getBlockState(bp);
        return !bs.isAir() && bs.isCollisionShapeFullBlock(level, bp);
    }

    private static boolean isFullyBlockedBySolidWall(ServerLevel level, ServerPlayer attacker, Vec3 eye, Entity target) {
        AABB box = target.getBoundingBox();
        Vec3[] targets = {
            new Vec3(target.getX(), box.minY + (box.maxY - box.minY) * 0.85, target.getZ()),
            box.getCenter(),
            new Vec3(target.getX(), box.minY + (box.maxY - box.minY) * 0.25, target.getZ())
        };
        for (Vec3 pt : targets) {
            BlockHitResult hr = level.clip(new ClipContext(eye, pt, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, attacker));
            if (hr.getType() == HitResult.Type.MISS) return false;
            BlockPos hitPos = hr.getBlockPos();
            BlockState bs = level.getBlockState(hitPos);
            // Only consider genuine opaque full-cube walls (never slabs, stairs, glass, fences, doors, leaves)
            if (!bs.isCollisionShapeFullBlock(level, hitPos) || !bs.canOcclude()) return false;
        }
        return true;
    }

    private static boolean onSlipperyBlock(ServerLevel level, Vec3 pos) {
        BlockPos bp = BlockPos.containing(pos.x, pos.y - 0.25, pos.z);
        BlockState bs = level.getBlockState(bp);
        return bs.is(Blocks.ICE) || bs.is(Blocks.PACKED_ICE) || bs.is(Blocks.BLUE_ICE)
            || bs.is(Blocks.FROSTED_ICE) || bs.is(Blocks.SOUL_SAND) || bs.is(Blocks.SOUL_SOIL)
            || bs.is(Blocks.SLIME_BLOCK);
    }

    private static int jumpBoostLevel(ServerPlayer p) {
        MobEffectInstance jb = p.getEffect(MobEffects.JUMP_BOOST);
        return jb == null ? 0 : (jb.getAmplifier() + 1);
    }

    private static double readAttr(ServerPlayer p, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double fallback) {
        try {
            double v = p.getAttributeValue(attr);
            return Double.isFinite(v) ? v : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static float wrapDegrees(float deg) {
        float d = deg % 360.0f;
        if (d >= 180.0f) d -= 360.0f;
        if (d < -180.0f) d += 360.0f;
        return d;
    }

    private static boolean isOpaqueImmovableSolid(ServerLevel level, BlockPos bp) {
        if (!level.hasChunkAt(bp)) return false;
        BlockState bs = level.getBlockState(bp);
        if (bs.isAir() || !bs.getFluidState().isEmpty()) return false;
        if (!bs.isCollisionShapeFullBlock(level, bp) || !bs.canOcclude()) return false;
        var b = bs.getBlock();
        if (b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock
                || b instanceof ShulkerBoxBlock || b instanceof StairBlock || b instanceof SlabBlock) {
            return false;
        }
        return !bs.is(Blocks.PISTON) && !bs.is(Blocks.STICKY_PISTON)
            && !bs.is(Blocks.PISTON_HEAD) && !bs.is(Blocks.MOVING_PISTON)
            && !bs.is(Blocks.POWDER_SNOW) && !bs.is(Blocks.SCAFFOLDING);
    }

    private static boolean isInsideOpaqueSolid(ServerLevel level, Vec3 pos) {
        BlockPos feet = BlockPos.containing(pos.x, pos.y + 0.25, pos.z);
        BlockPos body = BlockPos.containing(pos.x, pos.y + 1.15, pos.z);
        return isOpaqueImmovableSolid(level, feet) && isOpaqueImmovableSolid(level, body);
    }

    private static boolean clippedThroughOpaqueSolid(ServerLevel level, Vec3 from, Vec3 to) {
        double[] fracs = {0.35, 0.50, 0.65};
        for (double f : fracs) {
            double x = from.x + (to.x - from.x) * f;
            double y = from.y + (to.y - from.y) * f;
            double z = from.z + (to.z - from.z) * f;
            BlockPos feet = BlockPos.containing(x, y + 0.25, z);
            BlockPos body = BlockPos.containing(x, y + 1.15, z);
            if (isOpaqueImmovableSolid(level, feet) && isOpaqueImmovableSolid(level, body)) {
                return true;
            }
        }
        return false;
    }
}
