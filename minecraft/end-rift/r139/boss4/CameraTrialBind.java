import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
/** Private test copy only: swap the world's camera provider for deterministic resolved shots. */
public final class CameraTrialBind{
 public static void main(String[] args)throws Exception{
  var r=new ClassReader(Files.readAllBytes(Path.of(args[0])));var n=new ClassNode();r.accept(n,0);int calls=0;
  for(var m:n.methods)if(m.name.equals("copimine$sealView"))for(var i:m.instructions)if(i instanceof MethodInsnNode c && c.getOpcode()==Opcodes.INVOKESTATIC&&c.owner.equals("me/copimine/client/SealSceneCamera")&&c.name.equals("afterVanilla")){
      c.owner="me/copimine/client/input/CameraDockTrial";c.name="view";calls++;}
  if(calls!=1)throw new IllegalStateException("unknown input bytecode");var w=new ClassWriter(r,0);n.accept(w);Files.write(Path.of(args[1]),w.toByteArray());
 }
}