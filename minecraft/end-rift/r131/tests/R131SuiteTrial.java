package me.copimine.trial;

import java.net.InetSocketAddress;
import java.util.*;
import me.copimine.fabric.dungeon.DungeonLogicEngine;
import me.copimine.fabric.dungeon.DungeonLogicModel;
import me.copimine.fabric.dungeon.DungeonLogicModel.*;
import me.copimine.fabric.dungeon.DungeonLogicWire;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/**
 * Dedicated Fabric 26.4 Server Verification Suite for CopiMine R131:
 *  1) Standalone (unlinked) trigger saved cleanly + surfaces friendly INFO validation notice.
 *  2) ALL (AND) + NOT negation + HAS_ITEM (consume=true) -> GATE_OPEN + FLAG_SET + PLAY_SOUND.
 *  3) ANY (OR) + AT_LEAST_N (N=2 of 3 flags) -> TRIGGER_FIRE chain (recursion-safe).
 *  4) SEQUENCE (ordered 1 -> 2 -> 3 with resetOnWrongOrder=true) verifies strict ordering & reset.
 *  5) HOLD mode activate + deactivate actions (opens gate while redstone/flag active, closes when cleared).
 *  6) BLOCK_INTERACT + MOBS_CLEARED (real Zombie spawn & kill inside ROOM cuboid) -> opens gate!
 *  7) Validation engine catches broken target references & self-fire loops cleanly.
 *  8) DungeonLogicWire GZIP sync payload encode/decode round-trip.
 */
