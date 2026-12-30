import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public class ThrowDirectionBind implements Opcodes{
 public static void main(String[] args)throws Exception{try(var z=new ZipFile(args[0])){
  String n="me/copimine/client/LivingGrip.class";var c=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(n))).accept(c,0);
  var m=c.methods.stream().filter(x->x.name.equals("adapt")&&x.desc.contains(";Z)")).findFirst().orElseThrow();int a=0;
  for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.name.equals("center")&&x.owner.endsWith("/ArenaFrame")){
    var next=i.getNext();if(next instanceof VarInsnNode v&&v.var==22&&next.getNext() instanceof MethodInsnNode sub&&sub.name.equals("subtract")){
     m.instructions.remove(i);var b=new MethodNode();b.visitVarInsn(ALOAD,23);m.instructions.insertBefore(sub,b.instructions);m.instructions.set(sub,new MethodInsnNode(INVOKESTATIC,"me/copimine/client/CompactThrowDirection","vector","(Lme/copimine/fabric/event/ArenaFrame;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/phys/Vec3;",false));a++;
    }
  }if(a!=1)throw new IllegalStateException("exact native throw vector "+a);
  var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);var o=Path.of(args[1],n);Files.createDirectories(o.getParent());Files.write(o,w.toByteArray());
 }}
}
