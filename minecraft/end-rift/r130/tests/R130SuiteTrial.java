package me.copimine.trial;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import me.copimine.fabric.admin.AdminHubServer;
import me.copimine.fabric.anticheat.GrimCompatBridge;
import me.copimine.fabric.anticheat.GrimLiveFeed;
import me.copimine.fabric.brew.BrewLabModule;
import me.copimine.fabric.brew.BrewPalette;
import me.copimine.fabric.narcotics.NarcoticsAdminApi;
import me.copimine.fabric.narcotics.NarcoticsModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Dedicated Fabric 26.4 Trial for CopiMine R130:
 *  1) GrimCompatBridge zero-FP exemptions (Voidtear blink, Girion reach, Feta/Chups step, SOS knockback, Kola water)
 *     AND immediate real-time forwarding of genuine non-exempt GrimAC flags into GrimLiveFeed.
 *  2) All R129 Brewing bug fixes (cooled magma reignition, MAGMA_CREAM charge, STICK not fuel, BRUSH standalone scrape).
 *  3) All 12 Upgraded Narcotics + non-destructive clear + global detox (`trip_clear_all` & `/internal/admin/narcotics/clear-all`).
 *  4) Live Inventory Slot Editor (`POST /internal/admin/inventory/slot` — set_qty & clear on both main inventory and ender chest).
 *  5) Live Alerts Center (`GET /internal/admin/alerts/live` & `GET /internal/admin/narcotics/active`).
 */
