package me.copimine.fabric.admin;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import me.copimine.fabric.anticheat.SupremeAdmins;
import me.copimine.fabric.artifacts.Artifacts;
import me.copimine.fabric.brew.BrewBlueprintModule;
import me.copimine.fabric.items.EventItems;
import me.copimine.fabric.narcotics.NarcoticsModule;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/**
 * R111 Dedicated-Server Integration Trial verifying:
 *  1) Custom artifacts, event items, blueprints, named items & kits delivered straight into main hand ("в лапку") without losing prior held item
 *  2) Real narcotic trips (applyTrip -> active + tolerance load, clearTrip -> cleared, detox -> load==0, giveDrug -> in hand)
 *  3) All 16 complex multi-stage pranks + classic PrankScenes + attribute auto-restore (SCALE/GRAVITY/JUMP_STRENGTH) + prank_stop + 0 damage
 *  4) Expanded player tools: repair_hand, take_hand, clear_inv, xp_add, xp_clear, tp_spawn, godmode, night_vision, glowing, scale, speed, gravity, reset_attrs, full_restore
 *  5) Strict security: non-admin denied; lower OP cannot affect fellow OP or Supreme Admin!
 */
public final class AdminGrantTrial115 implements DedicatedServerModInitializer {
    private static void ok(boolean cond, String msg) {
        if (!cond) throw new AssertionError("ADMIN_R111_FAIL: " + msg);
    }

    private com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher;
    private int tick, step, cursor, releaseTick, suggestionAt;
    private boolean suggestionRequested;
    private ServerPlayer admin, peerOp, victim, regular;
    private EmbeddedChannel[] chs = new EmbeddedChannel[4];

    @Override
    public void onInitializeServer() {
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((d,a,e)->dispatcher=d);
        ServerTickEvents.END_SERVER_TICK.register(this::onTick);
    }

