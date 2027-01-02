import org.objectweb.asm.*;import org.objectweb.asm.tree.*;import java.nio.file.*;import java.util.*;
public class PatchIV implements Opcodes {
 static final String E="me/copimine/fabric/event/",C="me/copimine/client/",T=E+"PhaseIVTempo",F=E+"LastSealController$Family";
 static MethodInsnNode call(String owner,String name,String desc){return new MethodInsnNode(INVOKESTATIC,owner,name,desc,false);}
 public static void main(String[] args)throws Exception{ClassNode cn=new ClassNode();new ClassReader(Files.readAllBytes(Path.of(args[0]))).accept(cn,0);String name=cn.name.substring(cn.name.lastIndexOf('/')+1);int count=0;
 for(MethodNode m:cn.methods)for(AbstractInsnNode node:m.instructions.toArray()){
 if(node instanceof MethodInsnNode a){
  if(name.equals("LastSealController")&&m.name.equals("tick")&&a.owner.equals(E+"SectorRift")&&a.name.equals("tick")){m.instructions.insertBefore(a,new VarInsnNode(ALOAD,0));m.instructions.insertBefore(a,new FieldInsnNode(GETFIELD,cn.name,"ready","Ljava/util/Map;"));m.instructions.set(a,call(T,"prepare",a.desc.replace(")V","Ljava/util/Map;)V")));count++;}
  else if(name.equals("LastSealController")&&a.owner.equals(E+"GuardianFlow")&&(m.name.equals("tick")&&a.name.equals("rotate")||m.name.equals("begin")&&a.name.equals("committed"))){m.instructions.set(a,call(T,a.name.equals("rotate")?"order":"committed",a.desc));count++;}
  else if(name.equals("LastSealController")&&m.name.equals("finish")&&a.owner.equals(E+"AliveDuel")&&(a.name.equals("rest")||a.name.equals("gap"))){m.instructions.set(a,call(T,a.name,a.desc));count++;}
  else if(name.equals("CompactHands")&&m.name.equals("tick")&&a.owner.equals("java/util/stream/Stream")&&a.name.equals("min")){m.instructions.set(a,call(T,"chooseHand","(Ljava/util/stream/Stream;Ljava/util/Comparator;)Ljava/util/Optional;"));count++;}
  else if(name.equals("CompactHands")&&m.name.equals("tick")&&a.owner.equals(E+"LastSealController")&&a.name.equals("active")){m.instructions.set(a,call(T,"busy","(L"+a.owner+";)Z"));count++;}
  else if(name.equals("CompactHands")&&m.name.equals("tick")&&a.name.equals("cast")&&a.desc.equals("(II)V")&&a.getPrevious() instanceof IntInsnNode p&&p.operand==80){m.instructions.set(a,call(T,"handBegan","(L"+a.owner+";II)V"));count++;}
  else if(name.equals("PhaseFourMotion")&&m.name.equals("sampleScoped")&&a.owner.equals(cn.name)&&a.name.equals("sample")){m.instructions.set(a,call(C+"PhaseIVGait","sample",a.desc));count++;}
 }else if(node instanceof FieldInsnNode f&&f.owner.equals(F)&&f.name.equals("cooldown")){
   if(name.equals("LastSealController")&&m.name.equals("eligible")){m.instructions.set(f,call(T,"repeat","(L"+F+";)I"));count++;}
   if(name.equals("CompactHands")&&m.name.equals("tick")){m.instructions.set(f,call(T,"handRest","(L"+F+";)I"));count++;}
 }else if(name.equals("CompactHands")&&m.name.equals("tick")&&node instanceof LdcInsnNode x&&Objects.equals(x.cst,600L)){x.cst=2000L;count++;}
 }
 int expected=switch(name){case "LastSealController"->6;case "CompactHands"->5;case "PhaseFourMotion"->1;default->-1;};if(count!=expected)throw new IllegalStateException(name+":"+count+" expected "+expected);
 ClassWriter out=new ClassWriter(ClassWriter.COMPUTE_MAXS);cn.accept(out);Files.write(Path.of(args[1]),out.toByteArray());System.out.println(name+":"+count);}
}
