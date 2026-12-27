import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/**
 * Repairs the StackMapTable frame bug introduced by R78 AnimaticsPatch (COMPUTE_MAXS)
 * in me/copimine/client/OverloadSceneRenderer.class:
 *   lambda$register$0 had F_SAME at @197 (after dstore 10) and F_APPEND(DOUBLE) at @212,
 *   which causes a real JVM VerifyError: Type top (locals[10]) is not assignable to double.
 * Uses ClassWriter.COMPUTE_FRAMES with a classpath-aware getCommonSuperClass so every frame
 * in OverloadSceneRenderer is emitted cleanly to exact JVM spec.
 */
public final class FixOverloadFrames {
    private static final String ENTRY = "me/copimine/client/OverloadSceneRenderer.class";

    public static void main(String[] args) throws Exception {
        Path baseJar = Path.of(args[0]);
        Path outDir = Path.of(args[1]);
        ClassLoader cl = FixOverloadFrames.class.getClassLoader();

        byte[] raw;
        try (var z = new ZipFile(baseJar.toFile())) {
            raw = z.getInputStream(z.getEntry(ENTRY)).readAllBytes();
        }
        var cr = new ClassReader(raw);
        var cn = new ClassNode();
        cr.accept(cn, ClassReader.SKIP_FRAMES);

        var cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                try {
                    Class<?> c1 = Class.forName(type1.replace('/', '.'), false, cl);
                    Class<?> c2 = Class.forName(type2.replace('/', '.'), false, cl);
                    if (c1.isAssignableFrom(c2)) return type1;
                    if (c2.isAssignableFrom(c1)) return type2;
                    if (c1.isInterface() || c2.isInterface()) return "java/lang/Object";
                    do {
                        c1 = c1.getSuperclass();
                    } while (!c1.isAssignableFrom(c2));
                    return c1.getName().replace('.', '/');
                } catch (Throwable t) {
                    return "java/lang/Object";
                }
            }
        };
        cn.accept(cw);
        byte[] fixed = cw.toByteArray();

        // Double-check with BasicVerifier + SimpleVerifier
        var vn = new ClassNode();
        new ClassReader(fixed).accept(vn, 0);
        for (var m : vn.methods) {
            new Analyzer<>(new BasicVerifier()).analyze(vn.name, m);
            var sv = new SimpleVerifier(
                Type.getObjectType(vn.name),
                Type.getObjectType(vn.superName),
                vn.interfaces.stream().map(Type::getObjectType).toList(),
                (vn.access & Opcodes.ACC_INTERFACE) != 0
            );
            sv.setClassLoader(cl);
            new Analyzer<>(sv).analyze(vn.name, m);
        }

        Path dest = outDir.resolve(ENTRY);
        Files.createDirectories(dest.getParent());
        Files.write(dest, fixed);
        System.out.println("FIXED " + ENTRY + " bytes=" + fixed.length);
    }
}
