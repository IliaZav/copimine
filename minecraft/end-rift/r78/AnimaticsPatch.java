import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/**
 * R78 surgical ASM bytecode patcher.
 * CLI: java -cp ... AnimaticsPatch <baseJar> <outClassesDir>
 * Patches:
 *  - me/copimine/client/ArenaCrown.class: eclipse(...) -> RiftVisuals.drawEclipse(...)
 *  - me/copimine/client/Cinema.class: ribs(...) -> RiftVisuals.drawRibs(...)
 *  - me/copimine/client/OverloadSceneRenderer.class: smooth alpha fade envelope via RiftVisuals
 *  - me/copimine/fabric/event/SealArenaPresentation.class: Cue.CLOSE -> BEACON_DEACTIVATE (pitch 0.62),
 *    Cue.FALL -> ENDER_DRAGON_GROWL (pitch 0.52, vol 0.72), startVictory lastCue=null so FALL plays on tick 0.
 * Asserts exact match count == 1 for every hook and verifies every method with BasicVerifier + SimpleVerifier.
 */
final class AnimaticsPatch implements Opcodes {
    private static final String C_CROWN = "me/copimine/client/ArenaCrown.class";
    private static final String C_CINEMA = "me/copimine/client/Cinema.class";
    private static final String C_OVERLOAD = "me/copimine/client/OverloadSceneRenderer.class";
    private static final String C_PRES = "me/copimine/fabric/event/SealArenaPresentation.class";

