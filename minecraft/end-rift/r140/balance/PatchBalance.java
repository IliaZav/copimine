import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

/** Method-level transform; safe to apply to a previously merged Guardian retaining unrelated methods. */
public class PatchBalance {
 static final String E="me/copimine/fabric/event/", G="me/copimine/fabric/RiftMobs$Guardian",V="net/minecraft/world/phys/Vec3", P=E+"PrismAnchor";
 static final String F="me/copimine/client/finalrift/FractureClient";
 static final String D="net/minecraft/world/damagesource/DamageSource";
 static final String H="L"+G+";";
 static InsnList guardianHook(String name){var i=new InsnList();i.add(new VarInsnNode(ALOAD,0));i.add(new MethodInsnNode(INVOKESTATIC,P,name,"("+H+")V",false));return i;}
 static void reject(ClassNode c,String name,String desc){for(var m:c.methods)if(m.name.equals(name)&&m.desc.equals(desc))throw new AssertionError("existing "+c.name+"."+name+desc);}
 static void cancelMovement(ClassNode c,String name,String desc){
  reject(c,name,desc);
  var m=new MethodNode(ACC_PUBLIC,name,desc,null,null);var i=m.instructions;var allowed=new LabelNode();
  i.add(new VarInsnNode(ALOAD,0));i.add(new MethodInsnNode(INVOKESTATIC,P,"held","("+H+")Z",false));
  i.add(new JumpInsnNode(IFEQ,allowed));i.add(new InsnNode(RETURN));i.add(allowed);i.add(new FrameNode(F_SAME,0,null,0,null));
  i.add(new VarInsnNode(ALOAD,0));int n=1;for(var t:Type.getArgumentTypes(desc)){i.add(new VarInsnNode(t.getOpcode(ILOAD),n));n+=t.getSize();}
  i.add(new MethodInsnNode(INVOKESPECIAL,c.superName,name,desc,false));i.add(new InsnNode(RETURN));c.methods.add(m);
 }
 static void guardian(ClassNode c){
  int t=0,h=0;
  for(var m:c.methods){
   if(m.name.equals("tick")&&m.desc.equals("()V"))for(var a:m.instructions.toArray())if(a.getOpcode()==RETURN){m.instructions.insertBefore(a,guardianHook("enforce"));t++;}
   if(m.name.equals("hurtServer")&&m.desc.equals("(Lnet/minecraft/server/level/ServerLevel;L"+D+";F)Z"))for(var a:m.instructions.toArray())if(a.getOpcode()==IRETURN){m.instructions.insertBefore(a,guardianHook("enforce"));h++;}
  }
  if(t==0||h==0)throw new AssertionError("guardian anchors");
  cancelMovement(c,"knockback","(DDDL"+D+";FZ)V");
  cancelMovement(c,"knockback","(DDDL"+D+";F)V");
  cancelMovement(c,"push","(DDD)V");
  cancelMovement(c,"push","(L"+V+";)V");
  var desc="(Lnet/minecraft/world/entity/MoverType;L"+V+";)V";
  reject(c,"move",desc);
  var m=new MethodNode(ACC_PUBLIC,"move",desc,null,null);var i=m.instructions;
  i.add(new VarInsnNode(ALOAD,0));i.add(new VarInsnNode(ALOAD,1));i.add(new VarInsnNode(ALOAD,2));i.add(new VarInsnNode(ALOAD,0));
  i.add(new MethodInsnNode(INVOKESTATIC,P,"movement","(L"+V+";"+H+")L"+V+";",false));
  i.add(new MethodInsnNode(INVOKESPECIAL,c.superName,"move",desc,false));i.add(new InsnNode(RETURN));c.methods.add(m);
  reject(c,"isPushable","()Z");
  m=new MethodNode(ACC_PUBLIC,"isPushable","()Z",null,null);i=m.instructions;
  i.add(new VarInsnNode(ALOAD,0));i.add(new MethodInsnNode(INVOKESPECIAL,c.superName,"isPushable","()Z",false));i.add(new VarInsnNode(ALOAD,0));
  i.add(new MethodInsnNode(INVOKESTATIC,P,"pushable","(Z"+H+")Z",false));i.add(new InsnNode(IRETURN));c.methods.add(m);
  System.out.println("Guardian tick/return guards "+t+"/"+h);
 }
 static void first(ClassNode c){
  int center=0,fallback=0,hold=0,dmg=0,ret=0;
  for(var m:c.methods)if(m.name.equals("run"))for(var a:m.instructions.toArray()){
   if(a instanceof MethodInsnNode x){
    if(x.owner.equals(E+"FinalBeam")&&x.name.equals("validCenter")){x.owner=P;x.name="prepare";center++;}
    if(x.owner.equals(E+"SuperCadence")&&x.name.equals("place")){x.owner=P;x.name="noFallback";fallback++;}
    if(x.owner.equals(E+"RiftService")&&x.name.equals("holdBoss")){m.instructions.set(x,new MethodInsnNode(INVOKESTATIC,P,"hold","(L"+E+"RiftService;"+H+")V",false));hold++;}
   }
   if(a instanceof LdcInsnNode x&&Double.valueOf(5.75).equals(x.cst)){x.cst=7.25d;dmg++;}
   if(a.getOpcode()==IRETURN){var i=new InsnList();i.add(new VarInsnNode(ALOAD,2));i.add(new MethodInsnNode(INVOKESTATIC,P,"after","(Z"+H+")Z",false));m.instructions.insertBefore(a,i);ret++;}
  }
  if(center!=2||fallback!=1||hold!=1||dmg!=1||ret<6)throw new AssertionError("FirstSealBeam anchors "+center+" "+fallback+" "+hold+" "+dmg+" "+ret);
 }
 static AbstractInsnNode prevReal(AbstractInsnNode a){do{a=a.getPrevious();}while(a.getOpcode()<0);return a;}
 static AbstractInsnNode nextReal(AbstractInsnNode a){do{a=a.getNext();}while(a.getOpcode()<0);return a;}
 static void art(ClassNode c){
  int n=0;
  for(var m:c.methods)if(m.name.equals("draw"))for(var a:m.instructions.toArray()){
    if(a instanceof MethodInsnNode x&&x.owner.equals("java/util/ArrayList")&&x.name.equals("size")&&nextReal(a) instanceof FieldInsnNode b&&b.name.equals("chestFaces")&&b.getOpcode()==GETSTATIC){
      var start=prevReal(a);if(!(start instanceof VarInsnNode v&&v.var==17&&v.getOpcode()==ALOAD))throw new AssertionError("visual list");
      var i=new InsnList();
      for(int k:new int[]{17,7,6,10,11})i.add(new VarInsnNode(ALOAD,k));
      i.add(new VarInsnNode(DLOAD,18));i.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/client/finalrift/PrismBeamArt","replace","(Ljava/util/List;Lnet/minecraft/world/entity/Entity;Lme/copimine/fabric/finalrift/FractureFrame;L"+V+";L"+V+";D)V",false));
      m.instructions.insertBefore(start,i);n++;
    }
  }
  if(n!=1)throw new AssertionError("FractureClient anchor "+n);
 }
 public static void main(String[] args)throws Exception{
  var reader=new ClassReader(Files.readAllBytes(Path.of(args[0])));var c=new ClassNode();reader.accept(c,0);
  switch(c.name){case G->guardian(c);case E+"FirstSealBeam"->first(c);case F->art(c);default->throw new AssertionError(c.name);}
  var w=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);c.accept(w);Files.write(Path.of(args[1]),w.toByteArray());
 }
}
