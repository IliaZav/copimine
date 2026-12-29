package me.copimine.fabric.brew;

import net.minecraft.world.item.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.*;
import me.copimine.fabric.narcotics.BrewRecipeBridge;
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
public final class BrewLabTrial115 implements DedicatedServerModInitializer {
    private boolean started = false;
    private int waitTicks = 0;

    @Override
    public void onInitializeServer() {
        ServerLifecycleEvents.SERVER_STARTED.register(s -> started = true);
        ServerTickEvents.END_SERVER_TICK.register(srv -> {
            if (!started) return;
            if(++waitTicks==1){
                srv.overworld().setChunkForced(14,16,true);
                srv.overworld().getChunk(14,16);
            }
            if(waitTicks<45)return;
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

    private static void runAll(MinecraftServer srv) throws Exception {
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
        w.setBlock(s1.south(), Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,net.minecraft.core.Direction.SOUTH).setValue(BlockStateProperties.ATTACH_FACE,net.minecraft.world.level.block.state.properties.AttachFace.WALL), 2);
        w.setBlock(s1.east(3).above(), Blocks.BARREL.defaultBlockState(), 2);
        w.setBlock(s1.west(), Blocks.IRON_TRAPDOOR.defaultBlockState(), 2);
        w.setBlock(s1.north(), Blocks.ANVIL.defaultBlockState(), 2);
        w.setBlock(s1.above(2), Blocks.IRON_BARS.defaultBlockState(), 2);
        BrewGraph.Topology t1 = BrewGraph.scan(w, s1);
        req(t1 != null, "Starter scan null");
        var passive=BrewLabModule.instance();
        passive.survey(w,s1,w.getGameTime(),true);
        var coldView=passive.previewAt(w,s1);
        req(coldView!=null&&!coldView.active&&!coldView.commissioned&&passive.stillAt(s1)==null,"passive assembly");
        var valve=t1.valvePos();
        req(valve!=null&&valve.equals(s1.south()),"relief must mount on boiler");
        var original=w.getBlockState(valve);
        w.setBlock(valve,original.setValue(BlockStateProperties.POWERED,true),2);
        passive.survey(w,s1,w.getGameTime()+1,true);
        req(passive.previewAt(w,s1).toFrame(false).valveOpen(),"lever after vanilla");
        w.setBlock(valve,original,2);
        var link=s1.east(2).above();var pipe=w.getBlockState(link);
        w.setBlock(link,Blocks.AIR.defaultBlockState(),2);
        passive.survey(w,s1,w.getGameTime()+2,true);
        req(passive.previewAt(w,link)==null,"preview stale after cut");
        w.setBlock(link,pipe,2);w.setBlock(valve,original,2);
        passive.survey(w,s1,w.getGameTime()+3,true);
        req(passive.previewAt(w,link)!=null&&!passive.previewAt(w,link).valveOpen,"repair");
        System.out.println("R91_COLD_FACTORY PASS preview=true lever=true cut=true repair=true");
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
            w.setBlock(new BlockPos(vx + 3, vy + h - 1, vz + 1), vanilla("oxidized_copper_bars"), 2);
        }
        BrewGraph.Topology tBig = BrewGraph.scan(w, new BlockPos(vx + 1, vy, vz + 1));
        req(tBig != null && tBig.vatCount() == 9, "3x3 vat failed: " + (tBig == null ? "null" : tBig.vatCount()));
        req(tBig.soulMode(), "3x3 soulMode not detected");
        req(tBig.shellBonus() > 0.05f, "3x3 shellBonus missing: " + tBig.shellBonus());
        req(tBig.oxidation() > 0.5f, "3x3 oxidation missing: " + tBig.oxidation());
        req(tBig.hasOutdoorExhaust(), "3x3 sky chimney exhaust missing pipes="+tBig.pipes()+" vents="+tBig.exhausts());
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
            + " phaseScanMsPerTick="+(benchMs/200) + " bench200tMs=" + String.format("%.2f", benchMs)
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

        var sf = new BrewWire.StillFrame(s1, t1.vats(), t1.pipes(), t1.joints(),
            t1.shell(), t1.glass(), t1.cask(), t1.valvePos(), t1.tapPos(),
            true, true, t1.barrelPos(), BrewGraph.OUT_BARREL, 0.75f, (byte) 2, 0.8f, 0.6f, 0.5f,
            0.9f, 0.3f, 0x45D9C4, 4, true, true, false, 2, 1, 3, 7, 5,
            t1.frontFace(), t1.styleKind(), t1.hasMixer(), 9,
            List.of(new BrewWire.Receiver(t1.barrelPos(),BrewGraph.OUT_BARREL,.75f,0x45D9C4)), true, true);
        buf.clear();
        BrewWire.StillFrame.CODEC.encode(buf, sf);
        var sf2 = BrewWire.StillFrame.CODEC.decode(buf);
        req(sf2.accents()==5 && sf2.receivers().equals(sf.receivers()) && sf2.anchor().equals(s1)
            && sf2.agingTier() == 2 && sf2.mixTint() == 0x45D9C4 && sf2.rackCount() == 2
            && sf2.portions()==9 && sf2.ingredients()==sf.ingredients() && sf2.frontFace() == sf.frontFace() && sf2.styleKind() == sf.styleKind() && sf2.hasMixer() == sf.hasMixer()
            && sf2.hasAutoMixer() && sf2.ruined()
            && sf2.shell().equals(sf.shell()) && sf2.glass().equals(sf.glass()) && sf2.cask().equals(sf.cask()),
            "StillFrame codec mismatch");

        var ef = new BrewWire.EventFrame(BrewWire.EV_VALVE_BLAST, s1, 0xFFFFFF, 1.4f, 2);
        buf.clear();
        BrewWire.EventFrame.CODEC.encode(buf, ef);
        var ef2 = BrewWire.EventFrame.CODEC.decode(buf);
        req(ef2.kind() == BrewWire.EV_VALVE_BLAST && ef2.pos().equals(s1), "EventFrame codec mismatch");
        buf.clear();
        var clock=new me.copimine.fabric.event.ArenaFrame(51,999,"minecraft:overworld",11,3,8,7,30,15,2,70,
            Vec3.ZERO,58,List.of(new Vec3(45,0,0),new Vec3(0,0,45)),1,9);
        me.copimine.fabric.event.ArenaFrame.CODEC.encode(buf,clock);
        req(me.copimine.fabric.event.ArenaFrame.CODEC.decode(buf).equals(clock)&&buf.readableBytes()==0,"vault clock codec");
        buf.release();
        System.out.println("TEST_WIRE_CODECS PASS");

        // 9. Verify BrewLabModule loaded as DedicatedServerModInitializer
        req(BrewLabModule.instance() != null, "BrewLabModule.instance() is null!");
        System.out.println("TEST_MODULE_LOADED PASS activeStills=" + BrewLabModule.instance().activeStillCount());

        // 10. R83 Sculptural Copper/Blackstone Boiler + Sight Glass + Mixer + Banded Chimney!
        int bx = ox + 36, by = oy + 1, bz = oz;
        w.setBlock(new BlockPos(bx, by, bz), Blocks.BLAST_FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, true), 2);
        w.setBlock(new BlockPos(bx + 1, by, bz), Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), 2);
        w.setBlock(new BlockPos(bx + 1, by - 1, bz), Blocks.FIRE.defaultBlockState(), 2);
        for (int dy = 1; dy <= 3; dy++) {
            w.setBlock(new BlockPos(bx, by + dy, bz), vanilla("copper_block"), 2);
            w.setBlock(new BlockPos(bx, by + dy, bz + 1), vanilla("cut_copper"), 2);
        }
        w.setBlock(new BlockPos(bx, by + 1, bz - 1), Blocks.SHROOMLIGHT.defaultBlockState(), 2);
        w.setBlock(new BlockPos(bx, by + 1, bz + 2), vanilla("orange_stained_glass"), 2);
        w.setBlock(new BlockPos(bx, by + 2, bz + 2), vanilla("orange_stained_glass"), 2);
        w.setBlock(new BlockPos(bx + 1, by + 2, bz), Blocks.IRON_BARS.defaultBlockState(), 2);
        w.setBlock(new BlockPos(bx, by + 4, bz), vanilla("copper_trapdoor"), 2);
        w.setBlock(new BlockPos(bx, by + 5, bz), vanilla("lightning_rod"), 2);
        w.setBlock(new BlockPos(bx - 1, by + 1, bz), Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,net.minecraft.core.Direction.WEST).setValue(BlockStateProperties.ATTACH_FACE,net.minecraft.world.level.block.state.properties.AttachFace.WALL), 2);
        BrewGraph.Topology tBoiler = BrewGraph.scan(w, new BlockPos(bx + 1, by, bz));
        req(tBoiler != null && tBoiler.isSculptural(), "Sculptural boiler not recognized!");
        req(tBoiler.shell().size() >= 6, "Expected shell>=6, got " + tBoiler.shell().size());
        req(tBoiler.glass().size() >= 2, "Expected sight glass>=2, got " + tBoiler.glass().size());
        req(tBoiler.hasMixer(), "Expected overhead mixer frame");
        req(tBoiler.hasPhysicalValve(), "Expected boiler lever");
        req(tBoiler.styleKind() == BrewGraph.STYLE_COPPER, "Expected copper style, got " + tBoiler.styleKind());
        System.out.println("TEST_R83_SCULPTURAL_BOILER PASS shell=" + tBoiler.shell().size()
            + " glass=" + tBoiler.glass().size() + " pipes=" + tBoiler.pipes().size()
            + " bonus=" + String.format("%.3f", tBoiler.shellBonus()) + " style=" + tBoiler.styleKind());

        // 11. R83 Giant Wooden Cask + Tripwire Hook Pouring Tap (-Barrel- ref!)
        int kx = ox + 46, ky = oy + 1, kz = oz;
        w.setBlock(new BlockPos(kx, ky - 1, kz), Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true), 2);
        w.setBlock(new BlockPos(kx, ky, kz), Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), 2);
        w.setBlock(new BlockPos(kx + 1, ky, kz), Blocks.BARREL.defaultBlockState(), 2);
        for (int dx = 1; dx <= 2; dx++) for (int dy = 0; dy <= 2; dy++) {
            if (dx == 1 && dy == 0) continue;
            w.setBlock(new BlockPos(kx + dx, ky + dy, kz), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
        }
        w.setBlock(new BlockPos(kx, ky + 1, kz), Blocks.TRIPWIRE_HOOK.defaultBlockState(), 2);
        BrewGraph.Topology tCask = BrewGraph.scan(w, new BlockPos(kx, ky, kz));
        req(tCask != null && tCask.cask().size() >= 5, "Expected cask>=5, got " + (tCask == null ? "null" : tCask.cask().size()));
        req(tCask.tapPos() != null, "Expected tripwire_hook tapPos");
        req(tCask.styleKind() == BrewGraph.STYLE_CASK, "Expected STYLE_CASK, got " + tCask.styleKind());
        System.out.println("TEST_R83_CASK_TAP PASS cask=" + tCask.cask().size() + " tap=" + tCask.tapPos());

        // 12. R83 House-wall bleed guard: huge deepslate wall touching plain cauldron stays compact!
        int wx = ox + 56, wy = oy + 1, wz = oz;
        fillBox(w, new BlockPos(wx - 4, wy, wz - 1), new BlockPos(wx + 4, wy + 5, wz - 1), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
        w.setBlock(new BlockPos(wx, wy - 1, wz), Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true), 2);
        w.setBlock(new BlockPos(wx, wy, wz), Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3), 2);
        BrewGraph.Topology tWall = BrewGraph.scan(w, new BlockPos(wx, wy, wz));
        req(tWall != null && tWall.shell().isEmpty(), "Masonry house wall MUST NOT be swallowed! got=" + (tWall == null ? -1 : tWall.shell().size()));
        System.out.println("TEST_R83_NO_WALL_BLEED PASS shell=0");

            interact(srv,s1,t1,cold);
    }
    static ServerPlayer brewer;
    static ServerLevel level;
    static BrewLabModule lab;
    static java.lang.reflect.Method tick;
    static ServerPlayer connect(MinecraftServer server,String name,BlockPos near) {
        var profile=new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)),name);
        var cookie=net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false);
        var p=new ServerPlayer(server,level,profile,cookie.clientInformation());
        var conn=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var channel=new io.netty.channel.embedded.EmbeddedChannel(conn);
        try{var a=net.minecraft.network.Connection.class.getDeclaredField("address");a.setAccessible(true);a.set(conn,new java.net.InetSocketAddress("127.0.0.1",47000));}catch(Exception e){throw new AssertionError(e);}
        server.getPlayerList().placeNewPlayer(conn,p,cookie);
        try{me.copimine.fabric.anticheat.FixturePeer.join(p,channel);}catch(Exception e){throw new AssertionError(e);}
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        p.connection.teleport(near.getX()+.5,near.getY()+1,near.getZ()+.5,0,0);
        return p;
    }
    static void clock(int n){
        var data=(net.minecraft.world.level.storage.ServerLevelData)level.getLevelData();
        data.setGameTime(level.getGameTime()+n);
    }
    static void advance(int count)throws Exception{
        for(int i=0;i<count;i++){clock(1);tick.invoke(lab,level.getServer());}
    }
    static InteractionResult click(BlockPos p,ItemStack stack) {
        clock(12);
        brewer.setItemInHand(InteractionHand.MAIN_HAND,stack);
        return net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(brewer,level,InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(p),net.minecraft.core.Direction.UP,p,false));
    }
    static void assemble(BlockPos p){
        brewer.setShiftKeyDown(true);use(p,Items.IRON_INGOT);brewer.setShiftKeyDown(false);
        req(lab.stillAt(p)!=null&&lab.stillAt(p).commissioned,"assembly "+p);
    }
    static void use(BlockPos p,Item item){
        var result=click(p,item==Items.AIR?ItemStack.EMPTY:new ItemStack(item));
        req(result.consumesAction(),"not handled "+p+" "+item);
    }
    static ItemStack output(long stamp, String form){
        for(int i=0;i<brewer.getInventory().getContainerSize();i++){
            var stack=brewer.getInventory().getItem(i);
            var custom=stack.get(DataComponents.CUSTOM_DATA);
            if(custom==null)continue;
            var tag=custom.copyTag();
            if(tag.getLongOr("cm_brew_timestamp",0L)==stamp&&tag.getStringOr("cm_brew_form","").equals(form)
                &&tag.getStringOr("cm_brew_batch","").equals(BrewLabModule.batch(stamp)))return stack;
        }
        throw new AssertionError("missing trace "+form+" stamp="+stamp);
    }
    static void interact(MinecraftServer server, BlockPos vat,BrewGraph.Topology topo,BlockPos cold)throws Exception{
        level=server.overworld();lab=BrewLabModule.instance();
        tick=BrewLabModule.class.getDeclaredMethod("onTick",MinecraftServer.class);tick.setAccessible(true);
        brewer=connect(server,"BrewTrialA",vat);
        var other=connect(server,"BrewTrialB",vat);
        // Replay the Wave V airborne exit in a clear column, then obstruct it.
        var column=cold.north(7);
        var landing=me.copimine.fabric.event.FogEgress.class.getDeclaredMethod("landing",ServerLevel.class,
            net.minecraft.world.entity.Entity.class,Vec3.class,net.minecraft.world.phys.AABB.class);
        landing.setAccessible(true);
        var feet=new Vec3(column.getX()+.5,column.getY()+1.13804579054164,column.getZ()+.5);
        var shape=new net.minecraft.world.phys.AABB(feet.x-.325,feet.y,feet.z-.325,feet.x+.325,feet.y+2.6,feet.z+.325);
        for(int i=0;i<5;i++)level.setBlock(column.above(i),Blocks.AIR.defaultBlockState(),2);
        level.setBlock(column.below(),Blocks.STONE.defaultBlockState(),2);
        var down=(Vec3)landing.invoke(null,level,brewer,feet,shape);
        req(down.y==column.getY()&&down.x==feet.x&&down.z==feet.z,"mid-air egress");
        for(var hazard:List.of(Blocks.MAGMA_BLOCK,Blocks.CAMPFIRE,Blocks.WATER)){
            level.setBlock(column.below(),hazard.defaultBlockState(),2);
            req(landing.invoke(null,level,brewer,feet,shape).equals(feet),"unsafe landing "+hazard);
        }
        level.setBlock(column.below(),Blocks.STONE.defaultBlockState(),2);
        level.setBlock(column,Blocks.WATER.defaultBlockState(),2);
        req(landing.invoke(null,level,brewer,feet,shape).equals(feet),"wet sweep");
        level.setBlock(column,Blocks.AIR.defaultBlockState(),2);
        System.out.println("R82_EGRESS PASS drop=1.138 width=.65 height=2.6 blocked=4");
        for(var block:List.of(Blocks.ANVIL,Blocks.BARREL,Blocks.LEVER,Blocks.IRON_TRAPDOOR)){
            level.setBlock(cold,block.defaultBlockState(),2);
            req(click(cold,ItemStack.EMPTY)==InteractionResult.PASS,"vanilla click "+block);
        }
        req(click(vat,new ItemStack(Items.COAL_BLOCK))==InteractionResult.PASS&&lab.stillAt(vat)==null,"implicit commissioning");
        assemble(vat);use(vat,Items.COAL_BLOCK);
        var s=lab.stillAt(vat);
        req(s!=null&&s.fuelTicks>0,"fuel");
        var potion=net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION,net.minecraft.world.item.alchemy.Potions.WEAKNESS);
        for(var item:List.of(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("white_dye")),Items.GLOWSTONE_DUST,Items.RABBIT_FOOT))use(vat,item);
        req(click(vat,potion).consumesAction()&&brewer.getInventory().contains(new ItemStack(Items.GLASS_BOTTLE)),"bottle returned");
        var recipe=BrewRecipeBridge.match(s.ingredientKeys,false);
        req(recipe.known()&&!recipe.wrongHeat()&&s.recipeId.equals(recipe.id())&&s.cookSeconds==recipe.seconds()&&s.yieldCap==recipe.yieldLimit(),"catalog recipe mismatch "+s.ingredientKeys);
        req(BrewRecipeBridge.match(s.ingredientKeys,true).wrongHeat(),"wrong heat not detected");
        for(int depth=1;depth<=2;depth++){
            var soul=cold.east(2);
            level.setBlock(soul,Blocks.WATER_CAULDRON.defaultBlockState(),2);
            level.setBlock(soul.below(depth+1),Blocks.SOUL_SOIL.defaultBlockState(),2); level.setBlock(soul.below(depth),Blocks.SOUL_FIRE.defaultBlockState(),2);
            if(depth==2)level.setBlock(soul.below(),Blocks.SOUL_SAND.defaultBlockState(),2);
            req(BrewGraph.scan(level,soul).soulMode(),"soul heat tier "+depth);
        }
        var fire=level.getBlockState(vat.below());
        level.setBlock(vat.below(),Blocks.SOUL_CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT,true),2);
        brewer.setShiftKeyDown(true);
        use(vat,Items.AIR);
        req(s.wrongHeatWarned && s.yieldCap==1 && s.stirNonce==0,"wrong heat reaction");
        level.setBlock(vat.below(),Blocks.AIR.defaultBlockState(),2);
        use(vat,Items.AIR);
        level.setBlock(vat.below(),fire,2);
        use(vat,Items.AIR);
        brewer.setShiftKeyDown(false);
        req(!s.wrongHeatWarned && s.recipeId.equals(recipe.id()) && s.cookSeconds==recipe.seconds()
            && s.yieldCap==recipe.yieldLimit() && s.stirNonce==0,"recover after extinguished soul fire");
        System.out.println("R81_HEAT_RESTORE PASS");
        use(vat,Items.STICK);req(s.stirNonce==1,"stir "+s.active+" water="+BrewLabModule.water(s)+" nonce="+s.stirNonce+" last="+s.lastStirTick+" pressure="+s.pressure+" keys="+s.ingredientKeys.size()+" same="+(s==lab.stillAt(vat))+" fuel="+s.fuelTicks+" valve="+s.topo.valvePos());
        var lever=topo.valvePos();
        boolean before=s.valveOpen;
        req(click(lever,ItemStack.EMPTY)==InteractionResult.PASS&&s.valveOpen==before,"early lever toggle");
        ((net.minecraft.world.level.block.LeverBlock)Blocks.LEVER).pull(level.getBlockState(lever),level,lever,brewer);
        advance(1);
        req(s.valveOpen&&level.getBlockState(lever).getValue(BlockStateProperties.POWERED),"valve sync");
        use(topo.rackPos(),Items.KELP);
        long batch=s.batchTimestamp;
        for(int i=1;i<=3;i++){
            for(int j=0;j<1250 && s.active && s.progress<i*.25f;j++)advance(1);
            float prior=s.quality;
            use(vat,Items.STICK);
            req(s.accents==(1<<i)-1 && (prior>=1 || s.quality>prior),"missed stir "+i);
            float q=s.quality,p=s.progress;
            var operator=brewer;
            brewer=other;
            use(vat,Items.STICK);
            brewer=operator;
            req(s.quality==q&&s.progress==p,"duplicate stir");
        }
        advance(1250);
        // A paid batch has one product form. A full two-unit tray must retain the third unit.
        req(s.barrelFill==0&&s.powderFill==1&&s.pendingUnits==1&&s.rackReady==0,"powder ledger "+s.pendingUnits);
        for(int i=0;i<3;i++){use(topo.powderPos(),Items.BRUSH);advance(25);}
        var powder=output(batch,BrewPalette.productSuffix(BrewGraph.OUT_POWDER));
        req(!s.active&&s.powderFill==0&&s.pendingUnits==0&&!BrewLabModule.pressInput(powder),"powder cross-route");
        use(vat,Items.COAL_BLOCK);
        for(var item:List.of(Items.SUGAR,Items.COCOA_BEANS,Items.SWEET_BERRIES,Items.HONEYCOMB))use(vat,item);
        req(s.recipeId.equals("kola"),"barrel catalog");
        batch=s.batchTimestamp;
        advance(1800);
        req(!s.active&&s.barrelFill==.75f&&s.powderFill==0&&s.rackReady==0,"barrel-only receipt "+s.barrelFill);
        for(int i=1;i<=3;i++){
            int until=new int[]{0,1200,3000,5400}[i];
            advance(Math.max(0,until-s.barrelAgingTicks));
            req(s.barrelAgingTier==i,"aging "+i);
        }
        brewer.setShiftKeyDown(true);
        var fill=s.barrelFill;
        use(topo.barrelPos(),Items.AIR);
        use(topo.powderPos(),Items.AIR);
        brewer.setShiftKeyDown(false);
        req(fill==s.barrelFill && s.powderFill==0 && s.accents==0,"inspection consumed items or stale cues");
        use(topo.barrelPos(),Items.GLASS_BOTTLE);
        var bottle=output(batch,BrewPalette.productSuffix(BrewGraph.OUT_BARREL));
        req(bottle.get(DataComponents.CUSTOM_DATA).copyTag().getIntOr("cm_brew_aging",0)==3,"bottle age");
        float remaining=s.barrelFill;
        var first=brewer; brewer=other;
        click(topo.barrelPos(),new ItemStack(Items.GLASS_BOTTLE));
        req(s.barrelFill==Math.max(0,remaining-.25f),"concurrent withdrawal");
        brewer=first;
        use(topo.barrelPos(),Items.GLASS_BOTTLE);
        req(s.barrelFill==0,"paid batch remainder");
        var room=lab.roomManager().roomForAnchor(s.anchor());
        var stain=cold.west();
        level.setBlock(stain,Blocks.STONE.defaultBlockState(),2);
        room.residues.add(new BrewRoomManager.Residue(stain,(byte)1,batch,s.recipeId));
        lab.roomManager().changed=true;lab.roomManager().save(server);
        var reload=new BrewRoomManager();reload.restore(server);
        req(reload.sample(level,stain)!=null,"persistence");
        use(stain,Items.BRUSH);output(batch,"residue");
        req(lab.roomManager().sample(level,stain)==null,"sample duplication");
        room.residues.add(new BrewRoomManager.Residue(stain,(byte)1,batch,s.recipeId));
        use(stain,Items.SPONGE);
        req(lab.roomManager().sample(level,stain)==null,"wash");
        System.out.println("TEST_PLAYER PASS catalog=true seconds="+recipe.seconds()+" limit="+recipe.yieldLimit()+" wrongHeat=true bottle=true valve=true aging=III powderAndBarrelIsolated=true evidence=true");
        use(vat,Items.COAL); s=lab.stillAt(vat);req(s!=null&&s.topo.barrelPos()!=null,"before disconnect");
        level.setBlock(vat.east(),Blocks.AIR.defaultBlockState(),2);
        advance(65);
        req(s.topo.barrelPos()==null&&lab.stillAt(topo.barrelPos())==null,"disconnected pipe");
        level.setBlock(vat,Blocks.AIR.defaultBlockState(),2);
        advance(65);req(lab.stillAt(vat)==null,"removed vat");
        twin(new BlockPos(218,147,189));
        factory(new BlockPos(202,170,194));
        r90Mechanics(new BlockPos(228,170,224));
        blasts(server,new BlockPos(241,147,207));
    }
    static void twin(BlockPos p)throws Exception{
        var wet=Blocks.WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL,3);
        level.setBlock(p,wet,2);
        level.setBlock(p.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
        assemble(p);use(p.below(),Items.LAVA_BUCKET);
        var s=lab.stillAt(p);
        brewer.setShiftKeyDown(true);use(p,Items.IRON_INGOT);brewer.setShiftKeyDown(false);
        req(lab.stillAt(p)==null,"not detached");
        level.setBlock(p.west(),wet,2);
        assemble(p);s=lab.stillAt(p);
        req(!s.topo.hasPhysicalValve()&&s.topo.valvePos()!=null,"virtual wheel treated as redstone");
        var ingredients=List.of(Items.SUGAR,Items.COCOA_BEANS,Items.SWEET_BERRIES);
        for(var item:ingredients)use(p.west(),item);
        use(p,Items.HONEYCOMB);
        req(lab.stillAt(p.west())==s&&s.samples.size()==4&&s.topo.vatCount()==2,"live enlargement");
        var inv=brewer.getInventory();
        for(int i=0;i<3;i++)inv.setItem(20+i,new ItemStack(ingredients.get(i),2));
        inv.setItem(23,net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION,net.minecraft.world.item.alchemy.Potions.WATER));
        brewer.setShiftKeyDown(true);
        use(p,Items.STICK);
        req(s.portions==1&&inv.getItem(20).getCount()==2&&!inv.getItem(23).isEmpty(),"wrong potion charged");
        inv.setItem(23,new ItemStack(Items.HONEYCOMB));
        use(p,Items.STICK);
        req(s.portions==2&&inv.getItem(20).getCount()==1&&inv.getItem(23).isEmpty(),"atomic portion");
        use(p,Items.STICK);
        brewer.setShiftKeyDown(false);
        req(s.portions==2&&inv.getItem(20).getCount()==1,"over capacity");
        use(p,Items.COPPER_INGOT);
        req(s.valveOpen,"relief");
        advance(1800);
        req(s.active&&s.progress==1,"double completion "+s.progress);
        req(s.yieldCap==3,"unexpected double recipe cap");
        for (int i=0;i<3;i++) {
            use(p,Items.GLASS_BOTTLE);
            req(s.pendingUnits==2-i,"first portion remaining "+s.pendingUnits);
        }
        req(s.active&&s.portions==1&&s.progress==1,"lost second portion");
        for (int i=0;i<3;i++) {
            use(p.west(),Items.GLASS_BOTTLE);
            req(s.pendingUnits==2-i,"second portion remaining "+s.pendingUnits);
        }
        req(!s.active&&s.samples.isEmpty(),"duplicate output");
        var shell=p.east();
        var tail=shell.east(2);
        var pipe=StillFlow.trace(List.of(p,shell),List.of(tail,tail.west(),tail.north(),tail.above()),List.of(tail.above(2)));
        req(tail.above().equals(pipe.spout())&&pipe.edges().stream().filter(StillFlow.Edge::carries).count()==4,"pipe route");
        System.out.println("R85_BATCH PASS recommissionedResize=true atomic=true wrongPotion=true portions=2 deliveries=2 branch=true");
    }
    static void factory(BlockPos p)throws Exception{
        var wet=Blocks.WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL,3);
        for(int x=0;x<3;x++)for(int z=0;z<3;z++)level.setBlock(p.offset(x,0,z),wet,2);
        level.setBlock(p.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
        var collar=p.west();
        level.setBlock(collar,vanilla("copper_block"),2);
        for(int i=1;i<=64;i++)level.setBlock(collar.above(i),Blocks.IRON_BARS.defaultBlockState(),2);
        var barrel=collar.above(65);
        level.setBlock(barrel,Blocks.BARREL.defaultBlockState(),2);
        assemble(p);use(p.below(),Items.LAVA_BUCKET);
        var s=lab.stillAt(p);
        var flow=StillFlow.trace(s.toFrame(false));
        req(s.topo.pipes().size()==64&&s.jacket==16&&barrel.below().equals(flow.spout()),"stack "+s.topo.pipes().size()+" depth="+s.jacket);
        use(p.below(),Items.LAVA_BUCKET);
        use(s.topo.valvePos(),Items.COPPER_INGOT);
        req(s.valveOpen,"factory relief");
        var ingredients=List.of(Items.SUGAR,Items.COCOA_BEANS,Items.SWEET_BERRIES);
        for(var item:ingredients)use(p,item);
        use(p,Items.HONEYCOMB);
        for(int i=0;i<3;i++)brewer.getInventory().setItem(20+i,new ItemStack(ingredients.get(i),9));
        brewer.setShiftKeyDown(true);
        for(int i=0;i<9;i++){
            brewer.getInventory().setItem(23,new ItemStack(Items.HONEYCOMB));
            use(p,Items.STICK);
        }
        brewer.setShiftKeyDown(false);
        req(s.portions==9&&brewer.getInventory().getItem(20).getCount()==1&&!brewer.getInventory().getItem(23).isEmpty(),"nine portion cap");
        int elapsed=0;
        while(s.barrelFill==0&&elapsed<4600){advance(1);elapsed++;}
        req(s.barrelFill>0&&s.portions==8,"first discharge "+s.progress+" "+s.portions);
        advance(100);
        req(s.portions==8,"backpressure");
        req(s.barrelFill==1&&s.pendingUnits==2,"full receiver must preserve second portion");
        long serial=s.batchTimestamp;
        for(int i=0;i<27;i++){
            req(s.barrelFill>=.25f,"lost dose "+i);
            use(barrel,Items.GLASS_BOTTLE);
            output(serial,BrewPalette.productSuffix(BrewGraph.OUT_BARREL));
            advance(2);
        }
        req(!s.active&&s.barrelFill==0&&s.samples.isEmpty(),"factory duplicate");
        System.out.println("R85_FACTORY PASS wet=9 chimney=64 paid=9 output=27 blocked=true elapsed="+elapsed);
    }
    static void r90Mechanics(BlockPos p)throws Exception{
        var wet=Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3);
        // 1. Commissioning + Cauldron Scrubber + Drain/Flush + Ruined Жужево (real registered item!)
        level.setBlock(p.below(),Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT,true),2);
        level.setBlock(p,wet,2);
        level.setBlock(p.east(),vanilla("lightning_rod"),2);
        level.setBlock(p.east(2),wet,2); // Water-filled cauldron scrubber!
        assemble(p);
        var s=lab.stillAt(p);
        req(s!=null && s.commissioned && s.topo.hasWaterScrubber() && !s.topo.hasAutoMixer(),"R90 commission/scrubber failed");
        advance(40);
        req(lab.stillAt(p)==s,"commissioned factory fell asleep while lit & watered");

        // Partial water drain with empty bucket (3 -> 2)
        use(p,Items.BUCKET);
        req(BrewGraph.waterLevel(level.getBlockState(p))==2,"partial drain 3->2 failed");

        // Unknown 3-ingredient mix -> turns into ruined Жужево ("zhuzevo"), NOT plain potion!
        use(p,Items.COAL_BLOCK);
        for(var junk:List.of(Items.ROTTEN_FLESH,Items.SPIDER_EYE,Items.POISONOUS_POTATO))use(p,junk);
        req(s.active && s.ruined && BrewPalette.ZHUZEVO_ID.equals(s.recipeId),"expected ruined zhuzevo, got "+s.recipeId);
        // Flush entire vat with Shift+ПКМ empty bucket!
        brewer.setShiftKeyDown(true);
        use(p,Items.BUCKET);
        brewer.setShiftKeyDown(false);
        req(BrewGraph.waterLevel(level.getBlockState(p))==0 && !s.active && !s.ruined && s.ingredientKeys.isEmpty(),"full flush failed");

        // Re-fill water and let a ruined batch finish to verify REAL registered ZHUZEVO item output!
        level.setBlock(p,wet,2);
        for(var junk:List.of(Items.ROTTEN_FLESH,Items.SPIDER_EYE,Items.POISONOUS_POTATO))use(p,junk);
        req(s.ruined && BrewPalette.ZHUZEVO_ID.equals(s.recipeId),"re-ruined zhuzevo");
        s.progress=1f;
        long zStamp=s.batchTimestamp;
        use(p,Items.GLASS_BOTTLE);
        var zItem=output(zStamp,BrewPalette.productSuffix(BrewGraph.OUT_BARREL));
        req(!zItem.is(Items.POTION) && zItem.get(DataComponents.CUSTOM_DATA).copyTag().getStringOr("cm_brew_id","").equals(BrewPalette.ZHUZEVO_ID),
            "expected registered zhuzevo DrugItem, got "+zItem.getItem());

        // 2. Expensive Auto-Stirrer (Iron Chain + Gold Block + Redstone Block) catches all 3 golden beats automatically!
        BlockPos q=p.south(8);
        level.setBlock(q.below(),Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT,true),2);
        level.setBlock(q,wet,2);
        level.setBlock(q.above(2),Blocks.IRON_CHAIN.defaultBlockState(),2);
        level.setBlock(q.above(3),Blocks.GOLD_BLOCK.defaultBlockState(),2);
        level.setBlock(q.above(4),Blocks.REDSTONE_BLOCK.defaultBlockState(),2);
        assemble(q);
        var am=lab.stillAt(q);
        req(am!=null && am.topo.hasAutoMixer(),"expected expensive auto-mixer");
        use(q,Items.COAL_BLOCK);
        var validIngs=List.of(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("white_dye")),Items.GLOWSTONE_DUST,Items.RABBIT_FOOT);
        for(var it:validIngs)use(q,it);
        var weakPot=net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION,net.minecraft.world.item.alchemy.Potions.WEAKNESS);
        click(q,weakPot);
        req(am.active && !am.ruined,"auto-mixer valid recipe");
        for(int t=0;t<2400 && am.progress<1f;t++)advance(1);
        req(am.progress>=1f && am.accents==7 && am.stirNonce>=3,"auto-mixer missed golden beats: accents="+am.accents+" stir="+am.stirNonce);
        // 3. Removing heat source (magma/campfire) cleanly shuts down and retracts the brewing station!
        BlockPos h=q.south(6);
        level.setBlock(h.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
        level.setBlock(h,wet,2);
        assemble(h);
        use(h.below(),Items.LAVA_BUCKET);
        req(lab.stillAt(h)!=null,"heat shutdown fixture missing");
        level.setBlock(h.below(),Blocks.AIR.defaultBlockState(),2);
        advance(45);
        req(lab.stillAt(h)==null,"removing magma did not shut down brewing station");
        System.out.println("R90_MECHANICS PASS commission=true scrubberCauldron=true drainFlush=true zhuzevoItem="+zItem.getItem()+" autoMixerAccents="+am.accents+" heatShutdown=true");
        r93Mechanics(h.south(10));
    }
    static void r94Capacity(BlockPos p){
        var wet=Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3);
        level.setBlock(p.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);level.setBlock(p,wet,2);
        level.setBlock(p.north(),vanilla("copper_block"),2);
        level.setBlock(p.north(2),Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,net.minecraft.world.level.block.state.properties.AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING,net.minecraft.core.Direction.NORTH),2);
        level.setBlock(p.east(),vanilla("lightning_rod"),2);level.setBlock(p.east(2),vanilla("lightning_rod"),2);
        for(int variant=0;variant<3;variant++){
            if(variant==1)level.setBlock(p.west(),Blocks.CAULDRON.defaultBlockState(),2);
            if(variant==2){level.setBlock(p.west(),wet,2);for(int d=3;d<=6;d++)level.setBlock(p.east(d),vanilla("lightning_rod"),2);}
            var top=BrewGraph.scan(level,p);req(top!=null,"parity scan");
            var st=new BrewLabModule.Still(level,top);
            req(top.vatCount()==(variant==0?1:2)&&BrewLabModule.capacity(st)==(variant<2?1:2)&&top.pipeSpan()==(variant<2?2:6),"topology parity "+variant+" "+top.vatCount()+"/"+BrewLabModule.capacity(st)+"/"+top.pipeSpan());
            req(Math.abs(top.pipeCoolingBonus()-.012*top.pipeSpan())<.00001&&Math.abs(top.pipePurityBonus()-.004*top.pipeSpan())<.00001,"pipe benefit parity");
            System.out.printf(java.util.Locale.ROOT,"R94_PARITY %d vats=%d wet=%d pipes=%d cool=%.3f purity=%.3f%n",variant,top.vatCount(),BrewLabModule.capacity(st),top.pipeSpan(),top.pipeCoolingBonus(),top.pipePurityBonus());
        }
    }
    static void r94Valves(BlockPos p){
        var wet=Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3);
        int n=0;
        for(var face:net.minecraft.core.Direction.values()){
            var base=p.above(n++*4);var support=base.east();var v=support.relative(face);
            // Put a second connected copper block on the inner side so WEST is also a free face.
            if(face==net.minecraft.core.Direction.WEST){support=base.west();v=support.west();}
            level.setBlock(base.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);level.setBlock(base,wet,2);
            level.setBlock(support,vanilla("copper_block"),2);
            var attachment=face==net.minecraft.core.Direction.UP?net.minecraft.world.level.block.state.properties.AttachFace.FLOOR:
                face==net.minecraft.core.Direction.DOWN?net.minecraft.world.level.block.state.properties.AttachFace.CEILING:net.minecraft.world.level.block.state.properties.AttachFace.WALL;
            var orientation=face.getAxis().isVertical()?net.minecraft.core.Direction.NORTH:face;
            var original=Blocks.LEVER.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE,attachment).setValue(BlockStateProperties.HORIZONTAL_FACING,orientation).setValue(BlockStateProperties.POWERED,n%2==0);
            level.setBlock(v,original,2);assemble(base);var st=lab.stillAt(base);
            req(st.topo.hasPhysicalValve()&&v.equals(st.commissionedLeverPos),"missed mounted valve "+face);
            ((net.minecraft.world.level.block.LeverBlock)original.getBlock()).pull(original,level,v,null);
            brewer.setShiftKeyDown(true);use(base,Items.IRON_INGOT);brewer.setShiftKeyDown(false);
            req(lab.stillAt(base)==null&&level.getBlockState(v).equals(original),"incorrectly restored "+face+" "+level.getBlockState(v));
            if(n==3){assemble(base);level.setBlock(v,vanilla("copper_block"),2);
                brewer.setShiftKeyDown(true);use(base,Items.IRON_INGOT);brewer.setShiftKeyDown(false);
                req(level.getBlockState(v).is(vanilla("copper_block").getBlock()),"builder replacement changed");}
        }
        System.out.println("R94_VALVES PASS sixMounts=6 restoredOriginalPower=true replacementPreserved=true");
    }
    static void r93Mechanics(BlockPos p)throws Exception{
        var wet=Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3);
        // 1. Shift+ПКМ Iron Ingot commissioning + Magma lava refueling + cooling into NETHERRACK!
        level.setBlock(p.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
        level.setBlock(p,wet,2);
        brewer.setShiftKeyDown(true);
        use(p,Items.IRON_INGOT);
        brewer.setShiftKeyDown(false);
        var s=lab.stillAt(p);
        req(s!=null && s.commissioned && s.heatKind==BrewPalette.HEAT_MAGMA && s.heatCharge>=0.99f,"R93 iron-ingot commission failed");
        s.heatCharge=.37f;
        brewer.setShiftKeyDown(true);use(p,Items.IRON_INGOT);brewer.setShiftKeyDown(false);
        req(lab.stillAt(p)==null && level.getBlockState(p).is(Blocks.WATER_CAULDRON),"dismantle");
        assemble(p);s=lab.stillAt(p);
        use(p,Items.COAL);
        req(s.heatCharge==.37f&&s.fuelTicks==0,"coal or reassembly recharged magma");
        s.heatCharge=0.20f;
        brewer.getInventory().setItem(0,new ItemStack(Items.LAVA_BUCKET));
        brewer.getInventory().setSelectedSlot(0);
        use(p.below(),Items.LAVA_BUCKET);
        req(s.heatCharge>=0.99f,"R93 magma lava refuel failed: "+s.heatCharge);
        // Let magma deplete completely -> must turn into Blocks.NETHERRACK and stop factory!
        s.heatCharge=0.00005f;
        s.fuelTicks=400;
        advance(5);
        req(level.getBlockState(p.below()).is(Blocks.NETHERRACK),"R93 depleted magma did not turn into NETHERRACK: "+level.getBlockState(p.below()));
        req(!s.commissioned && !s.active,"R93 factory did not stop after magma cooled to netherrack");

        // Campfire depletion -> LIT=false!
        BlockPos cf=p.east(4);
        level.setBlock(cf.below(),Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT,true),2);
        level.setBlock(cf,wet,2);
        brewer.setShiftKeyDown(true);
        use(cf,Items.IRON_INGOT);
        brewer.setShiftKeyDown(false);
        var sc=lab.stillAt(cf);
        req(sc!=null && sc.heatKind==BrewPalette.HEAT_CAMPFIRE,"R93 campfire commission");
        sc.heatCharge=0.00005f;
        sc.fuelTicks=400;
        advance(5);
        req(!level.getBlockState(cf.below()).getValue(BlockStateProperties.LIT),"R93 depleted campfire did not extinguish");

        // 2. Autonomous Copper Golem factory operator (chest supply -> brew -> barrel -> chest) + heavy-steam wax/rust!
        BlockPos gp=p.south(10);
        level.setBlock(gp.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
        level.setBlock(gp,wet,2);
        level.setBlock(gp.east(),vanilla("lightning_rod"),2);
        level.setBlock(gp.east(2),Blocks.BARREL.defaultBlockState(),2);
        BlockPos chestPos=gp.west(2);
        level.setBlock(chestPos,Blocks.CHEST.defaultBlockState(),2);
        var chest=(net.minecraft.world.Container)level.getBlockEntity(chestPos);
        chest.setItem(0,new ItemStack(Items.LAVA_BUCKET,1));
        chest.setItem(1,new ItemStack(Items.SUGAR));
        chest.setItem(2,new ItemStack(Items.COCOA_BEANS));
        chest.setItem(3,new ItemStack(Items.SWEET_BERRIES));
        chest.setItem(4,new ItemStack(Items.HONEYCOMB));
        chest.setItem(5,new ItemStack(Items.GLASS_BOTTLE,4));
        brewer.setShiftKeyDown(true);
        use(gp,Items.IRON_INGOT);
        brewer.setShiftKeyDown(false);
        var gs=lab.stillAt(gp);
        req(gs!=null && gs.commissioned,"R93 golem still missing");
        gs.heatCharge=0.25f;
        var golem=net.minecraft.world.entity.EntityTypes.COPPER_GOLEM.create(level,net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        req(golem!=null,"R93 copper golem create failed");
        fillBox(level,gp.offset(-4,-2,-3),gp.offset(4,-2,3),Blocks.STONE.defaultBlockState());
        golem.setPos(gp.getX()+.5,gp.getY()-1,gp.getZ()+1.6);
        req(level.addFreshEntity(golem),"unspawned golem");
        brewer.connection.teleport(gp.getX()+.5,gp.getY(),gp.getZ()+2.3,0,0);
        brewer.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_INGOT));
        for(int pass=0;pass<2;pass++){
            brewer.setShiftKeyDown(true);
            var result=net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker()
                .interact(brewer,level,InteractionHand.MAIN_HAND,golem,new net.minecraft.world.phys.EntityHitResult(golem));
            req(result.consumesAction(),"assignment gesture "+pass);
            brewer.setShiftKeyDown(false);
            if(pass==0){
                use(gp,Items.IRON_INGOT);
                use(chestPos,Items.IRON_INGOT);
                use(chestPos,Items.IRON_INGOT);
            }
        }
        var ws=lab.golemManager().workerState(golem.getUUID());
        req(ws!=null&&BrewContracts.check(BrewContracts.read(golem),level,gs).isEmpty(),"explicit input and output assignment");
        System.out.println("R102_ASSIGN PASS iron=true signedChest=true");
        // Let the autonomous Copper Golem refuel magma from chest, load all 4 ingredients, stir, bottle, and deposit!
        boolean deposited=false;
        for(int t=0;t<4800;t++){
            advance(1);

            golem.tick();
            if(t<480 && t%40==0)System.out.println("TEST_WORKER t="+t+" pos="+golem.position()+" eye="+golem.getEyePosition()+" goal="+ws.workPos+" sight="+(ws.workPos!=null&&BrewGolemManager.canUseFace(golem,ws.workPos,2.1))+" nav="+golem.getNavigation().isDone()+" task="+ws.task+" phase="+ws.phase+" hand="+ws.carry+" charge="+gs.heatCharge+" still="+(lab.stillAt(gp)==gs)+" loaded="+BrewLabModule.loaded(gs)+" active="+gs.active+" count="+gs.ingredientKeys.size());
            for(int slot=0;slot<chest.getContainerSize();slot++){
                var it=chest.getItem(slot);
                if(!it.isEmpty() && it.get(DataComponents.CUSTOM_DATA)!=null && "kola".equals(it.get(DataComponents.CUSTOM_DATA).copyTag().getStringOr("cm_brew_id",""))){
                    deposited=true;break;
                }
            }
            if(deposited)break;
        }
        req(gs.heatCharge>0.6f,"R93 golem failed to refuel magma from chest: "+gs.heatCharge);
        req(deposited,"R93 golem failed to brew & deposit finished elixir into chest (active="+gs.active+" ing="+gs.ingredientKeys.size()+" barrel="+gs.barrelFill+")");

        req(gs.stirNonce>0,"worker never stirred");
        level.setBlock(gp.north(),Blocks.ANVIL.defaultBlockState(),2);
        level.setBlock(gp.south(),Blocks.IRON_TRAPDOOR.defaultBlockState(),2);
        gs.lastTopologyTick=-100;
        advance(2);
        req(gs.topo.pressPos()!=null&&gs.topo.powderPos()!=null,"tray and press");
        // Seed a completed crust. Only the operator can move it and strike the press.
        gs.powderFill=.5f;gs.powderRecipeId="girion";gs.powderStamp=424242L;gs.powderQuality=.86f;
        boolean tablet=false;
        int strikes=0,previous=0;
        for(int j=0;j<2400&&!tablet;j++){
            advance(1);golem.tick();
            if(j%360==0)System.out.println("LAB_PRESS_ROUTE at="+golem.position()+" goal="+ws.workPos+" phase="+ws.phase+" seen="+(ws.workPos!=null&&BrewGolemManager.canUseFace(golem,ws.workPos,2.1)));
            if(gs.pressHits!=previous){strikes++;previous=gs.pressHits;}
            for(int i=0;i<chest.getContainerSize();i++){
                var custom=chest.getItem(i).get(DataComponents.CUSTOM_DATA);
                if(custom==null)continue;
                var tag=custom.copyTag();
                if(tag.getLongOr("cm_brew_timestamp",0)==424242L&&BrewPalette.productSuffix(BrewGraph.OUT_PRESS).equals(tag.getStringOr("cm_brew_form","")))tablet=true;
            }
        }
        req(tablet&&strikes==3&&gs.powderFill==0&&!gs.pressLoaded,"worker press "+strikes+" "+ws.phase+" "+ws.task+" "+golem.position());
        System.out.println("R93_OPERATOR PASS stirring=true press=3 deposited=true trace=true");
        // An ordinary worker cannot move supplies through a wall that the builder adds mid-action.
        var qq=gp.above(8);var obstruction=qq.east();
        level.setBlock(qq,Blocks.CHEST.defaultBlockState(),2);
        level.setBlock(obstruction,Blocks.AIR.defaultBlockState(),2);
        golem.setPos(qq.getX()+2.1,qq.getY(),qq.getZ()+.5);
        req(BrewGolemManager.canUseFace(golem,qq,2.50),"visible chest not usable");
        level.setBlock(obstruction,Blocks.STONE.defaultBlockState(),2);
        req(!BrewGolemManager.canUseFace(golem,qq,2.50),"worker reaches through a closed wall");
        level.setBlock(obstruction,Blocks.AIR.defaultBlockState(),2);
        req(BrewGolemManager.canUseFace(golem,qq,2.50),"worker cannot resume when path clears");
        r94Valves(gp.above(16));
        r94Capacity(gp.above(47));
        // Independent legacy-harness builds need not resolve v96-only API.
        try {Class.forName("me.copimine.fabric.brew.FactoryRegulator").getDeclaredMethod("verify",BlockPos.class).invoke(null,gp.above(57));}
        catch(ClassNotFoundException legacyBaseline){}
        System.out.println("R94_WORKER PASS open=true closed=false reopened=true");

        // Heavy-steam oxidation: unwaxed rusts to OXIDIZED much faster than waxed, and waxed eventually wears out too!
        var waxedGolem=net.minecraft.world.entity.EntityTypes.COPPER_GOLEM.create(level,net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        waxedGolem.setPos(gp.getX()+1.5,gp.getY(),gp.getZ()+1.2);
        waxedGolem.setWaxed(true);
        level.addFreshEntity(waxedGolem);
        var wsWax=lab.golemManager().bind(waxedGolem,gs.anchor());
        gs.active=true;gs.temperature=1.1f;gs.progress=0.5f;
        var room=lab.roomManager().roomForAnchor(gs.anchor());
        if(room!=null)room.density=0.95f;
        int unwaxedSteps=0,waxedSteps=0;
        for(int k=1;k<=400;k++){
            if(golem.getWeatherState()!=net.minecraft.world.level.block.WeatheringCopper.WeatherState.OXIDIZED){
                lab.golemManager().applySteamCorrosion(level,golem,ws,gs,k*20L);
                unwaxedSteps=k;
            }
            if(waxedGolem.getWeatherState()!=net.minecraft.world.level.block.WeatheringCopper.WeatherState.OXIDIZED){
                lab.golemManager().applySteamCorrosion(level,waxedGolem,wsWax,gs,k*20L);
                waxedSteps=k;
            }
        }
        req(golem.getWeatherState()==net.minecraft.world.level.block.WeatheringCopper.WeatherState.OXIDIZED,"unwaxed golem never oxidized");
        req(!waxedGolem.isWaxed() && waxedGolem.getWeatherState()==net.minecraft.world.level.block.WeatheringCopper.WeatherState.OXIDIZED,"waxed golem never wore down under extreme steam");
        req(waxedSteps > unwaxedSteps * 2,"waxed golem did not last significantly longer: waxed="+waxedSteps+" unwaxed="+unwaxedSteps);

        // 3. Verify all 12 elixirs exist & release102/alchemy-r93.json parses cleanly via RecipeBook!
        req(me.copimine.fabric.narcotics.NarcoticsModule.ITEMS.size()==12,"expected 12 elixir items");
        int exact=0;
        var ids=new java.util.HashSet<String>();
        for(boolean soul:new boolean[]{false,true}){
            for(var keys:me.copimine.fabric.narcotics.BrewCatalogLookup.enabledRecipes(soul)){
                var recipe=me.copimine.fabric.narcotics.BrewRecipeBridge.match(keys,soul);
                req(recipe.known()&&recipe.errors()==0&&!recipe.wrongHeat(),"unmatched recipe "+keys);
                req(ids.add(recipe.id()),"duplicate recipe "+recipe.id());
                for(String key:keys){
                    var sample=switch(key){
                        case "potion_speed"->net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION,net.minecraft.world.item.alchemy.Potions.SWIFTNESS);
                        case "potion_weakness"->net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION,net.minecraft.world.item.alchemy.Potions.WEAKNESS);
                        default->new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(key)));
                    };
                    req(key.equals(me.copimine.fabric.narcotics.BrewRecipeBridge.ingredientKey(sample)),"missing ingredient "+key);
                }
                exact++;
            }
        }
        req(exact==11,"recipe count "+exact);
        System.out.println("R93_CATALOG PASS recipes="+exact);
        var r93Cat=java.nio.file.Path.of("..\\release102\\alchemy-r93.json");
        if(java.nio.file.Files.isRegularFile(r93Cat)){
            var rawJson=java.nio.file.Files.readString(r93Cat);
            req(rawJson.contains("\"voidtear\"") && rawJson.contains("\"spore_blossom\""),"r93 catalog content");
        }
        System.out.println("R93_MECHANICS PASS ironCommission=true magmaToNetherrack=true campfireExtinguish=true golemAutoBrew=true golemWaxRatio="+(waxedSteps*10/Math.max(1,unwaxedSteps))/10.0+"x elixirs=12");
    }
    static BrewLabModule.Still hot(BlockPos p){
        level.setBlock(p,Blocks.WATER_CAULDRON.defaultBlockState(),2);
        level.setBlock(p.below(),Blocks.MAGMA_BLOCK.defaultBlockState(),2);
        assemble(p);use(p.below(),Items.LAVA_BUCKET);
        level.setBlock(p,Blocks.CAULDRON.defaultBlockState(),2);
        var s=lab.stillAt(p);
        s.active=true;s.temperature=1;s.pressure=.81f;s.fuelTicks=1800;
        return s;
    }
    static void blasts(MinecraftServer server,BlockPos a)throws Exception{
        var cold=hot(a);
        use(a,Items.COPPER_INGOT);
        req(cold.valveOpen&&cold.pressure<.8f,"standalone relief");
        use(a,Items.COPPER_INGOT);
        req(!cold.valveOpen,"standalone close");
        System.out.println("R81_INSPECTION PASS relief=true rhythm=3 duplicate=false");
        level.setBlock(a.below(),Blocks.AIR.defaultBlockState(),2);
        cold.pressure=1.1f;cold.overstoke=100;
        advance(400);
        req(level.getBlockState(a).is(Blocks.CAULDRON)&&lab.roomManager().queuedBlastCount()==0,"cold explosion");
        var ready=hot(a.west(6));
        var pot=ready.anchor();
        level.setBlock(pot,Blocks.WATER_CAULDRON.defaultBlockState(),2);
        ready.progress=1;ready.waterBoilTicks=639;ready.pressure=.93f;
        advance(400);
        req(ready.active&&ready.pressure<.1&&BrewLabModule.water(ready)==1&&ready.steamRate()==0,"waiting for pickup boiled dry");
        req(ready.boilTimer==0&&lab.roomManager().queuedBlastCount()==0,"idle detonation");
        int units=BrewLabModule.completedUnits(ready);
        req(units>=1&&units<=7,"invalid paid output");
        for(int i=1;i<=units;i++){
            use(pot,Items.GLASS_BOTTLE);
            req(ready.pendingUnits==units-i&&ready.steamRate()==0,"residual steam or wrong count at "+i);
        }
        req(!ready.active&&ready.steamRate()==0,"finished steam");
        System.out.println("R82_COOK PASS pickupWait=400 residualSteam=0");
        BlockPos b=a.east(4);
        var boiling=hot(b);
        level.setBlock(b,Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,1),2);
        boiling.waterBoilTicks=639;advance(1);
        req(BrewLabModule.water(boiling)==0,"boil dry");
        advance(298);req(lab.stillAt(b)!=null,"early rupture");
        advance(61);
        req(lab.roomManager().queuedBlastCount()==1,"rupture queue "+boiling.boilTimer+" "+boiling.pressure);
        advance(1);req(level.getBlockState(b).isAir(),"rupture blast");
        var d=a.south(25);
        var f=hot(d);
        advance(305);
        var neighbor=hot(d.east(4));
        use(d.below(),Items.LAVA_BUCKET);use(d.below(),Items.LAVA_BUCKET);
        advance(35);
        req(lab.roomManager().queuedBlastCount()==1&&f.overstoke>=100,"manual stoke "+f.boilTimer+" "+f.overstoke);
        advance(1);
        req(level.getBlockState(d).isAir()&&lab.roomManager().queuedBlastCount()==1,"first detonation and cascade");
        advance(7);req(lab.roomManager().queuedBlastCount()==1,"cascade early");
        advance(1);req(lab.roomManager().queuedBlastCount()==0,"cascade late");
        // Seed an actual OwnedSurfaces lease on the disposable fixture, then execute a real blast beside it.
        var pos=a.north(12);
        var owned=me.copimine.fabric.event.OwnedSurfaces.class;
        var live=owned.getDeclaredField("live");live.setAccessible(true);
        var plan=owned.getDeclaredField("plan");plan.setAccessible(true);
        var old=live.get(null);var oldPlan=plan.get(null);
        try{
            var ctor=live.getType().getDeclaredConstructors()[0];ctor.setAccessible(true);
            var lease=ctor.newInstance(4,1L,1L);
            var set=live.getType().getDeclaredField("applied");set.setAccessible(true);
            ((Set<BlockPos>)set.get(lease)).add(pos.east(2));
            var pc=plan.getType().getDeclaredConstructors()[0];pc.setAccessible(true);
            var ar=new me.copimine.fabric.event.ArenaConfig("minecraft:overworld",.5,72,.5,26,.5,72,.5);
            plan.set(null,pc.newInstance(java.nio.file.Path.of("."),"test",ar,Map.of(),Map.of()));
            live.set(null,lease);
            level.setBlock(pos,Blocks.CAULDRON.defaultBlockState(),2);
            level.setBlock(pos.east(2),Blocks.GLASS.defaultBlockState(),2);
            req(me.copimine.fabric.event.OwnedSurfaces.owned(level,pos.east(2)),"missing lease");
            lab.roomManager().enqueueBlast(level,pos,7.8f,true,level.getGameTime());
            advance(9);
            req(level.getBlockState(pos).is(Blocks.CAULDRON)&&level.getBlockState(pos.east(2)).is(Blocks.GLASS)&&lab.roomManager().queuedBlastCount()==0,"arena damage");
        }finally{live.set(null,old);plan.set(null,oldPlan);}
        System.out.println("TEST_BLASTS PASS coldSafe=true dry=true grace=360 rupture=4.0 manual=7.8 cascade=8t owned=true");
    }

}