    private static final String RIFT_VISUALS = "me/copimine/client/RiftVisuals";
    private static final String CUE = "me/copimine/fabric/SealVictoryTimeline$Cue";
    private static final String CUE_DESC = "Lme/copimine/fabric/SealVictoryTimeline$Cue;";
    private static final String SOUND_EVENT_DESC = "Lnet/minecraft/sounds/SoundEvent;";
    private static final String SOUND_EVENTS = "net/minecraft/sounds/SoundEvents";

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: AnimaticsPatch <baseJar> <outClassesDir>");
        }
        Path baseJar = Path.of(args[0]);
        Path outDir = Path.of(args[1]);
        try (var zip = new ZipFile(baseJar.toFile())) {
            apply(zip, outDir, C_CROWN, AnimaticsPatch::patchArenaCrown);
            apply(zip, outDir, C_CINEMA, AnimaticsPatch::patchCinema);
            apply(zip, outDir, C_OVERLOAD, AnimaticsPatch::patchOverloadRenderer);
            apply(zip, outDir, C_PRES, AnimaticsPatch::patchSealArenaPresentation);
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

        // Verify every method of the emitted class with BOTH BasicVerifier and SimpleVerifier.
        var verifyNode = new ClassNode();
        new ClassReader(patched).accept(verifyNode, 0);
        ClassLoader cl = AnimaticsPatch.class.getClassLoader();
        Type superType = verifyNode.superName == null ? null : Type.getObjectType(verifyNode.superName);
        List<Type> ifaces = new ArrayList<>();
        for (String iface : verifyNode.interfaces) ifaces.add(Type.getObjectType(iface));
        boolean isIface = (verifyNode.access & ACC_INTERFACE) != 0;
        Type selfType = Type.getObjectType(verifyNode.name);

        int analyzed = 0;
        for (var m : verifyNode.methods) {
            new Analyzer<>(new BasicVerifier()).analyze(verifyNode.name, m);
            SimpleVerifier sv = new SimpleVerifier(selfType, superType, ifaces, isIface);
            sv.setClassLoader(cl);
            new Analyzer<>(sv).analyze(verifyNode.name, m);
            analyzed++;
        }

        Path dest = outDir.resolve(entryName);
        Files.createDirectories(dest.getParent());
        Files.write(dest, patched);
        System.out.println("PATCHED " + entryName + " " + summary + " verifiedMethods=" + analyzed + " (Basic+Simple)");
    }

    private static String patchArenaCrown(ClassNode cls) {
        int matches = 0;
        String desc = "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;DDDDDD)V";
        for (var m : cls.methods) {
            if (!m.name.equals("draw")) continue;
            for (var insn : m.instructions.toArray()) {
                if (insn instanceof MethodInsnNode mi
                    && mi.getOpcode() == INVOKESTATIC
                    && mi.owner.equals("me/copimine/client/ArenaCrown")
                    && mi.name.equals("eclipse")
                    && mi.desc.equals(desc)) {
                    mi.owner = RIFT_VISUALS;
                    mi.name = "drawEclipse";
                    matches++;
                }
            }
        }
        assertOne("ArenaCrown.draw -> RiftVisuals.drawEclipse", matches);
        return "eclipse=RiftVisuals.drawEclipse";
    }

    private static String patchCinema(ClassNode cls) {
        int matches = 0;
        String desc = "(Lme/copimine/client/SealSceneMesh$Sink;JDDDDDDZIDI)V";
        for (var m : cls.methods) {
            if (!m.name.equals("ribs") || !m.desc.equals(desc)) continue;
            var redir = new InsnList();
            redir.add(new VarInsnNode(ALOAD, 0));   // sink
            redir.add(new VarInsnNode(LLOAD, 1));   // seed
            redir.add(new VarInsnNode(DLOAD, 3));   // ax
            redir.add(new VarInsnNode(DLOAD, 5));   // az
            redir.add(new VarInsnNode(DLOAD, 7));   // ceilY
            redir.add(new VarInsnNode(DLOAD, 9));   // radius
            redir.add(new VarInsnNode(DLOAD, 11));  // height
            redir.add(new VarInsnNode(DLOAD, 13));  // age
            redir.add(new VarInsnNode(ILOAD, 15));  // decor
            redir.add(new VarInsnNode(ILOAD, 16));  // integrity
            redir.add(new VarInsnNode(DLOAD, 17));  // intact
            redir.add(new VarInsnNode(ILOAD, 19));  // quality
            redir.add(new MethodInsnNode(INVOKESTATIC, RIFT_VISUALS, "drawRibs", desc, false));
            redir.add(new InsnNode(RETURN));
            m.instructions.clear();
            m.tryCatchBlocks.clear();
            m.localVariables = null;
            m.instructions.add(redir);
            matches++;
        }
        assertOne("Cinema.ribs -> RiftVisuals.drawRibs", matches);
        return "ribs=RiftVisuals.drawRibs";
    }

    private static String patchOverloadRenderer(ClassNode cls) {
        int reg0Matches = 0;
        int reg1Matches = 0;
        for (var m : cls.methods) {
            if (m.name.equals("lambda$register$0")) {
                // Insert right after PhaseThreeScenery.clock(...) -> dstore 10 (age).
                for (var insn : m.instructions.toArray()) {
                    if (insn instanceof MethodInsnNode mi
                        && mi.getOpcode() == INVOKESTATIC
                        && mi.owner.equals("me/copimine/client/PhaseThreeScenery")
                        && mi.name.equals("clock")) {
                        var storeAge = realNext(mi);
                        if (storeAge instanceof VarInsnNode vi && vi.getOpcode() == DSTORE && vi.var == 10) {
                            var keepGoing = new LabelNode();
                            var add = new InsnList();
                            add.add(new VarInsnNode(ALOAD, 1)); // Lease
                            add.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/client/OverloadSceneRenderer$Lease",
                                "frame", "()Lme/copimine/fabric/OverloadSceneFrame;", false));
                            add.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/OverloadSceneFrame",
                                "sceneId", "()J", false));
                            add.add(new VarInsnNode(DLOAD, 10)); // age
                            add.add(new VarInsnNode(DLOAD, 8));  // dt
                            add.add(new VarInsnNode(ILOAD, 7));  // ambient
                            add.add(new MethodInsnNode(INVOKESTATIC, RIFT_VISUALS,
                                "recordOverload", "(JDDZ)F", false));
                            add.add(new LdcInsnNode(0.002f));
                            add.add(new InsnNode(FCMPL));
                            add.add(new JumpInsnNode(IFGT, keepGoing));
                            add.add(new InsnNode(RETURN));
                            add.add(keepGoing);
                            // Locals at dstore 10: [ctx, lease, mc, vec3, P, double(5-6), int(7), double(8-9), double(10-11)]
                            add.add(new FrameNode(F_SAME, 0, null, 0, null));
                            m.instructions.insert(storeAge, add);
                            reg0Matches++;
                        }
                    }
                }
            } else if (m.name.equals("lambda$register$1")) {
                // Wrap the Sink right before PhaseThreeScenery.emit(...).
                for (var insn : m.instructions.toArray()) {
                    if (insn instanceof MethodInsnNode mi
                        && mi.getOpcode() == INVOKESTATIC
                        && mi.owner.equals("me/copimine/client/PhaseThreeScenery")
                        && mi.name.equals("emit")) {
                        var wrap = new InsnList();
                        wrap.add(new VarInsnNode(ALOAD, 0)); // Lease
                        wrap.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/client/OverloadSceneRenderer$Lease",
                            "frame", "()Lme/copimine/fabric/OverloadSceneFrame;", false));
                        wrap.add(new MethodInsnNode(INVOKEVIRTUAL, "me/copimine/fabric/OverloadSceneFrame",
                            "sceneId", "()J", false));
                        wrap.add(new VarInsnNode(DLOAD, 1)); // age
                        wrap.add(new VarInsnNode(ILOAD, 3)); // ambient
                        wrap.add(new MethodInsnNode(INVOKESTATIC, RIFT_VISUALS,
                            "wrapOverloadSink",
                            "(Lme/copimine/client/OverloadSceneMeshes$Sink;JDZ)Lme/copimine/client/OverloadSceneMeshes$Sink;",
                            false));
                        m.instructions.insertBefore(mi, wrap);
                        reg1Matches++;
                    }
                }
            }
        }
        assertOne("OverloadSceneRenderer.lambda$register$0 recordOverload", reg0Matches);
        assertOne("OverloadSceneRenderer.lambda$register$1 wrapOverloadSink", reg1Matches);
        return "fade=RiftVisuals(recordOverload+wrapOverloadSink)";
    }

    private static String patchSealArenaPresentation(ClassNode cls) {
        int startCueMatches = 0;
        int soundHookMatches = 0;
        int volHookMatches = 0;
        int pitchHookMatches = 0;
        String effects = "me/copimine/fabric/event/RiftEffects";

        for (var m : cls.methods) {
            if (m.name.equals("startVictory")) {
                // Clear lastCue before tick-0 advanceVictory(w, 0, viewers) so Cue.FALL plays on start.
                for (var insn : m.instructions.toArray()) {
                    if (insn instanceof FieldInsnNode fi
                        && fi.getOpcode() == GETSTATIC
                        && fi.owner.equals(CUE)
                        && fi.name.equals("FALL")) {
                        var next = realNext(fi);
                        if (next instanceof FieldInsnNode put
                            && put.getOpcode() == PUTFIELD
                            && put.name.equals("lastCue")) {
                            m.instructions.set(fi, new InsnNode(ACONST_NULL));
                            startCueMatches++;
                        }
                    }
                }
            } else if (m.name.equals("advanceVictory")) {
                // Zero branches, zero new locals, zero frame changes: delegate Cue -> (sound, vol, pitch) to RiftEffects.
                for (var insn : m.instructions.toArray()) {
                    if (insn instanceof VarInsnNode vi && vi.getOpcode() == ASTORE && vi.var == 11) {
                        var next = realNext(vi);
                        if (next instanceof VarInsnNode n2 && n2.getOpcode() == ALOAD && n2.var == 11) {
                            var hook = new InsnList();
                            hook.add(new VarInsnNode(ALOAD, 4));
                            hook.add(new InsnNode(SWAP));
                            hook.add(new MethodInsnNode(INVOKESTATIC, effects, "victorySound",
                                "(Ljava/lang/Object;" + SOUND_EVENT_DESC + ")" + SOUND_EVENT_DESC, false));
                            m.instructions.insertBefore(vi, hook);
                            soundHookMatches++;
                        }
                    } else if (insn instanceof LdcInsnNode ldc && Float.valueOf(0.85f).equals(ldc.cst)) {
                        var hook = new InsnList();
                        hook.add(new VarInsnNode(ALOAD, 4));
                        hook.add(new InsnNode(SWAP));
                        hook.add(new MethodInsnNode(INVOKESTATIC, effects, "victoryVolume",
                            "(Ljava/lang/Object;F)F", false));
                        m.instructions.insert(ldc, hook);
                        volHookMatches++;
                    } else if (insn instanceof LdcInsnNode ldc && Float.valueOf(0.83f).equals(ldc.cst)) {
                        var hook = new InsnList();
                        hook.add(new VarInsnNode(ALOAD, 4));
                        hook.add(new InsnNode(SWAP));
                        hook.add(new MethodInsnNode(INVOKESTATIC, effects, "victoryPitch",
                            "(Ljava/lang/Object;F)F", false));
                        m.instructions.insert(ldc, hook);
                        pitchHookMatches++;
                    }
                }
            }
        }
        assertOne("SealArenaPresentation.startVictory lastCue=null", startCueMatches);
        assertOne("SealArenaPresentation.advanceVictory victorySound", soundHookMatches);
        assertOne("SealArenaPresentation.advanceVictory victoryVolume", volHookMatches);
        assertOne("SealArenaPresentation.advanceVictory victoryPitch", pitchHookMatches);
        return "audioHooks=RiftEffects(FALL+SETTLE+CLOSE) startLastCue=null";
    }

    private static LabelNode labelBefore(AbstractInsnNode target) {
        var prev = target.getPrevious();
        while (prev != null) {
            if (prev instanceof LabelNode ln) return ln;
            if (prev.getOpcode() >= 0) break;
            prev = prev.getPrevious();
        }
        var ln = new LabelNode();
        throw new AssertionError("Expected existing LabelNode before " + target);
    }

    private static void assertOne(String label, int count) {
        if (count != 1) {
            throw new AssertionError("Expected exact match count == 1 for " + label + ", got " + count);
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
}
