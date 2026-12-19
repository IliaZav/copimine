import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

public class CameraClockPatch implements Opcodes {
    private static String owner = "net/minecraft/client/renderer/state/level/LevelRenderState";
    private static boolean field(AbstractInsnNode insn, String name, String desc) {
        return insn instanceof FieldInsnNode f && f.getOpcode()==GETFIELD && f.owner.equals(owner) && f.name.equals(name) && f.desc.equals(desc);
    }
    private static byte[] patch(byte[] original) {
        var node = new ClassNode();
        new ClassReader(original).accept(node, 0);
        int fixes = 0;
        for (var method: node.methods) for (var insn: method.instructions.toArray()) {
            if (!field(insn, "gameTime", "J")) continue;
            var integerToFloat = insn.getNext();
            var loadAgain = integerToFloat.getNext();
            var partial = loadAgain.getNext();
            var add = partial.getNext();
            var cast = add.getNext();
            if (!(integerToFloat.getOpcode()==L2F && loadAgain.getOpcode()==ALOAD
                    && field(partial, "worldPartialTicks", "F") && add.getOpcode()==FADD && cast.getOpcode()==F2D)) continue;
            method.instructions.set(integerToFloat, new InsnNode(L2D));
            method.instructions.insert(partial, new InsnNode(F2D));
            method.instructions.set(add, new InsnNode(DADD));
            method.instructions.remove(cast);
            fixes++;
        }
        if (fixes!=1) throw new IllegalStateException(node.name + ": expected exactly one original lossy clock, got " + fixes);
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }
    public static void main(String[] args) throws Exception {
        try (var release = new ZipFile(args[0])) {
            for (var name: new String[]{"WaveThreePortalRenderer","WaveFourObeliskRenderer"}) {
                var key = "me/copimine/client/"+name+".class";
                byte[] original;
                try (var in = release.getInputStream(release.getEntry(key))) { original = in.readAllBytes(); }
                var output = Path.of(args[1]).resolve(key);
                Files.createDirectories(output.getParent());
                Files.write(output, patch(original));
                System.out.println("WAVE_CAMERA_DOUBLE_CLOCK " + name);
            }
        }
        long tick = (1L<<26)+1;
        double broken=(float)tick + .5f, corrected=(double)tick + .5f;
        if (broken==corrected || corrected-tick!=.5d) throw new AssertionError("lifetime precision regression fixture");
        System.out.println("LONG_CLOCK_FIXTURE_PASS old="+broken+" new="+corrected+" fraction="+(corrected-tick));
    }
}
