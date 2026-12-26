import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/**
 * R79 surgical ASM hook: redirects heated-cauldron clicks in Laboratory.lambda$register$6
 * to BrewLabModule.interceptLegacyClick(...) so brewing is 100% diegetic (zero GUI)
 * while preserving RecipeBook HTTP sync, /cmlab, and all legacy APIs.
 */
final class LabPatch implements Opcodes {
    private static final String C_LAB = "me/copimine/fabric/narcotics/Laboratory.class";

    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Usage: LabPatch <baseJar> <outClassesDir>");
        Path baseJar = Path.of(args[0]);
        Path outDir = Path.of(args[1]);
        try (var zip = new ZipFile(baseJar.toFile())) {
            ZipEntry entry = zip.getEntry(C_LAB);
            if (entry == null) throw new IOException("Missing " + C_LAB);
            byte[] raw;
            try (var in = zip.getInputStream(entry)) { raw = in.readAllBytes(); }

            var reader = new ClassReader(raw);
            var cls = new ClassNode();
            reader.accept(cls, 0);

            int matched = 0;
            for (var m : cls.methods) {
                if (!"lambda$register$6".equals(m.name)) continue;
                // Find the GETSTATIC PlayerMenu$Service.LAB right before PlayerMenu.open(...)
                for (AbstractInsnNode ins = m.instructions.getFirst(); ins != null; ins = ins.getNext()) {
                    if (ins instanceof FieldInsnNode fi
                        && fi.getOpcode() == GETSTATIC
                        && "me/copimine/fabric/PlayerMenu$Service".equals(fi.owner)
                        && "LAB".equals(fi.name)) {
                        // Preceding instruction is ALOAD 5 (ServerPlayer). Insert before ALOAD 5.
                        AbstractInsnNode anchor = ins.getPrevious();
                        if (!(anchor instanceof VarInsnNode vi && vi.getOpcode() == ALOAD && vi.var == 5)) {
                            throw new IllegalStateException("Unexpected instruction before Service.LAB: " + anchor);
                        }
                        var patch = new InsnList();
                        var skip = new LabelNode();
                        patch.add(new VarInsnNode(ALOAD, 5)); // ServerPlayer
                        patch.add(new VarInsnNode(ALOAD, 2)); // Level
                        patch.add(new VarInsnNode(ALOAD, 6)); // BlockPos
                        patch.add(new MethodInsnNode(
                            INVOKESTATIC,
                            "me/copimine/fabric/brew/BrewLabModule",
                            "interceptLegacyClick",
                            "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z",
                            false
                        ));
                        patch.add(new JumpInsnNode(IFEQ, skip));
                        patch.add(new FieldInsnNode(
                            GETSTATIC,
                            "net/minecraft/world/InteractionResult",
                            "SUCCESS",
                            "Lnet/minecraft/world/InteractionResult$Success;"
                        ));
                        patch.add(new InsnNode(ARETURN));
                        patch.add(skip);
                        m.instructions.insertBefore(anchor, patch);
                        matched++;
                        break;
                    }
                }
            }
            if (matched != 1) {
                throw new IllegalStateException("Expected exact 1 hook in Laboratory.lambda$register$6, got " + matched);
            }

            ClassLoader cl = LabPatch.class.getClassLoader();
            var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES) {
                @Override
                protected String getCommonSuperClass(String type1, String type2) {
                    try {
                        Class<?> c1 = Class.forName(type1.replace('/', '.'), false, cl);
                        Class<?> c2 = Class.forName(type2.replace('/', '.'), false, cl);
                        if (c1.isAssignableFrom(c2)) return type1;
                        if (c2.isAssignableFrom(c1)) return type2;
                        if (c1.isInterface() || c2.isInterface()) return "java/lang/Object";
                        do { c1 = c1.getSuperclass(); } while (!c1.isAssignableFrom(c2));
                        return c1.getName().replace('.', '/');
                    } catch (Throwable t) {
                        return "java/lang/Object";
                    }
                }
            };
            cls.accept(writer);
            byte[] patched = writer.toByteArray();

            var verifyNode = new ClassNode();
            new ClassReader(patched).accept(verifyNode, 0);
            Type superType = verifyNode.superName == null ? null : Type.getObjectType(verifyNode.superName);
            List<Type> ifaces = new ArrayList<>();
            for (String iface : verifyNode.interfaces) ifaces.add(Type.getObjectType(iface));
            SimpleVerifier sv = new SimpleVerifier(Type.getObjectType(verifyNode.name), superType, ifaces, false);
            sv.setClassLoader(cl);
            int verified = 0;
            for (var m : verifyNode.methods) {
                new Analyzer<>(new BasicVerifier()).analyze(verifyNode.name, m);
                new Analyzer<>(sv).analyze(verifyNode.name, m);
                verified++;
            }

            Path dest = outDir.resolve(C_LAB);
            Files.createDirectories(dest.getParent());
            Files.write(dest, patched);
            System.out.println("PATCHED " + C_LAB + " hooks=" + matched + " verifiedMethods=" + verified + " (Basic+Simple+Frames)");
        }
    }
}
