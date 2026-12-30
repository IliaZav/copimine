import java.util.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
final class ReferenceBind implements Opcodes{
 static final String E="me/copimine/fabric/event/",G="me/copimine/fabric/RiftMobs$Guardian",DISPLAY="net/minecraft/world/entity/Display$ItemDisplay";
 static final String[] targets={E+"CalderaDuel",E+"ForgeChains"};
 static void patch(ClassNode c){int n=0;for(var m:c.methods){
  if(c.name.endsWith("/CalderaDuel")&&m.name.equals("raidCue")){
   ReviewBind.require(Arrays.stream(m.instructions.toArray()).filter(i->i instanceof MethodInsnNode x&&x.name.equals("sendOverlayMessage")).count()==1,"only the three raid cues");
   m.instructions.clear();m.tryCatchBlocks.clear();if(m.localVariables!=null)m.localVariables.clear();m.instructions.add(new InsnNode(RETURN));n++;
  }
  if(c.name.endsWith("/CalderaDuel")&&m.name.equals("forceSpecial")){
   int fixed=0;for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.name.equals("getGameTime")&&x.desc.equals("()J")&&i.getPrevious() instanceof FieldInsnNode w&&w.getOpcode()==GETSTATIC&&w.name.equals("world")&&i.getNext() instanceof MethodInsnNode start&&start.name.equals("start")){
    m.instructions.set(w,new VarInsnNode(ALOAD,0));m.instructions.set(x,new MethodInsnNode(INVOKEVIRTUAL,E+"RiftService","bossTick","()J",false));fixed++;}
   ReviewBind.require(fixed==1,"native admin special must share advancing boss clock");n++;}
  if(c.name.endsWith("/ForgeChains")&&m.name.equals("adorn")){
   // The original capture/binding scene's two cuffs animate before KilnShell is visible. After
   // that handoff, the exact renderer bones carry the winding. Do not retain a second entity pose.
   var a=new InsnList();var old=new LabelNode();var end=new LabelNode();
   a.add(new VarInsnNode(ILOAD,1));a.add(new IntInsnNode(BIPUSH,27));a.add(new JumpInsnNode(IF_ICMPNE,end));
   a.add(new VarInsnNode(ALOAD,0));a.add(new MethodInsnNode(INVOKEVIRTUAL,G,"castTicks","()I",false));a.add(new IntInsnNode(SIPUSH,144));a.add(new JumpInsnNode(IF_ICMPLE,end));
   a.add(new VarInsnNode(DLOAD,2));a.add(new LdcInsnNode(158d));a.add(new InsnNode(DCMPG));a.add(new JumpInsnNode(IFLT,old));
   a.add(end);a.add(new FrameNode(F_SAME,0,null,0,null));for(int j=0;j<2;j++){
    a.add(new FieldInsnNode(GETSTATIC,c.name,"cuffs","[L"+DISPLAY+";"));a.add(new InsnNode(ICONST_0+j));a.add(new InsnNode(AALOAD));
    a.add(new MethodInsnNode(INVOKESTATIC,E+"ForgeMesh","remove","(L"+DISPLAY+";)V",false));
    a.add(new FieldInsnNode(GETSTATIC,c.name,"cuffs","[L"+DISPLAY+";"));a.add(new InsnNode(ICONST_0+j));a.add(new InsnNode(ACONST_NULL));a.add(new InsnNode(AASTORE));
   }a.add(new InsnNode(RETURN));a.add(old);a.add(new FrameNode(F_SAME,0,null,0,null));m.instructions.insert(a);m.maxStack=Math.max(4,m.maxStack);n++;
  }
 }ReviewBind.require(n==(c.name.endsWith("/CalderaDuel")?2:1),"reference shape "+c.name+" "+n);}
}
