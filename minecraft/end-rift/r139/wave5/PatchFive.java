import java.nio.file.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Exact R138 method-level overlay; preserves recruitment, fog/recovery and all unrelated baseline overlays. */
public final class PatchFive implements Opcodes {
 static final String E="me/copimine/fabric/event/", C=E+"WaveFiveEncounter", H=E+"WaveFivePresence";
 static void field(InsnList l,String n,String d){l.add(new VarInsnNode(ALOAD,0));l.add(new FieldInsnNode(GETFIELD,C,n,d));}
 public static void main(String[] args)throws Exception{
  var r=new ClassReader(Files.readAllBytes(Path.of(args[0])));var cn=new ClassNode();r.accept(cn,0);if(!cn.name.equals(C))throw new AssertionError();
  int filters=0,gates=0,pause=0;
  for(var m:cn.methods)for(var i:m.instructions.toArray()){
   if(m.name.equals("fillSlots")&&i instanceof MethodInsnNode call&&call.owner.equals("me/copimine/fabric/WaveFiveArrival")&&call.name.equals("skipSpawn")){
    call.owner=H;call.name="skipSettled";gates++;
   }
   if(m.name.equals("eligible")&&i instanceof MethodInsnNode call&&call.owner.equals(E+"WaveFiveShelterTerrain")&&call.name.equals("inHazard")){
    var l=new InsnList();field(l,"receipt","L"+E+"WaveFiveReceipt;");field(l,"remaining","I");m.instructions.insertBefore(i,l);
    call.owner=H;call.name="activeFloor";call.desc=call.desc.replace(")Z","L"+E+"WaveFiveReceipt;I)Z");filters++;
   }
   if(m.name.equals("tick")&&i instanceof MethodInsnNode call&&call.owner.equals("java/util/List")&&call.name.equals("isEmpty")){
    var jump=i.getNext();if(!(jump instanceof JumpInsnNode)||jump.getOpcode()!=IFEQ)throw new AssertionError("unexpected empty guard");
    var l=new InsnList();field(l,"host","L"+E+"RiftService;");field(l,"world","Lnet/minecraft/server/level/ServerLevel;");field(l,"arena","L"+E+"ArenaConfig;");field(l,"durable","L"+E+"RunState;");field(l,"receipt","L"+E+"WaveFiveReceipt;");field(l,"tick","J");field(l,"emptySince","J");
    l.add(new MethodInsnNode(INVOKESTATIC,H,"empty","(L"+E+"RiftService;Lnet/minecraft/server/level/ServerLevel;L"+E+"ArenaConfig;L"+E+"RunState;L"+E+"WaveFiveReceipt;JJ)Z",false));
    var skip=new LabelNode();l.add(new JumpInsnNode(IFEQ,skip));l.add(new VarInsnNode(ALOAD,0));l.add(new MethodInsnNode(INVOKEVIRTUAL,C,"fillSlots","()Z",false));
    // A materialization failure may recover and clear the encounter; never touch its former state afterwards.
    l.add(new InsnNode(POP));field(l,"started","Z");l.add(new JumpInsnNode(IFNE,skip));l.add(new InsnNode(RETURN));l.add(skip);m.instructions.insert(jump,l);pause++;
   }
  }
  if(filters!=1||gates!=1||pause!=1)throw new AssertionError("unexpected baseline "+filters+"/"+gates+"/"+pause);
  var cw=new ClassWriter(r,ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);cn.accept(cw);Files.write(Path.of(args[1]),cw.toByteArray());
 }
}
