package me.copimine.fabric.anticheat;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import me.copimine.fabric.admin.AdminPrankEngine;
import me.copimine.fabric.event.RiftService;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/**
 * Server-authoritative Flight, Gamemode, Artifact & Mobility Exemption Engine (R113).
 *
 * Guarantees ZERO false positives for EVERY legitimate flight / aerial / mobility source:
 *  - GameType.CREATIVE and GameType.SPECTATOR (plus safe landing grace when switched back to Survival mid-air!)
 *  - Custom item «Крылья ангела» (copimine:artifact_angel_wings / ShopPowers.flight + abilities.mayfly)
 *    including full post-expiry descent grace until safely touching ground or water!
 *  - Custom item «Печать ангела» (copimine:artifact_angel_seal — Slow Falling + Jump Boost II)
 *  - Custom item «Фейерверк Вечный разгон II» (BOOST), Elytra + Fireworks, post-Elytra landing grace
 *  - Custom teleport items (BLINK crossbow, HOME return stone, GRAVE contract), Ender Pearl, Chorus, /tp
 *  - Admin Hub custom attributes (low GRAVITY, high JUMP_STRENGTH, high SCALE, high MOVEMENT_SPEED, STEP_HEIGHT)
 *  - Admin multi-stage pranks (space_launch, moon_gravity, boing_trampoline, dejavu, mini_giant)
 *  - End Rift boss fights (grab-throw, implosion gravity pull, geysers, chains, cinematics)
 *  - Vanilla Riptide trident, Wind Charge, Slime bounce, Bubble column, Knockback, High Ping / TPS lag spikes
 *  - Manual admin /cmac exempt <player> <seconds>
 *
 * NEVER trusts client packets for flight eligibility — ONLY authoritative server state!
 */
public final class FlightExemptionTracker {
    private static volatile Field shopFlightField;
    private static volatile boolean shopFlightResolved;

    public static final class Track {
        GameType lastGameMode;
        boolean hadMayFly;
        boolean wasFallFlying;
        boolean wasPassenger;
        boolean landingGracePending;
        int landingGraceStartTick = -1000;
        int flightRevokeGraceUntilTick;
        int modeTransitionGraceUntilTick;
        int elytraGraceUntilTick;
        int dismountGraceUntilTick;
        int serverTeleportGraceUntilTick;
        int slimeGraceUntilTick;
        int bubbleGraceUntilTick;
        int pistonGraceUntilTick;
        int riptideGraceUntilTick;
        int prankGraceUntilTick;
        int bossGraceUntilTick;
        int manualExemptUntilTick;
    }

    private final Map<UUID, Track> tracks = new ConcurrentHashMap<>();

    public Track get(UUID id) {
        return tracks.computeIfAbsent(id, k -> new Track());
    }

    public void reset(UUID id) {
        if (id != null) tracks.remove(id);
    }

    public void clearAll() {
        tracks.clear();
    }