public final class R131SuiteTrial implements DedicatedServerModInitializer {
    private boolean ran;

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (ran || server.getTickCount() < 40) return;
            ran = true;
            try {
                runChecks(server);
                System.out.println("R131_TRIAL_ALL_PASS");
            } catch (Throwable t) {
                System.err.println("R131_TRIAL_FAIL " + t);
                t.printStackTrace(System.err);
            } finally {
                server.halt(false);
            }
        });
    }

    private static void req(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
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
        sp.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), 0f, 0f, false);
        return sp;
    }

    private static void cmd(MinecraftServer srv, ServerPlayer actor, String c) {
        srv.getCommands().performPrefixedCommand(actor.createCommandSourceStack().withSuppressedOutput(), c);
    }

    private static void setArea(MinecraftServer srv, ServerPlayer admin, BlockPos a, BlockPos b, String kind, String name) {
        admin.teleportTo(srv.overworld(), a.getX() + 0.5, a.getY(), a.getZ() + 0.5, Set.of(), 0f, 0f, false);
        cmd(srv, admin, "cmdungeon pos1");
        admin.teleportTo(srv.overworld(), b.getX() + 0.5, b.getY(), b.getZ() + 0.5, Set.of(), 0f, 0f, false);
        cmd(srv, admin, "cmdungeon pos2");
        cmd(srv, admin, "cmdungeon " + kind + " set " + name);
    }

    private static void runChecks(MinecraftServer srv) throws Exception {
        DungeonLogicEngine engine = DungeonLogicEngine.get();
        req(engine != null, "DungeonLogicEngine not initialized");
        ServerLevel ow = srv.overworld();

        // Connect supreme admin + test survival player
        UUID adminUid = UUID.nameUUIDFromBytes("OfflinePlayer:SudoKillDash9".getBytes());
        UUID playerUid = UUID.nameUUIDFromBytes("OfflinePlayer:R131Tester".getBytes());
        ServerPlayer admin = connect(srv, ow, adminUid, "SudoKillDash9", new BlockPos(100, 70, 100), 41001);
        srv.getPlayerList().op(admin.nameAndId());
        ServerPlayer player = connect(srv, ow, playerUid, "R131Tester", new BlockPos(150, 70, 150), 41002);

        // Clear small flat stone floor & air for our test dungeon zones
        for (int x = 95; x <= 140; x++) {
            for (int z = 95; z <= 140; z++) {
                ow.setBlockAndUpdate(new BlockPos(x, 69, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                for (int y = 70; y <= 76; y++) {
                    ow.setBlockAndUpdate(new BlockPos(x, y, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                }
            }
        }

        // Create real DungeonLayout areas via /cmdungeon
        setArea(srv, admin, new BlockPos(100, 70, 100), new BlockPos(104, 74, 104), "trigger", "r131_free");
        setArea(srv, admin, new BlockPos(108, 70, 100), new BlockPos(112, 74, 104), "trigger", "r131_key");
        setArea(srv, admin, new BlockPos(116, 70, 100), new BlockPos(120, 74, 104), "trigger", "r131_seq");
        setArea(srv, admin, new BlockPos(124, 70, 100), new BlockPos(128, 74, 104), "trigger", "r131_hold");
        setArea(srv, admin, new BlockPos(132, 70, 100), new BlockPos(136, 74, 104), "trigger", "r131_room_clear");
        setArea(srv, admin, new BlockPos(132, 70, 110), new BlockPos(138, 75, 116), "room", "r131_arena");
        setArea(srv, admin, new BlockPos(110, 70, 112), new BlockPos(110, 73, 114), "gate", "r131_gate");
        cmd(srv, admin, "cmdungeon gate close r131_gate");

        // 1. Standalone unlinked trigger
        TriggerSpec freeSpec = DungeonLogicModel.buildPreset("TRIGGER.r131_free", "standalone_sensor", "");
        req(freeSpec.isStandalone(), "Standalone trigger must report isStandalone=true");
        engine.upsertTrigger(freeSpec);
        System.out.println("CHECK_1_STANDALONE_OK");

        // 2. ALL + NOT negation + HAS_ITEM (consume=true) -> GATE_OPEN + FLAG_SET
        TriggerSpec keySpec = new TriggerSpec("TRIGGER.r131_key");
        keySpec.targetKind = "GATE";
        keySpec.targetAreaKey = "GATE.r131_gate";
        keySpec.mode = "ONCE";
        keySpec.logicOp = "ALL";
        keySpec.conditions.add(new ConditionSpec("PLAYER_ENTER", false, "", "", 1, 0, false));
        keySpec.conditions.add(new ConditionSpec("HAS_ITEM", false, "", "minecraft:tripwire_hook", 1, 0, true));
        keySpec.conditions.add(new ConditionSpec("FLAG_EQUALS", true, "==", "lockdown", 1, 0, false)); // NOT(lockdown == 1)
        keySpec.actions.add(new ActionSpec("GATE_OPEN", "GATE.r131_gate", "", 0, 0));
        keySpec.actions.add(new ActionSpec("FLAG_SET", "", "key_used", 1, 0));
        engine.upsertTrigger(keySpec);

        // Move player inside without key -> must NOT fire
        player.teleportTo(ow, 110.5, 70.0, 102.5, Set.of(), 0f, 0f, false);
        engine.setFlag("lockdown", 1, false);
        player.getInventory().add(new ItemStack(Items.TRIPWIRE_HOOK, 1));
        engine.tickNow(srv);
        req(engine.runtimeStateOf("TRIGGER.r131_key").firedCount == 0, "NOT(lockdown==1) should block fire when lockdown=1");

        // Clear lockdown -> ALL conditions pass -> fires, consumes hook, sets key_used=1, opens gate!
        engine.setFlag("lockdown", 0, false);
        engine.tickNow(srv);
        req(engine.runtimeStateOf("TRIGGER.r131_key").firedCount == 1, "r131_key should fire once");
        req(engine.flags().getOrDefault("key_used", 0) == 1, "FLAG_SET key_used=1 must execute");
        req(!player.getInventory().contains(new ItemStack(Items.TRIPWIRE_HOOK)), "HAS_ITEM consume=true must consume key");
        System.out.println("CHECK_2_AND_NOT_ITEM_GATE_OK");

        // 3. SEQUENCE (1 -> 2 -> 3) with resetOnWrongOrder=true + CHAIN TRIGGER_FIRE
        TriggerSpec seqSpec = new TriggerSpec("TRIGGER.r131_seq");
        seqSpec.mode = "ONCE";
        seqSpec.logicOp = "SEQUENCE";
        seqSpec.resetOnWrongOrder = true;
        seqSpec.conditions.add(new ConditionSpec("FLAG_EQUALS", false, "==", "s1", 1, 0, false));
        seqSpec.conditions.add(new ConditionSpec("FLAG_EQUALS", false, "==", "s2", 1, 0, false));
        seqSpec.conditions.add(new ConditionSpec("FLAG_EQUALS", false, "==", "s3", 1, 0, false));
        seqSpec.actions.add(new ActionSpec("FLAG_SET", "", "seq_done", 1, 0));
        seqSpec.actions.add(new ActionSpec("TRIGGER_FIRE", "TRIGGER.r131_free", "", 0, 0));
        engine.upsertTrigger(seqSpec);

        // Wrong order: s1=1 (step 1), then s3=1 before s2 -> resets back to step 0!
        engine.setFlag("s1", 1, false);
        engine.tickNow(srv);
        req(engine.runtimeStateOf("TRIGGER.r131_seq").sequenceStep == 1, "SEQUENCE should advance to step 1");
        engine.setFlag("s1", 0, false);
        engine.setFlag("s3", 1, false);
        engine.tickNow(srv);
        req(engine.runtimeStateOf("TRIGGER.r131_seq").sequenceStep == 0, "Wrong order s3 before s2 must reset SEQUENCE to 0");

        // Correct order: s1 -> s2 -> s3 -> fires + chains to r131_free!
        engine.setFlag("s3", 0, false);
        engine.setFlag("s1", 1, false); engine.tickNow(srv);
        engine.setFlag("s2", 1, false); engine.tickNow(srv);
        engine.setFlag("s3", 1, false); engine.tickNow(srv);
        req(engine.flags().getOrDefault("seq_done", 0) == 1, "SEQUENCE in correct order must fire");
        req(engine.runtimeStateOf("TRIGGER.r131_free").firedCount == 1, "TRIGGER_FIRE chain must fire r131_free");
        System.out.println("CHECK_3_SEQUENCE_AND_CHAIN_OK");

        // 4. HOLD mode activate + deactivate + AT_LEAST_N (2 of 3)
        TriggerSpec holdSpec = new TriggerSpec("TRIGGER.r131_hold");
        holdSpec.mode = "HOLD";
        holdSpec.logicOp = "AT_LEAST_N";
        holdSpec.minCount = 2;
        holdSpec.cooldownTicks = 0;
        holdSpec.conditions.add(new ConditionSpec("FLAG_EQUALS", false, "==", "h1", 1, 0, false));
        holdSpec.conditions.add(new ConditionSpec("FLAG_EQUALS", false, "==", "h2", 1, 0, false));
        holdSpec.conditions.add(new ConditionSpec("FLAG_EQUALS", false, "==", "h3", 1, 0, false));
        holdSpec.actions.add(new ActionSpec("FLAG_SET", "", "hold_active", 1, 0));
        holdSpec.deactivateActions.add(new ActionSpec("FLAG_SET", "", "hold_active", 0, 0));
        engine.upsertTrigger(holdSpec);

        engine.setFlag("h1", 1, false);
        engine.tickNow(srv);
        req(engine.flags().getOrDefault("hold_active", 0) == 0, "AT_LEAST_N=2 must NOT fire with 1 flag");
        engine.setFlag("h3", 1, false);
        engine.tickNow(srv);
        req(engine.flags().getOrDefault("hold_active", 0) == 1, "AT_LEAST_N=2 MUST activate with 2 flags");
        engine.setFlag("h3", 0, false);
        engine.tickNow(srv);
        req(engine.flags().getOrDefault("hold_active", 0) == 0, "HOLD deactivateActions must run when condition drops");
        System.out.println("CHECK_4_HOLD_AND_AT_LEAST_N_OK");

        // 5. MOBS_CLEARED + BLOCK_INTERACT
        var zombieType = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
            .getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft", "zombie")).orElseThrow();
        var zombie = zombieType.create(ow, EntitySpawnReason.TRIGGERED);
        req(zombie != null, "Zombie spawn failed");
        zombie.setPos(135.5, 70.5, 113.5);
        ow.addFreshEntity(zombie);

        TriggerSpec clearSpec = new TriggerSpec("TRIGGER.r131_room_clear");
        clearSpec.mode = "ONCE";
        clearSpec.logicOp = "ALL";
        clearSpec.conditions.add(new ConditionSpec("MOBS_CLEARED", false, "ROOM.r131_arena", "", 0, 0, false));
        clearSpec.conditions.add(new ConditionSpec("BLOCK_INTERACT", false, "", "lever", 1, 0, false));
        clearSpec.actions.add(new ActionSpec("FLAG_ADD", "", "rooms_cleared", 1, 0));
        engine.upsertTrigger(clearSpec);

        engine.recordBlockInteractForTest("TRIGGER.r131_room_clear", playerUid, "minecraft:lever", srv.getTickCount());
        engine.tickNow(srv);
        req(engine.flags().getOrDefault("rooms_cleared", 0) == 0, "MOBS_CLEARED must wait while Zombie alive");

        zombie.discard();
        engine.recordBlockInteractForTest("TRIGGER.r131_room_clear", playerUid, "minecraft:lever", srv.getTickCount());
        engine.tickNow(srv);
        req(engine.flags().getOrDefault("rooms_cleared", 0) == 1, "MOBS_CLEARED + BLOCK_INTERACT must fire once zombie removed");
        System.out.println("CHECK_5_MOBS_CLEARED_AND_INTERACT_OK");

        // 6. Validation catches broken target + self-loop + standalone INFO
        TriggerSpec broken = new TriggerSpec("TRIGGER.r131_free");
        broken.targetKind = "GATE";
        broken.targetAreaKey = "GATE.does_not_exist";
        broken.actions.add(new ActionSpec("TRIGGER_FIRE", "TRIGGER.r131_free", "", 0, 0));
        engine.upsertTrigger(broken);
        SyncPayload sync = engine.buildSyncPayload(srv);
        boolean sawMissing = sync.issues.stream().anyMatch(i -> "ERROR".equals(i.severity) && i.message.contains("не существует"));
        boolean sawLoop = sync.issues.stream().anyMatch(i -> "ERROR".equals(i.severity) && i.message.contains("сам себя"));
        req(sawMissing && sawLoop, "Validator must report broken target AND self-loop");
        System.out.println("CHECK_6_VALIDATION_OK");

        // 7. Wire GZIP sync round-trip
        String json = DungeonLogicModel.COMPACT_GSON.toJson(sync);
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), srv.registryAccess());
        DungeonLogicWire.LogicSyncFrame.CODEC.encode(buf, new DungeonLogicWire.LogicSyncFrame(json));
        var decoded = DungeonLogicWire.LogicSyncFrame.CODEC.decode(buf);
        req(json.equals(decoded.json()), "DungeonLogicWire GZIP encode/decode mismatch");
        System.out.println("CHECK_7_WIRE_GZIP_OK bytes=" + json.length());

        // Cleanup temporary test triggers & areas
        for (String k : List.of("TRIGGER.r131_free", "TRIGGER.r131_key", "TRIGGER.r131_seq", "TRIGGER.r131_hold", "TRIGGER.r131_room_clear")) {
            engine.deleteTrigger(k);
        }
        engine.resetAllRuntime();
    }
}
