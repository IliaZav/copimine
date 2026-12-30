import java.nio.file.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public final class LayoutProbeBind implements Opcodes{
 public static void main(String[] args)throws Exception{
  var name="me/copimine/fabric/event/ArenaPhaseBridge.class";try(var z=new ZipFile(args[0])){
   ClassNode c=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(name))).accept(c,0);
   var m=c.methods.stream().filter(x->x.name.equals("begin")).findFirst().orElseThrow();
   var b=new InsnList();b.add(new VarInsnNode(ALOAD,1));b.add(new VarInsnNode(ALOAD,2));b.add(new VarInsnNode(ALOAD,3));b.add(new VarInsnNode(ALOAD,6));
   b.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/fabric/event/LayoutProbe","log","(Lnet/minecraft/server/level/ServerLevel;Lme/copimine/fabric/event/ArenaConfig;Lme/copimine/fabric/RiftMobs$Guardian;Ljava/util/List;)V",false));m.instructions.insert(b);
   var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);var p=Path.of(args[1],name);Files.createDirectories(p.getParent());Files.write(p,w.toByteArray());
  }
 }
}
