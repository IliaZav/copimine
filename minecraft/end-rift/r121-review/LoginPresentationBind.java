import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Server presentation only. Does not change the authoritative authentication/anti-cheat joint admission predicate. */
final class LoginPresentationBind implements Opcodes{
 static final String[] targets={"me/copimine/fabric/auth/AuthModule"};
 static void patch(ClassNode c){
  String player="net/minecraft/server/level/ServerPlayer", listener="net/minecraft/server/network/ServerGamePacketListenerImpl";
  var helper=new MethodNode(ACC_PRIVATE|ACC_STATIC,"passwordInputComplete","(L"+player+";)Z",null,null);
  helper.instructions.add(new FieldInsnNode(GETSTATIC,c.name,"authenticated","Ljava/util/Set;"));
  helper.instructions.add(new VarInsnNode(ALOAD,0));helper.instructions.add(new FieldInsnNode(GETFIELD,player,"connection","L"+listener+";"));
  helper.instructions.add(new MethodInsnNode(INVOKEINTERFACE,"java/util/Set","contains","(Ljava/lang/Object;)Z",true));helper.instructions.add(new InsnNode(IRETURN));helper.maxLocals=1;helper.maxStack=2;
  int gate=0,dead=0;for(var m:c.methods){boolean timer=m.name.equals("lambda$onInitializeServer$4")&&m.desc.equals("(Lnet/minecraft/server/MinecraftServer;)V");
   boolean reprompt=m.name.equals("lambda$reprompt$0");
   if(timer||reprompt)for(var i:m.instructions.toArray()){
    if(i instanceof MethodInsnNode x&&x.owner.equals(c.name)&&x.name.equals("isAuthenticated")){x.name="passwordInputComplete";gate++;}
    if(timer&&i instanceof LdcInsnNode x&&Integer.valueOf(Integer.MAX_VALUE).equals(x.cst)){m.instructions.set(i,new InsnNode(ICONST_0));dead++;}
   }
  }ReviewBind.require(gate==2&&dead==1,"password UI tick/reprompt exact shape");c.methods.add(helper);
 }
}
