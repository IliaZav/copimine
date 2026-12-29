package me.copimine.fabric.brew;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;

/**
 * R107 Headless Brewing Upgrades Integration Trial:
 *  1) Mixed masonry (polished_deepslate) + copper casing envelope & assembly via chiseled_copper hatch
 *  2) Steam Pressure Relief Valve (Lever) placed on a polished_deepslate casing wall binds as topo.valvePos()
 *  3) Casing-mounted Barometers (ItemFrame + Clock) placed on:
 *      - polished_deepslate side wall (horizontal)
 *      - boiler TOP roof (vertical UP!)
 *      - distant barrel module casing wall
 *     ALL auto-bind immediately with ZERO Shift+Iron-Ingot stamping, reflect live pressure & comparator analog output!
 *  4) Custom Inline Pipe Shutoff Valve (InlineTaps) installs on thin lightning_rod pipe via plain Right-Click
 *     (no Shift needed!), blocks the gated branch when closed while keeping open branch flowing, and refunds Lever on dismantle!
 */
public class BrewUpgradeTrial107 extends Plumbing104Trial {
    void check(boolean ok, String name) {
        if (!ok) throw new AssertionError("BREW_UPGRADE_107_FAIL: " + name);
    }

    private ItemFrame placeClockGauge(ServerLevel w, BlockPos wallPos, Direction face) {
        BlockPos framePos = wallPos.relative(face);
        ItemFrame f = new ItemFrame(w, framePos, face);
        f.setItem(new ItemStack(Items.CLOCK), false);
        w.addFreshEntity(f);
        return f;
    }

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ++tick;
            if (tick != 1 && tick != 5 && tick != 9 && tick != 15 && tick != 22 && tick != 28 && tick != 32 && tick != 37) return;
            var tee=v.east(5); var east=tee.east(5); var north=tee.north(6);
            var reliefWall=v.north(2); var reliefPos=v.north(3);
            var gaugeWallPos=v.south(2).east(); var gaugeTopPos=v.above(2).east(); var gaugeSleevePos=east.east();
            var w = server.overworld();
            try {
                if (tick == 1) {
                for (int cx = 8; cx <= 11; cx++) for (int cz = 8; cz <= 11; cz++) w.setChunkForced(cx, cz, true);
                p = MatrixHeadless.connect(server, "FactoryEng107", v);
                // Build only the fixture's real base: the legacy capacity helper installs an
                // unrelated lever whose support this custom enclosure removes. Its vanilla drop
                // can land in the still and correctly prevent dismantling a nonempty vessel.
                for(int x=-1;x<=1;x++)for(int z=-1;z<=3;z++)b(w,v.offset(x,-2,z),"stone_bricks");
                b(w,v.below(2),"netherrack");b(w,v.below(),"campfire");
                w.setBlockAndUpdate(v,Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL,3));

                // Mixed masonry + copper boiler cabinet (polished_deepslate north/east/south walls + copper roof/floor/west)
                for (int x = -2; x <= 2; x++) for (int y = -1; y <= 2; y++) for (int z = -2; z <= 2; z++) {
                    if (x == 0 && z == 0 && y <= 0) continue;
                    boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2 || y == -1 || y == 2;
                    if (!wall) {
                        b(w, v.offset(x, y, z), "air");
                    } else if (y == 2 || y == -1 || x == -2) {
                        b(w, v.offset(x, y, z), "waxed_cut_copper");
                    } else {
                        b(w, v.offset(x, y, z), "polished_deepslate");
                    }
                }
                b(w, v.south(2), "chiseled_copper");
                b(w, v.west(2), "glass");

                // Bent flue with copper_grate cap
                var start = v.above(3);
                var cap = start.east(2).above(3);
                var chimney = List.of(start, start.east(), start.east(2), start.east(2).above(), start.east(2).above(2));
                for (var a : chimney) b(w, a, "deepslate_brick_wall");
                b(w, cap, "copper_grate");
                b(w, cap.above(), "air");

                // Thin lightning_rod pipe network with T-junction -> east & north sleeved barrels



                for (int i = 3; i < 9; i++) b(w, v.east(i), "lightning_rod");
                for (int i = 1; i <= 4; i++) b(w, tee.north(i), "lightning_rod");
                for (var a : List.of(east, north)) {
                    shell(w, a);
                    b(w, a, "barrel");
                }

                // 1) Mount Steam Pressure Relief Lever on POLISHED_DEEPSLATE north wall of boiler casing!


                w.setBlockAndUpdate(reliefPos, Blocks.LEVER.defaultBlockState()
                    .setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                    .setValue(BlockStateProperties.POWERED, false));

                // 2) Mount THREE ItemFrame+Clock Barometers BEFORE assembly (ZERO Shift+Iron-Ingot ritual!):
                //    A) On polished_deepslate south wall

                //    B) On copper TOP roof facing UP!

                //    C) On distant east barrel's module sleeve!

                placeClockGauge(w, gaugeWallPos, Direction.SOUTH);
                placeClockGauge(w, gaugeTopPos, Direction.UP);
                placeClockGauge(w, gaugeSleevePos, Direction.EAST);

                var loose=w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(v).inflate(4),e->e.isAlive()&&!e.getItem().isEmpty()).stream().map(e->e.getItem().getItem().toString()).toList();
                check(loose.isEmpty(),"factory trial must start with no constructor debris, found="+loose);
                // Assemble factory via Shift + Right-Click Iron Ingot on hatch
                return; }
                if (tick == 5) {
                    check(w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,new AABB(v).inflate(6),e->e.isAlive()&&!e.getItem().isEmpty()).isEmpty(),"test builder dropped a loose item near the boiler before commissioning");
                    click(w,v.south(2),"iron_ingot",true);return;}
                var s = BrewLabModule.instance().stillAt(v);
                if(tick==28){click(w,v.south(2),"iron_ingot",true);check(BrewLabModule.instance().stillAt(v)!=null,"safe empty fixture can be commissioned again");return;}
                if(tick==32){click(w,v.south(2),"sugar",false);check(s.ingredientKeys.contains("sugar"),"a real ingredient must enter the vat from its service hatch");return;}
                if(tick==37){click(w,v.south(2),"iron_ingot",true);check(BrewLabModule.instance().stillAt(v)==s && s.commissioned && s.ingredientKeys.contains("sugar"),"occupied vessel must refuse disassembly without losing its contents");System.out.println("BREW_UPGRADE_TRIAL_107 PASS hull="+s.topo.shell().size()+" gauges=3 analog=12 relief=OK branchIsolate=OK refund=OK emptyDisassembly=OK occupiedRefused=OK clientLaunched=false");server.halt(false);return;}
                if(tick == 9) {
                check(s != null && s.commissioned, "mixed masonry+copper factory failed assembly");
                check(s.topo.shell().contains(reliefWall) && s.topo.shell().contains(gaugeWallPos),
                    "polished_deepslate walls must be inside hull! size=" + s.topo.shell().size());

                // Verify Steam Pressure Relief Lever on deepslate wall bound as topo.valvePos()!
                check(reliefPos.equals(s.topo.valvePos()),
                    "deepslate casing relief valve not bound! got=" + s.topo.valvePos() + " expected=" + reliefPos);

                // Verify ALL 3 Barometers auto-bound immediately with live pressure & comparator output!
                s.pressure = 0.80f;
                s.barrelFill = 0.50f;
                var meters = FactoryFittings.instruments(w, s);
                System.out.println("BREW_TEST_TOPOLOGY pipes="+s.topo.pipes().size()+" sleeves="+s.sleeves.size()+" wall="+(FactoryFittings.station(w,gaugeWallPos)==s)+" roof="+(FactoryFittings.station(w,gaugeTopPos)==s)+" frames="+w.getEntitiesOfClass(ItemFrame.class,new AABB(v).inflate(20)).size());
                check(meters.size() == 3, "expected 3 auto-bound barometers (wall+top+sleeve), got " + meters.size() + " " + meters);
                var byBack = new HashMap<BlockPos, FactoryFittings.Meter>();
                for (var m : meters) byBack.put(m.backing(), m);
                check(byBack.containsKey(gaugeWallPos) && byBack.get(gaugeWallPos).level() == 12,
                    "deepslate wall barometer mismatch: " + byBack.get(gaugeWallPos));
                check(byBack.containsKey(gaugeTopPos) && byBack.get(gaugeTopPos).face() == Direction.UP && byBack.get(gaugeTopPos).level() == 12,
                    "top roof UP barometer mismatch: " + byBack.get(gaugeTopPos));
                check(byBack.containsKey(gaugeSleevePos) && byBack.get(gaugeSleevePos).mode() == 1,
                    "barrel sleeve barometer should default to fill mode (1): " + byBack.get(gaugeSleevePos));
                check(FactoryFittings.analog(w, gaugeWallPos) == 12, "comparator analog output on deepslate wall gauge != 12");
                check(FactoryFittings.analog(w, gaugeTopPos) == 12, "comparator analog output on top roof gauge != 12");

                // Synthetic meter samples must not enter production simulation as free items.
                // Keep the paid routing state clean between ticks; this fixture tests fittings, not manufacturing.
                s.barrelFill=0f;s.pressure=0f;

                // Verify Custom Inline Pipe Shutoff Valve installs on thin pipe via PLAIN Right-Click (shift=false)!
                FactoryBatchMatrix.pose(w,p,tee); p.setShiftKeyDown(false);
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEVER, 1));
                var hitNorth = new BlockHitResult(Vec3.atCenterOf(tee).add(0, 0, -0.35), Direction.NORTH, tee, false);
                var resInstall = InlineTaps.interact(p, w, hitNorth, s, p.getMainHandItem());
                check(resInstall.consumesAction(), "plain Right-Click Lever on thin pipe failed to install valve: " + resInstall);
                check(s.inlineValves.containsKey(tee) && s.inlineValves.get(tee).open(), "inline valve should start OPEN");
                check(s.inlineValves.get(tee).edge() == Direction.NORTH, "inline valve should face NORTH branch");

                // Toggle CLOSED via empty-hand plain Right-Click!
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                var resClose = InlineTaps.interact(p, w, hitNorth, s, ItemStack.EMPTY);
                check(resClose.consumesAction() && !s.inlineValves.get(tee).open(), "inline valve failed to close");

                // Confirm closed inline valve blocks north barrel while east barrel stays fed!
                var gates = InlineTaps.frames(s, s.topo, s.sleeves);
                var circuit = StillCircuit.trace(w, s.topo, s.sleeves, gates);
                int eastNode = StillCircuit.node(s.topo, east);
                int northNode = StillCircuit.node(s.topo, north);
                check(circuit.rootFeeds(eastNode) && !circuit.rootFeeds(northNode),
                    "closed inline valve must isolate north branch while feeding east");

                // Toggle OPEN again -> both branches fed!
                var resOpen = InlineTaps.interact(p, w, hitNorth, s, ItemStack.EMPTY);
                check(resOpen.consumesAction() && s.inlineValves.get(tee).open(), "inline valve failed to reopen");
                var circuitOpen = StillCircuit.trace(w, s.topo, s.sleeves, InlineTaps.frames(s, s.topo, s.sleeves));
                check(circuitOpen.rootFeeds(eastNode) && circuitOpen.rootFeeds(northNode),
                    "reopened inline valve must restore flow to both branches");

                // Dismantle factory -> inline valve Lever refunded & vanilla deepslate safety Lever intact!
                return; }
                if(tick==15) { s.barrelFill=.5f; click(w,v.south(2),"iron_ingot",true);check(s.commissioned,"full vessel dismantle refused");s.barrelFill=0f; s.pressure=0f; return; } // Clear simulated gauge reading.
                check(s.branch.empty() && s.barrelFill<=.001f && s.powderFill<=.001f && s.pressure<=.25f,
                      "empty and pressure-safe before disassembly branchEmpty="+s.branch.empty()+" barrel="+s.barrelFill+" powder="+s.powderFill+" pressure="+s.pressure);
                System.out.println("BREW_BEFORE_DISASSEMBLY tick="+w.getGameTime()+" hatch="+v.south(2)+" block="+w.getBlockState(v.south(2))+" mouth="+s.mouth+" housing="+(s.housing(v.south(2))!=null)+" bounds="+s.boundsProblem+" active="+s.active+" pending="+s.pendingUnits+" ready="+s.rackReady+" ingredients="+s.ingredientKeys+" herbs="+s.rackHerbs+" loaded="+s.pressLoaded+" spectator="+p.isSpectator()+" authenticated="+me.copimine.fabric.auth.AuthModule.isAuthenticated(p)+" alive="+p.isAlive()+" disconnected="+p.hasDisconnected()+" pressure="+s.pressure);
                int leversBefore = countLevers(p);
                click(w, v.south(2), "iron_ingot", true);
                check(BrewLabModule.instance().stillAt(v)==null, "factory failed to dismantle");
                check(w.getBlockState(reliefPos).is(Blocks.LEVER), "relief valve vanilla lever must remain intact after dismantle");
                check(countLevers(p) == leversBefore + 1, "inline valve Lever must be refunded on dismantle");

                return;
            } catch (Throwable ex) {
                System.out.println("BREW_UPGRADE_TRIAL_107 FAIL " + ex);
                ex.printStackTrace(System.out);
            }
            server.halt(false);
        });
    }

    private static int countLevers(ServerPlayer p) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            var st = p.getInventory().getItem(i);
            if (st.is(Items.LEVER)) n += st.getCount();
        }
        return n;
    }
}
