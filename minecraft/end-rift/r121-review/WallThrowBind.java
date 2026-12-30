import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Exact compact wall throws, preserve old combat and damage. */
public class WallThrowBind implements Opcodes{
 static final String P="me/copimine/fabric/event/",C=P+"LastSealController",H=P+"WallThrowPlanner";
 static void ok(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 static MethodNode get(ClassNode c,String s){return c.methods.stream().filter(m->m.name.equals(s)).reduce((a,b)->{throw new IllegalStateException(s);}).orElseThrow();}
 static void edit(ClassNode c){
  if(c.name.equals(C)){
    var m=get(c,"planThrow");var q=new MethodNode();var old=new Label();q.visitMethodInsn(INVOKESTATIC,H,"enabled","()Z",false);q.visitJumpInsn(IFEQ,old);
    for(int i=0;i<6;i++)q.visitVarInsn(ALOAD,i);q.visitMethodInsn(INVOKESTATIC,H,"plan","(L"+C+";"+m.desc.substring(1),false);q.visitInsn(ARETURN);
    q.visitLabel(old);q.visitFrame(F_SAME,0,null,0,null);m.instructions.insert(q.instructions);
    var t=get(c,"throwHeld");int remove=0,launch=0;
    for(var i:t.instructions.toArray())if(i instanceof MethodInsnNode x&&x.name.equals("bossEffect")&&i.getPrevious() instanceof LdcInsnNode tag&&"throw".equals(tag.cst)){
      var stack=new InsnList();var ts=Type.getArgumentTypes(x.desc);for(int j=ts.length-1;j>=0;j--)stack.add(new InsnNode(ts[j].getSize()==2?POP2:POP));stack.add(new InsnNode(POP));t.instructions.insertBefore(i,stack);t.instructions.remove(i);remove++;
    }else if(i.getOpcode()==IRETURN&&i.getPrevious().getOpcode()==ICONST_1){var b=new MethodNode();for(int j=0;j<4;j++)b.visitVarInsn(ALOAD,j);b.visitMethodInsn(INVOKESTATIC,H,"launch","(L"+C+";"+t.desc.substring(1,t.desc.indexOf(')')+1)+"V",false);t.instructions.insertBefore(i.getPrevious(),b.instructions);launch++;}
    ok(remove==1&&launch==1,"one successful release and one former effect");
  } else if(c.name.endsWith("/CompactHands")){
    var m=get(c,"endTick");var b=new MethodNode();b.visitVarInsn(ALOAD,0);b.visitMethodInsn(INVOKESTATIC,H,"tick","(Lme/copimine/fabric/RiftMobs$Guardian;)V",false);m.instructions.insert(b.instructions);
  } else if(c.name.endsWith("/PhaseFourFx")){
    var m=get(c,"emit");var b=new MethodNode();for(String tag:List.of("guardian_grab_warn","guardian_seal_throw")){
      var more=new Label();b.visitLdcInsn(tag);b.visitVarInsn(ALOAD,0);b.visitMethodInsn(INVOKEVIRTUAL,"me/copimine/fabric/Protocol$Fx","label","()Ljava/lang/String;",false);b.visitMethodInsn(INVOKEVIRTUAL,"java/lang/String","equals","(Ljava/lang/Object;)Z",false);b.visitJumpInsn(IFEQ,more);b.visitInsn(ICONST_1);b.visitInsn(IRETURN);b.visitLabel(more);b.visitFrame(F_SAME,0,null,0,null);
    }m.instructions.insert(b.instructions);
  } else throw new IllegalStateException(c.name);
 }
 public static void main(String[] args)throws Exception{try(var z=new ZipFile(args[0])){for(String p:List.of(C,P+"CompactHands","me/copimine/client/PhaseFourFx")){
  String n=p+".class";var c=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(n))).accept(c,0);edit(c);
  var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);var o=Path.of(args[1],n);Files.createDirectories(o.getParent());Files.write(o,w.toByteArray());
 }}}
}
