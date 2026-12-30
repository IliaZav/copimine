import java.util.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
final class WallReviewBind implements Opcodes{
 static final String E="me/copimine/fabric/event/",W="net/minecraft/server/level/ServerLevel",P="net/minecraft/core/BlockPos",LV="net/minecraft/world/level/Level",ST="net/minecraft/world/level/block/state/BlockState",H=E+"WallFall",FU=E+"FurnaceLease",B=E+"ArenaPhaseBridge",R=E+"RiftService",D=E+"SealSceneDirector",S="net/minecraft/server/MinecraftServer";
 static final String[] targets={FU,B};
 static MethodInsnNode call(String n,String d){return new MethodInsnNode(INVOKESTATIC,H,n,d,false);}
 static void patch(ClassNode c){
  Set<String> found=new HashSet<>();
  for(var m:c.methods){int beat=0;
   for(var i:m.instructions.toArray()){
    if(c.name.equals(FU)&&m.name.equals("begin")&&i instanceof MethodInsnNode op&&op.owner.equals(FU)&&op.name.equals("restore")){
     var a=new InsnList();a.add(new VarInsnNode(ALOAD,1));a.add(new VarInsnNode(LLOAD,4));a.add(new FieldInsnNode(GETSTATIC,FU,"plan","L"+FU+"$Plan;"));a.add(call("capture","(L"+W+";JL"+FU+"$Plan;)V"));m.instructions.insertBefore(i,a);m.instructions.insert(i,call("seal","()V"));m.maxStack+=4;found.add("capture");
    }
    if(c.name.equals(FU)&&m.name.equals("begin")&&i instanceof VarInsnNode v&&v.var==7&&v.getOpcode()==ASTORE){m.instructions.insert(i,call("seal","()V"));found.add("catch");}
    if(c.name.equals(FU)&&m.name.equals("restore")&&i instanceof MethodInsnNode op&&op.name.equals("setBlock")&&op.owner.equals(W)){
     m.instructions.set(i,call("replacement","(L"+W+";L"+P+";L"+ST+";I)Z"));found.add("CAS");
    }
    if(c.name.equals(FU)&&m.name.equals("owned")&&i.getOpcode()==IRETURN){
     var a=new InsnList();a.add(new VarInsnNode(ALOAD,0));a.add(new VarInsnNode(ALOAD,1));a.add(call("owns","(ZL"+LV+";L"+P+";)Z"));m.instructions.insertBefore(i,a);m.maxStack+=2;found.add("protect");
    }
    if(c.name.equals(FU)&&m.name.equals("start")&&i instanceof MethodInsnNode op&&op.owner.equals(FU)&&op.name.equals("reconcile")){
     var a=new InsnList();a.add(new InsnNode(DUP));a.add(new VarInsnNode(ALOAD,0));a.add(call("recover","(L"+R+";L"+S+";)V"));m.instructions.insertBefore(i,a);m.maxStack+=2;found.add("cold");
    }
    if(c.name.equals(B)&&m.name.equals("advance")&&i instanceof MethodInsnNode op&&op.owner.equals(D)&&op.name.equals("age")&&beat++==0){
     var a=new InsnList();a.add(new InsnNode(DUP));a.add(new VarInsnNode(ALOAD,4));a.add(new InsnNode(SWAP));a.add(call("beat","(L"+W+";I)V"));m.instructions.insert(i,a);m.maxStack+=2;found.add("tick");
    }
    if(c.name.equals(B)&&m.name.equals("afterRestore")&&i.getOpcode()==IFNONNULL&&found.add("stop")){
     // Inside the native try/catch: a foreign cell refuses and retains its WAL.
     var a=new InsnList();a.add(new VarInsnNode(ALOAD,0));a.add(new VarInsnNode(ALOAD,1));a.add(call("restore","(L"+R+";L"+W+";)V"));m.instructions.insertBefore(i,a);m.maxStack+=2;
    }
   }
  }
  ReviewBind.require(found.equals(c.name.equals(FU)?Set.of("capture","catch","CAS","protect","cold"):Set.of("tick","stop")),"wall gates "+found);
 }
}
