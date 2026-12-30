import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public class Arena41RouteBind implements Opcodes{
 static final String P="me/copimine/fabric/event/";static void check(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 public static void main(String[] args)throws Exception{try(var z=new ZipFile(args[0])){for(String p:List.of(P+"DungeonRiftEntry",P+"LastSealController")){
  String n=p+".class";var c=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(n))).accept(c,0);
  if(p.endsWith("DungeonRiftEntry")){
   var m=c.methods.stream().filter(x->x.name.equals("readyForPledge")).findFirst().orElseThrow();int a=0;
   for(var i:m.instructions.toArray())if(i instanceof JumpInsnNode jump&&i.getOpcode()==IFNULL&&i.getPrevious() instanceof VarInsnNode v&&v.var==2&&v.getOpcode()==ALOAD){
    var b=new MethodNode();b.visitVarInsn(ALOAD,0);b.visitMethodInsn(INVOKESTATIC,P+"CompactArena41","pledge","(L"+P+"ArenaPhaseBridge$Plan;L"+P+"RiftService;)Z",false);m.instructions.insertBefore(i,b.instructions);jump.setOpcode(IFEQ);a++;
   }check(a==1,"replace obsolete inner/outer prerequisite, not authorization or furnace verification");
  }else{
   var m=c.methods.stream().filter(x->x.name.equals("cleanup")&&x.desc.equals("()V")).findFirst().orElseThrow();m.instructions.insert(new MethodInsnNode(INVOKESTATIC,P+"WallThrowPlanner","clear","()V",false));
  }
  var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);var o=Path.of(args[1],n);Files.createDirectories(o.getParent());Files.write(o,w.toByteArray());
 }}}
}
