import java.io.*;import java.nio.file.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Narrow T33 edits: tracking gain during actual hand hold and visual post-release arc length. */
public class WideGripBind implements Opcodes{
 static void check(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 public static void main(String[] args)throws Exception{
  String p="me/copimine/fabric/event/",c="me/copimine/client/";
  try(var z=new ZipFile(args[0])){for(String name:new String[]{p+"CompactHands",c+"LivingGrip"}){
   ClassNode cl=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(name+".class"))).accept(cl,0);
   if(name.endsWith("CompactHands")){
    var m=cl.methods.stream().filter(x->x.name.equals("tick")).findFirst().orElseThrow();int n=0;
    for(var i:m.instructions.toArray())if(i instanceof LdcInsnNode x&&Double.valueOf(.46).equals(x.cst)&&i.getNext() instanceof MethodInsnNode v&&v.name.equals("scale")){
     var q=new InsnList();q.add(new VarInsnNode(ILOAD,6));q.add(new MethodInsnNode(INVOKESTATIC,p+"HandThrowFollow","gain","(I)D",false));m.instructions.insertBefore(i,q);m.instructions.remove(i);n++;}
    check(n==1,"one held-target gain (no throw planner change)");
   }else{
    var m=cl.methods.stream().filter(x->x.name.equals("adapt")&&x.desc.endsWith("Vec3;Z)Ljava/util/List;")).findFirst().orElseThrow();
    boolean release=false;int a=0,b=0;for(var i:m.instructions.toArray()){
      if(i instanceof MethodInsnNode x&&x.owner.equals(c+"CompactThrowDirection")&&x.name.equals("vector"))release=true;
      if(release&&i instanceof LdcInsnNode x&&Double.valueOf(3.).equals(x.cst)){x.cst=4.4;a++;}
      if(release&&i instanceof LdcInsnNode x&&Double.valueOf(.52).equals(x.cst)){x.cst=.72;b++;}
      if(release&&i instanceof MethodInsnNode x&&x.name.equals("swing"))break;
    }check(a==1&&b==1,"one released visual tip path");
   }
   ClassWriter out=new ClassWriter(ClassWriter.COMPUTE_MAXS);cl.accept(out);Path f=Path.of(args[1],name+".class");Files.createDirectories(f.getParent());Files.write(f,out.toByteArray());
  }}
 }
}
