package me.copimine.fabric.anticheat;

import com.google.gson.JsonObject;
import java.io.File;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;
import me.copimine.fabric.admin.AdminPrankEngine;
import me.copimine.fabric.event.RiftService;
import me.copimine.fabric.narcotics.NarcoticsModule;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * CopiMine R130 GrimAC 2.3.x Compatibility & Real-Time Flag Bridge.
 *
 * Uses safe reflection against GrimAPI 1.7.x (no hard compile-time dependency, zero crash if GrimAC is absent):
 *  1) Cancels ONLY matching false-positive GrimAC FlagEvents caused by legitimate server-authoritative
 *     CopiMine R129/R130 mechanics:
 *       - Voidtear phase blink (Shift+Jump & micro-shift)
 *       - Girion extended build reach (+2.0..+2.5), JumpBoost IV, SlowFalling & Levitation pulses
 *       - Feta / Chups raised step height (+0.5) & high-speed hops
 *       - SOS knockback resistance (+40%..+55%)
 *       - Kola underwater speed & submerged mining boost
 *       - Soulfire / Zhuzevo levitation pulses
 *       - Angel Wings flight / Creative / Spectator / mayfly
 *       - AdminPrankEngine physics pranks & End Rift boss arena knockbacks/grabs
 *  2) Streams EVERY real (non-exempt) GrimAC FlagEvent immediately into GrimLiveFeed so Player Dossier
 *     and the Website Live Alerts Center show flags in real time without waiting for SQLite polling.
 */
public final class GrimCompatBridge {
    private static final AtomicBoolean HOOKED = new AtomicBoolean();
    private static final AtomicLong SUPPRESSED_FP = new AtomicLong();
    private static final AtomicLong FORWARDED_FLAGS = new AtomicLong();
    private static final Map<UUID, Integer> BLINK_GRACE_UNTIL_TICK = new ConcurrentHashMap<>();

    private static volatile MinecraftServer activeServer;
    private static volatile String grimVersion = "";
    private static volatile Object registeredPlugin;
    private static volatile Object registeredEventBus;
    private static volatile MethodHandle mhUnregisterAll;
    private static volatile MethodHandle mhFlagGetUser;
    private static volatile MethodHandle mhFlagGetCheck;
    private static volatile MethodHandle mhFlagGetViolations;
    private static volatile MethodHandle mhFlagGetVerbose;
    private static volatile MethodHandle mhFlagSetCancelled;
    private static volatile MethodHandle mhUserGetUniqueId;
    private static volatile MethodHandle mhUserGetName;
    private static volatile MethodHandle mhCheckGetName;

    private GrimCompatBridge() {}

