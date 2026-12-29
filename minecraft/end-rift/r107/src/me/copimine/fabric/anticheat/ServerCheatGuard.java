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
import me.copimine.fabric.event.RiftService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Low-CPU (O(1) per player tick) behavioral anti-cheat guard:
 *  - Reach / BackHit KillAura / MultiAura / Attack Flood / Self-Hit BadPacket
 *  - Fly / Air-Hover
 *  - Extreme SpeedHack / Blink Burst
 *  - NoFall / GroundSpoof
 *  - BadPackets (illegal pitch |pitch|>90.01 or NaN/Infinity coordinates)
 *  - Lightweight 60-second circular behavior timeline ring buffer per player for opt-in appeals.
 *
 * Note: Supreme Admins (SudoKillDash9, Alvarez_227) are NOT skipped by op-exemption so they can
 * live-test serious cheat detection; ServerAntiCheat kicks (never bans!) them upon trigger.
 */
public final class ServerCheatGuard {
    private static final int REACH_BAN_VL = 15;
    private static final int KILLAURA_BAN_VL = 18;
    private static final int FLY_BAN_VL = 24;
    private static final int SPEED_BAN_VL = 25;
    private static final int NOFALL_BAN_VL = 24;
    private static final int BADPACKET_BAN_VL = 12;
    private static final int TIMELINE_CAPACITY = 60;
    private static final int MAX_FLAG_LOG = 32;

    public record BehaviorSample(
        int tick, String dimension, double x, double y, double z,
        float yaw, float pitch, double speedBps, double dyBps,
        boolean onGround, int airTicks, int pingMs, int attacks20t, String gameMode
    ) {}

    private static volatile ServerCheatGuard active;
    private final Map<UUID, PlayerState> states = new ConcurrentHashMap<>();

    public ServerCheatGuard() {
        active = this;
    }

    public static void clearPlayer(UUID id) {
        ServerCheatGuard g = active;
        if (g != null && id != null) g.reset(id);
    }

    public static int playerTotalVl(UUID id) {
        ServerCheatGuard g = active;
        if (g == null || id == null) return 0;
        PlayerState st = g.states.get(id);
        return st == null ? 0 : (st.reachVl + st.killauraVl + st.flyVl + st.speedVl + st.nofallVl + st.badPacketVl);
    }

    static final class PlayerState {
        Vec3 lastPos;
        Vec3 lastSafeGround;
        Object lastLevel;
        int lastTick = -1;
        int graceUntilTick = 40;
        int airTicks;
        double airStartY;
        int hoverTicks;
        int speedBurstTicks;
        int spoofGroundTicks;
        int blinkBurstCount;
        int lastAttackTick = -1;
        final Set<Integer> sameTickTargets = new HashSet<>();
        final Deque<Integer> recentAttacks = new ArrayDeque<>();
        int lastFloodPenaltyTick = -100;
        int reachVl;
        int killauraVl;
        int flyVl;
        int speedVl;
        int nofallVl;
        int badPacketVl;
        final Deque<BehaviorSample> timeline = new ArrayDeque<>(TIMELINE_CAPACITY);
        final Deque<String> flagLog = new ArrayDeque<>(MAX_FLAG_LOG);

        void recordFlag(int tick, String code, String detail) {
            if (flagLog.size() >= MAX_FLAG_LOG) flagLog.pollFirst();
            flagLog.addLast("t=" + tick + " [" + code + "] " + detail);
        }

        String summary() {
            return "reach=" + reachVl + " aura=" + killauraVl + " fly=" + flyVl
                + " speed=" + speedVl + " nofall=" + nofallVl + " badpkt=" + badPacketVl;
        }
    }

    public void reset(UUID id) {
        if (id != null) states.remove(id);
    }

    public void grantGrace(UUID id, int untilTick) {
        PlayerState st = states.computeIfAbsent(id, k -> new PlayerState());
        if (untilTick > st.graceUntilTick) st.graceUntilTick = untilTick;
        st.airTicks = 0;
        st.hoverTicks = 0;
        st.speedBurstTicks = 0;
        st.spoofGroundTicks = 0;
        st.blinkBurstCount = 0;
    }

