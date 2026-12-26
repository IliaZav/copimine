import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/**
 * R78 surgical ASM patcher for Phase IV monumental large-arena scale, spell coverage & cull lifts.
 * CLI: java -cp ... PhaseFourScalePatch <baseJar> <outClassesDir>
 * Every sub-patch asserts exact expected match counts (== 1 per distinct site) and verifies every
 * emitted class with both BasicVerifier and bytecode-backed SimpleVerifier.
 */
public final class PhaseFourScalePatch implements Opcodes {
    private static final String C_GUARD_POSE = "me/copimine/fabric/finalrift/GuardPose.class";
    private static final String C_GUARD_RUNTIME = "me/copimine/fabric/event/GuardRuntime.class";
    private static final String C_RING_MATH = "me/copimine/fabric/PhaseFourRingMath.class";
    private static final String C_SPELL_SHAPE = "me/copimine/fabric/SealSpellShape.class";
    private static final String C_LAST_SEAL = "me/copimine/fabric/event/LastSealController.class";
    private static final String C_LAST_TERRAIN = "me/copimine/fabric/event/LastSealTerrain.class";
    private static final String C_TENTACLE_CTRL = "me/copimine/fabric/event/SealTentacleStrikeController.class";
    private static final String C_BODY_SWEEP_CTRL = "me/copimine/fabric/event/SealBodySweepController.class";
    private static final String C_SECTOR_RIFT = "me/copimine/fabric/event/SectorRift.class";
    private static final String C_TEMPO = "me/copimine/fabric/event/SealBattleTempo.class";
    private static final String C_LIMB_RENDER = "me/copimine/client/LastSealLimbRender.class";
    private static final String C_SWEEP_CLIENT = "me/copimine/client/SealBodySweepClient.class";
    private static final String C_MOAT_PORTAL = "me/copimine/ivlight/MoatPortalClient.class";
    private static final String C_RIFT_VFX = "me/copimine/client/RiftVfx.class";
    private static final String C_ARENA_REVEAL = "me/copimine/client/SealArenaRevealRenderer.class";
    private static final String C_SEAL_SCENE = "me/copimine/client/SealSceneRenderer.class";

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: PhaseFourScalePatch <baseJar> <outClassesDir>");
        }
        Path baseJar = Path.of(args[0]);
        Path outDir = Path.of(args[1]);
        if (!Files.isRegularFile(baseJar)) {
            throw new FileNotFoundException("Base jar not found: " + baseJar);
        }

        try (var zip = new ZipFile(baseJar.toFile()); var lookup = new BytecodeLookup(zip)) {
            apply(zip, lookup, outDir, C_GUARD_POSE, PhaseFourScalePatch::patchGuardPose);
            apply(zip, lookup, outDir, C_GUARD_RUNTIME, PhaseFourScalePatch::patchGuardRuntime);
            apply(zip, lookup, outDir, C_RING_MATH, PhaseFourScalePatch::patchRingMath);
            apply(zip, lookup, outDir, C_SPELL_SHAPE, PhaseFourScalePatch::patchSpellShape);
            apply(zip, lookup, outDir, C_LAST_SEAL, PhaseFourScalePatch::patchLastSealController);
            apply(zip, lookup, outDir, C_LAST_TERRAIN, PhaseFourScalePatch::patchLastSealTerrain);
            apply(zip, lookup, outDir, C_TENTACLE_CTRL, PhaseFourScalePatch::patchTentacleStrikeController);
            apply(zip, lookup, outDir, C_BODY_SWEEP_CTRL, PhaseFourScalePatch::patchBodySweepController);
            apply(zip, lookup, outDir, C_SECTOR_RIFT, PhaseFourScalePatch::patchSectorRift);
            apply(zip, lookup, outDir, C_TEMPO, PhaseFourScalePatch::patchSealBattleTempo);
            apply(zip, lookup, outDir, C_LIMB_RENDER, PhaseFourScalePatch::patchLimbRender);
            apply(zip, lookup, outDir, C_SWEEP_CLIENT, PhaseFourScalePatch::patchBodySweepClient);
            apply(zip, lookup, outDir, C_MOAT_PORTAL, PhaseFourScalePatch::patchMoatPortalClient);
            apply(zip, lookup, outDir, C_RIFT_VFX, PhaseFourScalePatch::patchRiftVfx);
            apply(zip, lookup, outDir, C_ARENA_REVEAL, PhaseFourScalePatch::patchArenaRevealRenderer);
            apply(zip, lookup, outDir, C_SEAL_SCENE, PhaseFourScalePatch::patchSealSceneRenderer);
        }
    }

    @FunctionalInterface
    interface Patcher {
        String apply(ClassNode cls);
    }

    private static void apply(ZipFile zip, BytecodeLookup lookup, Path outDir, String entryName, Patcher patcher)
            throws Exception {
        ZipEntry entry = zip.getEntry(entryName);
        if (entry == null) throw new IOException("Missing entry in base jar: " + entryName);
        byte[] raw;
        try (var in = zip.getInputStream(entry)) {
            raw = in.readAllBytes();
        }
        var reader = new ClassReader(raw);
        var cls = new ClassNode();
        reader.accept(cls, 0);
        String summary = patcher.apply(cls);

        var writer = new SafeClassWriter(lookup, ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cls.accept(writer);
        byte[] patched = writer.toByteArray();

        // Register patched bytecode so SimpleVerifier sees the exact emitted type hierarchy.
        lookup.override(cls.name, patched);

        var verifyNode = new ClassNode();
        new ClassReader(patched).accept(verifyNode, 0);
        var basic = new Analyzer<>(new BasicVerifier());
        var simple = new Analyzer<>(new SafeSimpleVerifier(lookup, verifyNode));
        int analyzed = 0;
        for (var m : verifyNode.methods) {
            basic.analyze(verifyNode.name, m);
            simple.analyze(verifyNode.name, m);
            analyzed++;
        }

        Path dest = outDir.resolve(entryName);
        Files.createDirectories(dest.getParent());
        Files.write(dest, patched);
        System.out.printf("P4_PATCH OK %s [%s] verifiedMethods=%d (Basic+Simple) bytes=%d->%d%n",
            entryName, summary, analyzed, raw.length, patched.length);
    }

    private static String patchGuardPose(ClassNode cls) {
        int fieldHits = replaceFieldConst(cls, "MASS", 1.27d, 1.75d);
        int fromScale = 0;
        int toScale = 0;
        for (var m : cls.methods) {
            if (!m.name.equals("lambda$physical$0")) continue;
            for (var n : m.instructions.toArray()) {
                if (n instanceof LdcInsnNode ldc && Double.valueOf(1.27d).equals(ldc.cst)) {
                    var prev = realPrev(ldc);
                    var prev2 = prev == null ? null : realPrev(prev);
                    if (prev2 instanceof MethodInsnNode mi && mi.name.equals("from")) {
                        ldc.cst = 1.75d;
                        fromScale++;
                    } else if (prev2 instanceof MethodInsnNode mi && mi.name.equals("to")) {
                        ldc.cst = 1.75d;
                        toScale++;
                    }
                }
            }
        }
        assertEq("GuardPose.MASS field 1.27->1.75", 1, fieldHits);
        assertEq("GuardPose.lambda$physical$0 from 1.27->1.75", 1, fromScale);
        assertEq("GuardPose.lambda$physical$0 to 1.27->1.75", 1, toScale);
        return "MASS=1.27->1.75(from=1,to=1)";
    }

    private static String patchGuardRuntime(ClassNode cls) {
        int massMod = 0;
        int parryDist = 0;
        for (var m : cls.methods) {
            if (m.name.equals("tick")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(0.27d).equals(ldc.cst)) {
                        var prev = realPrev(ldc);
                        if (prev instanceof FieldInsnNode fi && fi.name.equals("MASS")) {
                            ldc.cst = 0.75d;
                            massMod++;
                        }
                    }
                }
            } else if (m.name.equals("lambda$tick$0")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(72.0d).equals(ldc.cst)) {
                        var prev = realPrev(ldc);
                        if (prev instanceof MethodInsnNode mi && mi.name.equals("distanceToSqr")) {
                            ldc.cst = 169.0d;
                            parryDist++;
                        }
                    }
                }
            }
        }
        assertEq("GuardRuntime MASS modifier 0.27->0.75", 1, massMod);
        assertEq("GuardRuntime parry distanceToSqr 72->169", 1, parryDist);
        return "massMod=0.75 parryDistSq=169.0(13bl)";
    }

    private static String patchRingMath(ClassNode cls) {
        int contactClamp1 = 0, contactSub = 0, contactClamp2 = 0;
        int visualClamp = 0, visualSub = 0;
        for (var m : cls.methods) {
            if (m.name.equals("contactAge") && m.desc.equals("(II)I")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof IntInsnNode ii && ii.getOpcode() == BIPUSH && ii.operand == 39) {
                        var next = realNext(n);
                        var prev = realPrev(n);
                        if (prev instanceof InsnNode i && i.getOpcode() == ICONST_0 && next instanceof MethodInsnNode mi && mi.name.equals("clamp")) {
                            ii.operand = 63;
                            // First clamp is inside wave==2 branch, second is outside.
                            if (contactClamp1 == 0) contactClamp1++;
                            else contactClamp2++;
                        } else if (next instanceof VarInsnNode vi && vi.getOpcode() == ILOAD && vi.var == 0) {
                            ii.operand = 63;
                            contactSub++;
                        }
                    }
                }
            } else if (m.name.equals("visualAge") && m.desc.equals("(DD)D")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(39.0d).equals(ldc.cst)) {
                        var next = realNext(ldc);
                        if (next instanceof MethodInsnNode mi && mi.name.equals("clamp")) {
                            ldc.cst = 63.0d;
                            visualClamp++;
                        } else if (next instanceof VarInsnNode vi && vi.getOpcode() == DLOAD && vi.var == 4) {
                            ldc.cst = 63.0d;
                            visualSub++;
                        }
                    }
                }
            }
        }
        assertEq("PhaseFourRingMath.contactAge clamp1 39->63", 1, contactClamp1);
        assertEq("PhaseFourRingMath.contactAge sub 39->63", 1, contactSub);
        assertEq("PhaseFourRingMath.contactAge clamp2 39->63", 1, contactClamp2);
        assertEq("PhaseFourRingMath.visualAge clamp 39->63", 1, visualClamp);
        assertEq("PhaseFourRingMath.visualAge sub 39->63", 1, visualSub);
        return "maxAge=39->63(period=64)";
    }

    private static String patchSpellShape(ClassNode cls) {
        assertEq("SealSpellShape.RING_PERIOD field 40->64", 1, replaceFieldConst(cls, "RING_PERIOD", 40, 64));
        assertEq("SealSpellShape.RING_HALF field 0.45->0.85", 1, replaceFieldConst(cls, "RING_HALF", 0.45d, 0.85d));
        assertEq("SealSpellShape.ERUPTION_HALF field 2.5->3.5", 1, replaceFieldConst(cls, "ERUPTION_HALF", 2.5d, 3.5d));
        assertEq("SealSpellShape.SCATTER_RADIUS field 3.5->4.8", 1, replaceFieldConst(cls, "SCATTER_RADIUS", 3.5d, 4.8d));

        int bandPeriod = 0, bandMax = 0, bandInnerHalf = 0, bandOuterHalf = 0;
        int contactPeriod = 0, contactH = 0;
        int eruptX = 0, eruptZ = 0, scatterSq = 0;

        for (var m : cls.methods) {
            if (m.name.equals("ringBand")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc) {
                        if (Double.valueOf(40.0d).equals(ldc.cst)) {
                            ldc.cst = 64.0d;
                            bandPeriod++;
                        } else if (Double.valueOf(39.0d).equals(ldc.cst)) {
                            ldc.cst = 63.0d;
                            bandMax++;
                        } else if (Double.valueOf(0.45d).equals(ldc.cst)) {
                            var next = realNext(ldc);
                            if (next != null && next.getOpcode() == DSUB) {
                                ldc.cst = 0.85d;
                                bandInnerHalf++;
                            } else if (next != null && next.getOpcode() == DADD) {
                                ldc.cst = 0.85d;
                                bandOuterHalf++;
                            }
                        }
                    }
                }
            } else if (m.name.equals("ringContact")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof IntInsnNode ii && ii.getOpcode() == BIPUSH && ii.operand == 40) {
                        ii.operand = 64;
                        contactPeriod++;
                    } else if (n instanceof LdcInsnNode ldc && Double.valueOf(7.8d).equals(ldc.cst)) {
                        ldc.cst = 13.5d;
                        contactH++;
                    }
                }
            } else if (m.name.equals("eruption")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(2.5d).equals(ldc.cst)) {
                        var prev = realPrev(ldc);
                        var prev2 = prev == null ? null : realPrev(prev);
                        if (prev2 instanceof FieldInsnNode fi && fi.name.equals("x")) {
                            ldc.cst = 3.5d;
                            eruptX++;
                        } else if (prev2 instanceof FieldInsnNode fi && fi.name.equals("z")) {
                            ldc.cst = 3.5d;
                            eruptZ++;
                        }
                    }
                }
            } else if (m.name.equals("scatter")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(12.25d).equals(ldc.cst)) {
                        ldc.cst = 23.04d;
                        scatterSq++;
                    }
                }
            }
        }
        assertEq("ringBand period 40->64", 1, bandPeriod);
        assertEq("ringBand maxAge 39->63", 1, bandMax);
        assertEq("ringBand innerHalf 0.45->0.85", 1, bandInnerHalf);
        assertEq("ringBand outerHalf 0.45->0.85", 1, bandOuterHalf);
        assertEq("ringContact period 40->64", 1, contactPeriod);
        assertEq("ringContact height 7.8->13.5", 1, contactH);
        assertEq("eruption halfX 2.5->3.5", 1, eruptX);
        assertEq("eruption halfZ 2.5->3.5", 1, eruptZ);
        assertEq("scatter radSq 12.25->23.04", 1, scatterSq);
        return "RING_PERIOD=64 RING_HALF=0.85 ringH=13.5 ERUPT_HALF=3.5 SCATTER_R=4.8(23.04)";
    }

    private static String patchLastSealController(ClassNode cls) {
        // Add clean private helpers for eruption multi-ring radius and scatter outer-ring offset.
        addEruptionRadiusHelper(cls);
        addScatterOffsetHelper(cls);

        int sweepReachHits = 0;
        int ringActive = 0, ringDiv = 0, ringRem = 0, ringSpellTicks = 0;
        int eruptCount = 0, eruptRadX = 0, eruptRadZ = 0, eruptWarnHalf = 0, eruptHitHalf = 0;
        int scatterCounts = 0, scatterOffset = 0, scatterArenaMargin = 0, scatterWarnR = 0, scatterLiveR = 0;

        for (var m : cls.methods) {
            if (m.name.equals("sweepReach") && m.desc.equals("()D")) {
                var ins = new InsnList();
                ins.add(new VarInsnNode(ALOAD, 0));
                ins.add(new FieldInsnNode(GETFIELD, cls.name, "service", "Lme/copimine/fabric/event/RiftService;"));
                ins.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/event/RiftService", "bossArena", "()Lme/copimine/fabric/event/ArenaConfig;", false));
                ins.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/event/ArenaConfig", "radius", "()I", false));
                ins.add(new InsnNode(I2D));
                ins.add(new LdcInsnNode(0.28d));
                ins.add(new InsnNode(DMUL));
                ins.add(new LdcInsnNode(8.0d));
                ins.add(new LdcInsnNode(22.0d));
                ins.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "clamp", "(DDD)D", false));
                ins.add(new InsnNode(DRETURN));
                m.instructions.clear();
                m.instructions.add(ins);
                m.tryCatchBlocks.clear();
                m.localVariables = null;
                sweepReachHits++;
            } else if (m.name.equals("begin")) {
                for (var n : m.instructions.toArray()) {
                    // RING_WAVES active 120 -> 192
                    if (n instanceof IntInsnNode ii && ii.getOpcode() == BIPUSH && ii.operand == 120) {
                        var next = realNext(n);
                        if (next instanceof FieldInsnNode fi && fi.name.equals("active")) {
                            ii.operand = 192;
                            ii.setOpcode(SIPUSH);
                            ringActive++;
                        }
                    }
                    // ERUPTION count: Math.max(3, Math.min(6, players.size() + 1)) -> Math.max(6, Math.min(12, players.size() + 2))
                    if (n instanceof InsnNode i && i.getOpcode() == ICONST_3) {
                        var b6 = realNext(n);
                        if (b6 instanceof IntInsnNode ii && ii.getOpcode() == BIPUSH && ii.operand == 6) {
                            // Find the `iconst_1; iadd; Math.min; Math.max` tail ahead.
                            var cur = b6;
                            InsnNode plus1 = null;
                            MethodInsnNode minCall = null, maxCall = null;
                            for (int step = 0; step < 12 && cur != null; step++, cur = realNext(cur)) {
                                if (cur instanceof InsnNode ci && ci.getOpcode() == ICONST_1) plus1 = ci;
                                else if (cur instanceof MethodInsnNode mi && mi.name.equals("min")) minCall = mi;
                                else if (cur instanceof MethodInsnNode mi && mi.name.equals("max")) {
                                    maxCall = mi;
                                    break;
                                }
                            }
                            if (plus1 != null && minCall != null && maxCall != null) {
                                m.instructions.set(n, new IntInsnNode(BIPUSH, 6));
                                ii.operand = 12;
                                m.instructions.set(plus1, new InsnNode(ICONST_2));
                                eruptCount++;
                            }
                        }
                    }
                    // ERUPTION radial offset 2.1d -> this.eruptionRadius(i)
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(2.1d).equals(ldc.cst)) {
                        var prev = realPrev(ldc);
                        if (prev instanceof MethodInsnNode mi && (mi.name.equals("cos") || mi.name.equals("sin"))) {
                            var rep = new InsnList();
                            rep.add(new VarInsnNode(ALOAD, 0));
                            rep.add(new VarInsnNode(ILOAD, 7));
                            rep.add(new MethodInsnNode(INVOKEVIRTUAL, cls.name, "eruptionRadius", "(I)D", false));
                            m.instructions.insertBefore(n, rep);
                            m.instructions.remove(n);
                            if (mi.name.equals("cos")) eruptRadX++;
                            else eruptRadZ++;
                        }
                    }
                    // SCATTER vents: 3/4/6 -> 6/10/14
                    if (n instanceof IntInsnNode ii && ii.getOpcode() == BIPUSH && ii.operand == 10) {
                        var f1 = realNext(n);
                        var f2 = f1 == null ? null : realNext(f1);
                        var f3 = f2 == null ? null : realNext(f2);
                        var f4 = f3 == null ? null : realNext(f3);
                        if (f1 instanceof JumpInsnNode && f2 instanceof InsnNode c4 && c4.getOpcode() == ICONST_4
                            && f3 instanceof JumpInsnNode && f4 instanceof IntInsnNode c6 && c6.getOpcode() == BIPUSH && c6.operand == 6) {
                            // Walk back to `iconst_5; if_icmpgt; iconst_3`.
                            var b1 = realPrev(n);
                            var b2 = b1 == null ? null : realPrev(b1);
                            var b3 = b2 == null ? null : realPrev(b2);
                            var b4 = b3 == null ? null : realPrev(b3);
                            if (b4 instanceof InsnNode c3 && c3.getOpcode() == ICONST_3) {
                                m.instructions.set(c3, new IntInsnNode(BIPUSH, 6));
                                m.instructions.set(c4, new IntInsnNode(BIPUSH, 10));
                                c6.operand = 14;
                                scatterCounts++;
                            }
                        }
                    }
                    // SCATTER offset: 4.7d + 1.35d * (i / players.size()) -> this.scatterOffset(i, players.size())
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(4.7d).equals(ldc.cst)) {
                        var a = realNext(n);        // ldc 1.35d
                        var b = a == null ? null : realNext(a); // iload 8
                        var c = b == null ? null : realNext(b); // aload 6
                        var d = c == null ? null : realNext(c); // invokevirtual size()
                        var e = d == null ? null : realNext(d); // idiv
                        var f = e == null ? null : realNext(e); // i2d
                        var g = f == null ? null : realNext(f); // dmul
                        var h = g == null ? null : realNext(g); // dadd
                        if (a instanceof LdcInsnNode la && Double.valueOf(1.35d).equals(la.cst)
                            && b instanceof VarInsnNode vb && vb.getOpcode() == ILOAD && vb.var == 8
                            && c instanceof VarInsnNode vc && vc.getOpcode() == ALOAD && vc.var == 6
                            && d instanceof MethodInsnNode md && md.name.equals("size")
                            && e != null && e.getOpcode() == IDIV
                            && f != null && f.getOpcode() == I2D
                            && g != null && g.getOpcode() == DMUL
                            && h != null && h.getOpcode() == DADD) {
                            var rep = new InsnList();
                            rep.add(new VarInsnNode(ALOAD, 0));
                            rep.add(new VarInsnNode(ILOAD, 8));
                            rep.add(new VarInsnNode(ALOAD, 6));
                            rep.add(new MethodInsnNode(INVOKEVIRTUAL, "java/util/ArrayList", "size", "()I", false));
                            rep.add(new MethodInsnNode(INVOKEVIRTUAL, cls.name, "scatterOffset", "(II)D", false));
                            m.instructions.insertBefore(n, rep);
                            for (var rem : new AbstractInsnNode[]{n, a, b, c, d, e, f, g, h}) {
                                m.instructions.remove(rem);
                            }
                            scatterOffset++;
                        }
                    }
                    // SCATTER outer arena margin: radius - 3.5 -> radius - 4.8
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(3.5d).equals(ldc.cst)) {
                        var next = realNext(n);
                        if (next != null && next.getOpcode() == DSUB) {
                            ldc.cst = 4.8d;
                            scatterArenaMargin++;
                        }
                    }
                }
            } else if (m.name.equals("advance")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof IntInsnNode ii && ii.getOpcode() == BIPUSH && ii.operand == 40) {
                        var prev = realPrev(n);
                        var next = realNext(n);
                        if (prev instanceof VarInsnNode vi && vi.getOpcode() == ILOAD && vi.var == 9 && next != null && next.getOpcode() == IDIV) {
                            ii.operand = 64;
                            ringDiv++;
                        } else if (prev instanceof VarInsnNode vi && vi.getOpcode() == ILOAD && vi.var == 9 && next != null && next.getOpcode() == IREM) {
                            ii.operand = 64;
                            ringRem++;
                        } else if (next instanceof LdcInsnNode ldc && "guardian_ring_wave".equals(ldc.cst)) {
                            ii.operand = 64;
                            ringSpellTicks++;
                        }
                    }
                }
            } else if (m.name.equals("warn")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(2.5d).equals(ldc.cst)) {
                        ldc.cst = 3.5d;
                        eruptWarnHalf++;
                    } else if (n instanceof LdcInsnNode ldc && Double.valueOf(3.5d).equals(ldc.cst)) {
                        ldc.cst = 4.8d;
                        scatterWarnR++;
                    }
                }
            } else if (m.name.equals("eruption")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(2.5d).equals(ldc.cst)) {
                        ldc.cst = 3.5d;
                        eruptHitHalf++;
                    }
                }
            } else if (m.name.equals("scatter")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(3.5d).equals(ldc.cst)) {
                        ldc.cst = 4.8d;
                        scatterLiveR++;
                    }
                }
            }
        }

        assertEq("LastSealController.sweepReach", 1, sweepReachHits);
        assertEq("LastSealController RING_WAVES active 120->192", 1, ringActive);
        assertEq("LastSealController advance wave div 40->64", 1, ringDiv);
        assertEq("LastSealController advance wave rem 40->64", 1, ringRem);
        assertEq("LastSealController advance spell ticks 40->64", 1, ringSpellTicks);
        assertEq("LastSealController ERUPTION count 3..6->6..12", 1, eruptCount);
        assertEq("LastSealController ERUPTION radX", 1, eruptRadX);
        assertEq("LastSealController ERUPTION radZ", 1, eruptRadZ);
        assertEq("LastSealController ERUPTION warn half 2.5->3.5", 1, eruptWarnHalf);
        assertEq("LastSealController ERUPTION hit half 2.5->3.5", 1, eruptHitHalf);
        assertEq("LastSealController SCATTER count 3/4/6->6/10/14", 1, scatterCounts);
        assertEq("LastSealController SCATTER offset helper", 1, scatterOffset);
        assertEq("LastSealController SCATTER arena margin 3.5->4.8", 1, scatterArenaMargin);
        assertEq("LastSealController SCATTER warn radius 3.5->4.8", 1, scatterWarnR);
        assertEq("LastSealController SCATTER live radius 3.5->4.8", 1, scatterLiveR);
        return "sweep=clamp(R*0.28,8,22) ring=64t/192t erupt=6..12/multiRing/half=3.5 scatter=6/10/14/r=4.8/outer=0.85R";
    }

    /** private double eruptionRadius(int i) -> 3.5 | min(R*0.24, 12.0) | min(R*0.45, 22.0) */
    private static void addEruptionRadiusHelper(ClassNode cls) {
        var m = new MethodNode(ACC_PRIVATE, "eruptionRadius", "(I)D", null, null);
        var mid = new LabelNode();
        var outer = new LabelNode();
        var ins = m.instructions;
        ins.add(new VarInsnNode(ILOAD, 1));
        ins.add(new InsnNode(ICONST_3));
        ins.add(new InsnNode(IREM));
        ins.add(new VarInsnNode(ISTORE, 2));
        ins.add(new VarInsnNode(ILOAD, 2));
        ins.add(new JumpInsnNode(IFNE, mid));
        ins.add(new LdcInsnNode(3.5d));
        ins.add(new InsnNode(DRETURN));

        ins.add(mid);
        ins.add(new VarInsnNode(ALOAD, 0));
        ins.add(new FieldInsnNode(GETFIELD, cls.name, "service", "Lme/copimine/fabric/event/RiftService;"));
        ins.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/event/RiftService", "bossArena", "()Lme/copimine/fabric/event/ArenaConfig;", false));
        ins.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/event/ArenaConfig", "radius", "()I", false));
        ins.add(new InsnNode(I2D));
        ins.add(new VarInsnNode(ILOAD, 2));
        ins.add(new InsnNode(ICONST_1));
        ins.add(new JumpInsnNode(IF_ICMPNE, outer));
        ins.add(new LdcInsnNode(0.24d));
        ins.add(new InsnNode(DMUL));
        ins.add(new LdcInsnNode(12.0d));
        ins.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "min", "(DD)D", false));
        ins.add(new InsnNode(DRETURN));

        ins.add(outer);
        ins.add(new LdcInsnNode(0.45d));
        ins.add(new InsnNode(DMUL));
        ins.add(new LdcInsnNode(22.0d));
        ins.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "min", "(DD)D", false));
        ins.add(new InsnNode(DRETURN));
        cls.methods.add(m);
    }

    /** private double scatterOffset(int i, int players) -> inner spread for first 6, expanding to 0.85*R for outer pockets. */
    private static void addScatterOffsetHelper(ClassNode cls) {
        var m = new MethodNode(ACC_PRIVATE, "scatterOffset", "(II)D", null, null);
        var outer = new LabelNode();
        var ins = m.instructions;
        ins.add(new VarInsnNode(ILOAD, 1));
        ins.add(new IntInsnNode(BIPUSH, 6));
        ins.add(new JumpInsnNode(IF_ICMPGE, outer));
        ins.add(new LdcInsnNode(5.5d));
        ins.add(new LdcInsnNode(2.0d));
        ins.add(new VarInsnNode(ILOAD, 1));
        ins.add(new InsnNode(ICONST_3));
        ins.add(new InsnNode(IREM));
        ins.add(new InsnNode(I2D));
        ins.add(new InsnNode(DMUL));
        ins.add(new InsnNode(DADD));
        ins.add(new InsnNode(DRETURN));

        ins.add(outer);
        ins.add(new VarInsnNode(ALOAD, 0));
        ins.add(new FieldInsnNode(GETFIELD, cls.name, "service", "Lme/copimine/fabric/event/RiftService;"));
        ins.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/event/RiftService", "bossArena", "()Lme/copimine/fabric/event/ArenaConfig;", false));
        ins.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/event/ArenaConfig", "radius", "()I", false));
        ins.add(new InsnNode(I2D));
        ins.add(new LdcInsnNode(0.85d));
        ins.add(new InsnNode(DMUL));
        ins.add(new LdcInsnNode(9.0d));
        ins.add(new VarInsnNode(ILOAD, 1));
        ins.add(new InsnNode(ICONST_5));
        ins.add(new InsnNode(ISUB));
        ins.add(new InsnNode(I2D));
        ins.add(new LdcInsnNode(4.5d));
        ins.add(new InsnNode(DMUL));
        ins.add(new InsnNode(DADD));
        ins.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "min", "(DD)D", false));
        ins.add(new InsnNode(DRETURN));
        cls.methods.add(m);
    }

    private static String patchLastSealTerrain(ClassNode cls) {
        // private static double maxThrowDist() { RiftService r = get(); ArenaConfig a = r == null ? null : r.bossArena(); return a == null ? 62.0 : Math.min(a.radius() * 0.85, 62.0); }
        var helper = new MethodNode(ACC_PRIVATE | ACC_STATIC, "maxThrowDist", "()D", null, null);
        var fallback = new LabelNode();
        var hi = helper.instructions;
        hi.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/fabric/event/RiftService", "get", "()Lme/copimine/fabric/event/RiftService;", false));
        hi.add(new InsnNode(DUP));
        hi.add(new JumpInsnNode(IFNULL, fallback));
        hi.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/event/RiftService", "bossArena", "()Lme/copimine/fabric/event/ArenaConfig;", false));
        hi.add(new InsnNode(DUP));
        hi.add(new JumpInsnNode(IFNULL, fallback));
        hi.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/event/ArenaConfig", "radius", "()I", false));
        hi.add(new InsnNode(I2D));
        hi.add(new LdcInsnNode(0.85d));
        hi.add(new InsnNode(DMUL));
        hi.add(new LdcInsnNode(62.0d));
        hi.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "min", "(DD)D", false));
        hi.add(new InsnNode(DRETURN));
        hi.add(fallback);
        hi.add(new InsnNode(POP));
        hi.add(new LdcInsnNode(62.0d));
        hi.add(new InsnNode(DRETURN));
        cls.methods.add(helper);

        int maxDist = 0, maxDistSq = 0, speedCap = 0;
        for (var m : cls.methods) {
            if (m.name.equals("simulate")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(26.0d).equals(ldc.cst)) {
                        m.instructions.set(n, new MethodInsnNode(INVOKESTATIC, cls.name, "maxThrowDist", "()D", false));
                        maxDist++;
                    } else if (n instanceof LdcInsnNode ldc && Double.valueOf(676.0d).equals(ldc.cst)) {
                        var rep = new InsnList();
                        rep.add(new MethodInsnNode(INVOKESTATIC, cls.name, "maxThrowDist", "()D", false));
                        rep.add(new InsnNode(DUP2));
                        rep.add(new InsnNode(DMUL));
                        m.instructions.insertBefore(n, rep);
                        m.instructions.remove(n);
                        maxDistSq++;
                    }
                }
            } else if (m.name.equals("<clinit>")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(2.7d).equals(ldc.cst)) {
                        ldc.cst = 3.4d;
                        speedCap++;
                    }
                }
            }
        }
        assertEq("LastSealTerrain.simulate maxDist 26->min(R*0.85,62)", 1, maxDist);
        assertEq("LastSealTerrain.simulate maxDistSq 676->maxThrowDist^2", 1, maxDistSq);
        assertEq("LastSealTerrain THROW_SPEED cap 2.7->3.4", 1, speedCap);
        return "maxThrow=min(R*0.85,62.0) speedCap=2.7->3.4";
    }

    private static String patchTentacleStrikeController(ClassNode cls) {
        assertEq("SealTentacleStrikeController.COOLDOWN field 760->480", 1, replaceFieldConst(cls, "COOLDOWN", 760, 480));
        // private static double maxRange(RiftService service) -> Math.min(service.bossArena().radius() * 0.58, 36.0)
        var helper = new MethodNode(ACC_PRIVATE | ACC_STATIC, "maxRange", "(Lme/copimine/fabric/event/RiftService;)D", null, null);
        var fallback = new LabelNode();
        var hi = helper.instructions;
        hi.add(new VarInsnNode(ALOAD, 0));
        hi.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/event/RiftService", "bossArena", "()Lme/copimine/fabric/event/ArenaConfig;", false));
        hi.add(new InsnNode(DUP));
        hi.add(new JumpInsnNode(IFNULL, fallback));
        hi.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/event/ArenaConfig", "radius", "()I", false));
        hi.add(new InsnNode(I2D));
        hi.add(new LdcInsnNode(0.58d));
        hi.add(new InsnNode(DMUL));
        hi.add(new LdcInsnNode(36.0d));
        hi.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "min", "(DD)D", false));
        hi.add(new InsnNode(DRETURN));
        hi.add(fallback);
        hi.add(new InsnNode(POP));
        hi.add(new LdcInsnNode(36.0d));
        hi.add(new InsnNode(DRETURN));
        cls.methods.add(helper);

        int rangeHits = 0, tryCd = 0, snapCd = 0, restoreCd = 0;
        for (var m : cls.methods) {
            if (m.name.equals("tryBegin")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(15.5d).equals(ldc.cst)) {
                        var rep = new InsnList();
                        rep.add(new VarInsnNode(ALOAD, 1));
                        rep.add(new MethodInsnNode(INVOKESTATIC, cls.name, "maxRange", "(Lme/copimine/fabric/event/RiftService;)D", false));
                        m.instructions.insertBefore(n, rep);
                        m.instructions.remove(n);
                        rangeHits++;
                    } else if (n instanceof LdcInsnNode ldc && Long.valueOf(760L).equals(ldc.cst)) {
                        ldc.cst = 480L;
                        tryCd++;
                    }
                }
            } else if (m.name.equals("snapshot")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Long.valueOf(760L).equals(ldc.cst)) {
                        ldc.cst = 480L;
                        snapCd++;
                    }
                }
            } else if (m.name.equals("restore")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof IntInsnNode ii && ii.getOpcode() == SIPUSH && ii.operand == 760) {
                        ii.operand = 480;
                        restoreCd++;
                    }
                }
            }
        }
        assertEq("SealTentacleStrikeController range 15.5->min(R*0.58,36)", 1, rangeHits);
        assertEq("SealTentacleStrikeController tryBegin cooldown 760->480", 1, tryCd);
        assertEq("SealTentacleStrikeController snapshot cooldown 760->480", 1, snapCd);
        assertEq("SealTentacleStrikeController restore cooldown 760->480", 1, restoreCd);
        return "maxRange=min(R*0.58,36.0) cooldown=760->480";
    }

    private static String patchBodySweepController(ClassNode cls) {
        assertEq("SealBodySweepController.MAX_RANGE field 5.1->9.5", 1, replaceFieldConst(cls, "MAX_RANGE", 5.1d, 9.5d));
        int hits = 0;
        for (var m : cls.methods) {
            if (!m.name.equals("tryBegin")) continue;
            for (var n : m.instructions.toArray()) {
                if (n instanceof LdcInsnNode ldc && Double.valueOf(5.1d).equals(ldc.cst)) {
                    ldc.cst = 9.5d;
                    hits++;
                }
            }
        }
        assertEq("SealBodySweepController.tryBegin MAX_RANGE 5.1->9.5", 1, hits);
        return "MAX_RANGE=5.1->9.5(SealBodySweepPose.REACH skipped: MASS=1.75 already scales 5.25->9.19)";
    }

    private static String patchSectorRift(ClassNode cls) {
        assertEq("SectorRift.FIRST field 800->500", 1, replaceFieldConst(cls, "FIRST", 800, 500));
        int firstMax = 0, firstDefault = 0, gap = 0;
        for (var m : cls.methods) {
            if (!m.name.equals("tick")) continue;
            for (var n : m.instructions.toArray()) {
                if (n instanceof LdcInsnNode ldc && Long.valueOf(800L).equals(ldc.cst)) {
                    var next = realNext(n);
                    if (next instanceof MethodInsnNode mi && mi.name.equals("valueOf")) {
                        ldc.cst = 500L;
                        firstDefault++;
                    } else {
                        ldc.cst = 500L;
                        firstMax++;
                    }
                } else if (n instanceof LdcInsnNode ldc && Long.valueOf(168L).equals(ldc.cst)) {
                    ldc.cst = 120L;
                    gap++;
                }
            }
        }
        assertEq("SectorRift FIRST max 800->500", 1, firstMax);
        assertEq("SectorRift FIRST default 800->500", 1, firstDefault);
        assertEq("SectorRift gap 168->120", 1, gap);
        return "FIRST=800->500 gap=168->120";
    }

    private static String patchSealBattleTempo(ClassNode cls) {
        int grab = 0, erupt = 0, ring = 0, scatter = 0, beam = 0;
        for (var m : cls.methods) {
            if (!m.name.equals("inRange")) continue;
            for (var n : m.instructions.toArray()) {
                if (n instanceof LdcInsnNode ldc) {
                    if (Double.valueOf(19.0d).equals(ldc.cst)) {
                        ldc.cst = 32.0d;
                        grab++;
                    } else if (Double.valueOf(24.0d).equals(ldc.cst)) {
                        ldc.cst = 56.0d;
                        erupt++;
                    } else if (Double.valueOf(48.0d).equals(ldc.cst)) {
                        ldc.cst = 110.0d;
                        ring++;
                    } else if (Double.valueOf(52.0d).equals(ldc.cst)) {
                        // Case 5 (SCATTER) checks lower bound 7.5d; case 6 (BEAM) checks lower bound 16.0d.
                        var prev = realPrev(ldc);
                        var prev2 = prev == null ? null : realPrev(prev);
                        if (prev2 instanceof JumpInsnNode) {
                            // First occurrence = SCATTER, second = BEAM.
                            ldc.cst = 110.0d;
                            if (scatter == 0) scatter++;
                            else beam++;
                        }
                    }
                }
            }
        }
        assertEq("SealBattleTempo GRAB 19->32", 1, grab);
        assertEq("SealBattleTempo ERUPT 24->56", 1, erupt);
        assertEq("SealBattleTempo RING 48->110", 1, ring);
        assertEq("SealBattleTempo SCATTER 52->110", 1, scatter);
        assertEq("SealBattleTempo BEAM 52->110", 1, beam);
        return "SWEEP=dynamic(sweepReach=clamp(R*0.28,8,22)) GRAB=32 ERUPT=56 RING=110 SCATTER=110 BEAM=110";
    }

    private static String patchLimbRender(ClassNode cls) {
        int hits = replaceDoubleInMethod(cls, "submit", 1296.0d, 32400.0d);
        assertEq("LastSealLimbRender cull 1296->32400", 1, hits);
        return "cullDistSq=1296->32400(180bl)";
    }

    private static String patchBodySweepClient(ClassNode cls) {
        int hits = replaceDoubleInMethod(cls, "collect", 2916.0d, 32400.0d);
        assertEq("SealBodySweepClient cull 2916->32400", 1, hits);
        return "cullDistSq=2916->32400(180bl)";
    }

    private static String patchMoatPortalClient(ClassNode cls) {
        assertEq("MoatPortalClient.SCANS_PER_TICK field 390->600", 1, replaceFieldConst(cls, "SCANS_PER_TICK", 390, 600));
        assertEq("MoatPortalClient.MAX_RENDER field 1350->2600", 1, replaceFieldConst(cls, "MAX_RENDER", 1350, 2600));
        int scans = 0, render = 0, cull = 0;
        for (var m : cls.methods) {
            if (m.name.equals("tick")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof IntInsnNode ii && ii.getOpcode() == SIPUSH && ii.operand == 390) {
                        ii.operand = 600;
                        scans++;
                    }
                }
            } else if (m.name.equals("draw")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof IntInsnNode ii && ii.getOpcode() == SIPUSH && ii.operand == 1350) {
                        ii.operand = 2600;
                        render++;
                    } else if (n instanceof LdcInsnNode ldc && Double.valueOf(2304.0d).equals(ldc.cst)) {
                        ldc.cst = 32400.0d;
                        cull++;
                    }
                }
            }
        }
        assertEq("MoatPortalClient.tick SCANS 390->600", 1, scans);
        assertEq("MoatPortalClient.draw MAX_RENDER 1350->2600", 1, render);
        assertEq("MoatPortalClient.draw cull 2304->32400", 1, cull);
        return "cullDistSq=2304->32400(180bl) MAX_RENDER=2600 SCANS_PER_TICK=600";
    }

    private static String patchRiftVfx(ClassNode cls) {
        assertEq("RiftVfx.MAX_EFFECTS field 24->48", 1, replaceFieldConst(cls, "MAX_EFFECTS", 24, 48));
        int maxFx = 0;
        for (var m : cls.methods) {
            if (m.name.equals("accept")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof IntInsnNode ii && ii.getOpcode() == BIPUSH && ii.operand == 24) {
                        ii.operand = 48;
                        maxFx++;
                    }
                }
            }
        }
        assertEq("RiftVfx.accept MAX_EFFECTS 24->48", 1, maxFx);
        assertEq("RiftVfx.visible 25600->40000", 1, replaceDoubleInMethod(cls, "visible", 25600.0d, 40000.0d));
        assertEq("RiftVfx.lambda$register$7 25600->40000", 1, replaceDoubleInMethod(cls, "lambda$register$7", 25600.0d, 40000.0d));
        assertEq("RiftVfx.liveFoot 9216->40000", 1, replaceDoubleInMethod(cls, "liveFoot", 9216.0d, 40000.0d));
        assertEq("RiftVfx.detail near 1225->6400", 1, replaceDoubleInMethod(cls, "detail", 1225.0d, 6400.0d));
        assertEq("RiftVfx.detail mid 4624->14400", 1, replaceDoubleInMethod(cls, "detail", 4624.0d, 14400.0d));
        assertEq("RiftVfx.lambda$register$0 shock detail 1225->6400", 1, replaceDoubleInMethod(cls, "lambda$register$0", 1225.0d, 6400.0d));
        return "visible=40000(200bl) liveFoot=40000(200bl) detail=6400/14400(80/120bl) MAX_EFFECTS=48";
    }

    private static String patchArenaRevealRenderer(ClassNode cls) {
        assertEq("SealArenaRevealRenderer.MAX_FACES field 1800->4096", 1, replaceFieldConst(cls, "MAX_FACES", 1800, 4096));
        int faces = 0, cull1 = 0, cull2 = 0;
        for (var m : cls.methods) {
            if (m.name.equals("lambda$register$1")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof IntInsnNode ii && ii.getOpcode() == SIPUSH && ii.operand == 1800) {
                        ii.operand = 4096;
                        faces++;
                    }
                }
            } else if (m.name.equals("lambda$register$0")) {
                for (var n : m.instructions.toArray()) {
                    if (n instanceof LdcInsnNode ldc && Double.valueOf(16384.0d).equals(ldc.cst)) {
                        ldc.cst = 32400.0d;
                        cull1++;
                    } else if (n instanceof LdcInsnNode ldc && Double.valueOf(13456.0d).equals(ldc.cst)) {
                        ldc.cst = 32400.0d;
                        cull2++;
                    }
                }
            }
        }
        assertEq("SealArenaRevealRenderer.lambda$register$1 MAX_FACES 1800->4096", 1, faces);
        assertEq("SealArenaRevealRenderer.lambda$register$0 cull 16384->32400", 1, cull1);
        assertEq("SealArenaRevealRenderer.lambda$register$0 cull 13456->32400", 1, cull2);

        // Preserve emissive glow pass (lambda$register$8, light=0x00f000f0) while lowering matte pass (lambda$register$6) to 0x00b000a0.
        cloneMattePass(
            cls,
            "vertex",
            "vertexMatte",
            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;FFI)V",
            0x00b000a0,
            "draw",
            "drawMatte",
            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;Ljava/util/List;Z)V",
            "lambda$register$6"
        );
        return "MAX_FACES=4096 cull=32400(180bl) matteLight=0x00b000a0 emissive=0x00f000f0";
    }

    private static String patchSealSceneRenderer(ClassNode cls) {
        assertEq("SealSceneRenderer.bake cull 10000->32400", 1, replaceDoubleInMethod(cls, "bake", 10000.0d, 32400.0d));
        assertEq("SealSceneRenderer.lambda$register$0 cull 10000->32400", 1, replaceDoubleInMethod(cls, "lambda$register$0", 10000.0d, 32400.0d));
        assertEq("SealSceneRenderer.lambda$register$0 cull 25600->32400", 1, replaceDoubleInMethod(cls, "lambda$register$0", 25600.0d, 32400.0d));

        // Preserve emissive glow pass (lambda$register$2, light=0x00f000f0) while lowering matte pass (lambda$register$1) to 0x00a80098.
        cloneMattePass(
            cls,
            "vertex",
            "vertexMatte",
            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;FFI)V",
            0x00a80098,
            "draw",
            "drawMatte",
            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;Ljava/util/ArrayList;Lnet/minecraft/world/phys/Vec3;)V",
            "lambda$register$1"
        );
        return "cull=32400(180bl) matteLight=0x00a80098 emissive=0x00f000f0";
    }

    private static void cloneMattePass(
        ClassNode cls,
        String vertexName, String vertexMatteName, String vertexDesc, int matteLight,
        String drawName, String drawMatteName, String drawDesc,
        String matteLambdaName
    ) {
        MethodNode origVertex = findMethod(cls, vertexName, vertexDesc);
        MethodNode origDraw = findMethod(cls, drawName, drawDesc);
        MethodNode matteLambda = findMethodByName(cls, matteLambdaName);

        MethodNode vertexMatte = new MethodNode(origVertex.access, vertexMatteName, origVertex.desc, origVertex.signature,
            origVertex.exceptions == null ? null : origVertex.exceptions.toArray(new String[0]));
        origVertex.accept(vertexMatte);
        int lightHits = 0;
        for (var n : vertexMatte.instructions.toArray()) {
            if (n instanceof LdcInsnNode ldc && Integer.valueOf(0x00f000f0).equals(ldc.cst)) {
                ldc.cst = matteLight;
                lightHits++;
            }
        }
        assertEq(cls.name + "." + vertexMatteName + " light 0xf000f0->0x" + Integer.toHexString(matteLight), 1, lightHits);
        cls.methods.add(vertexMatte);

        MethodNode drawMatte = new MethodNode(origDraw.access, drawMatteName, origDraw.desc, origDraw.signature,
            origDraw.exceptions == null ? null : origDraw.exceptions.toArray(new String[0]));
        origDraw.accept(drawMatte);
        int vertexCalls = 0;
        for (var n : drawMatte.instructions.toArray()) {
            if (n instanceof MethodInsnNode mi && mi.getOpcode() == INVOKESTATIC
                && mi.owner.equals(cls.name) && mi.name.equals(vertexName) && mi.desc.equals(vertexDesc)) {
                mi.name = vertexMatteName;
                vertexCalls++;
            }
        }
        assertEq(cls.name + "." + drawMatteName + " vertex calls", 4, vertexCalls);
        cls.methods.add(drawMatte);

        int drawRedirect = 0;
        for (var n : matteLambda.instructions.toArray()) {
            if (n instanceof MethodInsnNode mi && mi.getOpcode() == INVOKESTATIC
                && mi.owner.equals(cls.name) && mi.name.equals(drawName) && mi.desc.equals(drawDesc)) {
                mi.name = drawMatteName;
                drawRedirect++;
            }
        }
        assertEq(cls.name + "." + matteLambdaName + " draw->drawMatte", 1, drawRedirect);
    }

    private static MethodNode findMethod(ClassNode cls, String name, String desc) {
        for (var m : cls.methods) if (m.name.equals(name) && m.desc.equals(desc)) return m;
        throw new AssertionError("Missing method " + cls.name + "." + name + desc);
    }

    private static MethodNode findMethodByName(ClassNode cls, String name) {
        MethodNode found = null;
        for (var m : cls.methods) {
            if (m.name.equals(name)) {
                if (found != null) throw new AssertionError("Ambiguous method " + cls.name + "." + name);
                found = m;
            }
        }
        if (found == null) throw new AssertionError("Missing method " + cls.name + "." + name);
        return found;
    }

    private static int replaceFieldConst(ClassNode cls, String name, Object expected, Object replacement) {
        int hits = 0;
        for (var f : cls.fields) {
            if (f.name.equals(name) && Objects.equals(f.value, expected)) {
                f.value = replacement;
                hits++;
            }
        }
        return hits;
    }

    private static int replaceDoubleInMethod(ClassNode cls, String methodName, double expected, double replacement) {
        int hits = 0;
        for (var m : cls.methods) {
            if (!m.name.equals(methodName)) continue;
            for (var n : m.instructions.toArray()) {
                if (n instanceof LdcInsnNode ldc && Double.valueOf(expected).equals(ldc.cst)) {
                    ldc.cst = replacement;
                    hits++;
                }
            }
        }
        return hits;
    }

    private static void assertEq(String what, int expected, int actual) {
        if (expected != actual) {
            throw new AssertionError(what + ": expected exact match count " + expected + ", got " + actual);
        }
    }

    private static AbstractInsnNode realPrev(AbstractInsnNode n) {
        var c = n.getPrevious();
        while (c != null && c.getOpcode() < 0) c = c.getPrevious();
        return c;
    }

    private static AbstractInsnNode realNext(AbstractInsnNode n) {
        var c = n.getNext();
        while (c != null && c.getOpcode() < 0) c = c.getNext();
        return c;
    }

    private static final class SafeClassWriter extends ClassWriter {
        private final BytecodeLookup lookup;
        SafeClassWriter(BytecodeLookup lookup, int flags) {
            super(flags);
            this.lookup = lookup;
        }
        @Override
        protected String getCommonSuperClass(String type1, String type2) {
            if (type1.equals(type2)) return type1;
            if ("java/lang/Object".equals(type1) || "java/lang/Object".equals(type2)) return "java/lang/Object";
            try {
                if (lookup.isAssignableFrom(type1, type2)) return type1;
                if (lookup.isAssignableFrom(type2, type1)) return type2;
                if (lookup.isInterface(type1) || lookup.isInterface(type2)) return "java/lang/Object";
                String cur = type1;
                do {
                    cur = lookup.superName(cur);
                    if (cur == null) return "java/lang/Object";
                } while (!lookup.isAssignableFrom(cur, type2));
                return cur;
            } catch (IOException e) {
                return "java/lang/Object";
            }
        }
    }

    /** Bytecode-only SimpleVerifier so MC classes are verified without loading or initializing them. */
    private static final class SafeSimpleVerifier extends SimpleVerifier {
        private final BytecodeLookup lookup;

        SafeSimpleVerifier(BytecodeLookup lookup, ClassNode cn) {
            super(
                ASM9,
                Type.getObjectType(cn.name),
                cn.superName == null ? null : Type.getObjectType(cn.superName),
                cn.interfaces.stream().map(Type::getObjectType).toList(),
                (cn.access & ACC_INTERFACE) != 0
            );
            this.lookup = lookup;
        }

        @Override
        protected boolean isInterface(Type t) {
            if (t.getSort() != Type.OBJECT) return false;
            try {
                return lookup.isInterface(t.getInternalName());
            } catch (IOException e) {
                return false;
            }
        }

        @Override
        protected Type getSuperClass(Type t) {
            if (t.getSort() != Type.OBJECT) return Type.getObjectType("java/lang/Object");
            try {
                String sup = lookup.superName(t.getInternalName());
                return sup == null ? null : Type.getObjectType(sup);
            } catch (IOException e) {
                return Type.getObjectType("java/lang/Object");
            }
        }

        @Override
        protected boolean isAssignableFrom(Type target, Type candidate) {
            if (target.equals(candidate)) return true;
            if (target.getSort() != Type.OBJECT || candidate.getSort() != Type.OBJECT) {
                return super.isAssignableFrom(target, candidate);
            }
            if ("java/lang/Object".equals(target.getInternalName())) return true;
            try {
                return lookup.isAssignableFrom(target.getInternalName(), candidate.getInternalName());
            } catch (IOException e) {
                return false;
            }
        }

        @Override
        protected Class<?> getClass(Type t) {
            throw new UnsupportedOperationException("Bytecode-only verifier must not load " + t);
        }
    }

    private static final class BytecodeLookup implements Closeable {
        private final ZipFile baseJar;
        private final List<ZipFile> extraJars = new ArrayList<>();
        private final Map<String, ClassInfo> cache = new HashMap<>();

        record ClassInfo(boolean isInterface, String superName, String[] interfaces) {}

        BytecodeLookup(ZipFile baseJar) {
            this.baseJar = baseJar;
            String cp = System.getProperty("java.class.path", "");
            for (String item : cp.split(File.pathSeparator)) {
                if (item.isEmpty()) continue;
                Path p = Path.of(item);
                if (Files.isRegularFile(p) && item.endsWith(".jar")) {
                    try {
                        extraJars.add(new ZipFile(p.toFile()));
                    } catch (IOException ignored) {}
                }
            }
        }

        void override(String internalName, byte[] data) {
            ClassReader cr = new ClassReader(data);
            cache.put(internalName, new ClassInfo((cr.getAccess() & ACC_INTERFACE) != 0, cr.getSuperName(), cr.getInterfaces()));
        }

        private byte[] readBytes(String internalName) throws IOException {
            String path = internalName + ".class";
            ZipEntry e = baseJar.getEntry(path);
            if (e != null) try (InputStream in = baseJar.getInputStream(e)) { return in.readAllBytes(); }
            for (ZipFile zf : extraJars) {
                e = zf.getEntry(path);
                if (e != null) try (InputStream in = zf.getInputStream(e)) { return in.readAllBytes(); }
            }
            try (InputStream in = ClassLoader.getSystemResourceAsStream(path)) {
                if (in != null) return in.readAllBytes();
            }
            return null;
        }

        private ClassInfo info(String name) throws IOException {
            ClassInfo cached = cache.get(name);
            if (cached != null) return cached;
            byte[] data = readBytes(name);
            ClassInfo ci;
            if (data == null) {
                ci = new ClassInfo(false, "java/lang/Object".equals(name) ? null : "java/lang/Object", new String[0]);
            } else {
                ClassReader cr = new ClassReader(data);
                ci = new ClassInfo((cr.getAccess() & ACC_INTERFACE) != 0, cr.getSuperName(), cr.getInterfaces());
            }
            cache.put(name, ci);
            return ci;
        }

        boolean isInterface(String name) throws IOException { return info(name).isInterface; }
        String superName(String name) throws IOException { return info(name).superName; }

        boolean isAssignableFrom(String target, String candidate) throws IOException {
            if (target.equals(candidate) || "java/lang/Object".equals(target)) return true;
            Deque<String> queue = new ArrayDeque<>();
            Set<String> seen = new HashSet<>();
            queue.add(candidate);
            while (!queue.isEmpty()) {
                String cur = queue.removeFirst();
                if (!seen.add(cur)) continue;
                ClassInfo ci = info(cur);
                if (ci.superName != null) {
                    if (target.equals(ci.superName)) return true;
                    queue.add(ci.superName);
                }
                for (String itf : ci.interfaces) {
                    if (target.equals(itf)) return true;
                    queue.add(itf);
                }
            }
            return false;
        }

        @Override
        public void close() throws IOException {
            for (ZipFile zf : extraJars) zf.close();
        }
    }
}