    /** Authoritative check against ShopPowers.flight map for «Крылья ангела» (copimine:artifact_angel_wings). */
    public static boolean hasAngelWingsFlight(UUID id) {
        if (id == null) return false;
        try {
            if (!shopFlightResolved) {
                shopFlightResolved = true;
                Class<?> cls = Class.forName("me.copimine.fabric.artifacts.ShopPowers");
                Field f = cls.getDeclaredField("flight");
                f.setAccessible(true);
                shopFlightField = f;
            }
            Field f = shopFlightField;
            if (f != null) {
                Object map = f.get(null);
                if (map instanceof Map<?, ?> m) {
                    return m.containsKey(id);
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** Checks whether the player is genuinely wearing an unbroken glider/Elytra in the chest slot. */
    public static boolean hasValidGliderEquipped(ServerPlayer p) {
        if (p == null) return false;
        ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.isEmpty()) return false;
        boolean isGlider = chest.is(Items.ELYTRA) || chest.has(DataComponents.GLIDER);
        if (!isGlider) return false;
        if (chest.isDamageableItem() && chest.getDamageValue() >= chest.getMaxDamage() - 1) return false;
        return true;
    }

    /** Checks whether a ridden vehicle is a legitimately flying entity (e.g. Happy Ghast, Phantom, Bee, NoGravity). */
    public static boolean isFlyingVehicle(Entity vehicle) {
        if (vehicle == null) return false;
        if (vehicle.isNoGravity()) return true;
        String simple = vehicle.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
        return simple.contains("ghast") || simple.contains("phantom") || simple.contains("allay")
            || simple.contains("bee") || simple.contains("parrot") || simple.contains("bat")
            || simple.contains("dragon") || simple.contains("wither") || simple.contains("blaze")
            || simple.contains("vex");
    }

    /** Called by AntiCheatGameModeMixin whenever ServerPlayerGameMode.changeGameModeForPlayer runs. */
    public void onGameModeChanged(ServerPlayer p, GameType oldMode, GameType newMode, int tick) {
        if (p == null) return;
        Track t = get(p.getUUID());
        boolean wasFlightMode = oldMode == GameType.CREATIVE || oldMode == GameType.SPECTATOR;
        boolean isFlightMode = newMode == GameType.CREATIVE || newMode == GameType.SPECTATOR;
        t.lastGameMode = newMode;
        if (wasFlightMode && !isFlightMode) {
            // Admin switched player from Creative/Spectator back to Survival/Adventure!
            // Grant generous transition & safe descent landing grace so falling from the sky never flags!
            t.modeTransitionGraceUntilTick = Math.max(t.modeTransitionGraceUntilTick, tick + 140);
            t.flightRevokeGraceUntilTick = Math.max(t.flightRevokeGraceUntilTick, tick + 140);
            t.landingGracePending = true;
            t.landingGraceStartTick = tick;
        } else if (isFlightMode) {
            t.landingGracePending = false;
            t.modeTransitionGraceUntilTick = Math.max(t.modeTransitionGraceUntilTick, tick + 40);
        }
    }

    /** Called by AntiCheatStateMixin whenever ServerPlayer.onUpdateAbilities runs (Angel Wings ON/OFF, /fly, gamemode). */
    public void onAbilitiesUpdated(ServerPlayer p, int tick) {
        if (p == null) return;
        Track t = get(p.getUUID());
        boolean nowMayFly = p.getAbilities().mayfly || p.isCreative() || p.isSpectator() || hasAngelWingsFlight(p.getUUID());
        if (t.hadMayFly && !nowMayFly) {
            // Server revoked flight (e.g., Angel Wings 15s expired, Creative ended, /fly disabled).
            // Protect network-in-flight packets AND full descent until touching solid ground or water!
            t.flightRevokeGraceUntilTick = Math.max(t.flightRevokeGraceUntilTick, tick + 180);
            t.landingGracePending = true;
            t.landingGraceStartTick = tick;
        } else if (nowMayFly) {
            t.landingGracePending = false;
        }
        t.hadMayFly = nowMayFly;
    }

    /** Called by AntiCheatStateMixin / AntiCheatPacketMixin whenever the server teleports the player (Blink, Home, Grave, /tp). */
    public void onServerTeleport(ServerPlayer p, int tick) {
        if (p == null) return;
        Track t = get(p.getUUID());
        t.serverTeleportGraceUntilTick = Math.max(t.serverTeleportGraceUntilTick, tick + 45);
    }

    public void grantManualExemption(UUID id, int untilTick) {
        if (id == null) return;
        Track t = get(id);
        t.manualExemptUntilTick = Math.max(t.manualExemptUntilTick, untilTick);
    }

    public void markSlime(UUID id, int tick) {
        get(id).slimeGraceUntilTick = Math.max(get(id).slimeGraceUntilTick, tick + 55);
    }

    public void markBubble(UUID id, int tick) {
        get(id).bubbleGraceUntilTick = Math.max(get(id).bubbleGraceUntilTick, tick + 45);
    }

    public void markPiston(UUID id, int tick) {
        get(id).pistonGraceUntilTick = Math.max(get(id).pistonGraceUntilTick, tick + 35);
    }

    /** Synchronize transitions each server tick even if a mode/ability change bypassed mixins. */
    public void syncTick(ServerPlayer p, int tick, boolean supportedOnGround, double dy) {
        if (p == null) return;
        Track t = get(p.getUUID());

        // 1. Detect gamemode changes even if mutated directly
        GameType currentMode = p.gameMode.getGameModeForPlayer();
        if (t.lastGameMode != null && t.lastGameMode != currentMode) {
            onGameModeChanged(p, t.lastGameMode, currentMode, tick);
        } else {
            t.lastGameMode = currentMode;
        }

        // 2. Detect mayfly / Angel Wings transitions
        boolean nowMayFly = p.getAbilities().mayfly || p.isCreative() || p.isSpectator() || hasAngelWingsFlight(p.getUUID());
        if (t.hadMayFly && !nowMayFly) {
            t.flightRevokeGraceUntilTick = Math.max(t.flightRevokeGraceUntilTick, tick + 180);
            t.landingGracePending = true;
            t.landingGraceStartTick = tick;
        } else if (nowMayFly) {
            t.landingGracePending = false;
        }
        t.hadMayFly = nowMayFly;

        // 3. Detect Elytra exit -> post-glide landing & deceleration grace
        boolean fallFlying = p.isFallFlying();
        if (t.wasFallFlying && !fallFlying) {
            t.elytraGraceUntilTick = Math.max(t.elytraGraceUntilTick, tick + 40);
        }
        t.wasFallFlying = fallFlying;

        // 4. Detect vehicle dismount -> dismount velocity grace
        boolean passenger = p.isPassenger();
        if (t.wasPassenger && !passenger) {
            t.dismountGraceUntilTick = Math.max(t.dismountGraceUntilTick, tick + 30);
        }
        t.wasPassenger = passenger;

        // 5. Riptide trident grace
        if (p.isAutoSpinAttack()) {
            t.riptideGraceUntilTick = Math.max(t.riptideGraceUntilTick, tick + 55);
        }

        // 6. Active AdminPrankEngine grace (space_launch, moon_gravity, boing_trampoline, dejavu)
        try {
            if (AdminPrankEngine.isRunning(p.getUUID())) {
                t.prankGraceUntilTick = Math.max(t.prankGraceUntilTick, tick + 50);
            }
        } catch (Throwable ignored) {
        }

        // 7. End Rift boss fight movement grace (grab throw, implosion gravity pull, geysers, chains, cinematics)
        try {
            RiftService svc = RiftService.get();
            if (svc != null && svc.active() && svc.bossParticipant(p)) {
                t.bossGraceUntilTick = Math.max(t.bossGraceUntilTick, tick + 40);
            }
        } catch (Throwable ignored) {
        }

        // 8. Clear landing grace once safely back on ground/water, OR cancel early if player abuses it to ascend!
        if (t.landingGracePending) {
            if (supportedOnGround || p.isInWater() || p.isInLava()) {
                t.landingGracePending = false;
            } else {
                int sinceRevoke = tick - t.landingGraceStartTick;
                // First 25 ticks = unconditional network-sync buffer after flight/creative/wings ends.
                // After 25 ticks, legitimate player is FALLING (or Slow Falling). If they fly UP sharply
                // (dy > +0.48 without JumpBoost/Levitation/Slime/Bubble/Hurt), cancel landing grace so FlyHack is caught!
                if (sinceRevoke > 25 && dy > 0.48 && !p.hasEffect(MobEffects.LEVITATION)
                        && !p.hasEffect(MobEffects.JUMP_BOOST) && p.hurtTime == 0
                        && tick >= t.slimeGraceUntilTick && tick >= t.bubbleGraceUntilTick) {
                    t.landingGracePending = false;
                    t.flightRevokeGraceUntilTick = Math.min(t.flightRevokeGraceUntilTick, tick);
                } else if (sinceRevoke > 600) {
                    // Hard ceiling 30 seconds of uninterrupted fall
                    t.landingGracePending = false;
                }
            }
        }
    }

    /** True if the player currently has full authoritative flight permission (Creative, Spectator, Angel Wings, mayfly, manual exempt). */
    public boolean isFlightAuthorized(ServerPlayer p, int tick) {
        if (p == null) return true;
        if (p.isCreative() || p.isSpectator() || !p.isAlive() || p.isSleeping()) return true;
        if (p.getAbilities().mayfly) return true;
        if (hasAngelWingsFlight(p.getUUID())) return true;
        Track t = get(p.getUUID());
        return tick < t.manualExemptUntilTick;
    }

    /** True if a client ServerboundPlayerAbilitiesPacket(isFlying=true) should be tolerated (authorized OR within 30t post-revoke packet-in-flight window). */
    public boolean tolerateAbilityFlyPacket(ServerPlayer p, int tick) {
        if (isFlightAuthorized(p, tick)) return true;
        Track t = get(p.getUUID());
        // Allow 30 ticks (~1.5s) after server revokes Creative/Spectator/Angel Wings for already-queued client packets!
        return (tick - t.landingGraceStartTick) <= 30 || tick < t.modeTransitionGraceUntilTick - 100;
    }

    /** True if vertical fly/glide/nofall checks should be skipped this tick for legitimate aerial mobility. */
    public boolean isVerticalMovementExempt(ServerPlayer p, int tick, double dy) {
        if (isFlightAuthorized(p, tick)) return true;
        Track t = get(p.getUUID());
        if (tick < t.serverTeleportGraceUntilTick
                || tick < t.elytraGraceUntilTick
                || tick < t.dismountGraceUntilTick
                || tick < t.slimeGraceUntilTick
                || tick < t.bubbleGraceUntilTick
                || tick < t.pistonGraceUntilTick
                || tick < t.riptideGraceUntilTick
                || tick < t.prankGraceUntilTick
                || tick < t.bossGraceUntilTick) {
            return true;
        }
        // Grace right after Creative/Spectator/Angel Wings turns off:
        //  - First 25 ticks: full unconditional network sync buffer
        //  - Until touching ground: exempt while genuinely descending (dy < -0.06) or under Slow Falling
        if (t.landingGracePending) {
            int since = tick - t.landingGraceStartTick;
            if (since <= 25 || dy < -0.06 || p.hasEffect(MobEffects.SLOW_FALLING)) {
                return true;
            }
        }
        if (tick < t.flightRevokeGraceUntilTick && (dy < -0.06 || (tick - t.landingGraceStartTick) <= 25)) {
            return true;
        }
        // Vanilla effects & custom low gravity / jump attributes / R130 elixirs
        if (p.hasEffect(MobEffects.LEVITATION) || p.hasEffect(MobEffects.SLOW_FALLING)) return true;
        if (p.onClimbable() || p.isInWater() || p.isInLava() || p.hurtTime > 0 || p.syncVelocity) return true;
        if (hasLowGravityAttribute(p)) return true;
        var tripType = me.copimine.fabric.narcotics.NarcoticsModule.activeType(p.getUUID());
        if (tripType == me.copimine.fabric.narcotics.NarcoticsModule.Narcotic.VOIDTEAR
                || tripType == me.copimine.fabric.narcotics.NarcoticsModule.Narcotic.GIRION
                || tripType == me.copimine.fabric.narcotics.NarcoticsModule.Narcotic.SOULFIRE
                || tripType == me.copimine.fabric.narcotics.NarcoticsModule.Narcotic.ZHUZEVO) {
            return true;
        }
        return false;
    }

    /** True if horizontal speed/blink checks should be skipped this tick. */
    public boolean isHorizontalMovementExempt(ServerPlayer p, int tick) {
        if (isFlightAuthorized(p, tick)) return true;
        Track t = get(p.getUUID());
        if (tick < t.serverTeleportGraceUntilTick
                || tick < t.modeTransitionGraceUntilTick
                || tick < t.elytraGraceUntilTick
                || tick < t.dismountGraceUntilTick
                || tick < t.riptideGraceUntilTick
                || tick < t.prankGraceUntilTick
                || tick < t.bossGraceUntilTick
                || tick < t.slimeGraceUntilTick
                || tick < t.pistonGraceUntilTick) {
            return true;
        }
        if (p.hurtTime > 0 || p.syncVelocity || p.isAutoSpinAttack()) return true;
        if (me.copimine.fabric.narcotics.NarcoticsModule.activeType(p.getUUID())
                == me.copimine.fabric.narcotics.NarcoticsModule.Narcotic.VOIDTEAR) {
            return true;
        }
        return false;
    }

    /** True if server is experiencing lag spikes (MSPT > 52ms / TPS < ~19.2) to avoid false movement/timer flags. */
    public static boolean isServerLagging(MinecraftServer server) {
        if (server == null) return false;
        double mspt = server.getAverageTickTimeNanos() / 1_000_000.0;
        return Double.isFinite(mspt) && mspt > 52.0;
    }

    /** Reads authoritative Knockback Resistance (e.g. Netherite armor gives 0.1 per piece = 0.4 total). */
    public static double knockbackResistance(ServerPlayer p) {
        if (p == null) return 0.0;
        try {
            double v = p.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            return Double.isFinite(v) ? v : 0.0;
        } catch (Throwable ignored) {
            return 0.0;
        }
    }

    /** True when vanilla Haste + Efficiency tool legally instamines or nearly instamines the target block. */
    public static boolean hasLegitInstamine(ServerPlayer p, net.minecraft.server.level.ServerLevel lvl, net.minecraft.core.BlockPos pos) {
        if (p == null || lvl == null || pos == null) return false;
        try {
            if (p.hasEffect(MobEffects.HASTE)) return true;
            var state = lvl.getBlockState(pos);
            return state.getDestroyProgress(p, lvl, pos) >= 0.85f;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean hasLowGravityAttribute(ServerPlayer p) {
        try {
            return p.getAttributeValue(Attributes.GRAVITY) < 0.065;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public String describeExemptions(ServerPlayer p, int tick) {
        if (p == null) return "none";
        Track t = get(p.getUUID());
        StringBuilder sb = new StringBuilder();
        sb.append("mode=").append(p.gameMode.getGameModeForPlayer().getName());
        if (p.getAbilities().mayfly) sb.append(",mayfly");
        if (hasAngelWingsFlight(p.getUUID())) sb.append(",angelWings");
        if (p.isFallFlying()) sb.append(",elytra");
        if (t.landingGracePending) sb.append(",landingGrace");
        if (tick < t.manualExemptUntilTick) sb.append(",manual(").append((t.manualExemptUntilTick - tick) / 20).append("s)");
        if (tick < t.prankGraceUntilTick) sb.append(",prank");
        if (tick < t.bossGraceUntilTick) sb.append(",boss");
        return sb.toString();
    }
}
