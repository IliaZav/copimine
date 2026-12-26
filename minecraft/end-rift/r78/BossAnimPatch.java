import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/**
 * Surgical R77 ASM bytecode patches against CopiMine-R76.jar.
 * CLI: java -cp ... BossAnimPatch <baseJar> <outClassesDir>
 * Every patch asserts exact match count == 1 and verifies every method with BasicVerifier.
 */
final class BossAnimPatch implements Opcodes {
    private static final String C_PHASE4 = "me/copimine/client/PhaseFourMotion.class";
    private static final String C_FX1 = "me/copimine/client/PhaseOneFx.class";
    private static final String C_FX2 = "me/copimine/client/PhaseTwoFx.class";
    private static final String C_OVERLOAD = "me/copimine/client/OverloadGuardianPose.class";
    private static final String C_PRISM = "me/copimine/client/FirstPrismRig.class";
    private static final String C_KILN = "me/copimine/client/KilnShell.class";
    private static final String C_LAKES = "me/copimine/fabric/event/CalderaLakes.class";
    private static final String C_WALLS = "me/copimine/fabric/event/ForgeWallLease.class";

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: BossAnimPatch <baseJar> <outClassesDir>");
        }
        Path baseJar = Path.of(args[0]);
        Path outDir = Path.of(args[1]);
        try (var zip = new ZipFile(baseJar.toFile())) {
            apply(zip, outDir, C_PHASE4, BossAnimPatch::patchPhaseFour);
            apply(zip, outDir, C_FX1, cls -> patchCullThreshold(cls, "phaseOne"));
            apply(zip, outDir, C_FX2, cls -> patchCullThreshold(cls, "guardian"));
            apply(zip, outDir, C_OVERLOAD, BossAnimPatch::patchOverload);
            apply(zip, outDir, C_PRISM, BossAnimPatch::patchFirstPrism);
            apply(zip, outDir, C_KILN, BossAnimPatch::patchKilnShell);
            apply(zip, outDir, C_LAKES, cls -> patchFlushFsync(cls, "me/copimine/fabric/event/CalderaLakes"));
            apply(zip, outDir, C_WALLS, cls -> patchFlushFsync(cls, "me/copimine/fabric/event/ForgeWallLease"));
        }
    }

    @FunctionalInterface
    interface Patcher {
        String apply(ClassNode cls) throws Exception;
    }

    private static void apply(ZipFile zip, Path outDir, String entryName, Patcher patcher) throws Exception {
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
        var writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        cls.accept(writer);
        byte[] patched = writer.toByteArray();

        // Verify every method of the emitted class with ASM BasicVerifier.
        var verifyNode = new ClassNode();
        new ClassReader(patched).accept(verifyNode, 0);
        int analyzed = 0;
        for (var m : verifyNode.methods) {
            new Analyzer<>(new BasicVerifier()).analyze(verifyNode.name, m);
            analyzed++;
        }

        Path dest = outDir.resolve(entryName);
        Files.createDirectories(dest.getParent());
        Files.write(dest, patched);
        System.out.println("PATCHED " + entryName + " " + summary + " verifiedMethods=" + analyzed);
    }

    private static String patchPhaseFour(ClassNode cls) {
        int matches = 0;
        int anchorCalls = 0;
        for (var m : cls.methods) {
            if (m.name.equals("offset")) {
                for (var insn : m.instructions) {
                    if (insn instanceof MethodInsnNode mi
                        && mi.owner.equals("me/copimine/client/PhaseOneMotion")
                        && mi.name.equals("anchor")) {
                        anchorCalls++;
                    }
                }
            }
            if (!m.name.equals("sample") || !m.desc.equals("(IFIFF)Lme/copimine/client/ChameleonGuardianGeometry$GuardianPose;")) {
                continue;
            }
            // Match the wind -> strike divisor: fload 10; ldc 0.4f; fmul; fdiv; invokestatic mix
            for (var insn : m.instructions.toArray()) {
                if (insn instanceof LdcInsnNode ldc && Float.valueOf(0.4f).equals(ldc.cst)) {
                    var prev = realPrev(ldc);
                    var next = realNext(ldc);
                    var next2 = next == null ? null : realNext(next);
                    var next3 = next2 == null ? null : realNext(next2);
                    if (prev instanceof VarInsnNode vi && vi.getOpcode() == FLOAD && vi.var == 10
                        && next != null && next.getOpcode() == FMUL
                        && next2 != null && next2.getOpcode() == FDIV
                        && next3 instanceof MethodInsnNode mi && mi.name.equals("mix")) {
                        ldc.cst = 0.24f;
                        matches++;
                    }
                }
            }
        }
        assertOne("PhaseFourMotion divisor 0.4f->0.24f", matches);
        assertOne("PhaseFourMotion.offset PhaseOneMotion.anchor", anchorCalls);
        return "windToStrikeDivisor=0.4f->0.24f anchorViaOffset=1";
    }

    private static String patchCullThreshold(ClassNode cls, String methodName) {
        int matches = 0;
        for (var m : cls.methods) {
            if (!m.name.equals(methodName)) continue;
            for (var insn : m.instructions.toArray()) {
                if (insn instanceof LdcInsnNode ldc && Double.valueOf(256.0d).equals(ldc.cst)) {
                    ldc.cst = 4096.0d;
                    matches++;
                }
            }
        }
        assertOne(cls.name + "." + methodName + " cull 256.0d->4096.0d", matches);
        return "cullDistSq=256.0->4096.0";
    }

    private static String patchOverload(ClassNode cls) {
        int ownsMatches = 0;
        int offsetsMatches = 0;
        int furnaceMatches = 0;
        for (var m : cls.methods) {
            if (m.name.equals("owns") && m.desc.equals("(I)Z")) {
                for (var insn : m.instructions.toArray()) {
                    if (insn instanceof IntInsnNode ii && ii.getOpcode() == BIPUSH && ii.operand == 29) {
                        var next = realNext(ii);
                        if (next instanceof JumpInsnNode jmp && jmp.getOpcode() == IF_ICMPNE) {
                            LabelNode falseLabel = jmp.label;
                            LabelNode trueLabel = findTrueLabel(jmp);
                            var add = new InsnList();
                            add.add(new JumpInsnNode(IF_ICMPEQ, trueLabel));
                            add.add(new VarInsnNode(ILOAD, 0));
                            add.add(new IntInsnNode(BIPUSH, 30));
                            add.add(new JumpInsnNode(IF_ICMPNE, falseLabel));
                            m.instructions.insert(jmp, add);
                            m.instructions.remove(jmp);
                            ownsMatches++;
                        }
                    }
                }
            } else if (m.name.equals("offsets") && m.desc.equals("(IF)[F")) {
                // Keep owns(30)==true safe if offsets(30, age) is called: return REST.angles.clone().
                var first = m.instructions.getFirst();
                var notKiln = new LabelNode();
                var b = new InsnList();
                b.add(new VarInsnNode(ILOAD, 0));
                b.add(new IntInsnNode(BIPUSH, 30));
                b.add(new JumpInsnNode(IF_ICMPNE, notKiln));
                b.add(new FieldInsnNode(GETSTATIC, cls.name, "REST", "Lme/copimine/client/OverloadGuardianPose$Key;"));
                b.add(new FieldInsnNode(GETFIELD, "me/copimine/client/OverloadGuardianPose$Key", "angles", "[F"));
                b.add(new MethodInsnNode(INVOKEVIRTUAL, "[F", "clone", "()Ljava/lang/Object;", false));
                b.add(new TypeInsnNode(CHECKCAST, "[F"));
                b.add(new InsnNode(ARETURN));
                b.add(notKiln);
                b.add(new FrameNode(F_SAME, 0, null, 0, null));
                m.instructions.insertBefore(first, b);
                offsetsMatches++;
            } else if (m.name.equals("furnace") && m.desc.equals("(IFF)F")) {
                // Locate final `fload_3; freturn` tail after the cast==29 branch.
                AbstractInsnNode tail = m.instructions.getLast();
                while (tail != null && tail.getOpcode() != FRETURN) tail = tail.getPrevious();
                AbstractInsnNode loadBase = tail == null ? null : realPrev(tail);
                if (loadBase instanceof VarInsnNode vi && vi.getOpcode() == FLOAD && vi.var == 3) {
                    var notKiln = new LabelNode();
                    var b = new InsnList();
                    b.add(new VarInsnNode(ILOAD, 0));
                    b.add(new IntInsnNode(BIPUSH, 30));
                    b.add(new JumpInsnNode(IF_ICMPNE, notKiln));
                    b.add(new VarInsnNode(FLOAD, 3));
                    // Pulse on first breach (~58) and second breach (~123).
                    b.add(new LdcInsnNode(0.34f));
                    b.add(new VarInsnNode(FLOAD, 1));
                    b.add(new LdcInsnNode(58.0f));
                    b.add(new LdcInsnNode(22.0f));
                    b.add(new LdcInsnNode(28.0f));
                    b.add(new MethodInsnNode(INVOKESTATIC, cls.name, "pulse", "(FFFF)F", false));
                    b.add(new InsnNode(FMUL));
                    b.add(new InsnNode(FADD));
                    b.add(new LdcInsnNode(0.38f));
                    b.add(new VarInsnNode(FLOAD, 1));
                    b.add(new LdcInsnNode(123.0f));
                    b.add(new LdcInsnNode(22.0f));
                    b.add(new LdcInsnNode(34.0f));
                    b.add(new MethodInsnNode(INVOKESTATIC, cls.name, "pulse", "(FFFF)F", false));
                    b.add(new InsnNode(FMUL));
                    b.add(new InsnNode(FADD));
                    b.add(new InsnNode(FRETURN));
                    b.add(notKiln);
                    // Preserve original StackMapTable state at the fallback return (locals: int, float, float, float).
                    b.add(new FrameNode(F_SAME, 0, null, 0, null));
                    m.instructions.insertBefore(loadBase, b);
                    furnaceMatches++;
                }
            }
        }
        assertOne("OverloadGuardianPose.owns cast 30", ownsMatches);
        assertOne("OverloadGuardianPose.offsets cast 30 guard", offsetsMatches);
        assertOne("OverloadGuardianPose.furnace cast 30 pulse", furnaceMatches);
        return "owns+=30 offsetsGuard30=1 furnacePulse30=(58,123)";
    }

    private static LabelNode findTrueLabel(AbstractInsnNode after) {
        var cur = after.getNext();
        while (cur != null) {
            if (cur instanceof LabelNode ln) return ln;
            cur = cur.getNext();
        }
        throw new AssertionError("Expected true branch label after if_icmpne 29");
    }

    private static String patchFirstPrism(ClassNode cls) {
        int recoilMatches = 0;
        int swayMatches = 0;
        for (var m : cls.methods) {
            if (!m.name.equals("pose") || !m.desc.equals("(FF)Lme/copimine/client/ChameleonGuardianGeometry$GuardianPose;")) {
                continue;
            }
            for (var insn : m.instructions.toArray()) {
                if (insn instanceof VarInsnNode vi && vi.getOpcode() == FSTORE && (vi.var == 6 || vi.var == 7)) {
                    var b = new InsnList();
                    b.add(new VarInsnNode(FLOAD, 0));
                    b.add(new LdcInsnNode(40.0f));
                    b.add(new InsnNode(FSUB));
                    b.add(new LdcInsnNode(3.0f));
                    b.add(new InsnNode(FDIV));
                    b.add(new InsnNode(FCONST_0));
                    b.add(new InsnNode(FCONST_1));
                    b.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "clamp", "(FFF)F", false));
                    b.add(new InsnNode(FMUL));
                    m.instructions.insertBefore(vi, b);
                    if (vi.var == 6) recoilMatches++;
                    else swayMatches++;
                }
            }
        }
        assertOne("FirstPrismRig tick-40 recoil ramp (local 6)", recoilMatches);
        assertOne("FirstPrismRig tick-40 sway ramp (local 7)", swayMatches);
        return "tick40Ramp=clamp((age-40)/3,0,1) on locals(6,7)";
    }

    private static String patchKilnShell(ClassNode cls) {
        int cutoffMatches = 0;
        int scaleMatches = 0;
        for (var m : cls.methods) {
            if (!m.name.equals("submit")) continue;
            for (var insn : m.instructions.toArray()) {
                if (insn instanceof LdcInsnNode ldc && Float.valueOf(159.0f).equals(ldc.cst)) {
                    ldc.cst = 140.0f;
                    cutoffMatches++;
                }
            }
            // Find the start of the three layer(...) calls (first `aload_1` after the `return;` guard).
            AbstractInsnNode guardRet = null;
            for (var insn : m.instructions) {
                if (insn.getOpcode() == RETURN) {
                    guardRet = insn;
                    break;
                }
            }
            AbstractInsnNode endRet = m.instructions.getLast();
            while (endRet != null && endRet.getOpcode() != RETURN) endRet = endRet.getPrevious();
            if (guardRet != null && endRet != null && endRet != guardRet) {
                // Local slots 0..5 are params; use slot 6 = int scaled(0/1), slot 7 = float scale.
                // Note: guardRet falls through to the existing label right after guardRet.
                AbstractInsnNode bodyStart = realNext(guardRet);
                var skipScale = new LabelNode();
                var before = new InsnList();
                before.add(new InsnNode(ICONST_0));
                before.add(new VarInsnNode(ISTORE, 6));
                before.add(new VarInsnNode(ALOAD, 0));
                before.add(new FieldInsnNode(GETFIELD, "me/copimine/client/NativeRenderers$FormState", "cast", "I"));
                before.add(new IntInsnNode(BIPUSH, 27));
                before.add(new JumpInsnNode(IF_ICMPNE, skipScale));
                before.add(new VarInsnNode(ALOAD, 0));
                before.add(new FieldInsnNode(GETFIELD, "me/copimine/client/NativeRenderers$FormState", "duration", "I"));
                before.add(new IntInsnNode(SIPUSH, 144));
                before.add(new JumpInsnNode(IF_ICMPLE, skipScale));
                before.add(new VarInsnNode(ALOAD, 0));
                before.add(new FieldInsnNode(GETFIELD, "me/copimine/client/NativeRenderers$FormState", "castAge", "F"));
                before.add(new VarInsnNode(ALOAD, 0));
                before.add(new FieldInsnNode(GETFIELD, "me/copimine/client/NativeRenderers$FormState", "duration", "I"));
                before.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/client/PhaseThreeScenery", "realIntroAge", "(FI)F", false));
                before.add(new InsnNode(DUP));
                before.add(new LdcInsnNode(175.0f));
                before.add(new InsnNode(FCMPL));
                var popUnused = new LabelNode();
                before.add(new JumpInsnNode(IFGE, popUnused));
                // Compute u = clamp((t - 140) / 35, 0, 1); s = 0.04 + 0.96 * u*u*(3 - 2*u)
                before.add(new LdcInsnNode(140.0f));
                before.add(new InsnNode(FSUB));
                before.add(new LdcInsnNode(35.0f));
                before.add(new InsnNode(FDIV));
                before.add(new InsnNode(FCONST_0));
                before.add(new InsnNode(FCONST_1));
                before.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "clamp", "(FFF)F", false));
                before.add(new InsnNode(DUP));
                before.add(new InsnNode(DUP));
                before.add(new InsnNode(FMUL));
                before.add(new InsnNode(SWAP));
                before.add(new LdcInsnNode(2.0f));
                before.add(new InsnNode(FMUL));
                before.add(new LdcInsnNode(3.0f));
                before.add(new InsnNode(SWAP));
                before.add(new InsnNode(FSUB));
                before.add(new InsnNode(FMUL));
                before.add(new LdcInsnNode(0.96f));
                before.add(new InsnNode(FMUL));
                before.add(new LdcInsnNode(0.04f));
                before.add(new InsnNode(FADD));
                before.add(new VarInsnNode(FSTORE, 7));
                before.add(new VarInsnNode(ALOAD, 1));
                before.add(new MethodInsnNode(INVOKEVIRTUAL, "com/mojang/blaze3d/vertex/PoseStack", "pushPose", "()V", false));
                before.add(new VarInsnNode(ALOAD, 1));
                before.add(new VarInsnNode(FLOAD, 7));
                before.add(new VarInsnNode(FLOAD, 7));
                before.add(new VarInsnNode(FLOAD, 7));
                before.add(new MethodInsnNode(INVOKEVIRTUAL, "com/mojang/blaze3d/vertex/PoseStack", "scale", "(FFF)V", false));
                before.add(new InsnNode(ICONST_1));
                before.add(new VarInsnNode(ISTORE, 6));
                before.add(new JumpInsnNode(GOTO, skipScale));
                before.add(popUnused);
                before.add(new FrameNode(F_FULL, 7, new Object[]{
                    "me/copimine/client/NativeRenderers$FormState",
                    "com/mojang/blaze3d/vertex/PoseStack",
                    "net/minecraft/client/renderer/SubmitNodeCollector",
                    "me/copimine/client/ChameleonGuardianGeometry$GuardianPose",
                    INTEGER, INTEGER, INTEGER
                }, 1, new Object[]{FLOAT}));
                before.add(new InsnNode(POP));
                before.add(skipScale);
                before.add(new FrameNode(F_FULL, 7, new Object[]{
                    "me/copimine/client/NativeRenderers$FormState",
                    "com/mojang/blaze3d/vertex/PoseStack",
                    "net/minecraft/client/renderer/SubmitNodeCollector",
                    "me/copimine/client/ChameleonGuardianGeometry$GuardianPose",
                    INTEGER, INTEGER, INTEGER
                }, 0, new Object[]{}));

                var noPop = new LabelNode();
                var after = new InsnList();
                after.add(new VarInsnNode(ILOAD, 6));
                after.add(new JumpInsnNode(IFEQ, noPop));
                after.add(new VarInsnNode(ALOAD, 1));
                after.add(new MethodInsnNode(INVOKEVIRTUAL, "com/mojang/blaze3d/vertex/PoseStack", "popPose", "()V", false));
                after.add(noPop);
                after.add(new FrameNode(F_FULL, 7, new Object[]{
                    "me/copimine/client/NativeRenderers$FormState",
                    "com/mojang/blaze3d/vertex/PoseStack",
                    "net/minecraft/client/renderer/SubmitNodeCollector",
                    "me/copimine/client/ChameleonGuardianGeometry$GuardianPose",
                    INTEGER, INTEGER, INTEGER
                }, 0, new Object[]{}));

                m.instructions.insertBefore(bodyStart, before);
                m.instructions.insertBefore(endRet, after);
                scaleMatches++;
            }
        }
        assertOne("KilnShell intro cutoff 159f->140f", cutoffMatches);
        assertOne("KilnShell scale-in ramp 140..175", scaleMatches);
        return "introScaleRamp=140..175(0.04->1.0)";
    }

    private static String patchFlushFsync(ClassNode cls, String expectedOwner) {
        int matches = 0;
        for (var m : cls.methods) {
            if (!m.name.equals("flush") || !m.desc.equals("()V")) continue;
            for (var insn : m.instructions.toArray()) {
                if (insn instanceof MethodInsnNode mi
                    && mi.owner.equals("java/nio/file/Files")
                    && mi.name.equals("writeString")
                    && mi.desc.equals("(Ljava/nio/file/Path;Ljava/lang/CharSequence;[Ljava/nio/file/OpenOption;)Ljava/nio/file/Path;")) {
                    var pop = realNext(mi);
                    if (pop != null && pop.getOpcode() == POP) {
                        var add = new InsnList();
                        add.add(new VarInsnNode(ALOAD, 0));
                        add.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/fabric/event/CalderaDuel", "fsync", "(Ljava/nio/file/Path;)V", false));
                        m.instructions.insert(pop, add);
                        matches++;
                    }
                }
            }
        }
        assertOne(expectedOwner + ".flush fsync before ATOMIC_MOVE", matches);
        return "flushFsync=CalderaDuel.fsync(tmp)";
    }

    private static void assertOne(String label, int count) {
        if (count != 1) {
            throw new AssertionError("Expected exact match count == 1 for " + label + ", got " + count);
        }
    }

    private static AbstractInsnNode realPrev(AbstractInsnNode n) {
        var c = n.getPrevious();
        while (c != null && (c.getOpcode() < 0)) c = c.getPrevious();
        return c;
    }

    private static AbstractInsnNode realNext(AbstractInsnNode n) {
        var c = n.getNext();
        while (c != null && (c.getOpcode() < 0)) c = c.getNext();
        return c;
    }
}
