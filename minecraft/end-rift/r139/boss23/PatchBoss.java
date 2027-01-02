import java.nio.file.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
public class PatchBoss{
 static String s="me/copimine/fabric/event/",g="me/copimine/fabric/RiftMobs$Guardian",w="net/minecraft/server/level/ServerLevel";
 static MethodInsnNode helper(String owner,String name,String desc){return new MethodInsnNode(INVOKESTATIC,s+owner,name,desc,false);}
 static void add(MethodNode m,String name,long from,long to,int expected){int n=0;for(var a:m.instructions.toArray())if(a instanceof LdcInsnNode l&&l.cst.equals(from)){l.cst=to;n++;}if(n!=expected)throw new AssertionError(m.name+name+n);}
 static void override(ClassNode c,String method,String h){
  var m=new MethodNode(ACC_PUBLIC,method,"()Z",null,null); m.instructions.add(new VarInsnNode(ALOAD,0));m.instructions.add(new MethodInsnNode(INVOKESPECIAL,c.superName,method,"()Z",false));
  m.instructions.add(new VarInsnNode(ALOAD,0));m.instructions.add(helper("KilnFire",h,"(ZL"+g+";)Z"));m.instructions.add(new InsnNode(IRETURN));c.methods.add(m);
 }
 public static void main(String[] args)throws Exception{
  var reader=new ClassReader(Files.readAllBytes(Path.of(args[0])));var c=new ClassNode();reader.accept(c,0);
  int changes=0;for(var m:c.methods.toArray(MethodNode[]::new)){
   if(c.name.endsWith("/GuardianGeyserController")){
    if(m.name.equals("reconcile")){add(m,"initial normal",15,8,1);add(m,"initial line",60,45,1);add(m,"initial great",280,220,1);add(m,"great cap",380,320,1);changes++;}
    if(m.name.equals("tryStart")){
     add(m,"great",380,320,2);add(m,"line",72,68,1);
     for(var a:m.instructions.toArray())if(a instanceof MethodInsnNode x&&x.owner.endsWith("/ThermalCouncil")&&x.name.equals("locked")){
      var i=new InsnList();i.add(new VarInsnNode(ALOAD,3));i.add(new VarInsnNode(ALOAD,14));i.add(helper("WarningLava","warn","(L"+w+";L"+s+"GuardianGeyserPlan$Plan;)V"));m.instructions.insert(a,i);changes++;}
    }
    if(m.name.equals("reject")){add(m,"normal",17,10,1);add(m,"line",37,24,1);add(m,"great",61,42,1);changes++;}
    if(m.name.equals("terminate")){add(m,"between casts",10,2,1);m.instructions.insert(helper("WarningLava","release","()V"));changes++;}
    if(m.name.equals("drive"))for(var a:m.instructions.toArray())if(a instanceof VarInsnNode x&&x.getOpcode()==ISTORE&&x.var==10){
     var i=new InsnList();i.add(new VarInsnNode(ILOAD,10));i.add(helper("WarningLava","stage","(I)V"));m.instructions.insert(a,i);changes++;}
   }
   if(c.name.endsWith("/GuardianGeyserSlotMixin")&&m.name.equals("copimine$phaseTwoSlot")){
    for(var an:m.visibleAnnotations)if(an.desc.endsWith("/Inject;"))for(int j=0;j<an.values.size();j+=2)if(an.values.get(j).equals("at"))for(var obj:(java.util.List<?>)an.values.get(j+1)){
     var at=(AnnotationNode)obj;for(int k=0;k<at.values.size();k+=2)if(at.values.get(k).equals("target")){
      at.values.set(k+1,"L"+s+"RaidHands;parallel(L"+s+"GuardianDirector;)L"+s+"GuardianDirector$Cast;");changes++;
     }
    }
   }
   if(c.name.endsWith("/GuardianGeyserController")&&(m.name.equals("drive")||m.name.equals("tryStart")))for(var a:m.instructions.toArray())if(a instanceof MethodInsnNode x){
    if(x.name.equals("holdBoss"))m.instructions.set(a,helper("WarningLava","hold","(L"+s+"RiftService;L"+g+";)V"));
    if(m.name.equals("tryStart")&&x.name.equals("cast")&&x.desc.equals("(II)V"))m.instructions.set(a,helper("WarningLava","pose","(L"+g+";II)V"));
   }
   if(c.name.endsWith("/InfernoController")&&m.name.equals("sample"))for(var a:m.instructions.toArray())if(a.getOpcode()==IRETURN){var i=new InsnList();i.add(new VarInsnNode(ALOAD,0));i.add(new VarInsnNode(DLOAD,1));i.add(new VarInsnNode(DLOAD,3));i.add(helper("ForgeHazardFloor","stable","(IL"+w+";DD)I"));m.instructions.insertBefore(a,i);changes++;}
   if(c.name.endsWith("/KilnFlood")&&m.name.equals("cell"))for(var a:m.instructions.toArray())if(a.getOpcode()==ARETURN){m.instructions.insertBefore(a,helper("ForgeHazardFloor","current","(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/BlockPos;"));changes++;}
   if(c.name.endsWith("/ForgeChains")){
    if(m.name.equals("tick"))for(var a:m.instructions.toArray())if(a.getOpcode()==RETURN){var i=new InsnList();i.add(new VarInsnNode(ALOAD,1));i.add(helper("ForgeRest","update","(L"+g+";)V"));m.instructions.insertBefore(a,i);changes++;}
    if(m.name.equals("leaving")){m.instructions.insert(helper("ForgeRest","clear","()V"));changes++;}
   }
   if(c.name.endsWith("/CalderaDuel")&&m.name.equals("damage"))for(var a:m.instructions.toArray())if(a.getOpcode()==DRETURN){var i=new InsnList();i.add(new VarInsnNode(ALOAD,2));i.add(helper("ForgeRest","outgoing","(DLnet/minecraft/world/entity/Entity;)D"));m.instructions.insertBefore(a,i);changes++;}
   if(c.name.equals(g)&&(m.name.equals("tick")||m.name.equals("phase")&&m.desc.equals("(I)V")))for(var a:m.instructions.toArray())if(a.getOpcode()==RETURN){var i=new InsnList();i.add(new VarInsnNode(ALOAD,0));i.add(helper("KilnFire","cool","(L"+g+";)V"));m.instructions.insertBefore(a,i);changes++;}
  }
  if(c.name.equals(g)){override(c,"fireImmune","immune");override(c,"displayFireAnimation","show");}
  if(changes<1 || c.name.endsWith("/GuardianGeyserController")&&changes!=5)throw new AssertionError(c.name+" "+changes);
  var wr=new ClassWriter(reader,ClassWriter.COMPUTE_MAXS);c.accept(wr);Files.write(Path.of(args[1]),wr.toByteArray());
 }
}