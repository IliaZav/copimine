import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
/** The verified October loader reads all six artist cubes, then appends 5 procedurally
 * generated 4-sided cuffs. The owner wants ONLY the artist geometry; skip that one
 * second loop. Base/torso sockets, original cube rotation/UV, and animation timing stay. */
public final class BindAuthoredKagune {
 public static void main(String[] args)throws Exception{
  var r=new ClassReader(Files.readAllBytes(Path.of(args[0])));var cls=new ClassNode();r.accept(cls,0);int skipped=0;
  for(var m:cls.methods)if(m.name.equals("load")&&m.desc.endsWith("SealSceneKaguneMesh$Rig;")){
   for(var n=m.instructions.getFirst();n!=null;n=n.getNext()){
    if(n.getOpcode()!=Opcodes.ICONST_1)continue;
    var a=next(n);if(!(a instanceof VarInsnNode va)||va.getOpcode()!=Opcodes.ISTORE)continue;
    var b=next(a);if(!(b instanceof VarInsnNode vb)||vb.getOpcode()!=Opcodes.ILOAD||vb.var!=va.var)continue;
    var c=next(b);if(!(c instanceof IntInsnNode ci)||ci.getOpcode()!=Opcodes.BIPUSH||ci.operand!=6)continue;
    var d=next(c);if(d.getOpcode()!=Opcodes.IF_ICMPGE)continue;
    // Leave control flow/stack frames intact. The method is SHA-pinned by the builder.
    m.instructions.set(n,new IntInsnNode(Opcodes.BIPUSH,6));skipped++;break;
   }
  }
  if(skipped!=1)throw new IllegalStateException("Expected one legacy cuff loop, got "+skipped);
  var out=new ClassWriter(r,0);cls.accept(out);Files.write(Path.of(args[1]),out.toByteArray());
 }
 static AbstractInsnNode next(AbstractInsnNode n){do{n=n.getNext();}while(n!=null&&n.getOpcode()<0);return n;}
}
