package me.copimine.trial;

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
 * Dedicated Fabric 26.4 Trial for CopiMine R129:
 *  1) Brewing Bug Fixes: cooled magma->netherrack reignition with LAVA_BUCKET on paused still,
 *     MAGMA_CREAM +35% charge, STICK never burned as fuel on vat rim, standalone powder vat scraping with BRUSH.
 *  2) All 12 Upgraded Narcotics: tactical perks + transient attribute modifiers + non-destructive admin clear.
 *  3) Live-World Movement Trails + Narcotics Bridge Endpoints (`/internal/admin/live-world`, `/internal/admin/narcotics/*`).
 */
public final class R129SuiteTrial implements DedicatedServerModInitializer {
    private boolean ran;

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (ran || server.getTickCount() < 45) return;
            ran = true;
            ServerPlayer player;
            try {
                player = runServerChecks(server);
            } catch (Throwable t) {
                System.err.println("R129_TRIAL_FAIL " + t);
                t.printStackTrace(System.err);
                server.halt(false);
                return;
            }
            final UUID uid = player.getUUID();
            Thread probe = new Thread(() -> {
                try {
                    runBridgeChecks(server, player, uid);
                    System.out.println("R129_TRIAL_ALL_PASS");
                } catch (Throwable ex) {
                    System.err.println("R129_TRIAL_FAIL " + ex);
                    ex.printStackTrace(System.err);
                } finally {
                    server.execute(() -> server.halt(false));
                }
            }, "r129-bridge-probe");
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

    private static ServerPlayer connect(MinecraftServer srv, ServerLevel level, String name, BlockPos at) throws Exception {
        var profile = new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var sp = new ServerPlayer(srv, level, profile, cookie.clientInformation());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        var ch = new io.netty.channel.embedded.EmbeddedChannel(conn);
        var addrField = Connection.class.getDeclaredField("address");
        addrField.setAccessible(true);
        addrField.set(conn, new InetSocketAddress("127.0.0.1", 47009));
        srv.getPlayerList().placeNewPlayer(conn, sp, cookie);
        me.copimine.fabric.anticheat.FixturePeer.join(sp, ch);
        sp.setGameMode(GameType.SURVIVAL);
        sp.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        sp.connection.teleport(at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 0, 0);
        return sp;
    }

    private static ServerPlayer runServerChecks(MinecraftServer server) throws Exception {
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
        ServerPlayer sp = connect(server, w, "R129Tester", base);
        BrewLabModule lab = BrewLabModule.instance();
        req(lab != null, "BrewLabModule missing");

        // === 1. BREWING BUG FIXES ===
        // 1a) Magma still + cooled netherrack reignition with LAVA_BUCKET + MAGMA_CREAM charge + STICK not burned
        BlockPos vat1 = base.east(2);
        var wet = Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3);
        w.setBlock(vat1.below(), Blocks.MAGMA_BLOCK.defaultBlockState(), 2);
        w.setBlock(vat1, wet, 2);
        click(sp, w, vat1, new ItemStack(Items.IRON_INGOT), true);
        var s1 = lab.stillAt(vat1);
        req(s1 != null && s1.commissioned && s1.heatKind == BrewPalette.HEAT_MAGMA, "Magma still not commissioned");

        // Bug 2: STICK on cauldron rim before active must NOT burn as fuel!
        int fuelBefore = s1.fuelTicks;
        ItemStack stickStack = new ItemStack(Items.STICK, 4);
        click(sp, w, vat1, stickStack, false);
        req(s1.fuelTicks == fuelBefore && stickStack.getCount() == 4, "BUG2 regression: STICK was consumed as fuel!");

        // Magma cream restores +35% magma heatCharge!
        s1.heatCharge = 0.30f;
        click(sp, w, vat1.below(), new ItemStack(Items.MAGMA_CREAM), false);
        req(s1.heatCharge >= 0.64f, "MAGMA_CREAM failed to restore magma heatCharge: " + s1.heatCharge);

