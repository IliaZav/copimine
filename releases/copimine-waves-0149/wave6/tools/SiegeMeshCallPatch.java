import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Pinned one-call edit to the current client class, whose Sentinel lane is newer than its checked-in source. */
public final class SiegeMeshCallPatch {
    static final String STOCK_SHA="d558c93e95ab265106fa41bad06032ac7d87c14c13e339226eea88a758d25eff";
    static final String STOCK_OWNER="me/copimine/client/SiegeSpellMesh";
    static final String HOOK_OWNER="me/copimine/client/SiegeBatteryTellMesh";
    static final String FX="Lme/copimine/fabric/Protocol$Fx;";
    static final String VEC="Lnet/minecraft/world/phys/Vec3;";
    static final String SINK="Lme/copimine/client/RiftSpellGeometry$Sink;";
    static final String EMIT="("+FX+VEC+VEC+"DI"+SINK+")V";
    static final String TARGET="("+SINK+VEC+VEC+"DDII)V";
    static final String HOOK="("+SINK+VEC+VEC+"DDII"+FX+"D)V";
    public static void main(String[] args)throws Exception{
        byte[] raw=Files.readAllBytes(Path.of(args[0]));
        if(!STOCK_SHA.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw))))
            throw new IllegalArgumentException("unexpected stock SiegeSpellMesh class SHA");
        var stock=new ClassReader(raw);
        var node=new ClassNode(Opcodes.ASM9);
        stock.accept(node,0);
        int hits=0;
        for(var method:node.methods)if(method.name.equals("emit")&&method.desc.equals(EMIT)){
            for(var insn:method.instructions.toArray())if(insn instanceof MethodInsnNode call&&call.getOpcode()==Opcodes.INVOKESTATIC
                    &&call.owner.equals(STOCK_OWNER)&&call.name.equals("target")&&call.desc.equals(TARGET)){
                var extra=new InsnList();
                // Original static locals from the pinned descriptor: frame=0, age=3+4.
                extra.add(new VarInsnNode(Opcodes.ALOAD,0));extra.add(new VarInsnNode(Opcodes.DLOAD,3));
                method.instructions.insertBefore(call,extra);
                call.owner=HOOK_OWNER;call.name="draw";call.desc=HOOK;hits++;
            }
        }
        if(hits!=1)throw new IllegalStateException("expected exactly one preflight impact target call; got "+hits);
        var writer=new ClassWriter(stock,ClassWriter.COMPUTE_MAXS);node.accept(writer);
        Files.write(Path.of(args[1]),writer.toByteArray());
        System.out.println("SIEGE_W6_STOCK_MESH_SEAM_PASS edits=1 exactStockSha="+STOCK_SHA);
    }
}
