import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
/** Reversibly attach a source-level local fix to the frozen, independently SHA-pinned integrated class.
 * No update to validatePhysical, occupancy testing, writing blocks or victory semantics. */
public final class BindPracticeRestore {
 public static void main(String[] args)throws Exception{
  var p=Path.of(args[0]);var out=Path.of(args[1]);
  var cr=new ClassReader(Files.readAllBytes(p));var c=new ClassNode();cr.accept(c,0);
  String owner="me/copimine/fabric/event/ArenaPhaseBridge",plan="L"+owner+"$Plan;",world="Lnet/minecraft/server/level/ServerLevel;";
  if(!c.name.equals(owner))throw new IllegalStateException("wrong class");
  int count=0;
  for(var m:c.methods)if(m.name.equals("restore")&&m.desc.equals("("+world+")V")){
   for(var n:m.instructions.toArray())if(n instanceof MethodInsnNode call&&call.owner.equals(owner)&&call.name.equals("validatePhysical")&&call.desc.equals("("+world+"ZZ)V")){
    var ins=new InsnList();ins.add(new VarInsnNode(Opcodes.ALOAD,1));ins.add(new VarInsnNode(Opcodes.ALOAD,0));ins.add(new FieldInsnNode(Opcodes.GETFIELD,owner,"plan",plan));ins.add(new VarInsnNode(Opcodes.ALOAD,0));ins.add(new FieldInsnNode(Opcodes.GETFIELD,owner,"generation","J"));ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"me/copimine/fabric/event/PracticeRestoreSafety","beforeOccupancyCheck","("+world+plan+"J)V",false));m.instructions.insert(n,ins);count++;
   }
  }
  int arms=0;for(var m:c.methods)if(m.name.equals("prepare")&&m.desc.equals("("+world+")V"))for(var node:m.instructions.toArray())if(node instanceof FieldInsnNode f&&f.getOpcode()==Opcodes.PUTFIELD&&f.owner.equals(owner)&&f.name.equals("prepared")){
    var q=new InsnList();q.add(new VarInsnNode(Opcodes.ALOAD,1));q.add(new VarInsnNode(Opcodes.ALOAD,0));q.add(new FieldInsnNode(Opcodes.GETFIELD,owner,"plan",plan));q.add(new VarInsnNode(Opcodes.ALOAD,0));q.add(new FieldInsnNode(Opcodes.GETFIELD,owner,"generation","J"));q.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"me/copimine/fabric/event/SignedCreeperImpact","remember","("+world+plan+"J)V",false));m.instructions.insert(node,q);arms++;}
  if(arms!=1)throw new IllegalStateException("unexpected signed lease approval sites "+arms);
  if(count!=1)throw new IllegalStateException("wrong number of verified insertion points: "+count);
  var cw=new ClassWriter(cr,ClassWriter.COMPUTE_MAXS);c.accept(cw);Files.write(out,cw.toByteArray());
 }
}
