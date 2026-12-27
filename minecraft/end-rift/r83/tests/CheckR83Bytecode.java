import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

public final class CheckR83Bytecode {
    public static void main(String[] args) throws Exception {
        int methods = 0;
        var targets = new TreeSet<>(Files.readAllLines(Path.of("release83/overlay.txt")));
        try (var z = new ZipFile("CopiMine-R83.jar")) {
            for (String n : targets) {
                var entry = z.getEntry(n);
                if (entry == null) throw new AssertionError("missing " + n);
                var c = new ClassNode();
                new ClassReader(z.getInputStream(entry)).accept(c, ClassReader.EXPAND_FRAMES);
                for (MethodNode m : c.methods) {
                    if ((m.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) continue;
                    try {
                        new Analyzer<>(new BasicVerifier()).analyze(c.name, m);
                        var v = new SimpleVerifier(Type.getObjectType(c.name), Type.getObjectType(c.superName),
                            c.interfaces.stream().map(Type::getObjectType).toList(), (c.access & Opcodes.ACC_INTERFACE) != 0);
                        v.setClassLoader(CheckR83Bytecode.class.getClassLoader());
                        new Analyzer<>(v).analyze(c.name, m);
                        methods++;
                    } catch (Throwable ex) {
                        throw new AssertionError(n + " " + m.name + m.desc, ex);
                    }
                }
                Class.forName(c.name.replace('/', '.'), false, CheckR83Bytecode.class.getClassLoader()).getDeclaredMethods();
            }
        }
        System.out.println("R83_ASM PASS classes=" + targets.size() + " methods=" + methods + " clientLaunched=false");
    }
}
