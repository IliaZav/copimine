package me.copimine.client.brew;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import me.copimine.fabric.brew.*;

/** Exercise the in-world tools & R83 sculptural stitching/mixer/sight-glass/tap without a renderer. */
public final class BrewMeshCheck {
    static final Vec3 X = new Vec3(1, 0, 0), Z = new Vec3(0, 0, 1);
    static final BlockPos VAT = new BlockPos(4, 72, 5);
    static final Vec3 C = Vec3.atCenterOf(VAT);

    static BrewSteamState.StillView view(float p, int mask) {
        var pipe = VAT.east();
        var barrel = pipe.east();
        var shell = List.of(
            VAT.west(), VAT.west().above(), VAT.west().above(2),
            VAT.west().north(), VAT.west().north().above(), VAT.west().north().above(2)
        );
        var glass = List.of(VAT.north(), VAT.north().above());
        var cask = List.of(barrel, barrel.above(), barrel.east(), barrel.east().above(), barrel.south(), barrel.south().above());
        var modules = List.of(
            new BrewWire.Receiver(barrel, BrewGraph.OUT_BARREL, .75f, 0x5389cd),
            new BrewWire.Receiver(VAT.west(), BrewGraph.OUT_POWDER, .5f, 0x72efff),
            new BrewWire.Receiver(VAT.above(2), BrewGraph.OUT_RACK, .8f, 0x388045),
            new BrewWire.Receiver(VAT.south(), BrewGraph.OUT_PRESS, .5f, 0xce6677)
        );
        return new BrewSteamState.StillView(new BrewWire.StillFrame(
            VAT, List.of(VAT,VAT.south(),VAT.south().east()), List.of(pipe), List.of(),
            shell, glass, cask, pipe, VAT.above(),
            true, false, barrel, BrewGraph.OUT_BARREL, .75f, (byte) 3, .9f, .6f, p, .7f, .1f,
            0x668811, 4, false, true, false, 3, 1, 2, 7, mask,
            (byte) 3, BrewGraph.STYLE_COPPER, true, 1, modules, true, false), 0);
    }

    static void validate(List<?> faces, double maxDist) throws Exception {
        if (faces.isEmpty()) throw new AssertionError("no geometry");
        for (var face : faces) for (String vertex : List.of("a", "b", "c", "d")) {
            var read = face.getClass().getDeclaredMethod(vertex);
            read.setAccessible(true);
            var p = (Vec3) read.invoke(face);
            if (!Double.isFinite(p.x) || !Double.isFinite(p.y) || !Double.isFinite(p.z) || !(p.distanceTo(C) < maxDist)) {
                throw new AssertionError("bad vertex " + p);
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void main(String[] args) throws Exception {
        int max = 0;
        for (int i = 1; i <= 3; i++) {
            List first = new ArrayList(), taken = new ArrayList();
            BrewLabClient.timing(first, C, X, Z, view(i / 4f, 0), 10);
            BrewLabClient.timing(taken, C, X, Z, view(i / 4f, 1 << (i - 1)), 10);
            validate(first, 6); validate(taken, 6);
            if (first.size() <= taken.size() || taken.size() != 32) throw new AssertionError("stale cue");
        }
        var state = view(.25f, 1);
        var seat=BrewLabClient.mount(state.frame,p->!state.frame.shell().contains(p)&&!state.frame.vats().contains(p));
        if(seat==null||BrewLabClient.deploy(state,0)!=0||BrewLabClient.deploy(state,14)!=1)throw new AssertionError("instrument mount");
        state.valveAngle=0;
        for(int tick=0;tick<=32;tick++){
            state.smoothPressure=tick/32f;
            BrewLabClient.drive(state);
            List body=new ArrayList();
            InstrumentCpu.drawVoxelBarometer(null,body,C,C,Z,state,1.1,state.smoothPressure);
            validate(body.subList(0,body.size()-1),5);
            validate(body.subList(body.size()-1,body.size()),5);
            if(BrewLabClient.dialFrame(state.smoothPressure)!=Math.round(63f*tick/32))throw new AssertionError("pressure frame");
            if(body.size()>240)throw new AssertionError("instrument budget");
        }
        if(Math.abs(state.valveAngle-Math.PI)>.01)throw new AssertionError("valve spring");
        System.out.println("INSTRUMENTS PASS samples=33");
        for (int t = 0; t <= 9; t++) {
            List solid = new ArrayList(), light = new ArrayList();
            state.pressSlam = 1 - t / 9f;
            BrewLabClient.module(solid, light, state, C.add(0, 1, -2), t);
            validate(solid, 6); validate(light, 6);
            max = Math.max(max, solid.size() + light.size());
        }
        List stSolid = new ArrayList(), stGlow = new ArrayList();
        BrewLabClient.stitchStation(stSolid, stGlow, state, C.add(0, 1, -4), 12);
        validate(stSolid, 8); validate(stGlow, 8);
        if (stSolid.size() + stGlow.size() > 2600) {
            throw new AssertionError("stitch budget exceeded: " + (stSolid.size() + stGlow.size()));
        }
        for (boolean heavy : new boolean[]{false, true}) {
            for (int t = 0; t <= 40; t++) {
                List smoke = new ArrayList(), light = new ArrayList();
                BrewLabClient.rupture(smoke, light, C.add(0, 1, -2), C, t, heavy);
                if (t == 40 && (!smoke.isEmpty() || !light.isEmpty())) throw new AssertionError("late smoke");
                if (t == 4 && (smoke.size() < 50 || light.isEmpty())) throw new AssertionError("no breakup");
                if (smoke.size() + light.size() > 450) throw new AssertionError("blast budget");
            }
        }
        System.out.println("BREW_MESH PASS modules=4 accents=3 pressTicks=9 maxModuleFaces=" + max
            + " stitchFaces=" + (stSolid.size() + stGlow.size()) + " clientLaunched=false");
    }
}
