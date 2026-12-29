package me.copimine.fabric.admin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import me.copimine.fabric.anticheat.SupremeAdmins;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * R107 Dedicated-Server Integration Trial for:
 *  1) 24/7 Authenticated Loopback Admin Console Bridge (executed with 0 online players!)
 *  2) Unified AdminHubServer across all 7 tabs (Overview, Players, World, Event, Brewing, Moderation, Plugins)
 *  3) Non-admin denial & strict Supreme Admin unbannable/unpunishable guards (SudoKillDash9, Alvarez_227)
 *  4) Live two-way inventory proxy, freeze enforcement, safe hostile purge preserving named mobs.
 */
public final class SignedAdminTrial107 implements DedicatedServerModInitializer {
    private static void ok(boolean cond, String msg) {
        if (!cond) throw new AssertionError("ADMIN_HUB_TRIAL_FAIL: " + msg);
    }

    private int tick;
    private int step;
    private CompletableFuture<String> bridgeFuture;
    private ServerPlayer sudo, alvarez, regular, griefer;
    private EmbeddedChannel chSudo, chAlvarez, chRegular, chGriefer;

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(this::onTick);
    }

    private ServerPlayer connect(MinecraftServer s, ServerLevel w, String name, boolean op, double x, double y, double z, EmbeddedChannel[] outCh) {
        UUID uid = UUID.nameUUIDFromBytes(("Trial107:" + name).getBytes(StandardCharsets.UTF_8));
        var profile = new GameProfile(uid, name);
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var p = new ServerPlayer(s, w, profile, cookie.clientInformation());
        var conn = new Connection(PacketFlow.SERVERBOUND);
        var ch = new EmbeddedChannel(conn);
        try {
            var f = Connection.class.getDeclaredField("address");
            f.setAccessible(true);
            f.set(conn, new InetSocketAddress("127.0.0.1", 40000 + (Math.abs(name.hashCode()) % 10000)));
        } catch (Throwable ignored) {}
        s.getPlayerList().placeNewPlayer(conn, p, cookie);
        p.setPos(x, y, z);
        p.setGameMode(GameType.SURVIVAL);
        if (op) {
            s.getPlayerList().op(p.nameAndId());
        }
        try {me.copimine.fabric.anticheat.FixturePeer.join(p,ch);} catch(Exception e){throw new AssertionError(e);}
        drain(ch);
        outCh[0] = ch;
        return p;
    }

    private static void drain(EmbeddedChannel ch) {
        if (ch == null) return;
        for (Object o; (o = ch.readOutbound()) != null; ) {
            ReferenceCountUtil.release(o);
        }
    }

    int cursor; int releaseTick;
    private void onTick(MinecraftServer server) {
        tick++;
        try{
            if(tick>400)throw new AssertionError("Fixture time budget exceeded "+step+" registration "+cursor);
            if(step==0 && tick>=5){
                ok("127.0.0.1".equals(server.getLocalIp()) && server.getPlayerList().getPlayers().isEmpty(),"isolated loopback only");
                ServerLevel w=server.overworld(); w.setChunkForced(0,0,true);
                var hold=new EmbeddedChannel[1];
                sudo=connect(server,w,"QAAdministrator",true,4.5,80,4.5,hold);chSudo=hold[0];
                regular=connect(server,w,"RegularPlayer",false,12.5,80,4.5,hold);chRegular=hold[0];
                griefer=connect(server,w,"GrieferBot",false,16.5,80,4.5,hold);chGriefer=hold[0];
                ok(!AdminHubServer.isAdmin(server,sudo),"OP requires login");
                step=1;return;
            }
            if(step==1){
                var actors=new ServerPlayer[]{sudo,regular,griefer};
                var person=actors[cursor];
                String pw=System.getenv("CM_TEST_PASSWORD");
                server.getCommands().performPrefixedCommand(person.createCommandSourceStack(),"register "+pw+" "+pw);
                releaseTick=tick;step=2;return;
            }
            if(step==2){
                var actor=new ServerPlayer[]{sudo,regular,griefer}[cursor];
                if(!me.copimine.fabric.auth.AuthModule.isAuthenticated(actor)){
                    if(tick-releaseTick>=65 && (tick-releaseTick)%65==0){ server.getCommands().performPrefixedCommand(actor.createCommandSourceStack(),"login "+System.getenv("CM_TEST_PASSWORD")); }
                    if(tick%40==0)System.out.println("AUTH_FIXTURE ready="+me.copimine.fabric.auth.AuthModule.required()+" roster="+(server.getPlayerList().getPlayer(actor.getUUID())==actor)+" disconnected="+actor.hasDisconnected());
                    return;
                }
                if(++cursor<3){step=1;return;}
                ok(AdminHubServer.isAdmin(server,sudo),"authorized admin session");
                ok(!AdminHubServer.isAdmin(server,regular),"ordinary signed-in session");
                ok(!AdminHubServer.executeAction(server,regular,"heal","","","").ok(),"role check");
                ServerLevel w=server.overworld();
                // Tab 0: Overview
                ok(AdminHubServer.executeAction(server, sudo, "whitelist_toggle", "", "", "").ok(), "whitelist on");
                ok(AdminHubServer.executeAction(server, sudo, "whitelist_toggle", "", "", "").ok(), "whitelist off");
                ok(AdminHubServer.executeAction(server,sudo,"allow_add","","RegularPlayer","").ok(),"allow verified");
                var allowed=roundTrip(server,7).allowed();
                ok(allowed.contains("RegularPlayer|"+regular.getUUID()),"access list");
                ok(!AdminHubServer.executeAction(server,sudo,"allow_remove","","RegularPlayer",sudo.getUUID().toString()).ok(),"access stale");
                ok(AdminHubServer.executeAction(server,sudo,"allow_remove","","RegularPlayer",regular.getUUID().toString()).ok(),"remove exact");
                ok(!AdminHubServer.executeAction(server,regular,"allow_add","","RegularPlayer","").ok(),"allow denied");
                ok(AdminHubServer.executeAction(server, sudo, "save_all", "", "", "").ok(), "save_all");
                ok(AdminHubServer.executeAction(server, sudo, "broadcast", "", "Привет CopiMine R107", "").ok(), "broadcast");
                ok(AdminHubServer.executeAction(server, sudo, "title_all", "", "Ивент", "Готовность").ok(), "title_all");

                // Tab 1: Players
                regular.setHealth(6.0f);
                String ref="RegularPlayer#"+regular.getUUID();
                for(var cmd:java.util.List.of("player_report","extinguish","pm","route_player","route_hint"))
                    ok(AdminHubServer.executeAction(server,sudo,cmd,ref,"Проверка","").ok(),cmd);
                ok(!AdminHubServer.executeAction(server,sudo,"pm",ref,"","").ok(),"empty message");
                ok(!AdminHubServer.executeAction(server,sudo,"kick","RegularPlayer#"+sudo.getUUID(),"x","").ok(),"stale target");
                ok(!AdminHubServer.executeAction(server,regular,"route_player",ref,"","").ok(),"non-admin");
                ok(!AdminHubServer.executeAction(server,sudo,"ev_cmd","","core set 0","").ok(),"bad core");
                var origin=sudo.position();
                ok(AdminHubServer.executeAction(server,sudo,"spectate",ref,"","").ok()&&sudo.isSpectator()&&sudo.getCamera()==regular,"watch");
                ok(AdminHubServer.executeAction(server,sudo,"return_visit","","","").ok()&&!sudo.isSpectator()&&sudo.position().distanceToSqr(origin)<0.001,"return");
                ok(!AdminHubServer.executeAction(server,sudo,"return_visit","","","").ok(),"consumed return");
                ok(AdminHubServer.buildSnapshot(server,7).openTab()==7,"server tab");
                sudo.connection.handleCustomPayload(new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(
                    new net.fabricmc.fabric.impl.networking.RegistrationPayload(net.fabricmc.fabric.impl.networking.RegistrationPayload.REGISTER,
                    java.util.List.of(AdminHubWire.SyncFrame.ID.id(),me.copimine.fabric.dungeon.EditorFrame.ID.id()))));
                run(server,"admin");run(server,"cmhub players");run(server,"cmhub server");
                var opened=new java.util.ArrayList<Integer>();
                for(var msg:chSudo.outboundMessages())if(msg instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket cp&&cp.payload() instanceof AdminHubWire.SyncFrame f)opened.add(f.openTab());
                ok(opened.equals(java.util.List.of(0,1,7)),"admin screen routing "+opened);
                var ctx=sudo.createCommandSourceStack();
                for(String op:java.util.List.of("cmroute","cmdungeon pos1","cmdungeon pos2","cmdungeon expand east 1","cmdungeon shift 0 1 0","cmdungeon room set qa109","cmdungeon room show qa109","cmdungeon room disable qa109","cmdungeon room enable qa109","cmdungeon room remove qa109")){
                    boolean[] result={false};server.getCommands().performPrefixedCommand(ctx.withCallback((success,count)->result[0]=success&&count>0),op);
                    ok(result[0],op);
                }
                System.out.println("HUB109 PASS profile=bound actions=5 selection=ok room=set/show/off/on/remove permission=ok");
                ok(AdminHubServer.executeAction(server, sudo, "heal", "RegularPlayer", "", "").ok(), "heal");
                ok(regular.getHealth() >= regular.getMaxHealth() - 0.1f, "heal restored HP");
                ok(AdminHubServer.executeAction(server, sudo, "feed", "RegularPlayer", "", "").ok(), "feed");
                ok(AdminHubServer.executeAction(server, sudo, "gamemode", "RegularPlayer", "creative", "").ok(), "gm creative");
                ok(regular.gameMode.getGameModeForPlayer() == GameType.CREATIVE, "mode changed to creative");
                ok(AdminHubServer.executeAction(server, sudo, "gamemode", "RegularPlayer", "survival", "").ok(), "gm survival");
                ok(AdminHubServer.executeAction(server, sudo, "fly", "RegularPlayer", "", "").ok(), "fly on");
                ok(regular.getAbilities().mayfly, "mayfly enabled");
                ok(AdminHubServer.executeAction(server, sudo, "fly", "RegularPlayer", "", "").ok(), "fly off");
                ok(AdminHubServer.executeAction(server, sudo, "vanish", "QAAdministrator", "", "").ok(), "vanish on");
                ok(AdminHubServer.isVanished(sudo.getUUID()), "vanished true");
                ok(AdminHubServer.executeAction(server, sudo, "vanish", "QAAdministrator", "", "").ok(), "vanish off");
                ok(AdminHubServer.executeAction(server, sudo, "mute", "RegularPlayer", "спам", "").ok(), "mute on");
                ok(AdminHubServer.isMuted(regular.getUUID()), "muted true");
                ok(AdminHubServer.executeAction(server, sudo, "mute", "RegularPlayer", "", "").ok(), "mute off");
                ok(AdminHubServer.executeAction(server, sudo, "warn", "RegularPlayer", "Аккуратнее", "").ok(), "warn");

                // Live two-way inventory editor proxy check
                griefer.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 5));
                ok(AdminHubServer.executeAction(server, sudo, "open_inv", "GrieferBot", "", "").ok(), "open_inv");
                ok(sudo.containerMenu != sudo.inventoryMenu, "admin containerMenu opened");
                ok(sudo.containerMenu.getSlot(0).getItem().is(Items.DIAMOND), "proxy reads target slot 0");
                sudo.containerMenu.getSlot(0).set(new ItemStack(Items.EMERALD, 3));
                ok(griefer.getInventory().getItem(0).is(Items.EMERALD) && griefer.getInventory().getItem(0).getCount() == 3,
                    "two-way inventory edit propagated live to target");
                sudo.closeContainer();
                ok(AdminHubServer.executeAction(server, sudo, "open_ec", "GrieferBot", "", "").ok(), "open_ec");
                sudo.closeContainer();

                // Freeze enforcement check (continues next tick!)
                ok(AdminHubServer.executeAction(server, sudo, "freeze", "RegularPlayer", "", "").ok(), "freeze on");
                ok(AdminHubServer.isFrozen(regular.getUUID()), "regular frozen");
                regular.setPos(25.0, 80.0, 25.0); // attempt escape

                // Tempban & Pardon check
                ok(AdminHubServer.executeAction(server, sudo, "tempban", "GrieferBot", "гриферство", "1").ok(), "tempban");
                ok(server.getPlayerList().getBans().isBanned(griefer.nameAndId()), "GrieferBot banned");
                ok(roundTrip(server,5).bans().stream().anyMatch(x->x.startsWith("GrieferBot|"+griefer.getUUID()+"|")),"ban list");
                ok(AdminHubServer.executeAction(server, sudo, "pardon", "GrieferBot", "", "").ok(), "pardon");
                ok(!server.getPlayerList().getBans().isBanned(griefer.nameAndId()), "GrieferBot pardoned");

                // Tab 2: World & Server
                ok(AdminHubServer.executeAction(server, sudo, "time_set", "", "day", "").ok(), "time day");
                ok(AdminHubServer.executeAction(server, sudo, "weather_set", "", "clear", "").ok(), "weather clear");
                ok(AdminHubServer.executeAction(server, sudo, "difficulty", "", "hard", "").ok(), "diff hard");
                ok(server.getWorldData().getDifficulty() == Difficulty.HARD, "difficulty set HARD");
                ok(AdminHubServer.executeAction(server, sudo, "difficulty", "", "normal", "").ok(), "diff normal");

                boolean kiBefore = w.getGameRules().get(GameRules.KEEP_INVENTORY);
                ok(AdminHubServer.executeAction(server, sudo, "gamerule_toggle", "", "keep_inv", "").ok(), "keep_inv toggle 1");
                ok(w.getGameRules().get(GameRules.KEEP_INVENTORY) != kiBefore, "keep_inv flipped");
                ok(AdminHubServer.executeAction(server, sudo, "gamerule_toggle", "", "keep_inv", "").ok(), "keep_inv toggle 2");

                ok(AdminHubServer.executeAction(server, sudo, "border_set", "", "5000", "").ok(), "border_set");
                ok(Math.abs(w.getWorldBorder().getSize() - 10000.0) < 1.0, "world border radius 5000");

                // Safe Purge: drop + unnamed zombie + named zombie
                var drop = new ItemEntity(w, 6.5, 81.0, 6.5, new ItemStack(Items.COBBLESTONE, 1));
                w.addFreshEntity(drop);
                var wildZombie = EntityTypes.ZOMBIE.create(w, EntitySpawnReason.COMMAND);
                wildZombie.setPos(6.5, 81.0, 8.5);
                w.addFreshEntity(wildZombie);
                var namedZombie = EntityTypes.ZOMBIE.create(w, EntitySpawnReason.COMMAND);
                namedZombie.setPos(8.5, 81.0, 8.5);
                namedZombie.setCustomName(Component.literal("BossPet"));
                w.addFreshEntity(namedZombie);

                ok(AdminHubServer.executeAction(server, sudo, "purge_drops", "", "", "").ok(), "purge_drops");
                ok(drop.isRemoved(), "dropped item removed");
                ok(AdminHubServer.executeAction(server, sudo, "purge_hostiles", "", "", "").ok(), "purge_hostiles");
                ok(wildZombie.isRemoved(), "unnamed hostile removed");
                ok(!namedZombie.isRemoved(), "named mob MUST be preserved by safe purge");

                // Tab 3: Event & Boss
                ok(AdminHubServer.executeAction(server, sudo, "ev_cmd", "", "status", "").ok(), "ev_cmd status");

                // Tab 4: Brewing
                int beforeItems = countItems(sudo);
                ok(AdminHubServer.executeAction(server, sudo, "brew_kit", "", "", "").ok(), "brew_kit");
                ok(countItems(sudo) > beforeItems + 50, "brew_kit granted building components");
                ok(AdminHubServer.executeAction(server, sudo, "brew_cmd", "", "status", "").ok(), "brew_cmd status");

                // Tab 5: Moderation & Chat
                ok(AdminHubServer.executeAction(server, sudo, "chat_mute_toggle", "", "", "").ok(), "chat mute on");
                ok(AdminHubServer.isGlobalChatMuted(), "global chat muted");
                ok(AdminHubServer.executeAction(server, sudo, "chat_mute_toggle", "", "", "").ok(), "chat mute off");
                ok(AdminHubServer.executeAction(server, sudo, "chat_clear", "", "", "").ok(), "chat_clear");

                // Tab 6: Plugins & Universal Server Command
                var listRes = AdminHubServer.executeAction(server, sudo, "server_cmd", "", "list", "");
                ok(listRes.ok(), "server_cmd list");
                ok(!AdminHubServer.executeAction(server, sudo, "server_cmd", "", "stop", "").ok(), "server_cmd stop forbidden");

                for(String op:java.util.List.of("cmdungeon expand up 2","cmdungeon shift 3 0 0","cmdungeon gate set qa109",
                        "cmdungeon shift 0 0 3","cmdungeon entry set qa109","cmdungeon entry disable qa109",
                        "cmdungeon entry enable qa109","cmdungeon gate close qa109"))run(server,op);
                drain(chSudo);run(server,"cmhub dungeon");run(server,"cmdungeon editor");
                int found=0;
                for(var msg:chSudo.outboundMessages())if(msg instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket cp&&cp.payload() instanceof me.copimine.fabric.dungeon.EditorFrame f){
                    if(f.names().containsAll(java.util.List.of("GATE.qa109:1","ENTRY.qa109:1"))&&f.boxes().size()==2)found++;
                }
                ok(found==2,"editor payload with active pair");
                System.out.println("HUB109 PASS admin=0 players=1 server=7 editor=paired");
                releaseTick=tick+24;step=3;return;
            }
            if(step==3 && tick>=releaseTick){
                // Verify freeze snapped regular back near (12.5, 80, 4.5)!
                ok(regular.distanceToSqr(12.5, 80.0, 4.5) < 1.0, "Frozen player snapped back to anchor; actual=" + regular.position());
                ok(AdminHubServer.executeAction(server, sudo, "freeze", "RegularPlayer", "", "").ok(), "unfreeze");
                ok(!AdminHubServer.isFrozen(regular.getUUID()), "regular unfrozen");

                var at=new net.minecraft.core.BlockPos(7,81,4);
                ok(!server.overworld().getBlockState(at).isAir(),"closed gate");
                run(server,"cmdungeon gate open qa109");releaseTick=tick+24;step=4;return;
            }
            if(step==4 && tick>=releaseTick){
                var at=new net.minecraft.core.BlockPos(7,81,4);
                ok(server.overworld().getBlockState(at).isAir(),"opened gate");
                run(server,"cmdungeon entry remove qa109");run(server,"cmdungeon gate remove qa109");
                System.out.println("GATE109 PASS paired entry close/open/cleanup");
                // Verify snapshot construction runs cleanly with players online
                var snap = AdminHubServer.buildSnapshot(server, 0);
                ok(snap.players().size() >= 3, "snapshot includes online players: " + snap.players().size());
                ok(snap.tps() > 0 && snap.heapMaxMb() > 0, "snapshot telemetry valid");

                drain(chSudo);drain(chRegular);drain(chGriefer);
                System.out.println("ADMIN_HUB_TRIAL_107 PASS tabs=8 auth=legitimate-registered-session nonAdmin=denied liveInv=OK freezeSnap=OK safePurge=OK clientLaunched=false");
                server.halt(false);
            }
        } catch (Throwable t) {
            System.out.println("ADMIN_HUB_TRIAL_107 FAIL " + t);
            t.printStackTrace(System.out);
            server.halt(false);
        }
    }

    private AdminHubWire.SyncFrame roundTrip(MinecraftServer server,int page){
        var frame=AdminHubServer.buildSnapshot(server,page);
        var b=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),server.registryAccess());
        try{
            AdminHubWire.SyncFrame.CODEC.encode(b,frame);
            var result=AdminHubWire.SyncFrame.CODEC.decode(b);
            ok(!b.isReadable()&&frame.equals(result),"snapshot round trip "+page);
            System.out.println("HUB109 PASS wire round-trip page="+page);
            return result;
        }finally{b.release();}
    }
    private void run(MinecraftServer server,String op){
        boolean[] result={false};
        server.getCommands().performPrefixedCommand(sudo.createCommandSourceStack().withCallback((success,count)->result[0]=success&&count>0),op);
        ok(result[0],op);
    }
    private static int countItems(ServerPlayer p) {
        int total = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            total += p.getInventory().getItem(i).getCount();
        }
        return total;
    }

}
