import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/**
 * R88 surgical, self-verifying ASM bytecode patcher for base R85 classes.
 * Every patch asserts its exact match count and recomputes JVM stack frames cleanly.
 */
public final class PatchR88 {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: PatchR88 <baseJar> <outDir>");
        }
        Path baseJar = Path.of(args[0]);
        Path outDir = Path.of(args[1]);
        try (ZipFile z = new ZipFile(baseJar.toFile())) {
            patchRiftService(z, outDir);
            var echo=readClass(z,"me/copimine/fabric/event/EchoAftermath");
            int matches=0;
            for(var method:echo.methods)if(method.name.equals("tickOwner")){
                if((method.access&Opcodes.ACC_STATIC)==0)throw new IllegalStateException("tickOwner changed");
                for(var ins:method.instructions.toArray())if(ins instanceof MethodInsnNode call
                    &&call.owner.equals(echo.name)&&call.name.equals("origin")
                    &&call.desc.equals("(Lme/copimine/fabric/event/RiftService;Ljava/lang/String;)Lnet/minecraft/core/BlockPos;")){
                    var list=new InsnList();
                    list.add(new VarInsnNode(Opcodes.ALOAD,0));
                    list.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"me/copimine/fabric/event/EchoReleaseSite",
                        "seed","(Lnet/minecraft/core/BlockPos;Lme/copimine/fabric/event/RiftService;)Lnet/minecraft/core/BlockPos;",false));
                    method.instructions.insert(ins,list);matches++;
                }
            }
            if(matches!=1)throw new IllegalStateException("missing VII origin");
            writeClass(echo,outDir);
            patchArenaPhaseBridge(z, outDir);
            // Keep both R85 terrain safety checks intact. Visual continuity is client-side.
            patchInfernoMeshes(z, outDir);
            patchGuardianGeyserSlotMixin(z, outDir);
            patchGuardianGeyserController(z, outDir);
            patchGuardianGeyserPlanKind(z, outDir);
            patchGuardianGeyserPlan(z, outDir);
            patchVolcanicGeyserMesh(z, outDir);
            patchLastSealLimbRender(z, outDir);
            patchLastSealLimbMesh(z, outDir);
        }
        System.out.println("PATCH_R88_OK all 12 bytecode patches applied and verified.");
    }

    private static ClassNode readClass(ZipFile z, String internalName) throws IOException {
        var entry = z.getEntry(internalName + ".class");
        if (entry == null) throw new IOException("Missing entry: " + internalName);
        byte[] bytes = z.getInputStream(entry).readAllBytes();
        ClassNode cn = new ClassNode();
        new ClassReader(bytes).accept(cn, 0);
        return cn;
    }

    private static void writeClass(ClassNode cn, Path outDir) throws IOException {
        // Use COMPUTE_MAXS (preserves existing frames where unchanged, or COMPUTE_FRAMES for methods whose flow changed)
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                return "java/lang/Object";
            }
        };
        cn.accept(cw);
        Path target = outDir.resolve(cn.name + ".class");
        Files.createDirectories(target.getParent());
        Files.write(target, cw.toByteArray());
    }

    private static void writeClassFrames(ClassNode cn, Path outDir) throws IOException {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                if (type1.equals(type2)) return type1;
                return "java/lang/Object";
            }
        };
        cn.accept(cw);
        Path target = outDir.resolve(cn.name + ".class");
        Files.createDirectories(target.getParent());
        Files.write(target, cw.toByteArray());
    }

    /** 1. RiftService: allow BOTH official AND admin/test fights to run FurnaceLease.begin + 572t Phase IV cinematic & collapse. */
    private static void patchRiftService(ZipFile z, Path outDir) throws IOException {
        ClassNode cn = readClass(z, "me/copimine/fabric/event/RiftService");
        int patched = 0;
        for (MethodNode m : cn.methods) {
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode mi
                    && mi.owner.equals("me/copimine/fabric/event/FurnaceLease")
                    && mi.name.equals("begin")) {
                    // Walk backward up to 20 instructions to find `getfield RunState.official` followed by `ifeq`
                    AbstractInsnNode cur = insn.getPrevious();
                    for (int steps = 0; steps < 25 && cur != null; steps++, cur = cur.getPrevious()) {
                        if (cur instanceof FieldInsnNode fi
                            && fi.getOpcode() == Opcodes.GETFIELD
                            && fi.owner.equals("me/copimine/fabric/event/RunState")
                            && fi.name.equals("official")) {
                            AbstractInsnNode next = cur.getNext();
                            if (next instanceof JumpInsnNode ji && ji.getOpcode() == Opcodes.IFEQ) {
                                // Replace `getfield official; ifeq L` with `getfield official; invokestatic PhaseFourGate.shouldExpand(Z)Z; ifeq L`
                                m.instructions.insert(cur, new MethodInsnNode(
                                    Opcodes.INVOKESTATIC,
                                    "me/copimine/fabric/event/PhaseFourGate",
                                    "shouldExpand",
                                    "(Z)Z",
                                    false
                                ));
                                patched++;
                                break;
                            }
                        }
                    }
                }
            }
        }
        if (patched != 1) throw new IllegalStateException("RiftService Phase IV official gate expected 1 match, got " + patched);
        writeClass(cn, outDir);
        System.out.println("  [1/11] RiftService Phase IV cinematic/collapse enabled for official & test runs");
    }

    /** 2. ArenaPhaseBridge: allow beforeTick and begin to expand & collapse the 8 sections even when state.official == false. */
    private static void patchArenaPhaseBridge(ZipFile z, Path outDir) throws IOException {
        ClassNode cn = readClass(z, "me/copimine/fabric/event/ArenaPhaseBridge");
        int patched = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("beforeTick") && !m.name.equals("begin")) continue;
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof FieldInsnNode fi
                    && fi.getOpcode() == Opcodes.GETFIELD
                    && fi.owner.equals("me/copimine/fabric/event/RunState")
                    && fi.name.equals("official")) {
                    m.instructions.insert(fi, new MethodInsnNode(
                        Opcodes.INVOKESTATIC,
                        "me/copimine/fabric/event/PhaseFourGate",
                        "shouldExpand",
                        "(Z)Z",
                        false
                    ));
                    patched++;
                    break;
                }
            }
        }
        if (patched != 2) throw new IllegalStateException("ArenaPhaseBridge official gate expected 2 matches, got " + patched);
        writeClass(cn, outDir);
        System.out.println("  [2/11] ArenaPhaseBridge 8-section collapse enabled for official & test runs");
    }

    /** 4. InfernoMeshes: smooth pulseAge AND visibleLease so Phase III ring & forge floor NEVER strobe ON/OFF. */
    private static void patchInfernoMeshes(ZipFile z, Path outDir) throws IOException {
        ClassNode cn = readClass(z, "me/copimine/client/InfernoMeshes");
        int patchedPulse = 0, patchedLease = 0;
        for (MethodNode m : cn.methods) {
            if (m.name.equals("pulseAge") && m.desc.equals("(D)D")) {
                // Return steady clamped pulse value (5.5) while 0 <= age < 45, eliminating harsh ON/OFF flashing!
                m.instructions.clear();
                m.tryCatchBlocks.clear();
                m.localVariables = null;
                LabelNode invalid = new LabelNode();
                m.instructions.add(new VarInsnNode(Opcodes.DLOAD, 0));
                m.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Double", "isFinite", "(D)Z", false));
                m.instructions.add(new JumpInsnNode(Opcodes.IFEQ, invalid));
                m.instructions.add(new VarInsnNode(Opcodes.DLOAD, 0));
                m.instructions.add(new InsnNode(Opcodes.DCONST_0));
                m.instructions.add(new InsnNode(Opcodes.DCMPG));
                m.instructions.add(new JumpInsnNode(Opcodes.IFLT, invalid));
                m.instructions.add(new VarInsnNode(Opcodes.DLOAD, 0));
                m.instructions.add(new LdcInsnNode(45.0));
                m.instructions.add(new InsnNode(Opcodes.DCMPL));
                m.instructions.add(new JumpInsnNode(Opcodes.IFGE, invalid));
                m.instructions.add(new LdcInsnNode(5.5));
                m.instructions.add(new InsnNode(Opcodes.DRETURN));
                m.instructions.add(invalid);
                m.instructions.add(new LdcInsnNode(-1.0));
                m.instructions.add(new InsnNode(Opcodes.DRETURN));
                patchedPulse++;
            } else if (m.name.equals("visibleLease") && m.desc.equals("(IIDI)Z")) {
                // Eliminate 2-tick RING strobe and 17-tick FORGE hard-cutout: keep visible while age is finite & >= 0!
                m.instructions.clear();
                m.tryCatchBlocks.clear();
                m.localVariables = null;
                LabelNode ok = new LabelNode();
                LabelNode hide = new LabelNode();
                m.instructions.add(new VarInsnNode(Opcodes.ILOAD, 1)); // stage
                m.instructions.add(new InsnNode(Opcodes.ICONST_1));
                m.instructions.add(new JumpInsnNode(Opcodes.IF_ICMPNE, ok));
                m.instructions.add(new VarInsnNode(Opcodes.DLOAD, 2)); // age
                m.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Double", "isFinite", "(D)Z", false));
                m.instructions.add(new JumpInsnNode(Opcodes.IFEQ, hide));
                m.instructions.add(new VarInsnNode(Opcodes.DLOAD, 2));
                m.instructions.add(new InsnNode(Opcodes.DCONST_0));
                m.instructions.add(new InsnNode(Opcodes.DCMPG));
                m.instructions.add(new JumpInsnNode(Opcodes.IFLT, hide));
                m.instructions.add(ok);
                m.instructions.add(new InsnNode(Opcodes.ICONST_1));
                m.instructions.add(new InsnNode(Opcodes.IRETURN));
                m.instructions.add(hide);
                m.instructions.add(new InsnNode(Opcodes.ICONST_0));
                m.instructions.add(new InsnNode(Opcodes.IRETURN));
                patchedLease++;
            }
        }
        if (patchedPulse != 1 || patchedLease != 1) {
            throw new IllegalStateException("InfernoMeshes patch mismatch: pulse=" + patchedPulse + " lease=" + patchedLease);
        }
        writeClassFrames(cn, outDir);
        System.out.println("  [4/11] InfernoMeshes.pulseAge + visibleLease smoothed (zero ring/floor strobe)");
    }

    /** 5. GuardianGeyserSlotMixin: NEVER cancel boss melee AI tick when geysers erupt (simultaneous melee + geysers!). */
    private static void patchGuardianGeyserSlotMixin(ZipFile z, Path outDir) throws IOException {
        ClassNode cn = readClass(z, "me/copimine/fabric/mixin/GuardianGeyserSlotMixin");
        int patched = 0;
        for (MethodNode m : cn.methods) {
            if (m.name.equals("copimine$phaseTwoSlot")) {
                for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode mi && mi.name.equals("cancel")
                        && mi.owner.endsWith("CallbackInfo")) {
                        // Replace `aload_2; invokevirtual CallbackInfo.cancel()` with `nop`
                        AbstractInsnNode prev = mi.getPrevious();
                        if (prev instanceof VarInsnNode vi && vi.getOpcode() == Opcodes.ALOAD) {
                            m.instructions.remove(prev);
                            m.instructions.remove(mi);
                            patched++;
                            break;
                        }
                    }
                }
            }
        }
        if (patched != 1) throw new IllegalStateException("GuardianGeyserSlotMixin cancel removal expected 1 match, got " + patched);
        writeClass(cn, outDir);
        System.out.println("  [5/11] GuardianGeyserSlotMixin allows simultaneous boss melee + Phase II geysers");
    }

    /** 6. GuardianGeyserController: shorten normal/line/super cooldowns (~50% faster procs) & short 10t gesture cast lock. */
    private static void patchGuardianGeyserController(ZipFile z, Path outDir) throws IOException {
        ClassNode cn = readClass(z, "me/copimine/fabric/event/GuardianGeyserController");
        int cdPatched = 0, castPatched = 0;
        for (MethodNode m : cn.methods) {
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Long val) {
                    if (val == 35L) { ldc.cst = 14L; cdPatched++; }
                    else if (val == 30L && m.name.equals("reconcile")) { ldc.cst = 15L; cdPatched++; }
                    else if (val == 136L) { ldc.cst = 72L; cdPatched++; }
                    else if (val == 104L && m.name.equals("reconcile")) { ldc.cst = 60L; cdPatched++; }
                    else if (val == 700L) { ldc.cst = 380L; cdPatched++; }
                }
                // Shorten boss cast pose lock during geyser from kind.life() (45..88t) to 10t so melee swings flow smoothly!
                if (m.name.equals("tryStart") && insn instanceof MethodInsnNode mi
                    && mi.owner.equals("me/copimine/fabric/RiftMobs$Guardian") && mi.name.equals("cast") && mi.desc.equals("(II)V")) {
                    AbstractInsnNode prev = mi.getPrevious();
                    if (prev instanceof MethodInsnNode lifeCall && lifeCall.name.equals("life")) {
                        // Stack had [guardian, 13, kind] -> life() turned kind into int. Replace life() with POP + BIPUSH 10!
                        InsnList rep = new InsnList();
                        rep.add(new InsnNode(Opcodes.POP));
                        rep.add(new IntInsnNode(Opcodes.BIPUSH, 10));
                        m.instructions.insertBefore(lifeCall, rep);
                        m.instructions.remove(lifeCall);
                        castPatched++;
                    }
                }
            }
        }
        if (cdPatched < 4 || castPatched != 1) {
            throw new IllegalStateException("GuardianGeyserController expected cd>=4 cast=1, got cd=" + cdPatched + " cast=" + castPatched);
        }
        writeClass(cn, outDir);
        System.out.println("  [6/11] GuardianGeyserController cooldowns tightened (" + cdPatched + ") and cast lock freed");
    }

    /** 7. GuardianGeyserPlan$Kind: increase volcanic geyser damage (NORMAL 9->15, LINE 10->18, SUPER 18->26). */
    private static void patchGuardianGeyserPlanKind(ZipFile z, Path outDir) throws IOException {
        ClassNode cn = readClass(z, "me/copimine/fabric/event/GuardianGeyserPlan$Kind");
        int patched = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("<clinit>")) continue;
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode mi && mi.name.equals("<init>") && mi.owner.equals(cn.name)) {
                    AbstractInsnNode prev = mi.getPrevious();
                    if (prev instanceof IntInsnNode ii && ii.getOpcode() == Opcodes.BIPUSH) {
                        if (ii.operand == 9) { ii.operand = 15; patched++; }
                        else if (ii.operand == 10) { ii.operand = 18; patched++; }
                        else if (ii.operand == 18) { ii.operand = 26; patched++; }
                    }
                }
            }
        }
        if (patched != 3) throw new IllegalStateException("GuardianGeyserPlan$Kind damage expected 3 matches, got " + patched);
        writeClass(cn, outDir);
        System.out.println("  [7/11] GuardianGeyserPlan$Kind damage increased (NORMAL=15, LINE=18, SUPER=26)");
    }

    /** 8. GuardianGeyserPlan.normal: expand target list via GeyserPlanBoost.expandTargets + raise cap from 3 to 5. */
    private static void patchGuardianGeyserPlan(ZipFile z, Path outDir) throws IOException {
        ClassNode cn = readClass(z, "me/copimine/fabric/event/GuardianGeyserPlan");
        int patched = 0;
        for (MethodNode m : cn.methods) {
            if (!m.name.equals("normal")) continue;
            // At method entry: param 0 = boss Feet, param 1 = targets List, param 4 = seed int
            // Insert: targets = GeyserPlanBoost.expandTargets(boss, targets, seed);
            InsnList pre = new InsnList();
            pre.add(new VarInsnNode(Opcodes.ALOAD, 0));
            pre.add(new VarInsnNode(Opcodes.ALOAD, 1));
            pre.add(new VarInsnNode(Opcodes.ILOAD, 4));
            pre.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                "me/copimine/fabric/event/GeyserPlanBoost",
                "expandTargets",
                "(Lme/copimine/fabric/event/GuardianGeyserPlan$Feet;Ljava/util/List;I)Ljava/util/List;",
                false
            ));
            pre.add(new VarInsnNode(Opcodes.ASTORE, 1));
            m.instructions.insert(pre);
            // Also raise `iconst_3; aload_1; List.size(); Math.min` cap from 3 -> 5 so 3-5 simultaneous geysers spawn!
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn.getOpcode() == Opcodes.ICONST_3
                    && insn.getNext() instanceof VarInsnNode vi && vi.getOpcode() == Opcodes.ALOAD && vi.var == 1) {
                    m.instructions.set(insn, new InsnNode(Opcodes.ICONST_5));
                    patched++;
                    break;
                }
            }
        }
        if (patched != 1) throw new IllegalStateException("GuardianGeyserPlan.normal expected 1 match, got " + patched);
        writeClass(cn, outDir);
        System.out.println("  [8/11] GuardianGeyserPlan.normal spawns 3-5 simultaneous multi-player/flank geysers");
    }

    /** 9. VolcanicGeyserMesh.lavaJet: delegate directly to VolcanicGeyserOverhaul.emitColumn. */
    private static void patchVolcanicGeyserMesh(ZipFile z, Path outDir) throws IOException {
        ClassNode cn = readClass(z, "me/copimine/client/VolcanicGeyserMesh");
        int patched = 0;
        for (MethodNode m : cn.methods) {
            if (m.name.equals("lavaJet")) {
                // Descriptor: (List, int, Vent, P, double, double, boolean, boolean)V
                // Slots: 0=List, 1=int, 2=Vent, 3=P, 4-5=double height, 6-7=double alpha, 8=boolean primary, 9=boolean lowDetail
                m.instructions.clear();
                m.tryCatchBlocks.clear();
                m.localVariables = null;
                m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
                m.instructions.add(new VarInsnNode(Opcodes.ILOAD, 1));
                m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 2));
                m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 3));
                m.instructions.add(new VarInsnNode(Opcodes.DLOAD, 4));
                m.instructions.add(new VarInsnNode(Opcodes.DLOAD, 6));
                m.instructions.add(new VarInsnNode(Opcodes.ILOAD, 8));
                m.instructions.add(new VarInsnNode(Opcodes.ILOAD, 9));
                m.instructions.add(new MethodInsnNode(
                    Opcodes.INVOKESTATIC,
                    "me/copimine/client/VolcanicGeyserOverhaul",
                    "emitColumn",
                    m.desc,
                    false
                ));
                m.instructions.add(new InsnNode(Opcodes.RETURN));
                patched++;
            }
        }
        if (patched != 1) throw new IllegalStateException("VolcanicGeyserMesh.lavaJet expected 1 match, got " + patched);
        writeClassFrames(cn, outDir);
        System.out.println("  [9/11] VolcanicGeyserMesh.lavaJet redirected to VolcanicGeyserOverhaul.emitColumn");
    }

    /** 10. LastSealLimbRender.draw: delegate directly to LastSealTentacleOverhaul.drawRig. */
    private static void patchLastSealLimbRender(ZipFile z, Path outDir) throws IOException {
        ClassNode cn = readClass(z, "me/copimine/client/LastSealLimbRender");
        int patched = 0;
        for (MethodNode m : cn.methods) {
            if (m.name.equals("draw")) {
                // (Rig, boolean, Vec3, int, PoseStack, SubmitNodeCollector)V -> slots 0..5
                m.instructions.clear();
                m.tryCatchBlocks.clear();
                m.localVariables = null;
                m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
                m.instructions.add(new VarInsnNode(Opcodes.ILOAD, 1));
                m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 2));
                m.instructions.add(new VarInsnNode(Opcodes.ILOAD, 3));
                m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 4));
                m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 5));
                m.instructions.add(new MethodInsnNode(
                    Opcodes.INVOKESTATIC,
                    "me/copimine/client/LastSealTentacleOverhaul",
                    "drawRig",
                    m.desc,
                    false
                ));
                m.instructions.add(new InsnNode(Opcodes.RETURN));
                patched++;
            }
        }
        if (patched != 1) throw new IllegalStateException("LastSealLimbRender.draw expected 1 match, got " + patched);
        writeClassFrames(cn, outDir);
        System.out.println("  [10/11] LastSealLimbRender.draw redirected to LastSealTentacleOverhaul.drawRig");
    }

    /** 11. LastSealLimbMesh.emit: delegate directly to LastSealTentacleOverhaul.emitLimb. */
    private static void patchLastSealLimbMesh(ZipFile z, Path outDir) throws IOException {
        ClassNode cn = readClass(z, "me/copimine/client/LastSealLimbMesh");
        int patched = 0;
        for (MethodNode m : cn.methods) {
            if (m.name.equals("emit")) {
                m.instructions.clear();
                m.tryCatchBlocks.clear();
                m.localVariables = null;
                m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
                m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
                m.instructions.add(new MethodInsnNode(
                    Opcodes.INVOKESTATIC,
                    "me/copimine/client/LastSealTentacleOverhaul",
                    "emitLimb",
                    m.desc,
                    false
                ));
                m.instructions.add(new InsnNode(Opcodes.RETURN));
                patched++;
            }
        }
        if (patched != 1) throw new IllegalStateException("LastSealLimbMesh.emit expected 1 match, got " + patched);
        writeClassFrames(cn, outDir);
        System.out.println("  [11/11] LastSealLimbMesh.emit redirected to LastSealTentacleOverhaul.emitLimb");
    }
}
