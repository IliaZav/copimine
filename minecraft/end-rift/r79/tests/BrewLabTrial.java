package me.copimine.fabric.brew;

import io.netty.buffer.Unpooled;
import java.util.*;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Headless MC 26.4 Fabric server test & 20-still Room Merge benchmark for R79 Brewing Lab. */
public final class BrewLabTrial implements DedicatedServerModInitializer {
    private boolean started = false;
    private int waitTicks = 0;

    @Override
    public void onInitializeServer() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> started = true);
        ServerTickEvents.END_SERVER_TICK.register(srv -> {
            if (!started) return;
            if (++waitTicks < 10) return;
            started = false;
            int code = 1;
            try {
                runAll(srv);
                System.out.println("BREW_LAB_TRIAL PASS");
                code = 0;
            } catch (Throwable t) {
                t.printStackTrace(System.out);
                System.out.println("BREW_LAB_TRIAL FAIL: " + t);
            } finally {
                srv.halt(false);
                Runtime.getRuntime().halt(code);
            }
        });
    }

    private static void req(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    private static void fillBox(ServerLevel w, BlockPos a, BlockPos b, BlockState state) {
        for (int x = a.getX(); x <= b.getX(); x++) {
            for (int y = a.getY(); y <= b.getY(); y++) {
                for (int z = a.getZ(); z <= b.getZ(); z++) {
                    w.setBlock(new BlockPos(x, y, z), state, 2);
                }
            }
        }
    }

    private static void buildShell(ServerLevel w, int x0, int y0, int z0, int x1, int y1, int z1, BlockState wall) {
        fillBox(w, new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1), wall);
        fillBox(w, new BlockPos(x0 + 1, y0 + 1, z0 + 1), new BlockPos(x1 - 1, y1 - 1, z1 - 1), Blocks.AIR.defaultBlockState());
    }

    private static BlockState vanilla(String id) {
        return BuiltInRegistries.BLOCK.getValue(Identifier.parse("minecraft:" + id)).defaultBlockState();
    }

    private static void runAll(MinecraftServer srv) {
        ServerLevel w = srv.overworld();
        // Force chunks loaded at high sky-clear coordinate
        int ox = 200, oy = 120, oz = 200;
        for (int cx = (ox - 16) >> 4; cx <= (ox + 64) >> 4; cx++) {
            for (int cz = (oz - 16) >> 4; cz <= (oz + 64) >> 4; cz++) {
                w.setChunkForced(cx, cz, true);
            }
        }

        // 1. Cold vanilla cauldron -> no heat beds!
        BlockPos cold = new BlockPos(ox, oy, oz);
        w.setBlock(cold, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), 2);
        BrewGraph.Topology tCold = BrewGraph.scan(w, cold);
        req(tCold != null && tCold.heatBeds().isEmpty() && tCold.vatCount() == 1, "Cold cauldron failed");

        // 2. Starter 1-cauldron still with campfire + lightning rod elbow + lever + barrel + powder tray + rack + press
        BlockPos s1 = new BlockPos(ox + 6, oy + 1, oz);
        w.setBlock(s1.below(), Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true), 2);
        w.setBlock(s1, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), 2);
        w.setBlock(s1.east(), vanilla("lightning_rod"), 2);
        w.setBlock(s1.east().above(), vanilla("lightning_rod"), 2);
        w.setBlock(s1.east(2).above(), vanilla("lightning_rod"), 2);
        w.setBlock(s1.east(2).above().south(), Blocks.LEVER.defaultBlockState(), 2);
        w.setBlock(s1.east(3).above(), Blocks.BARREL.defaultBlockState(), 2);
        w.setBlock(s1.west(), Blocks.IRON_TRAPDOOR.defaultBlockState(), 2);
        w.setBlock(s1.north(), Blocks.ANVIL.defaultBlockState(), 2);
        w.setBlock(s1.above(2), Blocks.IRON_BARS.defaultBlockState(), 2);
        BrewGraph.Topology t1 = BrewGraph.scan(w, s1);
        req(t1 != null, "Starter scan null");
        req(t1.vatCount() == 1 && t1.heatPower() >= 0.8f, "Starter vat/heat mismatch: " + t1.heatPower());
        req(t1.pipes().size() >= 3 && !t1.joints().isEmpty(), "Starter pipes/joints missing: " + t1.pipes().size());
        req(t1.hasPhysicalValve(), "Starter physical lever valve missing");
        req(t1.barrelPos() != null && t1.powderPos() != null && t1.rackPos() != null && t1.pressPos() != null,
            "Starter swappable modules missing: barrel=" + t1.barrelPos() + " powder=" + t1.powderPos() + " rack=" + t1.rackPos() + " press=" + t1.pressPos());
        System.out.println("TEST_STARTER PASS pipes=" + t1.pipes().size() + " joints=" + t1.joints().size());

        // 3. 3x3 multiblock industrial vat (9 cauldrons) with obsidian collars + soul fire + outdoor exhaust
        int vx = ox + 20, vy = oy + 1, vz = oz;
        for (int dx = 0; dx < 3; dx++) {
            for (int dz = 0; dz < 3; dz++) {
                BlockPos p = new BlockPos(vx + dx, vy, vz + dz);
                w.setBlock(p.below(2), Blocks.SOUL_SAND.defaultBlockState(), 2);
                w.setBlock(p.below(), Blocks.SOUL_FIRE.defaultBlockState(), 2);
                w.setBlock(p, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), 2);
            }
        }
        w.setBlock(new BlockPos(vx - 1, vy, vz), Blocks.OBSIDIAN.defaultBlockState(), 2);
        w.setBlock(new BlockPos(vx - 1, vy, vz + 1), vanilla("copper_block"), 2);
        // Tall chimney up to sky air
        for (int h = 1; h <= 6; h++) {
            w.setBlock(new BlockPos(vx + 3, vy + h - 1, vz + 1), vanilla("oxidized_copper_grate"), 2);
        }
        BrewGraph.Topology tBig = BrewGraph.scan(w, new BlockPos(vx + 1, vy, vz + 1));
        req(tBig != null && tBig.vatCount() == 9, "3x3 vat failed: " + (tBig == null ? "null" : tBig.vatCount()));
        req(tBig.soulMode(), "3x3 soulMode not detected");
        req(tBig.shellBonus() > 0.05f, "3x3 shellBonus missing: " + tBig.shellBonus());
        req(tBig.oxidation() > 0.5f, "3x3 oxidation missing: " + tBig.oxidation());
        req(tBig.hasOutdoorExhaust(), "3x3 sky chimney exhaust missing");
        System.out.println("TEST_MULTIBLOCK_9 PASS heat=" + tBig.heatPower() + " shell=" + tBig.shellBonus() + " ox=" + tBig.oxidation());

        // 4. Submerged water scrubber exhaust
        BlockPos sw = new BlockPos(ox + 20, oy + 1, oz + 12);
        w.setBlock(sw.below(2), Blocks.NETHERRACK.defaultBlockState(), 2);
        w.setBlock(sw.below(), Blocks.FIRE.defaultBlockState(), 2);
        w.setBlock(sw, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), 2);
        w.setBlock(sw.east(), vanilla("lightning_rod"), 2);
        w.setBlock(sw.east(2), Blocks.WATER.defaultBlockState(), 2);
        BrewGraph.Topology tSub = BrewGraph.scan(w, sw);
        req(tSub != null && tSub.hasWaterScrubber(), "Submerged water scrubber not detected");
        System.out.println("TEST_WATER_SCRUBBER PASS");

        // 5. Room Merge: closed cellar (5x5x4) vs roof-hole vented cellar
        int cx = ox, cy = oy + 10, cz = oz + 20;
        buildShell(w, cx, cy, cz, cx + 6, cy + 4, cz + 6, Blocks.STONE_BRICKS.defaultBlockState());
        BrewRoomManager.ScanMetrics closedM = BrewRoomManager.scanEnclosure(w, new BlockPos(cx + 3, cy + 1, cz + 3), List.of());
        req(closedM.skyOpenings() == 0 && closedM.ventFactor() < 0.1f, "Closed cellar vented unexpectedly: " + closedM.ventFactor());
        // Punch 1x1 roof hole!
        w.setBlock(new BlockPos(cx + 3, cy + 4, cz + 3), Blocks.AIR.defaultBlockState(), 2);
        BrewRoomManager.ScanMetrics ventedM = BrewRoomManager.scanEnclosure(w, new BlockPos(cx + 3, cy + 1, cz + 3), List.of());
        req(ventedM.ventFactor() > closedM.ventFactor() + 0.15f, "Roof hole did not increase ventFactor");
        float dClosed = 0f, dVented = 0f;
        for (int s = 0; s < 20; s++) {
            float rate = BrewRoomManager.combinedSteamRate(1.0f, 1, closedM.volume());
            dClosed = BrewRoomManager.stepDensity(dClosed, rate, closedM.ventFactor(), 1.0f);
            dVented = BrewRoomManager.stepDensity(dVented, rate, ventedM.ventFactor(), 1.0f);
        }
        req(dClosed > dVented * 1.4f, "Closed room should accumulate far denser steam than vented: " + dClosed + " vs " + dVented);
        System.out.println("TEST_VENTING PASS closed=" + dClosed + " vented=" + dVented + " skyHoles=" + ventedM.skyOpenings());

        // 6. 20-still hangar Room Merge & TPS/packet benchmark!
        int hx = ox + 16, hy = oy + 10, hz = oz + 20;
        buildShell(w, hx, hy, hz, hx + 14, hy + 5, hz + 14, Blocks.DEEPSLATE_BRICKS.defaultBlockState());
        BrewRoomManager mgr = new BrewRoomManager();
        long t0 = System.nanoTime();
        var anchors = new ArrayList<BlockPos>(20);
        for (int i = 0; i < 20; i++) {
            int sx = hx + 2 + (i % 5) * 2;
            int sz = hz + 2 + (i / 5) * 2;
            BlockPos ap = new BlockPos(sx, hy + 1, sz);
            w.setBlock(ap.below(), Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true), 2);
            w.setBlock(ap, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), 2);
            anchors.add(ap);
            mgr.attachOrMerge(w, ap, List.of(), i);
        }
        double attachMs = (System.nanoTime() - t0) / 1e6;
        req(mgr.rooms().size() == 1, "Expected 20 stills to merge into 1 room, got " + mgr.rooms().size());
        BrewRoomManager.Room hangar = mgr.rooms().iterator().next();
        req(hangar.stillAnchors.size() == 20, "Hangar room missing merged stills: " + hangar.stillAnchors.size());

        // Benchmark 200 ticks of round-robin budget
        long t1ns = System.nanoTime();
        int maxScansPerTick = 0;
        for (int tk = 0; tk < 200; tk++) {
            int sc = mgr.refreshBudget(tk, a -> List.of());
            if (sc > maxScansPerTick) maxScansPerTick = sc;
        }
        double benchMs = (System.nanoTime() - t1ns) / 1e6;
        req(maxScansPerTick <= BrewRoomManager.MAX_SCANS_PER_TICK, "Scan budget violated: " + maxScansPerTick);

        // Soft damping curve: 20 stills should NOT produce 20x the fog rate of 1 still.
        float r1 = BrewRoomManager.combinedSteamRate(1.0f, 1, hangar.volume);
        float r20 = BrewRoomManager.combinedSteamRate(20.0f, 20, hangar.volume);
        req(r20 > r1 * 4f && r20 < r1 * 10f, "Soft 20-still damping out of range: r1=" + r1 + " r20=" + r20);
        System.out.println("TEST_ROOM_MERGE_20 PASS rooms=" + mgr.rooms().size()
            + " mergedStills=" + hangar.stillAnchors.size()
            + " attachMs=" + String.format("%.2f", attachMs)
            + " bench200tMs=" + String.format("%.2f", benchMs)
            + " r1=" + String.format("%.3f", r1) + " r20=" + String.format("%.3f", r20)
            + " maxScansTick=" + maxScansPerTick);

        // 7. Staggered 5-TNT cascade blast queue (max 1 per 8 ticks!)
        for (int i = 0; i < 5; i++) mgr.enqueueBlast(w, anchors.get(i), 7.8f, true, 100);
        req(mgr.pollReadyBlast(100) != null, "First blast should fire immediately");
        req(mgr.pollReadyBlast(103) == null, "Second blast must wait >=8 ticks");
        req(mgr.pollReadyBlast(108) != null, "Second blast should fire at +8 ticks");
        req(mgr.queuedBlastCount() == 3, "Expected 3 queued blasts left");
        System.out.println("TEST_CASCADE_QUEUE PASS gap=8t");

        // 8. Wire codec round-trips (RoomFrame, StillFrame, EventFrame)
        var rf = hangar.toFrame();
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), srv.registryAccess());
        BrewWire.RoomFrame.CODEC.encode(buf, rf);
        var rf2 = BrewWire.RoomFrame.CODEC.decode(buf);
        req(rf2.roomId() == rf.roomId() && rf2.stillCount() == 20, "RoomFrame codec mismatch");

        var sf = new BrewWire.StillFrame(s1, t1.vats(), t1.pipes(), t1.joints(), t1.valvePos(),
            true, true, t1.barrelPos(), BrewGraph.OUT_BARREL, 0.75f, (byte) 2, 0.8f, 0.6f, 0.5f,
            0.9f, 0.3f, 0x45D9C4, 4, true, true, false, 2, 1, 3, 7);
        buf.clear();
        BrewWire.StillFrame.CODEC.encode(buf, sf);
        var sf2 = BrewWire.StillFrame.CODEC.decode(buf);
        req(sf2.anchor().equals(s1) && sf2.agingTier() == 2 && sf2.mixTint() == 0x45D9C4 && sf2.rackCount() == 2,
            "StillFrame codec mismatch");

        var ef = new BrewWire.EventFrame(BrewWire.EV_VALVE_BLAST, s1, 0xFFFFFF, 1.4f, 2);
        buf.clear();
        BrewWire.EventFrame.CODEC.encode(buf, ef);
        var ef2 = BrewWire.EventFrame.CODEC.decode(buf);
        req(ef2.kind() == BrewWire.EV_VALVE_BLAST && ef2.pos().equals(s1), "EventFrame codec mismatch");
        buf.release();
        System.out.println("TEST_WIRE_CODECS PASS");

        // 9. Verify BrewLabModule loaded as DedicatedServerModInitializer
        req(BrewLabModule.instance() != null, "BrewLabModule.instance() is null!");
        System.out.println("TEST_MODULE_LOADED PASS activeStills=" + BrewLabModule.instance().activeStillCount());
    }
}