        // Bug 1: Add ingredients, then cool magma -> netherrack, then click NETHERRACK with LAVA_BUCKET!
        for (var it : List.of(Items.SUGAR, Items.COCOA_BEANS, Items.SWEET_BERRIES, Items.HONEYCOMB)) {
            click(sp, w, vat1, new ItemStack(it), false);
        }
        req(s1.active && "kola".equals(s1.recipeId), "kola recipe did not activate");
        // Simulate magma cooling to netherrack while still has active ingredients
        w.setBlock(vat1.below(), Blocks.NETHERRACK.defaultBlockState(), 3);
        s1.heatCharge = 0f;
        s1.commissioned = false;
        s1.active = false;
        s1.fuelTicks = 0;
        click(sp, w, vat1.below(), new ItemStack(Items.LAVA_BUCKET), false);
        req(w.getBlockState(vat1.below()).is(Blocks.MAGMA_BLOCK), "BUG1 regression: LAVA_BUCKET did not restore NETHERRACK -> MAGMA_BLOCK!");
        req(s1.heatCharge >= 0.99f && s1.commissioned && s1.active, "BUG1 regression: still did not resume after lava reignition!");
        System.out.println("R129_BREW_BUG1_BUG2_PASS magmaRestored=true stickPreserved=true magmaCream=true");

