import java.util.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
final class SceneReviewBind implements Opcodes{
 static final String P="me/copimine/",F=P+"fabric/",C=P+"client/",E=F+"event/",H=F+"ScenePace",FRAME=F+"SealSceneFrame";
 static final String[] targets={E+"SealSceneDirector",E+"RoundStageHooks",E+"SealSceneLocks",C+"SealSceneCameraClock",C+"SealSceneRenderer$Entry",C+"SealSceneGripRenderer$Entry",C+"SealSceneCamera"};
 static final String LEVEL="net/minecraft/client/multiplayer/ClientLevel",PLAYER="net/minecraft/client/player/LocalPlayer",V="net/minecraft/world/phys/Vec3";
 static boolean isCall(AbstractInsnNode i,String owner,String name){return i instanceof MethodInsnNode x&&x.owner.equals(owner)&&x.name.equals(name);}
 static void patch(ClassNode c){
  if(c.name.equals(E+"SealSceneLocks")){
   var f=c.fields.stream().filter(x->x.name.equals("DURATION")&&x.desc.equals("J")).findFirst().orElseThrow();
   ReviewBind.require(Long.valueOf(572).equals(f.value),"lock ttl baseline");f.value=1366L;return;
  }
  int n=0;
  for(var m:c.methods){for(var i:m.instructions.toArray()){
   if(c.name.equals(E+"SealSceneDirector")&&m.name.equals("advance")&&i.getOpcode()==LSUB&&i.getPrevious() instanceof FieldInsnNode x&&x.name.equals("started")){
    m.instructions.insert(i,new MethodInsnNode(INVOKESTATIC,H,"authored","(J)J",false));n++;
   }
   if(c.name.equals(E+"SealSceneDirector")&&m.name.equals("advance")&&i.getOpcode()==GETFIELD&&((FieldInsnNode)i).name.equals("age")&&i.getNext() instanceof IntInsnNode ten&&ten.operand==10&&ten.getNext().getOpcode()==IREM){
    // Keep heartbeat at 10 real ticks, not fifteen; lag tolerance/input-release is unchanged.
    var code=new InsnList();code.add(new FieldInsnNode(GETFIELD,c.name,"level","Lnet/minecraft/server/level/ServerLevel;"));code.add(new MethodInsnNode(INVOKEVIRTUAL,"net/minecraft/server/level/ServerLevel","getGameTime","()J",false));code.add(new VarInsnNode(ALOAD,0));code.add(new FieldInsnNode(GETFIELD,c.name,"started","J"));code.add(new InsnNode(LSUB));code.add(new InsnNode(L2I));m.instructions.insertBefore(i,code);m.instructions.remove(i);m.maxStack=Math.max(m.maxStack,4);n++;
   }
   if(c.name.equals(E+"RoundStageHooks")&&m.name.equals("advance")&&i.getOpcode()==LSUB&&isCall(i.getPrevious(),FRAME,"tick")){
    m.instructions.insert(i,new MethodInsnNode(INVOKESTATIC,H,"authored","(J)J",false));n++;
   }
   if(c.name.equals(C+"SealSceneCameraClock")&&i instanceof LdcInsnNode x&&x.cst instanceof Double d&&d==5.0e7){
    var div=i.getNext();ReviewBind.require(div.getOpcode()==DDIV,"camera nano conversion");var a=new InsnList();a.add(new VarInsnNode(ALOAD,0));a.add(new FieldInsnNode(GETFIELD,c.name,"frame","L"+FRAME+";"));a.add(new MethodInsnNode(INVOKESTATIC,H,"visual","(DL"+FRAME+";)D",false));m.instructions.insert(div,a);m.maxStack+=1;n++;}
   if(c.name.endsWith("$Entry")&&(m.name.equals("clock")||m.name.equals("at"))&&isCall(i,"java/lang/Math","max")){
    if(!(i.getNext() instanceof InsnNode add)||add.getOpcode()!=DADD)continue;
    var a=new InsnList();a.add(new VarInsnNode(ALOAD,0));a.add(new FieldInsnNode(GETFIELD,c.name,"frame","L"+FRAME+";"));a.add(new MethodInsnNode(INVOKESTATIC,H,"visual","(DL"+FRAME+";)D",false));m.instructions.insert(i,a);m.maxStack+=1;n++;
   }
   if(c.name.equals(C+"SealSceneCamera")&&m.name.equals("resolve")&&i.getOpcode()==ACONST_NULL&&i.getNext().getOpcode()==ARETURN){
    // If temporary moving scenery occludes the shot, retain a collision-safe previous eye,
    // rather than returning null and snapping the client to first person on that frame.
    var a=new InsnList();a.add(new VarInsnNode(ALOAD,0));a.add(new VarInsnNode(ALOAD,1));a.add(new VarInsnNode(ALOAD,2));a.add(new VarInsnNode(ALOAD,6));
    a.add(new MethodInsnNode(INVOKESTATIC,c.name,"previousOpenEye","(L"+LEVEL+";L"+PLAYER+";L"+FRAME+";L"+V+";)L"+V+";",false));m.instructions.insertBefore(i,a);m.instructions.remove(i);m.maxStack=Math.max(m.maxStack,4);n++;
   }
  }}
  if(c.name.equals(C+"SealSceneCamera")){
    MethodNode h=new MethodNode(ACC_PRIVATE|ACC_STATIC,"previousOpenEye","(L"+LEVEL+";L"+PLAYER+";L"+FRAME+";L"+V+";)L"+V+";",null,null);Label no=new Label();
    h.visitVarInsn(ALOAD,3);h.visitJumpInsn(IFNULL,no);h.visitVarInsn(ALOAD,2);h.visitVarInsn(ALOAD,3);h.visitMethodInsn(INVOKESTATIC,C+"SealSceneCameraPath","liveBounds","(L"+FRAME+";L"+V+";)Z",false);h.visitJumpInsn(IFEQ,no);h.visitVarInsn(ALOAD,0);h.visitVarInsn(ALOAD,1);h.visitVarInsn(ALOAD,3);h.visitMethodInsn(INVOKESTATIC,c.name,"open","(L"+LEVEL+";L"+PLAYER+";L"+V+";)Z",false);h.visitJumpInsn(IFEQ,no);h.visitVarInsn(ALOAD,3);h.visitInsn(ARETURN);h.visitLabel(no);h.visitFrame(F_SAME,0,null,0,null);h.visitInsn(ACONST_NULL);h.visitInsn(ARETURN);h.visitMaxs(3,4);h.visitEnd();c.methods.add(h);
  }
  int expect=c.name.equals(E+"SealSceneDirector")?2:c.name.equals(E+"RoundStageHooks")||c.name.equals(C+"SealSceneCameraClock")?3:c.name.endsWith("$Entry")?1:2;
  ReviewBind.require(n==expect,"Scene shape "+c.name+" "+n+"/"+expect);
 }
}
