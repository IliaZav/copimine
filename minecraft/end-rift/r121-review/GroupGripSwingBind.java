import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Exact T32 patch: only grouped hold target path and native client cast reach. */
public class GroupGripSwingBind implements Opcodes{
 static void check(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 public static void main(String[] args)throws Exception{
  String p="me/copimine/fabric/event/",c="me/copimine/client/";
  try(var z=new ZipFile(args[0])){for(String name:new String[]{p+"LastSealController",c+"LivingGrip"}){
   ClassNode cl=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(name+".class"))).accept(cl,0);
   if(name.endsWith("LastSealController")){
    var m=cl.methods.stream().filter(x->x.name.equals("tickHeld")).findFirst().orElseThrow();
    check(m.desc.equals("(Lnet/minecraft/server/level/ServerLevel;Lme/copimine/fabric/RiftMobs$Guardian;Lme/copimine/fabric/event/LastSealController$Cast;J)V"),"exact grouped hold method");
    m.instructions.clear();m.tryCatchBlocks.clear();if(m.localVariables!=null)m.localVariables.clear();m.visibleLocalVariableAnnotations=null;m.invisibleLocalVariableAnnotations=null;
    m.visitVarInsn(ALOAD,0);m.visitVarInsn(ALOAD,1);m.visitVarInsn(ALOAD,2);m.visitVarInsn(ALOAD,3);m.visitVarInsn(LLOAD,4);m.visitMethodInsn(INVOKESTATIC,p+"GroupGripSwing","held","(L"+name+";"+m.desc.substring(1),false);m.visitInsn(RETURN);m.visitMaxs(6,6);
   }else{
    var m=cl.methods.stream().filter(x->x.name.equals("adapt")&&x.desc.endsWith("Vec3;Z)Ljava/util/List;")).findFirst().orElseThrow();
    int n=0;for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.name.equals("reach")&&x.owner.equals(name)){
      check(i.getPrevious() instanceof VarInsnNode v&&v.var==24&&v.getOpcode()==ILOAD,"verified target locals");
      var q=new InsnList();q.add(new VarInsnNode(ALOAD,19));q.add(new VarInsnNode(ALOAD,23));q.add(new VarInsnNode(DLOAD,25));q.add(new VarInsnNode(ALOAD,9));m.instructions.insertBefore(i,q);
      x.owner=c+"CompactGripPath";x.name="swing";x.desc="(Ljava/util/List;ILnet/minecraft/world/phys/Vec3;DDZLme/copimine/fabric/event/ArenaFrame$Grip;Lnet/minecraft/world/entity/Entity;DLme/copimine/fabric/event/ArenaFrame;)Ljava/util/List;";n++;
    }check(n==1,"one actual group reach");
   }
   ClassWriter out=new ClassWriter(ClassWriter.COMPUTE_MAXS);cl.accept(out);Path f=Path.of(args[1],name+".class");Files.createDirectories(f.getParent());Files.write(f,out.toByteArray());
  }}
 }
}
