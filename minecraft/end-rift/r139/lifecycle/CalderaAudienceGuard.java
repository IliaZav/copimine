import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import static org.objectweb.asm.Opcodes.*;

/** Offline 26.4 patcher: only CalderaDuel.sound, before it resolves recipients.
 * During teardown an absent run has no audience. Ordinary active sound routing remains untouched. */
public final class CalderaAudienceGuard {
  public static void main(String[] args) throws Exception {
    byte[] data=Files.readAllBytes(Path.of(args[0])); ClassReader cr=new ClassReader(data);
    ClassNode cn=new ClassNode();cr.accept(cn,0);
    String service="me/copimine/fabric/event/RiftService"; String duel="me/copimine/fabric/event/CalderaDuel";
    if(!cn.name.equals(duel)) throw new IllegalArgumentException("unexpected class");
    int edits=0;
    for(MethodNode m:cn.methods) if(m.name.equals("sound")&&m.desc.equals("(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/sounds/SoundEvent;FF)V")){
      LabelNode noSound=null; VarInsnNode save=null;int audience=0;
      for(AbstractInsnNode n:m.instructions.toArray()){
        if(n instanceof JumpInsnNode j && j.getOpcode()==IFNULL && noSound==null) noSound=j.label;
        if(n instanceof MethodInsnNode x && x.owner.equals(service) && x.name.equals("get")&&x.getNext() instanceof VarInsnNode v && v.getOpcode()==ASTORE)save=v;
        if(n instanceof MethodInsnNode x && x.owner.equals(service) && x.name.equals("bossPlayers"))audience++;
      }
      AbstractInsnNode ret=noSound;while(ret!=null&&ret.getOpcode()==-1)ret=ret.getNext();
      if(save==null||save.var!=4||ret==null||ret.getOpcode()!=RETURN||audience!=1)throw new IllegalStateException("unknown 26.4 sound shape");
      InsnList guard=new InsnList();guard.add(new VarInsnNode(ALOAD,save.var));guard.add(new JumpInsnNode(IFNULL,noSound));
      guard.add(new VarInsnNode(ALOAD,save.var));guard.add(new MethodInsnNode(INVOKEVIRTUAL,service,"state","()Lme/copimine/fabric/event/RunState;",false));
      guard.add(new JumpInsnNode(IFNULL,noSound));m.instructions.insert(save,guard);edits++;
    }
    if(edits!=1)throw new IllegalStateException("expected exactly one edit");
    ClassWriter cw=new ClassWriter(cr,0);cn.accept(cw);Files.write(Path.of(args[1]),cw.toByteArray());
  }
}