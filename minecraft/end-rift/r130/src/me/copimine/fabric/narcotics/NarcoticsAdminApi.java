package me.copimine.fabric.narcotics;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.lang.reflect.Field;
import java.util.*;
import me.copimine.fabric.Panel;
import me.copimine.fabric.Protocol;
import me.copimine.fabric.brew.BrewGraph;
import me.copimine.fabric.brew.BrewPalette;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/**
 * R129 Admin bridge inside me.copimine.fabric.narcotics for controlling real native
 * narcotic trips, GLSL shaders, VoiceChat DSP, tolerance/withdrawal, purity-stamped drug items,
 * and live JSON snapshots for the Website Admin Panel & Map!
 */
public final class NarcoticsAdminApi {
    private NarcoticsAdminApi() {}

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

    /** Clears active narcotic trip, client shader, VoiceChat DSP, and narcotic-owned buffs (preserves unrelated beacons/potions!). */
    public static String clearTrip(MinecraftServer server, ServerPlayer target, boolean fullDetox) {
        boolean hadTrip = false;
        NarcoticsModule.Trip old = NarcoticsModule.trips.remove(target.getUUID());
        if (old != null) {
            hadTrip = true;
            NarcoticsModule.clearTrip(server, target.getUUID(), old);
        } else {
            // Ensure no stray trip attributes remain even if trip already expired
            NarcoticsModule.clearOwned(target, new NarcoticsModule.Trip(target, 1, null, NarcoticsModule.Narcotic.SBP), 0);
        }
        try { Panel.show(target, "trip", "RESET"); } catch (Throwable ignored) {}
        var clearPkt = new Protocol.TripVisual(target.getId(), target.getUUID(), "NONE", 0);
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer == target || (viewer.level() == target.level() && viewer.distanceToSqr(target) <= 9216.0)) {
                if (ServerPlayNetworking.canSend(viewer, Protocol.TripVisual.ID)) {
                    ServerPlayNetworking.send(viewer, clearPkt);
                }
            }
        }
        // Remove narcotic nausea without wiping unrelated beacons or golden apple buffs
        target.removeEffect(MobEffects.NAUSEA);
        if (fullDetox) {
            ElixirTolerance.clear(target);
            resetToleranceAttachment(target);
            target.removeEffect(MobEffects.MINING_FATIGUE);
            target.removeEffect(MobEffects.SLOWNESS);
            return "Полный детокс выполнен для " + target.getGameProfile().name()
                + (hadTrip ? " (трип, эффекты и перегрузка сняты)." : " (эффекты и перегрузка сняты).");
        }
        return hadTrip
            ? "Эффект вещества снят: " + target.getGameProfile().name()
            : "Активного трипа не было; шейдер и остаточные эффекты сброшены: " + target.getGameProfile().name();
    }

    /** Clears active narcotic trips on EVERY online player without wiping unrelated beacons or golden apple buffs. */
    public static JsonObject clearAllOnline(MinecraftServer server, boolean fullDetox) {
        JsonObject out = new JsonObject();
        if (server == null) {
            out.addProperty("ok", false);
            out.addProperty("clearedCount", 0);
            out.addProperty("onlineCount", 0);
            out.addProperty("message", "Сервер не готов.");
            return out;
        }
        var players = server.getPlayerList().getPlayers();
        int cleared = 0;
        for (ServerPlayer sp : players) {
            boolean had = NarcoticsModule.trips.containsKey(sp.getUUID()) || (fullDetox && ElixirTolerance.load(sp) > 0);
            clearTrip(server, sp, fullDetox);
            if (had) cleared++;
        }
        out.addProperty("ok", true);
        out.addProperty("clearedCount", cleared);
        out.addProperty("onlineCount", players.size());
        out.addProperty("message", cleared > 0
            ? ("Детокс выполнен для " + cleared + " из " + players.size() + " игроков онлайн.")
            : ("Активных эффектов веществ не было (проверено игроков онлайн: " + players.size() + ")."));
        return out;
    }

    /** Lists all currently online players under an active narcotic trip (for Live Alerts Center & #admin/narcotics). */
    public static JsonArray activeTripsJson(MinecraftServer server) {
        JsonArray arr = new JsonArray();
        if (server == null) return arr;
        for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
            NarcoticsModule.Trip trip = NarcoticsModule.trips.get(sp.getUUID());
            if (trip == null) continue;
            JsonObject row = playerTripJson(server, sp);
            row.addProperty("uuid", sp.getUUID().toString());
            row.addProperty("name", sp.getGameProfile().name());
            String rawDim = sp.level().dimension().identifier().toString();
            row.addProperty("dim", switch (rawDim) {
                case "minecraft:overworld" -> "overworld";
                case "minecraft:the_nether" -> "nether";
                case "minecraft:the_end" -> "end";
                default -> rawDim.replace("minecraft:", "");
            });
            row.addProperty("x", sp.getBlockX());
            row.addProperty("y", sp.getBlockY());
            row.addProperty("z", sp.getBlockZ());
            arr.add(row);
        }
        return arr;
    }

    /** Backwards-compatible 3-arg applyTrip (defaults to recipe duration and 100% purity). */
    public static String applyTrip(MinecraftServer server, ServerPlayer target, String drugId) {
        return applyTrip(server, target, drugId, 0, 100);
    }

    /** Triggers an authentic R129 narcotic trip (upgraded perks + GLSL shader + VoiceChat DSP + particles). */
    public static String applyTrip(MinecraftServer server, ServerPlayer target, String drugId, int durationSec, int quality) {
        NarcoticsModule.DrugItem item = resolveDrug(drugId);
        if (item == null) return null;
        int q = Math.clamp(quality <= 0 ? 100 : quality, 1, 100);
        int overrideTicks = durationSec > 0 ? Math.clamp(durationSec, 5, 300) * 20 : 0;
        int strain = ElixirTolerance.dose(target, item.id(), false, BrewPalette.tint(item.id()));
        NarcoticsModule.Trip trip = NarcoticsModule.startTripInternal(target, item.type(), q, strain, overrideTicks);
        int sec = Math.max(1, trip.length() / 20);
        return "Наложен эффект «" + NarcoticsModule.nameOf(item.id()) + "» (" + sec + " с, чистота " + q + "%) на " + target.getGameProfile().name();
    }

    /** Builds a purity-stamped narcotic ItemStack for admin grants (web or in-game). */
    public static ItemStack buildAdminDrugStack(String drugId, int count, int quality) {
        NarcoticsModule.DrugItem item = resolveDrug(drugId);
        if (item == null) return ItemStack.EMPTY;
        int qty = Math.clamp(count, 1, 16);
        int pct = Math.clamp(quality <= 0 ? 100 : quality, 1, 100);
        ItemStack stack = new ItemStack(item, qty);
        byte form = BrewGraph.finalForm(item.id());
        String suffix = BrewPalette.productSuffix(form);
        long ts = System.currentTimeMillis();
        CompoundTag tag = new CompoundTag();
        tag.putString("cm_brew_id", item.id());
        tag.putString("cm_brew_form", suffix);
        tag.putInt("cm_brew_route_version", 1);
        tag.putInt("cm_brew_aging", pct >= 90 ? 3 : pct >= 75 ? 2 : pct >= 55 ? 1 : 0);
        tag.putInt("cm_brew_quality", pct);
        tag.putLong("cm_brew_timestamp", ts);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(NarcoticsModule.nameOf(item.id()) + " (" + suffix + ")"));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("Чистота: " + pct + "% · Административная выдача"),
            Component.literal("Польза: " + NarcoticsModule.perkSummary(item.type()))
        )));
        return stack;
    }

    /** Gives the actual narcotic item directly into the player's main hand ("в лапку") or inventory. */
    public static String giveDrug(ServerPlayer target, String drugId, boolean intoMainHand) {
        return giveDrug(target, drugId, 1, 100, intoMainHand);
    }

    public static String giveDrug(ServerPlayer target, String drugId, int count, int quality, boolean intoMainHand) {
        NarcoticsModule.DrugItem item = resolveDrug(drugId);
        if (item == null) return null;
        ItemStack stack = buildAdminDrugStack(item.id(), count, quality);
        if (!grant(target, List.of(stack), intoMainHand)) return "Недостаточно места в инвентаре; ничего не изменено.";
        return "Выдано «" + NarcoticsModule.nameOf(item.id()) + "» ×" + stack.getCount() + " (" + Math.clamp(quality <= 0 ? 100 : quality, 1, 100) + "%) "
            + (intoMainHand ? "в руку " : "") + target.getGameProfile().name();
    }

    /** Compact live trip snapshot for Live-World Map/Inventories & Player Dossier API. */
    public static JsonObject playerTripJson(MinecraftServer server, ServerPlayer target) {
        JsonObject o = new JsonObject();
        if (target == null) {
            o.addProperty("online", false);
            o.addProperty("activeTrip", false);
            o.addProperty("tripMode", "");
            o.addProperty("tripName", "");
            o.addProperty("remainingSec", 0);
            o.addProperty("grade", 0);
            o.addProperty("resonanceLoad", 0);
            o.addProperty("resonanceStage", 0);
            return o;
        }
        o.addProperty("online", true);
        int load = ElixirTolerance.load(target);
        int stage = ElixirTolerance.stage(load);
        o.addProperty("resonanceLoad", load);
        o.addProperty("resonanceStage", stage);
        NarcoticsModule.Trip trip = NarcoticsModule.trips.get(target.getUUID());
        if (trip != null) {
            int remTicks = Math.max(0, trip.length() - (server.getTickCount() - trip.start()));
            String id = trip.type().name().toLowerCase(Locale.ROOT);
            o.addProperty("activeTrip", true);
            o.addProperty("tripId", id);
            o.addProperty("tripMode", trip.type().name());
            o.addProperty("tripName", NarcoticsModule.nameOf(id));
            o.addProperty("remainingSec", Math.max(1, (remTicks + 19) / 20));
            o.addProperty("grade", trip.grade());
            o.addProperty("perk", NarcoticsModule.perkSummary(trip.type()));
            o.addProperty("tripDesc", NarcoticsModule.tripSummary(trip.type()));
        } else {
            o.addProperty("activeTrip", false);
            o.addProperty("tripId", "");
            o.addProperty("tripMode", "");
            o.addProperty("tripName", "");
            o.addProperty("remainingSec", 0);
            o.addProperty("grade", 0);
        }
        return o;
    }

    /** Full catalog of all 12 narcotics with Russian labels, base duration, perk & trip descriptions. */
    public static JsonArray catalogJson() {
        JsonArray arr = new JsonArray();
        for (var e : NarcoticsModule.ITEMS.entrySet()) {
            String id = e.getKey();
            NarcoticsModule.Narcotic type = e.getValue().type();
            JsonObject row = new JsonObject();
            row.addProperty("id", id);
            row.addProperty("itemId", "copimine:narcotic_" + id);
            row.addProperty("name", NarcoticsModule.nameOf(id));
            row.addProperty("form", BrewPalette.productSuffix(BrewGraph.finalForm(id)));
            row.addProperty("baseSec", NarcoticsModule.durationFor(type) / 20);
            row.addProperty("tint", String.format("#%06X", BrewPalette.tint(id) & 0xFFFFFF));
            row.addProperty("perk", NarcoticsModule.perkSummary(type));
            row.addProperty("trip", NarcoticsModule.tripSummary(type));
            arr.add(row);
        }
        return arr;
    }

    public static String statusSummary(ServerPlayer target) {
        int load = ElixirTolerance.load(target);
        int stage = ElixirTolerance.stage(load);
        NarcoticsModule.Trip t = NarcoticsModule.trips.get(target.getUUID());
        return target.getGameProfile().name() + ": трип="
            + (t != null ? NarcoticsModule.nameOf(t.type().name().toLowerCase(Locale.ROOT)) : "нет")
            + " · нагрузка=" + load + " · стадия=" + stage;
    }

    public static NarcoticsModule.DrugItem resolveDrug(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String key = normalized(raw);
        if (key.startsWith("copimine:narcotic_")) key = key.substring("copimine:narcotic_".length());
        else if (key.startsWith("narcotic_")) key = key.substring("narcotic_".length());
        var exact = NarcoticsModule.ITEMS.get(key);
        if (exact != null) return exact;
        for (var e : NarcoticsModule.ITEMS.entrySet()) {
            if (normalized(e.getKey()).equals(key) || normalized(e.getValue().type().name()).equals(key) || normalized(NarcoticsModule.nameOf(e.getKey())).equals(key)) {
                return e.getValue();
            }
        }
        return null;
    }

    public static String normalized(String text) { return text == null ? "" : text.strip().toLowerCase(Locale.ROOT).replace('ё', 'е'); }

    public static List<String> drugNames() { return NarcoticsModule.ITEMS.keySet().stream().map(NarcoticsModule::nameOf).sorted().toList(); }

    public static int giveCatalog(ServerPlayer target, String raw, int count) {
        if (count < 1 || count > 16) return -1;
        String key = normalized(raw);
        List<ItemStack> stacks = new ArrayList<>();
        if (key.equals("all") || key.equals("все")) {
            for (var item : NarcoticsModule.ITEMS.values()) stacks.add(buildAdminDrugStack(item.id(), count, 100));
        } else {
            var item = resolveDrug(raw);
            if (item == null) return -1;
            stacks.add(buildAdminDrugStack(item.id(), count, 100));
        }
        if (stacks.stream().anyMatch(x -> !me.copimine.fabric.anticheat.PacketEventsBridgeBootstrap.canIssue(x))) return -2;
        return grant(target, stacks, false) ? stacks.size() * count : 0;
    }

    public static boolean grant(ServerPlayer target, List<ItemStack> incoming, boolean hand) {
        if (target == null || incoming.isEmpty() || incoming.stream().anyMatch(x -> x == null || x.isEmpty() || x.getCount() > x.getMaxStackSize() || !me.copimine.fabric.anticheat.PacketEventsBridgeBootstrap.canIssue(x))) return false;
        var inventory = target.getInventory();
        int size = inventory.getNonEquipmentItems().size();
        List<ItemStack> original = new ArrayList<>(size), planned = new ArrayList<>(size);
        for (int i = 0; i < size; i++) { ItemStack copy = inventory.getItem(i).copy(); original.add(copy); planned.add(copy.copy()); }
        List<ItemStack> pending = new ArrayList<>();
        if (hand) {
            if (incoming.size() != 1) return false;
            int slot = inventory.getSelectedSlot();
            if (slot < 0 || slot >= size) return false;
            var previous = planned.set(slot, incoming.getFirst().copy());
            if (!previous.isEmpty()) pending.add(previous.copy());
        } else for (var x : incoming) pending.add(x.copy());
        for (ItemStack item : pending) {
            int left = item.getCount();
            for (int i = 0; i < size && left > 0; i++) {
                ItemStack existing = planned.get(i);
                if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, item)) continue;
                int room = Math.max(0, Math.min(existing.getMaxStackSize(), inventory.getMaxStackSize()) - existing.getCount());
                int put = Math.min(room, left);
                existing.grow(put);
                left -= put;
            }
            for (int i = 0; i < size && left > 0; i++) if (planned.get(i).isEmpty()) {
                int put = Math.min(left, Math.min(item.getMaxStackSize(), inventory.getMaxStackSize()));
                planned.set(i, item.copyWithCount(put));
                left -= put;
            }
            if (left > 0) return false;
        }
        for (int i = 0; i < size; i++) if (!ItemStack.matches(original.get(i), planned.get(i))) inventory.setItem(i, planned.get(i));
        inventory.setChanged();
        target.inventoryMenu.broadcastChanges();
        if (target.containerMenu != target.inventoryMenu) target.containerMenu.broadcastChanges();
        return true;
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
