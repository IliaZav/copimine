import java.nio.file.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public final class StrideBind implements Opcodes{
 static void ok(boolean v){if(!v)throw new IllegalStateException("mismatched renderer");}
 public static void main(String[] args)throws Exception{
 String cls="me/copimine/client/NativeRenderers$GuardianRenderer",state="Lme/copimine/client/NativeRenderers$FormState;",pose="Lme/copimine/client/ChameleonGuardianGeometry$GuardianPose;",helper="me/copimine/client/GuardianStride";
 try(var zip=new ZipFile(args[0])){var c=new ClassNode();new ClassReader(zip.getInputStream(zip.getEntry(cls+".class"))).accept(c,0);int n=0,p=0;
 for(var m:c.methods){if(m.name.equals("extractRenderState")&&m.desc.contains("RiftMobs$Guardian;"))for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.owner.endsWith("/GuardVisualHooks")&&x.name.equals("extract")){var b=new MethodNode();b.visitVarInsn(ALOAD,1);b.visitVarInsn(ALOAD,2);b.visitVarInsn(FLOAD,3);b.visitMethodInsn(INVOKESTATIC,helper,"sample","(Lme/copimine/fabric/RiftMobs$Guardian;"+state+"F)V",false);m.instructions.insert(i,b.instructions);n++;}
 if(m.name.equals("submit")&&m.desc.startsWith("("+state))for(var i:m.instructions.toArray())if(i instanceof VarInsnNode x&&x.getOpcode()==ASTORE&&x.var==9){var b=new MethodNode();b.visitVarInsn(ALOAD,1);b.visitVarInsn(ALOAD,9);b.visitMethodInsn(INVOKESTATIC,helper,"apply","("+state+pose+")"+pose,false);b.visitVarInsn(ASTORE,9);m.instructions.insert(i,b.instructions);p++;}}
 ok(n==1&&p==1);var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);var out=Path.of(args[1],cls+".class");Files.createDirectories(out.getParent());Files.write(out,w.toByteArray());}
 }
}
