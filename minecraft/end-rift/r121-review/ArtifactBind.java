import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
/** The native registry ID, texture IDs and all persisted stacks are left intact. */
final class ArtifactBind implements Opcodes {
 static final String P="me/copimine/fabric/", ART=P+"artifacts/Artifacts", ITEM=ART+"$ArtifactItem", POW=P+"artifacts/ShopPowers", ECO=P+"economy/EconomyModule", SP="net/minecraft/server/level/ServerPlayer";
 static final String[] targets={ITEM,POW,ECO};
 static void registry(ClassNode c){
  var m=NavigationBind.method(c,"registerItems");int n=0;
  for(var i:m.instructions)if(i instanceof FieldInsnNode f&&f.owner.equals(ART+"$Ability")&&f.name.equals("ANGEL")){
   ReviewBind.require(f.getPrevious() instanceof LdcInsnNode x&&"Печать ангела".equals(x.cst),"exact seal registration");
   f.name="WINGS";n++;}
  ReviewBind.require(n==1,"one seal");String old="Прыжок и плавное падение";
  ReviewBind.replace(c,"registerItems",Map.of(old,"Творческий полёт на 15 секунд и мягкая посадка","Высасывает здоровье в ближнем бою","По игроку: 30% на 3 HP, отдельно 1% на 1–3 АР"),Map.of(old,1,"Высасывает здоровье в ближнем бою",1));
 }
 static void patch(ClassNode c){
   if(c.name.equals(ITEM)){
    ReviewBind.replace(c,"appendHoverText",Map.of("Монстры и игроки • лечит до 2 сердец","Игрок: 30% на кражу до 3 ОЗ; 1% на 1–3 АР. Сначала счёт, затем наличные"),Map.of("Монстры и игроки • лечит до 2 сердец",1));
    int n=0;for(var i:NavigationBind.method(c,"hurtEnemy").instructions)if(i instanceof MethodInsnNode h&&h.owner.equals(POW)&&h.name.equals("hit")){h.owner=P+"artifacts/ScytheCombat";n++;}
    ReviewBind.require(n==1,"one post-hit handler");
   }else if(c.name.equals(POW)){
    var m=NavigationBind.method(c,"init");m.instructions.insert(new MethodInsnNode(INVOKESTATIC,P+"artifacts/ScytheCombat","init","()V",false));
    var cooldown=NavigationBind.method(c,"cooldown");int cd=0;for(var i:cooldown.instructions.toArray())if(i instanceof JumpInsnNode j&&i.getOpcode()==IF_ACMPNE
      &&i.getPrevious() instanceof FieldInsnNode field&&field.name.equals("ability")){
      var a=new InsnList();a.add(new InsnNode(POP2));a.add(new VarInsnNode(ALOAD,1));a.add(new VarInsnNode(ALOAD,3));
      a.add(new MethodInsnNode(INVOKESTATIC,P+"artifacts/SealClock","shareCooldown","(L"+ITEM+";L"+ITEM+";)Z",false));
      cooldown.instructions.insertBefore(j,a);j.setOpcode(IFEQ);cd++;
    }ReviewBind.require(cd==1,"native cooldown identity");
    var maintenance=NavigationBind.method(c,"lambda$init$6");var exit=maintenance.instructions.getFirst();while(exit!=null && exit.getOpcode()!=RETURN)exit=exit.getNext();
    ReviewBind.require(exit!=null&&exit.getPrevious().getOpcode()==IFEQ,"exact 10-tick early return");
    var add=new InsnList();add.add(new VarInsnNode(ALOAD,0));add.add(new FieldInsnNode(GETSTATIC,POW,"flight","Ljava/util/Map;"));
    add.add(new MethodInsnNode(INVOKESTATIC,P+"artifacts/SealClock","expire","(Lnet/minecraft/server/MinecraftServer;Ljava/util/Map;)V",false));maintenance.instructions.insertBefore(exit,add);
    var end=new MethodNode(ACC_STATIC,"sealLeaseEnd","(Ljava/lang/Object;)I",null,null);end.visitVarInsn(ALOAD,0);end.visitTypeInsn(CHECKCAST,POW+"$Flight");end.visitMethodInsn(INVOKEVIRTUAL,POW+"$Flight","expires","()I",false);end.visitInsn(IRETURN);end.visitMaxs(1,1);c.methods.add(end);
    var land=new MethodNode(ACC_STATIC,"sealLeaseLand","(L"+SP+";)V",null,null);land.visitVarInsn(ALOAD,0);land.visitMethodInsn(INVOKESTATIC,POW,"land","(L"+SP+";)V",false);land.visitInsn(RETURN);land.visitMaxs(1,1);c.methods.add(land);
   }else{
    var e=ECO;
    var job=new MethodNode(ACC_STATIC,"submitScythe","(Ljava/lang/Runnable;)V",null,null);job.visitFieldInsn(GETSTATIC,e,"INSTANCE","L"+e+";");job.visitFieldInsn(GETFIELD,e,"worker","Ljava/util/concurrent/ExecutorService;");job.visitVarInsn(ALOAD,0);job.visitMethodInsn(INVOKEINTERFACE,"java/util/concurrent/ExecutorService","execute","(Ljava/lang/Runnable;)V",true);job.visitInsn(RETURN);job.visitMaxs(2,1);c.methods.add(job);
    var fresh=new MethodNode(ACC_STATIC,"publishScythe","()V",null,null);fresh.visitFieldInsn(GETSTATIC,e,"INSTANCE","L"+e+";");fresh.visitMethodInsn(INVOKESPECIAL,e,"publish","()V",false);fresh.visitInsn(RETURN);fresh.visitMaxs(1,0);c.methods.add(fresh);
    var g=new MethodNode(ACC_STATIC,"collectScytheChange","(L"+SP+";Ljava/lang/String;)V",null,null);g.visitFieldInsn(GETSTATIC,e,"INSTANCE","L"+e+";");g.visitVarInsn(ALOAD,0);g.visitMethodInsn(INVOKEVIRTUAL,SP,"createCommandSourceStack","()Lnet/minecraft/commands/CommandSourceStack;",false);g.visitVarInsn(ALOAD,0);g.visitInsn(ICONST_1);g.visitVarInsn(ALOAD,1);g.visitInsn(ICONST_1);g.visitMethodInsn(INVOKESPECIAL,e,"pickup","(Lnet/minecraft/commands/CommandSourceStack;L"+SP+";ZLjava/lang/String;Z)I",false);g.visitInsn(POP);g.visitInsn(RETURN);g.visitMaxs(6,2);c.methods.add(g);
   }
 }
}
