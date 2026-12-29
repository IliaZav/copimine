package me.copimine.fabric.narcotics;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import me.copimine.fabric.Panel;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.brew.BrewPalette;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * R111 Admin bridge inside me.copimine.fabric.narcotics for controlling real native
 * narcotic trips, GLSL shaders, VoiceChat DSP, tolerance/withdrawal, and drug items.
 */
public final class NarcoticsAdminApi {
    private static volatile Field tripsField;
    private static volatile Method clearTripMethod;
    private static volatile Method durationForMethod;
    private static volatile Method tripModeMethod;
    private static volatile Method applyInitialMethod;
    private static volatile Method sendTripVisualMethod;

    private NarcoticsAdminApi() {}

    @SuppressWarnings("unchecked")
    private static Map<UUID, NarcoticsModule.Trip> tripsMap() {
        try {
            Field f = tripsField;
            if (f == null) {
                f = NarcoticsModule.class.getDeclaredField("trips");
                f.setAccessible(true);
                tripsField = f;
            }
            return (Map<UUID, NarcoticsModule.Trip>) f.get(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findMethod(String name, int params) throws Exception {
        for (Method m : NarcoticsModule.class.getDeclaredMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == params) {
                m.setAccessible(true);
                return m;
            }
        }
        throw new NoSuchMethodException(name + "/" + params);
    }

    private static void invokeClearTrip(MinecraftServer server, UUID uuid, NarcoticsModule.Trip trip) {
        if (trip == null) return;
        try {
            Method m = clearTripMethod;
            if (m == null) clearTripMethod = m = findMethod("clearTrip", 3);
            m.invoke(null, server, uuid, trip);
        } catch (Throwable ignored) {}
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void resetToleranceAttachment(ServerPlayer target) {
        try {
            Field df = ElixirTolerance.class.getDeclaredField("DATA");
            df.setAccessible(true);
            Field zf = ElixirTolerance.class.getDeclaredField("ZERO");
            zf.setAccessible(true);
            var type = (net.fabricmc.fabric.api.attachment.v1.AttachmentType) df.get(null);
            Object zero = zf.get(null);
            if (type != null && zero != null) {
                ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) (Object) target).setAttached(type, zero);
            }
        } catch (Throwable ignored) {}
    }

    /** Clears active narcotic trip, client shader, VoiceChat DSP distortion, and optionally withdrawal/tolerance. */
    public static String clearTrip(MinecraftServer server, ServerPlayer target, boolean fullDetox) {
        boolean hadTrip = false;
        Map<UUID, NarcoticsModule.Trip> map = tripsMap();
        if (map != null) {
            NarcoticsModule.Trip old = map.remove(target.getUUID());
            if (old != null) {
                hadTrip = true;
                invokeClearTrip(server, target.getUUID(), old);
            }
        }
        try { Panel.show(target, "trip", "RESET"); } catch (Throwable ignored) {}
        var clearPkt = new Protocol.TripVisual(target.getId(), target.getUUID(), "NONE", 0);
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer == target || (viewer.level() == target.level() && viewer.distanceToSqr(target) <= 4096.0)) {
                if (ServerPlayNetworking.canSend(viewer, Protocol.TripVisual.ID)) {
                    ServerPlayNetworking.send(viewer, clearPkt);
                }
            }
        }
        target.removeAllEffects();
        if (fullDetox) {
            ElixirTolerance.clear(target);
            resetToleranceAttachment(target);
            return "Полный детокс выполнен для " + target.getGameProfile().name()
                + (hadTrip ? " (трип и ломка сняты)." : " (эффекты и нагрузка сняты).");
        }
        return hadTrip
            ? "Эффект вещества снят: " + target.getGameProfile().name()
            : "Активного трипа не было; эффекты и шейдер сброшены: " + target.getGameProfile().name();
    }

    /** Triggers an authentic CopiMine narcotic trip (GLSL shader, VoiceChat DSP, particles, buffs) on target. */
    public static String applyTrip(MinecraftServer server, ServerPlayer target, String drugId) {
        NarcoticsModule.DrugItem item = resolveDrug(drugId);
        if (item == null) return null;
        try {
            Map<UUID, NarcoticsModule.Trip> map = tripsMap();
            if (map == null) return null;
            NarcoticsModule.Trip old = map.remove(target.getUUID());
            if (old != null) {
                invokeClearTrip(server, target.getUUID(), old);
                try { Panel.show(target, "trip", "RESET"); } catch (Throwable ignored) {}
            }
            int strain = ElixirTolerance.dose(target, item.id(), false, BrewPalette.tint(item.id()));
            NarcoticsModule.Narcotic type = item.type();
            if (durationForMethod == null) durationForMethod = findMethod("durationFor", 1);
            if (tripModeMethod == null) tripModeMethod = findMethod("tripMode", 1);
            if (applyInitialMethod == null) applyInitialMethod = findMethod("applyInitialEffects", 3);
            if (sendTripVisualMethod == null) sendTripVisualMethod = findMethod("sendTripVisual", 4);

            int baseDur = (int) durationForMethod.invoke(null, type);
            float strainMult = strain >= 3 ? 0.5f : (strain >= 2 ? 0.75f : 1.0f);
            int length = Math.max(80, Math.round(baseDur * strainMult));
            NarcoticsModule.Trip trip = new NarcoticsModule.Trip(target, length, null, type, 100, strain);
            map.put(target.getUUID(), trip);
            applyInitialMethod.invoke(null, target, type, baseDur);
            String mode = (String) tripModeMethod.invoke(null, type);
            sendTripVisualMethod.invoke(null, target, mode, length, true);
            return "Наложен эффект «" + NarcoticsModule.nameOf(item.id()) + "» на " + target.getGameProfile().name();
        } catch (Throwable t) {
            return null;
        }
    }

    /** Gives the actual narcotic item directly into the player's main hand ("в лапку") or inventory. */
    public static String giveDrug(ServerPlayer target, String drugId, boolean intoMainHand) {
        NarcoticsModule.DrugItem item = resolveDrug(drugId);
        if (item == null) return null;
        ItemStack stack = new ItemStack(item, 1);
        placeItem(target, stack, intoMainHand);
        return "Выдано «" + NarcoticsModule.nameOf(item.id()) + "» " + (intoMainHand ? "в руку " : "") + target.getGameProfile().name();
    }

    public static String statusSummary(ServerPlayer target) {
        int load = ElixirTolerance.load(target);
        int stage = ElixirTolerance.stage(load);
        Map<UUID, NarcoticsModule.Trip> map = tripsMap();
        boolean active = map != null && map.containsKey(target.getUUID());
        return target.getGameProfile().name() + ": трип=" + (active ? "АКТИВЕН" : "нет")
            + " · нагрузка=" + load + " · стадия=" + stage;
    }

    public static NarcoticsModule.DrugItem resolveDrug(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String key = raw.trim().toLowerCase(Locale.ROOT);
        var exact = NarcoticsModule.ITEMS.get(key);
        if (exact != null) return exact;
        for (var e : NarcoticsModule.ITEMS.entrySet()) {
            if (e.getKey().equalsIgnoreCase(key) || e.getValue().type().name().equalsIgnoreCase(key)) {
                return e.getValue();
            }
        }
        return null;
    }

    public static void placeItem(ServerPlayer target, ItemStack stack, boolean intoMainHand) {
        if (stack == null || stack.isEmpty()) return;
        if (intoMainHand) {
            ItemStack prev = target.getMainHandItem().copy();
            target.setItemInHand(InteractionHand.MAIN_HAND, stack);
            if (!prev.isEmpty() && !target.getInventory().add(prev)) {
                target.level().addFreshEntity(new ItemEntity(target.level(), target.getX(), target.getY() + 0.5, target.getZ(), prev));
            }
            target.inventoryMenu.broadcastChanges();
            return;
        }
        if (!target.getInventory().add(stack)) {
            target.level().addFreshEntity(new ItemEntity(target.level(), target.getX(), target.getY() + 0.5, target.getZ(), stack));
        }
    }
}
