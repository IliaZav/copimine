import java.nio.file.*;
import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
public final class PatchW2 implements Opcodes{
 static void check(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 public static void main(String[] args)throws Exception{
  var n=new ClassNode();new ClassReader(Files.readAllBytes(Path.of(args[1]))).accept(n,0);int changed=0;
  if(args[0].equals("server")){
   check(n.name.equals("me/copimine/fabric/event/CheckpointServer"),"wrong class");
   for(var m:n.methods)if(m.name.equals("flags")&&m.desc.equals("(ILme/copimine/fabric/event/ChargeChannel;Lnet/minecraft/server/level/ServerPlayer;Lme/copimine/endevent/domain/EventPhase;)I")){
    var x=new InsnList();x.add(new VarInsnNode(ILOAD,0));x.add(new VarInsnNode(ALOAD,2));x.add(new VarInsnNode(ALOAD,3));
    x.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/fabric/event/WaveTwoProgressServer","flags","(ILnet/minecraft/server/level/ServerPlayer;Lme/copimine/endevent/domain/EventPhase;)I",false));
    x.add(new VarInsnNode(ISTORE,0));m.instructions.insert(x);changed++;
   }
  }else if(args[0].equals("personal")){
   String self="me/copimine/fabric/event/WaveTwoPersonal",solo=self+"$Solo",server="me/copimine/fabric/event/WaveTwoProgressServer",player="Lnet/minecraft/server/level/ServerPlayer;";
   check(n.name.equals(self),"wrong personal class");
   int hooks=0;
   for(var m:n.methods){
    if(m.name.equals("pause")&&m.desc.equals("(L"+solo+";J)V")){
     var x=new InsnList();x.add(new VarInsnNode(ALOAD,0));x.add(new InsnNode(DUP));x.add(new FieldInsnNode(GETFIELD,solo,"offlineAt","J"));
     x.add(new VarInsnNode(ALOAD,0));x.add(new FieldInsnNode(GETFIELD,solo,"id","Ljava/util/UUID;"));x.add(new MethodInsnNode(INVOKESTATIC,server,"pauseClock","(JLjava/util/UUID;)J",false));
     x.add(new FieldInsnNode(PUTFIELD,solo,"offlineAt","J"));m.instructions.insert(x);hooks++;
    }
    if(m.name.equals("tick")&&m.desc.equals("(Lnet/minecraft/server/level/ServerLevel;)V")){
     int eligibleCalls=0;
     for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode call&&call.owner.equals(self)&&call.name.equals("eligible")&&call.desc.equals("("+player+")Z")){
      if(eligibleCalls++==0){m.instructions.insertBefore(i,new InsnNode(DUP));m.instructions.insert(i,new MethodInsnNode(INVOKESTATIC,server,"canTick","("+player+"Z)Z",false));hooks++;}
     }
     check(eligibleCalls==2,"private W2 tick ABI");
    }
   }
   check(hooks==2,"personal boundary / timeout hooks");changed++;
  }else if(args[0].equals("broadcast")){
   String svc="me/copimine/fabric/event/RiftService",player="Lnet/minecraft/server/level/ServerPlayer;";
   check(n.name.equals(svc),"wrong broadcaster");
   for(var m:n.methods)if(m.name.equals("broadcastState")&&m.desc.equals("(Z)V"))
    for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode c&&c.owner.equals(svc)&&c.name.equals("participant")&&c.desc.equals("("+player+")Z")){
     m.instructions.insertBefore(i,new InsnNode(DUP_X1));m.instructions.insert(i,new MethodInsnNode(INVOKESTATIC,"me/copimine/fabric/event/WaveTwoProgressServer","sendHud","("+player+"Z)Z",false));changed++;
    }
  }else if(args[0].equals("hud")){
   check(n.name.equals("me/copimine/client/EventHud"),"wrong HUD class");
   for(var m:n.methods)if(m.name.equals("extractRenderState"))for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode call&&call.owner.equals("me/copimine/client/RamHud")&&call.name.equals("active")){
    var x=new InsnList();x.add(new VarInsnNode(ALOAD,1));x.add(new VarInsnNode(ALOAD,2));x.add(new VarInsnNode(ALOAD,5));x.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/client/WaveTwoProgressHud","draw","(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;Lme/copimine/fabric/Protocol$State;)V",false));m.instructions.insertBefore(i,x);changed++;
   }
  }
  check(changed==1,"unsupported ABI/duplicate hook: "+changed);var out=new ClassWriter(ClassWriter.COMPUTE_MAXS);n.accept(out);Files.write(Path.of(args[2]),out.toByteArray());
 }
}