    public String inspectVl(UUID id) {
        PlayerState st = states.get(id);
        return st == null ? "none" : st.summary();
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
    }

    private static boolean isExempt(ServerPlayer p) {
        return p == null
            || p.isCreative()
            || p.isSpectator()
            || !p.isAlive()
            || p.isSleeping()
            || p.isPassenger()
            || p.isFallFlying()
            || p.isAutoSpinAttack()
            || p.getAbilities().mayfly;
    }

    private static boolean inBossMovementExemption(ServerPlayer p) {
        try {
            RiftService svc = RiftService.get();
            return svc != null && svc.active() && svc.bossParticipant(p);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean skipOp(MinecraftServer server, ServerPlayer player, AntiCheatConfig cfg) {
        // Supreme Admins deliberately run through cheat detection (kick-only, never ban!) for live verification.
        if (SupremeAdmins.isSupreme(player)) return false;
        return ServerAntiCheat.isOpExempt(server, player, cfg);
    }

    public InteractionResult onAttack(
            MinecraftServer server,
            ServerPlayer player,
            Entity target,
            AntiCheatConfig cfg,
            ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled) return InteractionResult.PASS;
        if (player == null || target == null || isExempt(player)) return InteractionResult.PASS;
        if (skipOp(server, player, cfg)) return InteractionResult.PASS;

        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());

        // 0. Low-CPU BadPacket: impossible self-attack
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

        // 1. Multi-Aura: >= 3 distinct living targets in the exact same tick
        if (st.lastAttackTick != tick) {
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

        // 2. Attack Flood: > 24 entity attacks within rolling 20 ticks
        st.recentAttacks.addLast(tick);
        while (!st.recentAttacks.isEmpty() && tick - st.recentAttacks.peekFirst() > 20) {
            st.recentAttacks.pollFirst();
        }
        if (st.recentAttacks.size() > 24 && tick - st.lastFloodPenaltyTick >= 10) {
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

        // 3. Reach check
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
        double latencyBuffer = Math.min(1.1, latencyMs / 350.0);
        double maxReach = baseRange + 1.65 + latencyBuffer;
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

        // 4. Back-Hit KillAura
        if (dist > 1.6 && tick >= st.graceUntilTick) {
            Vec3 toTarget = box.getCenter().subtract(eye);
            double len = toTarget.length();
            if (len > 1e-4) {
                Vec3 look = player.getLookAngle();
                double lookLen = look.length();
                if (lookLen > 1e-4) {
                    double dot = look.dot(toTarget) / (lookLen * len);
                    if (dot < -0.30) {
                        st.killauraVl += 5;
                        String det = String.format(Locale.ROOT, "dot=%.2f dist=%.2f vl=%d", dot, dist, st.killauraVl);
                        synchronized (st.flagLog) { st.recordFlag(tick, "COMBAT_BACKHIT", det); }
                        sink.onViolation(player, "COMBAT_BACKHIT", det);
                        if (st.killauraVl >= KILLAURA_BAN_VL) {
                            sink.onAutoBan(player, "COMBAT_BACKHIT", "Боевой чит (KillAura / BackHit)");
                        }
                        return InteractionResult.FAIL;
                    }
                }
            }
        }

        return InteractionResult.PASS;
    }

    public void onTick(
            MinecraftServer server,
            ServerPlayer player,
            AntiCheatConfig cfg,
            ServerAntiCheat.PenaltySink sink) {
        if (!cfg.enabled || !cfg.behavioralGuardEnabled) return;
        if (player == null) return;

        int tick = server.getTickCount();
        PlayerState st = states.computeIfAbsent(player.getUUID(), k -> new PlayerState());

        // Steady VL decay every 5 seconds
        if (tick % 100 == 0) {
            if (st.reachVl > 0) st.reachVl--;
            if (st.killauraVl > 0) st.killauraVl--;
            if (st.flyVl > 0) st.flyVl--;
            if (st.speedVl > 0) st.speedVl--;
            if (st.nofallVl > 0) st.nofallVl--;
            if (st.badPacketVl > 0) st.badPacketVl--;
            if (st.blinkBurstCount > 0) st.blinkBurstCount--;
        }

        Vec3 pos = player.position();
        ServerLevel level = player.level();

        if (st.lastPos == null || st.lastLevel != level) {
            st.lastPos = pos;
            st.lastSafeGround = pos;
            st.lastLevel = level;
            st.lastTick = tick;
            st.graceUntilTick = Math.max(st.graceUntilTick, tick + 40);
            st.airTicks = 0;
            st.hoverTicks = 0;
            st.speedBurstTicks = 0;
            st.spoofGroundTicks = 0;
            return;
        }

        double dx = pos.x - st.lastPos.x;
        double dy = pos.y - st.lastPos.y;
        double dz = pos.z - st.lastPos.z;
        double horiz = Math.hypot(dx, dz);
        double totalDist = Math.sqrt(dx * dx + dy * dy + dz * dz);

        // O(1) 1-Hz circular behavior sample for opt-in auto-ban appeals (60 seconds rolling window)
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

        if (isExempt(player) || skipOp(server, player, cfg)) {
            st.lastPos = pos;
            st.lastSafeGround = pos;
            st.lastTick = tick;
            st.airTicks = 0;
            st.hoverTicks = 0;
            st.speedBurstTicks = 0;
            st.spoofGroundTicks = 0;
            return;
        }

        // 0. Low-CPU BadPackets check: impossible pitch (>90 deg) or non-finite coords
        float pitch = player.getXRot();
        if (!Float.isFinite(pitch) || Math.abs(pitch) > 90.05f || !Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z)) {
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

        // Large jump = server teleport or portal/respawn
        if (totalDist > 10.0) {
            st.lastPos = pos;
            st.lastSafeGround = pos;
            st.lastTick = tick;
            st.graceUntilTick = Math.max(st.graceUntilTick, tick + 40);
            st.airTicks = 0;
            st.hoverTicks = 0;
            st.speedBurstTicks = 0;
            st.spoofGroundTicks = 0;
            return;
        }

        if (player.hurtTime > 0 || inBossMovementExemption(player)) {
            st.graceUntilTick = Math.max(st.graceUntilTick, tick + 30);
        }

        boolean inGrace = tick < st.graceUntilTick
            || player.hasEffect(MobEffects.LEVITATION)
            || player.hasEffect(MobEffects.SLOW_FALLING)
            || player.onClimbable()
            || player.isInWater()
            || player.isInLava();

        // Low-CPU Blink/TP-Burst check (repeated 3.2..9.8 block single-tick horizontal jumps outside grace)
        if (!inGrace && horiz > 3.25 && horiz <= 10.0 && st.lastTick != tick) {
            int ping = player.connection == null ? 0 : player.connection.latency();
            if (ping < 280) {
                st.blinkBurstCount++;
                if (st.blinkBurstCount >= 3) {
                    st.speedVl += 6;
                    st.blinkBurstCount = 0;
                    String det = String.format(Locale.ROOT, "blinkJump=%.2f ping=%d vl=%d", horiz, ping, st.speedVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_BLINK", det); }
                    sink.onViolation(player, "MOVE_BLINK", det);
                    if (st.lastSafeGround != null) {
                        player.teleportTo(st.lastSafeGround.x, st.lastSafeGround.y, st.lastSafeGround.z);
                        pos = st.lastSafeGround;
                    }
                    if (st.speedVl >= SPEED_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_BLINK", "Чит на телепорт/ускорение (Blink / Timer)");
                    }
                }
            }
        }

        boolean supported = hasSupportAround(level, pos);

        if (supported) {
            st.lastSafeGround = pos;
            st.airTicks = 0;
            st.hoverTicks = 0;
            st.spoofGroundTicks = 0;
        } else if (!inGrace) {
            if (st.airTicks == 0) st.airStartY = st.lastPos.y;
            st.airTicks++;

            // 1. Fly / Air-Hover
            if (st.airTicks > 20 && dy >= -0.02) {
                st.hoverTicks++;
                if (st.hoverTicks >= 12) {
                    st.flyVl += 6;
                    st.hoverTicks = 0;
                    String det = "airTicks=" + st.airTicks + " dy=" + String.format(Locale.ROOT, "%.3f", dy) + " vl=" + st.flyVl;
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_FLY", det); }
                    sink.onViolation(player, "MOVE_FLY", det);
                    if (st.lastSafeGround != null) {
                        player.teleportTo(st.lastSafeGround.x, st.lastSafeGround.y, st.lastSafeGround.z);
                        pos = st.lastSafeGround;
                    }
                    if (st.flyVl >= FLY_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_FLY", "Чит на полёт (Fly / AirHover)");
                    }
                }
            } else if (dy < -0.15) {
                st.hoverTicks = Math.max(0, st.hoverTicks - 1);
            }

            // 2. NoFall / GroundSpoof
            double fallen = st.airStartY - pos.y;
            if (fallen > 4.5 && player.onGround()) {
                st.spoofGroundTicks++;
                if (st.spoofGroundTicks >= 4) {
                    st.nofallVl += 6;
                    st.spoofGroundTicks = 0;
                    String det = String.format(Locale.ROOT, "fallen=%.2f vl=%d", fallen, st.nofallVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_NOFALL", det); }
                    sink.onViolation(player, "MOVE_NOFALL", det);
                    if (st.nofallVl >= NOFALL_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_NOFALL", "Чит NoFall / GroundSpoof");
                    }
                }
            }
        }

        // 3. Extreme SpeedHack
        if (!inGrace && st.lastTick != tick) {
            double moveAttr = 0.10;
            try {
                moveAttr = Math.max(moveAttr, player.getAttributeValue(Attributes.MOVEMENT_SPEED));
            } catch (Throwable ignored) {
            }
            double speedMult = 1.0;
            MobEffectInstance eff = player.getEffect(MobEffects.SPEED);
            if (eff != null) speedMult += 0.25 * (eff.getAmplifier() + 1);
            if (player.hasEffect(MobEffects.DOLPHINS_GRACE)) speedMult += 0.8;
            double maxAllowed = Math.max(0.62, (moveAttr / 0.10) * 0.62) * speedMult;
            if (onSlipperyBlock(level, pos)) maxAllowed *= 1.65;
            if (horiz > maxAllowed * 1.95) {
                st.speedBurstTicks++;
                if (st.speedBurstTicks >= 5) {
                    st.speedVl += 5;
                    st.speedBurstTicks = 0;
                    String det = String.format(Locale.ROOT, "h=%.2f max=%.2f vl=%d", horiz, maxAllowed, st.speedVl);
                    synchronized (st.flagLog) { st.recordFlag(tick, "MOVE_SPEED", det); }
                    sink.onViolation(player, "MOVE_SPEED", det);
                    if (st.lastSafeGround != null) {
                        player.teleportTo(st.lastSafeGround.x, st.lastSafeGround.y, st.lastSafeGround.z);
                        pos = st.lastSafeGround;
                    }
                    if (st.speedVl >= SPEED_BAN_VL) {
                        sink.onAutoBan(player, "MOVE_SPEED", "Чит на скорость (SpeedHack)");
                    }
                }
            } else {
                st.speedBurstTicks = Math.max(0, st.speedBurstTicks - 1);
            }
        }

        st.lastPos = pos;
        st.lastTick = tick;
    }

    private static boolean hasSupportAround(ServerLevel level, Vec3 pos) {
        int baseX = (int) Math.floor(pos.x);
        int baseZ = (int) Math.floor(pos.z);
        int y0 = (int) Math.floor(pos.y - 0.1);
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
                            || bs.is(Blocks.SWEET_BERRY_BUSH) || bs.is(Blocks.POWDER_SNOW)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean onSlipperyBlock(ServerLevel level, Vec3 pos) {
        BlockPos bp = BlockPos.containing(pos.x, pos.y - 0.25, pos.z);
        BlockState bs = level.getBlockState(bp);
        return bs.is(Blocks.ICE) || bs.is(Blocks.PACKED_ICE) || bs.is(Blocks.BLUE_ICE)
            || bs.is(Blocks.FROSTED_ICE) || bs.is(Blocks.SOUL_SAND) || bs.is(Blocks.SOUL_SOIL)
            || bs.is(Blocks.SLIME_BLOCK);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