        // 1b) Bug 3: Standalone powder recipe (feta) without powder tray can be scraped directly from vat with BRUSH!
        BlockPos vat2 = base.east(6);
        w.setBlock(vat2.below(), Blocks.CAMPFIRE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, true), 2);
        w.setBlock(vat2, wet, 2);
        click(sp, w, vat2, new ItemStack(Items.IRON_INGOT), true);
        var s2 = lab.stillAt(vat2);
        req(s2 != null && s2.commissioned, "vat2 not commissioned");
        click(sp, w, vat2.below(), new ItemStack(Items.COAL_BLOCK), false);
        click(sp, w, vat2, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("white_dye"))), false);
        click(sp, w, vat2, new ItemStack(Items.GLOWSTONE_DUST), false);
        click(sp, w, vat2, new ItemStack(Items.RABBIT_FOOT), false);
        click(sp, w, vat2, PotionContents.createItemStack(Items.POTION, Potions.WEAKNESS), false);
        req(s2.active && "feta".equals(s2.recipeId) && s2.topo.powderPos() == null, "vat2 feta setup failed: " + s2.recipeId);
        s2.progress = 1.0f;
        click(sp, w, vat2, new ItemStack(Items.BRUSH), false);
        boolean gotFeta = false;
        for (int i = 0; i < sp.getInventory().getContainerSize(); i++) {
            ItemStack st = sp.getInventory().getItem(i);
            var cd = st.get(DataComponents.CUSTOM_DATA);
            if (cd != null && "feta".equals(cd.copyTag().getStringOr("cm_brew_id", ""))) { gotFeta = true; break; }
        }
        req(gotFeta, "BUG3 regression: BRUSH failed to scrape standalone powder vat!");
        System.out.println("R129_BREW_BUG3_PASS standalonePowderScrape=true");

        // === 2. ALL 12 UPGRADED NARCOTICS + NON-DESTRUCTIVE ADMIN CLEAR ===
        // Give player an unrelated beacon-like buff that MUST NOT be wiped by admin clearTrip!
        sp.addEffect(new MobEffectInstance(MobEffects.CONDUIT_POWER, 6000, 0, true, false));
        double baseReach = sp.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);

        for (NarcoticsModule.Narcotic n : NarcoticsModule.Narcotic.values()) {
            String id = n.name().toLowerCase(java.util.Locale.ROOT);
            if (n == NarcoticsModule.Narcotic.BORSHEVIK) {
                sp.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 0));
            }
            String res = NarcoticsAdminApi.applyTrip(server, sp, id, 30, 90);
            req(res != null && !res.isBlank(), "applyTrip failed for " + id);
            if (n == NarcoticsModule.Narcotic.GIRION) {
                req(sp.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE) >= baseReach + 2.0, "GIRION reach bonus missing");
            }
            if (n == NarcoticsModule.Narcotic.SOS) {
                req(sp.hasEffect(MobEffects.STRENGTH) && sp.hasEffect(MobEffects.ABSORPTION) && sp.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) >= 0.4, "SOS titan buffs missing");
            }
            if (n == NarcoticsModule.Narcotic.SBP) {
                req(sp.hasEffect(MobEffects.HASTE) && sp.hasEffect(MobEffects.LUCK) && sp.hasEffect(MobEffects.HERO_OF_THE_VILLAGE), "SBP euphoria buffs missing");
            }
            if (n == NarcoticsModule.Narcotic.KOLA) {
                req(sp.hasEffect(MobEffects.DOLPHINS_GRACE), "KOLA dolphin grace missing");
            }
            if (n == NarcoticsModule.Narcotic.BORSHEVIK) {
                req(!sp.hasEffect(MobEffects.POISON) && sp.hasEffect(MobEffects.REGENERATION), "BORSHEVIK poison cleanse missing");
            }
            if (n == NarcoticsModule.Narcotic.ASHVEIL) {
                req(sp.hasEffect(MobEffects.FIRE_RESISTANCE) && sp.hasEffect(MobEffects.STRENGTH), "ASHVEIL nether buffs missing");
            }
            NarcoticsAdminApi.clearTrip(server, sp, true);
            req(Math.abs(sp.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE) - baseReach) < 0.05, "Trip attribute leaked after clear for " + id);
            req(sp.hasEffect(MobEffects.CONDUIT_POWER), "BUG6 regression: clearTrip wiped unrelated CONDUIT_POWER on " + id);
        }
        System.out.println("R129_NARCOTICS_12_UPGRADED_PASS all12=true nonDestructiveClear=true");
        return sp;
    }

    private static void runBridgeChecks(MinecraftServer server, ServerPlayer sp, UUID uid) throws Exception {
        String port = System.getenv("COPIMINE_AC_APPEAL_PORT");
        String token = System.getenv("COPIMINE_SITE_BRIDGE_TOKEN");
        if (port == null || port.isBlank()) port = "25849";
        String baseUrl = "http://127.0.0.1:" + port;
        HttpClient http = HttpClient.newHttpClient();

        // Move player to 2 distinct positions so live-world records a real movement trail!
        for (int step = 0; step < 3; step++) {
            final int s = step;
            server.submit(() -> sp.setPos(240.5 + s * 4.0, 111.0, 240.5 + s * 3.0)).get();
            HttpRequest r = HttpRequest.newBuilder().uri(URI.create(baseUrl + "/internal/admin/live-world?includeItems=0&fresh=1"))
                .header("Authorization", "Bearer " + token).GET().build();
            HttpResponse<String> resp = http.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            req(resp.statusCode() == 200, "live-world status=" + resp.statusCode());
            if (step == 2) {
                JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
                req("R129".equals(obj.get("release").getAsString()), "Expected release=R129");
                var p0 = obj.getAsJsonArray("players").get(0).getAsJsonObject();
                req(p0.getAsJsonArray("trail").size() >= 3, "Expected >=3 trail points, got " + p0.getAsJsonArray("trail").size());
            }
        }

        // Check GET /internal/admin/narcotics/status
        HttpRequest stReq = HttpRequest.newBuilder()
            .uri(URI.create(baseUrl + "/internal/admin/narcotics/status?uuid=" + uid))
            .header("Authorization", "Bearer " + token).GET().build();
        HttpResponse<String> stResp = http.send(stReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(stResp.statusCode() == 200, "narcotics status=" + stResp.statusCode());
        JsonObject stObj = JsonParser.parseString(stResp.body()).getAsJsonObject();
        req(stObj.getAsJsonArray("catalog").size() == 12, "Expected 12 narcotics in catalog");

        // Check POST /internal/admin/narcotics/apply
        String applyBody = "{\"playerUuid\":\"" + uid + "\",\"drugId\":\"girion\",\"durationSec\":45,\"quality\":95,\"actor\":\"test\",\"reason\":\"r129\"}";
        HttpRequest apReq = HttpRequest.newBuilder()
            .uri(URI.create(baseUrl + "/internal/admin/narcotics/apply"))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(applyBody)).build();
        HttpResponse<String> apResp = http.send(apReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(apResp.statusCode() == 200, "narcotics apply status=" + apResp.statusCode() + " body=" + apResp.body());
        JsonObject apObj = JsonParser.parseString(apResp.body()).getAsJsonObject();
        req(apObj.getAsJsonObject("trip").get("activeTrip").getAsBoolean()
            && "girion".equals(apObj.getAsJsonObject("trip").get("tripId").getAsString()), "Trip did not activate via bridge");

        // Check POST /internal/admin/narcotics/clear
        String clrBody = "{\"playerUuid\":\"" + uid + "\",\"fullDetox\":true,\"actor\":\"test\",\"reason\":\"r129\"}";
        HttpRequest clReq = HttpRequest.newBuilder()
            .uri(URI.create(baseUrl + "/internal/admin/narcotics/clear"))
            .header("Authorization", "Bearer " + token)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(clrBody)).build();
        HttpResponse<String> clResp = http.send(clReq, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        req(clResp.statusCode() == 200, "narcotics clear status=" + clResp.statusCode());
        JsonObject clObj = JsonParser.parseString(clResp.body()).getAsJsonObject();
        req(!clObj.getAsJsonObject("trip").get("activeTrip").getAsBoolean(), "Trip did not clear via bridge");
        System.out.println("R129_BRIDGE_TRAILS_AND_NARCOTICS_PASS");
    }
}
