import java.nio.file.*;import java.util.zip.*;import org.objectweb.asm.*;import org.objectweb.asm.tree.*;
/** Narrow changes on exact T17, leave the original attack planner, timings, restoration and cinematic intact. */
public class OppositeVentsBind implements Opcodes{
 static void ok(boolean v,String why){if(!v)throw new IllegalStateException(why);}
 static AbstractInsnNode prev(AbstractInsnNode i){do{i=i.getPrevious();}while(i!=null&&i.getOpcode()<0);return i;}
 static AbstractInsnNode next(AbstractInsnNode i){do{i=i.getNext();}while(i!=null&&i.getOpcode()<0);return i;}
 public static void main(String[] args)throws Exception{
 String pkg="me/copimine/fabric/event/";try(var zip=new ZipFile(args[0])){
 for(String name:new String[]{"ForgeChains","RiftEffects"}){String cls=pkg+name;var c=new ClassNode();new ClassReader(zip.getInputStream(zip.getEntry(cls+".class"))).accept(c,0);
 if(name.equals("ForgeChains")){var m=c.methods.stream().filter(k->k.name.equals("beginKiln")).findFirst().orElseThrow();int matches=0;for(var i:m.instructions.toArray())if(i.getOpcode()==IADD&&prev(i) instanceof VarInsnNode v&&v.getOpcode()==ILOAD&&v.var==20&&prev(v) instanceof VarInsnNode w&&w.getOpcode()==ILOAD&&w.var==9&&next(i).getOpcode()==ICONST_4&&next(next(i)).getOpcode()==IREM){var code=new InsnList();code.add(new InsnNode(ICONST_2));code.add(new InsnNode(IMUL));m.instructions.insertBefore(i,code);matches++;}ok(matches==1,"wall face offset");}
 else{var m=c.methods.stream().filter(k->k.name.equals("tick")).findFirst().orElseThrow();MethodInsnNode last=null;int total=0;for(var i:m.instructions.toArray())if(i instanceof MethodInsnNode x&&x.owner.equals(pkg+"VoidSpeed")&&x.name.equals("whiteFiltered")){last=x;total++;}ok(last!=null&&total>=8,"actual final orbital marker");ok(next(last) instanceof IincInsnNode,"final per-hand orbit expected");last.owner=pkg+"SceneWhiteRing";last.name="point";System.out.println("RiftEffects: final orbital point changed; other "+(total-1)+" point calls unchanged");}
 var w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);var out=Path.of(args[1],cls+".class");Files.createDirectories(out.getParent());Files.write(out,w.toByteArray());
 }}
 }
}
