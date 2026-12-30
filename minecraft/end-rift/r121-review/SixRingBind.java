import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Exact T25 six-ring bytecode integration, ABI retained. */
public class SixRingBind implements Opcodes{
 static final String P="me/copimine/fabric/event/",W="net/minecraft/server/level/ServerLevel",V="net/minecraft/world/phys/Vec3",L=P+"LastSealController";
 static void ok(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 static MethodNode get(ClassNode c,String s){return c.methods.stream().filter(m->m.name.equals(s)).reduce((a,b)->{throw new IllegalStateException(s);}).orElseThrow();}
 static void edit(ClassNode c){
  if(c.name.equals(L)){
    var m=get(c,"begin");int n=0;for(var i:m.instructions.toArray())if(i instanceof IntInsnNode v&&v.operand==128&&i.getNext() instanceof FieldInsnNode f&&f.name.equals("active")){v.operand=384;n++;}ok(n==1,"one ring active duration");
    get(c,"openPair").access&=~ACC_PRIVATE;
    var a=get(c,"advance");int calls=0;for(var i:a.instructions.toArray())if(i instanceof MethodInsnNode x&&x.name.equals("openPair")&&x.owner.equals(L)){
       a.instructions.set(i,new MethodInsnNode(INVOKESTATIC,P+"SixRingPasses","open","(L"+L+";"+x.desc.substring(1),false));calls++;
    }ok(calls==1,"one actual new front check");
    // The old fixed initial safe-lane marker may NOT outlive the warning, since lanes change.
    var warn=get(c,"warn");int count=0;for(var i:warn.instructions.toArray())if(i instanceof LdcInsnNode x&&"guardian_seal_ring_lane".equals(x.cst)){
      for(var p=i.getPrevious();p!=null;p=p.getPrevious())if(p.getOpcode()==IADD&&p.getPrevious() instanceof FieldInsnNode f&&f.name.equals("active")){
        var fi=p.getPrevious();var holder=fi.getPrevious();ok(holder.getOpcode()==ALOAD,"cast.active holder");warn.instructions.remove(holder);warn.instructions.remove(fi);warn.instructions.remove(p);count++;break;
      }}
    ok(count==1,"initial lane ends at warning");
    int gap=0;for(var i:warn.instructions.toArray())if(i instanceof LdcInsnNode x&&Double.valueOf(.38).equals(x.cst)){x.cst=.30;gap++;}ok(gap==1,"same warning gap");
  } else if(c.name.endsWith("/SealSpellShape")){
    int lane=0,height=0;for(var i:get(c,"safeLane").instructions.toArray())if(i instanceof LdcInsnNode x&&Double.valueOf(.38).equals(x.cst)){x.cst=.30;lane++;}
    for(var i:get(c,"ringContact").instructions.toArray())if(i instanceof LdcInsnNode x&&Double.valueOf(13.5).equals(x.cst)){x.cst=16.5;height++;}
    for(var f:c.fields){if(f.name.equals("RING_COUNT"))f.value=6;if(f.name.equals("GAP_HALF"))f.value=.30;}ok(lane==1&&height==1,"shared gap/height");
  } else if(c.name.endsWith("/PhaseFourRingSupport")){
    var m=get(c,"launch");int a=0,b=0;for(var i:m.instructions.toArray())if(i instanceof IntInsnNode x&&x.operand==10){x.operand=15;a++;}else if(i instanceof IntInsnNode x&&x.operand==16){x.operand=21;b++;}
    ok(a==1&&b==1,"15–35 actual native launch");
  } else if(c.name.endsWith("/ArtistWave")){
    var m=get(c,"draw");int dur=0,half=0,arc=0,end=0,par=0;for(var i:m.instructions.toArray()){
      if(i instanceof LdcInsnNode x){if(Double.valueOf(192.).equals(x.cst)){x.cst=384.;dur++;}else if(Double.valueOf(.38).equals(x.cst)){x.cst=.30;half++;}else if(Double.valueOf(Math.PI-.76).equals(x.cst)){x.cst=Math.PI-.60;arc++;}else if(Double.valueOf(Math.PI-.38).equals(x.cst)){x.cst=Math.PI-.30;end++;}}
      // Colors alternating with the actual inward/outward direction rather than an obsolete pass==2.
      if(i instanceof JumpInsnNode j&&i.getOpcode()==IF_ICMPNE && i.getPrevious().getOpcode()==ICONST_2 && i.getPrevious().getPrevious() instanceof VarInsnNode v && v.getOpcode()==ILOAD){
        var old=i.getPrevious();var seq=new InsnList();seq.add(new InsnNode(ICONST_2));seq.add(new InsnNode(IREM));seq.add(new InsnNode(ICONST_0));m.instructions.insertBefore(old,seq);m.instructions.remove(old);par++;
      }
    }
    ok(dur==1&&half>=2&&arc>=1&&end==1,"actual draw band dimensions "+dur+"/"+half+"/"+arc+"/"+end);
    for(var f:c.fields)if(f.name.equals("GAP"))f.value=.30;
  } else throw new IllegalStateException(c.name);
 }
 public static void main(String[] args)throws Exception{
  try(var z=new ZipFile(args[0])){for(String p:List.of(L,"me/copimine/fabric/SealSpellShape",P+"PhaseFourRingSupport","me/copimine/client/ArtistWave")){
    String n=p+".class";var c=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(n))).accept(c,0);edit(c);var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);var o=Path.of(args[1],n);Files.createDirectories(o.getParent());Files.write(o,w.toByteArray());
  }}
 }
}
