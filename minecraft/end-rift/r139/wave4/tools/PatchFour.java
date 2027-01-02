import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Targeted instrumentation preserves the exact R138 authorized reflection/sweep implementation. */
public final class PatchFour implements Opcodes {
 static final String E="me/copimine/fabric/event/", S=E+"RiftService", R=E+"RunState", O=E+"WaveFourEncounter", B=E+"ObeliskBall", F=E+"WaveFourFront", A="me/copimine/fabric/RiftMobs$Obelisk", W="net/minecraft/server/level/ServerLevel";
 static String d(String n){return "L"+n+";";}
 static VarInsnNode a(int n){return new VarInsnNode(ALOAD,n);}
 static MethodInsnNode call(String owner,String name,String desc){return new MethodInsnNode(INVOKESTATIC,owner,name,desc,false);}
 static FieldInsnNode field(String owner,String name,String type){return new FieldInsnNode(GETFIELD,owner,name,d(type));}
 static InsnList seq(AbstractInsnNode... ins){var x=new InsnList();for(var i:ins)x.add(i);return x;}
 static void ok(boolean b,Object s){if(!b)throw new IllegalStateException(s.toString());}
 static int patch(ClassNode n) {
  String cl=n.name.substring(n.name.lastIndexOf('/')+1);int c=0;
  if(cl.equals("WaveFourRules"))for(var f:n.fields)if(f.name.equals("MAX_TOWERS"))f.value=9;
  for(var m:n.methods){boolean first=true; for(var i:m.instructions.toArray()){
   int op=i.getOpcode();
   if(cl.equals("WaveFourRules")&&m.name.equals("count")&&op==IRETURN){
      m.instructions.insertBefore(i,seq(new InsnNode(ICONST_3),new InsnNode(IADD)));c++;
   }
   if(i instanceof IntInsnNode v && v.operand==6){
     if((cl.equals("WaveFourFrame")&&(m.name.equals("<init>")||m.name.equals("slotOK"))) ||
        (cl.equals("WaveFourObeliskTerrain")&&m.name.equals("layout")) ||
        (cl.equals("RunState")&&Set.of("<init>","load","waveObjectiveComplete").contains(m.name)) ||
        (cl.equals("WaveFourEncounter")&&m.name.equals("open")&&v.getNext().getOpcode()==IF_ICMPGT) ||
        (cl.equals("WaveFourObeliskMesh")&&m.name.equals("sample")&&first)){
        v.operand=9;first=false;c++;
     }
   }
   if(cl.equals("RunState")&&m.name.equals("<init>")&&i instanceof FieldInsnNode f&&op==PUTFIELD&&f.name.equals("obeliskHealth")){
     m.instructions.insertBefore(i,seq(new InsnNode(DUP),new InsnNode(ICONST_M1),call("java/util/Arrays","fill","([II)V")));c++;
   }
   if(cl.equals("RunState")&&m.name.equals("waveObjectiveComplete")&&op==IRETURN && i.getPrevious() instanceof FrameNode){
     m.instructions.insertBefore(i,seq(a(0),call(F,"savedFinish","(Z"+d(R)+")Z")));c++;
   }
   if(cl.equals("RunState")&&m.name.equals("load")&&i instanceof MethodInsnNode k&&k.name.equals("receiptLimit")){
     m.instructions.insert(i,seq(a(4),call(F,"maskLimit","(JLjava/lang/String;)J")));c++;
   }
   if(cl.equals("WaveFourEncounter")){
    if(m.name.equals("clear")&&m.desc.equals("()V")&&i==m.instructions.getFirst()){m.instructions.insertBefore(i,call(F,"clear","()V"));c++;}
    if(m.name.equals("open")&&i instanceof FieldInsnNode f&&op==PUTFIELD&&f.name.equals("opened")){
       m.instructions.insert(i,seq(a(0),field(O,"host",S),a(1),a(3),new VarInsnNode(ILOAD,8),call(F,"open","("+d(S)+d(W)+d(R)+"Z)V")));c++;
    }
    if(m.name.equals("tick")&&i instanceof MethodInsnNode k&&k.name.equals("removeIf")&&k.owner.equals("java/util/List")){
       m.instructions.insert(i,seq(call(F,"tick","()V"),call(F,"cue","()V")));c++;
    }
    if(m.name.equals("tick")&&i instanceof MethodInsnNode k&&k.name.equals("clear")&&k.owner.equals(O)){
       // At this anchor stack=[this]; on a pending final cohort take the existing advertise branch.
       AbstractInsnNode prior=i.getPrevious();while(prior.getOpcode()==-1)prior=prior.getPrevious();
       ok(prior.getOpcode()==ALOAD,"unexpected final-delay anchor");var jump=prior.getPrevious();while(jump.getOpcode()==-1)jump=jump.getPrevious();
       ok(jump instanceof JumpInsnNode &&jump.getOpcode()==IFLT,"final-delay branch");
       m.instructions.insertBefore(prior,seq(new InsnNode(ICONST_1),call(F,"finish","(Z)Z"),new JumpInsnNode(IFEQ,((JumpInsnNode)jump).label)));c++;
    }
    if(m.name.equals("credit")&&i instanceof FieldInsnNode f&&f.name.equals("progress")&&op==PUTFIELD){
       m.instructions.insert(i,seq(a(0),field(O,"durable",R),a(4),new FieldInsnNode(GETFIELD,O+"$Stand","slot","I"),call(F,"receipt","("+d(R)+"I)V")));c++;
    }
    if(m.name.equals("credit")&&i instanceof MethodInsnNode k&&k.name.equals("discard")&&k.owner.equals(A)){
       m.instructions.insertBefore(i,seq(a(0),field(O,"host",S),a(4),field(O+"$Stand","actor",A),a(4),new FieldInsnNode(GETFIELD,O+"$Stand","slot","I"),call(F,"collapse","("+d(S)+d(A)+"I)V")));c++;
    }
    if(m.name.equals("release")&&i instanceof MethodInsnNode k&&k.name.equals("setDeltaMovement")&&k.owner.equals(B)){
       var lab=new LabelNode();m.instructions.insert(i,seq(a(6),call(E+"ObeliskBallMotion","track","("+d(B)+")Z"),new JumpInsnNode(IFNE,lab),
       a(0),a(1),new InsnNode(ICONST_0),new MethodInsnNode(INVOKEVIRTUAL,O,"color","("+d(O+"$Stand")+"B)V",false),new InsnNode(RETURN),lab));c++;
    }
   }
   if(cl.equals("OwnedSurfaces")){
    if(m.name.equals("layout")&&i instanceof MethodInsnNode k&&k.name.equals("sites")&&k.owner.equals(E+"SurfacePlan")){
     m.instructions.insertBefore(i,seq(a(0),a(1),new VarInsnNode(LLOAD,3)));m.instructions.set(i,call(E+"WaveFourSurfaceSlots","sites","("+d(E+"SurfacePlan")+"I"+d(W)+d(E+"ArenaConfig")+"J)Ljava/util/List;"));c++;
    }
    if(m.name.equals("end")&&op==ARRAYLENGTH&&i.getPrevious() instanceof FieldInsnNode f&&f.name.equals("obeliskSites")){
      m.instructions.insert(i,seq(a(4),field(E+"SurfacePlan","sockets","java/util/Map"),new MethodInsnNode(INVOKEINTERFACE,"java/util/Map","size","()I",true),call("java/lang/Math","min","(II)I")));c++;
    }
    if(m.name.equals("four")&&op==ARRAYLENGTH&&i.getPrevious() instanceof FieldInsnNode f&&f.name.equals("obeliskHealth")){
      // Physical materialization session owns only signed slots 0..5. New 6..8 never enter its row journal.
      m.instructions.insert(i,seq(new FieldInsnNode(GETSTATIC,n.name,"live",d(n.name+"$Session")),new FieldInsnNode(GETFIELD,n.name+"$Session","seenHealth","[I"),new InsnNode(ARRAYLENGTH),call("java/lang/Math","min","(II)I")));c++;
    }
   }
   if(cl.equals("ObeliskBall")&&m.name.equals("spawn")&&i instanceof MethodInsnNode k&&k.name.equals("addFreshEntity")){
     m.instructions.set(i,call(E+"ObeliskBallMotion","prepare","("+d(W)+d("net/minecraft/world/entity/Entity")+")Z"));c++;
   }
   if(cl.equals("RiftMobs$Riftling")&&m.name.equals("hurtServer")&&i==m.instructions.getFirst()){
     var pass=new LabelNode();m.instructions.insertBefore(i,seq(a(0),a(2),call(F,"allow","("+d(n.name)+d("net/minecraft/world/damagesource/DamageSource")+")Z"),new JumpInsnNode(IFNE,pass),new InsnNode(ICONST_0),new InsnNode(IRETURN),pass));c++;
   }
  }}
  int expected=switch(cl){case "WaveFourRules","WaveFourObeliskTerrain","WaveFourObeliskMesh","ObeliskBall","RiftMobs$Riftling"->1;case "WaveFourFrame","OwnedSurfaces"->3;case "RunState"->7;case "WaveFourEncounter"->8;default->-1;};
  ok(c==expected,cl+" anchors "+c+" expected "+expected);return c;
 }
 public static void main(String[] args)throws Exception{
    for(int i=1;i<args.length;i++){var file=Path.of(args[0],args[i]+".class");var n=new ClassNode();new ClassReader(Files.readAllBytes(file)).accept(n,0);System.out.println(n.name+" "+patch(n));var writer=new ClassWriter(ClassWriter.COMPUTE_FRAMES|ClassWriter.COMPUTE_MAXS);n.accept(writer);Files.write(file,writer.toByteArray());}
 }
}