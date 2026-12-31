package me.copimine.fabric.dungeon;

import java.util.concurrent.atomic.AtomicBoolean;
import me.copimine.fabric.dungeon.DungeonLogicModel.*;
import static me.copimine.fabric.dungeon.DungeonLogicModel.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/**
 * R131 Client-Side Networking Receiver & Cache for the Visual Dungeon Logic Editor.
 * Keeps BuilderScreen synchronized with live trigger conditions, actions, flags, and runtime states.
 */
public final class DungeonLogicClient implements ClientModInitializer {
    private static final AtomicBoolean INIT = new AtomicBoolean();
    private static volatile SyncPayload latest = new SyncPayload();

    @Override
    public void onInitializeClient() {
        init();
    }

    public static void init() {
        if (!INIT.compareAndSet(false, true)) return;
        DungeonLogicWire.register();
        ClientPlayNetworking.registerGlobalReceiver(DungeonLogicWire.LogicSyncFrame.ID, (payload, ctx) ->
            ctx.client().execute(() -> applyPayloadJson(payload.json())));
    }

    public static void applyPayloadJson(String json) {
        try {
            SyncPayload parsed = COMPACT_GSON.fromJson(json, SyncPayload.class);
            if (parsed != null) {
                if (parsed.triggers == null) parsed.triggers = new java.util.LinkedHashMap<>();
                if (parsed.meta == null) parsed.meta = new java.util.LinkedHashMap<>();
                if (parsed.runtime == null) parsed.runtime = new java.util.LinkedHashMap<>();
                if (parsed.flags == null) parsed.flags = new java.util.LinkedHashMap<>();
                if (parsed.defaultFlags == null) parsed.defaultFlags = new java.util.LinkedHashMap<>();
                if (parsed.issues == null) parsed.issues = new java.util.ArrayList<>();
                if (parsed.areaCenters == null) parsed.areaCenters = new java.util.LinkedHashMap<>();
                latest = parsed;
            }
        } catch (Throwable ignored) {}
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui != null && mc.gui.screen() instanceof BuilderScreen bs) {
            bs.onLogicSync();
        }
    }

    /** Direct injection helper for offline/local visual tests. */
    public static void applyDirectForPreview(SyncPayload payload) {
        latest = payload == null ? new SyncPayload() : payload;
    }

    public static SyncPayload state() { return latest; }

    public static void sendOp(String op, String arg1, String arg2) {
        if (ClientPlayNetworking.canSend(DungeonLogicWire.LogicOpRequest.ID)) {
            ClientPlayNetworking.send(new DungeonLogicWire.LogicOpRequest(op, arg1, arg2));
        }
    }

    public static void requestSync() { sendOp("sync", "", ""); }
    public static void saveTrigger(TriggerSpec spec) { sendOp("save_trigger", spec.areaKey, COMPACT_GSON.toJson(spec)); }
    public static void deleteTrigger(String areaKey) { sendOp("delete_trigger", areaKey, ""); }
    public static void saveMeta(ZoneMeta meta) { sendOp("save_meta", meta.areaKey, COMPACT_GSON.toJson(meta)); }
    public static void testTrigger(String areaKey) { sendOp("test_trigger", areaKey, ""); }
    public static void resetTrigger(String areaKey) { sendOp("reset_trigger", areaKey, ""); }
    public static void resetAll() { sendOp("reset_all", "", ""); }
    public static void setFlag(String name, int val, boolean persistDefault) {
        sendOp("set_flag", (persistDefault ? "*" : "") + name, String.valueOf(val));
    }
    public static void deleteFlag(String name) { sendOp("delete_flag", name, ""); }
    public static void tpZone(String areaKey) { sendOp("tp_zone", areaKey, ""); }
    public static void posLook(boolean first) { sendOp("pos_look", first ? "a" : "b", ""); }
}
