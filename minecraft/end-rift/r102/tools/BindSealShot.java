import java.nio.file.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Narrow, ABI-checked hook into the outgoing value, leaving every original camera validation intact. */
public final class BindSealShot {
 public static void main(String[] args)throws Exception{
  var cr=new ClassReader(Files.readAllBytes(Path.of(args[0])));var cls=new ClassNode();cr.accept(cls,0);
  String shot="Lme/copimine/client/SealSceneCameraPath$Shot;",frame="Lme/copimine/fabric/SealSceneFrame;";int methods=0,returns=0;
  if(!cls.name.equals("me/copimine/client/Procession"))throw new IllegalArgumentException("unexpected director");
  for(var m:cls.methods)if(m.name.equals("sample")&&m.desc.equals("("+frame+"DD)"+shot)){
   methods++;int tmp=m.maxLocals++;for(var i:m.instructions.toArray())if(i.getOpcode()==Opcodes.ARETURN){var q=new InsnList();q.add(new VarInsnNode(Opcodes.ASTORE,tmp));q.add(new VarInsnNode(Opcodes.ALOAD,0));q.add(new VarInsnNode(Opcodes.DLOAD,1));q.add(new VarInsnNode(Opcodes.ALOAD,tmp));q.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"me/copimine/client/SealShotFraming","compose","("+frame+"D"+shot+")"+shot,false));m.instructions.insertBefore(i,q);returns++;}}
  if(methods!=1||returns!=3)throw new IllegalStateException("unknown camera shape "+methods+"/"+returns);
  var out=new ClassWriter(cr,ClassWriter.COMPUTE_MAXS);cls.accept(out);Files.write(Path.of(args[1]),out.toByteArray());
 }
}
