import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

/** Fixed R104j input. Keep all original control flow and stack frames. */
public class Bind105 implements Opcodes {
 static final String E="me/copimine/fabric/event/", L=E+"LastSealController", H=E+"RaidHands",
  G="me/copimine/fabric/RiftMobs$Guardian", C="me/copimine/client/";
 static void expose(ClassNode node){
   for(var i:node.innerClasses)if(i.name.equals(L+"$Cast"))i.access&=~ACC_PRIVATE;
   if(node.name.equals(L+"$Cast")) for(var m:node.methods)if(m.name.equals("<init>"))m.access&=~ACC_PRIVATE;
   if(node.name.equals(L)){
    for(var f:node.fields)if(Set.of("cast","nextReady").contains(f.name))f.access&=~ACC_PRIVATE;
    for(var m:node.methods)if(Set.of("advance","eligible","planThrow","tickThrowLease","tickHeld","recoverGrab","releaseHeld","canBurst","carrier","outcome","warn","eruption","scatter").contains(m.name))m.access&=~ACC_PRIVATE;
   }
   if(node.name.equals(E+"WaveFiveEncounter")){
    for(var f:node.fields)if(Set.of("remaining","tick").contains(f.name))f.access&=~ACC_PRIVATE;
    for(var m:node.methods)if(m.name.equals("fail"))m.access&=~ACC_PRIVATE;
   }
 }
 static int edits;
 static void redirect(MethodInsnNode i,String owner,String name,boolean instance) {
    if(instance)i.desc="(L"+i.owner+";"+i.desc.substring(1);
    i.owner=owner;i.name=name;i.setOpcode(INVOKESTATIC);i.itf=false;edits++;
 }
 public static void main(String[] args)throws Exception{
  try(var z=new ZipFile(args[0])){
   for(String path:List.of(L,L+"$Cast","me/copimine/fabric/auth/AuthModule",E+"WaveThreePortalEncounter",E+"WaveTwoSpectres",E+"OwnedSurfaces",E+"WaveFiveShelterTerrain",E+"WaveFiveEncounter",E+"LastSealTerrain","me/copimine/fabric/brew/BrewLabModule",E+"RiftService","me/copimine/fabric/mixin/r104/SignedCreeperBlastMixin","me/copimine/fabric/mixin/AuthPacketMixin","me/copimine/fabric/Protocol","me/copimine/fabric/RiftServer","me/copimine/fabric/RiftClient",C+"SealBodySweepClient",C+"LastSealLimbRender")){
    var node=new ClassNode();
    new ClassReader(z.getInputStream(z.getEntry(path+".class"))).accept(node,0);
    expose(node);
    if(path.equals(E+"OwnedSurfaces"))for(var m:node.methods)if(m.name.equals("get"))m.access&=~ACC_PRIVATE;
    if(path.endsWith("BrewLabModule"))for(var m:node.methods)
       if(Set.of("sendEvent","broadcastStill").contains(m.name))m.access&=~ACC_PRIVATE;
    if(path.endsWith("LastSealTerrain")){
      for(var m:node.methods)if(m.name.equals("simulate"))m.access&=~ACC_PRIVATE;
      for(var f:node.fields)if(f.name.startsWith("THROW_"))f.access&=~ACC_PRIVATE;
    }
    for(var m:node.methods){
     if(path.equals("me/copimine/fabric/Protocol") && m.name.equals("onInitialize") && m.desc.equals("()V")){
       var a=new InsnList();
       a.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/fabric/anticheat/AntiCheatWire","register","()V",false));
       m.instructions.insert(a);edits++;
     }
     if(path.equals("me/copimine/fabric/RiftServer") && m.name.equals("onInitializeServer") && m.desc.equals("()V")){
       var a=new InsnList();
       a.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/fabric/anticheat/ServerAntiCheat","init","()V",false));
       m.instructions.insert(a);edits++;
     }
     if(path.equals("me/copimine/fabric/RiftClient") && m.name.equals("onInitializeClient") && m.desc.equals("()V")){
       var a=new InsnList();
       a.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/client/anticheat/ClientAntiCheat","init","()V",false));
       m.instructions.insert(a);edits++;
     }
     if(path.equals(E+"WaveThreePortalEncounter") && m.name.equals("frame") &&
        m.desc.equals("(BZ)Lme/copimine/fabric/WaveThreePortalFrame;")){
        var a=new InsnList();
        a.add(new VarInsnNode(ILOAD,1));
        a.add(new VarInsnNode(ALOAD,0));
        a.add(new FieldInsnNode(GETFIELD,path,"receipt","L"+E+"WaveThreePortalReceipt;"));
        a.add(new MethodInsnNode(INVOKEVIRTUAL,E+"WaveThreePortalReceipt","index","()I",false));
        a.add(new MethodInsnNode(INVOKESTATIC,E+"PortalStage","wire","(BI)B",false));
        a.add(new VarInsnNode(ISTORE,1));
        m.instructions.insert(a);edits++;
     }
     if(path.equals(L)&&Set.of("finish","cleanup").contains(m.name)){
       var a=new InsnList();a.add(new VarInsnNode(ALOAD,0));
       a.add(new MethodInsnNode(INVOKESTATIC,H,"release","(L"+L+";)V",false));m.instructions.insert(a);
     }
     for(var ins:m.instructions.toArray()){
      if(path.endsWith("/AuthModule") && m.name.equals("isAuthenticated") && ins.getOpcode()==IRETURN){
        var a=new InsnList();
        a.add(new VarInsnNode(ALOAD,0));
        a.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/fabric/anticheat/ServerAntiCheat","admitted","(ZLnet/minecraft/server/level/ServerPlayer;)Z",false));
        m.instructions.insertBefore(ins,a); edits++;
      }
      if(path.equals(E+"WaveFiveShelterTerrain")&&m.name.equals("plan")&&ins instanceof MethodInsnNode call&&call.name.equals("findRefuge")){
        var check=new InsnList();
        check.add(new VarInsnNode(ALOAD,0));check.add(new VarInsnNode(ALOAD,1));
        String type="Lme/copimine/fabric/WaveFiveFogFrame$Refuge;";
        check.add(new MethodInsnNode(INVOKESTATIC,E+"RefugeFloor","eligible","("+type+"Lnet/minecraft/server/level/ServerLevel;L"+E+"ArenaConfig;)"+type,false));
        m.instructions.insert(ins,check);edits++;
      }
      if(path.equals(E+"WaveTwoSpectres") && m.name.equals("broadcast") &&
              ins instanceof FieldInsnNode field && field.getOpcode()==GETFIELD && field.name.equals("consumed")){
          var a=new InsnList();
          a.add(new VarInsnNode(ALOAD,0));
          a.add(new FieldInsnNode(GETFIELD,path,"layout","Ljava/util/List;"));
          a.add(new MethodInsnNode(INVOKESTATIC,E+"ObserverScope","baseIndex","(ILjava/util/List;)I",false));
          m.instructions.insert(ins,a);edits++;
      }
      if(path.equals(L)&&m.name.equals("gripping")&&ins.getOpcode()==IRETURN){
        var a=new InsnList();a.add(new VarInsnNode(ALOAD,0));a.add(new VarInsnNode(ALOAD,1));
        a.add(new MethodInsnNode(INVOKESTATIC,H,"gripping","(ZL"+L+";Lme/copimine/fabric/RiftMobs$Tentacle;)Z",false));
        m.instructions.insertBefore(ins,a);
      }
      if(!(ins instanceof MethodInsnNode i))continue;
      if(path.equals(E+"WaveFiveEncounter")&&m.name.equals("combat")){
        if(i.owner.equals(E+"WaveFiveShelterTerrain")&&i.name.equals("plan"))redirect(i,E+"RefugeFloor","plan",false);
        if(i.owner.equals(path)&&i.name.equals("fail"))redirect(i,E+"RefugeFloor","combatFail",true);
      }
      if(path.equals(L)){
        if(m.name.equals("tick")&&i.name.equals("preferred"))redirect(i,H,"start",false);
        if(m.name.equals("tick")&&i.owner.equals(E+"SuperCadence")&&i.name.equals("order"))redirect(i,H,"tacticalOrder",false);
        if(m.name.equals("tick")&&i.name.equals("advance"))redirect(i,H,"advance",true);
        if(m.name.equals("advance")&&i.owner.equals(L)&&i.name.equals("eruption"))redirect(i,H,"eruption",true);
        if(m.name.equals("advance")&&i.owner.equals(L)&&i.name.equals("scatter"))redirect(i,H,"scatter",true);
        if(m.name.equals("planThrow")&&i.name.equals("bestThrow"))redirect(i,H,"towardCenter",false);
        if(m.name.equals("advance")&&i.owner.equals(G)&&Set.of("setYRot","setYHeadRot","setYBodyRot").contains(i.name))
           redirect(i,H,i.name,true);
        if(m.name.equals("finish")&&i.owner.equals(G)&&i.name.equals("cast"))redirect(i,H,"resetCast",true);
      }
      if(path.equals("me/copimine/fabric/mixin/r104/SignedCreeperBlastMixin")&&i.owner.equals(E+"SignedCreeperImpact")&&i.name.equals("blocks"))
         redirect(i,H,"creeperBlocks",false);
      if(path.equals(E+"RiftService")&&m.name.equals("tickBoss")){
        if(i.owner.equals(L)&&i.name.equals("tick"))redirect(i,H,"tick",true);
        if(i.owner.equals(E+"GuardianDirector")&&i.name.equals("active"))redirect(i,H,"parallel",true);
      }
      if(path.equals(C+"SealBodySweepClient")&&i.name.equals("pose")&&i.owner.endsWith("/GuardVisualHooks")){
        m.instructions.insert(i,new MethodInsnNode(INVOKESTATIC,C+"LivingGrip","adapt",i.desc,false));
        // Replace rather than duplicate the existing pose call, including guard scale.
        m.instructions.remove(i);edits++;
      }
      if(path.equals(C+"LastSealLimbRender")&&m.name.equals("submit")&&i.name.equals("ordinary"))
           redirect(i,C+"LivingGrip","ordinary",false);
     }
    }
    if(path.equals("me/copimine/fabric/mixin/AuthPacketMixin")){
      var inj=new MethodNode(ACC_PRIVATE,"copimine$antiCheatAttack","(Lnet/minecraft/network/protocol/game/ServerboundAttackPacket;Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V",null,null);
      var atHead=new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/At;");
      atHead.visit("value","HEAD");
      var inject=new AnnotationNode("Lorg/spongepowered/asm/mixin/injection/Inject;");
      inject.visit("method",List.of("handleAttack"));
      inject.visit("at",List.of(atHead));
      inject.visit("cancellable",Boolean.TRUE);
      inj.visibleAnnotations=new ArrayList<>(List.of(inject));
      inj.instructions.add(new VarInsnNode(ALOAD,0));
      inj.instructions.add(new FieldInsnNode(GETFIELD,path,"player","Lnet/minecraft/server/level/ServerPlayer;"));
      inj.instructions.add(new VarInsnNode(ALOAD,1));
      inj.instructions.add(new VarInsnNode(ALOAD,2));
      inj.instructions.add(new MethodInsnNode(INVOKESTATIC,"me/copimine/fabric/anticheat/ServerAntiCheat","onAttackPacket","(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/network/protocol/game/ServerboundAttackPacket;Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V",false));
      inj.instructions.add(new InsnNode(RETURN));
      node.methods.add(inj);
      edits++;
    }
    var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);node.accept(w);
    Path f=Path.of(args[1],path+".class");Files.createDirectories(f.getParent());Files.write(f,w.toByteArray());
   }
   if(edits!=29)throw new AssertionError("Unexpected R104j sites: "+edits);
  }
 }
}
