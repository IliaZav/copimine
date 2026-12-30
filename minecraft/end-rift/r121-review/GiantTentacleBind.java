import java.io.*;import java.nio.file.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Preserve the shipped mixin and its checkpoint bindings; extend only the approved strike slot. */
public class GiantTentacleBind implements Opcodes{
 public static void main(String[] args)throws Exception{
  String name="me/copimine/fabric/event/mixin/SealTentacleStrikeSlotMixin.class";try(var z=new ZipFile(args[0])){
   ClassNode c=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(name))).accept(c,0);
   var m=c.methods.stream().filter(x->x.name.equals("copimine$tryRareStrike")).findFirst().orElseThrow();int n=0;
   for(var i:m.instructions.toArray())if(i instanceof LdcInsnNode x&&Long.valueOf(54L).equals(x.cst)){x.cst=156L;n++;}
   if(n!=1)throw new IllegalStateException("duration slot "+n);
   ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);Path p=Path.of(args[1],name);Files.createDirectories(p.getParent());Files.write(p,w.toByteArray());
  }
 }
}
