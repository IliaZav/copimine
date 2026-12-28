import java.nio.file.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Catch up the existing visual clock when a slow client misses frames. Auditable
 * fixed target and pattern. Does not change server timing, access, collision or input. */
public final class BindSealSampling {
 public static void main(String[] args)throws Exception{
  var cr=new ClassReader(Files.readAllBytes(Path.of(args[0])));var cls=new ClassNode();cr.accept(cls,0);String name="me/copimine/client/SealSceneCameraClock",frame="Lme/copimine/fabric/SealSceneFrame;";
  if(!name.equals(cls.name))throw new IllegalArgumentException("source class");
  int matched=0;
  for(var m:cls.methods)if(m.name.equals("step")&&m.desc.equals("(J)D")){
   for(var ins:m.instructions.toArray())if(ins instanceof VarInsnNode st&&st.getOpcode()==Opcodes.DSTORE&&st.var==9){
    var q=new InsnList();q.add(new VarInsnNode(Opcodes.ALOAD,0));q.add(new FieldInsnNode(Opcodes.GETFIELD,name,"frame",frame));q.add(new VarInsnNode(Opcodes.DLOAD,9));q.add(new VarInsnNode(Opcodes.DLOAD,5));
    q.add(new MethodInsnNode(Opcodes.INVOKESTATIC,"me/copimine/client/SealShotFraming","clockCandidate","("+frame+"DD)D",false));q.add(new VarInsnNode(Opcodes.DSTORE,9));m.instructions.insert(ins,q);matched++;
   }}
  if(matched!=1)throw new IllegalStateException("unknown clock "+matched);
  var cw=new ClassWriter(cr,ClassWriter.COMPUTE_MAXS);cls.accept(cw);Files.write(Path.of(args[1]),cw.toByteArray());
 }
}
