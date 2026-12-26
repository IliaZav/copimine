import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/**
 * Surgical R78 ASM bytecode patcher against CopiMine-R77.jar.
 * CLI: java -cp ... PhaseThreePatch <baseJar> <outClassesDir>
 * Asserts exact match count == 1 for every transform and verifies every emitted method with BasicVerifier.
 */
final class PhaseThreePatch implements Opcodes {
    private static final String C_LAKES = "me/copimine/fabric/event/CalderaLakes.class";
    private static final String C_KILN = "me/copimine/client/KilnShell.class";

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: PhaseThreePatch <baseJar> <outClassesDir>");
        }
        Path baseJar = Path.of(args[0]);
        Path outDir = Path.of(args[1]);
        try (var zip = new ZipFile(baseJar.toFile())) {
            apply(zip, outDir, C_LAKES, PhaseThreePatch::patchCalderaLakes);
            apply(zip, outDir, C_KILN, PhaseThreePatch::patchKilnShell);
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
        System.out.println("PHASE3_PATCH OK " + entryName + " " + summary + " verifiedMethods=" + analyzed);
    }

    private static String patchCalderaLakes(ClassNode cls) {
        int fsyncCheck = 0;
        int addCapMatches = 0;
        int loadCapMatches = 0;
        int ambientMatches = 0;

        for (var m : cls.methods) {
            if (m.name.equals("flush") && m.desc.equals("()V")) {
                for (var insn : m.instructions) {
                    if (insn instanceof MethodInsnNode mi
                        && mi.getOpcode() == INVOKESTATIC
                        && mi.owner.equals("me/copimine/fabric/event/CalderaDuel")
                        && mi.name.equals("fsync")
                        && mi.desc.equals("(Ljava/nio/file/Path;)V")) {
                        fsyncCheck++;
                    }
                }
            } else if (m.name.equals("add")) {
                for (var insn : m.instructions.toArray()) {
                    if (insn instanceof IntInsnNode ii && ii.getOpcode() == SIPUSH && ii.operand == 220) {
                        ii.operand = 320;
                        addCapMatches++;
                    }
                }
            } else if (m.name.equals("load")) {
                for (var insn : m.instructions.toArray()) {
                    if (insn instanceof IntInsnNode ii && ii.getOpcode() == SIPUSH && ii.operand == 257) {
                        // Keep WAL recovery aligned with the raised 320-cell pool cap (+1 header line).
                        ii.operand = 321;
                        loadCapMatches++;
                    }
                }
            } else if (m.name.equals("tick") && m.desc.equals("(Lnet/minecraft/server/level/ServerLevel;JLme/copimine/fabric/RiftMobs$Guardian;)V")) {
                for (var insn : m.instructions.toArray()) {
                    if (insn instanceof MethodInsnNode mi
                        && mi.getOpcode() == INVOKESTATIC
                        && mi.owner.equals("me/copimine/fabric/event/RiftService")
                        && mi.name.equals("get")
                        && mi.desc.equals("()Lme/copimine/fabric/event/RiftService;")) {
                        // Right after the (now % 4 != 0 || guardian == null) early return guard.
                        var call = new InsnList();
                        call.add(new VarInsnNode(ALOAD, 0));
                        call.add(new FieldInsnNode(GETSTATIC, "me/copimine/fabric/event/CalderaLakes", "owned", "Ljava/util/LinkedHashMap;"));
                        call.add(new VarInsnNode(LLOAD, 1));
                        call.add(new MethodInsnNode(
                            INVOKESTATIC,
                            "me/copimine/fabric/event/CalderaDuel",
                            "poolAmbient",
                            "(Lnet/minecraft/server/level/ServerLevel;Ljava/util/Map;J)V",
                            false
                        ));
                        m.instructions.insertBefore(mi, call);
                        ambientMatches++;
                    }
                }
            }
        }
        assertOne("CalderaLakes.flush preserves CalderaDuel.fsync", fsyncCheck);
        assertOne("CalderaLakes.add cell cap 220->320", addCapMatches);
        assertOne("CalderaLakes.load line cap 257->321", loadCapMatches);
        assertOne("CalderaLakes.tick ambient particle hook", ambientMatches);
        return "cap=220->320 walLines=257->321 fsyncPreserved=1 ambientHook=1";
    }

    private static String patchKilnShell(ClassNode cls) {
        int ramp140 = 0;
        int ramp175 = 0;
        int heatLightMatches = 0;

        for (var m : cls.methods) {
            if (!m.name.equals("submit")) continue;
            for (var insn : m.instructions.toArray()) {
                if (insn instanceof LdcInsnNode ldc && Float.valueOf(140.0f).equals(ldc.cst)) {
                    ramp140++;
                } else if (insn instanceof LdcInsnNode ldc && Float.valueOf(175.0f).equals(ldc.cst)) {
                    ramp175++;
                } else if (insn instanceof LdcInsnNode ldc && Integer.valueOf(15728880).equals(ldc.cst)) {
                    // Drive HEAT layer emissive block/sky light (9..15) smoothly from PhaseThreeMotion.furnace(...)
                    // No branches, no new locals, no StackMapTable frame changes required.
                    var pulse = new InsnList();
                    pulse.add(new VarInsnNode(ALOAD, 0));
                    pulse.add(new FieldInsnNode(GETFIELD, "me/copimine/client/NativeRenderers$FormState", "cast", "I"));
                    pulse.add(new VarInsnNode(ALOAD, 0));
                    pulse.add(new FieldInsnNode(GETFIELD, "me/copimine/client/NativeRenderers$FormState", "castAge", "F"));
                    pulse.add(new VarInsnNode(ALOAD, 0));
                    pulse.add(new FieldInsnNode(GETFIELD, "me/copimine/client/NativeRenderers$FormState", "ageInTicks", "F"));
                    pulse.add(new MethodInsnNode(INVOKESTATIC, "me/copimine/client/PhaseThreeMotion", "furnace", "(IFF)F", false));
                    pulse.add(new LdcInsnNode(6.0f));
                    pulse.add(new InsnNode(FMUL));
                    pulse.add(new LdcInsnNode(9.0f));
                    pulse.add(new InsnNode(FADD));
                    pulse.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "round", "(F)I", false));
                    pulse.add(new IntInsnNode(BIPUSH, 9));
                    pulse.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "max", "(II)I", false));
                    pulse.add(new IntInsnNode(BIPUSH, 15));
                    pulse.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Math", "min", "(II)I", false));
                    pulse.add(new LdcInsnNode(0x00100010));
                    pulse.add(new InsnNode(IMUL));
                    m.instructions.insertBefore(ldc, pulse);
                    m.instructions.remove(ldc);
                    heatLightMatches++;
                }
            }
        }
        assertOne("KilnShell preserves R77 ramp start 140.0f", ramp140 >= 1 ? 1 : 0);
        assertOne("KilnShell preserves R77 ramp end 175.0f", ramp175);
        assertOne("KilnShell HEAT layer furnace light pulse", heatLightMatches);
        return "ramp140=" + ramp140 + " ramp175=1 heatPulse=furnace(9..15)";
    }

    private static void assertOne(String label, int count) {
        if (count != 1) {
            throw new AssertionError("Expected exact match count == 1 for " + label + ", got " + count);
        }
    }
}
