import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
class MotionPatch implements Opcodes {
 static String root="me/copimine/client/",pose="L"+root+"ChameleonGuardianGeometry$GuardianPose;";
 static void hook(InsnList b,String name,String desc){b.add(new MethodInsnNode(INVOKESTATIC,root+"RiftMotion",name,desc,false));}
 public static void main(String[] args)throws Exception{
  var reader=new ClassReader(Files.readAllBytes(Path.of(args[0])));
  var c=new ClassNode();reader.accept(c,0);
  int total=0,eruptFixed=0;
  boolean guardian=c.name.endsWith("/GuardianMotion"),ram=c.name.endsWith("/SiegeModel");
  for(var m:c.methods){
   if(guardian?!m.name.equals("sample")||!m.desc.equals("(IFIFF)"+pose):
      !m.name.equals("setupAnim")||!m.desc.endsWith(ram?"/RavagerRenderState;)V":"/NativeRenderers$EchoState;)V"))continue;
   AbstractInsnNode tail=guardian?null:lastReturn(m);
   for(var n:m.instructions.toArray()){
    if(guardian&&n.getOpcode()==FSTORE&&((VarInsnNode)n).var==15){
     var p1=prevReal(n);var p2=prevReal(p1);var p3=prevReal(p2);var p4=prevReal(p3);var p5=prevReal(p4);var p6=prevReal(p5);
     if(p1!=null&&p1.getOpcode()==FSUB
        &&p2 instanceof MethodInsnNode mi&&mi.getOpcode()==INVOKESTATIC&&mi.name.equals("smooth")&&mi.desc.equals("(F)F")
        &&p3!=null&&p3.getOpcode()==FDIV
        &&p4 instanceof LdcInsnNode ldc&&Float.valueOf(14.0f).equals(ldc.cst)
        &&p5 instanceof VarInsnNode vi&&vi.getOpcode()==FLOAD&&vi.var==16
        &&p6!=null&&p6.getOpcode()==FCONST_1){
      var ramp=new InsnList();
      ramp.add(new VarInsnNode(FLOAD,16));
      ramp.add(new LdcInsnNode(3.5f));
      ramp.add(new InsnNode(FDIV));
      ramp.add(new MethodInsnNode(INVOKESTATIC,c.name,"smooth","(F)F",false));
      ramp.add(new InsnNode(FMUL));
      m.instructions.insertBefore(n,ramp);
      eruptFixed++;
     }
    }
    if(guardian?n.getOpcode()!=ARETURN:(ram?n!=tail:n.getOpcode()!=RETURN))continue;
    var b=new InsnList();
    if(guardian){
     for(int i=0;i<5;i++)b.add(new VarInsnNode(i==0||i==2?ILOAD:FLOAD,i));
     hook(b,"guardian","("+pose+"IFIFF)"+pose);
    }else if(ram){
     b.add(new VarInsnNode(ALOAD,0));
     b.add(new MethodInsnNode(INVOKEVIRTUAL,c.name,"root","()Lnet/minecraft/client/model/geom/ModelPart;",false));
     b.add(new VarInsnNode(ALOAD,2));
     hook(b,"ram","(Lnet/minecraft/client/model/geom/ModelPart;L"+root+"SiegeModel$Frame;)V");
    }else{
     b.add(new VarInsnNode(ALOAD,0));b.add(new VarInsnNode(ALOAD,1));
     if(n==tail){b.add(new VarInsnNode(FLOAD,2));b.add(new VarInsnNode(FLOAD,3));}
     else{b.add(new InsnNode(FCONST_0));b.add(new InsnNode(FCONST_0));}
     hook(b,"echo","(Lnet/minecraft/client/model/HumanoidModel;L"+root+"NativeRenderers$EchoState;FF)V");
    }
    m.instructions.insertBefore(n,b);total++;
   }
  }
  if(total!=(guardian?5:ram?1:2))throw new AssertionError(c.name+" "+total);
  if(guardian&&eruptFixed!=1)throw new AssertionError("Expected eruptFixed==1 in GuardianMotion, got "+eruptFixed);
  var w=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);c.accept(w);
  Files.write(Path.of(args[1]),w.toByteArray());
  System.out.println("MOTION_PATCH OK "+c.name+" hooks="+total+(guardian?" eruptRamp="+eruptFixed:""));
 }
 static AbstractInsnNode prevReal(AbstractInsnNode n){
  if(n==null)return null;
  for(var p=n.getPrevious();p!=null;p=p.getPrevious())if(p.getType()!=AbstractInsnNode.LINE&&p.getType()!=AbstractInsnNode.LABEL&&p.getType()!=AbstractInsnNode.FRAME)return p;
  return null;
 }
 static AbstractInsnNode lastReturn(MethodNode m){
  for(var n=m.instructions.getLast();n!=null;n=n.getPrevious())if(n.getOpcode()==RETURN)return n;
  throw new AssertionError();
 }
}
