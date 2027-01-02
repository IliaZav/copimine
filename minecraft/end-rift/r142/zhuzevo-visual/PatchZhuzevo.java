import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
/** Byte-preserving scope: original methods unchanged except visual lease constructor and reserved UBO float. */
public final class PatchZhuzevo {
 static final String V="me/copimine/client/TripVisuals",H="me/copimine/client/ZhuzevoLease",P="me/copimine/fabric/Protocol$TripVisual",L="net/minecraft/client/player/LocalPlayer";
 static void ok(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 public static void main(String[] args)throws Exception{
    var node=new ClassNode();new ClassReader(Files.readAllBytes(Path.of(args[0]))).accept(node,0);
    if(node.name.equals(V)){
      var m=node.methods.stream().filter(x->x.name.equals("accept")&&x.desc.equals("(L"+P+";)V")).findFirst().orElseThrow();
      AbstractInsnNode start=null,end=null;int n=0;
      for(var i:m.instructions)if(i instanceof TypeInsnNode t&&i.getOpcode()==NEW&&t.desc.equals(V+"$Visual")){start=i;n++;}else if(i instanceof MethodInsnNode c&&c.getOpcode()==INVOKESPECIAL&&c.owner.equals(V+"$Visual")&&c.name.equals("<init>")){end=i;}
      ok(n==1&&start!=null&&end!=null,"visual lease shape drift");
      var inject=new InsnList();inject.add(new VarInsnNode(ALOAD,0));inject.add(new VarInsnNode(LLOAD,1));inject.add(new FieldInsnNode(GETSTATIC,V,"VISUALS","Ljava/util/Map;"));inject.add(new MethodInsnNode(INVOKESTATIC,H,"next","(L"+P+";JLjava/util/Map;)L"+V+"$Visual;",false));
      m.instructions.insertBefore(start,inject);for(var i=start;;){var next=i.getNext();ok(!(i instanceof LabelNode||i instanceof FrameNode),"unexpected frame in constructor");m.instructions.remove(i);if(i==end)break;i=next;}
      ok(node.methods.stream().noneMatch(x->x.name.equals("zhuzevoSeed")),"already patched");
      var method=new MethodNode(ACC_PUBLIC|ACC_STATIC,"zhuzevoSeed","(L"+L+";)F",null,null);
      method.instructions.add(new FieldInsnNode(GETSTATIC,V,"VISUALS","Ljava/util/Map;"));method.instructions.add(new VarInsnNode(ALOAD,0));method.instructions.add(new MethodInsnNode(INVOKESTATIC,H,"uniformSeed","(Ljava/util/Map;L"+L+";)F",false));method.instructions.add(new InsnNode(FRETURN));node.methods.add(method);
    }else if(node.name.equals("me/copimine/client/brew/mixin/BatchGradePostMixin")){
      int n=0;for(var m:node.methods)if(m.name.equals("cm$update"))for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode c&&c.owner.equals("java/nio/ByteBuffer")&&c.name.equals("putFloat")&&c.desc.equals("(IF)Ljava/nio/ByteBuffer;")){
        var zero=i.getPrevious();var idx=zero.getPrevious();if(zero.getOpcode()==FCONST_0&&idx instanceof IntInsnNode v&&v.operand==12){
          var a=new InsnList();a.add(new VarInsnNode(ALOAD,7));a.add(new MethodInsnNode(INVOKESTATIC,V,"zhuzevoSeed","(L"+L+";)F",false));m.instructions.insertBefore(zero,a);m.instructions.remove(zero);n++;}
      }ok(n==1,"reserved envelope uniform drift");
    }else throw new IllegalStateException(node.name);
    var out=new ClassWriter(ClassWriter.COMPUTE_MAXS);node.accept(out);Files.write(Path.of(args[1]),out.toByteArray());
 }
}
