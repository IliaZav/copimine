import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
public final class PatchDirectCore implements Opcodes {
 static final String E="me/copimine/fabric/event/", P="net/minecraft/server/level/ServerPlayer";
 static AbstractInsnNode realNext(AbstractInsnNode n){do{n=n.getNext();}while(n!=null&&n.getOpcode()<0);return n;}
 public static void main(String[] args)throws Exception{
  Path file=Path.of(args[0]);ClassNode c=new ClassNode();new ClassReader(Files.readAllBytes(file)).accept(c,0);
  int patched=0;
  for(MethodNode m:c.methods){if(!m.name.equals("tick")||!m.desc.equals("(Lnet/minecraft/server/MinecraftServer;)V"))continue;
   for(var n:m.instructions.toArray()){
    if(!(n instanceof FieldInsnNode f)||f.getOpcode()!=GETSTATIC||!f.owner.equals(E+"DungeonRiftEntry")||!f.name.equals("stages"))continue;
    var seq=new java.util.ArrayList<AbstractInsnNode>();seq.add(n);
    for(int k=0;k<8;k++)seq.add(realNext(seq.getLast()));
    if(!(seq.get(1) instanceof VarInsnNode player)||player.getOpcode()!=ALOAD
       ||!(seq.get(2) instanceof MethodInsnNode uuid)||!uuid.name.equals("getUUID")
       ||seq.get(3).getOpcode()!=ICONST_0
       ||!(seq.get(4) instanceof MethodInsnNode val)||!val.name.equals("valueOf")
       ||!(seq.get(5) instanceof MethodInsnNode lookup)||!lookup.name.equals("getOrDefault")
       ||seq.get(6).getOpcode()!=CHECKCAST
       ||!(seq.get(7) instanceof MethodInsnNode unbox)||!unbox.name.equals("intValue")
       ||seq.get(8).getOpcode()!=ICONST_3
       ||!(realNext(seq.getLast()) instanceof JumpInsnNode jump)||jump.getOpcode()!=IF_ICMPEQ)throw new IllegalStateException("unknown tick pledge pattern");
    var replacement=new InsnList();replacement.add(new VarInsnNode(ALOAD,player.var));
    replacement.add(new MethodInsnNode(INVOKESTATIC,E+"CoreOffering","pledgeSatisfied","(L"+P+";)Z",false));
    replacement.add(new JumpInsnNode(IFNE,jump.label));
    m.instructions.insertBefore(n,replacement);
    for(var x:seq)m.instructions.remove(x);m.instructions.remove(jump);patched++;
   }
  }
  if(patched!=2)throw new IllegalStateException("Expected 2 tick guards; found "+patched);
  // Stack at every existing frame is unchanged; retain exact frames.
  var writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(writer);Files.write(file,writer.toByteArray());
  System.out.println("PATCHED_DYNAMIC_PLEDGE_GUARDS="+patched);
 }
}
