import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
/** Role-21 tentacle is a nonpushable authored grip hitbox; prevent its inherited initiator-only passive shove. */
public final class PatchGripPush {
 static final String T="me/copimine/fabric/RiftMobs$Tentacle",A="me/copimine/fabric/RiftMobs$Actor",E="net/minecraft/world/entity/Entity";
 public static void main(String[] args)throws Exception{
   var node=new ClassNode();new ClassReader(Files.readAllBytes(Path.of(args[0]))).accept(node,0);
   if(!node.name.equals(T)||!node.superName.equals(A)||node.methods.stream().anyMatch(x->x.name.equals("doPush")&&x.desc.equals("(L"+E+";)V")))throw new IllegalStateException("unexpected tentacle inheritance");
   var method=new MethodNode(ACC_PROTECTED,"doPush","(L"+E+";)V",null,null);var normal=new LabelNode();
   method.instructions.add(new VarInsnNode(ALOAD,0));method.instructions.add(new MethodInsnNode(INVOKEVIRTUAL,T,"role","()I",false));method.instructions.add(new IntInsnNode(BIPUSH,21));method.instructions.add(new JumpInsnNode(IF_ICMPNE,normal));method.instructions.add(new InsnNode(RETURN));
   method.instructions.add(normal);method.instructions.add(new FrameNode(F_SAME,0,null,0,null));method.instructions.add(new VarInsnNode(ALOAD,0));method.instructions.add(new VarInsnNode(ALOAD,1));method.instructions.add(new MethodInsnNode(INVOKESPECIAL,A,"doPush","(L"+E+";)V",false));method.instructions.add(new InsnNode(RETURN));node.methods.add(method);
   var out=new ClassWriter(ClassWriter.COMPUTE_MAXS);node.accept(out);Files.write(Path.of(args[1]),out.toByteArray());
 }
}