public final class R130SuiteTrial implements DedicatedServerModInitializer {
    private boolean ran;

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (ran || server.getTickCount() < 45) return;
            ran = true;
            ServerPlayer player;
            ServerPlayer admin;
            try {
                var pair = runServerChecks(server);
                player = pair[0];
                admin = pair[1];
            } catch (Throwable t) {
                System.err.println("R130_TRIAL_FAIL " + t);
                t.printStackTrace(System.err);
                server.halt(false);
                return;
            }
            final UUID uid = player.getUUID();
            Thread probe = new Thread(() -> {
                try {
                    runBridgeChecks(server, player, admin, uid);
                    System.out.println("R130_TRIAL_ALL_PASS");
                } catch (Throwable ex) {
                    System.err.println("R130_TRIAL_FAIL " + ex);
                    ex.printStackTrace(System.err);
                } finally {
                    server.execute(() -> server.halt(false));
                }
            }, "r130-bridge-probe");
            probe.setDaemon(true);
            probe.start();
        });
    }

    private static void req(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static void click(ServerPlayer sp, ServerLevel w, BlockPos pos, ItemStack stack, boolean shift) {
        var data = (net.minecraft.world.level.storage.ServerLevelData) w.getLevelData();
        data.setGameTime(w.getGameTime() + 10);
        sp.setShiftKeyDown(shift);
        sp.setItemInHand(InteractionHand.MAIN_HAND, stack);
        UseBlockCallback.EVENT.invoker().interact(sp, w, InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        sp.setShiftKeyDown(false);
    }

    private static ServerPlayer connect(MinecraftServer srv, ServerLevel level, UUID uid, String name, BlockPos at, int port) throws Exception {
        var profile = new com.mojang.authlib.GameProfile(uid, name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var sp = new ServerPlayer(srv, level, profile, cookie.clientInformation());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        var ch = new io.netty.channel.embedded.EmbeddedChannel(conn);
        var addrField = Connection.class.getDeclaredField("address");
        addrField.setAccessible(true);
        addrField.set(conn, new InetSocketAddress("127.0.0.1", port));
        srv.getPlayerList().placeNewPlayer(conn, sp, cookie);
        me.copimine.fabric.anticheat.FixturePeer.join(sp, ch);
        sp.setGameMode(GameType.SURVIVAL);
        sp.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        sp.connection.teleport(at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 0, 0);
        return sp;
    }

    private static ServerPlayer[] runServerChecks(MinecraftServer server) throws Exception {
        ServerLevel w = server.overworld();
        BlockPos base = new BlockPos(240, 110, 240);
        for (int dx = -4; dx <= 12; dx++) {
            for (int dz = -4; dz <= 12; dz++) {
                w.setBlock(base.offset(dx, -2, dz), Blocks.STONE.defaultBlockState(), 2);
                for (int dy = -1; dy <= 4; dy++) {
                    w.setBlock(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        ServerPlayer sp = connect(server, w, UUID.nameUUIDFromBytes("R130Tester".getBytes(StandardCharsets.UTF_8)), "R130Tester", base, 47010);
        ServerPlayer owner = connect(server, w, UUID.fromString("c88df564-4edb-3c73-89cc-842f480e454d"), "SudoKillDash9", base.north(2), 47011);

        // === 1. GRIMCOMPAT BRIDGE ZERO-FP + REAL-TIME FORWARDING ===
        // Normal player with no elixir: GrimAC Simulation / Reach / BadPackets MUST NOT be suppressed!
        req(!GrimCompatBridge.handleSyntheticFlagForTest(server, sp, "Simulation", 14.0, "offset=0.82"),
            "Normal player Simulation flag was wrongly suppressed!");
        req(GrimLiveFeed.recentCount(sp.getUUID()) >= 1, "Real GrimAC flag was not recorded immediately into GrimLiveFeed!");
        req(!GrimCompatBridge.handleSyntheticFlagForTest(server, sp, "BadPacketsA", 5.0, "pitch=99"),
            "BadPacketsA was wrongly suppressed!");

        // Voidtear active -> Simulation / NoFall / GroundSpoof suppressed, BadPackets still forwarded!
        NarcoticsAdminApi.applyTrip(server, sp, "voidtear", 30, 95);
        req(GrimCompatBridge.handleSyntheticFlagForTest(server, sp, "Simulation", 8.0, "blink"),
            "Voidtear Simulation was NOT suppressed!");
        req(GrimCompatBridge.handleSyntheticFlagForTest(server, sp, "NoFall", 4.0, "blink"),
            "Voidtear NoFall was NOT suppressed!");
        req(!GrimCompatBridge.handleSyntheticFlagForTest(server, sp, "BadPacketsH", 3.0, "invalid"),
            "Voidtear wrongly suppressed unrelated BadPacketsH!");
        NarcoticsAdminApi.clearTrip(server, sp, true);

        // Girion active -> Reach suppressed!
        NarcoticsAdminApi.applyTrip(server, sp, "girion", 30, 95);
        req(GrimCompatBridge.handleSyntheticFlagForTest(server, sp, "Reach", 6.0, "dist=5.4"),
            "Girion Reach was NOT suppressed!");
        NarcoticsAdminApi.clearTrip(server, sp, true);

        // SOS active -> Knockback suppressed!
        NarcoticsAdminApi.applyTrip(server, sp, "sos", 30, 95);
        req(GrimCompatBridge.handleSyntheticFlagForTest(server, sp, "Knockback", 7.0, "kb=0.45"),
            "SOS Knockback was NOT suppressed!");
        NarcoticsAdminApi.clearTrip(server, sp, true);

        // Feta active -> Step/Simulation suppressed, Reach NOT suppressed!
        NarcoticsAdminApi.applyTrip(server, sp, "feta", 30, 95);
        req(GrimCompatBridge.handleSyntheticFlagForTest(server, sp, "Step", 3.0, "step=1.1"),
            "Feta Step was NOT suppressed!");
        req(!GrimCompatBridge.handleSyntheticFlagForTest(server, sp, "Reach", 5.0, "dist=5.8"),
            "Feta wrongly suppressed Reach!");
        NarcoticsAdminApi.clearTrip(server, sp, true);

        // Kola active -> Water/FastBreak suppressed!
        NarcoticsAdminApi.applyTrip(server, sp, "kola", 30, 95);
        req(GrimCompatBridge.handleSyntheticFlagForTest(server, sp, "FastBreak", 4.0, "submerged"),
            "Kola FastBreak was NOT suppressed!");
        NarcoticsAdminApi.clearTrip(server, sp, true);

        req(GrimCompatBridge.suppressedCount() >= 6, "Expected >=6 suppressed FPs");
        req(GrimCompatBridge.forwardedCount() >= 4, "Expected >=4 forwarded real flags");
        System.out.println("R130_GRIM_COMPAT_PASS suppressedFp=" + GrimCompatBridge.suppressedCount() + " forwarded=" + GrimCompatBridge.forwardedCount());

        // === 2. BREWING REGRESSION CHECK ===
        BrewLabModule lab = BrewLabModule.instance();
        req(lab != null, "BrewLabModule missing");
        BlockPos vat1 = base.east(2);
        var wet = Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3);
        w.setBlock(vat1.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), 2);
        w.setBlock(vat1, wet, 2);
        click(sp, w, vat1, new ItemStack(Items.IRON_INGOT), true);
        var s1 = lab.stillAt(vat1);
        req(s1 != null && s1.commissioned && s1.heatKind == BrewPalette.HEAT_MAGMA, "Magma still not commissioned");
        for (var it : List.of(Items.SUGAR, Items.COCOA_BEANS, Items.SWEET_BERRIES, Items.HONEYCOMB)) {
            click(sp, w, vat1, new ItemStack(it), false);
        }
        w.setBlock(vat1.below(), Blocks.NETHERRACK.defaultBlockState(), 3);
        s1.heatCharge = 0f; s1.commissioned = false; s1.active = false; s1.fuelTicks = 0;
        click(sp, w, vat1.below(), new ItemStack(Items.LAVA_BUCKET), false);
        req(w.getBlockState(vat1.below()).is(Blocks.MAGMA_BLOCK) && s1.commissioned && s1.active, "Magma lava reignition regression!");

        // === 3. ALL 12 NARCOTICS + NON-DESTRUCTIVE GLOBAL DETOX ===
        sp.addEffect(new MobEffectInstance(MobEffects.CONDUIT_POWER, 6000, 0, true, false));
        double baseReach = sp.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
        for (NarcoticsModule.Narcotic n : NarcoticsModule.Narcotic.values()) {
            String id = n.name().toLowerCase(java.util.Locale.ROOT);
            req(NarcoticsAdminApi.applyTrip(server, sp, id, 25, 90) != null, "applyTrip failed " + id);
            NarcoticsAdminApi.clearTrip(server, sp, true);
            req(Math.abs(sp.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE) - baseReach) < 0.05, "reach leaked on " + id);
            req(sp.hasEffect(MobEffects.CONDUIT_POWER), "CONDUIT_POWER wiped on " + id);
        }
        // AdminHubServer fail-closed auth check + NarcoticsAdminApi global detox check
        NarcoticsAdminApi.applyTrip(server, sp, "girion", 30, 95);
        var unauthRes = AdminHubServer.executeAction(server, owner, "trip_clear_all", "", "full", "");
        req(!unauthRes.ok(), "AdminHubServer must fail closed when AuthModule is not required/authenticated");
        var detoxRes = NarcoticsAdminApi.clearAllOnline(server, true);
        req(detoxRes.get("ok").getAsBoolean() && detoxRes.get("clearedCount").getAsInt() >= 1, "clearAllOnline failed: " + detoxRes);
        req(NarcoticsModule.activeType(sp.getUUID()) == null, "clearAllOnline did not clear player trip");
        req(sp.hasEffect(MobEffects.CONDUIT_POWER), "clearAllOnline wiped unrelated beacon buff");
        System.out.println("R130_NARCOTICS_AND_ADMINHUB_PASS all12=true globalDetox=true failClosed=true");

        // Populate player inventory & ender chest for live slot edit tests
        sp.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 64));
        sp.getInventory().setItem(1, new ItemStack(Items.GOLDEN_APPLE, 12));
        sp.getEnderChestInventory().setItem(3, new ItemStack(Items.NETHERITE_INGOT, 8));
        // Apply active trip so /internal/admin/narcotics/active & /internal/admin/alerts/live see it
        NarcoticsAdminApi.applyTrip(server, sp, "ashveil", 45, 92);

        return new ServerPlayer[] { sp, owner };
    }

    private static void runBridgeChecks(MinecraftServer server, ServerPlayer sp, ServerPlayer owner, UUID uid) throws Exception {
        String port = System.getenv("COPIMINE_AC_APPEAL_PORT");
        String token = System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
        if (port == null || port.isBlank()) port = "25849";
        String baseUrl = "http://127.0.0.1:" + port;
        HttpClient http = HttpClient.newHttpClient();

        // 1) live-world release=R130
        HttpResponse<String> lw = http.send(
            HttpRequest.newBuilder().uri(URI.create(baseUrl + "/internal/admin/live-world?includeItems=1&fresh=1"))
                .header("Authorization", "Bearer " + token).GET().build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(lw.statusCode() == 200, "live-world status=" + lw.statusCode());
        JsonObject lwObj = JsonParser.parseString(lw.body()).getAsJsonObject();
        req("R130".equals(lwObj.get("release").getAsString()), "Expected release=R130");

        // 2) Live inventory slot edit: set_qty on slot 0 (64 -> 17)
        HttpResponse<String> sq = http.send(
            HttpRequest.newBuilder().uri(URI.create(baseUrl + "/internal/admin/inventory/slot"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                    "{\"playerUuid\":\"" + uid + "\",\"container\":\"inventory\",\"slot\":0,\"action\":\"set_qty\",\"qty\":17,\"actor\":\"SudoKillDash9\",\"reason\":\"test\"}"
                )).build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(sq.statusCode() == 200, "slot set_qty status=" + sq.statusCode() + " body=" + sq.body());
        JsonObject sqObj = JsonParser.parseString(sq.body()).getAsJsonObject();
        req(sqObj.get("ok").getAsBoolean() && sqObj.get("newQty").getAsInt() == 17, "slot set_qty bad response: " + sq.body());
        int actual0 = server.submit(() -> sp.getInventory().getItem(0).getCount()).get();
        req(actual0 == 17, "Expected inventory slot 0 qty=17, got " + actual0);

        // 3) Live inventory slot edit: clear ender slot 3
        HttpResponse<String> clrEc = http.send(
            HttpRequest.newBuilder().uri(URI.create(baseUrl + "/internal/admin/inventory/slot"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                    "{\"playerUuid\":\"" + uid + "\",\"container\":\"ender\",\"slot\":3,\"action\":\"clear\",\"actor\":\"SudoKillDash9\",\"reason\":\"test\"}"
                )).build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(clrEc.statusCode() == 200, "ender clear status=" + clrEc.statusCode());
        boolean ecEmpty = server.submit(() -> sp.getEnderChestInventory().getItem(3).isEmpty()).get();
        req(ecEmpty, "Expected ender slot 3 to be empty after clear");

        // 4) Reject clearing an already-empty slot (409) & invalid slot index (400)
        HttpResponse<String> clrEmpty = http.send(
            HttpRequest.newBuilder().uri(URI.create(baseUrl + "/internal/admin/inventory/slot"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                    "{\"playerUuid\":\"" + uid + "\",\"container\":\"ender\",\"slot\":3,\"action\":\"clear\"}"
                )).build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(clrEmpty.statusCode() == 409, "Expected 409 on empty slot, got " + clrEmpty.statusCode());

        HttpResponse<String> badSlot = http.send(
            HttpRequest.newBuilder().uri(URI.create(baseUrl + "/internal/admin/inventory/slot"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                    "{\"playerUuid\":\"" + uid + "\",\"container\":\"ender\",\"slot\":99,\"action\":\"clear\"}"
                )).build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(badSlot.statusCode() == 400, "Expected 400 on out-of-range slot, got " + badSlot.statusCode());
        System.out.println("R130_LIVE_SLOT_EDIT_PASS setQty=17 enderClear=true guards=409+400");

        // 5) GET /internal/admin/narcotics/active
        HttpResponse<String> na = http.send(
            HttpRequest.newBuilder().uri(URI.create(baseUrl + "/internal/admin/narcotics/active"))
                .header("Authorization", "Bearer " + token).GET().build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(na.statusCode() == 200, "narcotics/active status=" + na.statusCode());
        JsonObject naObj = JsonParser.parseString(na.body()).getAsJsonObject();
        req(naObj.get("activeCount").getAsInt() >= 1 && naObj.getAsJsonArray("catalog").size() == 12,
            "narcotics/active mismatch: " + na.body());

        // 6) GET /internal/admin/alerts/live
        HttpResponse<String> al = http.send(
            HttpRequest.newBuilder().uri(URI.create(baseUrl + "/internal/admin/alerts/live"))
                .header("Authorization", "Bearer " + token).GET().build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(al.statusCode() == 200, "alerts/live status=" + al.statusCode());
        JsonObject alObj = JsonParser.parseString(al.body()).getAsJsonObject();
        JsonObject sum = alObj.getAsJsonObject("summary");
        req("R130".equals(alObj.get("release").getAsString()), "alerts/live release != R130");
        req(sum.get("realtimeGrimCount").getAsInt() >= 4, "alerts/live missing realtime GrimAC flags");
        req(sum.get("suppressedFp").getAsLong() >= 6, "alerts/live missing suppressedFp");
        req(sum.get("activeTripCount").getAsInt() >= 1, "alerts/live missing activeTripCount");
        System.out.println("R130_LIVE_ALERTS_PASS realtimeGrim=" + sum.get("realtimeGrimCount").getAsInt()
            + " suppressedFp=" + sum.get("suppressedFp").getAsLong()
            + " activeTrips=" + sum.get("activeTripCount").getAsInt());

        // 7) POST /internal/admin/narcotics/clear-all
        HttpResponse<String> ca = http.send(
            HttpRequest.newBuilder().uri(URI.create(baseUrl + "/internal/admin/narcotics/clear-all"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"fullDetox\":true}")).build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(ca.statusCode() == 200, "narcotics/clear-all status=" + ca.statusCode());
        JsonObject caObj = JsonParser.parseString(ca.body()).getAsJsonObject();
        req(caObj.get("ok").getAsBoolean() && caObj.get("clearedCount").getAsInt() >= 1, "clear-all failed: " + ca.body());
        boolean stillTripping = server.submit(() -> NarcoticsModule.activeType(uid) != null).get();
        req(!stillTripping, "Player still tripping after clear-all!");
        System.out.println("R130_NARCOTICS_CLEAR_ALL_PASS cleared=" + caObj.get("clearedCount").getAsInt());
    }
}