    /** Called by NarcoticsModule right before Voidtear phase-blink teleportTo(). */
    public static void grantBlinkGrace(UUID playerId, int untilTick) {
        if (playerId == null) return;
        BLINK_GRACE_UNTIL_TICK.merge(playerId, untilTick, Math::max);
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId != null) BLINK_GRACE_UNTIL_TICK.remove(playerId);
    }

    public static boolean isHooked() {
        return HOOKED.get();
    }

    public static long suppressedCount() {
        return SUPPRESSED_FP.get();
    }

    public static long forwardedCount() {
        return FORWARDED_FLAGS.get();
    }

    public static JsonObject statusJson() {
        JsonObject o = new JsonObject();
        o.addProperty("hooked", HOOKED.get());
        o.addProperty("grimVersion", grimVersion);
        o.addProperty("suppressedFp", SUPPRESSED_FP.get());
        o.addProperty("forwardedFlags", FORWARDED_FLAGS.get());
        return o;
    }

    public static synchronized void attach(MinecraftServer server) {
        if (activeServer != null && activeServer != server) detach();
        activeServer = server;
        if (HOOKED.get()) return;
        try {
            Class<?> providerCls = Class.forName("ac.grim.grimac.api.GrimAPIProvider");
            Class<?> apiIface = Class.forName("ac.grim.grimac.api.GrimAbstractAPI");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            try {
                MethodHandle mhGet = lookup.findStatic(providerCls, "get", MethodType.methodType(apiIface));
                Object api = mhGet.invoke();
                if (api != null) {
                    subscribeApi(server, api);
                    return;
                }
            } catch (Throwable ignored) {
                // GrimAC may finish initializing slightly after SERVER_STARTED; fall back to getAsync().
            }
            MethodHandle mhGetAsync = lookup.findStatic(providerCls, "getAsync", MethodType.methodType(CompletableFuture.class));
            Object futObj = mhGetAsync.invoke();
            if (futObj instanceof CompletableFuture<?> fut) {
                fut.thenAccept(api -> {
                    if (api != null && activeServer != null) {
                        subscribeApi(server, api);
                    }
                });
            }
        } catch (ClassNotFoundException ignored) {
            // GrimAC not installed in this environment (e.g., headless unit server without GrimAC).
        } catch (Throwable ex) {
            System.err.println("COPIMINE_GRIM_COMPAT_ATTACH_WARN " + ex.getMessage());
        }
    }

    public static synchronized void detach() {
        try {
            Object bus = registeredEventBus;
            Object plugin = registeredPlugin;
            MethodHandle unreg = mhUnregisterAll;
            if (bus != null && plugin != null && unreg != null) {
                unreg.invoke(bus, plugin);
            }
        } catch (Throwable ignored) {
        }
        registeredEventBus = null;
        registeredPlugin = null;
        mhUnregisterAll = null;
        activeServer = null;
        grimVersion = "";
        HOOKED.set(false);
        BLINK_GRACE_UNTIL_TICK.clear();
    }

    private static synchronized void subscribeApi(MinecraftServer owner, Object api) {
        if (owner == null || owner != activeServer || HOOKED.get() || api == null) return;
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> apiIface = Class.forName("ac.grim.grimac.api.GrimAbstractAPI");
            Class<?> busIface = Class.forName("ac.grim.grimac.api.event.EventBus");
            Class<?> pluginIface = Class.forName("ac.grim.grimac.api.plugin.GrimPlugin");
            Class<?> basicPluginCls = Class.forName("ac.grim.grimac.api.plugin.BasicGrimPlugin");
            Class<?> flagEventCls = Class.forName("ac.grim.grimac.api.event.events.FlagEvent");
            Class<?> listenerIface = Class.forName("ac.grim.grimac.api.event.GrimEventListener");
            Class<?> userIface = Class.forName("ac.grim.grimac.api.GrimUser");
            Class<?> checkIface = Class.forName("ac.grim.grimac.api.AbstractCheck");

            // Use MethodHandles directly on GrimAPI interfaces instead of Class.getMethod() so JVM
            // never resolves unrelated Bukkit-only overloads like getGrimUser(org.bukkit.entity.Player).
            try {
                MethodHandle mhVer = lookup.findVirtual(apiIface, "getGrimVersion", MethodType.methodType(String.class));
                Object v = mhVer.invoke(api);
                grimVersion = v == null ? "" : String.valueOf(v);
            } catch (Throwable ignored) {
            }

            mhFlagGetUser = lookup.findVirtual(flagEventCls, "getUser", MethodType.methodType(userIface));
            mhFlagGetCheck = lookup.findVirtual(flagEventCls, "getCheck", MethodType.methodType(checkIface));
            mhFlagGetViolations = lookup.findVirtual(flagEventCls, "getViolations", MethodType.methodType(double.class));
            mhFlagGetVerbose = lookup.findVirtual(flagEventCls, "getVerbose", MethodType.methodType(String.class));
            mhFlagSetCancelled = lookup.findVirtual(flagEventCls, "setCancelled", MethodType.methodType(void.class, boolean.class));
            mhUserGetUniqueId = lookup.findVirtual(userIface, "getUniqueId", MethodType.methodType(UUID.class));
            mhUserGetName = lookup.findVirtual(userIface, "getName", MethodType.methodType(String.class));
            mhCheckGetName = lookup.findVirtual(checkIface, "getCheckName", MethodType.methodType(String.class));

            MethodHandle mhNewPlugin = lookup.findConstructor(
                basicPluginCls,
                MethodType.methodType(void.class, Logger.class, File.class, String.class, String.class, Collection.class)
            );
            Object plugin = mhNewPlugin.invoke(
                Logger.getLogger("CopiMine-GrimCompat"),
                new File("config/copimine"),
                "R130",
                "CopiMine R130 GrimAC Elixir & Artifact Compatibility Bridge",
                List.of("CopiMine")
            );

            Object listener = Proxy.newProxyInstance(
                listenerIface.getClassLoader(),
                new Class<?>[] { listenerIface },
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> "CopiMine Grim listener";
                        };
                    }
                    if (activeServer == owner && registeredPlugin == plugin && "handle".equals(method.getName()) && args != null && args.length == 1 && args[0] != null) {
                        onFlagEventReflect(args[0]);
                    }
                    return null;
                }
            );

            MethodHandle mhGetBus = lookup.findVirtual(apiIface, "getEventBus", MethodType.methodType(busIface));
            Object bus = mhGetBus.invoke(api);
            MethodHandle mhSub = lookup.findVirtual(
                busIface,
                "subscribe",
                MethodType.methodType(void.class, pluginIface, Class.class, listenerIface)
            );
            mhUnregisterAll = lookup.findVirtual(
                busIface,
                "unregisterAllListeners",
                MethodType.methodType(void.class, pluginIface)
            );
            mhSub.invoke(bus, plugin, flagEventCls, listener);

            registeredPlugin = plugin;
            registeredEventBus = bus;
            HOOKED.set(true);
            System.out.println("COPIMINE_GRIM_COMPAT_READY grimVersion=" + grimVersion);
        } catch (Throwable ex) {
            System.err.println("COPIMINE_GRIM_COMPAT_SUB_WARN " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private static void onFlagEventReflect(Object event) {
        try {
            Object user = mhFlagGetUser.invoke(event);
            Object check = mhFlagGetCheck.invoke(event);
            if (user == null || check == null) return;
            UUID uid = (UUID) mhUserGetUniqueId.invoke(user);
            String playerName = String.valueOf(mhUserGetName.invoke(user));
            String checkName = String.valueOf(mhCheckGetName.invoke(check));
            double vl = (double) mhFlagGetViolations.invoke(event);
            String verbose = "";
            try {
                Object vObj = mhFlagGetVerbose.invoke(event);
                if (vObj != null) verbose = String.valueOf(vObj);
            } catch (Throwable ignored) {
            }

            MinecraftServer srv = activeServer;
            ServerPlayer sp = (srv != null && uid != null) ? srv.getPlayerList().getPlayer(uid) : null;
            if (sp != null && shouldExemptCheck(srv, sp, checkName)) {
                mhFlagSetCancelled.invoke(event, true);
                SUPPRESSED_FP.incrementAndGet();
                return;
            }
            FORWARDED_FLAGS.incrementAndGet();
            GrimLiveFeed.recordRealtimeFlag(uid, playerName, checkName, vl, verbose);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Authoritative, directly testable compatibility check deciding whether a GrimAC check flag
     * is caused by a legitimate server-side CopiMine R130 elixir, artifact, prank, or boss mechanic.
     * NEVER trusts client claims and NEVER exempts unrelated checks (e.g., KillAura / BadPackets during Feta).
     */
    public static boolean shouldExemptCheck(MinecraftServer server, ServerPlayer p, String rawCheckName) {
        if (p == null || rawCheckName == null || rawCheckName.isBlank()) return false;
        String chk = rawCheckName.trim().toLowerCase(Locale.ROOT);
        UUID uid = p.getUUID();
        int tick = server == null ? 0 : server.getTickCount();

        boolean isMovement = chk.contains("simulation") || chk.contains("nofall") || chk.contains("groundspoof")
            || chk.contains("phase") || chk.contains("step") || chk.contains("water") || chk.contains("vehicle");
        // Game physics affects movement, never packet order or the client clock.
        if (chk.contains("timer") || chk.contains("packetorder") || chk.contains("badpackets")) return false;
        boolean isReach = chk.startsWith("reach") || chk.startsWith("blockreach");
        boolean isKb = chk.contains("knockback") || chk.contains("explosion") || chk.contains("velocity");
        boolean isBreak = chk.startsWith("fastbreak");

        // 1. Authorized Flight (Creative, Spectator, Angel Wings, mayfly)
        if (isMovement) {
            if (p.isCreative() || p.isSpectator() || p.getAbilities().mayfly || FlightExemptionTracker.hasAngelWingsFlight(uid)) {
                return true;
            }
        }

        // 2. Active AdminPrankEngine physics (space launch, moon gravity, trampoline, dejavu)
        if (isMovement || isKb) {
            try {
                if (AdminPrankEngine.isRunning(uid)) return true;
            } catch (Throwable ignored) {
            }
        }

        // 3. Active End Rift Boss fight (grab-throws, implosion pull, geysers, chains, cinematics)
        if (isMovement || isKb) {
            try {
                RiftService rift = RiftService.get();
                if (rift != null && rift.active() && rift.bossParticipant(p)) return true;
            } catch (Throwable ignored) {
            }
        }

        // 4. Voidtear phase-blink grace window (covers Shift+Jump forward blink and micro-shift)
        Integer blinkUntil = BLINK_GRACE_UNTIL_TICK.get(uid);
        if (blinkUntil != null) {
            if (server != null && tick < blinkUntil) {
                if (isMovement) return true;
            } else {
                BLINK_GRACE_UNTIL_TICK.remove(uid, blinkUntil);
            }
        }

        // 5. Active R129/R130 Alchemy Elixirs (strictly scoped to the specific modified attribute/physics!)
        NarcoticsModule.Narcotic activeTrip = NarcoticsModule.activeType(uid);
        if (activeTrip != null) {
            switch (activeTrip) {
                case VOIDTEAR -> {
                    if (isMovement) return true;
                }
                case GIRION -> {
                    if (isReach || isMovement) return true;
                }
                case FETA, CHUPS -> {
                    if (chk.contains("simulation") || chk.contains("step") || chk.contains("groundspoof")) return true;
                }
                case SOS -> {
                    if (isKb) return true;
                }
                case KOLA -> {
                    if (chk.contains("simulation") || chk.contains("water") || isBreak) return true;
                }
                case SOULFIRE, ZHUZEVO -> {
                    if (chk.contains("simulation") || chk.contains("nofall") || chk.contains("groundspoof")) return true;
                }
                default -> {}
            }
        }

        // 6. Server-authoritative transient attributes (even if granted by admin commands or other artifacts)
        try {
            if (isReach && p.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE) > 4.6) return true;
            if (isKb && p.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) >= 0.35) return true;
            if ((chk.contains("step") || chk.contains("simulation")) && p.getAttributeValue(Attributes.STEP_HEIGHT) > 0.65) return true;
        } catch (Throwable ignored) {
        }

        return false;
    }

    /** Direct test helper simulating a GrimAC flag evaluation (returns true if suppressed as FP, false if forwarded). */
    public static boolean handleSyntheticFlagForTest(
            MinecraftServer server, ServerPlayer player, String checkName, double vl, String verbose) {
        if (player == null) return false;
        if (shouldExemptCheck(server, player, checkName)) {
            SUPPRESSED_FP.incrementAndGet();
            return true;
        }
        FORWARDED_FLAGS.incrementAndGet();
        GrimLiveFeed.recordRealtimeFlag(player.getUUID(), player.getGameProfile().name(), checkName, vl, verbose);
        return false;
    }
}