    private ServerPlayer connect(MinecraftServer s, ServerLevel w, String name, boolean op, double x, double y, double z, int slot) {
        UUID uid = UUID.nameUUIDFromBytes(("TrialR111:" + name).getBytes(StandardCharsets.UTF_8));
        var profile = new GameProfile(uid, name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var p = new ServerPlayer(s, w, profile, cookie.clientInformation());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        var ch = new EmbeddedChannel(conn);
        try {
            var f = Connection.class.getDeclaredField("address");
            f.setAccessible(true);
            f.set(conn, new InetSocketAddress("127.0.0.1", 41000 + slot * 17));
        } catch (Throwable ignored) {}
        s.getPlayerList().placeNewPlayer(conn, p, cookie);
        w.setBlockAndUpdate(new net.minecraft.core.BlockPos((int) Math.floor(x), (int) y - 1, (int) Math.floor(z)), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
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

    private void onTick(MinecraftServer server) {
        tick++;
        try {
            if (tick > 900) throw new AssertionError("R111 trial timeout at step=" + step);
            if (step == 0 && tick >= 5) {
                ServerLevel w = server.overworld();
                w.setChunkForced(0, 0, true);
                admin = connect(server, w, "AdminR111", true, 4.5, 80, 4.5, 0);
                peerOp = connect(server, w, "PeerOpR111", true, 8.5, 80, 4.5, 1);
                victim = connect(server, w, "VictimR111", false, 12.5, 80, 4.5, 2);
                regular = connect(server, w, "RegularR111", false, 16.5, 80, 4.5, 3);
                step = 1;
                return;
            }
            if (step == 1) {
                ServerPlayer[] all = {admin, peerOp, victim, regular};
                String pw = System.getenv("CM_TEST_PASSWORD");
                server.getCommands().performPrefixedCommand(all[cursor].createCommandSourceStack(), "register " + pw + " " + pw);
                releaseTick = tick;
                step = 2;
                return;
            }
            if (step == 2) {
                ServerPlayer[] all = {admin, peerOp, victim, regular};
                ServerPlayer cur = all[cursor];
                if (!me.copimine.fabric.auth.AuthModule.isAuthenticated(cur)) {
                    if (tick - releaseTick >= 60 && (tick - releaseTick) % 60 == 0) {
                        server.getCommands().performPrefixedCommand(cur.createCommandSourceStack(), "login " + System.getenv("CM_TEST_PASSWORD"));
                    }
                    return;
                }
                if (++cursor < all.length) { step = 1; return; }
                step = 3;
                return;
            }
            if (step == 3) {
                String localized=NarcoticsModule.nameOf("girion");
                var parsed=server.getCommands().suggestionBox().parse("cmnarcotics give VictimR111 "+localized.substring(0,1),new net.minecraft.commands.ServerPlayerSuggestionContext(admin));
                var completion=parsed.computeSuggestions().join().getList();
                ok(completion.stream().anyMatch(x->x.getText().equals(localized)),"real suggestion box: "+completion);
                String vRef = "VictimR111#" + victim.getUUID();
                String pRef = "PeerOpR111#" + peerOp.getUUID();

                // 1. Security checks: non-admin & peer OP protection
                for (String act : List.of("give_artifact", "trip_give", "prank", "clear_inv", "godmode", "full_restore")) {
                    ok(!AdminHubServer.executeAction(server, regular, act, vRef, "feta", "hand").ok(), "regular denied " + act);
                    ok(!AdminHubServer.executeAction(server, admin, act, pRef, "feta", "hand").ok(), "peer OP protected from non-supreme OP " + act);
                }
                ok(Artifacts.ITEMS.size() >= 40, "Artifacts catalog loaded: " + Artifacts.ITEMS.size());
                ok(NarcoticsModule.ITEMS.size() >= 11, "Narcotics catalog loaded: " + NarcoticsModule.ITEMS.size());

                // New R115 grant UX: real command parser and all-or-none capacity.
                victim.getInventory().clearContent();
                String localName=NarcoticsModule.nameOf("girion");
                var source=admin.createCommandSourceStack();
                server.getCommands().performPrefixedCommand(source,"cmnarcotics give VictimR111 count 2 "+localName);
                var girion=NarcoticsModule.ITEMS.get("girion");
                ok(victim.getInventory().getNonEquipmentItems().stream().filter(x->x.is(girion)).mapToInt(ItemStack::getCount).sum()==2,"localized command grant");
                ok(dispatcher!=null,"dispatcher captured");
                server.getCommands().performPrefixedCommand(regular.createCommandSourceStack(),"cmnarcotics give VictimR111 "+localName);
                ok(victim.getInventory().getNonEquipmentItems().stream().filter(x->x.is(girion)).mapToInt(ItemStack::getCount).sum()==2,"nonadmin grant denied");
                server.getCommands().performPrefixedCommand(source,"cmnarcotics give VictimR111 count 17 "+localName);
                ok(victim.getInventory().getNonEquipmentItems().stream().filter(x->x.is(girion)).mapToInt(ItemStack::getCount).sum()==2,"quantity bound");
                victim.getInventory().clearContent();
                ok(AdminHubServer.executeAction(server,admin,"trip_all",vRef,"","inv").ok(),"GUI issue all");
                ok(victim.getInventory().getNonEquipmentItems().stream().filter(x->!x.isEmpty()).count()==NarcoticsModule.ITEMS.size(),"all distinct items");
                for(var item:NarcoticsModule.ITEMS.values())ok(victim.getInventory().getNonEquipmentItems().stream().filter(x->x.is(item)).mapToInt(ItemStack::getCount).sum()==1,"one per item");
                victim.getInventory().clearContent();
                for(int i=0;i<victim.getInventory().getNonEquipmentItems().size();i++)victim.getInventory().setItem(i,new ItemStack(Items.STONE,64));
                ok(!AdminHubServer.executeAction(server,admin,"trip_all",vRef,"","inv").ok(),"all refused when full");
                ok(victim.getInventory().getNonEquipmentItems().stream().allMatch(x->x.is(Items.STONE)&&x.getCount()==64),"full inventory unchanged");
                ok(!AdminHubServer.executeAction(server,admin,"trip_item",vRef,"girion","hand").ok(),"hand refused when full");
                ok(victim.getInventory().getNonEquipmentItems().stream().allMatch(x->x.is(Items.STONE)&&x.getCount()==64),"hand item safely unchanged");
                victim.getInventory().clearContent();
                System.out.println("R115_GRANT PASS localized,completion,quantity,permissions,all,atomic-full");

                // 2. Custom artifact into main hand ("в лапку") while preserving prior held item!
                victim.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE, 1));
                String firstArtId = Artifacts.ITEMS.keySet().iterator().next();
                var artRes = AdminHubServer.executeAction(server, admin, "give_artifact", vRef, firstArtId, "hand");
                ok(artRes.ok(), "give_artifact hand: " + artRes.message());
                ok(victim.getMainHandItem().getItem() == Artifacts.ITEMS.get(firstArtId), "artifact in main hand");
                boolean keptPick = false;
                for (int i = 0; i < victim.getInventory().getContainerSize(); i++) {
                    if (victim.getInventory().getItem(i).is(Items.DIAMOND_PICKAXE)) keptPick = true;
                }
                ok(keptPick, "prior main hand item safely moved to inventory!");

                // Event item, blueprint, named item into hand, kits
                ok(AdminHubServer.executeAction(server, admin, "give_event_item", vRef, "charge", "hand").ok(), "give charge");
                ok(victim.getMainHandItem().is(EventItems.CHARGE), "EventItems.CHARGE in hand");
                ok(AdminHubServer.executeAction(server, admin, "give_event_item", vRef, "blueprint_0", "hand").ok(), "give blueprint");
                ok(BrewBlueprintModule.isBlueprintItem(victim.getMainHandItem()), "Blueprint in hand");
                ok(AdminHubServer.executeAction(server, admin, "give_named_item", vRef, "netherite_sword|hand", "Меч Владыки").ok(), "give_named_item");
                ok(victim.getMainHandItem().is(Items.NETHERITE_SWORD) && victim.getMainHandItem().getHoverName().getString().equals("Меч Владыки"), "named sword in hand");
                for (String kit : List.of("netherite", "elytra", "totems", "food", "tools", "brew")) {
                    ok(AdminHubServer.executeAction(server, admin, "give_kit", vRef, kit, "").ok(), "kit " + kit);
                }

                // 3. Support & Inventory tools
                ItemStack damaged = new ItemStack(Items.IRON_SWORD, 1);
                damaged.setDamageValue(120);
                victim.setItemInHand(InteractionHand.MAIN_HAND, damaged);
                ok(AdminHubServer.executeAction(server, admin, "repair_hand", vRef, "", "").ok(), "repair_hand");
                ok(victim.getMainHandItem().getDamageValue() == 0, "repaired to 0 damage");

                ok(AdminHubServer.executeAction(server, admin, "take_hand", vRef, "", "").ok(), "take_hand");
                ok(victim.getMainHandItem().isEmpty(), "victim main hand emptied by take_hand");

                ok(AdminHubServer.executeAction(server, admin, "clear_inv", vRef, "", "").ok(), "clear_inv");
                ok(victim.getInventory().isEmpty(), "victim inventory cleared");

                int xpBefore = victim.experienceLevel;
                ok(AdminHubServer.executeAction(server, admin, "xp_add", vRef, "10", "").ok(), "xp_add");
                ok(victim.experienceLevel == xpBefore + 10, "xp level == " + (xpBefore + 10) + " actual=" + victim.experienceLevel);
                ok(AdminHubServer.executeAction(server, admin, "xp_clear", vRef, "", "").ok(), "xp_clear");
                ok(victim.experienceLevel == 0, "xp level == 0");
                ok(AdminHubServer.executeAction(server, admin, "tp_spawn", vRef, "", "").ok(), "tp_spawn");

                // 4. Narcotics: applyTrip, status, clearTrip, detox, giveDrug
                ok(AdminHubServer.executeAction(server, admin, "trip_give", vRef, "feta", "").ok(), "trip_give feta");
                var st1 = AdminHubServer.executeAction(server, admin, "trip_status", vRef, "", "");
                ok(st1.ok() && st1.message().contains("АКТИВЕН"), "trip active: " + st1.message());

                ok(AdminHubServer.executeAction(server, admin, "trip_clear", vRef, "", "").ok(), "trip_clear");
                var st2 = AdminHubServer.executeAction(server, admin, "trip_status", vRef, "", "");
                ok(st2.ok() && st2.message().contains("трип=нет"), "trip cleared: " + st2.message());

                ok(AdminHubServer.executeAction(server, admin, "trip_give", vRef, "voidtear", "").ok(), "trip_give voidtear");
                ok(AdminHubServer.executeAction(server, admin, "trip_detox", vRef, "", "").ok(), "trip_detox");
                var st3 = AdminHubServer.executeAction(server, admin, "trip_status", vRef, "", "");
                ok(st3.ok() && st3.message().contains("трип=нет") && st3.message().contains("нагрузка=0"), "detox zeroed load: " + st3.message());

                ok(AdminHubServer.executeAction(server, admin, "trip_item", vRef, "soulfire", "hand").ok(), "trip_item soulfire");
                ok(victim.getMainHandItem().getItem() == NarcoticsModule.ITEMS.get("soulfire"), "soulfire drug in hand");

                // 5. Modes & Physics
                ok(AdminHubServer.executeAction(server, admin, "godmode", vRef, "", "").ok() && victim.isPermanentlyInvulnerable(), "godmode on");
                ok(AdminHubServer.executeAction(server, admin, "night_vision", vRef, "", "").ok() && victim.hasEffect(MobEffects.NIGHT_VISION), "nv on");
                ok(AdminHubServer.executeAction(server, admin, "glowing", vRef, "", "").ok() && victim.hasEffect(MobEffects.GLOWING), "glow on");
                ok(AdminHubServer.executeAction(server, admin, "scale", vRef, "2.0", "").ok() && Math.abs(AdminPrankEngine.readAttr(victim, Attributes.SCALE, 0) - 2.0) < 0.01, "scale 2.0");
                ok(AdminHubServer.executeAction(server, admin, "speed", vRef, "0.20", "").ok() && Math.abs(AdminPrankEngine.readAttr(victim, Attributes.MOVEMENT_SPEED, 0) - 0.20) < 0.01, "speed 0.20");
                ok(AdminHubServer.executeAction(server, admin, "gravity", vRef, "0.02", "").ok() && Math.abs(AdminPrankEngine.readAttr(victim, Attributes.GRAVITY, 0) - 0.02) < 0.005, "gravity 0.02");
                ok(AdminHubServer.executeAction(server, admin, "reset_attrs", vRef, "", "").ok(), "reset_attrs");
                ok(Math.abs(AdminPrankEngine.readAttr(victim, Attributes.SCALE, 0) - 1.0) < 0.01 && !victim.isPermanentlyInvulnerable(), "attrs restored");

                // 6. Pranks: smoke-test every single complex prank + classic scene_1, then verify multi-tick mini_giant & moon_gravity!
                float hpBefore = victim.getHealth();
                for (String key : AdminPrankEngine.PRANK_LABELS.keySet()) {
                    ok(AdminHubServer.executeAction(server, admin, "prank", vRef, key, "").ok(), "start prank " + key);
                }
                ok(AdminHubServer.executeAction(server, admin, "prank", vRef, "scene_1", "").ok(), "start classic scene_1");
                ok(AdminHubServer.executeAction(server, admin, "prank_stop", vRef, "", "").ok(), "prank_stop");
                ok(!AdminPrankEngine.isRunning(victim.getUUID()), "prank stopped cleanly");
                ok(victim.getHealth() >= hpBefore - 0.01f, "pranks caused 0 damage");

                // Test moon_gravity attribute modification + prank_stop immediate restoration
                ok(AdminHubServer.executeAction(server, admin, "prank", vRef, "moon_gravity", "").ok(), "start moon_gravity");
                ok(Math.abs(AdminPrankEngine.readAttr(victim, Attributes.GRAVITY, 0) - 0.02) < 0.005, "moon_gravity active");
                ok(AdminHubServer.executeAction(server, admin, "prank_stop", vRef, "", "").ok(), "stop moon_gravity");
                ok(Math.abs(AdminPrankEngine.readAttr(victim, Attributes.GRAVITY, 0) - 0.08) < 0.005, "moon_gravity restored to 0.08");

                // Test full multi-tick mini_giant (0.45 -> 2.0 -> auto-restore 1.0) + fake_ban on regular (cookie!)
                ok(AdminHubServer.executeAction(server, admin, "prank", vRef, "mini_giant", "").ok(), "start mini_giant");
                ok(Math.abs(AdminPrankEngine.readAttr(victim, Attributes.SCALE, 0) - 0.45) < 0.01, "mini phase 0.45");
                ok(AdminHubServer.executeAction(server, admin, "prank", "RegularR111#" + regular.getUUID(), "fake_ban", "").ok(), "start fake_ban");
                releaseTick = tick;
                step = 4;
                return;
            }
            if (step == 4) {
                int elapsed = tick - releaseTick;
                if (elapsed == 82) {
                    ok(Math.abs(AdminPrankEngine.readAttr(victim, Attributes.SCALE, 0) - 2.0) < 0.01, "giant phase 2.0 at t=82");
                }
                if (elapsed >= 166) {
                    ok(!AdminPrankEngine.isRunning(victim.getUUID()), "mini_giant finished naturally");
                    ok(Math.abs(AdminPrankEngine.readAttr(victim, Attributes.SCALE, 0) - 1.0) < 0.01, "mini_giant auto-restored SCALE to 1.0");
                    boolean gotCookie = false;
                    for (int i = 0; i < regular.getInventory().getContainerSize(); i++) {
                        var st = regular.getInventory().getItem(i);
                        if (st.is(Items.COOKIE) && st.getHoverName().getString().contains("Печенька")) gotCookie = true;
                    }
                    ok(gotCookie, "fake_ban delivered 'Печенька правды' cookie!");

                    // Full restore sweep check
                    String vRef = "VictimR111#" + victim.getUUID();
                    ok(AdminHubServer.executeAction(server, admin, "trip_give", vRef, "kola", "").ok(), "trip kola");
                    ok(AdminHubServer.executeAction(server, admin, "scale", vRef, "0.45", "").ok(), "scale 0.45");
                    ok(AdminHubServer.executeAction(server, admin, "full_restore", vRef, "", "").ok(), "full_restore");
                    var st = AdminHubServer.executeAction(server, admin, "trip_status", vRef, "", "");
                    ok(st.message().contains("трип=нет") && st.message().contains("нагрузка=0"), "full_restore cleared trip+load");
                    ok(Math.abs(AdminPrankEngine.readAttr(victim, Attributes.SCALE, 0) - 1.0) < 0.01, "full_restore reset scale");

                    for (var c : chs) drain(c);
                    System.out.println("ADMIN_R111_TRIAL PASS artifacts=" + Artifacts.ITEMS.size() + " drugs=" + NarcoticsModule.ITEMS.size()
                        + " pranks=" + (AdminPrankEngine.PRANK_LABELS.size() + AdminPrankEngine.CLASSIC_SCENE_NAMES.length)
                        + " handDelivery=OK detox=OK autoRestore=OK hierarchy=OK clientLaunched=false");
                    server.halt(false);
                }
            }
        } catch (Throwable t) {
            System.out.println("ADMIN_R111_TRIAL FAIL " + t);
            t.printStackTrace(System.out);
            server.halt(false);
        }
    }
}
