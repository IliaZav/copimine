import java.util.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
final class SceneProofBind implements Opcodes{
 static final String P="me/copimine/",C=P+"client/",F=P+"fabric/",E=F+"event/",H=C+"SceneFraming",V="net/minecraft/world/phys/Vec3";
 static final String[] targets={E+"AbyssalSpecials",E+"RiftEffects",C+"Sovereign",C+"SealVictoryRenderer",C+"SealArenaRevealRenderer"};
 static void patch(ClassNode c){
  int n=0,lines=0;
  for(var m:c.methods){
   if(c.name.equals(E+"RiftEffects")&&m.name.equals("tickPhaseFourCinematic")){
    // Both entrance and death use cast=16. The victory director owns its own scene.
    var code=new InsnList();var ok=new LabelNode();code.add(new VarInsnNode(ALOAD,0));
    code.add(new MethodInsnNode(INVOKEVIRTUAL,E+"RiftService","phase","()L"+P+"endevent/domain/EventPhase;",false));
    code.add(new FieldInsnNode(GETSTATIC,P+"endevent/domain/EventPhase","BOSS_ACTIVE","L"+P+"endevent/domain/EventPhase;"));
    code.add(new JumpInsnNode(IF_ACMPEQ,ok));code.add(new InsnNode(RETURN));code.add(ok);code.add(new FrameNode(F_SAME,0,null,0,null));m.instructions.insert(code);n++;
   }
   if(c.name.equals(E+"AbyssalSpecials")&&m.name.equals("raidTitle")){
    long sends=Arrays.stream(m.instructions.toArray()).filter(i->i instanceof MethodInsnNode x&&x.name.equals("send")).count();
    ReviewBind.require(sends==3,"only presentation packets expected");m.instructions.clear();m.tryCatchBlocks.clear();if(m.localVariables!=null)m.localVariables.clear();
    m.instructions.add(new InsnNode(RETURN));n++;
   }
   if(c.name.equals(C+"Sovereign")&&m.name.equals("sectors")){
    // Keep actual hit footprint, borders and falling obsidian. Remove repeated stacked guides.
    for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.owner.equals(C+"AstralVault")&&x.name.equals("line")){
     int idx=lines++;if(!Set.of(1,3,4,5,7,8).contains(idx))continue;
     var a=new InsnList();for(int k:new int[]{POP,POP2,POP2,POP,POP,POP})a.add(new InsnNode(k));m.instructions.insertBefore(i,a);m.instructions.remove(i);n++;
    }
   }
   if(c.name.equals(C+"SealArenaRevealRenderer"))for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.owner.equals(C+"SealArenaRevealMesh")&&x.name.equals("fragment")&&x.desc.endsWith("DI)V")){x.owner=H;n++;}
   if(c.name.equals(C+"SealVictoryRenderer")){
    if(m.name.equals("accept"))for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.owner.equals(P+"ivlight/VaultClient")&&x.name.equals("victory")){
     var h=new InsnList();h.add(new VarInsnNode(ALOAD,0));h.add(new MethodInsnNode(INVOKESTATIC,H,"victory","(L"+F+"SealVictoryFrame;)V",false));m.instructions.insert(i,h);n++;
    }
    if(m.name.equals("clear")){m.instructions.insert(new MethodInsnNode(INVOKESTATIC,H,"reset","()V",false));n++;}
   }
  }
  int want=c.name.endsWith("/Sovereign")?6:c.name.endsWith("/SealVictoryRenderer")?2:1;
  ReviewBind.require(n==want&&(!c.name.endsWith("/Sovereign")||lines==12),"graphics ABI "+c.name+" "+n+"/"+lines);
 }
 static void camera(ClassNode c){
  int look=0,access=0,death=0;for(var m:c.methods){
   if(Set.of("shorten","open","visible").contains(m.name)){m.access&=~ACC_PRIVATE;access++;}
   if(!m.name.equals("afterVanilla"))continue;
   for(var i:m.instructions.toArray()){
    if(i instanceof MethodInsnNode x&&x.owner.equals(C+"SealSceneCameraPath$Shot")&&x.name.equals("look")){
     var a=new InsnList();a.add(new VarInsnNode(ALOAD,look==0?13:14));a.add(new VarInsnNode(ALOAD,6));a.add(new VarInsnNode(DLOAD,7));a.add(new MethodInsnNode(INVOKESTATIC,H,"track","(L"+V+";L"+V+";L"+F+"SealSceneFrame;D)L"+V+";",false));m.instructions.insert(i,a);m.maxStack+=4;look++;
    }
    if(death==0&&i.getOpcode()==ACONST_NULL&&i.getNext().getOpcode()==ARETURN){
     var a=new InsnList();a.add(new VarInsnNode(ALOAD,0));a.add(new VarInsnNode(FLOAD,1));a.add(new VarInsnNode(FLOAD,2));a.add(new FieldInsnNode(GETSTATIC,c.name,"preference","L"+c.name+"$Preference;"));a.add(new MethodInsnNode(INVOKEVIRTUAL,c.name+"$Preference","name","()Ljava/lang/String;",false));a.add(new MethodInsnNode(INVOKESTATIC,H,"victoryView","(L"+V+";FFLjava/lang/String;)L"+c.name+"$View;",false));m.instructions.insertBefore(i,a);m.instructions.remove(i);m.maxStack=Math.max(m.maxStack,4);death++;
    }
   }
  }ReviewBind.require(look==2&&access==3&&death==1,"scene two look targets and one vanilla fallback");
 }
 static void spectacle(ClassNode c){
  int n=0;for(var m:c.methods)if(m.name.equals("draw"))for(var i:m.instructions.toArray())if(i instanceof FieldInsnNode f&&f.name.equals("current")&&i.getOpcode()==GETSTATIC){
   m.instructions.insert(i,new MethodInsnNode(INVOKESTATIC,H,"filtered","(L"+C+"ArenaSpectacle$Lease;)L"+C+"ArenaSpectacle$Lease;",false));n++;
  }ReviewBind.require(n==1,"arena combat current read");
 }
}
