import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

// Preserve the exact R72 signed template and wall recovery logic. The journal
// file itself remains forced to disk before the atomic rename on every OS.
class DirectorySyncPatch implements Opcodes {
    public static void main(String[] args) throws Exception {
        var reader = new ClassReader(Files.readAllBytes(Path.of(args[0])));
        var cls = new ClassNode();
        reader.accept(cls, 0);
        boolean furnace=cls.name.equals("me/copimine/fabric/event/FurnaceLease");
        if (!furnace && !cls.name.equals("me/copimine/fabric/event/OwnedSurfaces")) throw new AssertionError();
        int patched = 0;
        for (var m : cls.methods) {
            if (!m.name.equals(furnace ? "sync" : "syncDir")
                || !m.desc.equals(furnace ? "(Ljava/nio/file/Path;)V" : "()V")) continue;
            var run = new LabelNode();
            var b = new InsnList();
            b.add(new FieldInsnNode(GETSTATIC, "java/io/File", "separatorChar", "C"));
            b.add(new IntInsnNode(BIPUSH, 92));
            b.add(new JumpInsnNode(IF_ICMPNE, run));
            b.add(new InsnNode(RETURN));
            b.add(run);
            b.add(new FrameNode(F_SAME, 0, null, 0, null));
            m.instructions.insert(b);
            patched++;
        }
        if (patched != 1) throw new AssertionError();
        var out = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        cls.accept(out);
        Files.write(Path.of(args[1]), out.toByteArray());
    }
}
