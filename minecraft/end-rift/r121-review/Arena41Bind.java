import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Isolated compact radius41 integration, old signed recovery paths and bounds retained. */
public class Arena41Bind implements Opcodes{
 static final String P="me/copimine/fabric/event/",A="L"+P+"ArenaConfig;",F="L"+P+"FurnaceLease$Plan;";
 static void ok(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 static MethodNode get(ClassNode c,String s){return c.methods.stream().filter(m->m.name.equals(s)).reduce((a,b)->{throw new IllegalStateException(s);}).orElseThrow();}
 static void edit(ClassNode c){
  if(c.name.endsWith("/UpperForgePlan")){
    var m=get(c,"extend");var n=new MethodNode();var done=new Label();
    n.visitVarInsn(ALOAD,0);n.visitJumpInsn(IFNULL,done);n.visitVarInsn(ALOAD,0);n.visitMethodInsn(INVOKEVIRTUAL,P+"FurnaceLease$Plan","arena","()"+A,false);
    n.visitMethodInsn(INVOKESTATIC,P+"CompactArena41","exact","("+A+")Z",false);n.visitJumpInsn(IFEQ,done);
    n.visitVarInsn(ALOAD,0);n.visitMethodInsn(INVOKESTATIC,P+"UpperForge41","extend","("+F+")"+F,false);n.visitInsn(ARETURN);n.visitLabel(done);n.visitFrame(F_SAME,0,null,0,null);m.instructions.insert(n.instructions);
  } else if(c.name.endsWith("/FurnaceLease")){
    var m=get(c,"load");int a=0;for(var i:m.instructions.toArray())if(i instanceof IntInsnNode x&&x.operand==21000||i instanceof LdcInsnNode x1&&Integer.valueOf(21000).equals(x1.cst)){
       var q=new MethodNode();q.visitVarInsn(ALOAD,1);q.visitMethodInsn(INVOKESTATIC,P+"CompactArena41","lowerLimit","(I"+A+")I",false);m.instructions.insert(i,q.instructions);a++;
    }ok(a==1,"one lower limit");
  } else if(c.name.endsWith("/SealSceneDirector")){
    var m=get(c,"roof");int a=0;for(var i:m.instructions.toArray())if(i instanceof LdcInsnNode x&&Double.valueOf(36.5).equals(x.cst)){
       var q=new MethodNode();q.visitVarInsn(ALOAD,1);q.visitMethodInsn(INVOKESTATIC,P+"CompactArena41","roofRay","(D"+A+")D",false);m.instructions.insert(i,q.instructions);a++;
    }ok(a==1,"new roof ray");
  } else throw new IllegalStateException(c.name);
 }
 public static void main(String[] args)throws Exception{try(var z=new ZipFile(args[0])){for(String p:List.of(P+"UpperForgePlan",P+"FurnaceLease",P+"SealSceneDirector")){
  String n=p+".class";var c=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(n))).accept(c,0);edit(c);
  var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);var o=Path.of(args[1],n);Files.createDirectories(o.getParent());Files.write(o,w.toByteArray());
 }}}
}
